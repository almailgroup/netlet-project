/**
 * Commerce router — the storefront's tRPC surface.
 *
 * Thin on purpose: zod validates, then `Backend/src/services/catalog.ts` does the work. The
 * procedure names and their output shapes are the contract the whole client
 * is written against, so they outlived the Shopify backend that first defined
 * them and would outlive this one too.
 *
 * Every procedure is public. Browsing and filling a bag do not require an
 * account — NetLet asks for one at checkout, not at the door.
 */

import { storesSelling } from "../services/storesSelling.js";
import { DELIVERY_CHOICES } from "../../../Shared/commerce/delivery.js";
import { DELIVERY_WINDOWS } from "../../../Shared/commerce/deliverySlots.js";
import { DAY_ONLY } from "../../../Shared/kuwaitDay.js";
import { setStoreDelivery, StoreDeliveryRefused } from "../services/deliverySlots.js";
import { listBestsellers, listBrands, listTrending } from "../services/homeShelves.js";
import { currencyRates } from "../services/currencyRates.js";
import { z } from "zod";
import { rowId, rowIdText, skipInput } from "../core/schemas.js";
import {
  addCartLines,
  createCart,
  getCart,
  getCollectionByHandle,
  getProductByHandle,
  listGroceries,
  getStorePage,
  listCollections,
  listProducts,
  listProductsByIds,
  listStoreCards,
  relatedTo,
  removeCartLines,
  setLineCode,
  clearLineCode,
  setLineDeliveryChoice,
  STORE_INDEX_LIMIT,
  updateCartLines,
} from "../services/catalog.js";
import { publicProcedure, router } from "../core/trpc.js";
import { MAX_LINE_QUANTITY, MAX_PRODUCTS_BY_ID } from "../../../Shared/commerce/types.js";
import { bundlesForVariant } from "../services/bundles.js";
import { publishedDepartmentCounts, publishedRefurbishedSummary, publishedSubcategoryCounts } from "../services/inventory.js";
import { AddressError, setLineDestination } from "../services/addresses.js";
import { onlinePaymentsLive } from "../services/onlineOffer.js";
import { TRPCError } from "@trpc/server";
import { returnWindowDays } from "../services/settings.js";
import { checkVoucherAllowed, recordVoucherMiss } from "../services/rateLimit.js";
import { recordProductView } from "../services/productViews.js";
import { VIEW_CHANNELS, VIEW_SOURCES } from "../../../Shared/commerce/productViews.js";

/**
 * Which language to read merchant data in.
 *
 * Product titles and descriptions have their own Arabic columns, so unlike UI
 * copy they are chosen server-side. Absent, English.
 */
const localeSchema = z.enum(["en", "ar"]).optional();

const cartLineInputSchema = z.object({
  variantId: rowIdText,
  quantity: z.number().int().min(1).max(MAX_LINE_QUANTITY),
  /* The optional extras ticked on this line (3.1.2). Ids only — the price is
     read from the catalog, and an id the product does not offer is dropped. */
  addonIds: z.array(rowIdText).max(20).optional(),
  /* Which bundle put this line here (3.3.11). The *price* is never sent: the
     server reads the bundle and splits its price itself. */
  bundleId: rowId.optional(),
});

const cartLineUpdateSchema = z.object({
  lineId: rowIdText,
  /** 0 means "remove this line" — the route forwards to removeLines. */
  quantity: z.number().int().min(0).max(MAX_LINE_QUANTITY),
});

export const commerceRouter = router({
  products: router({
    list: publicProcedure
      .input(
        z
          .object({
            first: z.number().int().min(1).max(100).optional(),
            collectionHandle: z.string().min(1).optional(),
            /* One of that department's subcategories, read over its whole
               shelf rather than its newest hundred. */
            subcategory: z.string().min(1).max(64).optional(),
            locale: localeSchema,
            /* The refurbished section's own shelf; the new shop's when absent. */
            condition: z.enum(["new", "refurbished"]).optional(),
            /* Each narrows the whole shelf before the hundred is taken — the
               Deals page, a brand's page, an occasion's — where the page used
               to narrow the newest hundred it had been given. */
            onOffer: z.boolean().optional(),
            brands: z.array(z.string().min(1).max(500)).max(20).optional(),
            occasions: z.array(z.string().min(1).max(64)).max(10).optional(),
          })
          .optional()
      )
      .query(async ({ input }) => {
        return listProducts(input ?? {});
      }),
    byHandle: publicProcedure
      .input(z.object({ handle: z.string().min(1), locale: localeSchema }))
      .query(async ({ input }) => {
        return getProductByHandle(input.handle, input.locale ?? "en");
      }),
    /** Others of a product's kind, for its page (`relatedTo`). */
    related: publicProcedure
      .input(z.object({ id: rowIdText, locale: localeSchema }))
      .query(({ input }) => relatedTo(Number(input.id), input.locale ?? "en")),
    /**
     * Named products, in the order named — what a wishlist, a gift list and
     * Saved draw. They held storefront ids and looked them up in the newest
     * hundred (Saved in the newest sixty), so anything older read as gone.
     * Only what the shop would show comes back; an id that is not a row id —
     * a saved heart from before the catalogue was NetLet's own — is dropped
     * rather than refusing the rest.
     */
    byIds: publicProcedure
      .input(z.object({ ids: z.array(z.string().min(1).max(191)).max(MAX_PRODUCTS_BY_ID), locale: localeSchema }))
      .query(({ input }) => {
        const ids = [...new Set(input.ids.filter(id => rowIdText.safeParse(id).success).map(Number))];
        return listProductsByIds(ids, input.locale ?? "en");
      }),
  }),
  /**
   * A product's page was opened (migration 0084): one more view, and one more
   * visitor when the device says it has not counted this product today. Who
   * opened it is never kept; the store's own team and NetLet's staff are not
   * counted, and the answer is only whether this one was.
   */
  recordView: publicProcedure
    .input(z.object({
      productId: rowId,
      channel: z.enum(VIEW_CHANNELS),
      source: z.enum(VIEW_SOURCES),
      firstToday: z.boolean(),
    }))
    .mutation(({ ctx, input }) =>
      recordProductView(input, { userId: ctx.user?.id ?? null, admin: ctx.user?.role === "admin" }),
    ),
  /** Products on sale per department, so the navigation can leave out an empty one. */
  departmentCounts: publicProcedure.query(() => publishedDepartmentCounts()),
  /** Each department's subcategories' counts, for the Categories page. */
  subcategoryCounts: publicProcedure.query(() => publishedSubcategoryCounts()),
  /**
   * How many refurbished products are on sale, in all and per department —
   * whether the shop draws its ways into the refurbished section, and the
   * section's department chips.
   */
  refurbishedSummary: publicProcedure.query(() => publishedRefurbishedSummary()),
  /**
   * The day's rates for the display currency (`Shared/commerce/currency.ts`):
   * one figure for everybody, the reference table whenever the feed is not
   * there. Prices are still charged in dinars.
   */
  currencyRates: publicProcedure.query(() => currencyRates()),
  /**
   * The shop's policy figures a page quotes — today the return window, which
   * an administrator sets (`returns.windowDays`). One figure for everybody,
   * so the product page, checkout and the returns page say the number the
   * order page then holds the shopper to.
   */
  policy: publicProcedure.query(async () => ({
    returnWindowDays: await returnWindowDays(),
    /* Whether real money is taken online: "coming soon" is said until it is. */
    onlinePayments: await onlinePaymentsLive(),
  })),
  /** The home page's Bestsellers: units sold over the last ninety days. */
  bestsellers: publicProcedure
    .input(z.object({ locale: localeSchema }).optional())
    .query(({ input }) => listBestsellers(input?.locale ?? "en")),
  /** The home page's Trending: what was bought, bagged, hearted and wished for this week. */
  trending: publicProcedure
    .input(z.object({ locale: localeSchema }).optional())
    .query(({ input }) => listTrending(input?.locale ?? "en")),
  /** The home page's Shop by brand: the Brand rows of the live catalogue, counted. */
  brands: publicProcedure.query(() => listBrands()),
  /** Stores with something on sale, the busiest first: the home page's row, and every one on `/stores`. */
  stores: publicProcedure
    .input(z.object({ locale: localeSchema, limit: z.number().int().min(1).max(STORE_INDEX_LIMIT).optional() }).optional())
    .query(({ input }) => listStoreCards(input?.locale ?? "en", input?.limit)),
  /**
   * The stores that sell in a department, or one of its subcategories, the
   * one selling the most first (`storesSelling`): the Categories page's
   * stores and the row over a subcategory's products.
   */
  storesSelling: publicProcedure
    .input(z.object({ department: z.string().trim().min(1).max(120), sub: z.string().trim().max(60).nullish(), locale: localeSchema }))
    .query(({ input }) => storesSelling(input)),
  /** One store's public page — null for an address no approved store answers to. */
  store: publicProcedure
    .input(z.object({ slug: z.string().min(1).max(120), locale: localeSchema }))
    .query(({ input }) => getStorePage(input.slug, input.locale ?? "en")),
  collections: router({
    list: publicProcedure
      .input(z.object({ first: z.number().int().min(1).max(50).optional(), locale: localeSchema }).optional())
      .query(async ({ input }) => {
        return listCollections(input?.first ?? 50, input?.locale ?? "en");
      }),
    byHandle: publicProcedure
      .input(z.object({ handle: z.string().min(1), locale: localeSchema }))
      .query(async ({ input }) => {
        return getCollectionByHandle(input.handle, input.locale ?? "en");
      }),
  }),
  /**
   * NetLet Groceries' shelf (`listGroceries`): the grocery products, newest
   * first, and each one's aisle by its id. What the app's grocery button on
   * the home page switches to.
   */
  groceries: publicProcedure
    .input(z.object({ locale: localeSchema }).optional())
    .query(({ input }) => listGroceries(input?.locale ?? "en")),
  /**
   * Bundles a shopper could buy (3.3.11).
   *
   * Public, because it is shelf information: what is in the set, what it
   * saves, and whether every member can still be bought. The permit rule and
   * the availability rule are both applied on the read in `loadBundles`, so a
   * page cannot show a set the shop may not advertise.
   */
  bundlesForVariant: publicProcedure
    .input(z.object({ variantId: rowIdText }))
    .query(({ input }) => bundlesForVariant(Number(input.variantId))),

  cart: router({
    create: publicProcedure
      .input(z.object({ lines: z.array(cartLineInputSchema).min(1).max(50), skip: skipInput }))
      .mutation(async ({ ctx, input }) => {
        // A signed-in shopper's cart is attached to the account as it is
        // created, so it is already theirs on the next device.
        return createCart(input.lines, ctx.user?.id ?? null, input.skip);
      }),
    /**
     * The bag, every line drawn and every figure of the lines chosen for this
     * checkout: `skip` is what the shopper left out (`cartChoice.ts`), kept on
     * their device and sent with every read and write of the bag, so each
     * answer is already the checkout they are looking at.
     */
    get: publicProcedure
      .input(z.object({ cartId: z.string().min(1), skip: skipInput }))
      .query(async ({ input }) => {
        return getCart(input.cartId, input.skip);
      }),
    addLines: publicProcedure
      .input(
        z.object({
          cartId: z.string().min(1),
          lines: z.array(cartLineInputSchema).min(1).max(50),
          skip: skipInput,
        })
      )
      .mutation(async ({ input }) => {
        return addCartLines(input.cartId, input.lines, input.skip);
      }),
    updateLines: publicProcedure
      .input(
        z.object({
          cartId: z.string().min(1),
          lines: z.array(cartLineUpdateSchema).min(1).max(50),
          skip: skipInput,
        })
      )
      .mutation(async ({ input }) => {
        // qty 0 means "remove this line" — split the request so the client
        // never has to call two procedures for a single user gesture.
        const toRemove = input.lines.filter(l => l.quantity === 0).map(l => l.lineId);
        const toUpdate = input.lines.filter(l => l.quantity > 0);

        let cart = null;
        if (toUpdate.length) {
          cart = await updateCartLines(input.cartId, toUpdate, input.skip);
        }
        if (toRemove.length) {
          cart = await removeCartLines(input.cartId, toRemove, input.skip);
        }
        if (!cart) cart = await getCart(input.cartId, input.skip);
        return cart;
      }),
    removeLines: publicProcedure
      .input(
        z.object({
          cartId: z.string().min(1),
          lineIds: z.array(rowIdText).min(1).max(50),
          skip: skipInput,
        })
      )
      .mutation(async ({ input }) => {
        return removeCartLines(input.cartId, input.lineIds, input.skip);
      }),
    /** Fast or regular for one line (3.2.5), on a bag identified by its id like every bag write. */
    setDeliveryChoice: publicProcedure
      .input(z.object({ cartId: z.string().min(1), lineId: rowIdText, choice: z.enum(DELIVERY_CHOICES), skip: skipInput }))
      .mutation(({ input }) => setLineDeliveryChoice(input.cartId, input.lineId, input.choice, input.skip)),
    /**
     * A store's or a product's discount code on one line (migration 0074).
     * Answers the bag with the code on it, or the reason it does not fit —
     * a message key, never an error, because a wrong code is an ordinary
     * thing to type. A code nobody has counts against the address's guesses,
     * the order box's ceiling, so a line is no back door to the dictionary.
     */
    setLineCode: publicProcedure
      .input(z.object({ cartId: z.string().min(1).max(64), lineId: rowIdText, code: z.string().trim().min(1).max(40), skip: skipInput }))
      .mutation(async ({ ctx, input }) => {
        const address = ctx.req.ip ?? null;
        const verdict = await checkVoucherAllowed(address);
        if (!verdict.allowed) {
          throw new TRPCError({ code: "TOO_MANY_REQUESTS", message: "voucher.tooMany", cause: { retryAfterSeconds: verdict.retryAfterSeconds } });
        }
        const answer = await setLineCode(input.cartId, input.lineId, input.code, input.skip);
        if (!answer.ok && answer.reason === "voucher.unknown") await recordVoucherMiss(address);
        return answer;
      }),
    /** Take a line's code off. */
    clearLineCode: publicProcedure
      .input(z.object({ cartId: z.string().min(1).max(64), lineId: rowIdText, skip: skipInput }))
      .mutation(({ input }) => clearLineCode(input.cartId, input.lineId, input.skip)),
    /**
     * Send one line to a different door (3.2.6).
     *
     * `publicProcedure` because the cart id is what identifies a bag and a
     * guest has one — but the address has to belong to the signed-in shopper,
     * which `setLineDestination` checks inside the query rather than here. A
     * guest passing an id is refused for want of an account, not for want of
     * that address, which is the same reason the lookup never says whether a
     * number is registered.
     *
     * `null` puts the line back where the order is going, so clearing the
     * control is the same call rather than a second procedure.
     */
    setDestination: publicProcedure
      .input(
        z.object({
          cartId: z.string().min(1),
          lineId: rowIdText,
          addressId: rowId.nullable(),
          skip: skipInput,
        })
      )
      .mutation(async ({ ctx, input }) => {
        try {
          await setLineDestination(input.cartId, ctx.user?.id ?? null, Number(input.lineId), input.addressId);
        } catch (error) {
          if (error instanceof AddressError) throw new TRPCError({ code: "BAD_REQUEST", message: error.message });
          throw error;
        }
        return getCart(input.cartId, input.skip);
      }),
    /**
     * One store's delivery at once (migration 0085): Standard or Express for
     * every one of its lines, one door for all of them, and the day and time
     * of day the shopper would like. Each part is optional, so the sheet sends
     * what was pressed, and the bag comes back with every figure moved — the
     * fee, free delivery and the total. The address is the signed-in shopper's,
     * asked inside the write, `setDestination`'s rule.
     */
    setStoreDelivery: publicProcedure
      .input(
        z.object({
          cartId: z.string().min(1).max(64),
          vendorId: rowId,
          choice: z.enum(DELIVERY_CHOICES).optional(),
          addressId: rowId.nullable().optional(),
          slot: z.object({ date: z.string().regex(DAY_ONLY), window: z.enum(DELIVERY_WINDOWS) }).nullable().optional(),
          skip: skipInput,
        })
      )
      .mutation(async ({ ctx, input }) => {
        try {
          await setStoreDelivery(input.cartId, ctx.user?.id ?? null, input.vendorId, {
            choice: input.choice,
            addressId: input.addressId,
            slot: input.slot,
          }, input.skip);
        } catch (error) {
          if (error instanceof StoreDeliveryRefused) throw new TRPCError({ code: "BAD_REQUEST", message: error.reason });
          throw error;
        }
        return getCart(input.cartId, input.skip);
      }),
  }),
});

export type CommerceRouter = typeof commerceRouter;
