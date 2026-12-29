/**
 * Placing an order, and reading orders back.
 *
 * The arithmetic is not here — `Shared/commerce/order.ts` does that, purely,
 * so what a shopper is charged and what a vendor is owed can be argued with in
 * a test rather than discovered in production. What is here is the part that
 * needs a database: reading live prices one last time, taking the stock, and
 * writing the whole thing or none of it.
 *
 * Outside `db.ts` for the reason `profile.ts` and `rateLimit.ts` are: functions
 * inside `db.ts` call its module-local `getDb`, which nothing outside can
 * redirect, so they cannot be tested against a real database.
 */
import { cleanParts, composeAddressLine, latinDigits, missingParts, partsProblems, type AddressParts } from "../../../Shared/commerce/kuwaitAddress.js";
import { and, desc, eq, gte, inArray, isNull, lte, sql, type SQL } from "drizzle-orm";
import { outer } from "./sqlRefs.js";
import { likeContains, searchWords } from "../../../Shared/likePattern.js";
import { DESK_PREVIEW, DESK_VIEWS, MAX_DESK_EXPORT, MAX_DESK_MOVE, MAX_DESK_SEARCH, deskPreview, deskStage, isBehind, isDeskView, referenceKey, toPackCount, type DeskMove, type DeskStage, type DeskView } from "../../../Shared/commerce/sellerDesk.js";
import {
  cartItemAddons,
  cartItems,
  carts,
  couriers,
  orderItemAddons,
  orderItems,
  orders,
  discountRedemptions,
  giftCardUses,
  pointEntries,
  priceOffers,
  productAddons,
  productImages,
  productVariants,
  products,
  returnRequests,
  reviews,
  vendors,
} from "../../database/schema.js";
import { returnStateFor } from "../../../Shared/commerce/returns.js";
import { blocksNewReturn } from "../../../Shared/commerce/returnRequests.js";
import { skippedLineIds } from "../../../Shared/commerce/cartChoice.js";
import { freezeSlots, slotsForOrders, storeSlotsFor } from "./deliverySlots.js";
import { eligibilityFor } from "../../../Shared/commerce/reviews.js";
import {
  draftOrder,
  orderReference,
  refusalFor,
  sliceByVendor,
  type OrderRefusal,
  type PriceableLine,
} from "../../../Shared/commerce/order.js";
import type { Pool } from "../../../Shared/commerce/preorder.js";
import { nextStates } from "../../../Shared/commerce/fulfilment.js";
import { orderProgress, type OrderProgress } from "../../../Shared/commerce/orderProgress.js";
import {
  dayBounds, filterOrders, ORDER_SCAN_CEILING, orderYears, storesOf, type OrderCounts, type OrderFilterSet,
} from "../../../Shared/commerce/orderFilters.js";
import { kuwaitDay } from "../../../Shared/kuwaitDay.js";
import { shopperCancelState, type CancelRefusal } from "../../../Shared/commerce/orderCancel.js";
import { stepsForOrder, type OrderTrack } from "../../../Shared/commerce/orderTracking.js";
import { lastAttemptsForShopper } from "./deliveryAttempts.js";
import { isDeliverySpeed, speedForLine } from "../../../Shared/commerce/deliverySpeed.js";
import { mayMoveLine } from "../../../Shared/commerce/netletFulfilment.js";
import { clampPage, clampPageSize, offsetFor, type Page } from "../../../Shared/pagination.js";
import { assertCan, type Actor } from "../../../Shared/inventory/permissions.js";
import { shopperPrice } from "../../../Shared/commerce/shopperPrice.js";
import { memberPriceFor, waiveDelivery } from "../../../Shared/commerce/membership.js";
import { discountAllowed } from "../../../Shared/inventory/discountLicence.js";
import { effectiveChoice, freezeDelivery, groupForDelivery, quoteDelivery, type DeliveryQuote, type DeliveryRule } from "../../../Shared/commerce/delivery.js";
import { freezeDestination, type DestinedLine } from "../../../Shared/commerce/addresses.js";
import { massGramsFor, type SellUnit } from "../../../Shared/commerce/units.js";
import { destinationsForCart } from "./addresses.js";
import { codAvailability, COD_DEFAULT } from "../../../Shared/commerce/payment.js";
import { FILS_PER_POINT, pointsSpendableOn, spendValue } from "../../../Shared/commerce/referral.js";
import { addonTitle, addonsTotal, withOneWarranty, type AddonKind } from "../../../Shared/commerce/addons.js";
import { giftCardPayment, settle } from "../../../Shared/commerce/vouchers.js";
import { bundlePricing } from "./bundles.js";
import { judgeLineCodes, releaseLineCodes } from "./lineCodes.js";
import type { LineCodeRefusal } from "../../../Shared/commerce/lineCodes.js";
import { isOnlineMethod, type OnlineMethod } from "../../../Shared/commerce/onlinePayment.js";
import { refundTestPayment } from "./onlinePayments.js";
import { onlineMethodsFor } from "./storePayments.js";
import { isGatewayPaid, isPlaced, wasPlaced } from "./paymentStatus.js";
import { askRefundOfCancelled, sendRefundQuietly } from "./paymentRefunds.js";
import { storedLeftIn, storedOwedAfterReturns } from "./returnRefunds.js";
import { claimRedemption, quoteVoucher, recordGiftCardUse, refundGiftCard, returnRedemption, spendGiftCard, stampRedemption } from "./vouchers.js";
import { addMoney, multiplyMoney, subtractMoney, toFils } from "../../../Shared/money.js";
import { liveOffersFor, markOffersUsed } from "./offers.js";
import { freeDeliveryOver, isMemberNow } from "./membership.js";
import { balanceFor, creditReferralCommissions, extendReferralHold, productReferrers, qualifyReferral, returnPoints, takePoints } from "./referral.js";
import { getDb } from "./db.js";
import { stillOwedFor, storedValueOverFor } from "./owed.js";
import { issueInvoice, issueQuietly } from "./invoices.js";
import { affiliateQuietly, creditAffiliate } from "./affiliates.js";
import { withAffiliateShares } from "../../../Shared/commerce/affiliate.js";
import { featureOn } from "./features.js";
import { freezeLineTaxes, taxForLines } from "./tax.js";
import { holdClaimsFor, markClaimsBought } from "./wishlists.js";
import type { HeldClaim } from "../../../Shared/commerce/wishlist.js";
import { tellLineCancelled, tellOrderMoved, tellOrderPlaced, withProductAlerts } from "./notifications.js";
import { alertIfRiskyOrder, alertIfRiskyReferral } from "./fraud.js";
import { isKept, type StillOwed } from "../../../Shared/commerce/collection.js";
import { pinProblem, storedPin, type Pin } from "../../../Shared/commerce/geo.js";
import { returnWindowDays } from "./settings.js";
import { orderAddonFields, orderItemAddonsBefore0083, warrantyLengthsReady, withoutLength } from "./warrantyLengths.js";

type Db = NonNullable<Awaited<ReturnType<typeof getDb>>>;

export type PlaceOrderDetails = {
  /** Null for an account made with a phone alone, until it adds an email. */
  email: string | null;
  /**
   * The bag's lines left out of this checkout (`cartChoice.ts`): the order is
   * of the rest, and only the lines it is of leave the bag.
   */
  skip?: readonly string[];
  userId?: number | null;
  contactName?: string | null;
  contactPhone?: string | null;
  deliveryZoneId?: string | null;
  addressLine?: string | null;
  addressNotes?: string | null;
  /** Exactly where, if a pin was dropped (3.2.7). */
  pin?: Pin | null;
  /**
   * Area, block, street, house… (`kuwaitAddress.ts`). When given, the line is
   * composed from them and they are frozen on the order beside it.
   */
  addressParts?: AddressParts | null;
  /**
   * The standing order placing this (3.1.19): which one, and the saving on its
   * variant. Set only by the subscription run, never from a request — the
   * checkout router has no field that reaches it.
   */
  subscription?: { id: number; variantId: number; percent: number } | null;
  /**
   * Delivery is **computed here, never passed in**.
   *
   * It used to be a parameter, on the honest grounds that there was no rate
   * card to compute it from. There is one now — each seller's own fee, per
   * `Shared/commerce/delivery.ts` — and taking the figure from the caller
   * would be letting whoever posts the order set their own postage. The same
   * reason the line prices are read one last time here rather than trusted
   * from the basket that was priced a moment ago.
   */
  /**
   * How the shopper says they will pay (3.2.2). Only `cod` today.
   *
   * The order is written `pending_payment` whatever this says: cash has not
   * changed hands at checkout, and recording it as paid would put revenue in
   * the finance panel that nobody has collected.
   */
  paymentMethod?: string | null;
  /**
   * Placed to be paid online (`onlineOrder.ts`): the order holds its goods as
   * `awaiting_payment` and nobody is told of it until the money arrives. Only
   * the router sets it, once a gateway can be asked and 0099 is in.
   */
  awaitsPayment?: boolean;
  /**
   * Product links the shopper arrived through (3.1.14, 3.7): a product's id
   * and the code on its address. Only a claim: a line earns its sharer NetLet
   * points only when the code names a member of the affiliate programme who is
   * not the buyer, and the rate is frozen beside who shared it. (An order-level
   * affiliate code, the old programme's `?aff=` on any page, is no longer
   * read; one opened on a product page arrives here as that product's link.)
   */
  productReferrals?: { productId: string; code: string }[];
  /**
   * Presents this device claimed off somebody's list while signed out, so the
   * ones in this order are marked bought (`markClaimsBought`).
   */
  giftClaims?: HeldClaim[];
  /**
   * Whether to spend the shopper's loyalty points on this order (3.1.15).
   *
   * A yes-or-no rather than a number, because the balance is the server's to
   * know: a figure passed in would be a figure to check, and the only answer
   * that check could give is the one read here anyway. How much it covers is
   * capped at the order — points are a discount, not a deposit.
   */
  usePoints?: boolean;
  /**
   * A discount code or a gift card the shopper typed (3.2.3).
   *
   * One field for both, because somebody holding a code does not necessarily
   * know which kind it is, and the shop can answer that itself. What it is
   * worth is decided here, against the catalog, at the last moment.
   */
  voucherCode?: string | null;
  /** A gift card from its own box, beside a discount in `voucherCode`. */
  giftCardCode?: string | null;
};

/** Thrown with a message key, so the client says it in the shopper's language. */
export class OrderRefused extends Error {
  constructor(public readonly reason: OrderRefusal | "order.outOfStock" | "order.noCart" | "order.nothingChosen" | "order.slotGone" | "order.cartChanged") {
    super(reason);
    this.name = "OrderRefused";
  }
}

/**
 * The basket, priced against the catalog as it stands right now.
 *
 * Deliberately the same conditions the storefront sells under — published
 * product, approved vendor — because a line that has become unbuyable since it
 * went in the basket must not be sold. It is dropped rather than errored, the
 * same way `getCart` drops it, and `refusalFor` then refuses an order that has
 * nothing left in it.
 */
async function priceableLines(
  db: Db,
  cartId: string,
  userId: number | null | undefined,
  /* A standing order's saving on its one variant (3.1.19), decided by the run
     against the store's permit a moment ago. */
  subscription?: { variantId: number; percent: number },
  /* What the shopper left out of this checkout (`cartChoice.ts`): those lines
     are not priced, delivered or placed, and stay in the bag. A set whole. */
  skip: readonly string[] = [],
): Promise<{
  lines: PriceableLine[];
  /** The bag's lines this order is of, so placing it takes those alone out of the bag. */
  cartLineIds: number[];
  offerIds: number[];
  delivery: DeliveryQuote;
  cod: ReturnType<typeof codAvailability>;
  /** Placed by a member (4.1), and what of their delivery NetLet carries. */
  member: boolean;
  deliveryWaived: string;
  /** Lines whose own code no longer applies (0074), and why. */
  codeProblems: { lineId: number; code: string; reason: LineCodeRefusal }[];
}> {
  const read = await db
    .select({
      lineId: cartItems.id,
      /* The line's own discount code (0074), judged below like a price. */
      discountCodeId: cartItems.discountCodeId,
      variantId: productVariants.id,
      productId: products.id,
      vendorId: vendors.id,
      vendorName: vendors.name,
      quantity: cartItems.quantity,
      bundleId: cartItems.bundleId,
      /* Which door this line goes to (3.2.6); null is the order's own. */
      addressId: cartItems.addressId,
      /* Which trip (3.2.5), and whether its store offers fast at all. */
      deliveryChoice: cartItems.deliveryChoice,
      fastDeliveryFee: vendors.fastDeliveryFee,
      unitPrice: productVariants.price,
      productTitle: products.title,
      variantTitle: productVariants.title,
      sku: productVariants.sku,
      stock: productVariants.stock,
      preorderStock: productVariants.preorderStock,
      preorderReleaseAt: productVariants.preorderReleaseAt,
      /* What it takes to carry it (2.2, 3.4.14). The size class is the
         seller's declaration on the product; the weight is derived from the
         unit it is sold in, and only where that unit is a mass. */
      sizeClass: products.sizeClass,
      unit: productVariants.unit,
      stepAmount: productVariants.stepAmount,
      deliveryFlat: vendors.deliveryFlat,
      deliveryFreeOver: vendors.deliveryFreeOver,
      acceptsCod: vendors.acceptsCod,
      codCeiling: vendors.codCeiling,
      vendorPercent: vendors.commissionPercent,
      vendorFixed: vendors.commissionFixed,
      productPercent: products.commissionPercent,
      productFixed: products.commissionFixed,
      /* A member's price (4.1) and the permit it needs, read at the last moment like the price. */
      memberPrice: productVariants.memberPrice,
      licenceNumber: vendors.discountLicenceNumber,
      licenceExpiresAt: vendors.discountLicenceExpiresAt,
    })
    .from(cartItems)
    .innerJoin(productVariants, eq(cartItems.variantId, productVariants.id))
    .innerJoin(products, eq(productVariants.productId, products.id))
    .innerJoin(vendors, eq(products.vendorId, vendors.id))
    .where(
      and(
        eq(cartItems.cartId, cartId),
        eq(products.status, "published"),
        eq(vendors.status, "approved"),
      ),
    );
  const left = skippedLineIds(
    read.map(row => ({ lineId: String(row.lineId), bundleId: row.bundleId === null ? null : String(row.bundleId) })),
    skip,
  );
  const rows = read.filter(row => !left.has(String(row.lineId)));

  /*
   * A price the seller agreed with this shopper wins over the shelf, and
   * `priceFor` is the one place that decides — including the case where the
   * shelf has since fallen below the agreement, where the shopper pays the
   * lower figure. Read here, one last time, for the same reason the price is:
   * the basket was priced a moment ago and this is the number that gets frozen.
   */
  const agreed = await liveOffersFor(db, userId, rows.map(row => row.variantId));
  const offerIds: number[] = [];

  /*
   * What the bundles in this basket make each line cost (3.3.11). Read here at
   * the last moment like every other price, and it decides *before* the agreed
   * price does: a bundle is a set at a set price, and a personal discount on
   * one member would be two reductions stacked on one line, neither of which
   * the other knew about.
   */
  const bundled = await bundlePricing(db, rows.map(row => ({
    variantId: row.variantId,
    quantity: row.quantity,
    bundleId: row.bundleId,
  })));

  /*
   * The extras the shopper ticked (3.1.2), priced from the catalog here for
   * the same reason the goods are: the basket stores which, never what they
   * cost, and this is the last moment the figure is allowed to move.
   */
  /*
   * The doors this basket points at (3.2.6), read here at the last moment for
   * the reason the prices are: what gets frozen onto the line is what the
   * address said when the order was placed, not when the bag was drawn.
   */
  const doors = await destinationsForCart(db, cartId);

  const lengths = await warrantyLengthsReady(db);
  const extras = await db
    .select({
      variantId: cartItems.variantId,
      id: productAddons.id,
      kind: productAddons.kind,
      label: productAddons.label,
      labelAr: productAddons.labelAr,
      price: productAddons.price,
      warrantyMonths: lengths ? productAddons.warrantyMonths : sql<number | null>`null`,
    })
    .from(cartItemAddons)
    .innerJoin(cartItems, eq(cartItems.id, cartItemAddons.cartItemId))
    .innerJoin(productAddons, eq(productAddons.id, cartItemAddons.addonId))
    .where(eq(cartItems.cartId, cartId))
    .orderBy(productAddons.position, productAddons.id);

  /* Membership is asked once, of the account placing the order, at the last moment (4.1). */
  const member = await isMemberNow(db, userId ?? null);

  /*
   * What each line costs this shopper — `shopperPrice`, the one rule the bag
   * uses too, so the threshold below, the line and the bag cannot disagree.
   * Before it, this threshold ignored a subscriber's saving the line took.
   */
  const pricing = new Map(rows.map(row => {
    const inBundle = bundled.get(row.variantId);
    const offer = inBundle ? null : agreed.get(row.variantId) ?? null;
    const price = shopperPrice({
      listPrice: row.unitPrice,
      bundlePrice: inBundle?.unitPrice ?? null,
      agreed: offer,
      subscriberPercent: subscription && subscription.variantId === row.variantId ? subscription.percent : null,
      memberPrice: memberPriceFor({
        member,
        listPrice: row.unitPrice,
        memberPrice: row.memberPrice,
        permitValid: discountAllowed({ number: row.licenceNumber, expiresAt: row.licenceExpiresAt }).allowed,
      }),
    });
    // Only an agreement that actually set the price is spent. One the shelf —
    // or another reduction — has undercut leaves the shopper free to use it
    // another day.
    if (offer && price.reason === "agreed") offerIds.push(offer.id);
    return [row.variantId, price.charged] as const;
  }));

  const extrasOf = (variantId: number) => withOneWarranty(extras.filter(addon => addon.variantId === variantId), [])
    /* The name frozen is the one a shopper read in English — a warranty
       plan's length in it — and the length itself beside it. */
    .map(addon => ({
      id: addon.id,
      kind: addon.kind as AddonKind,
      label: addonTitle(addon, "en"),
      price: addon.price,
      warrantyMonths: addon.kind === "warranty" ? addon.warrantyMonths ?? null : null,
    }));
  /* What each line is worth before its own code: the goods at the shopper's
     price and the extras — the value a code's percentage and minimum are of. */
  const worth = new Map(rows.map(row => [
    row.lineId,
    addMoney(multiplyMoney(pricing.get(row.variantId)!, row.quantity), addonsTotal(extrasOf(row.variantId), row.quantity)),
  ]));
  /*
   * Each line's own code (0074), judged against the line as it is priced now —
   * the rule the bag drew it by, read again at the moment of sale like the
   * price. A store's code needs the store's discount permit, on the owner's
   * word, the permit its struck-through prices need.
   */
  const verdicts = await judgeLineCodes(db, userId ?? null, rows.map(row => ({
    key: row.lineId,
    codeId: row.discountCodeId,
    productId: row.productId,
    vendorId: row.vendorId,
    value: worth.get(row.lineId)!,
    inBundle: Boolean(bundled.get(row.variantId)),
    permitValid: discountAllowed({ number: row.licenceNumber, expiresAt: row.licenceExpiresAt }).allowed,
  })));
  const codeProblems: { lineId: number; code: string; reason: LineCodeRefusal }[] = [];
  for (const [lineId, verdict] of verdicts) {
    if (!verdict.ok) codeProblems.push({ lineId, code: verdict.code, reason: verdict.reason });
  }
  const codeOff = (lineId: number) => {
    const verdict = verdicts.get(lineId);
    return verdict?.ok ? verdict : null;
  };

  const lines = rows.map(row => {
    const inBundle = bundled.get(row.variantId);
    const charged = pricing.get(row.variantId)!;
    const coded = codeOff(row.lineId);
    return {
    variantId: row.variantId,
    productId: row.productId,
    vendorId: row.vendorId,
    vendorName: row.vendorName,
    quantity: row.quantity,
    unitPrice: charged,
    productTitle: row.productTitle,
    variantTitle: row.variantTitle,
    sku: row.sku,
    levels: {
      stock: row.stock,
      preorderStock: row.preorderStock,
      preorderReleaseAt: row.preorderReleaseAt,
    },
    bundleId: inBundle?.bundleId ?? null,
    bundleName: inBundle?.bundleName ?? null,
    deliveryChoice: effectiveChoice(row.deliveryChoice, { fastFlat: row.fastDeliveryFee }),
    /* Copied, never referenced: an address edited in March must not rewrite
       where a parcel was sent in September. */
    destination: row.addressId && doors.has(row.addressId)
      ? freezeDestination(doors.get(row.addressId)!)
      : null,
    sizeClass: row.sizeClass,
    /* Per unit, so the parcel's own arithmetic multiplies it by the quantity
       exactly once — `vehicleForQuantity` is what does that. */
    weightGrams: massGramsFor({ unit: row.unit as SellUnit, stepAmount: Number(row.stepAmount) }, 1),
    vendorRule: { percent: row.vendorPercent, fixed: row.vendorFixed },
    // Null on both columns is the absence of an override, not an override of
    // zero — `resolveRule` depends on being handed null rather than a zeroed
    // object, so the shape is preserved rather than flattened here.
    productRule:
      row.productPercent === null && row.productFixed === null
        ? null
        : { percent: row.productPercent, fixed: row.productFixed },
    addons: extrasOf(row.variantId),
    codeDiscount: coded ? { codeId: coded.codeId, code: coded.code, amount: coded.amount, fundedBy: coded.fundedBy } : null,
    };
  });

  /*
   * Grouped here because the grouping needs the rows the query returned; the
   * arithmetic on top is pure and lives in `Shared/commerce/delivery.ts`.
   * Charged prices, not shelf prices — a personally agreed price counts toward
   * a seller's free-delivery threshold, because it is what the shopper spent.
   */
  const codRules = new Map(rows.map(row => [row.vendorId, { accepts: row.acceptsCod, ceiling: row.codCeiling }]));
  const rules = new Map<number | null, DeliveryRule>(
    rows.map(row => [row.vendorId, { flat: row.deliveryFlat, freeOver: row.deliveryFreeOver, fastFlat: row.fastDeliveryFee }]),
  );

  const destined: DestinedLine[] = rows.map(row => {
    /* The extras are money spent with that seller, so they count toward their
       free-delivery threshold exactly as the goods do — and a line's own code
       is money not spent, so it does not (0074). */
    const coded = codeOff(row.lineId);
    const value = coded ? subtractMoney(worth.get(row.lineId)!, coded.amount) : worth.get(row.lineId)!;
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

  /* A parcel is a seller and a destination (3.2.6): two doors are two journeys
     out of one warehouse, and each is measured against the threshold on its
     own. The fold is pure, so the case worth checking needs no database. */
  const groups = groupForDelivery(destined, rules);
  /* A member's delivery is waived over NetLet's minimum, and what each seller
     would have charged is kept beside the breakdown (4.1). */
  const quoted = quoteDelivery(groups);
  const delivery = member
    ? waiveDelivery(quoted, addMoney("0.000", ...destined.map(line => line.value)), await freeDeliveryOver(db))
    : { ...quoted, waived: "0.000" };

  return {
    lines,
    cartLineIds: rows.map(row => row.lineId),
    offerIds,
    member,
    codeProblems,
    deliveryWaived: delivery.waived,
    delivery,
    /*
     * Cash is still decided per *seller*, not per parcel: a driver's ceiling is
     * about how much cash one company will carry, and a shopper who split a
     * basket across two doors has not changed what that seller is owed. So the
     * parcels are folded back together before they are asked.
     */
    cod: codAvailability(
      [...groups.reduce((byVendor, group) => {
        const held = byVendor.get(group.vendorId);
        if (held) held.goods = addMoney(held.goods, group.goods);
        else byVendor.set(group.vendorId, { vendorName: group.vendorName, goods: group.goods });
        return byVendor;
      }, new Map<number | null, { vendorName: string; goods: string }>()).entries()].map(([vendorId, seller]) => ({
        vendorName: seller.vendorName,
        goods: seller.goods,
        rule: codRules.get(vendorId ?? -1) ?? COD_DEFAULT,
      })),
      await featureOn("cashOnDelivery"),
    ),
  };
}

/**
 * Take the stock, or refuse.
 *
 * `stock = stock - n WHERE stock >= n` is the whole safety property: two
 * shoppers racing for the last item both read "1 available", and without the
 * condition inside the write both would be sold it. Postgres evaluates the
 * predicate against the row it locks, so exactly one update matches and the
 * other comes back having changed nothing.
 *
 * A short read is not corrected, it is refused — overselling by one is a
 * conversation with a customer, and there is no amount of stock arithmetic
 * that makes an item appear in a warehouse.
 */
async function takeStock(db: Db, variantId: number, quantity: number): Promise<Shelf | null> {
  const [taken] = await db
    .update(productVariants)
    .set({ stock: sql`${productVariants.stock} - ${quantity}` })
    .where(and(eq(productVariants.id, variantId), sql`${productVariants.stock} >= ${quantity}`))
    .returning({ centreId: productVariants.centreId });
  return taken ? { centreId: taken.centreId } : null;
}

/**
 * Take from the pre-order allowance, or refuse.
 *
 * The same predicate on a different column, and that is the entire design of
 * pre-order in this codebase: a vendor who promises 50 sells 50, and the
 * fifty-first shopper is refused by the same race-safe mechanism as the one
 * reaching for the last item on the shelf. A pre-order is a second pool, never
 * an exemption from the rule.
 */
async function takePreorder(db: Db, variantId: number, quantity: number): Promise<Shelf | null> {
  const [taken] = await db
    .update(productVariants)
    .set({ preorderStock: sql`${productVariants.preorderStock} - ${quantity}` })
    .where(and(eq(productVariants.id, variantId), sql`${productVariants.preorderStock} >= ${quantity}`))
    .returning({ centreId: productVariants.centreId });
  return taken ? { centreId: taken.centreId } : null;
}

/**
 * Take the line's units from whichever pool can serve it, and say which.
 *
 * Stock first: a variant with three on the shelf and an allowance behind it
 * sells the three as ordinary stock, because calling that a pre-order would
 * delay a parcel that could have gone out today.
 *
 * The decision is made *here*, against the row the write locks, rather than
 * trusted from the read that priced the basket. Between those two moments
 * somebody else may have emptied the shelf, and a line that was offered from
 * stock then has to fall through to the allowance — otherwise the order would
 * record a promise the warehouse cannot keep.
 */
export async function takeUnits(db: Db, variantId: number, quantity: number): Promise<Taken | null> {
  /* Whose shelf it came off is read from the row this write changed, not the
     read that priced the basket — between the two, NetLet may have taken the
     variant in (4.2), and the line must say where the box actually is. */
  const fromStock = await takeStock(db, variantId, quantity);
  if (fromStock) return { pool: "stock", centreId: fromStock.centreId };
  const fromPreorder = await takePreorder(db, variantId, quantity);
  if (fromPreorder) return { pool: "preorder", centreId: fromPreorder.centreId };
  return null;
}

/** Whose shelf: a NetLet centre's id, or null for the seller's own. */
type Shelf = { centreId: number | null };
/** Which pool a line's units came from, and whose shelf. */
export type Taken = { pool: Pool; centreId: number | null };

/**
 * Put units back in the pool they came from, for a line that could not be
 * completed.
 *
 * `shelf`, when given, is the centre the units are physically on (null for the
 * seller's own), and they go back only if the variant is still counted there
 * (4.2): a line sold off NetLet's shelf and cancelled after the variant went
 * back to its seller is two boxes in NetLet's building, not two on the
 * seller's count.
 */
export async function returnUnits(db: Db, variantId: number, quantity: number, pool: Pool, shelf?: number | null): Promise<void> {
  const column = pool === "stock" ? productVariants.stock : productVariants.preorderStock;
  await db
    .update(productVariants)
    .set(pool === "stock"
      ? { stock: sql`${column} + ${quantity}` }
      : { preorderStock: sql`${column} + ${quantity}` })
    .where(and(
      eq(productVariants.id, variantId),
      shelf === undefined ? undefined : shelf === null ? isNull(productVariants.centreId) : eq(productVariants.centreId, shelf),
    ));
}

/**
 * Turn a basket into an order.
 *
 * The order is born `pending_payment` and nothing here pretends otherwise:
 * until a payment provider exists, this is where the money path stops. That is
 * deliberate rather than unfinished — the order has to exist before a payment
 * can reference it, and building it the other way round is how a paid basket
 * ends up with nothing to attach to.
 *
 * Stock is taken before the write and handed back if the write fails, so a
 * crash between the two does not quietly consume inventory.
 */
export async function placeOrder(cartId: string, details: PlaceOrderDetails) {
  const db = await getDb();
  if (!db) throw new Error("Database is not configured");

  const [cart] = await db.select({ id: carts.id }).from(carts).where(eq(carts.id, cartId)).limit(1);
  if (!cart) throw new OrderRefused("order.noCart");

  const { lines, cartLineIds, offerIds, delivery, cod, member, deliveryWaived, codeProblems } = await priceableLines(
    db, cartId, details.userId,
    details.subscription ? { variantId: details.subscription.variantId, percent: details.subscription.percent } : undefined,
    details.skip ?? [],
  );
  /* Everything left out: said as that, never as an empty bag. */
  if (!lines.length && details.skip?.length) throw new OrderRefused("order.nothingChosen");
  /* Given as parts, the line is theirs, and a part a driver needs is refused
     like a missing line — before anything is taken. */
  const parts = cleanParts(details.addressParts);
  if (parts) {
    const partIssue = missingParts(parts).length ? "address.needsParts" as const : partsProblems(parts)[0] as "address.partTooLong" | "address.badPaci" | undefined;
    if (partIssue) throw new OrderRefused(partIssue);
    details = { ...details, addressLine: composeAddressLine(parts) };
  }
  const refusal = refusalFor(lines, details);
  if (refusal) throw new OrderRefused(refusal);
  /* A pin somewhere else is a parcel sent somewhere else: refused, never
     quietly dropped, so the shopper learns the map missed. */
  const pinIssue = details.pin ? pinProblem(details.pin) : null;
  if (pinIssue) throw new OrderRefused(pinIssue);

  /*
   * Checked here rather than trusted from the basket that was priced a moment
   * ago, for the reason the prices and the delivery are: a seller may have
   * turned cash off, or the basket may have grown past their ceiling, between
   * the page rendering and the button being pressed.
   */
  if (details.paymentMethod === "cod" && !cod.available) {
    throw new OrderRefused("order.paymentUnavailable");
  }
  /* Paid online: every store in this checkout has to take that way (0093). */
  if (details.awaitsPayment) {
    const stores = [...new Set(lines.map(line => line.vendorId).filter((id): id is number => id !== null))];
    const takes = await onlineMethodsFor(db, stores);
    if (!isOnlineMethod(details.paymentMethod) || stores.some(id => takes.has(id) && !takes.get(id)!.includes(details.paymentMethod as OnlineMethod))) {
      throw new OrderRefused("order.paymentUnavailable");
    }
  }
  /* A line whose own code no longer applies is drawn at checkout with the
     reason and its price without the code, and Place order waits on it; one
     that stopped working between the page and the press refuses the order
     rather than charging the line in full — the order code's rule. */
  if (codeProblems.length) throw new OrderRefused("order.voucherGone");

  /* Each store's day and time (0085), by the reader the bag uses: a day that
     is no longer offered is said at checkout and refuses here, never moved to
     a day the shopper did not choose. */
  const slots = await storeSlotsFor(db, cartId, details.skip ?? []);
  const storesOrdered = [...new Set(lines.map(line => line.vendorId))];
  if (storesOrdered.some(vendorId => slots.stores.get(vendorId)?.state === "gone")) throw new OrderRefused("order.slotGone");

  const priced = draftOrder(lines, delivery.total);

  /* Who shared each product, if it came through a member's link (3.1.14,
     3.7): resolved before anything is taken, so a lookup that fails cannot
     strand stock. */
  const referred = details.productReferrals?.length
    ? await productReferrers(db, details.productReferrals, details.userId)
    : { byProduct: new Map<string, number>(), rate: "0.00" };
  /* The stores' own affiliate rates (3.7.1), on the products they opted in
     and only on a line a member's link brought. The share comes off the
     seller's net and passes through NetLet's commission, so `commission +
     net` is still the line's total; a line whose seller would net less than
     the share does not take part. The sharer is paid it in points. */
  const linked = [...new Set(priced.lines.map(line => line.productId))].filter(id => referred.byProduct.has(String(id)));
  const optedIn = linked.length
    ? new Map((await db
        .select({ id: products.id, percent: products.affiliatePercent })
        .from(products)
        .where(inArray(products.id, linked)))
        .filter(row => row.percent !== null)
        .map(row => [row.id, row.percent as string]))
    : new Map<number, string>();
  const draft = withAffiliateShares(priced, optedIn);
  /* Tax, added at checkout (0087): each line's own on what it costs, by the
     reader the bag asks — so the order freezes the Tax line the shopper saw.
     It is before the code, points and card, `settle`'s order. */
  const taxed = await taxForLines(db, draft.lines.map(line => ({ productId: line.productId, lineTotal: line.lineTotal })));
  const owedWithTax = addMoney(draft.totals.grandTotal, taxed.total);
  /* Who carries each store's parcels (3.3.13): a store using its own company,
     when that company is on NetLet and active, has its parcels go straight to
     that company's board. Anything else waits for NetLet to assign, or for the
     store to carry it itself. */
  const ownCarrier = new Map((await db
    .select({ vendorId: vendors.id, courierId: vendors.deliveryCourierId })
    .from(vendors)
    .innerJoin(couriers, eq(couriers.id, vendors.deliveryCourierId))
    .where(and(
      inArray(vendors.id, [...new Set(priced.lines.map(line => line.vendorId))]),
      eq(vendors.deliveryMode, "own"),
      eq(couriers.status, "active"),
    )))
    .map(row => [row.vendorId, row.courierId]));

  // Take every line's units first. Anything already taken goes back to the pool
  // it came from if a later line cannot be served, so a part-served basket
  // never half-happens.
  const taken: { variantId: number; quantity: number; pool: Pool }[] = [];
  const pools = new Map<number, Pool>();
  const shelves = new Map<number, number | null>();
  for (const line of draft.lines) {
    const took = await takeUnits(db, line.variantId, line.quantity);
    if (took) {
      taken.push({ variantId: line.variantId, quantity: line.quantity, pool: took.pool });
      pools.set(line.variantId, took.pool);
      shelves.set(line.variantId, took.centreId);
      continue;
    }
    for (const done of taken) await returnUnits(db, done.variantId, done.quantity, done.pool);
    throw new OrderRefused("order.outOfStock");
  }

  /*
   * Points are taken next, and *after* the stock rather than before it: every
   * take from here on has to be undone if a later one fails, and a refusal
   * thrown between two of them is the one place that is easy to get wrong.
   * This one was — the out-of-stock refusal above returned the units and left
   * the shopper's points spent on an order that never existed.
   *
   * Refusing outright when the balance has moved under them is deliberate.
   * Placing the order at full price instead would charge somebody more than
   * the button they pressed said, which is worse than refusing.
   */
  /*
   * The code comes off before the points, because a code is a discount and so
   * are points — and the gift card goes last, against what is still owed,
   * since a gift card *pays* rather than reduces. `settle` is the one place
   * that order lives, so the checkout summary and this cannot disagree.
   */
  /*
   * Each line code's use is taken now, under the code's own lock, as the
   * order code's is — one use per code per order, however many of its lines
   * carry it, worth what it took off all of them. A code that has run out
   * since the bag was read refuses the order and hands back what was taken.
   */
  const lineClaims: number[] = [];
  const byCode = new Map<string, string>();
  for (const line of draft.lines) {
    if (line.discountCode && toFils(line.discountAmount) > 0n) {
      byCode.set(line.discountCode, addMoney(byCode.get(line.discountCode) ?? "0.000", line.discountAmount));
    }
  }
  for (const [code, amount] of byCode) {
    const claimed = await claimRedemption(db, code, { userId: details.userId ?? null, amount });
    if (claimed !== null) {
      lineClaims.push(claimed);
      continue;
    }
    for (const done of taken) await returnUnits(db, done.variantId, done.quantity, done.pool);
    for (const id of lineClaims) await returnRedemption(db, id);
    throw new OrderRefused("order.voucherGone");
  }
  const handBackLineCodes = async () => {
    for (const id of lineClaims) await returnRedemption(db, id);
  };

  const typed = details.voucherCode?.trim() ?? "";
  const typedGift = details.giftCardCode?.trim() ?? "";
  const context = {
    goods: draft.totals.itemsTotal,
    owed: owedWithTax,
    userId: details.userId ?? null,
  };
  const quotedCode = typed ? await quoteVoucher(db, typed, context) : null;
  const quotedGift = typedGift ? await quoteVoucher(db, typedGift, context) : null;
  /* A code that has stopped working between the page and the button refuses
     the order rather than quietly charging the full price — the same rule the
     points take follows, and for the same reason. A gift card's own box holds
     a gift card, and one card pays: a discount code typed there, or a second
     card as well as the one in the code box, is refused the same way. */
  const codeIsGift = quotedCode?.ok === true && quotedCode.kind === "gift";
  if (
    (quotedCode && !quotedCode.ok)
    || (quotedGift && (!quotedGift.ok || quotedGift.kind !== "gift"))
    || (codeIsGift && quotedGift)
  ) {
    for (const done of taken) await returnUnits(db, done.variantId, done.quantity, done.pool);
    await handBackLineCodes();
    throw new OrderRefused("order.voucherGone");
  }
  /*
   * A discount and a gift card are two things and both may be used (the
   * cart's own boxes, on the owner's word): the code box's code is the
   * discount, or — as checkout has always taken it — a gift card when it is
   * one and the gift box is empty.
   */
  const discountQuote = quotedCode?.ok && quotedCode.kind === "discount" ? quotedCode : null;
  const giftQuote = quotedGift?.ok && quotedGift.kind === "gift"
    ? quotedGift
    : quotedCode?.ok && quotedCode.kind === "gift" ? quotedCode : null;
  /*
   * The code's use is *taken* here, not recorded afterwards.
   *
   * `quoteVoucher` counts the redemptions and compares them with the ceiling,
   * and a count is a read: two tabs both saw "used 0 of 1" and both went
   * through, so a code good for one customer came off two orders. Taking it
   * before the order exists — under a lock, like the points, and handed back
   * like the stock — is what makes the ceiling true.
   */
  const claimId = discountQuote
    ? await claimRedemption(db, discountQuote.code, { userId: details.userId ?? null, amount: discountQuote.amount })
    : null;
  if (discountQuote && claimId === null) {
    for (const done of taken) await returnUnits(db, done.variantId, done.quantity, done.pool);
    await handBackLineCodes();
    throw new OrderRefused("order.voucherGone");
  }

  const discountValue = claimId !== null && discountQuote ? discountQuote.amount : "0.000";
  const afterDiscount = subtractMoney(owedWithTax, discountValue);

  const wantedPoints = details.usePoints && details.userId
    ? pointsSpendableOn(await balanceFor(db, details.userId), afterDiscount)
    : 0;
  const pointsEntryId = wantedPoints > 0 && details.userId
    ? await takePoints(db, details.userId, wantedPoints, "spent_on_order")
    : null;
  if (wantedPoints > 0 && pointsEntryId === null) {
    for (const done of taken) await returnUnits(db, done.variantId, done.quantity, done.pool);
    if (claimId !== null) await returnRedemption(db, claimId);
    await handBackLineCodes();
    throw new OrderRefused("order.pointsGone");
  }
  const pointsSpent = pointsEntryId === null ? 0 : wantedPoints;
  const pointsValue = spendValue(pointsSpent);

  /*
   * The card is taken the way the stock and the points are: before the write,
   * with the predicate inside it, and handed back if anything later fails.
   */
  const owedBeforeCard = subtractMoney(afterDiscount, pointsValue);
  const giftAsked = giftQuote ? giftCardPayment(giftQuote.remaining, owedBeforeCard) : "0.000";
  const giftTaken = toFils(giftAsked) > 0n && giftQuote
    ? await spendGiftCard(db, giftQuote.code, giftAsked)
    : false;
  if (toFils(giftAsked) > 0n && !giftTaken) {
    for (const done of taken) await returnUnits(db, done.variantId, done.quantity, done.pool);
    if (pointsEntryId !== null) await returnPoints(db, pointsEntryId);
    if (claimId !== null) await returnRedemption(db, claimId);
    await handBackLineCodes();
    throw new OrderRefused("order.voucherGone");
  }
  const giftCardValue = giftTaken ? giftAsked : "0.000";
  const settled = settle({
    goods: draft.totals.itemsTotal,
    delivery: draft.totals.deliveryTotal,
    tax: taxed.total,
    discount: discountValue,
    points: pointsValue,
    giftCard: giftCardValue,
  });

  /* Placed to be paid online: held, and hidden, until the money arrives. With
     nothing left to pay — points or a card covered it — there is nothing to
     ask a bank for, and it is an ordinary order that collects nothing. */
  const awaits = details.awaitsPayment === true && toFils(settled.payable) > 0n;
  const method = details.awaitsPayment && !awaits ? "cod" : details.paymentMethod ?? null;

  try {
    /*
     * One transaction for every row the order is. Stock, points, the card and
     * the code were taken before it, each with its own predicate, and the
     * catch below hands them back — which used to leave the order and its
     * lines standing when a later write failed: an order for goods whose stock
     * had gone back on the shelf, paid with a card balance that had been
     * restored.
     */
    const order = await db.transaction(async tx => {
      const w = tx as unknown as Db;
      const [order] = await w
        .insert(orders)
        .values({
          reference: orderReference(new Date()),
          userId: details.userId ?? null,
          email: details.email?.trim().toLowerCase() || null,
          itemsTotal: draft.totals.itemsTotal,
          deliveryTotal: draft.totals.deliveryTotal,
          /* Net of the points, so the column that says what is owed needs no
             arithmetic to read — and no line moves, because the discount comes
             out of NetLet's cut rather than the seller's net. */
          /* Net of all three, so the column that says what is owed needs no
             arithmetic to read. Every one of them is frozen beside it. */
          grandTotal: settled.payable,
          pointsSpent,
          pointsValue,
          discountCode: toFils(discountValue) > 0n && discountQuote ? discountQuote.code : null,
          discountValue,
          giftCardCode: giftTaken && giftQuote ? giftQuote.code : null,
          giftCardValue,
          commissionTotal: draft.totals.commissionTotal,
          /* Frozen beside the total, so an order from last year still says who
             charged what — the reason the commission rate is copied too. */
          deliveryBreakdown: freezeDelivery(delivery),
          /* A member's order (4.1): first on the board, and the delivery NetLet carried. */
          member,
          deliveryWaived,
          paymentMethod: method,
          /* Named only when it is one, so an order placed before 0099 is
             pasted never mentions a state the database does not have. */
          ...(awaits ? { status: "awaiting_payment" as const } : {}),
          /* The old programme's order-level affiliate. Nothing new is
             attributed that way — a member's link is frozen on each line it
             brought (`referrerId` below) — and orders placed before keep
             theirs and are paid as they were (`creditAffiliate`). */
          affiliateId: null,
          affiliateRate: null,
          contactName: details.contactName ?? null,
          contactPhone: details.contactPhone ?? null,
          deliveryZoneId: details.deliveryZoneId ?? null,
          addressLine: details.addressLine ?? null,
          addressNotes: details.addressNotes ?? null,
          deliveryPin: storedPin(details.pin),
          deliveryAddressParts: parts,
          subscriptionId: details.subscription?.id ?? null,
        })
        .returning();

      const writtenLines = await w.insert(orderItems).values(
        draft.lines.map(line => ({
          orderId: order.id,
          vendorId: line.vendorId,
          productId: line.productId,
          variantId: line.variantId,
          vendorName: line.vendorName,
          productTitle: line.productTitle,
          variantTitle: line.variantTitle,
          sku: line.sku,
          unitPrice: line.unitPrice,
          quantity: line.quantity,
          lineTotal: line.lineTotal,
          commissionPercent: line.commissionPercent,
          commissionFixed: line.commissionFixed,
          commissionAmount: line.commissionAmount,
          vendorNet: line.vendorNet,
          /* What was actually taken, not what was offered a moment earlier. */
          bundleId: line.bundleId ?? null,
          bundleName: line.bundleName ?? null,
          destination: line.destination,
          sizeClass: line.sizeClass,
          weightGrams: line.weightGrams,
          preordered: pools.get(line.variantId) === "preorder",
          preorderReleaseAt: pools.get(line.variantId) === "preorder" ? line.preorderReleaseAt : null,
          centreId: shelves.get(line.variantId) ?? null,
          /* Off NetLet's own shelf it is NetLet's to give out; off the store's,
             its own company takes it when it has one on NetLet. */
          courierId: (shelves.get(line.variantId) ?? null) === null ? ownCarrier.get(line.vendorId) ?? null : null,
          affiliateVendorPercent: line.affiliateVendorPercent,
          deliveryChoice: line.deliveryChoice,
          referrerId: referred.byProduct.get(String(line.productId)) ?? null,
          referralRate: referred.byProduct.has(String(line.productId)) ? referred.rate : null,
          discountCodeId: line.discountCodeId,
          discountCode: line.discountCode,
          discountAmount: line.discountAmount,
        })),
      ).returning({ id: orderItems.id, variantId: orderItems.variantId });

      /* Each line's tax beside it (0087), at the rate charged. A multi-row
         insert returns its rows in the order it was given them. */
      if (toFils(taxed.total) > 0n) {
        await freezeLineTaxes(w, order.id, writtenLines.map((row, index) => ({ orderItemId: row.id, amount: taxed.amounts[index] ?? "0.000" })), taxed.rules.ratePercent);
      }

      /*
       * The extras, copied beside the price. Everything is frozen and the
       * reference is `set null`, for the reason every other fact on a line is: a
       * seller may withdraw an extra or change what it costs, and an order from
       * last year still has to say what was bought and be refundable at that
       * figure.
       */
      const frozenAddons = draft.lines.flatMap(line => {
        const written = writtenLines.find(row => row.variantId === line.variantId);
        if (!written) return [];
        return line.addons.map(addon => ({
          orderItemId: written.id,
          addonId: addon.id,
          kind: addon.kind,
          label: addon.label,
          price: addon.price,
          warrantyMonths: addon.warrantyMonths ?? null,
        }));
      });
      const lengths = frozenAddons.length ? await warrantyLengthsReady(w) : false;
      if (frozenAddons.length && lengths) await w.insert(orderItemAddons).values(frozenAddons);
      else if (frozenAddons.length) await w.insert(orderItemAddonsBefore0083).values(frozenAddons.map(withoutLength));

      /* A special price is spent once. Marking it here rather than when the
         shopper adds to the bag is deliberate: a grant is not consumed by
         interest, only by a purchase. The write is guarded by `used_on_order_id
         is null`, so two tabs checking out cannot both claim it. */
      await markOffersUsed(w, offerIds, order.id);

      /* The entry exists already — it had to, to close the race — so this is
         only it learning what it bought. */
      if (pointsEntryId !== null) {
        await w.update(pointEntries).set({ orderId: order.id }).where(eq(pointEntries.id, pointsEntryId));
      }

      /* The redemption row was already taken above — it *is* the count of how
         often a code has been used, so it had to exist before anybody else could
         be told the code was still good. This only attaches the order to it. */
      if (claimId !== null) await stampRedemption(w, claimId, order.id);
      for (const id of lineClaims) await stampRedemption(w, id, order.id);
      if (giftTaken && giftQuote) await recordGiftCardUse(w, giftQuote.code, order.id, giftCardValue);

      /* The days chosen, frozen per store, and cleared from the bag. */
      await freezeSlots(w, cartId, order.id, slots, storesOrdered);

      // The basket has become the order; leaving it would let the same items be
      // bought twice from a stale tab. With some lines left out, only the ones
      // ordered go (`cartChoice.ts`); the rest wait in the bag.
      const emptied = details.skip?.length
        ? cartLineIds.length
          ? await w.delete(cartItems).where(and(eq(cartItems.cartId, cartId), inArray(cartItems.id, cartLineIds))).returning({ id: cartItems.id })
          : []
        : await w.delete(cartItems).where(eq(cartItems.cartId, cartId)).returning({ id: cartItems.id });
      /*
       * And the emptying is what lets one order through when two overlap — a
       * double tap on a slow phone, two tabs on checkout. Both read the basket
       * before either has emptied it, and with enough on the shelf both were
       * placed: two orders, two parcels, for one press meant. The delete takes
       * the lines' row locks, so the second waits for the first to commit and
       * then finds them gone; an order whose lines it could not take out of
       * the basket itself is not placed. A line binned in another tab in that
       * same moment is refused the same way, which is why the words are about
       * the cart changing. Thrown inside the transaction, so nothing of it is
       * written, and the catch below hands back what was taken for it.
       */
      const gone = new Set(emptied.map(row => row.id));
      if (cartLineIds.some(id => !gone.has(id))) throw new OrderRefused("order.cartChanged");
      return order;
    });

    /* A present claimed off somebody's list and now bought stays bought. After
       the order, and never undoing it: a list that fails to update is a smaller
       thing than an order that fails to exist. */
    if (awaits) {
      /* Nobody is told of an order nobody has paid for. A present claimed on
         this device becomes the shopper's own claim now, since the device's
         note of it is not here when the payment lands. */
      if (details.userId) {
        await holdClaimsFor(db, details.userId, draft.lines.map(line => String(line.productId)), details.giftClaims ?? [])
          .catch(error => console.error(`[orders] keeping order ${order.id}'s wishlist claims failed`, error));
      }
    } else {
      await announceOrder(db, order, draft.lines, details.giftClaims ?? []);
    }

    return {
      order,
      lines: draft.lines,
      totals: {
        ...draft.totals,
        grandTotal: order.grandTotal,
        pointsSpent,
        pointsValue,
        discountValue,
        giftCardValue,
      },
    };
  } catch (error) {
    // Back to the pool each line came from. Handing a pre-ordered line back as
    // real stock would invent inventory out of a failed write.
    for (const done of taken) await returnUnits(db, done.variantId, done.quantity, done.pool);
    if (pointsEntryId !== null) await returnPoints(db, pointsEntryId);
    /* A card charged for an order that does not exist has to go back, the same
       as the stock and the points. */
    if (giftTaken && giftQuote) await refundGiftCard(db, giftQuote.code, giftCardValue);
    if (claimId !== null) await returnRedemption(db, claimId);
    await handBackLineCodes();
    throw error;
  }
}

/**
 * An order that has really been placed: the presents in it marked bought, the
 * receipt and each store's bell, and fraud watch's look. A cash order's is
 * told as it is placed; one paid online when its money arrives
 * (`onlineOrders.ts`). Never throws into what it follows.
 */
export async function announceOrder(
  db: Db,
  order: { id: number; reference: string; userId: number | null },
  lines: readonly { productId: number | null; vendorId: number | null }[],
  giftClaims: HeldClaim[] = [],
): Promise<void> {
  /* A present claimed off somebody's list and now bought stays bought. After
     the order, and never undoing it: a list that fails to update is a smaller
     thing than an order that fails to exist. */
  if (order.userId) {
    const productIds = [...new Set(lines.flatMap(line => (line.productId === null ? [] : [String(line.productId)])))];
    await markClaimsBought(db, order.userId, productIds, giftClaims, order.id)
      .catch(error => console.error(`[orders] marking order ${order.id}'s wishlist claims bought failed`, error));
  }
  /* The receipt and each store's new-order bell, after the order exists and
     never in its way (`notifications.ts`). */
  await tellOrderPlaced(order, lines.map(line => line.vendorId));
  /* Fraud watch judges it now rather than when somebody opens the page, and a
     high-risk order is a notice to the administrators (3.6.5). Never throws. */
  await alertIfRiskyOrder(order.id);
}

/**
 * What a typed code would be worth on a basket, before anything is placed.
 *
 * Here rather than in the router because it has to price the basket exactly as
 * `placeOrder` will — live prices, agreed prices, the extras and the delivery —
 * and a second implementation of that in a router is how a checkout summary
 * comes to disagree with the bill.
 */
export async function quoteVoucherForCart(cartId: string, code: string, userId: number | null, skip: readonly string[] = []) {
  const db = await getDb();
  if (!db) return { ok: false, reason: "voucher.unknown" } as const;

  /* Of the lines chosen for this checkout, as the order will be. */
  const { lines, delivery } = await priceableLines(db, cartId, userId, undefined, skip);
  const draft = draftOrder(lines, delivery.total);
  const taxed = await taxForLines(db, draft.lines.map(line => ({ productId: line.productId, lineTotal: line.lineTotal })));
  return quoteVoucher(db, code, {
    goods: draft.totals.itemsTotal,
    owed: addMoney(draft.totals.grandTotal, taxed.total),
    userId,
  });
}

/* ----------------------------------------------------------------- reading --- */

const emptyPage = <T>(pageSize?: number): Page<T> => ({
  rows: [],
  total: 0,
  page: 1,
  pageSize: clampPageSize(pageSize),
});

export type OrderRow = typeof orders.$inferSelect & {
  /** What it owes now, once cancelled lines are taken off. Null without a database read. */
  owed?: StillOwed | null;
  /** What it holds and how far it has got, for the list a shopper scans. */
  summary?: OrderSummary;
};

/**
 * An order as a row in its shopper's list: what is in it and where it is.
 *
 * The list showed a reference, a date, a total and whether the order was paid
 * — and nobody recognises their own order by its reference. They know it as
 * "the watch and two other things", and what they want to know is whether it
 * is on its way.
 */
export type OrderSummary = {
  lineCount: number;
  /** The first line as it read on the day of sale. */
  first: { title: string; variant: string | null } | null;
  /** Today's first photograph of the first few products, in line order. */
  photos: string[];
  progress: OrderProgress;
  /**
   * How many of its items may be sent back for a refund now — delivered,
   * inside the return window, with nothing open, refunded or swapped on them:
   * the list row's "Request a refund", drawn only where it leads somewhere.
   */
  refundable: number;
  /**
   * How many of its items may be rated now — delivered, paid for, and not
   * yet reviewed (`eligibilityFor`): the list row's "Rate your items".
   */
  reviewable: number;
};

/**
 * Each product's first photograph today.
 *
 * Read live rather than frozen with the line: a picture is how somebody
 * recognises a thing, not a fact anybody is held to, and a product deleted
 * since simply has none — `Thumb` draws its fallback.
 */
export async function firstPhotos(db: Db, productIds: (number | null)[]): Promise<Map<number, string>> {
  const ids = [...new Set(productIds.filter((id): id is number => id !== null))];
  if (ids.length === 0) return new Map();
  const rows = await db
    .selectDistinctOn([productImages.productId], { productId: productImages.productId, url: productImages.url })
    .from(productImages)
    .where(and(inArray(productImages.productId, ids), eq(productImages.kind, "image")))
    .orderBy(productImages.productId, productImages.position, productImages.id);
  return new Map(rows.map(row => [row.productId, row.url]));
}

/**
 * Each product's address on the shop, for the ones the shop still shows —
 * `publishedCatalog`'s rule, a published product of an approved store — so
 * an opened order can lead from an item to its page (on the owner's word:
 * "I cannot see product details" from an order). A product taken off the
 * shelf since has none, and its item opens nothing rather than a page saying
 * it is not found.
 */
export async function shownHandles(db: Db, productIds: (number | null)[]): Promise<Map<number, string>> {
  const ids = [...new Set(productIds.filter((id): id is number => id !== null))];
  if (ids.length === 0) return new Map();
  const rows = await db
    .select({ id: products.id, handle: products.handle })
    .from(products)
    .innerJoin(vendors, eq(products.vendorId, vendors.id))
    .where(and(inArray(products.id, ids), eq(products.status, "published"), eq(vendors.status, "approved")));
  return new Map(rows.map(row => [row.id, row.handle]));
}

/** How many of an order's pictures its row on My orders draws side by side
    (the owner's "more than one picture"); a tile counts the rest. */
const PREVIEW_PHOTOS = 4;

async function summariesFor(db: Db, rows: (typeof orders.$inferSelect)[]): Promise<Map<number, OrderSummary>> {
  if (rows.length === 0) return new Map();
  const lines = await db
    .select({
      id: orderItems.id,
      orderId: orderItems.orderId,
      productId: orderItems.productId,
      productTitle: orderItems.productTitle,
      variantTitle: orderItems.variantTitle,
      fulfilment: orderItems.fulfilment,
      deliveredAt: orderItems.deliveredAt,
      preordered: orderItems.preordered,
    })
    .from(orderItems)
    .where(inArray(orderItems.orderId, rows.map(row => row.id)))
    .orderBy(orderItems.orderId, orderItems.id);
  const photos = await firstPhotos(db, lines.map(line => line.productId));
  /* The lines a request already holds: one in motion, or one that refunded or swapped it. */
  const asked = lines.length
    ? await db
      .select({ orderItemId: returnRequests.orderItemId, status: returnRequests.status })
      .from(returnRequests)
      .where(inArray(returnRequests.orderItemId, lines.map(line => line.id)))
    : [];
  const held = new Set(asked.filter(request => blocksNewReturn(request.status)).map(request => request.orderItemId));
  const reviewed = new Set(lines.length
    ? (await db.select({ orderItemId: reviews.orderItemId }).from(reviews).where(inArray(reviews.orderItemId, lines.map(line => line.id)))).map(row => row.orderItemId)
    : []);
  const now = new Date();
  const windowDays = await returnWindowDays(db);

  const byOrder = new Map<number, typeof lines>();
  for (const line of lines) byOrder.set(line.orderId, [...(byOrder.get(line.orderId) ?? []), line]);

  return new Map(rows.map(row => {
    const own = byOrder.get(row.id) ?? [];
    /* Lead with something still coming: a cancelled line first in the list
       would name the order after the one thing that is not in it. */
    const lead = own.find(line => line.fulfilment !== "cancelled") ?? own[0];
    const pictured = [...own].sort((a, b) => Number(a.fulfilment === "cancelled") - Number(b.fulfilment === "cancelled"));
    return [row.id, {
      lineCount: own.length,
      first: lead ? { title: lead.productTitle, variant: lead.variantTitle } : null,
      photos: [...new Set(pictured.map(line => (line.productId === null ? undefined : photos.get(line.productId))).filter((url): url is string => Boolean(url)))].slice(0, PREVIEW_PHOTOS),
      progress: orderProgress(row, own),
      refundable: own.filter(line => !held.has(line.id) && returnStateFor(row, line, now, windowDays).returnable).length,
      reviewable: own.filter(line => eligibilityFor({ orderStatus: row.status, deliveredAt: line.deliveredAt, reviewed: reviewed.has(line.id) }).allowed).length,
    }];
  }));
}

/**
 * How many of this shopper's orders have a parcel on the road, and the most
 * recent one's reference — the header's "on its way" (3.4.3).
 *
 * On the road is a line marked shipped and not yet delivered; an order that
 * was cancelled or refunded is not on its way whatever a line says. Scoped by
 * the account in the query, like every order read here, and capped: a count
 * past fifty is still "on its way", and an unbounded scan for a header is the
 * admin lists' ceiling problem.
 */
export async function ordersOnTheWay(userId: number): Promise<{ count: number; latest: string | null }> {
  const db = await getDb();
  if (!db) return { count: 0, latest: null };
  const rows = await db
    .selectDistinct({ id: orders.id, reference: orders.reference, placedAt: orders.placedAt })
    .from(orders)
    .innerJoin(orderItems, eq(orderItems.orderId, orders.id))
    .where(and(
      eq(orders.userId, userId),
      eq(orderItems.fulfilment, "shipped"),
      inArray(orders.status, ["pending_payment", "paid"]),
    ))
    .orderBy(desc(orders.placedAt), desc(orders.id))
    .limit(50);
  return { count: rows.length, latest: rows[0]?.reference ?? null };
}

/**
 * A shopper's own orders.
 *
 * Scoped by `userId` and nothing else: an order id is a serial, and "show me
 * order 4" must not be a way to read somebody else's purchase.
 */
/**
 * A shopper's orders, a page at a time, under the filters at the top of My
 * orders (`Shared/commerce/orderFilters.ts`): a view, a search, a period or
 * two days, a store, how it was paid, what it came to, and the order.
 *
 * **The filters are applied over every order the shopper has, here**, never
 * over the page the client holds — a filter on twenty rows says "none" about
 * the twenty-first. So the orders are read once, lightly (the order's number,
 * status and date, and each line's state and title), filed by the progress
 * rule the row's pill uses, filtered, counted per view, and only the page left
 * is read whole. At most `ORDER_SCAN_CEILING`, newest first, and the answer
 * says when it reached it.
 *
 * **The choices come with the answer** (`facets`): the stores the shopper has
 * bought from with how many orders each was in, the years they ordered in and
 * the day of their first order, read over every order and never the filtered
 * few — a choice that vanished the moment another chip was set could not be
 * changed back.
 */
export type OrderFacets = {
  stores: { id: number; name: string; nameAr: string | null; count: number }[];
  years: number[];
  firstDay: string | null;
};

export async function listOrdersForUser(
  userId: number,
  request: { page?: number; pageSize?: number } & OrderFilterSet = {},
): Promise<Page<OrderRow> & { counts: OrderCounts; atCeiling: boolean; facets: OrderFacets }> {
  const noCounts: OrderCounts = { all: 0, received: 0, preparing: 0, processing: 0, onTheWay: 0, delivered: 0, cancelled: 0 };
  const noFacets: OrderFacets = { stores: [], years: [], firstDay: null };
  const db = await getDb();
  if (!db) return { ...emptyPage<OrderRow>(request.pageSize), counts: noCounts, atCeiling: false, facets: noFacets };

  const scanned = await db
    .select({
      id: orders.id, reference: orders.reference, status: orders.status, placedAt: orders.placedAt,
      paymentMethod: orders.paymentMethod, grandTotal: orders.grandTotal,
    })
    .from(orders)
    .where(and(eq(orders.userId, userId), isPlaced()))
    // `placedAt` is not unique — a bulk import or two orders in the same
    // millisecond tie — and offset paging over an unstable sort repeats rows.
    .orderBy(desc(orders.placedAt), desc(orders.id))
    .limit(ORDER_SCAN_CEILING + 1);
  const atCeiling = scanned.length > ORDER_SCAN_CEILING;
  const heads = scanned.slice(0, ORDER_SCAN_CEILING);
  const lines = heads.length
    ? await db
      .select({
        orderId: orderItems.orderId,
        fulfilment: orderItems.fulfilment,
        deliveredAt: orderItems.deliveredAt,
        preordered: orderItems.preordered,
        productTitle: orderItems.productTitle,
        variantTitle: orderItems.variantTitle,
        vendorId: orderItems.vendorId,
        vendorName: orderItems.vendorName,
      })
      .from(orderItems)
      .where(inArray(orderItems.orderId, heads.map(head => head.id)))
    : [];
  const byOrder = new Map<number, typeof lines>();
  for (const line of lines) byOrder.set(line.orderId, [...(byOrder.get(line.orderId) ?? []), line]);
  /* The stores' Arabic names, read once: the search finds an order by the
     store it came from in either language (the owner's "search by the filter
     bar for any name"), and the facets name each store in both. */
  const vendorIds = [...new Set(lines.map(line => line.vendorId).filter((id): id is number => id !== null))];
  const arabic = vendorIds.length
    ? new Map((await db.select({ id: vendors.id, nameAr: vendors.nameAr }).from(vendors).where(inArray(vendors.id, vendorIds)))
      .map(row => [row.id, row.nameAr?.trim() || null]))
    : new Map<number, string | null>();
  const filed = heads.map(head => {
    const own = byOrder.get(head.id) ?? [];
    return {
      id: head.id,
      reference: head.reference,
      placedAt: head.placedAt,
      progress: orderProgress(head, own),
      titles: own.flatMap(line => [
        line.productTitle, line.variantTitle ?? "", line.vendorName ?? "", (line.vendorId !== null ? arabic.get(line.vendorId) : null) ?? "",
      ]).filter(Boolean),
      stores: own.map(line => ({ id: line.vendorId, name: line.vendorName })),
      paymentMethod: head.paymentMethod,
      grandTotal: head.grandTotal,
    };
  });
  const { shown, counts } = filterOrders(filed, {
    view: request.view, q: request.q, period: request.period, from: request.from, to: request.to,
    store: request.store, payment: request.payment, total: request.total, sort: request.sort,
  });

  /* The stores by the name their orders froze, and the Arabic one the store
     keeps today, since an order froze only one. */
  const stores = storesOf(filed);
  const oldest = filed.at(-1);
  const facets: OrderFacets = {
    stores: stores.map(store => ({ ...store, nameAr: arabic.get(store.id) ?? null })),
    years: orderYears(filed),
    firstDay: oldest ? kuwaitDay(new Date(oldest.placedAt)) : null,
  };

  const total = shown.length;
  const pageSize = clampPageSize(request.pageSize);
  const page = clampPage(request.page ?? 1, total, pageSize);
  const ids = shown.slice(offsetFor(page, pageSize), offsetFor(page, pageSize) + pageSize).map(entry => entry.id);
  const found = ids.length ? await db.select().from(orders).where(inArray(orders.id, ids)) : [];
  const byId = new Map(found.map(row => [row.id, row]));
  const rows = ids.map(id => byId.get(id)).filter((row): row is (typeof found)[number] => Boolean(row));

  /* What each one owes now — the figure the driver will ask for — rather than
     only what it was placed for. See `Shared/commerce/collection.ts`. */
  const owed = await stillOwedFor(db, rows);
  const summaries = await summariesFor(db, rows);
  return {
    rows: rows.map(row => ({ ...row, owed: owed.get(row.id) ?? null, summary: summaries.get(row.id) })),
    total,
    page,
    pageSize,
    counts,
    atCeiling,
    facets,
  };
}

/**
 * An order as its shopper may read it.
 *
 * The rows are NetLet's record of a sale, and some of what they carry is
 * between NetLet and the seller or the affiliate: the commission taken on each
 * line, what the seller nets, the order's commission total, an affiliate's
 * rate, and which driver's account carried it. The shopper's own orders page
 * returned the whole row, so any shopper could read a seller's commercial
 * terms off their receipt. These two are what the shopper's API sends; the
 * data layer keeps the whole row for the code that needs it.
 */
export function orderForShopper<T extends typeof orders.$inferSelect>(order: T) {
  const { commissionTotal: _commission, affiliateId: _affiliate, affiliateRate: _rate, ...rest } = order;
  return rest;
}

export function lineForShopper<T extends typeof orderItems.$inferSelect>(line: T) {
  const {
    commissionPercent: _percent, commissionFixed: _fixed, commissionAmount: _amount, vendorNet: _net,
    carriedBy: _driver, courierId: _courier, ...rest
  } = line;
  return rest;
}

/** One order with its lines, for the shopper who placed it. */
export async function getOrderForUser(userId: number, reference: string) {
  const db = await getDb();
  if (!db) return null;

  const [order] = await db
    .select()
    .from(orders)
    .where(and(eq(orders.reference, reference), eq(orders.userId, userId), isPlaced()))
    .limit(1);
  if (!order) return null;

  const rows = await db.select().from(orderItems).where(eq(orderItems.orderId, order.id)).orderBy(orderItems.id);
  const [photos, handles] = await Promise.all([
    firstPhotos(db, rows.map(line => line.productId)),
    shownHandles(db, rows.map(line => line.productId)),
  ]);
  const lines = rows.map(line => ({
    ...line,
    photo: line.productId === null ? null : photos.get(line.productId) ?? null,
    /* Its page on the shop, while the shop shows it (`shownHandles`). */
    productHandle: line.productId === null ? null : handles.get(line.productId) ?? null,
  }));
  const owed = (await stillOwedFor(db, [order])).get(order.id) ?? null;
  return { order, lines, owed };
}

/**
 * The orders an actor administers, scoped the way everything else is.
 *
 * An admin sees every order; a vendor sees only orders containing their own
 * lines, and only those lines. The scope is applied in the query rather than
 * filtered afterwards — a vendor must not receive another vendor's rows and
 * have the client hide them.
 */
/** One row of the seller's order desk. Deliberately not the whole order row. */
export type SellerOrderRow = {
  id: number;
  reference: string;
  status: OrderRow["status"];
  paymentMethod: string | null;
  placedAt: Date;
  vendorCount: number;
  /**
   * What this row is worth *to whoever is asking*.
   *
   * An admin sees the order's grand total; a vendor sees their own lines and
   * nothing else. Returning the whole order row handed a vendor the basket
   * total on a shared order — a rival's sales figure, which `getOrderFor` is
   * careful to withhold three functions further down. The leak was latent
   * only because nothing had ever called this.
   */
  orderTotal: string;
  /** Where it stands on the reader's desk (`Shared/commerce/sellerDesk.ts`). */
  stage: DeskStage;
  /** How many of the reader's lines are still to be packed. */
  toPack: number;
  /**
   * What the order was placed at for the reader — a store's own lines, every
   * line for NetLet — whatever became of it since, so a cancelled order can
   * say what it was for (`deskTotal`).
   */
  placedTotal: string;
  /**
   * What is in it, for whoever is reading: the first `DESK_PREVIEW` of the
   * lines they may see — a store its own, NetLet every one — what is still
   * coming first, each as the order froze its name, with today's photo. A
   * row of a reference and a date said nothing about the order; whoever packs
   * recognises it by what is in it. Optional, for an app or a recording from
   * before it.
   */
  preview?: { title: string; quantity: number; photoUrl: string | null }[];
  /** How many of the reader's lines the preview leaves out. */
  moreItems?: number;
  /** Units across the reader's lines that are still coming or were kept (every line's, when none was). */
  units?: number;
  /** The name it goes to. Never the shopper's phone or email, which a store is not given. */
  deliverTo?: string | null;
};

/**
 * Whether an order holds a line the reader may see that `fulfilment` says
 * something of: a store's own lines, every line for NetLet. The outer order is
 * named through `outer()`, since this sits among selected fields too.
 */
function deskLines(vendorId: number | null, fulfilment: SQL) {
  const scope = vendorId === null ? sql`` : sql` and desk_line.vendor_id = ${vendorId}`;
  return sql`exists (select 1 from order_items as desk_line where desk_line.order_id = ${outer(orders.id)}${scope} and ${fulfilment})`;
}

/**
 * What each order's lines say, read once per order: whether any line the
 * reader may see is still live, to pack, with a driver or delivered. It was
 * four `exists` per order, which over 20,000 orders took 440ms to count by
 * stage; grouped once and joined it takes 35. Joined on the left and never
 * read, Postgres drops the join, so a desk that is not narrowed by stage pays
 * nothing for it.
 */
function deskFlags(db: Db, vendorId: number | null) {
  return db
    .select({
      orderId: orderItems.orderId,
      live: sql<boolean>`bool_or(${orderItems.fulfilment} <> 'cancelled')`.as("desk_live"),
      toPack: sql<boolean>`bool_or(${orderItems.fulfilment} in ('pending', 'preparing'))`.as("desk_to_pack"),
      shipped: sql<boolean>`bool_or(${orderItems.fulfilment} = 'shipped')`.as("desk_shipped"),
      delivered: sql<boolean>`bool_or(${orderItems.fulfilment} = 'delivered')`.as("desk_delivered"),
    })
    .from(orderItems)
    .where(vendorId === null ? undefined : eq(orderItems.vendorId, vendorId))
    .groupBy(orderItems.orderId)
    .as("desk_flags");
}
type DeskFlags = ReturnType<typeof deskFlags>;

/** `deskStage` (`Shared/commerce/sellerDesk.ts`) in SQL; `sellerDesk.test.ts` holds the two to one answer. */
function deskStageSql(flags: DeskFlags) {
  const status = outer(orders.status);
  const method = outer(orders.paymentMethod);
  return sql<DeskStage>`(case
    when ${status} = 'cancelled' then 'cancelled'
    when not coalesce(${flags.live}, false) then 'cancelled'
    when ${status} <> 'refunded' and ${flags.toPack} then 'toDo'
    when ${status} <> 'refunded' and ${flags.shipped} then 'onTheWay'
    when ${method} = 'cod' and ${status} = 'pending_payment' and ${flags.delivered} then 'toCollect'
    else 'done' end)`;
}

/**
 * What the desk's search finds: the reference however it is typed, the name
 * it goes to, and a product or SKU among the reader's own lines. NetLet also
 * finds an order by the shopper's email or phone, which a customer calling in
 * gives; a store is not given those, so its search does not look in them.
 */
function deskSearchSql(typed: string, vendorId: number | null) {
  /* Digits typed on an Arabic keyboard are digits: a reference and a phone
     number are stored in Latin ones. */
  const term = latinDigits(typed).trim();
  const words = searchWords(term);
  const whole = deskMatchSql(term, vendorId);
  /* The phrase as typed, or every word of it somewhere: "sabah noura" finds
     Noura Al-Sabah and "noura lamp" her lamp, while "+965 5080 8606" is still
     found as the one number it is. */
  return words.length > 1 ? sql`(${whole} or (${sql.join(words.map(word => deskMatchSql(word, vendorId)), sql.raw(" and "))}))` : whole;
}

function deskMatchSql(term: string, vendorId: number | null) {
  const lowered = term.toLowerCase();
  const key = referenceKey(term);
  const digits = term.replace(/\D/g, "");
  const parts: SQL[] = [
    sql`lower(coalesce(${outer(orders.contactName)}, '')) like ${likeContains(lowered)}`,
    deskLines(vendorId, sql`(lower(desk_line.product_title) like ${likeContains(lowered)} or lower(coalesce(desk_line.sku, '')) like ${likeContains(lowered)})`),
  ];
  if (key) parts.push(sql`regexp_replace(upper(${outer(orders.reference)}), '[^0-9A-Z]', '', 'g') like ${likeContains(key)}`);
  if (vendorId === null) {
    parts.push(sql`lower(coalesce(${outer(orders.email)}, '')) like ${likeContains(lowered)}`);
    if (digits.length >= 4) parts.push(sql`regexp_replace(coalesce(${outer(orders.contactPhone)}, ''), '[^0-9]', '', 'g') like ${likeContains(digits)}`);
  }
  return sql`(${sql.join(parts, sql.raw(" or "))})`;
}

/** `from` and `to` are Kuwaiti calendar days the order was placed between, either open. */
type DeskRequest = { page?: number; pageSize?: number; view?: DeskView; q?: string; from?: string; to?: string };

/** The desk's date range as moments, Kuwait's days (`dayBounds`): a day that is not one is left open. */
function deskPlacedSql(request: { from?: string; to?: string }) {
  const { start, end } = dayBounds(request.from, request.to);
  return and(start ? gte(orders.placedAt, start) : undefined, end ? lte(orders.placedAt, end) : undefined);
}

/**
 * How many orders are in each stage, for whoever is asking — the desk's
 * filter and the overview's "Orders to prepare" and "Cash to record" tiles.
 */
export async function deskCountsFor(actor: Actor, q?: string, placed: { from?: string; to?: string } = {}): Promise<Record<DeskView, number>> {
  assertCan(actor, "orders.view", actor.kind === "vendor" ? actor.vendorId : undefined);
  const counts = Object.fromEntries(DESK_VIEWS.map(view => [view, 0])) as Record<DeskView, number>;
  const db = await getDb();
  if (!db) return counts;
  const vendorId = actor.kind === "vendor" ? actor.vendorId : null;
  const term = q?.trim().slice(0, MAX_DESK_SEARCH);
  const flags = deskFlags(db, vendorId);
  const grouped = await db
    .select({ stage: deskStageSql(flags), n: sql<number>`count(*)::int` })
    .from(orders)
    .leftJoin(flags, eq(flags.orderId, orders.id))
    .where(and(
      isPlaced(),
      vendorId === null ? undefined : deskLines(vendorId, sql`true`),
      term ? deskSearchSql(term, vendorId) : undefined,
      deskPlacedSql(placed),
    ))
    /* By position: the stage's expression carries its own parameters, and
       written out twice they would be two expressions to Postgres. */
    .groupBy(sql`1`);
  for (const row of grouped) {
    if (isDeskView(row.stage)) counts[row.stage] = row.n;
    counts.all += row.n;
  }
  return counts;
}

/**
 * The orders a desk shows: the reader's own (a store's, or every one for
 * NetLet), narrowed by the search and the stage. The list and the download
 * read through this one filter, so the file holds what the screen listed.
 */
function deskWhere(db: Db, vendorId: number | null, request: { view?: DeskView; q?: string; from?: string; to?: string }) {
  const term = request.q?.trim().slice(0, MAX_DESK_SEARCH);
  const view = request.view && request.view !== "all" ? request.view : null;
  const flags = deskFlags(db, vendorId);
  const mine = and(
    isPlaced(),
    vendorId === null ? undefined : deskLines(vendorId, sql`true`),
    term ? deskSearchSql(term, vendorId) : undefined,
    view ? sql`${deskStageSql(flags)} = ${view}` : undefined,
    deskPlacedSql(request),
  );
  return { flags, mine, term, view };
}

/* What a desk row names of its order is `deskPreview` (`sellerDesk.ts`), kept
   with the desk's other rules so the app's demo answers are made by it too. */
export { DESK_PREVIEW, deskPreview };

export async function listOrdersFor(
  actor: Actor,
  request: DeskRequest = {},
): Promise<Page<SellerOrderRow> & { counts: Record<DeskView, number> }> {
  assertCan(actor, "orders.view", actor.kind === "vendor" ? actor.vendorId : undefined);

  const db = await getDb();
  if (!db) return { ...emptyPage<SellerOrderRow>(request.pageSize), counts: Object.fromEntries(DESK_VIEWS.map(view => [view, 0])) as Record<DeskView, number> };

  const vendorId = actor.kind === "vendor" ? actor.vendorId : null;
  const { flags, mine, term, view } = deskWhere(db, vendorId, request);

  const counts = await deskCountsFor(actor, term, request);
  const total = view ? counts[view] : counts.all;

  const pageSize = clampPageSize(request.pageSize);
  const page = clampPage(request.page ?? 1, total, pageSize);

  const rows = await db
    .select({
      id: orders.id,
      reference: orders.reference,
      status: orders.status,
      paymentMethod: orders.paymentMethod,
      placedAt: orders.placedAt,
      grandTotal: orders.grandTotal,
      deliveryBreakdown: orders.deliveryBreakdown,
      contactName: orders.contactName,
    })
    .from(orders)
    .leftJoin(flags, eq(flags.orderId, orders.id))
    .where(mine)
    .orderBy(desc(orders.placedAt), desc(orders.id))
    .limit(pageSize)
    .offset(offsetFor(page, pageSize));

  if (rows.length === 0) return { rows: [], total, page, pageSize, counts };

  const lines = await db
    .select({
      id: orderItems.id,
      orderId: orderItems.orderId,
      vendorId: orderItems.vendorId,
      lineTotal: orderItems.lineTotal,
      fulfilment: orderItems.fulfilment,
      productId: orderItems.productId,
      productTitle: orderItems.productTitle,
      quantity: orderItems.quantity,
    })
    .from(orderItems)
    .where(inArray(orderItems.orderId, rows.map(row => row.id)));
  /* The lines the reader may see: a store its own, NetLet every one. */
  const seenOf = (orderId: number) => {
    const own = lines.filter(line => line.orderId === orderId);
    return vendorId === null ? own : own.filter(line => line.vendorId === vendorId);
  };
  const previews = new Map(rows.map(row => [row.id, deskPreview(seenOf(row.id))]));
  /* What is still coming, not what was first ordered — the same figure the
     shopper and the driver are shown, so the desk does not quote a cancelled
     sofa back at whoever is reading it. Read beside the previews' photos:
     neither needs the other, and each is a round trip. */
  const [owed, photos] = await Promise.all([
    actor.kind === "vendor" ? null : stillOwedFor(db, rows),
    firstPhotos(db, [...previews.values()].flatMap(preview => preview.shown.map(line => line.productId))),
  ]);

  return {
    rows: rows.map(row => {
      const own = lines.filter(line => line.orderId === row.id);
      const seen = seenOf(row.id);
      const preview = previews.get(row.id)!;
      return {
        id: row.id,
        reference: row.reference,
        status: row.status,
        paymentMethod: row.paymentMethod,
        placedAt: row.placedAt,
        vendorCount: new Set(own.map(line => line.vendorId)).size,
        orderTotal:
          actor.kind === "vendor"
            ? addMoney(...own.filter(line => line.vendorId === actor.vendorId && isKept(line.fulfilment)).map(line => line.lineTotal))
            : owed?.get(row.id)?.owed ?? row.grandTotal,
        stage: deskStage(row, seen),
        toPack: toPackCount(seen),
        placedTotal: actor.kind === "vendor" ? addMoney(...seen.map(line => line.lineTotal)) : row.grandTotal,
        preview: preview.shown.map(line => ({
          title: line.productTitle,
          quantity: line.quantity,
          photoUrl: line.productId === null ? null : photos.get(line.productId) ?? null,
        })),
        moreItems: preview.more,
        units: preview.units,
        deliverTo: row.contactName,
      };
    }),
    total,
    page,
    pageSize,
    counts,
  };
}

/**
 * One order, as the asking party is entitled to see it.
 *
 * A vendor gets their own slice and nothing else — not the other sellers'
 * lines, and not the shopper's grand total, which covers goods that are none
 * of theirs. An admin gets all of it.
 */
export async function getOrderFor(actor: Actor, orderId: number) {
  assertCan(actor, "orders.view", actor.kind === "vendor" ? actor.vendorId : undefined);

  const db = await getDb();
  if (!db) return null;

  const [order] = await db.select().from(orders).where(and(eq(orders.id, orderId), isPlaced())).limit(1);
  if (!order) return null;

  const allLines = await db.select().from(orderItems).where(eq(orderItems.orderId, orderId));

  /*
   * The extras that were bought with each line (3.1.2). The seller is who
   * turns up to fit the thing, so an order desk that does not say a fitting
   * was paid for is an order desk that gets somebody a sofa and no fitter.
   */
  const addonRows = allLines.length
    ? await db
        .select(orderAddonFields(await warrantyLengthsReady(db)))
        .from(orderItemAddons)
        .where(inArray(orderItemAddons.orderItemId, allLines.map(line => line.id)))
    : [];
  const withAddons = allLines.map(line => ({
    ...line,
    addons: addonRows.filter(addon => addon.orderItemId === line.id),
  }));
  /* The day and time of day the shopper asked of each store (0085). */
  const slotsAsked = (await slotsForOrders(db, [order.id])).get(order.id) ?? [];

  if (actor.kind === "vendor") {
    const mine = withAddons.filter(line => line.vendorId === actor.vendorId);
    // Not their order at all: a refusal, rather than an order with no lines,
    // which would confirm that the order exists.
    if (mine.length === 0) return null;
    /* A store that carries its own parcels with no company on NetLet (3.3.13,
       the board's `selfDelivered`) is the driver, and a driver calls the door:
       it is told the number the shopper gave for that. Any other store hands
       its parcel to somebody who already has it, so it is not. */
    const [carrier] = await db
      .select({ mode: vendors.deliveryMode, courierId: vendors.deliveryCourierId })
      .from(vendors)
      .where(eq(vendors.id, actor.vendorId))
      .limit(1);
    const carriesItself = carrier?.mode === "own" && carrier.courierId === null;
    const [slice] = sliceByVendor(
      mine.map(line => ({
        variantId: line.variantId ?? 0,
        productId: line.productId ?? 0,
        vendorId: line.vendorId ?? 0,
        vendorName: line.vendorName,
        productTitle: line.productTitle,
        variantTitle: line.variantTitle,
        sku: line.sku,
        unitPrice: line.unitPrice,
        quantity: line.quantity,
        /* The slice is arithmetic over `lineTotal`, which already covers the
           extras, so re-summing them here would count them twice. */
        addons: [],
        addonsTotal: "0.000",
        bundleId: line.bundleId,
        bundleName: line.bundleName,
        deliveryChoice: line.deliveryChoice === "fast" ? "fast" : "regular",
        /* The slice is arithmetic over money; where the parcel went and what
           it takes to carry it do not enter into it, and both desks read the
           line's own copy. */
        destination: null,
        sizeClass: null,
        weightGrams: null,
        lineTotal: line.lineTotal,
        discountCodeId: line.discountCodeId,
        discountCode: line.discountCode,
        discountAmount: line.discountAmount,
        commissionPercent: line.commissionPercent,
        commissionFixed: line.commissionFixed,
        commissionAmount: line.commissionAmount,
        vendorNet: line.vendorNet,
        preordered: line.preordered,
        preorderReleaseAt: line.preorderReleaseAt,
      })),
    );
    return {
      order: {
        id: order.id,
        reference: order.reference,
        status: order.status,
        placedAt: order.placedAt,
        contactName: order.contactName,
        contactPhone: carriesItself ? order.contactPhone : null,
        /* The seller is who hands the driver a parcel and takes the cash, so
           they need to know it is a cash order. It says how the shopper pays
           for their own goods and nothing about anybody else's. */
        paymentMethod: order.paymentMethod,
        deliveryZoneId: order.deliveryZoneId,
        addressLine: order.addressLine,
        addressNotes: order.addressNotes,
        deliveryPin: order.deliveryPin,
        /* A repeat order (3.1.19): the seller can tell a regular from a first order. */
        subscriptionId: order.subscriptionId,
      },
      lines: mine,
      slice,
      /* Their own store's day alone, never another seller's. */
      deliverySlots: slotsAsked.filter(slot => slot.vendorId === actor.vendorId),
      scope: "vendor" as const,
    };
  }

  return { order, lines: withAddons, slices: null, deliverySlots: slotsAsked, scope: "admin" as const };
}

/** Why a line could not be moved, as a message key the page translates. */
export class FulfilmentRefused extends Error {
  constructor(public readonly reason: "orders.badMove" | "orders.alreadySettled" | "orders.orderClosed" | "orders.lineMoved" | "orders.noStockToRestore" | "fulfilment.netletShips") {
    super(reason);
    this.name = "FulfilmentRefused";
  }
}

/**
 * Move one line through the warehouse.
 *
 * Per line rather than per order because partial shipment is ordinary, and
 * scoped so a vendor can only move their own: the check is against the line's
 * own vendor, so naming somebody else's line id is a refusal rather than a
 * write.
 *
 * ## Three things it did not do, all found by cancelling one line of a real order
 *
 * **It did not enforce `nextStates`.** The rule existed and only the page that
 * draws the buttons asked it, so the API moved a returned line back to
 * "delivered", or a cancelled one straight to "shipped" past re-taking its
 * stock. A hidden button is a courtesy, never a control.
 *
 * **Cancelling did not put the stock back.** The unit was taken at checkout and
 * kept, so every cancelled line was a unit the shelf lost for good. It goes back
 * to the pool it came from now — the pre-order allowance for a pre-ordered line —
 * and restoring a cancelled line takes it again under the same `>=` predicate the
 * checkout uses, so a line cannot be restored on stock that has since sold.
 *
 * **It could cancel a line whose money had already been collected**, which is a
 * refund wearing the wrong name. With the cash in, a cancelled line now owes the
 * shopper money that nothing records, so both cancelling and restoring are
 * refused once payment is collected; refunding the order is the act for that.
 *
 * And the write carries its predicate, the way the stock take does: two people
 * moving one line cannot both be told they were the one who moved it.
 */
export async function setLineFulfilment(
  actor: Actor,
  lineId: number,
  fulfilment: (typeof orderItems.$inferSelect)["fulfilment"],
) {
  const db = await getDb();
  if (!db) throw new Error("Database is not configured");
  const [peek] = await db.select({ productId: orderItems.productId, fulfilment: orderItems.fulfilment }).from(orderItems).where(eq(orderItems.id, lineId)).limit(1);
  /* A cancelled line puts its units back, which can bring a sold-out product
     back for somebody waiting on it; a restore takes them again. */
  const touchesStock = fulfilment === "cancelled" || peek?.fulfilment === "cancelled";
  const moved = await withProductAlerts(touchesStock ? [peek?.productId] : [], () => moveLine(db, actor, lineId, fulfilment));
  if (peek && peek.fulfilment !== fulfilment) {
    if (fulfilment === "cancelled") await tellLineCancelled(lineId);
    else await tellOrderMoved(moved.orderId, fulfilment);
  }
  return moved;
}

/** One order in a download of the desk: what was sold, never who to. */
export type DeskExportOrder = {
  reference: string;
  placedAt: Date;
  status: string;
  paymentMethod: string | null;
  stage: DeskStage;
  lines: {
    productTitle: string;
    variantTitle: string | null;
    sku: string | null;
    quantity: number;
    lineTotal: string;
    fulfilment: string;
    vendorName: string | null;
  }[];
};

/**
 * The desk's orders as a file, for a store's or NetLet's accounts: the
 * orders the list shows (its stage and its search), newest first, at most
 * `MAX_DESK_EXPORT`, each with the reader's own lines — a store's alone, as
 * on the desk. **No name, address, phone or email goes in it**: a file is
 * passed around and kept where a screen is not, and the accounts it is for
 * need what was sold and for how much, not who to.
 */
export async function exportDeskOrders(actor: Actor, request: { view?: DeskView; q?: string; from?: string; to?: string } = {}): Promise<{ orders: DeskExportOrder[]; capped: boolean }> {
  assertCan(actor, "orders.view", actor.kind === "vendor" ? actor.vendorId : undefined);
  const db = await getDb();
  if (!db) return { orders: [], capped: false };
  const vendorId = actor.kind === "vendor" ? actor.vendorId : null;
  const { flags, mine } = deskWhere(db, vendorId, request);
  const heads = await db
    .select({ id: orders.id, reference: orders.reference, status: orders.status, paymentMethod: orders.paymentMethod, placedAt: orders.placedAt })
    .from(orders)
    .leftJoin(flags, eq(flags.orderId, orders.id))
    .where(mine)
    .orderBy(desc(orders.placedAt), desc(orders.id))
    .limit(MAX_DESK_EXPORT + 1);
  const capped = heads.length > MAX_DESK_EXPORT;
  const kept = heads.slice(0, MAX_DESK_EXPORT);
  if (kept.length === 0) return { orders: [], capped };

  const lines = await db
    .select({
      orderId: orderItems.orderId,
      vendorId: orderItems.vendorId,
      vendorName: orderItems.vendorName,
      productTitle: orderItems.productTitle,
      variantTitle: orderItems.variantTitle,
      sku: orderItems.sku,
      quantity: orderItems.quantity,
      lineTotal: orderItems.lineTotal,
      fulfilment: orderItems.fulfilment,
    })
    .from(orderItems)
    .where(and(
      inArray(orderItems.orderId, kept.map(head => head.id)),
      vendorId === null ? undefined : eq(orderItems.vendorId, vendorId),
    ))
    .orderBy(orderItems.orderId, orderItems.id);
  const byOrder = new Map<number, typeof lines>();
  for (const line of lines) byOrder.set(line.orderId, [...(byOrder.get(line.orderId) ?? []), line]);

  return {
    capped,
    orders: kept.map(head => {
      const own = byOrder.get(head.id) ?? [];
      return {
        reference: head.reference,
        placedAt: head.placedAt,
        status: head.status,
        paymentMethod: head.paymentMethod,
        stage: deskStage(head, own),
        lines: own.map(line => ({
          productTitle: line.productTitle,
          variantTitle: line.variantTitle,
          sku: line.sku,
          quantity: line.quantity,
          lineTotal: line.lineTotal,
          fulfilment: line.fulfilment,
          vendorName: line.vendorName,
        })),
      };
    }),
  };
}

/** What moving several orders along answered: how many items and orders moved, and what was refused. */
export type DeskMoveResult = {
  lines: number;
  orders: number;
  refused: { reference: string; reason: FulfilmentRefused["reason"] }[];
};

/**
 * Several orders moved along at once, from the desk (`DESK_MOVES`): every line
 * the reader may move that is still behind `to` goes there, one at a time
 * through `setLineFulfilment`, so each keeps every guard a single press has —
 * the scope, the road, the predicate on the line's state, the notice to the
 * shopper. A line NetLet packs is left for NetLet, as are cancelled and
 * returned ones and a closed order. A refusal is named by the order's
 * reference and its reason, never thrown over the rest.
 */
export async function moveOrdersAlong(actor: Actor, orderIds: readonly number[], to: DeskMove): Promise<DeskMoveResult> {
  assertCan(actor, "orders.manage", actor.kind === "vendor" ? actor.vendorId : undefined);
  const db = await getDb();
  if (!db) throw new Error("Database is not configured");
  const ids = [...new Set(orderIds)].slice(0, MAX_DESK_MOVE);
  const result: DeskMoveResult = { lines: 0, orders: 0, refused: [] };
  if (ids.length === 0) return result;
  const [heads, lines] = await Promise.all([
    db.select({ id: orders.id, reference: orders.reference, status: orders.status }).from(orders).where(inArray(orders.id, ids)).orderBy(orders.id),
    db.select({ id: orderItems.id, orderId: orderItems.orderId, fulfilment: orderItems.fulfilment, centreId: orderItems.centreId })
      .from(orderItems)
      .where(and(inArray(orderItems.orderId, ids), actor.kind === "vendor" ? eq(orderItems.vendorId, actor.vendorId) : undefined))
      .orderBy(orderItems.id),
  ]);
  for (const head of heads) {
    if (head.status === "cancelled" || head.status === "refunded" || !wasPlaced(head.status)) continue;
    const ahead = lines.filter(line => line.orderId === head.id
      && isBehind(line.fulfilment, to)
      && (actor.kind === "customer" || mayMoveLine(line.centreId, actor.kind)));
    let moved = 0;
    for (const line of ahead) {
      try {
        await setLineFulfilment(actor, line.id, to);
        moved += 1;
      } catch (error) {
        if (!(error instanceof FulfilmentRefused)) throw error;
        result.refused.push({ reference: head.reference, reason: error.reason });
      }
    }
    if (moved > 0) {
      result.lines += moved;
      result.orders += 1;
    }
  }
  return result;
}

async function moveLine(
  db: Db,
  actor: Actor,
  lineId: number,
  fulfilment: (typeof orderItems.$inferSelect)["fulfilment"],
) {
  const [line] = await db.select().from(orderItems).where(eq(orderItems.id, lineId)).limit(1);
  if (!line) throw new Error("NOT_FOUND");

  assertCan(actor, "orders.manage", line.vendorId ?? undefined);
  /* A line off NetLet's shelf is NetLet's to pack (4.2): the seller is not
     holding the box, so their "packed" would be a claim about NetLet's floor. */
  if (actor.kind !== "customer" && !mayMoveLine(line.centreId, actor.kind)) throw new FulfilmentRefused("fulfilment.netletShips");

  /* An order still waiting to be paid online is nobody's to pack yet. */
  const [order] = await db.select({ status: orders.status }).from(orders).where(eq(orders.id, line.orderId)).limit(1);
  if (!order || !wasPlaced(order.status)) throw new Error("NOT_FOUND");

  if (line.fulfilment === fulfilment) return line;
  if (!nextStates(line.fulfilment).includes(fulfilment)) throw new FulfilmentRefused("orders.badMove");

  const cancelling = fulfilment === "cancelled";
  const restoring = line.fulfilment === "cancelled";
  const pool: Pool = line.preordered ? "preorder" : "stock";

  if (cancelling || restoring) {
    /* An order closed by its last line going is not reopened by a restore: the
       shopper's card balance and points went back when it closed. */
    if (order.status === "cancelled") throw new FulfilmentRefused("orders.orderClosed");
    /* Money already taken is given back by a return — except money a gateway
       took before anything left: that line can still be cancelled, and what
       was paid for it goes back through the gateway by itself. Never restored,
       since its money has gone back. */
    const throughGateway = order.status === "paid" && await isGatewayPaid(db, line.orderId);
    if (order.status !== "pending_payment" && !(cancelling && throughGateway)) throw new FulfilmentRefused("orders.alreadySettled");
  }

  /* Restoring takes the units back first, under the checkout's own predicate,
     and from the pool the line was sold from — a pre-ordered line restored onto
     ordinary stock would invent a promise nobody made. */
  if (restoring && line.variantId !== null) {
    const taken = pool === "stock"
      ? await takeStock(db, line.variantId, line.quantity)
      : await takePreorder(db, line.variantId, line.quantity);
    /* A shelf that has since changed hands is not this line's: it was sold
       from one place and is restored from that same place, or not at all. */
    if (taken && taken.centreId !== line.centreId) {
      await returnUnits(db, line.variantId, line.quantity, pool);
      throw new FulfilmentRefused("orders.noStockToRestore");
    }
    if (!taken) throw new FulfilmentRefused("orders.noStockToRestore");
  }

  /*
   * `delivered_at` is stamped here and nowhere else, because it is what the
   * return window and review eligibility are both measured from — a line that
   * says "delivered" with no date is a parcel nobody can review or send back.
   *
   * Moved *away* from delivered it is cleared, which is the uncomfortable half
   * and still right: a seller correcting a mis-click has said the parcel has
   * not arrived, and leaving the date would hold a return window open on it.
   */
  const deliveredAt = fulfilment === "delivered" ? (line.deliveredAt ?? new Date()) : null;

  const moved = await db
    .update(orderItems)
    .set({ fulfilment, deliveredAt })
    .where(and(eq(orderItems.id, lineId), eq(orderItems.fulfilment, line.fulfilment)))
    .returning({ id: orderItems.id });
  if (moved.length === 0) {
    /* Somebody moved it first. Hand back what restoring took. */
    if (restoring && line.variantId !== null) await returnUnits(db, line.variantId, line.quantity, pool);
    throw new FulfilmentRefused("orders.lineMoved");
  }

  if (cancelling && line.variantId !== null) await returnUnits(db, line.variantId, line.quantity, pool, line.centreId);
  if (cancelling) await closeIfNothingLeft(db, line.orderId);
  /* A product's code whose every line is now cancelled is the shopper's again (0074). */
  if (cancelling) await releaseLineCodes(db, line.orderId);
  /* Paid through a gateway, what this line cost goes back by itself. */
  if (cancelling && order.status === "paid") {
    await sendRefundQuietly(await db.transaction(async raw => {
      const tx = raw as unknown as Db;
      const refund = await askRefundOfCancelled(tx, line.orderId, actor.kind === "customer" ? null : actor.userId);
      /* Closed whole, everything has gone back already. */
      const [after] = await tx.select({ status: orders.status }).from(orders).where(eq(orders.id, line.orderId)).limit(1);
      if (after?.status === "paid") await giveBackUnusedStoredValue(tx, line.orderId);
      return refund;
    }));
  }
  /* Arrived after its cash was collected: a held referral commission now
     matures at the end of the window that runs from today (3.1.14). */
  if (deliveredAt && !line.deliveredAt) await extendReferralHold(db, [lineId], deliveredAt);
  /* An order paid online is finished when nothing of it is still coming. */
  if (order.status === "paid") await completeOnlineOrder(line.orderId);
  return { ...line, fulfilment, deliveredAt };
}

/**
 * Close an unpaid order whose every line has been cancelled, and give back
 * what the shopper paid toward it in anything but cash.
 *
 * A line going takes its own total off what the driver collects, and the
 * order-level reductions stay whole (`collection.ts`). That is right while
 * something is still coming; once nothing is, the gift card's balance, the
 * points and the discount code's use were all spent on an order that delivers
 * nothing, and nothing gave them back — the shopper paid KWD 10 of a card for
 * a sofa the seller never had. Placing an order hands all three back when a
 * later step refuses; this is the same promise kept after the order exists.
 *
 * **Exactly once, by the order's own status.** Two sellers cancelling the last
 * two lines of one basket at once both read the lines after their own write,
 * so at least one sees them all gone and possibly both do; the `UPDATE` from
 * `pending_payment` lets one of them through. Everything it returns is in the
 * same transaction as that move, so a card is never closed without its
 * balance going back.
 *
 * Points come back as an entry of their own rather than by deleting the
 * spend: the order existed, and the shopper's history should say what happened
 * to it. A gift card's use row goes, so its uses and its balance still add up
 * to what it was issued for. An agreed price the order used is free again.
 */
export async function closeIfNothingLeft(db: Db, orderId: number): Promise<boolean> {
  const lines = await db.select({ fulfilment: orderItems.fulfilment }).from(orderItems).where(eq(orderItems.orderId, orderId));
  if (lines.length === 0 || lines.some(one => one.fulfilment !== "cancelled")) return false;

  return db.transaction(async tx => {
    /* Paid through a gateway, an order closes too: its money goes back through
       the gateway (`paymentRefunds.ts`), and the rest here as ever. */
    const throughGateway = await isGatewayPaid(tx as unknown as Db, orderId);
    const [closed] = await tx
      .update(orders)
      .set({ status: "cancelled" })
      .where(and(eq(orders.id, orderId), inArray(orders.status, throughGateway ? ["pending_payment", "paid"] : ["pending_payment"])))
      .returning(givenBackFields);
    if (!closed) return false;

    await giveBackStoredValue(tx as unknown as Db, orderId, closed);
    /* An order paid online on NetLet's test page and then cancelled whole:
       the payment reads as given back. */
    await refundTestPayment(tx as unknown as Db, orderId);
    return true;
  });
}

const givenBackFields = {
  userId: orders.userId,
  pointsSpent: orders.pointsSpent,
  giftCardCode: orders.giftCardCode,
  giftCardValue: orders.giftCardValue,
};

/** The gift card, the points, the codes and the agreed price an order that delivers nothing had used. */
async function giveBackStoredValue(
  tx: Db,
  orderId: number,
  closed: { userId: number | null; pointsSpent: number; giftCardCode: string | null; giftCardValue: string },
): Promise<void> {
  if (closed.giftCardCode && toFils(closed.giftCardValue) > 0n) {
    await refundGiftCard(tx, closed.giftCardCode, closed.giftCardValue);
    await tx.delete(giftCardUses).where(eq(giftCardUses.orderId, orderId));
  }
  if (closed.userId !== null && closed.pointsSpent > 0) {
    await tx.insert(pointEntries).values({ userId: closed.userId, points: closed.pointsSpent, reason: "order_cancelled", orderId });
  }
  await tx.delete(discountRedemptions).where(eq(discountRedemptions.orderId, orderId));
  await tx.update(priceOffers).set({ usedOnOrderId: null }).where(eq(priceOffers.usedOnOrderId, orderId));
}

/**
 * Part of the gift card and the points an order used, given back to the
 * shopper: the card's balance and its use row, and the points as an entry of
 * their own, since the order goes on existing. The caller restates the order.
 */
export async function giveBackPartOfStoredValue(
  tx: Db,
  order: { id: number; userId: number | null; giftCardCode: string | null },
  back: { giftCard: string; points: string },
  /** A returned item's part, which names the item: the order's own figures stay as they were. */
  returned?: { orderItemId: number | null },
): Promise<void> {
  if (order.giftCardCode && toFils(back.giftCard) > 0n) {
    await refundGiftCard(tx, order.giftCardCode, back.giftCard);
    /* The use row is what of the card is still in the order, which a return
       lowers without restating the order, so it is read here. */
    const [use] = await tx.select({ amount: giftCardUses.amount }).from(giftCardUses).where(eq(giftCardUses.orderId, order.id)).limit(1);
    if (use && toFils(use.amount) <= toFils(back.giftCard)) await tx.delete(giftCardUses).where(eq(giftCardUses.orderId, order.id));
    else if (use) await tx.update(giftCardUses).set({ amount: subtractMoney(use.amount, back.giftCard) }).where(eq(giftCardUses.orderId, order.id));
  }
  const points = Number(toFils(back.points) / FILS_PER_POINT);
  if (points > 0 && order.userId !== null) {
    await tx.insert(pointEntries).values({
      userId: order.userId, points, reason: returned ? "item_returned" : "order_changed", orderId: order.id, orderItemId: returned?.orderItemId ?? null,
    });
  }
}

/**
 * Once an order is settled, the points and gift card it used beyond what it
 * came to go back. A store cancelling a KWD 61 sofa on an order a KWD 50 card
 * paid for left the shopper a KWD 0.750 mug and an empty card: what the driver
 * collects is floored at nothing, and the rest of the card was simply gone.
 *
 * **At settlement, not at the cancel**, because an unpaid order's cancelled
 * line can still be restored, and a card given back and spent in between could
 * not pay for it again. Nothing is restored after this. The order is restated
 * with it — the card and points as they were really used, the total up by as
 * much — so its receipt, its invoice and what is owed go on adding up, and a
 * second call finds nothing over.
 */
async function giveBackUnusedStoredValue(tx: Db, orderId: number): Promise<void> {
  const [order] = await tx
    .select({
      id: orders.id, grandTotal: orders.grandTotal, deliveryBreakdown: orders.deliveryBreakdown,
      pointsValue: orders.pointsValue, ...givenBackFields,
    })
    .from(orders)
    .where(eq(orders.id, orderId))
    .for("update");
  if (!order || (toFils(order.pointsValue) === 0n && toFils(order.giftCardValue) === 0n)) return;
  const [over, left] = [await storedValueOverFor(tx, order), await storedLeftIn(tx, orderId)];
  /* Less what a return on the order has already given back. */
  const least = (a: string, b: string) => (toFils(a) < toFils(b) ? a : b);
  const back = { giftCard: least(over.giftCard, left.giftCard), points: least(over.points, left.points) };
  if (toFils(back.giftCard) + toFils(back.points) > 0n) {
    await giveBackPartOfStoredValue(tx, order, back);
    await tx
      .update(orders)
      .set({
        giftCardValue: subtractMoney(order.giftCardValue, back.giftCard),
        pointsValue: subtractMoney(order.pointsValue, back.points),
        pointsSpent: order.pointsSpent - Number(toFils(back.points) / FILS_PER_POINT),
        grandTotal: addMoney(addMoney(order.grandTotal, back.giftCard), back.points),
      })
      .where(eq(orders.id, orderId));
  }
  /* An item already sent back was given money this cancel has now also taken out of the payment. */
  await giveBackPartOfStoredValue(tx, order, await storedOwedAfterReturns(tx, orderId), { orderItemId: null });
}

/**
 * Let go of an order nobody paid for (`onlineOrder.ts`): its goods back on the
 * shelf they came off, its points, gift card, codes and agreed price back to
 * the shopper. The order stays `awaiting_payment` with every line cancelled,
 * which is what `onlineOrderStage` reads as dropped — it was never a sale, so
 * no list, report or store ever names it, a cancelled order included.
 *
 * Exactly once, by the lines: under the order's lock only the first caller
 * finds any still pending. The caller asks the gateway first and holds the lock.
 */
export async function dropAwaitingOrder(tx: Db, orderId: number): Promise<boolean> {
  const [order] = await tx
    .select({ status: orders.status, ...givenBackFields })
    .from(orders)
    .where(eq(orders.id, orderId))
    .for("update");
  if (!order || order.status !== "awaiting_payment") return false;
  const gone = await tx
    .update(orderItems)
    .set({ fulfilment: "cancelled" })
    .where(and(eq(orderItems.orderId, orderId), eq(orderItems.fulfilment, "pending")))
    .returning({ variantId: orderItems.variantId, quantity: orderItems.quantity, preordered: orderItems.preordered, centreId: orderItems.centreId });
  if (gone.length === 0) return false;
  for (const line of gone) {
    if (line.variantId !== null) await returnUnits(tx, line.variantId, line.quantity, line.preordered ? "preorder" : "stock", line.centreId);
  }
  await giveBackStoredValue(tx, orderId, order);
  return true;
}

/** Why the shopper's own cancel was refused, said as a message key. */
export class OrderCancelRefused extends Error {
  constructor(public readonly reason: CancelRefusal | "orders.detailMissing") {
    super(reason);
    this.name = "OrderCancelRefused";
  }
}

/**
 * The shopper cancels their own order before a driver has collected any of it
 * (`shopperCancelState`), on the owner's word.
 *
 * **One transaction, under a lock on the order's lines.** A store moving a
 * line to "preparing" at the same moment waits for this to finish and then
 * finds the line cancelled (`orders.lineMoved`); the other way round, this
 * reads the moved line and refuses with `orders.cancelStarted` — never half a
 * basket cancelled. Every pending line goes back to the pool it was sold from,
 * the seller's cancel's own `returnUnits`, and `closeIfNothingLeft` gives back
 * the points, the gift card, the code and an agreed price inside the same
 * transaction, so a cancel that fails half-way hands nothing back twice.
 *
 * Nobody is told by a notice: the shopper pressed it and the page says so, and
 * a store has no notice kind for it yet (the enum is the schema's), so the
 * store's desk shows the lines as cancelled.
 */
export async function cancelOrderForShopper(userId: number, reference: string): Promise<{ cancelled: number }> {
  const db = await getDb();
  if (!db) throw new Error("Database is not configured");

  const [order] = await db
    .select({ id: orders.id })
    .from(orders)
    .where(and(eq(orders.reference, reference), eq(orders.userId, userId), isPlaced()))
    .limit(1);
  if (!order) throw new OrderCancelRefused("orders.detailMissing");
  const products = await db.select({ productId: orderItems.productId }).from(orderItems).where(eq(orderItems.orderId, order.id));

  /* A cancelled line puts its units back, which can bring a sold-out product
     back for somebody waiting on it. */
  let refund: number | null = null;
  const result = await withProductAlerts(products.map(row => row.productId), () => db.transaction(async tx => {
    const [locked] = await tx.select({ status: orders.status }).from(orders).where(eq(orders.id, order.id)).for("update");
    const lines = await tx
      .select({
        id: orderItems.id,
        fulfilment: orderItems.fulfilment,
        variantId: orderItems.variantId,
        quantity: orderItems.quantity,
        preordered: orderItems.preordered,
        centreId: orderItems.centreId,
      })
      .from(orderItems)
      .where(eq(orderItems.orderId, order.id))
      .for("update");
    /* Paid through a gateway it can still be cancelled before a driver has it,
       and the money goes back through the gateway by itself. */
    const paidThroughGateway = locked.status === "paid" && await isGatewayPaid(tx as unknown as Db, order.id);
    const state = shopperCancelState({ ...locked, paidThroughGateway }, lines);
    if (!state.cancellable) throw new OrderCancelRefused(state.reason);

    /* Everything still in the stores' hands — received or being packed. */
    const pending = lines.filter(line => line.fulfilment === "pending" || line.fulfilment === "preparing");
    const moved = await tx
      .update(orderItems)
      .set({ fulfilment: "cancelled", deliveredAt: null })
      .where(and(eq(orderItems.orderId, order.id), inArray(orderItems.fulfilment, ["pending", "preparing"])))
      .returning({ id: orderItems.id });
    if (moved.length !== pending.length) throw new OrderCancelRefused("orders.cancelStarted");

    for (const line of pending) {
      if (line.variantId !== null) {
        await returnUnits(tx as unknown as Db, line.variantId, line.quantity, line.preordered ? "preorder" : "stock", line.centreId);
      }
    }
    await closeIfNothingLeft(tx as unknown as Db, order.id);
    refund = paidThroughGateway ? await askRefundOfCancelled(tx as unknown as Db, order.id, userId) : null;
    return { cancelled: moved.length };
  }));
  await sendRefundQuietly(refund);
  return result;
}

/**
 * The order's parcels as steps (`stepsForOrder`), with each line's band read
 * the way the bag reads it: the product's own over its store's, the store's
 * fast band for a fast trip, nothing for a pre-order.
 *
 * The bands are today's, not frozen at the sale — an order stores no band —
 * so the page says the date is the store's estimate rather than a promise.
 */
export async function orderStepsFor(
  order: { placedAt: Date; status: string },
  lines: (typeof orderItems.$inferSelect)[],
): Promise<OrderTrack> {
  const db = await getDb();
  const productIds = [...new Set(lines.map(line => line.productId).filter((id): id is number => id !== null))];
  const vendorIds = [...new Set(lines.map(line => line.vendorId).filter((id): id is number => id !== null))];
  const productSpeeds = new Map<number, string | null>();
  const vendorSpeeds = new Map<number, { regular: string | null; fast: string | null }>();
  if (db && productIds.length > 0) {
    for (const row of await db.select({ id: products.id, speed: products.deliverySpeed }).from(products).where(inArray(products.id, productIds))) {
      productSpeeds.set(row.id, row.speed);
    }
  }
  if (db && vendorIds.length > 0) {
    for (const row of await db.select({ id: vendors.id, regular: vendors.deliverySpeed, fast: vendors.fastDeliverySpeed }).from(vendors).where(inArray(vendors.id, vendorIds))) {
      vendorSpeeds.set(row.id, { regular: row.regular, fast: row.fast });
    }
  }

  const track = stepsForOrder(order, lines.map(line => {
    const store = line.vendorId === null ? undefined : vendorSpeeds.get(line.vendorId);
    const fast = line.deliveryChoice === "fast";
    const speed = fast
      ? (isDeliverySpeed(store?.fast) ? store.fast : null)
      : speedForLine({ preordered: line.preordered }, store?.regular, line.productId === null ? null : productSpeeds.get(line.productId));
    return {
      lineId: line.id,
      vendorId: line.vendorId,
      vendorName: line.vendorName,
      productTitle: line.productTitle,
      variantTitle: line.variantTitle,
      quantity: line.quantity,
      fulfilment: line.fulfilment,
      destination: line.destination,
      centreId: line.centreId,
      deliveryChoice: line.deliveryChoice,
      deliveredAt: line.deliveredAt,
      preordered: line.preordered,
      preorderReleaseAt: line.preorderReleaseAt,
      speed,
    };
  }));
  /* A parcel still on its way says the last time the driver could not hand it
     over (0096): the reason in NetLet's words and when, never the driver's
     note. Asked only when something is on its way. */
  const orderId = lines[0]?.orderId;
  if (orderId !== undefined && track.parcels.some(parcel => parcel.step === "onTheWay")) {
    const last = await lastAttemptsForShopper(orderId);
    for (const parcel of track.parcels) {
      if (parcel.step === "onTheWay") parcel.attempt = last.get(parcel.key) ?? null;
    }
  }
  return track;
}

/**
 * Record that a driver collected the cash (3.2.2).
 *
 * This is the moment a cash order becomes paid, and it is deliberately a
 * separate act from placing it: at checkout nothing had changed hands, and
 * marking it `paid` there would have put revenue in the finance panel that
 * nobody had collected.
 *
 * The predicate lives inside the `UPDATE`, the way the stock take does, so two
 * people pressing it cannot both be told they were the one who recorded it.
 */
export async function recordCashCollected(actor: Actor, orderId: number): Promise<boolean> {
  const db = await getDb();
  if (!db) return false;

  const [order] = await db
    .select({ id: orders.id, userId: orders.userId })
    .from(orders)
    .where(eq(orders.id, orderId))
    .limit(1);
  if (!order) return false;

  /* Scoped like every other order read: a vendor may only touch an order that
     holds one of their lines, and the guard is beside the query. Recording the
     cash is the order desk's act, not only reading it. */
  assertCan(actor, "orders.manage", actor.kind === "vendor" ? actor.vendorId : undefined);
  const scope = await getOrderFor(actor, orderId);
  if (!scope) return false;

  const collected = await db.transaction(async tx => {
    const updated = await tx
      .update(orders)
      .set({ status: "paid", paymentCollectedAt: new Date() })
      .where(and(
        eq(orders.id, orderId),
        eq(orders.paymentMethod, "cod"),
        eq(orders.status, "pending_payment"),
      ))
      .returning({ id: orders.id });
    if (updated.length === 0) return false;
    await giveBackUnusedStoredValue(tx as unknown as Db, orderId);
    return true;
  });
  if (!collected) return false;
  await completeSale(db, orderId, order.userId);
  return true;
}

/**
 * What a sale sets off once its money is in and its goods have arrived: the
 * referral, the shares of it, and the invoice. A cash order's moment is the
 * cash; one paid online first is finished when nothing of it is still coming
 * (`completeOnlineOrder`), or an item cancelled afterwards would already have
 * been invoiced and earned on.
 */
async function completeSale(db: Db, orderId: number, userId: number | null): Promise<void> {
  /*
   * This is the moment a referral pays (3.1.14), and it is here rather than at
   * placement on purpose: a cash order nobody collects has earned nobody
   * anything. It rides on the update having landed, so the exactly-once the
   * predicate above gives the payment gives the points too — and
   * `qualifyReferral` claims its row with a predicate of its own regardless.
   */
  if (userId && await qualifyReferral(db, userId, orderId)) await alertIfRiskyReferral(userId);
  /* The product links' and the inviter's commissions (3.1.14), at the same
     moment, held until each line's return window has passed. */
  await affiliateQuietly(() => creditReferralCommissions(db, orderId), `credit the referral commissions for order ${orderId}`);
  /* An affiliate's share is earned at the same moment and for the same
     reason (3.7) — and exactly once, by the ledger's own index. */
  await affiliateQuietly(() => creditAffiliate(db, orderId), `credit the affiliate for order ${orderId}`);

  /* The sale is complete, so it is invoiced (3.6.6) — after the payment has
     landed and without undoing it if issuing fails; the next read repairs. */
  await issueQuietly(() => issueInvoice(orderId), `the invoice for order ${orderId}`);
}

/**
 * Finish an order paid through a gateway once every line of it has arrived,
 * been cancelled or come back. Safe to ask again: the ledger's own indexes and
 * the invoice's one-per-order make each part happen once. Never throws into
 * the parcel's move it follows.
 */
export async function completeOnlineOrder(orderId: number): Promise<void> {
  try {
    const db = await getDb();
    if (!db) return;
    const [order] = await db.select({ status: orders.status, userId: orders.userId }).from(orders).where(eq(orders.id, orderId)).limit(1);
    if (order?.status !== "paid" || !(await isGatewayPaid(db, orderId))) return;
    const lines = await db.select({ fulfilment: orderItems.fulfilment }).from(orderItems).where(eq(orderItems.orderId, orderId));
    const coming = lines.some(line => line.fulfilment !== "delivered" && line.fulfilment !== "cancelled" && line.fulfilment !== "returned");
    if (coming || lines.every(line => line.fulfilment === "cancelled")) return;
    await completeSale(db, orderId, order.userId);
  } catch (error) {
    console.error(`[orders] could not finish order ${orderId}, paid online`, error);
  }
}
