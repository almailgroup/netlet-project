/**
 * A shopper's own orders and returns.
 *
 * `Backend/src/services/orders.ts` has had `listOrdersForUser` and `getOrderForUser` since
 * the orders tables landed, and nothing could call them: there was no router,
 * so the account page had no way to ask. This is that missing half.
 *
 * Every procedure is `protectedProcedure` and every query is scoped by
 * `ctx.user.id` inside the data layer rather than filtered here. An order id is
 * a serial and a reference is guessable enough to try, so "show me order 4"
 * must not be a way to read somebody else's purchase — and a scope applied in
 * the router is one a second caller added later skips silently, which is the
 * same argument that puts the inventory guards next to their queries.
 */
import { z } from "zod";
import { addressPartsInput, lastDay, pinInput, rowId, skipInput } from "../core/schemas.js";
import {
  cancelOrderForShopper,
  FulfilmentRefused,
  getOrderFor,
  deskCountsFor,
  listOrdersFor,
  moveOrdersAlong,
  exportDeskOrders,
  listOrdersForUser,
  orderForShopper,
  OrderCancelRefused,
  OrderRefused,
  placeOrder,
  ordersOnTheWay,
  recordCashCollected,
  quoteVoucherForCart,
  setLineFulfilment,
} from "../services/orders.js";
import { resolveActor } from "../services/inventory.js";
import { totalMovedSince } from "../services/shownTotal.js";
import { fileClaim, ParcelCareRefused, rateDelivery } from "../services/parcelCare.js";
import { MAX_DELIVERY_COMMENT } from "../../../Shared/commerce/deliveryRatings.js";
import { MAX_CLAIM_DESCRIPTION } from "../../../Shared/commerce/damageClaims.js";
import { cancelReturn, requestReturn, returnsForShopper, ReturnRefused } from "../services/returns.js";
import { MAX_RETURN_NOTE, RETURN_KINDS, RETURN_REASONS } from "../../../Shared/commerce/returnRequests.js";
import { fraudUnseen, markFraudSeen, referralWatch, reviewWatch, riskForOrders } from "../services/fraud.js";
import { createGiftCard, listVouchers, PromotionRefused, saveDiscountCode } from "../services/vouchers.js";
import { CODE_FUNDERS, CODE_SCOPES } from "../../../Shared/commerce/lineCodes.js";
import { MAX_CODE_REDEMPTIONS, MAX_PER_SHOPPER, VOUCHER_KINDS } from "../../../Shared/commerce/vouchers.js";
import { PAYMENT_METHODS } from "../../../Shared/commerce/payment.js";
import { MAX_HELD_CLAIMS } from "../../../Shared/commerce/wishlist.js";
import { MAX_PRODUCT_REFERRALS } from "../../../Shared/commerce/referral.js";
import { FULFILMENT_STATES } from "../../../Shared/commerce/fulfilment.js";
import { DESK_MOVES, DESK_VIEWS, MAX_DESK_MOVE } from "../../../Shared/commerce/sellerDesk.js";
import { TRPCError } from "@trpc/server";
import { protectedProcedure, publicProcedure, router } from "../core/trpc.js";
import { trackOrder, TrackingError } from "../services/tracking.js";
import { MAX_PAYMENT_CHECKS_PER_HOUR } from "../../../Shared/commerce/paymentSettlement.js";
import { checkVoucherAllowed, recordVoucherMiss, takeHourlyAllowance, takePaymentStart } from "../services/rateLimit.js";
import { applyOrderChange, buyAgain, changeOrderAddress, OrderChangeRefused, quoteOrderChange } from "../services/orderChanges.js";
import { orderDetailForShopper } from "../services/orderDetail.js";
import { externalPath } from "../../../Shared/portal.js";
import { handoverScanPath, isOnlineMethod, ONLINE_METHODS } from "../../../Shared/commerce/onlinePayment.js";
import { paymentForShopper, PaymentRefused, startTestPayment } from "../services/onlinePayments.js";
import { answerTestPayment, awaitingPayments, cancelUnpaidOrder, onlineOrderFor, startPayment } from "../services/onlineOrders.js";
import { onlineOffer } from "../services/onlineOffer.js";
import { siteOrigin } from "../core/siteOrigin.js";
import { portalDomainFor, portalOriginFor } from "../core/portalAddress.js";
import {
  isCalendarDay, ORDER_PAYMENTS, ORDER_PERIODS, ORDER_SEARCH_MAX, ORDER_SORTS, ORDER_TOTALS, ORDER_VIEWS,
} from "../../../Shared/commerce/orderFilters.js";

/** The lines a shopper asks to change: each named once, a quantity of nought taking it out. */
const lineChanges = z
  .array(z.object({ lineId: rowId, quantity: z.number().int().min(0).max(999) }))
  .min(1)
  .max(50)
  .refine(changes => new Set(changes.map(change => change.lineId)).size === changes.length, { message: "orders.changeNothing" });

/** A payment's refusal, said as the message key the page turns into words. */
async function paymentGuard<T>(run: () => Promise<T>): Promise<T> {
  try {
    return await run();
  } catch (error) {
    if (error instanceof PaymentRefused) {
      const code = error.reason === "orders.payNotFound" ? "NOT_FOUND" : error.reason === "orders.payUnavailable" ? "PRECONDITION_FAILED" : "CONFLICT";
      throw new TRPCError({ code, message: error.reason });
    }
    throw error;
  }
}

/**
 * A card form is how stolen cards are tested, so every press counts, against
 * the account and the address, and a run of failed payments stops more for the
 * hour (`Shared/commerce/paymentSettlement.ts`).
 */
async function countPaymentTry(ctx: { user: { id: number }; req: { ip?: string } }): Promise<void> {
  if (!(await takePaymentStart(ctx.user.id, ctx.req.ip ?? null))) {
    throw new TRPCError({ code: "TOO_MANY_REQUESTS", message: "payment.tooManyTries" });
  }
}

/** A change's refusal, said as the message key the page turns into words. */
async function changeGuard<T>(run: () => Promise<T>): Promise<T> {
  try {
    return await run();
  } catch (error) {
    if (error instanceof OrderChangeRefused) {
      throw new TRPCError({ code: error.reason === "orders.detailMissing" ? "NOT_FOUND" : "CONFLICT", message: error.reason });
    }
    throw error;
  }
}

export const ordersRouter = router({
  /**
   * The shopper's orders, newest first and paged.
   *
   * Paged from the start rather than when somebody complains: this is the one
   * list on the site that only grows, and an unbounded query over a decade of
   * orders is the admin lists' ceiling problem with a longer fuse.
   */
  /**
   * The shopper's orders under the filters at the top of My orders — a view,
   * a search by number or by what is in it, how far back or between which
   * days, a store, how it was paid, what it came to and the order of the list
   * — with how many each view holds and the stores and years there are to
   * choose from (`Shared/commerce/orderFilters.ts`). Applied over every order
   * on the server, never over one page.
   */
  list: protectedProcedure
    .input(z.object({
      page: z.number().int().min(1).optional(),
      pageSize: z.number().int().min(1).max(100).optional(),
      view: z.enum(ORDER_VIEWS).optional(),
      q: z.string().trim().max(ORDER_SEARCH_MAX).optional(),
      period: z.enum(ORDER_PERIODS).optional(),
      /* Kuwaiti calendar days; one the calendar does not have is refused
         rather than read as the day after it. */
      from: z.string().refine(isCalendarDay).optional(),
      to: z.string().refine(isCalendarDay).optional(),
      store: rowId.optional(),
      payment: z.enum(ORDER_PAYMENTS).optional(),
      total: z.enum(ORDER_TOTALS).optional(),
      sort: z.enum(ORDER_SORTS).optional(),
    }).optional())
    .query(async ({ ctx, input }) => {
      const page = await listOrdersForUser(ctx.user.id, input ?? {});
      return { ...page, rows: page.rows.map(row => ({ ...orderForShopper(row), owed: row.owed, summary: row.summary })) };
    }),

  /** The header's "on its way": how many orders have a parcel on the road, and the latest reference. */
  onTheWay: protectedProcedure.query(({ ctx }) => ordersOnTheWay(ctx.user.id)),

  /**
   * One order with its lines, and what each line's return looks like.
   *
   * The return state is resolved here rather than on the client for the reason
   * the password floor is: `returnStateFor` is the same function both sides
   * import, so a page cannot offer a return the API would refuse. Sending the
   * decision rather than the ingredients also means the clock is the server's,
   * and a shopper cannot reopen a closed window by changing their system date.
   */
  /**
   * Where the parcels on the road are (3.4.3). Scoped by account in the query;
   * another shopper's reference is "not found". The client asks again every
   * so often while the panel is open, which is what makes the estimate move.
   */
  tracking: protectedProcedure
    .input(z.object({ reference: z.string().min(1).max(64) }))
    .query(async ({ ctx, input }) => {
      try {
        return await trackOrder(ctx.user.id, input.reference);
      } catch (error) {
        if (error instanceof TrackingError) throw new TRPCError({ code: "NOT_FOUND", message: error.reason });
        throw error;
      }
    }),

  get: protectedProcedure
    .input(z.object({ reference: z.string().min(1).max(64) }))
    .query(async ({ ctx, input }) => {
      const detail = await orderDetailForShopper(ctx.user.id, input.reference);
      if (!detail) return detail;
      /* The QR's address is the delivery portal's scan page as this request
         reaches it, so a driver's own camera opens it signed in — drivers
         sign in there now, on the owner's choice, not on the vendor portal. */
      const domain = portalDomainFor(ctx.req);
      const path = detail.handover ? externalPath(handoverScanPath(detail.handover.token)) : null;
      return {
        ...detail,
        handover: detail.handover
          ? { ...detail.handover, url: domain && path ? `${portalOriginFor(ctx.req, "delivery", domain)}${path}` : null }
          : null,
      };
    }),

  /**
   * Rate how one parcel was delivered (3.4.4), or change the rating.
   *
   * Apart from the product review on purpose: a lamp does not earn one star
   * because the van was late. The order is resolved by reference *and* the
   * shopper's id inside the data layer, so another shopper's reference is not
   * found rather than refused.
   */
  rateDelivery: protectedProcedure
    .input(z.object({
      reference: z.string().min(1).max(64),
      parcelKey: z.string().min(1).max(600),
      /* The overall alone (a phone that has not updated), or the three parts
         it is the average of (3.4.4). */
      rating: z.number().int().min(1).max(5).nullish(),
      speed: z.number().int().min(1).max(5).nullish(),
      condition: z.number().int().min(1).max(5).nullish(),
      conduct: z.number().int().min(1).max(5).nullish(),
      comment: z.string().max(MAX_DELIVERY_COMMENT).nullish(),
    }))
    .mutation(async ({ ctx, input }) => careGuard(async () => {
      await rateDelivery(ctx.user.id, input);
      return { success: true } as const;
    })),

  /**
   * Ask to send a line back for a refund or an exchange (3.2.8). Decided
   * automatically where a rule can decide it (3.5.2); the reply says what.
   */
  requestReturn: protectedProcedure
    .input(z.object({
      reference: z.string().min(1).max(64),
      orderItemId: rowId,
      kind: z.enum(RETURN_KINDS),
      reason: z.enum(RETURN_REASONS),
      note: z.string().max(MAX_RETURN_NOTE + 100).nullish(),
    }))
    .mutation(async ({ ctx, input }) => returnGuard(() => requestReturn(ctx.user.id, input))),

  /**
   * Cancel the whole order while nothing in it has started (on the owner's
   * word). Scoped by account in the data layer, so another shopper's
   * reference is not found; refused with the reason once a store has begun.
   */
  /**
   * What a change would do — the lines, the figure the driver collects before
   * and after, a store's fee a smaller order no longer clears, a code that no
   * longer applies and stored value that goes back. Changes nothing.
   */
  changeQuote: protectedProcedure
    .input(z.object({ reference: z.string().min(1).max(64), changes: lineChanges }))
    .query(({ ctx, input }) => changeGuard(() => quoteOrderChange(ctx.user.id, input.reference, input.changes))),

  /**
   * Cancel items or lower quantities before a driver has them (on the owner's
   * word), at the figure the quote showed: refused with `orders.changeMoved`
   * if it no longer holds.
   */
  change: protectedProcedure
    .input(z.object({ reference: z.string().min(1).max(64), changes: lineChanges, expectOwed: z.string().regex(/^\d{1,9}(\.\d{1,3})?$/) }))
    .mutation(({ ctx, input }) => changeGuard(() => applyOrderChange(ctx.user.id, input.reference, input.changes, input.expectOwed))),

  /** Send the order to another of the shopper's saved addresses, while nothing going there has left. */
  changeAddress: protectedProcedure
    .input(z.object({ reference: z.string().min(1).max(64), addressId: rowId }))
    .mutation(({ ctx, input }) => changeGuard(() => changeOrderAddress(ctx.user.id, input.reference, input.addressId))),

  /**
   * Pay a cash order online instead (0086, on the owner's word), until it is
   * delivered. Only NetLet's test page takes it today ("build a mockup"),
   * behind the `testPayments` switch; no money moves and the books are not
   * touched, but the order is taken off cash, so the driver collects nothing.
   * Sent with the figure the page showed; refused if the order owes another.
   */
  paymentStart: protectedProcedure
    .input(z.object({
      reference: z.string().min(1).max(64),
      method: z.enum(ONLINE_METHODS),
      expectOwed: z.string().regex(/^\d{1,9}(\.\d{1,3})?$/),
    }))
    .mutation(async ({ ctx, input }) => {
      await countPaymentTry(ctx);
      return paymentGuard(() => startTestPayment(ctx.user.id, input.reference, input.method, input.expectOwed));
    }),

  /** One of the shopper's own payments, for the test page to draw. */
  paymentGet: protectedProcedure
    .input(z.object({ paymentId: rowId }))
    .query(({ ctx, input }) => paymentForShopper(ctx.user.id, input.paymentId)),

  /** The test page's answer: paid, or backed out. Asked again under a lock on the order. */
  paymentTest: protectedProcedure
    .input(z.object({ paymentId: rowId, outcome: z.enum(["paid", "cancelled"]) }))
    .mutation(({ ctx, input }) => paymentGuard(async () => {
      await answerTestPayment(ctx.user.id, input.paymentId, input.outcome);
      const view = await paymentForShopper(ctx.user.id, input.paymentId);
      if (!view) throw new PaymentRefused("orders.payNotFound");
      return view;
    })),

  /**
   * Start paying for an order through the gateway (0099): one waiting for its
   * payment, or a cash order its shopper would rather pay online. Answers the
   * address to send them to. The figure is the one the page showed.
   */
  payOnline: protectedProcedure
    .input(z.object({
      reference: z.string().min(1).max(64),
      method: z.enum(ONLINE_METHODS),
      expectOwed: z.string().regex(/^\d{1,9}(\.\d{1,3})?$/),
      locale: z.enum(["en", "ar"]),
    }))
    .mutation(async ({ ctx, input }) => {
      await countPaymentTry(ctx);
      return paymentGuard(() => startPayment(ctx.user.id, { ...input, origin: siteOrigin(ctx.req) }));
    }),

  /** Where an order's payment stands, for the page that takes the shopper there and back. */
  onlinePayment: protectedProcedure
    .input(z.object({ reference: z.string().min(1).max(64) }))
    .query(({ ctx, input }) => onlineOrderFor(ctx.user.id, input.reference)),

  /** Ask the gateway what became of it: the shopper is back, whatever their browser says. */
  onlinePaymentCheck: protectedProcedure
    .input(z.object({ reference: z.string().min(1).max(64) }))
    .mutation(async ({ ctx, input }) =>
      /* Each asking is a call to the gateway, so an hour's are counted; past
         them the page still answers, from what NetLet knows. */
      onlineOrderFor(ctx.user.id, input.reference, await takeHourlyAllowance(ctx.user.id, "paymentCheck", MAX_PAYMENT_CHECKS_PER_HOUR))),

  /** The shopper's orders still held for a payment. */
  awaitingPayment: protectedProcedure.query(({ ctx }) => awaitingPayments(ctx.user.id)),

  /** Let an unpaid order go now rather than when its time runs out. */
  cancelUnpaid: protectedProcedure
    .input(z.object({ reference: z.string().min(1).max(64) }))
    .mutation(({ ctx, input }) => paymentGuard(() => cancelUnpaidOrder(ctx.user.id, input.reference))),

  /** Everything on the order back in the bag at today's prices, naming what could not be. */
  buyAgain: protectedProcedure
    .input(z.object({ reference: z.string().min(1).max(64), cartId: z.string().min(1).max(64).nullable() }))
    .mutation(({ ctx, input }) => changeGuard(() => buyAgain(ctx.user.id, input.reference, input.cartId))),

  cancel: protectedProcedure
    .input(z.object({ reference: z.string().min(1).max(64) }))
    .mutation(async ({ ctx, input }) => {
      try {
        return await cancelOrderForShopper(ctx.user.id, input.reference);
      } catch (error) {
        if (error instanceof OrderCancelRefused) {
          throw new TRPCError({ code: error.reason === "orders.detailMissing" ? "NOT_FOUND" : "CONFLICT", message: error.reason });
        }
        throw error;
      }
    }),

  /**
   * Every return this shopper has asked for, across their orders — the
   * account's Returns page. Scoped by account in the query.
   */
  myReturns: protectedProcedure.query(({ ctx }) => returnsForShopper(ctx.user.id)),

  /** Withdraw a return before the item has been collected. */
  cancelReturn: protectedProcedure
    .input(z.object({ requestId: rowId }))
    .mutation(async ({ ctx, input }) => returnGuard(async () => {
      await cancelReturn(ctx.user.id, input.requestId);
      return { success: true } as const;
    })),

  /**
   * Report that a parcel arrived damaged (3.4.2).
   *
   * The amount is checked against what the named lines were sold for, read
   * from the order rather than from this input; the claim is against whichever
   * company carried the parcel, which the shopper does not need to know.
   */
  claimDamage: protectedProcedure
    .input(z.object({
      reference: z.string().min(1).max(64),
      lineIds: z.array(rowId).min(1).max(100),
      amount: z.string().max(16),
      description: z.string().max(MAX_CLAIM_DESCRIPTION),
      evidenceUrl: z.string().trim().max(2000).nullish(),
    }))
    .mutation(async ({ ctx, input }) => careGuard(async () =>
      fileClaim({ kind: "shopper", userId: ctx.user.id, reference: input.reference }, input))),

  /**
   * Place the basket as a cash-on-delivery order (3.2.2).
   *
   * This is the first thing in NetLet that creates a real order, and it is
   * possible only because cash needs no provider: nothing is authorised or
   * captured. The order is written `pending_payment` and stays there until a
   * seller records that the driver collected — saying `paid` here would put
   * revenue in the finance panel that nobody has.
   *
   * `protectedProcedure`, because an order somebody can neither find nor
   * return is not an order. The address and contact come from the form; the
   * prices, the delivery and whether cash is even available are all decided
   * server-side, so the caller cannot set their own.
   */
  place: protectedProcedure
    .input(z.object({
      cartId: z.string().min(1).max(64),
      /* What the shopper left out of this checkout (`cartChoice.ts`); the
         order is of the rest, which alone leave the bag. */
      skip: skipInput,
      /* Cash, or a way to pay online while a gateway is there to take it: such
         an order waits for its payment and is told to nobody until then. */
      paymentMethod: z.enum([...PAYMENT_METHODS, ...ONLINE_METHODS]),
      contactName: z.string().trim().max(255).nullish(),
      contactPhone: z.string().trim().max(40).nullish(),
      deliveryZoneId: z.string().trim().max(64).nullish(),
      /* Composed from the parts when they are given; one or the other is
         required, which `refusalFor` and the parts' own rule decide. */
      addressLine: z.string().trim().max(500).optional(),
      addressNotes: z.string().trim().max(500).nullish(),
      /* Where exactly, if a pin was dropped (3.2.7). Optional, always. */
      pin: pinInput,
      /* Area, block, street, house… frozen on the order beside the line. */
      addressParts: addressPartsInput,
      /* Whether to spend the balance (3.1.15). How much it covers is the
         server's arithmetic — a figure sent from a browser is a figure to
         check against the one read here anyway. */
      usePoints: z.boolean().optional(),
      /* A discount code or a gift card, in one field (3.2.3): a shopper
         holding a code does not necessarily know which it is. */
      voucherCode: z.string().trim().max(40).optional(),
      /* A gift card from the cart's own gift card box, beside a discount
         code in `voucherCode`; the server checks it is a card. */
      giftCardCode: z.string().trim().max(40).optional(),
      /* Presents claimed off a list on this device while signed out: marked
         bought if they are in the order and the hold still names nobody. */
      giftClaims: z.array(z.object({
        token: z.string().min(8).max(64),
        productId: z.string().min(1).max(191),
      })).max(MAX_HELD_CLAIMS).optional(),
      /* Product links this browser arrived through (3.1.14, 3.7): which
         product, and the code on its address. Claims the server checks,
         never instructions — a line earns only for a member of the affiliate
         programme who is not the buyer. An older client's order-level
         `affiliateCode` is no longer read, and zod drops it. */
      productReferrals: z.array(z.object({
        productId: z.string().min(1).max(191),
        code: z.string().trim().min(2).max(16),
      })).max(MAX_PRODUCT_REFERRALS).optional(),
      /* The bag's total as the page showed it (`cart.total.amount`). A total
         that has moved since — a price, a delivery fee, a code, the tax —
         refuses the order before anything is taken, so the shopper confirms
         the figure they will pay (`totalMovedSince`). Optional: an app from
         before it sends none and is placed at the price of the moment, as
         every order was. */
      expectTotal: z.string().regex(/^\d{1,9}(\.\d{1,3})?$/).nullish(),
    }))
    .mutation(async ({ ctx, input }) => {
      if (input.expectTotal != null && await totalMovedSince(input.cartId, input.skip, input.expectTotal)) {
        throw new TRPCError({ code: "BAD_REQUEST", message: "order.totalMoved" });
      }
      const online = isOnlineMethod(input.paymentMethod);
      if (online && !(await onlineOffer())?.methods.some(method => method === input.paymentMethod)) {
        throw new TRPCError({ code: "BAD_REQUEST", message: "order.paymentUnavailable" });
      }
      try {
        const placed = await placeOrder(input.cartId, {
          email: ctx.user.email,
          skip: input.skip,
          userId: ctx.user.id,
          paymentMethod: input.paymentMethod,
          awaitsPayment: online,
          contactName: input.contactName ?? ctx.user.name ?? null,
          contactPhone: input.contactPhone ?? null,
          deliveryZoneId: input.deliveryZoneId ?? null,
          addressLine: input.addressLine ?? null,
          addressNotes: input.addressNotes ?? null,
          pin: input.pin ?? null,
          addressParts: input.addressParts ?? null,
          usePoints: input.usePoints ?? false,
          voucherCode: input.voucherCode ?? null,
          giftCardCode: input.giftCardCode ?? null,
          giftClaims: input.giftClaims ?? [],
          productReferrals: input.productReferrals ?? [],
        });
        return {
          reference: placed.order.reference,
          total: placed.totals.grandTotal,
          pointsSpent: placed.totals.pointsSpent,
          pointsValue: placed.totals.pointsValue,
          discountValue: placed.totals.discountValue,
          giftCardValue: placed.totals.giftCardValue,
          /* The page goes on to the payment; points or a card may have covered it all. */
          awaitsPayment: placed.order.status === "awaiting_payment",
        };
      } catch (error) {
        /* Every refusal is already a message key, so the client says it in the
           shopper's own language rather than showing an English sentence. */
        if (error instanceof OrderRefused) {
          throw new TRPCError({ code: "BAD_REQUEST", message: error.reason });
        }
        throw error;
      }
    }),

  /**
   * What a typed code is worth on this basket (3.2.3).
   *
   * A query rather than a mutation, and nothing is reserved: this is the same
   * arithmetic the order will do, run early so the summary can show it. The
   * figure is read again at the moment of sale, the way every price is.
   *
   * `publicProcedure`, because a gift card belongs to whoever holds it — the
   * whole point of one — and a guest basket may carry a discount code too.
   */
  quoteVoucher: publicProcedure
    .input(z.object({ cartId: z.string().min(1).max(64), code: z.string().trim().min(1).max(40), skip: skipInput }))
    .query(async ({ ctx, input }) => {
      /* A ceiling on guesses (`MAX_VOUCHER_MISSES_PER_ADDRESS`). Past it every
         code is refused alike, the right one included — answering it would make
         the ceiling the oracle it is there to close. */
      const address = ctx.req.ip ?? null;
      const verdict = await checkVoucherAllowed(address);
      if (!verdict.allowed) {
        throw new TRPCError({ code: "TOO_MANY_REQUESTS", message: "voucher.tooMany", cause: { retryAfterSeconds: verdict.retryAfterSeconds } });
      }
      const quote = await quoteVoucherForCart(input.cartId, input.code, ctx.user?.id ?? null, input.skip);
      if (!quote.ok && quote.reason === "voucher.unknown") await recordVoucherMiss(address);
      return quote;
    }),

  /* ----------------------------------------------------------- minting --- */

  /** Every code and card, for the promotions page. Admin-only, guarded inside. */
  /* `q` finds a code by its letters, or a card by its code or note; the
     answer says how many there are, since each list is the newest hundred. */
  vouchers: protectedProcedure
    .input(z.object({ limit: z.number().int().min(1).max(200).optional(), q: z.string().max(200).optional() }).optional())
    .query(async ({ ctx, input }) => guard(async () =>
      listVouchers(await resolveActor(ctx.user), input?.limit ?? 100, input?.q))),

  /** Create or edit a discount code. Editing a live campaign is ordinary. */
  saveDiscountCode: protectedProcedure
    .input(z.object({
      code: z.string().trim().min(3).max(40),
      kind: z.enum(VOUCHER_KINDS),
      value: z.string().regex(/^\d{1,9}(\.\d{1,3})?$/),
      minSpend: z.string().regex(/^\d{1,9}(\.\d{1,3})?$/).nullable().optional(),
      startsAt: z.coerce.date().nullable().optional(),
      endsAt: lastDay.nullable().optional(),
      maxRedemptions: z.number().int().min(1).max(MAX_CODE_REDEMPTIONS).nullable().optional(),
      perShopper: z.number().int().min(1).max(MAX_PER_SHOPPER).optional(),
      /* What it covers and who pays (0074). A store's own are always its own. */
      scope: z.enum(CODE_SCOPES).optional(),
      vendorId: rowId.nullable().optional(),
      fundedBy: z.enum(CODE_FUNDERS).optional(),
      productIds: z.array(rowId).max(200).optional(),
    }))
    .mutation(async ({ ctx, input }) => guard(async () =>
      saveDiscountCode(await resolveActor(ctx.user), input))),

  /** Mint a gift card. The code is generated: it is the whole credential. */
  createGiftCard: protectedProcedure
    .input(z.object({
      amount: z.string().regex(/^\d{1,9}(\.\d{1,3})?$/),
      note: z.string().trim().max(200).nullable().optional(),
      expiresAt: lastDay.nullable().optional(),
    }))
    .mutation(async ({ ctx, input }) => guard(async () =>
      createGiftCard(await resolveActor(ctx.user), input))),

  /* ------------------------------------------------------------- selling --- */

  /**
   * The orders a seller has to act on, or every order for an admin.
   *
   * `listOrdersFor` and `getOrderFor` were written the day the tables landed
   * and nothing could call them — the same gap `listOrdersForUser` had, and
   * with a sharper cost: without this nobody can mark a parcel shipped or a
   * driver's cash collected, so `delivered_at` never gets set, reviews never
   * open, payouts never start and a referral never pays. The functions already
   * scope themselves by vendor and guard beside the query; this is the missing
   * half.
   */
  /* `view` and `q` are optional, so an app built before them still reads
     the whole desk; the search is cut to what the desk takes rather than
     refused, since a pasted line is not a mistake worth an error. */
  forSeller: protectedProcedure
    .input(z.object({
      page: z.number().int().min(1).optional(),
      pageSize: z.number().int().min(1).max(100).optional(),
      view: z.enum(DESK_VIEWS).optional(),
      q: z.string().max(400).optional(),
      /* Kuwaiti days the order was placed between (yyyy-mm-dd), either open. */
      from: z.string().max(10).optional(),
      to: z.string().max(10).optional(),
    }).optional())
    .query(async ({ ctx, input }) => guard(async () =>
      listOrdersFor(await resolveActor(ctx.user), input ?? {}))),

  /**
   * Several orders moved along at once (`DESK_MOVES`), every line the reader
   * may move that is still behind the step. Each line goes through the same
   * move as a single press, so each keeps its guards; refusals come back named.
   */
  moveMany: protectedProcedure
    .input(z.object({
      orderIds: z.array(rowId).min(1).max(MAX_DESK_MOVE),
      to: z.enum(DESK_MOVES),
    }))
    .mutation(async ({ ctx, input }) => guard(async () =>
      moveOrdersAlong(await resolveActor(ctx.user), input.orderIds, input.to))),

  /**
   * The desk's orders for a file (its stage and search), never the shopper's
   * details. A mutation, being a download made on a press: a query is a GET
   * a cache could keep.
   */
  deskExport: protectedProcedure
    .input(z.object({
      view: z.enum(DESK_VIEWS).optional(),
      q: z.string().max(400).optional(),
      /* Kuwaiti days the order was placed between (yyyy-mm-dd), either open. */
      from: z.string().max(10).optional(),
      to: z.string().max(10).optional(),
    }).optional())
    .mutation(async ({ ctx, input }) => guard(async () =>
      exportDeskOrders(await resolveActor(ctx.user), input ?? {}))),

  /** How many orders are in each stage of the reader's desk: the overview's tiles. */
  deskCounts: protectedProcedure
    .query(async ({ ctx }) => guard(async () => deskCountsFor(await resolveActor(ctx.user)))),

  /**
   * One order, as whoever is asking may see it.
   *
   * A vendor gets their own lines and the address to deliver to; an admin gets
   * every line. The slicing is the data layer's, not this router's, and an
   * order holding none of a vendor's lines comes back null rather than empty —
   * an order with no lines would confirm that the order exists.
   */
  forSellerDetail: protectedProcedure
    .input(z.object({ orderId: rowId }))
    .query(async ({ ctx, input }) => guard(async () =>
      getOrderFor(await resolveActor(ctx.user), input.orderId))),

  /**
   * How much attention each of these orders wants (3.6.5).
   *
   * Admin-only and guarded inside the query: the signals name other accounts'
   * behaviour, so a vendor reading their own order desk does not get them.
   * Takes the ids already on screen rather than running its own view.
   */
  risk: protectedProcedure
    .input(z.object({ ids: z.array(rowId).max(100) }))
    .query(async ({ ctx, input }) => guard(async () =>
      riskForOrders(await resolveActor(ctx.user), input.ids))),

  /** The newest reviews, judged for fakes (3.6.5). Administrators only, beside the query. */
  reviewWatch: protectedProcedure.query(async ({ ctx }) => guard(async () => reviewWatch(await resolveActor(ctx.user)))),

  /** The newest referrals, judged for one person inviting themselves (3.6.5). */
  referralWatch: protectedProcedure.query(async ({ ctx }) => guard(async () => referralWatch(await resolveActor(ctx.user)))),

  /** Fraud alerts this administrator has not looked at (3.6.5) — the overview's tile. */
  fraudUnseen: protectedProcedure.query(async ({ ctx }) => guard(async () => fraudUnseen(await resolveActor(ctx.user)))),

  /** Opening a desk reads its alerts, so the tile counts work rather than history. */
  fraudSeen: protectedProcedure
    .input(z.object({ desk: z.enum(["orders", "watch"]) }))
    .mutation(async ({ ctx, input }) => guard(async () => markFraudSeen(await resolveActor(ctx.user), input.desk))),

  /**
   * Move one line along (3.2.8).
   *
   * Per line rather than per order, because that is where fulfilment lives:
   * two items from one seller, one on the shelf and one not, is ordinary.
   */
  setFulfilment: protectedProcedure
    .input(z.object({
      lineId: rowId,
      fulfilment: z.enum(FULFILMENT_STATES),
    }))
    .mutation(async ({ ctx, input }) => guard(async () =>
      setLineFulfilment(await resolveActor(ctx.user), input.lineId, input.fulfilment))),

  /**
   * Record that the driver collected the cash (3.2.2).
   *
   * This is the moment a cash order becomes paid, and the predicate is inside
   * the `UPDATE`, so two people pressing it cannot both be told they were the
   * one who recorded it. `false` is the honest answer for an order that was
   * already paid, is not a cash order, or is not theirs.
   */
  markCollected: protectedProcedure
    .input(z.object({ orderId: rowId }))
    .mutation(async ({ ctx, input }) => guard(async () =>
      ({ recorded: await recordCashCollected(await resolveActor(ctx.user), input.orderId) }))),
});

/** A return refused for a reason the shopper can act on. */
async function returnGuard<T>(work: () => Promise<T>): Promise<T> {
  try {
    return await work();
  } catch (error) {
    if (error instanceof ReturnRefused) {
      throw new TRPCError({ code: error.reason === "returns.notFound" ? "NOT_FOUND" : error.reason === "returns.moved" ? "CONFLICT" : "BAD_REQUEST", message: error.reason });
    }
    throw error;
  }
}

/** A rating or a claim refused for a reason the shopper can act on. */
async function careGuard<T>(work: () => Promise<T>): Promise<T> {
  try {
    return await work();
  } catch (error) {
    if (error instanceof ParcelCareRefused) {
      throw new TRPCError({ code: error.reason === "parcel.notFound" ? "NOT_FOUND" : "BAD_REQUEST", message: error.reason });
    }
    throw error;
  }
}

/** The same translation every other router does: `assertCan` throws, this is the 403. */
async function guard<T>(work: () => Promise<T>): Promise<T> {
  try {
    return await work();
  } catch (error) {
    const message = error instanceof Error ? error.message : "";
    if (message.startsWith("FORBIDDEN:")) {
      throw new TRPCError({ code: "FORBIDDEN", message: message.slice("FORBIDDEN:".length) });
    }
    if (message === "NOT_FOUND") throw new TRPCError({ code: "NOT_FOUND", message: "orders.lineGone" });
    /* A move the line's own rules refuse is the caller's to fix, and says why —
       it used to have nowhere to go but a 500. */
    if (error instanceof PromotionRefused) throw new TRPCError({ code: "BAD_REQUEST", message: error.reason });
    if (error instanceof FulfilmentRefused) {
      throw new TRPCError({ code: error.reason === "orders.lineMoved" ? "CONFLICT" : "BAD_REQUEST", message: error.reason });
    }
    throw error;
  }
}
