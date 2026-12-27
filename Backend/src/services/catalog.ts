/**
 * The storefront's read side, and the cart.
 *
 * This replaces the Shopify adapter. Everything a shopper sees comes from
 * NetLet's own tables now: `publishedCatalog` decides what is visible,
 * `fromInventory` decides what shape it arrives in, and this file is the
 * join between them plus the bag.
 *
 * Two rules hold throughout:
 *
 * - A shopper only ever sees a published product of an approved vendor. That
 *   is enforced in `Backend/src/services/inventory.ts`, not repeated here, so suspension
 *   stays a single lever rather than a rule copied into two files.
 * - Cart prices are read at read time, never stored. See `cartItems` in the
 *   schema for why.
 */

import { conditionOf, type CatalogueCondition } from "../../../Shared/commerce/condition.js";
import { skippedLineIds } from "../../../Shared/commerce/cartChoice.js";
import { randomBytes } from "node:crypto";
import { and, asc, desc, eq, gte, inArray, isNotNull, isNull, ne, sql } from "drizzle-orm";
import {
  bundleItems,
  cartItemAddons,
  cartItems,
  carts,
  categories,
  occasions,
  orderItems,
  orders,
  productAddons,
  productImages,
  products,
  productVariants,
  reviews,
  vendors,
} from "../../database/schema.js";
import {
  CURRENCY,
  pick,
  toStorefrontCollection,
  toStorefrontProduct,
  type LocalePick,
} from "../../../Shared/commerce/fromInventory.js";
import { MAX_LINE_QUANTITY, type Cart, type CartItem, type CartStoreDelivery, type Collection, type Product } from "../../../Shared/commerce/types.js";
import { maxQuantityFor } from "../../../Shared/commerce/preorder.js";
import type { Measure } from "../../../Shared/commerce/units.js";
import { publishedCatalog, publishedProduct, publishedShelfIds } from "./inventory.js";
import { getDb } from "./db.js";
import { addMoney, compareMoney, multiplyMoney, subtractMoney, toFils } from "../../../Shared/money.js";
import { codeByText, judgeLineCodes } from "./lineCodes.js";
import { addonTitle, addonsTotal, withOneWarranty, type AddonKind } from "../../../Shared/commerce/addons.js";
import { bundlePricing } from "./bundles.js";
import { effectiveChoice, groupForDelivery, offersFast, quoteDelivery, type DeliveryRule } from "../../../Shared/commerce/delivery.js";
import type { DestinedLine } from "../../../Shared/commerce/addresses.js";
import { listAddresses } from "./addresses.js";
import { codAvailability } from "../../../Shared/commerce/payment.js";
import { recoveryFor } from "../../../Shared/commerce/cartRecovery.js";
import { liveOffersFor } from "./offers.js";
import { tellCartAdd } from "./notifications.js";
import { freeDeliveryOver, isMemberNow } from "./membership.js";
import { shopperPrice } from "../../../Shared/commerce/shopperPrice.js";
import { memberPriceFor, waiveDelivery } from "../../../Shared/commerce/membership.js";
import { discountAllowed } from "../../../Shared/inventory/discountLicence.js";
import { isDeliverySpeed, speedForLine, type DeliverySpeed } from "../../../Shared/commerce/deliverySpeed.js";
import { recentReviewsForStore, type StoreReview } from "./reviews.js";
import { departmentSlugOf, findSubcategory, openingOf, subcategoryFor } from "../../../Shared/commerce/subcategories.js";
import { RELATED_SHOWN, relatedProducts } from "../../../Shared/commerce/related.js";
import { factsFor } from "../../../Shared/commerce/productFacts.js";
import { hiddenFromShop } from "../../../Shared/commerce/departments.js";
import { occasionFromSlug, occasionKeys } from "../../../Shared/commerce/occasions.js";
import { curatedKeys } from "../../../Shared/commerce/occasionDesk.js";
import { isMissingTable } from "../core/describeError.js";
import { valueOf } from "../../../Shared/commerce/attributeSchema.js";
import { featureOn } from "./features.js";
import { onlineOffer } from "./onlineOffer.js";
import { taxForLines } from "./tax.js";
import { warrantyLengthsReady } from "./warrantyLengths.js";
import { storeSlotsFor, type StoreSlots } from "./deliverySlots.js";
import { methodsForStores } from "./storePayments.js";
import { sharedMethods, type StoreMethod } from "../../../Shared/commerce/storePayments.js";
import {
  awardedBadges,
  FAST_SHIPPING_HOURS,
  FAST_SHIPPING_WINDOW_DAYS,
  HIGH_RATING_MIN_REVIEWS,
  storefrontBadges,
  type TrustBadge,
} from "../../../Shared/inventory/vendorHealth.js";

/* ------------------------------------------------------------- the shelf --- */

type Named = { id: number; name: string; nameAr: string | null };
/** A vendor also carries its badges — awarded on the row, then measured by `badgesFor`. */
type VendorNamed = Named & {
  /** The store's public address, `/stores/<slug>`. */
  slug: string;
  badges: string[] | null;
  discountLicenceNumber: string | null;
  discountLicenceExpiresAt: Date | null;
  /* The store's usual shipping band, which a product may override (3.2.5). */
  deliverySpeed: string | null;
  deliveryProvider: string | null;
  subscriptionPercent: string | null;
  /* Every way the store lets its shoppers pay (`Shared/commerce/storePayments.ts`). */
  payments?: StoreMethod[];
};

/**
 * Vendor and category names for a set of products, in two queries rather than
 * two per product — and each product's review score, in one more.
 */
async function contextFor(
  db: NonNullable<Awaited<ReturnType<typeof getDb>>>,
  rows: { id: number; vendorId: number; categoryId: number | null }[],
) {
  const vendorIds = [...new Set(rows.map(row => row.vendorId))];
  const categoryIds = [...new Set(rows.map(row => row.categoryId).filter((id): id is number => id !== null))];

  const [vendorRows, categoryRows, scoreById] = await Promise.all([
    vendorIds.length
      ? db.select({ id: vendors.id, slug: vendors.slug, name: vendors.name, nameAr: vendors.nameAr, badges: vendors.badges, discountLicenceNumber: vendors.discountLicenceNumber, discountLicenceExpiresAt: vendors.discountLicenceExpiresAt, deliverySpeed: vendors.deliverySpeed, deliveryProvider: vendors.deliveryProvider, subscriptionPercent: vendors.subscriptionPercent, acceptsCod: vendors.acceptsCod }).from(vendors).where(inArray(vendors.id, vendorIds))
      : Promise.resolve([] as (VendorNamed & { acceptsCod: boolean })[]),
    categoryIds.length
      ? db.select({ id: categories.id, name: categories.name, nameAr: categories.nameAr }).from(categories).where(inArray(categories.id, categoryIds))
      : Promise.resolve([] as Named[]),
    reviewScores(db, rows.map(row => row.id)),
  ]);

  const [badgesById, paymentsById] = await Promise.all([badgesFor(db, vendorRows), methodsForStores(db, vendorRows)]);
  const vendorById = new Map(vendorRows.map(row => [row.id, { ...row, badges: badgesById.get(row.id) ?? [], payments: paymentsById.get(row.id) }]));
  const categoryById = new Map(categoryRows.map(row => [row.id, row]));
  return { vendorById, categoryById, scoreById };
}

/** A product's visible reviews as its stars draw them. */
type ReviewScore = { average: number; count: number };

/**
 * Each product's score over its visible reviews, for a whole shelf in one
 * grouped query — a grid of twenty-four cards asking one at a time is the
 * N+1 that makes a page slow on a phone. From the first review, unlike a
 * store's: the count is drawn beside the stars, so "4.0 (1)" says what it
 * stands on, where a store's rating is a claim about the whole store. The
 * average is to one decimal, rounded the way `summarise` rounds the product
 * page's own, so the card and the page say one figure.
 */
async function reviewScores(
  db: NonNullable<Awaited<ReturnType<typeof getDb>>>,
  productIds: number[],
): Promise<Map<number, ReviewScore>> {
  if (!productIds.length) return new Map();
  const rows = await db
    .select({ productId: reviews.productId, count: sql<number>`count(*)::int`, total: sql<number>`sum(${reviews.rating})::int` })
    .from(reviews)
    .where(and(inArray(reviews.productId, [...new Set(productIds)]), isNull(reviews.hiddenAt)))
    .groupBy(reviews.productId);
  const scored = new Map<number, ReviewScore>();
  for (const row of rows) {
    const count = Number(row.count);
    if (row.productId === null || count <= 0) continue;
    scored.set(row.productId, { average: Math.round((Number(row.total) / count) * 10) / 10, count });
  }
  return scored;
}

/**
 * The badges each store's own numbers support, measured on the read.
 *
 * Two grouped queries for the whole set rather than two per product. Earned
 * badges are never stored, so a store whose reviews slip or whose parcels
 * start arriving late stops showing them without anybody pressing anything —
 * the rule the discount permit follows for the strikethrough.
 */
export async function badgesFor(
  db: NonNullable<Awaited<ReturnType<typeof getDb>>>,
  vendorRows: { id: number; badges: string[] | null }[],
): Promise<Map<number, TrustBadge[]>> {
  const vendorIds = vendorRows.map(row => row.id);
  if (!vendorIds.length) return new Map();
  const since = new Date(Date.now() - FAST_SHIPPING_WINDOW_DAYS * 24 * 60 * 60 * 1000);
  const [ratings, deliveries] = await Promise.all([
    db
      .select({
        vendorId: reviews.vendorId,
        count: sql<number>`count(*)::int`,
        average: sql<string | null>`avg(${reviews.rating})`,
      })
      .from(reviews)
      .where(and(inArray(reviews.vendorId, vendorIds), isNull(reviews.hiddenAt)))
      .groupBy(reviews.vendorId),
    /* One delivery per order, not per line: two items in one parcel arrived once. */
    db
      .select({
        vendorId: orderItems.vendorId,
        count: sql<number>`count(distinct ${orderItems.orderId})::int`,
        fast: sql<number>`(count(distinct ${orderItems.orderId}) filter (where ${orderItems.deliveredAt} <= ${orders.placedAt} + make_interval(hours => ${FAST_SHIPPING_HOURS})))::int`,
      })
      .from(orderItems)
      .innerJoin(orders, eq(orders.id, orderItems.orderId))
      .where(and(inArray(orderItems.vendorId, vendorIds), isNotNull(orderItems.deliveredAt), gte(orderItems.deliveredAt, since)))
      .groupBy(orderItems.vendorId),
  ]);
  const ratingBy = new Map(ratings.map(row => [row.vendorId, row]));
  const deliveryBy = new Map(deliveries.map(row => [row.vendorId, row]));
  return new Map(vendorRows.map(row => {
    const rating = ratingBy.get(row.id);
    const delivered = deliveryBy.get(row.id);
    return [row.id, storefrontBadges({
      awarded: awardedBadges(row.badges),
      reviews: Number(rating?.count ?? 0),
      averageRating: rating?.average == null ? null : Number(rating.average),
      deliveries: Number(delivered?.count ?? 0),
      fastDeliveries: Number(delivered?.fast ?? 0),
    })];
  }));
}

/* ------------------------------------------------------------ the stores --- */

/** How many stores the home page's row can hold. */
export const STORE_ROW_LIMIT = 10;
/** How many `/stores` lists — a ceiling on one read, which the page says when it reaches. */
export const STORE_INDEX_LIMIT = 200;

/** A store as the home page's "Stores on NetLet" row draws it. */
export type StoreCard = {
  slug: string;
  /** In the page's language, exactly as its products name it — the Seller filter matches on this. */
  name: string;
  /** Its name in the other language, where it wrote one — so a page's own search finds it by either. */
  otherName: string | null;
  logoUrl: string | null;
  /** Published products on its shelf now. */
  products: number;
  /** Only from `HIGH_RATING_MIN_REVIEWS` reviews up: one five-star review is an anecdote. */
  rating: { average: number; count: number } | null;
  badges: TrustBadge[];
};

/**
 * The stores a shopper can buy from, the busiest shelf first.
 *
 * The rule `publishedCatalog` keeps — a published product of an approved
 * store — counted per store, so a store with nothing on sale or a suspended
 * one is absent rather than a door onto an empty page. The badges are the
 * measured ones (`badgesFor`), never a value somebody typed, and the rating is
 * the same visible reviews they are measured from. The name is the products'
 * own (`pick`), because the card opens the shop filtered to that seller and the
 * filter compares names: a card spelling it differently would open a page of
 * nothing.
 */
export async function listStoreCards(locale: LocalePick = "en", limit = STORE_ROW_LIMIT): Promise<StoreCard[]> {
  const db = await getDb();
  if (!db) return [];
  const live = sql<number>`count(*)::int`;
  const rows = await db
    .select({ id: vendors.id, slug: vendors.slug, name: vendors.name, nameAr: vendors.nameAr, logoUrl: vendors.logoUrl, badges: vendors.badges, products: live })
    .from(products)
    .innerJoin(vendors, eq(products.vendorId, vendors.id))
    .where(and(eq(products.status, "published"), eq(vendors.status, "approved")))
    .groupBy(vendors.id)
    /* Ends on the id, for the reason `publishedCatalog` does: two stores with
       the same count must not swap places between two page loads. */
    .orderBy(desc(live), asc(vendors.id))
    .limit(limit);
  return cardsFrom(db, rows, locale);
}

/** A store card, and how many of what was searched for or browsed it sells. */
export type SellingStore = StoreCard & { matching: number };

/**
 * The cards for these stores, in this order, each with how many of the matches
 * it sells (`Shared/commerce/storesSelling.ts` decides the order). The same
 * rule as `listStoreCards` — an approved store with something on sale, the
 * measured badges and rating — so a store named beside a search is the card
 * `/stores` draws, and a store suspended since its products were read is left
 * out rather than named.
 */
export async function sellingStoreCards(tallies: readonly { vendorId: number; matching: number }[], locale: LocalePick = "en"): Promise<SellingStore[]> {
  const db = await getDb();
  if (!db || !tallies.length) return [];
  const live = sql<number>`count(*)::int`;
  const rows = await db
    .select({ id: vendors.id, slug: vendors.slug, name: vendors.name, nameAr: vendors.nameAr, logoUrl: vendors.logoUrl, badges: vendors.badges, products: live })
    .from(products)
    .innerJoin(vendors, eq(products.vendorId, vendors.id))
    .where(and(eq(products.status, "published"), eq(vendors.status, "approved"), inArray(vendors.id, tallies.map(tally => tally.vendorId))))
    .groupBy(vendors.id);
  const cards = new Map((await cardsFrom(db, rows, locale)).map((card, index) => [rows[index].id, card]));
  return tallies.flatMap(tally => {
    const card = cards.get(tally.vendorId);
    return card ? [{ ...card, matching: tally.matching }] : [];
  });
}

/** Rows of `vendors` with their live count, as cards: the badges and the rating measured beside them. */
async function cardsFrom(
  db: NonNullable<Awaited<ReturnType<typeof getDb>>>,
  rows: { id: number; slug: string; name: string; nameAr: string | null; logoUrl: string | null; badges: string[] | null; products: number }[],
  locale: LocalePick,
): Promise<StoreCard[]> {
  if (!rows.length) return [];
  const [badges, ratings] = await Promise.all([badgesFor(db, rows), storeRatings(db, rows.map(row => row.id))]);
  return rows.map(row => {
    const name = pick(locale, row.name, row.nameAr);
    const other = locale === "ar" ? row.name : row.nameAr?.trim() || null;
    return {
      slug: row.slug,
      name,
      otherName: other && other !== name ? other : null,
      logoUrl: row.logoUrl?.trim() || null,
      products: Number(row.products),
      rating: ratings.get(row.id) ?? null,
      badges: badges.get(row.id) ?? [],
    };
  });
}

/**
 * Each store's rating over its visible reviews, only where there are
 * `HIGH_RATING_MIN_REVIEWS` of them — the floor the High Rating badge keeps,
 * so a store card and a store page never show an average of one review.
 */
async function storeRatings(
  db: NonNullable<Awaited<ReturnType<typeof getDb>>>,
  vendorIds: number[],
): Promise<Map<number, { average: number; count: number }>> {
  if (!vendorIds.length) return new Map();
  const rows = await db
    .select({ vendorId: reviews.vendorId, count: sql<number>`count(*)::int`, average: sql<string | null>`avg(${reviews.rating})` })
    .from(reviews)
    .where(and(inArray(reviews.vendorId, vendorIds), isNull(reviews.hiddenAt)))
    .groupBy(reviews.vendorId);
  const rated = new Map<number, { average: number; count: number }>();
  for (const row of rows) {
    const count = Number(row.count);
    if (row.vendorId === null || row.average == null || count < HIGH_RATING_MIN_REVIEWS) continue;
    rated.set(row.vendorId, { average: Math.round(Number(row.average) * 10) / 10, count });
  }
  return rated;
}

/* --------------------------------------------------------- a store's page --- */

/**
 * How many of a store's products its page carries. A ceiling on one read, not
 * a page size: past it the page shows the newest and says how many there are.
 */
export const STORE_PAGE_PRODUCTS = 500;

/** What a store's public page says about the store — and nothing else. */
export type StoreProfile = {
  slug: string;
  name: string;
  /** The store's own words, in the page's language when it wrote both; null when it wrote none. */
  description: string | null;
  logoUrl: string | null;
  /** Where the store is, as a governorate id; null when it has not said. */
  governorate: string | null;
  /** When the store opened on NetLet. */
  since: string;
  /** Published products on its shelf now. */
  products: number;
  rating: { average: number; count: number } | null;
  badges: TrustBadge[];
  /** The store's own delivery terms (`Shared/commerce/delivery.ts`): a fee, a free-over threshold, a band. */
  delivery: {
    flat: string | null;
    freeOver: string | null;
    speed: DeliverySpeed | null;
    cashOnDelivery: boolean;
  };
  /** Every way the store lets its shoppers pay, in the shop's order. */
  payments: StoreMethod[];
};

export type StorePage = {
  store: StoreProfile;
  /** The store's live products, newest first, up to `STORE_PAGE_PRODUCTS`. */
  products: Product[];
  reviews: StoreReview[];
};

/**
 * One store's public page: an approved store, by its address.
 *
 * **What it selects is the whole privacy rule.** A vendor row carries the
 * store's email, phone, street address, licence numbers, IBAN and commission
 * — and none of them is named below, so none of them can reach a shopper by a
 * later edit to the shaping. The products come through `publishedCatalog`, so
 * the page shows exactly what the shop would: a draft, or anything at all from
 * a suspended store (which answers null here, the same as an unknown address).
 */
export async function getStorePage(slug: string, locale: LocalePick = "en"): Promise<StorePage | null> {
  const db = await getDb();
  if (!db) return null;
  const [row] = await db
    .select({
      id: vendors.id,
      slug: vendors.slug,
      name: vendors.name,
      nameAr: vendors.nameAr,
      description: vendors.description,
      descriptionAr: vendors.descriptionAr,
      logoUrl: vendors.logoUrl,
      governorate: vendors.governorate,
      createdAt: vendors.createdAt,
      badges: vendors.badges,
      deliveryFlat: vendors.deliveryFlat,
      deliveryFreeOver: vendors.deliveryFreeOver,
      deliverySpeed: vendors.deliverySpeed,
      acceptsCod: vendors.acceptsCod,
    })
    .from(vendors)
    .where(and(eq(vendors.slug, slug), eq(vendors.status, "approved")))
    .limit(1);
  if (!row) return null;

  const [shelf, [counted], badges, ratings, recent, payments] = await Promise.all([
    /* The whole shelf, both shops: the page draws the refurbished apart. */
    publishedCatalog({ vendorId: row.id, limit: STORE_PAGE_PRODUCTS, condition: "any" }),
    db
      .select({ count: sql<number>`count(*)::int` })
      .from(products)
      .where(and(eq(products.vendorId, row.id), eq(products.status, "published"))),
    badgesFor(db, [row]),
    storeRatings(db, [row.id]),
    recentReviewsForStore(row.id),
    methodsForStores(db, [{ id: row.id, acceptsCod: row.acceptsCod }]),
  ]);
  const { vendorById, categoryById, scoreById } = await contextFor(db, shelf);

  /* Either language rather than none: a store that wrote only Arabic still
     says something on the English page. */
  const description = (locale === "ar" ? row.descriptionAr?.trim() || row.description?.trim() : row.description?.trim() || row.descriptionAr?.trim()) || null;
  return {
    store: {
      slug: row.slug,
      name: pick(locale, row.name, row.nameAr),
      description,
      logoUrl: row.logoUrl?.trim() || null,
      governorate: row.governorate,
      since: row.createdAt.toISOString(),
      products: Number(counted?.count ?? 0),
      rating: ratings.get(row.id) ?? null,
      badges: badges.get(row.id) ?? [],
      delivery: {
        flat: row.deliveryFlat,
        freeOver: row.deliveryFreeOver,
        speed: isDeliverySpeed(row.deliverySpeed) ? row.deliverySpeed : null,
        cashOnDelivery: row.acceptsCod,
      },
      payments: payments.get(row.id) ?? [],
    },
    products: shelf.map(product => shape(product, vendorById, categoryById, locale, scoreById)),
    reviews: recent,
  };
}

type CatalogRow = Awaited<ReturnType<typeof publishedCatalog>>[number];

function shape(
  row: CatalogRow,
  vendorById: Map<number, VendorNamed>,
  categoryById: Map<number, Named>,
  locale: LocalePick,
  scoreById: Map<number, ReviewScore> = new Map(),
): Product {
  const vendor = vendorById.get(row.vendorId);
  const category = row.categoryId === null ? undefined : categoryById.get(row.categoryId);
  const product = toStorefrontProduct(
    row,
    {
      vendorName: vendor?.name,
      vendorNameAr: vendor?.nameAr,
      vendorSlug: vendor?.slug,
      vendorBadges: vendor?.badges,
      vendorDeliverySpeed: vendor?.deliverySpeed,
      vendorDeliveryProvider: vendor?.deliveryProvider,
      vendorSubscriptionPercent: vendor?.subscriptionPercent ?? null,
      /* Checked on every read, because a permit expires on a date with nobody
         saving anything. See `Shared/inventory/discountLicence.ts`. */
      vendorDiscountLicence: vendor
        ? { number: vendor.discountLicenceNumber, expiresAt: vendor.discountLicenceExpiresAt }
        : null,
      categoryName: category?.name,
      categoryNameAr: category?.nameAr,
    },
    locale,
  );
  return {
    ...product,
    ...(vendor?.payments ? { payments: vendor.payments } : {}),
    reviewSummary: scoreById.get(row.id) ?? null,
    subcategory: subcategoryFor({
      department: product.productType,
      titles: [row.title, row.titleAr],
      tags: row.tags,
      type: valueOf(row.attributes ?? [], "type"),
      openings: [openingOf(row.description), openingOf(row.descriptionAr)],
    }),
  };
}

/**
 * A product with what its subcategory's filters may say of it
 * (`productFacts.ts`), for a subcategory's own shelf. Read from both
 * languages' names and descriptions, whichever the shopper reads, so a filter
 * finds the same products on either page.
 */
function withFacts(product: Product, row: CatalogRow): Product {
  const facts = factsFor({
    department: departmentSlugOf(product.productType),
    subcategory: product.subcategory,
    titles: [row.title, row.titleAr],
    tags: row.tags,
    openings: [openingOf(row.description), openingOf(row.descriptionAr)],
    attributes: row.attributes ?? [],
    options: product.options,
  });
  return facts ? { ...product, facts } : product;
}

/**
 * The words that put a product on some occasions, by their addresses: the
 * calendar's own (`Shared/commerce/occasions.ts`), and those of one NetLet
 * made or took over, while it takes what the stores tagged. An address that
 * names none adds no word, so it narrows to nothing rather than everything.
 */
async function occasionWords(db: NonNullable<Awaited<ReturnType<typeof getDb>>>, slugs: readonly string[]): Promise<Set<string>> {
  let curated: { slug: string; title: string; titleAr: string; status: string; includeTagged: boolean }[] = [];
  try {
    curated = await db
      .select({ slug: occasions.slug, title: occasions.title, titleAr: occasions.titleAr, status: occasions.status, includeTagged: occasions.includeTagged })
      .from(occasions)
      .where(and(inArray(occasions.slug, [...slugs]), ne(occasions.status, "draft")));
  } catch (error) {
    /* Before 0081 is pasted there is nothing curated, and the calendar stands. */
    if (!isMissingTable(error)) throw error;
  }
  const words = new Set<string>();
  for (const slug of slugs) {
    const row = curated.find(entry => entry.slug === slug);
    const calendar = occasionFromSlug(slug);
    const keys = row
      ? row.status === "published" && row.includeTagged ? curatedKeys(row) : null
      : calendar ? occasionKeys(calendar) : null;
    for (const word of keys ?? []) words.add(word);
  }
  return words;
}

export type ShelfQuery = {
  first?: number;
  collectionHandle?: string;
  subcategory?: string;
  locale?: LocalePick;
  condition?: Exclude<CatalogueCondition, "any">;
  /** Only what the shop may call a saving today, the deepest first. */
  onOffer?: boolean;
  /** Only these brands, as their sellers wrote them. */
  brands?: string[];
  /** Only what the stores tagged for these occasions, by their addresses. */
  occasions?: string[];
};

/**
 * The shelf.
 *
 * `collectionHandle` narrows to one category, by slug, because that is what
 * the department pages ask for. An unknown slug returns the whole catalog
 * rather than nothing — the same choice `categoryFromSlug` makes on the
 * client, and for the same reason: an empty page reads as a broken site.
 *
 * A subcategory, the savings, a brand and a season are each looked for over
 * the whole shelf (`publishedShelfIds`), and together they narrow together.
 */
export async function listProducts(options: ShelfQuery = {}): Promise<Product[]> {
  const db = await getDb();
  if (!db) return [];

  let department: { id: number; name: string } | undefined;
  /* A department the shop does not show (Grocery) is no department here: an
     address that names it reads as the whole shop, as an unknown one does. */
  if (options.collectionHandle && !hiddenFromShop(options.collectionHandle)) {
    const [row] = await db
      .select({ id: categories.id, name: categories.name })
      .from(categories)
      .where(eq(categories.slug, options.collectionHandle))
      .limit(1);
    department = row;
  }

  const condition = options.condition ?? "new";
  /* One of the department's subcategories; one it does not have narrows to
     nothing, and one with no department named is not asked. */
  const subcategory = options.subcategory && department ? { department: department.name, slug: options.subcategory } : null;
  if (subcategory && !findSubcategory(options.collectionHandle, subcategory.slug)) return [];
  const brands = options.brands?.length ? options.brands : null;
  if (subcategory || options.onOffer || brands || options.occasions?.length) {
    const tags = options.occasions?.length ? await occasionWords(db, options.occasions) : null;
    if (tags && !tags.size) return [];
    const ids = await publishedShelfIds({
      categoryId: department?.id,
      limit: options.first ?? 100,
      condition,
      ...(subcategory ? { subcategory } : {}),
      ...(options.onOffer ? { onOffer: true } : {}),
      ...(brands ? { brands } : {}),
      ...(tags ? { tags } : {}),
    });
    if (!ids.length) return [];
    const byId = new Map((await publishedCatalog({ ids, limit: ids.length, condition })).map(row => [row.id, row]));
    const rows = ids.flatMap(id => byId.get(id) ?? []);
    const { vendorById, categoryById, scoreById } = await contextFor(db, rows);
    return rows.map(row => {
      const product = shape(row, vendorById, categoryById, options.locale ?? "en", scoreById);
      return subcategory ? withFacts(product, row) : product;
    });
  }

  const rows = await publishedCatalog({ limit: options.first, categoryId: department?.id, condition });
  const { vendorById, categoryById, scoreById } = await contextFor(db, rows);
  return rows.map(row => shape(row, vendorById, categoryById, options.locale ?? "en", scoreById));
}

/** How many of the newest grocery products NetLet Groceries is handed. */
export const GROCERY_SHELF_LIMIT = 200;

/**
 * NetLet Groceries' shelf, on the owner's word: the app's home page has a
 * grocery button that switches to it, showing grocery products alone.
 *
 * Grocery is not one of the shop's departments (`Department.shop`), so its
 * products are shaped as the shop shapes them — on sale under no department
 * — and each one's aisle is answered beside them, by the same rule a
 * department's subcategory is (`subcategoryFor`: the seller's "Type", else
 * its words), keyed by the product's id. Only what the shop would show, the
 * newest first, new and never refurbished.
 */
export async function listGroceries(locale: LocalePick = "en"): Promise<{ products: Product[]; aisles: Record<string, string> }> {
  const db = await getDb();
  if (!db) return { products: [], aisles: {} };
  const [grocery] = await db.select({ id: categories.id, name: categories.name }).from(categories).where(eq(categories.slug, "grocery")).limit(1);
  if (!grocery) return { products: [], aisles: {} };
  const rows = await publishedCatalog({ limit: GROCERY_SHELF_LIMIT, categoryId: grocery.id, condition: "new" });
  const { vendorById, categoryById, scoreById } = await contextFor(db, rows);
  const aisles: Record<string, string> = {};
  const products = rows.map(row => {
    const product = shape(row, vendorById, categoryById, locale, scoreById);
    const aisle = subcategoryFor({
      department: "Grocery",
      titles: [row.title, row.titleAr],
      tags: row.tags,
      type: valueOf(row.attributes ?? [], "type"),
      openings: [openingOf(row.description), openingOf(row.descriptionAr)],
    });
    if (aisle) aisles[product.id] = aisle;
    return product;
  });
  return { products, aisles };
}

/**
 * Named products, in the order named, dropping any the shelf would not show —
 * a draft, a suspended store's. What a sponsored placement draws (3.3.15).
 */
export async function listProductsByIds(ids: number[], locale: LocalePick = "en", condition: CatalogueCondition = "any"): Promise<Product[]> {
  const db = await getDb();
  if (!db || ids.length === 0) return [];
  /* Both shops by default: what somebody saved, bagged or bought is found
     whichever it was sold as. A shelf of the new shop says so. */
  const rows = await publishedCatalog({ ids, limit: ids.length, condition });
  const { vendorById, categoryById, scoreById } = await contextFor(db, rows);
  const byId = new Map(rows.map(row => [row.id, row]));
  return ids.flatMap(id => {
    const row = byId.get(id);
    return row ? [shape(row, vendorById, categoryById, locale, scoreById)] : [];
  });
}

/** How many of a department's newest a product's related shelf is chosen from. */
const RELATED_FROM = 60;

/**
 * What a product's page draws under "You may also like": others of its kind
 * (`relatedProducts`), from its own shop — the refurbished section's for a
 * refurbished one. Its subcategory over the whole shelf first, its department
 * when that holds too few, and the newest for one filed nowhere, which only a
 * shared tag then relates. The page chose among the shop's newest two dozen,
 * so once a shop of rings had been imported a phone's page related nothing.
 */
export async function relatedTo(productId: number, locale: LocalePick = "en", limit = RELATED_SHOWN): Promise<Product[]> {
  const [product] = await listProductsByIds([productId], locale);
  if (!product) return [];
  const condition = conditionOf(product.attributes);
  const slug = departmentSlugOf(product.productType);
  const shelf = (subcategory?: string) => listProducts({ first: RELATED_FROM, locale, condition, ...(slug ? { collectionHandle: slug } : {}), ...(subcategory ? { subcategory } : {}) });
  const kind = slug && product.subcategory ? await shelf(product.subcategory) : [];
  const near = relatedProducts(product, kind, limit);
  if (near.length >= limit) return near;
  const seen = new Set(kind.map(entry => entry.id));
  return relatedProducts(product, [...kind, ...(await shelf()).filter(entry => !seen.has(entry.id))], limit);
}

/** One product by its slug, or null when nothing published answers to it. */
export async function getProductByHandle(
  handle: string,
  locale: LocalePick = "en",
): Promise<Product | null> {
  const db = await getDb();
  if (!db) return null;
  const row = await publishedProduct(handle);
  if (!row) return null;
  const { vendorById, categoryById, scoreById } = await contextFor(db, [row]);
  return shape(row, vendorById, categoryById, locale, scoreById);
}

/* ------------------------------------------------------------ departments --- */

export async function listCollections(first = 50, locale: LocalePick = "en"): Promise<Collection[]> {
  const db = await getDb();
  if (!db) return [];
  const rows = await db
    .select({ id: categories.id, slug: categories.slug, name: categories.name, nameAr: categories.nameAr })
    .from(categories)
    .orderBy(categories.position, categories.name)
    .limit(first);
  return rows.map(row => toStorefrontCollection(row, locale));
}

export async function getCollectionByHandle(
  handle: string,
  locale: LocalePick = "en",
): Promise<Collection | null> {
  const db = await getDb();
  if (!db) return null;
  const [row] = await db
    .select({ id: categories.id, slug: categories.slug, name: categories.name, nameAr: categories.nameAr })
    .from(categories)
    .where(eq(categories.slug, handle))
    .limit(1);
  return row ? toStorefrontCollection(row, locale) : null;
}

/* --------------------------------------------------------------- the bag --- */

/**
 * Cart ids are unguessable.
 *
 * The id is the only credential a guest cart has: anyone holding it can read
 * and change that bag. A serial would make every other shopper's cart a
 * decrement away.
 */
function newCartId(): string {
  return randomBytes(24).toString("base64url");
}

function money(amount: string) {
  return { amount, currencyCode: CURRENCY };
}

/** Sum decimal strings without going through a float on the way. */
function sumMinor(values: { amount: string; quantity: number }[]): string {
  return addMoney(...values.map(({ amount, quantity }) => multiplyMoney(amount, quantity)));
}

/**
 * Read a cart back with live prices.
 *
 * A line whose variant or product has since been unpublished is dropped
 * rather than shown: the shopper cannot buy it, and a cart row they cannot
 * remove the reason for is worse than one that quietly went away.
 *
 * **A personally agreed price is applied here, and the line still stores
 * none.** A grant is a fact about a shopper and a variant, so it is looked up
 * against `carts.userId` rather than written onto `cart_items` — which keeps
 * "a cart is a list of intentions and the price is whatever it costs when the
 * shopper looks" true, with the grant simply being part of what it costs for
 * that shopper. An anonymous bag has no owner and so has no grants.
 */
export async function getCart(cartId: string, skip: readonly string[] = []): Promise<Cart | null> {
  const db = await getDb();
  if (!db) return null;

  const [cart] = await db.select().from(carts).where(eq(carts.id, cartId)).limit(1);
  if (!cart) return null;

  const rows = await db
    .select({
      lineId: cartItems.id,
      quantity: cartItems.quantity,
      bundleId: cartItems.bundleId,
      /* The line's own discount code (0074), judged below like the price. */
      discountCodeId: cartItems.discountCodeId,
      /* Which door this line is going to (3.2.6). Null is the order's own. */
      addressId: cartItems.addressId,
      /* Which trip it takes (3.2.5), and what fast costs from its store. */
      deliveryChoice: cartItems.deliveryChoice,
      fastDeliveryFee: vendors.fastDeliveryFee,
      fastDeliverySpeed: vendors.fastDeliverySpeed,
      /* The regular trip's band, so checkout can say when each parcel comes. */
      vendorDeliverySpeed: vendors.deliverySpeed,
      productDeliverySpeed: products.deliverySpeed,
      variantId: productVariants.id,
      variantTitle: productVariants.title,
      price: productVariants.price,
      stock: productVariants.stock,
      preorderStock: productVariants.preorderStock,
      preorderReleaseAt: productVariants.preorderReleaseAt,
      unit: productVariants.unit,
      stepAmount: productVariants.stepAmount,
      productHandle: products.handle,
      productTitle: products.title,
      productTitleAr: products.titleAr,
      productId: products.id,
      /* Delivery is per seller (3.2.4), so the seller comes back with the
         line rather than being looked up again per group. */
      vendorId: vendors.id,
      vendorName: vendors.name,
      vendorNameAr: vendors.nameAr,
      vendorSlug: vendors.slug,
      deliveryFlat: vendors.deliveryFlat,
      deliveryFreeOver: vendors.deliveryFreeOver,
      /* Cash on delivery is decided per seller (3.2.2). */
      acceptsCod: vendors.acceptsCod,
      codCeiling: vendors.codCeiling,
      /* A member's price (4.1) and the permit an advertised saving needs. */
      memberPrice: productVariants.memberPrice,
      licenceNumber: vendors.discountLicenceNumber,
      licenceExpiresAt: vendors.discountLicenceExpiresAt,
    })
    .from(cartItems)
    .innerJoin(productVariants, eq(cartItems.variantId, productVariants.id))
    .innerJoin(products, eq(productVariants.productId, products.id))
    .innerJoin(vendors, eq(products.vendorId, vendors.id))
    .where(and(eq(cartItems.cartId, cartId), eq(products.status, "published"), eq(vendors.status, "approved")))
    .orderBy(cartItems.id);

  /*
   * The lines the shopper left out of this checkout (`Shared/commerce/
   * cartChoice.ts`): every line is still drawn, but what it costs to send,
   * what it comes to and whether cash is possible are of the chosen lines
   * alone — the figures the order will place. A set is chosen whole.
   */
  const skipped = skippedLineIds(
    rows.map(row => ({ lineId: String(row.lineId), bundleId: row.bundleId === null ? null : String(row.bundleId) })),
    skip,
  );
  const chosen = (lineId: number) => !skipped.has(String(lineId));

  const productIds = [...new Set(rows.map(row => row.productId))];
  const images = productIds.length
    ? await db
        .select({ productId: productImages.productId, url: productImages.url, altText: productImages.altText, kind: productImages.kind, posterUrl: productImages.posterUrl })
        .from(productImages)
        .where(inArray(productImages.productId, productIds))
        .orderBy(productImages.position, productImages.id)
    : [];
  const imageFor = new Map<number, { url: string; altText: string | null }>();
  for (const image of images) if (!imageFor.has(image.productId)) imageFor.set(image.productId, image);

  /* An agreed price is one of the reductions `shopperPrice` weighs: it holds while
     it is live, and the shelf price the moment the shelf is cheaper. */
  const agreed = await liveOffersFor(db, cart.userId, rows.map(row => row.variantId));
  /* An anonymous bag has no owner and so no membership, like no agreed price. */
  const member = await isMemberNow(db, cart.userId);

  /*
   * What the bundles in this basket make each line cost (3.3.11), by the same
   * function `placeOrder` uses. Two implementations of this is precisely how a
   * checkout summary comes to disagree with the bill.
   */
  const asLines = (list: typeof rows) => list.map(row => ({
    variantId: row.variantId,
    quantity: row.quantity,
    bundleId: row.bundleId,
  }));
  /* Over the chosen lines, as `placeOrder` prices them; a line left out is
     priced with the whole bag, as it would be on the day it is chosen. */
  const bundled = await bundlePricing(db, asLines(rows.filter(row => chosen(row.lineId))));
  const bundledAll = skipped.size ? await bundlePricing(db, asLines(rows)) : bundled;

  /*
   * The optional extras each line carries (3.1.2), priced from the catalog on
   * every read — `cart_item_addons` stores which, never what they cost, which
   * is the same rule that keeps a cart free of prices.
   */
  const lineIds = rows.map(row => row.lineId);
  const lengths = lineIds.length ? await warrantyLengthsReady(db) : false;
  const chosenAddons = lineIds.length
    ? await db
        .select({
          lineId: cartItemAddons.cartItemId,
          id: productAddons.id,
          kind: productAddons.kind,
          label: productAddons.label,
          labelAr: productAddons.labelAr,
          price: productAddons.price,
          warrantyMonths: lengths ? productAddons.warrantyMonths : sql<number | null>`null`,
        })
        .from(cartItemAddons)
        .innerJoin(productAddons, eq(productAddons.id, cartItemAddons.addonId))
        .where(inArray(cartItemAddons.cartItemId, lineIds))
        .orderBy(productAddons.position, productAddons.id)
    : [];

  /*
   * The shopper's address book, and which of them this basket points at
   * (3.2.6). Both empty for a guest — an anonymous bag has no owner, so it has
   * no book and the whole control is absent rather than broken.
   */
  const book = cart.userId ? await listAddresses(cart.userId) : [];
  const doors = new Map(book.map(address => [address.id, address]));

  const priced = rows.map(row => {
    /* One plan to a line on the read too, so a bag ticked twice before the
       rule — and the order placed from it — charge one, the first listed. */
    const extras = withOneWarranty(chosenAddons.filter(addon => addon.lineId === row.lineId), []);
    const inBundle = (chosen(row.lineId) ? bundled : bundledAll).get(row.variantId);
    /* `shopperPrice` is the one rule checkout uses too, so the bag cannot
       quote a figure the order then charges differently. */
    const price = shopperPrice({
      listPrice: row.price,
      bundlePrice: inBundle?.unitPrice ?? null,
      agreed: agreed.get(row.variantId) ?? null,
      memberPrice: memberPriceFor({
        member,
        listPrice: row.price,
        memberPrice: row.memberPrice,
        permitValid: discountAllowed({ number: row.licenceNumber, expiresAt: row.licenceExpiresAt }).allowed,
      }),
    });
    return {
      ...row,
      inBundle,
      charged: price.charged,
      reason: price.reason,
      extras,
      extrasTotal: addonsTotal(
        extras.map(addon => ({ id: addon.id, kind: addon.kind as AddonKind, label: addon.label, price: addon.price })),
        row.quantity,
      ),
    };
  });

  /*
   * Each line's own code (0074), by the one rule the order uses: of the line's
   * worth at the shopper's price, a store's code only while its permit is
   * valid, never on a set's line.
   */
  const verdicts = await judgeLineCodes(db, cart.userId, priced.map(row => ({
    key: row.lineId,
    codeId: row.discountCodeId,
    productId: row.productId,
    vendorId: row.vendorId,
    value: addMoney(multiplyMoney(row.charged, row.quantity), row.extrasTotal),
    inBundle: Boolean(row.inBundle),
    permitValid: discountAllowed({ number: row.licenceNumber, expiresAt: row.licenceExpiresAt }).allowed,
  })));
  const codeTaken = (lineId: number) => {
    const verdict = verdicts.get(lineId);
    return verdict?.ok ? verdict.amount : "0.000";
  };

  const items: CartItem[] = priced.map(row => ({
    lineId: String(row.lineId),
    /* Chosen for this checkout, and the set it was added as — so the bag's
       circle moves a set whole, as the rule does here. */
    chosen: chosen(row.lineId),
    bundleId: row.bundleId === null ? null : String(row.bundleId),
    variantId: String(row.variantId),
    productId: String(row.productId),
    productHandle: row.productHandle,
    productTitle: row.productTitle,
    productTitleAr: row.productTitleAr?.trim() || null,
    variantTitle: row.variantTitle,
    image: imageFor.get(row.productId) ?? null,
    unitPrice: money(row.charged),
    /* The shelf price beside it, but only when it is genuinely higher — this
       is the one place a shopper is shown what they are saving, because they
       asked for it. It is never `compareAtPrice`: that field drives the public
       strikethrough and the `−27%` badge, which are the machinery of an
       advertised claim and need a Ministry permit this does not. */
    agreedFrom: row.charged === row.price || row.inBundle ? null : money(row.price),
    priceReason: row.reason === "agreed" || row.reason === "member" || row.reason === "subscriber" ? row.reason : null,
    /* The agreed price was the store's own, sent to this cart (0094): the
       line says "Your price from the store" rather than "Your agreed price". */
    agreedByStore: row.reason === "agreed" && agreed.get(row.variantId)?.startedBy === "store",
    /* Named on the line, because a shopper who sees a lower figure should be
       able to see which set put it there. */
    bundleName: row.inBundle?.bundleName ?? null,
    /* Only a door still in the book: an address deleted since leaves the line
       going where the order goes, which is what `set null` already arranged. */
    destination: row.addressId && doors.has(row.addressId)
      ? { id: row.addressId, label: doors.get(row.addressId)!.label }
      : null,
    /* A line the shelf cannot cover is a pre-order (stock first, never
       split), and a pre-order's promise is its release date, not a band. */
    deliverySpeed: speedForLine(
      { preordered: row.stock < row.quantity && (row.preorderStock ?? 0) >= row.quantity },
      row.vendorDeliverySpeed,
      row.productDeliverySpeed,
    ),
    deliveryChoice: effectiveChoice(row.deliveryChoice, { fastFlat: row.fastDeliveryFee }),
    fastDelivery: offersFast({ fastFlat: row.fastDeliveryFee })
      ? { fee: money(row.fastDeliveryFee!), speed: isDeliverySpeed(row.fastDeliverySpeed) ? row.fastDeliverySpeed : null }
      : null,
    quantity: row.quantity,
    maxQuantity: Math.min(MAX_LINE_QUANTITY, maxQuantityFor({ stock: row.stock, preorderStock: row.preorderStock ?? 0, preorderReleaseAt: null })),
    vendor: { id: row.vendorId, name: row.vendorName, nameAr: row.vendorNameAr?.trim() || null, slug: row.vendorSlug },
    measure: { unit: row.unit as Measure["unit"], stepAmount: Number(row.stepAmount) },
    /* Both names, as a line carries both titles, so the bag reads in the
       page's language; a warranty plan says its length in each. */
    addons: row.extras.map(addon => ({
      id: String(addon.id),
      kind: addon.kind,
      label: addonTitle(addon, "en"),
      labelAr: addonTitle(addon, "ar"),
      price: money(addon.price),
      warrantyMonths: addon.kind === "warranty" ? addon.warrantyMonths ?? null : null,
    })),
    addonsTotal: row.extras.length ? money(row.extrasTotal) : null,
    /* The extras are part of what this line costs, so they are inside the
       line total rather than a figure somebody has to add up themselves. */
    lineTotal: money(addMoney(sumMinor([{ amount: row.charged, quantity: row.quantity }]), row.extrasTotal)),
    ...((verdict => verdict === undefined
      ? {}
      : verdict.ok
        ? { code: { code: verdict.code, amount: money(verdict.amount), fundedBy: verdict.fundedBy } }
        : { codeProblem: { code: verdict.code, reason: verdict.reason } })(verdicts.get(row.lineId))),
  }));

  /* What follows is of the chosen lines alone: what the order will place. */
  const going = priced.filter(row => chosen(row.lineId));
  const subtotal = addMoney(
    sumMinor(going.map(row => ({ amount: row.charged, quantity: row.quantity }))),
    ...going.map(row => row.extrasTotal),
  );
  const codeDiscount = addMoney("0.000", ...going.map(row => codeTaken(row.lineId)));
  /* A line's own code is money not spent with its store, so it does not count
     toward that store's free delivery — the order's rule. */
  const quoted = deliveryFor(going.map(row => ({ ...row, codeTaken: codeTaken(row.lineId) })), doors);
  /* Waived the way checkout waives it (4.1), so the bag shows what the order will charge. */
  const minimum = member ? await freeDeliveryOver(db) : null;
  const quote = member ? waiveDelivery(quoted, subtractMoney(subtotal, codeDiscount), minimum) : { ...quoted, waived: "0.000" };
  /* Whether every trip on this bag is NetLet's to carry, fast included (4.1):
     the line's Fast choice then says "free" rather than a fee nobody pays. */
  const memberFree = member && (minimum === null || compareMoney(subtractMoney(subtotal, codeDiscount), minimum) >= 0);
  /* Each store's day and time (0085), by the one reader the order asks too. */
  const slots = await storeSlotsFor(db, cartId, skip);
  /* Tax, added at checkout (0087): each chosen line's own, on what it costs
     less its own code — the reader the order asks, so the Tax line here is
     the figure the order freezes. Off, and before 0087, it is nothing. */
  const taxed = await taxForLines(db, going.map(row => ({
    productId: row.productId,
    lineTotal: subtractMoney(addMoney(sumMinor([{ amount: row.charged, quantity: row.quantity }]), row.extrasTotal), codeTaken(row.lineId)),
  })));
  /* One row per seller, so the COD rules line up with the delivery groups. */
  const rules = new Map(going.map(row => [row.vendorId, { accepts: row.acceptsCod, ceiling: row.codCeiling }]));
  /* How the basket can be paid: what each store takes, and what every store
     being checked out takes together (`sharedMethods`), in the bag's order. */
  const storeRows = [...new Map(rows.map(row => [row.vendorId, row])).values()];
  const methodsById = await methodsForStores(db, storeRows.map(row => ({ id: row.vendorId, acceptsCod: row.acceptsCod })));
  const goingStores = [...new Set(going.map(row => row.vendorId))].map(vendorId => ({ vendorId, methods: methodsById.get(vendorId) ?? [] }));
  const together = sharedMethods(goingStores);
  const differing = together.differs ? storeRows.find(row => row.vendorId === together.differs!.vendorId) : undefined;

  return {
    id: cart.id,
    // NetLet checks out on NetLet. There is no external host to hand the
    // shopper to any more, so this is a path the client navigates to.
    checkoutUrl: "/checkout",
    items,
    itemCount: items.reduce((count, item) => count + item.quantity, 0),
    chosenCount: items.reduce((count, item) => count + (item.chosen ? item.quantity : 0), 0),
    subtotal: money(subtotal),
    /*
     * Whether this is a basket somebody forgot (3.1.17). Resolved on the read
     * rather than sent by a job, because there is no scheduler and no mail
     * provider — a reminder that depends on a cron nobody runs is a dead
     * feature that looks finished.
     */
    recovery: recoveryFor({ updatedAt: cart.updatedAt, itemCount: items.reduce((n, item) => n + item.quantity, 0) }),
    /* Whether the one payment method NetLet can take today is available on
       this basket, and if not, which seller refused and why. */
    cod: codAvailability(
      quote.perVendor.map(row => ({
        vendorName: row.vendorName,
        goods: row.goods,
        rule: {
          accepts: rules.get(row.vendorId ?? -1)?.accepts ?? true,
          ceiling: rules.get(row.vendorId ?? -1)?.ceiling ?? null,
        },
      })),
      await featureOn("cashOnDelivery"),
    ),
    addresses: book.map(address => ({ id: address.id, label: address.label })),
    delivery: {
      perVendor: quote.perVendor.map(row => ({
        vendorId: row.vendorId,
        vendorName: row.vendorName,
        /* Both names, for the reason a line carries both titles: the bag has
           no language, and the page picks. */
        vendorNameAr: rows.find(line => line.vendorId === row.vendorId)?.vendorNameAr?.trim() || null,
        destinationLabel: row.destinationLabel ?? null,
        ...(row.choice === "fast" ? { choice: "fast" as const } : {}),
        goods: money(row.goods),
        fee: money(row.fee),
        free: row.free,
        toFree: row.toFree === null ? null : money(row.toFree),
      })),
      total: money(quote.total),
      memberWaived: quote.waived !== "0.000" ? money(quote.waived) : null,
      memberFree,
    },
    codeDiscount: toFils(codeDiscount) > 0n ? money(codeDiscount) : null,
    /* Below the subtotal and delivery, and in the total (0087). */
    tax: toFils(taxed.total) > 0n ? { amount: money(taxed.total), ratePercent: taxed.rules.ratePercent } : null,
    total: money(addMoney(subtractMoney(subtotal, codeDiscount), quote.total, taxed.total)),
    stores: storeDeliveries(items, slots, new Map(rows.map(row => [row.vendorId, { flat: row.deliveryFlat, freeOver: row.deliveryFreeOver }]))),
    slotsReady: slots.ready,
    payments: {
      stores: storeRows.map(row => ({ vendorId: row.vendorId, methods: methodsById.get(row.vendorId) ?? [] })),
      shared: together.methods,
      differs: differing
        ? { vendorId: differing.vendorId, vendorName: differing.vendorName, vendorNameAr: differing.vendorNameAr?.trim() || null }
        : null,
      /* The ways this basket can really be paid online now, or null. */
      online: await onlineOffer(),
    },
  };
}

/**
 * Each store's delivery as one row (migration 0085): the trip and the door
 * its lines share — or `mixed` when lines set one by one before differ — and
 * the days `storeSlotsFor` decided, the reader the order uses.
 */
function storeDeliveries(
  items: CartItem[],
  slots: StoreSlots,
  rules: Map<number, { flat: string | null; freeOver: string | null }>,
): CartStoreDelivery[] {
  /* A fee that is blank, rubbish or zero is free, `quoteDelivery`'s rule. */
  const fee = (value: string | null | undefined) =>
    value && /^\d+(\.\d{1,3})?$/.test(value.trim()) && toFils(value.trim()) > 0n ? money(value.trim()) : null;
  const byStore = new Map<number, CartItem[]>();
  for (const item of items) {
    const id = item.vendor?.id;
    if (id == null) continue;
    byStore.set(id, [...(byStore.get(id) ?? []), item]);
  }
  return [...byStore].map(([vendorId, lines]) => {
    const choices = new Set(lines.map(line => line.deliveryChoice ?? "regular"));
    const doors = new Set(lines.map(line => line.destination?.id ?? null));
    const found = slots.stores.get(vendorId);
    return {
      vendorId,
      choice: choices.size === 1 ? [...choices][0] : "mixed",
      fast: lines.find(line => line.fastDelivery)?.fastDelivery ?? null,
      standard: { fee: fee(rules.get(vendorId)?.flat), freeOver: fee(rules.get(vendorId)?.freeOver) },
      addressId: doors.size === 1 ? [...doors][0] : "mixed",
      days: found?.days ?? [],
      slot: found?.slot ?? null,
      slotState: found?.state ?? "unset",
    };
  });
}

/**
 * Group the priced lines into parcels and ask what each costs to deliver.
 *
 * A parcel is a seller **and a destination** (3.2.6): two doors are two
 * journeys out of one warehouse, and charging once for both would hand a
 * seller's van out for free. The fold itself is pure and lives in
 * `Shared/commerce/delivery.ts`, so the case worth checking — one seller, two
 * doors, and a threshold their combined total would have cleared — can be
 * exercised without a database.
 */
function deliveryFor(
  rows: {
    vendorId: number; vendorName: string; deliveryFlat: string | null; deliveryFreeOver: string | null;
    fastDeliveryFee?: string | null; deliveryChoice?: string | null;
    charged: string; quantity: number; extrasTotal?: string; addressId?: number | null;
    /** What the line's own code takes off (0074). */
    codeTaken?: string;
  }[],
  doors: Map<number, { label: string }>,
) {
  const rules = new Map<number | null, DeliveryRule>();
  for (const row of rows) rules.set(row.vendorId, { flat: row.deliveryFlat, freeOver: row.deliveryFreeOver, fastFlat: row.fastDeliveryFee ?? null });

  const lines: DestinedLine[] = rows.map(row => {
    /* The extras count toward a seller's free-delivery threshold: they are
       money spent with that seller, the same as an agreed price is. */
    const value = subtractMoney(addMoney(multiplyMoney(row.charged, row.quantity), row.extrasTotal ?? "0.000"), row.codeTaken ?? "0.000");
    const destinationId = row.addressId && doors.has(row.addressId) ? row.addressId : null;
    return {
      vendorId: row.vendorId,
      vendorName: row.vendorName,
      destinationId,
      destinationLabel: destinationId ? doors.get(destinationId)!.label : null,
      value,
      choice: row.deliveryChoice === "fast" ? "fast" : "regular",
    };
  });

  return quoteDelivery(groupForDelivery(lines, rules));
}

/**
 * A line as the client asks for it.
 *
 * `addonIds` are the optional extras the shopper ticked (3.1.2) — ids only,
 * because the price comes from the catalog and anything the client says about
 * money is discarded.
 */
type Line = { variantId: string; quantity: number; addonIds?: string[]; bundleId?: number };

/**
 * Only a buyable variant may enter a cart.
 *
 * Checked here rather than trusted from the client, because the variant id
 * arrives from the browser and "add a variant of an unpublished product" is
 * otherwise a valid request.
 */
async function buyableVariantIds(
  db: NonNullable<Awaited<ReturnType<typeof getDb>>>,
  ids: number[],
): Promise<Set<number>> {
  if (!ids.length) return new Set();
  const rows = await db
    .select({ id: productVariants.id })
    .from(productVariants)
    .innerJoin(products, eq(productVariants.productId, products.id))
    .innerJoin(vendors, eq(products.vendorId, vendors.id))
    .where(
      and(
        inArray(productVariants.id, ids),
        eq(products.status, "published"),
        eq(vendors.status, "approved"),
      ),
    );
  return new Set(rows.map(row => row.id));
}

/**
 * Which of the sets the lines name actually hold that line's variant, as
 * `bundleId:variantId`. A bundle id arrives from the browser like the variant
 * does, so it is read back rather than trusted.
 */
async function bundlesHolding(
  db: NonNullable<Awaited<ReturnType<typeof getDb>>>,
  lines: { variantId: number; bundleId: number | null }[],
): Promise<Set<string>> {
  const ids = [...new Set(lines.map(line => line.bundleId).filter((id): id is number => id !== null))];
  if (!ids.length) return new Set();
  const rows = await db
    .select({ bundleId: bundleItems.bundleId, variantId: bundleItems.variantId })
    .from(bundleItems)
    .where(inArray(bundleItems.bundleId, ids));
  return new Set(rows.map(row => `${row.bundleId}:${row.variantId}`));
}

/** Puts lines in a bag, and answers which variants went in. */
async function putLines(
  db: NonNullable<Awaited<ReturnType<typeof getDb>>>,
  cartId: string,
  lines: Line[],
): Promise<number[]> {
  const put: number[] = [];
  const wanted = lines
    .map(line => ({
      variantId: Number(line.variantId),
      quantity: line.quantity,
      addonIds: (line.addonIds ?? []).map(Number).filter(Number.isInteger),
      bundleId: line.bundleId ?? null,
    }))
    .filter(line => Number.isInteger(line.variantId) && line.quantity > 0);
  const buyable = await buyableVariantIds(db, wanted.map(line => line.variantId));
  const sets = await bundlesHolding(db, wanted);

  for (const line of wanted) {
    if (!buyable.has(line.variantId)) continue;
    /* A set that does not hold this variant — or does not exist — puts it in
       the bag as a plain line. It reached the foreign key as a 500 before. */
    if (line.bundleId !== null && !sets.has(`${line.bundleId}:${line.variantId}`)) line.bundleId = null;
    // Adding the same variant twice adds to the line rather than growing a
    // second one — which is what the composite unique is for.
    const [row] = await db
      .insert(cartItems)
      .values({ cartId, variantId: line.variantId, quantity: line.quantity, bundleId: line.bundleId })
      .onConflictDoUpdate({
        target: [cartItems.cartId, cartItems.variantId],
        /* Adding a bundled line over a plain one marks it as bundled; adding a
           plain one over a bundled line leaves the bundle alone, because the
           set is still in the basket and buying another of one member should
           not cancel it. */
        set: {
          quantity: sql`least(${cartItems.quantity} + ${line.quantity}, ${MAX_LINE_QUANTITY})`,
          bundleId: line.bundleId ?? sql`${cartItems.bundleId}`,
          updatedAt: new Date(),
        },
      })
      .returning({ id: cartItems.id });
    if (row) put.push(line.variantId);

    if (line.addonIds.length === 0 || !row) continue;

    /*
     * Only extras this product actually offers, so an id from another seller's
     * listing cannot be attached to this line — the same reason the price is
     * read here rather than taken from the caller.
     */
    const offered = withOneWarranty(await db
      .select({ id: productAddons.id, kind: productAddons.kind })
      .from(productAddons)
      .innerJoin(productVariants, eq(productVariants.productId, productAddons.productId))
      .where(and(inArray(productAddons.id, line.addonIds), eq(productVariants.id, line.variantId))), line.addonIds);

    if (offered.length === 0) continue;
    /* A plan chosen for a line already holding another replaces it: one
       warranty to a line, whichever press brought the line in. */
    const plan = offered.find(addon => addon.kind === "warranty");
    if (plan) {
      await db.delete(cartItemAddons).where(and(
        eq(cartItemAddons.cartItemId, row.id),
        ne(cartItemAddons.addonId, plan.id),
        inArray(cartItemAddons.addonId, db.select({ id: productAddons.id }).from(productAddons).where(eq(productAddons.kind, "warranty"))),
      ));
    }
    /* Ticking the same extra twice is one extra: the unique index decides, so
       two tabs cannot both attach it. */
    await db
      .insert(cartItemAddons)
      .values(offered.map(addon => ({ cartItemId: row.id, addonId: addon.id })))
      .onConflictDoNothing();
  }
  return put;
}

export async function createCart(lines: Line[], userId?: number | null, skip: readonly string[] = []): Promise<Cart | null> {
  const db = await getDb();
  if (!db) return null;
  const id = newCartId();
  await db.insert(carts).values({ id, userId: userId ?? null });
  /* Each store whose product went in hears of it, once per cart and product
     (`tellCartAdd`, which never throws into the add). */
  await tellCartAdd(id, await putLines(db, id, lines));
  return getCart(id, skip);
}

export async function addCartLines(cartId: string, lines: Line[], skip: readonly string[] = []): Promise<Cart | null> {
  const db = await getDb();
  if (!db) return null;
  const [cart] = await db.select({ id: carts.id }).from(carts).where(eq(carts.id, cartId)).limit(1);
  if (!cart) return null;
  const put = await putLines(db, cartId, lines);
  await db.update(carts).set({ updatedAt: new Date() }).where(eq(carts.id, cartId));
  await tellCartAdd(cartId, put);
  return getCart(cartId, skip);
}

export async function updateCartLines(
  cartId: string,
  lines: { lineId: string; quantity: number }[],
  skip: readonly string[] = [],
): Promise<Cart | null> {
  const db = await getDb();
  if (!db) return null;
  for (const line of lines) {
    const lineId = Number(line.lineId);
    if (!Number.isInteger(lineId) || line.quantity < 1) continue;
    // Scoped by cartId as well as line id: a line id from another shopper's
    // cart must not be editable by guessing it.
    await db
      .update(cartItems)
      .set({ quantity: line.quantity, updatedAt: new Date() })
      .where(and(eq(cartItems.id, lineId), eq(cartItems.cartId, cartId)));
  }
  return getCart(cartId, skip);
}

export async function removeCartLines(cartId: string, lineIds: string[], skip: readonly string[] = []): Promise<Cart | null> {
  const db = await getDb();
  if (!db) return null;
  const ids = lineIds.map(Number).filter(Number.isInteger);
  if (ids.length) {
    await db.delete(cartItems).where(and(inArray(cartItems.id, ids), eq(cartItems.cartId, cartId)));
  }
  return getCart(cartId, skip);
}

/**
 * Choose the trip one line takes (3.2.5). Scoped by the cart, like every other
 * write to a bag, so a guessed line id edits nothing. Fast on a store that
 * offers no fast trip is stored as asked and read as regular
 * (`effectiveChoice`), so a store adding a fast fee later does not change a
 * line nobody touched.
 */
export async function setLineDeliveryChoice(cartId: string, lineId: string, choice: "regular" | "fast", skip: readonly string[] = []): Promise<Cart | null> {
  const db = await getDb();
  if (!db) return null;
  const id = Number(lineId);
  if (Number.isInteger(id)) {
    await db.update(cartItems).set({ deliveryChoice: choice }).where(and(eq(cartItems.id, id), eq(cartItems.cartId, cartId)));
  }
  return getCart(cartId, skip);
}

/**
 * Put a discount code on one line of the bag, or say why it does not fit
 * (migration 0074).
 *
 * The code is written and the bag read back through `getCart`, which judges
 * every line's code by the rule the order uses — so the answer is the bag's
 * own verdict on this line, priced as checkout will price it, rather than a
 * second implementation of the line's worth. A refusal puts the line's
 * earlier code back, so a mistyped code never knocks off one that worked.
 */
export async function setLineCode(
  cartId: string,
  lineId: string,
  typed: string,
  skip: readonly string[] = [],
): Promise<{ ok: true; cart: Cart } | { ok: false; reason: string }> {
  const db = await getDb();
  if (!db) return { ok: false, reason: "voucher.unknown" };
  const id = Number(lineId);
  const [line] = Number.isInteger(id)
    ? await db
        .select({ id: cartItems.id, previous: cartItems.discountCodeId, userId: carts.userId })
        .from(cartItems)
        .innerJoin(carts, eq(carts.id, cartItems.cartId))
        .where(and(eq(cartItems.id, id), eq(cartItems.cartId, cartId)))
        .limit(1)
    : [];
  if (!line) return { ok: false, reason: "voucher.noLine" };

  const found = await codeByText(db, typed, line.userId);
  if ("refused" in found) return { ok: false, reason: found.refused };

  await db.update(cartItems).set({ discountCodeId: found.found.id }).where(eq(cartItems.id, id));
  const cart = await getCart(cartId, skip);
  const drawn = cart?.items.find(item => item.lineId === String(id));
  if (cart && drawn?.code) return { ok: true, cart };

  await db.update(cartItems).set({ discountCodeId: line.previous }).where(eq(cartItems.id, id));
  return { ok: false, reason: drawn?.codeProblem?.reason ?? "voucher.noLine" };
}

/** Take a line's code off; the line is its price again. */
export async function clearLineCode(cartId: string, lineId: string, skip: readonly string[] = []): Promise<Cart | null> {
  const db = await getDb();
  if (!db) return null;
  const id = Number(lineId);
  if (Number.isInteger(id)) {
    await db.update(cartItems).set({ discountCodeId: null }).where(and(eq(cartItems.id, id), eq(cartItems.cartId, cartId)));
  }
  return getCart(cartId, skip);
}

