import { z } from "zod";
import { addressPartsInput, pinInput, rowId } from "../core/schemas.js";
import { getCustomerProfile, upsertCustomerProfile } from "../services/profile.js";
import { bringCartToAccount } from "../services/cartMerge.js";
import {
  countFollowers,
  listFollowedProducts,
  setFollowedProduct,
  listNotificationPreferences,
  listOrderTrackingEvents,
  listSavedProductIds,
  setNotificationPreference,
  setSavedProduct,
} from "../services/db.js";
import { protectedProcedure, publicProcedure, router } from "../core/trpc.js";
import { kuwaitDeliveryZones, notificationKinds } from "../../../Shared/customer.js";
import { TRPCError } from "@trpc/server";
import {
  AddressError,
  addAddress,
  listAddresses,
  removeAddress,
  updateAddress,
} from "../services/addresses.js";
import { MAX_LABEL, MAX_LINE, MAX_NOTES } from "../../../Shared/commerce/addresses.js";
import { detailsFor, ProfileDetailsError, saveDetails } from "../services/profileDetails.js";
import { GENDERS } from "../../../Shared/commerce/profileDetails.js";
import { photoFor, removeProfilePhoto } from "../services/profilePhoto.js";
import { emailConfigured } from "../core/email.js";
import { emailPreference } from "../services/notifications.js";
import { defaultsFor, DefaultsRefused, setDefaultAddress, setDefaultPayment } from "../services/customerDefaults.js";
import { PAYMENT_METHODS } from "../../../Shared/commerce/customerDefaults.js";

const zoneIdSchema = z.string().refine(value => kuwaitDeliveryZones.some(zone => zone.id === value), "Unknown delivery zone");
const notificationKindSchema = z.enum(notificationKinds);

/**
 * What a shopper may type into an address.
 *
 * The lengths are the schema's, so the form, the API and the column all refuse
 * at the same point; *which* of them is wrong is `addressProblems`, the same
 * pure function the page runs, so the API cannot accept what the form refuses
 * or refuse what it accepts.
 */
const addressInput = z.object({
  label: z.string().min(1).max(MAX_LABEL),
  contactName: z.string().max(160).nullable().optional(),
  contactPhone: z.string().max(40).nullable().optional(),
  governorate: zoneIdSchema.nullable().optional(),
  /* Optional when the parts are given: the line is then composed from them.
     Whether there is a line at all is `addressProblems`'s answer. */
  addressLine: z.string().max(MAX_LINE).optional(),
  addressNotes: z.string().max(MAX_NOTES).nullable().optional(),
  /* Whether it is in Kuwait is `addressProblems`'s answer, so the form and the
     API refuse the same pin. */
  pin: pinInput,
  parts: addressPartsInput,
});

export const customerRouter = router({
  profile: router({
    /**
     * The shopper's stored preferences, or nulls where they have none.
     *
     * `locale` is null when there is no row, and that is the point: this used
     * to answer "en" for somebody who had never chosen, which the client then
     * adopted — so signing in while reading Arabic silently flipped the whole
     * site to English. "Never chose" and "chose English" have to be different
     * answers, or the default overrules the person using it.
     */
    get: protectedProcedure.query(async ({ ctx }) => {
      const profile = await getCustomerProfile(ctx.user.id);
      return profile
        ? { locale: profile.locale, deliveryZoneId: profile.deliveryZoneId, cartId: profile.cartId }
        : { locale: null, deliveryZoneId: null, cartId: null };
    }),
    update: protectedProcedure.input(z.object({
      locale: z.enum(["en", "ar"]).optional(),
      deliveryZoneId: zoneIdSchema.nullable().optional(),
      /* A cart id is 32 characters; `carts.id` holds 64. Uncapped, a long one
         reached `customer_preferences.cart_id` and failed there as a 500. */
      cartId: z.string().min(1).max(64).nullable().optional(),
    })).mutation(async ({ ctx, input }) => {
      /* The account points at a bag only once the bag is the account's. A
         guest's bag joins the bag the account already has (`cartMerge.ts`,
         on the owner's word), or becomes it when there is none; one belonging
         to somebody else, or none at all, is not pointed at — the pointer is
         left as it was, and the page reads back which bag the account has,
         and which line each of the guest's became (`merged`). */
      const arrival = input.cartId ? await bringCartToAccount(input.cartId, ctx.user.id) : null;
      const cartId = !arrival ? input.cartId
        : arrival.kind === "own" || arrival.kind === "claimed" ? input.cartId
        : arrival.kind === "merged" ? arrival.cartId
        : undefined;
      const profile = await upsertCustomerProfile(ctx.user.id, { ...input, cartId });
      const merged = arrival?.kind === "merged" ? { cartId: arrival.cartId, lines: arrival.lines, all: arrival.all } : null;
      return profile ? { ...profile, merged } : profile;
    }),
  }),
  /**
   * "Your profile"'s optional details — phone, gender and birthday — and
   * the name's parts (`Shared/commerce/profileDetails.ts`). The name is
   * saved through `auth.updateNameParts`, which writes the display name too.
   * Each card saves only its own field; a null clears it.
   */
  details: router({
    get: protectedProcedure.query(({ ctx }) => detailsFor(ctx.user.id)),
    save: protectedProcedure
      .input(z.object({
        phone: z.string().max(32).nullable().optional(),
        gender: z.enum(GENDERS).nullable().optional(),
        birthday: z.string().max(10).nullable().optional(),
      }))
      .mutation(async ({ ctx, input }) => {
        try {
          return await saveDetails(ctx.user.id, input);
        } catch (error) {
          if (error instanceof ProfileDetailsError) throw new TRPCError({ code: "BAD_REQUEST", message: error.key });
          throw error;
        }
      }),
  }),
  /**
   * The account's profile photo (`Shared/commerce/profilePhoto.ts`): where to
   * read it, and whether the shop has the table for it yet. It is set by
   * `POST /api/media/profile`, since a photo is not JSON, and read by its
   * owner alone.
   */
  photo: router({
    get: protectedProcedure.query(({ ctx }) => photoFor(ctx.user.id)),
    remove: protectedProcedure.mutation(({ ctx }) => removeProfilePhoto(ctx.user.id)),
  }),
  /**
   * Products the shopper asked to be told about.
   *
   * `demand` is public on purpose: it is the "N people are waiting for this"
   * line a shopper sees on an out-of-stock product, and the signal the
   * requirements want to reach the vendor. It is a count, never a list.
   */
  follows: router({
    list: protectedProcedure.query(({ ctx }) => listFollowedProducts(ctx.user.id)),
    set: protectedProcedure
      .input(z.object({
        productId: z.string().min(1).max(191),
        priceDrop: z.boolean().optional(),
        backInStock: z.boolean().optional(),
      }))
      .mutation(({ ctx, input }) => setFollowedProduct(ctx.user.id, input.productId, input)),
    demand: publicProcedure
      .input(z.object({ productId: z.string().min(1).max(191) }))
      .query(({ input }) => countFollowers(input.productId)),
    /**
     * How a reminder would reach this shopper: always the inbox, and email
     * too while the shop sends email, the account has an address and its
     * email switch is on — so "Notify me" can say which without promising an
     * email that will never come.
     */
    reach: protectedProcedure.query(async ({ ctx }) => ({
      email: emailConfigured() && Boolean(ctx.user.email) && (await emailPreference(ctx.user.id)),
    })),
  }),
  saved: router({
    list: protectedProcedure.query(({ ctx }) => listSavedProductIds(ctx.user.id)),
    set: protectedProcedure.input(z.object({ productId: z.string().min(1).max(191), saved: z.boolean() }))
      .mutation(({ ctx, input }) => setSavedProduct(ctx.user.id, input.productId, input.saved)),
  }),
  notifications: router({
    list: protectedProcedure.query(({ ctx }) => listNotificationPreferences(ctx.user.id)),
    set: protectedProcedure.input(z.object({ kind: notificationKindSchema, enabled: z.boolean() }))
      .mutation(({ ctx, input }) => setNotificationPreference(ctx.user.id, input.kind, input.enabled)),
  }),
  tracking: router({
    list: protectedProcedure.query(({ ctx }) => listOrderTrackingEvents(ctx.user.id)),
  }),

  /**
   * The shopper's address book (3.2.6).
   *
   * Protected throughout, because the book belongs to an account: an anonymous
   * bag has no owner to keep one for. Every procedure passes `ctx.user.id`
   * into the data layer rather than filtering after the fact — an address id
   * is a serial and short enough to paste, so "update address 4" has to be
   * refused by the query itself.
   */
  addresses: router({
    list: protectedProcedure.query(({ ctx }) => listAddresses(ctx.user.id)),
    add: protectedProcedure
      .input(addressInput)
      .mutation(({ ctx, input }) => refusable(() => addAddress(ctx.user.id, input))),
    update: protectedProcedure
      .input(addressInput.extend({ id: rowId }))
      .mutation(({ ctx, input }) => refusable(() => updateAddress(ctx.user.id, input.id, input))),
    remove: protectedProcedure
      .input(z.object({ id: rowId }))
      .mutation(({ ctx, input }) => refusable(() => removeAddress(ctx.user.id, input.id))),
  }),
  /*
   * What every order starts from (0088): the default delivery address and the
   * default way to pay, chosen in Settings. `ready` is false until the table
   * is pasted, and a write then answers `saved: false`, the device keeping the
   * address in use meanwhile (`Backend/src/services/customerDefaults.ts`).
   */
  defaults: router({
    get: protectedProcedure.query(({ ctx }) => defaultsFor(ctx.user.id)),
    setAddress: protectedProcedure
      .input(z.object({ addressId: rowId.nullable() }))
      .mutation(({ ctx, input }) => refusable(() => setDefaultAddress(ctx.user.id, input.addressId))),
    setPayment: protectedProcedure
      .input(z.object({ method: z.enum(PAYMENT_METHODS) }))
      .mutation(({ ctx, input }) => refusable(() => setDefaultPayment(ctx.user.id, input.method))),
  }),
});


/**
 * Turn a refusal the shopper can act on into a 400 carrying its message key.
 *
 * The same shape the offer and bundle routers use: the data layer throws a key
 * rather than a sentence, because the storefront is read in two languages and
 * a server that composes English prose has already picked one.
 */
async function refusable<T>(work: () => Promise<T>): Promise<T> {
  try {
    return await work();
  } catch (error) {
    if (error instanceof AddressError || error instanceof DefaultsRefused) {
      throw new TRPCError({ code: "BAD_REQUEST", message: error.message });
    }
    throw error;
  }
}
