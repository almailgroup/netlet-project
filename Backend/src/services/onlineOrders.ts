/**
 * Taking a payment through a gateway, from the press to the money — the
 * database half of `Shared/commerce/onlineOrder.ts`. The gateway itself is
 * behind `core/paymentGateways.ts`; the rule that settles a payment is
 * `settlementProblem`.
 *
 * **Nothing here waits for a gateway while an order is locked.** A payment is
 * written down first, the gateway asked after the commit, and what it said is
 * settled in a transaction of its own that asks everything again.
 *
 * **One door settles every payment** (`settlePayment`), whichever way NetLet
 * heard: the shopper coming back, the gateway's own notice, the sweep's
 * question. All three only say *which* payment to look at; what became of it is
 * read from the gateway with NetLet's own key, so an address anybody can type
 * and a notice anybody can post move nothing by themselves. It is safe to ask
 * twice: the payment's own state is in the predicate.
 *
 * **Money that arrives after its order has gone is sent straight back**, and
 * NetLet is told. An order is dropped only after the gateway has been asked.
 */
import { and, asc, desc, eq, gt, inArray, lt, ne, sql } from "drizzle-orm";
import { orderItems, orderPayments, orders, paymentEvents } from "../../database/schema.js";
import { holdLapsed, onlineOrderStage, payBy, PAYMENT_HOLD_MS, type OnlineOrderStage } from "../../../Shared/commerce/onlineOrder.js";
import { isOnlineMethod, onlinePayWindow, type OnlineMethod, type PaymentEventKind, type PaymentProvider } from "../../../Shared/commerce/onlinePayment.js";
import { settlementProblem, type GatewayConfirmation } from "../../../Shared/commerce/paymentSettlement.js";
import { compareMoney } from "../../../Shared/money.js";
import { gatewayForNow, gatewayNamed, within } from "../core/paymentGateways.js";
import { getDb } from "./db.js";
import { withProductAlerts } from "./notifications.js";
import { onlineOffer, type OnlineOffer } from "./onlineOffer.js";
import { finishTestPayment, lockedOrder, PaymentRefused } from "./onlinePayments.js";
import { stillOwedFor } from "./owed.js";
import { announceOrder, completeOnlineOrder, dropAwaitingOrder } from "./orders.js";
import { askLateRefund, sendAskedRefunds, sendRefundQuietly, tellPaymentProblem } from "./paymentRefunds.js";
import { foundationReady } from "./paymentStatus.js";
import { recordPaymentFailure } from "./rateLimit.js";

type Db = NonNullable<Awaited<ReturnType<typeof getDb>>>;

async function handle(): Promise<Db> {
  const db = await getDb();
  if (!db) throw new Error("Database is not configured");
  return db;
}

/* ------------------------------------------------------------- starting --- */

export type StartedOnline = { paymentId: number; url: string };

/**
 * Start a payment for an order waiting for one, or for a cash order its
 * shopper would rather pay online, at the figure the page showed. Answers
 * where to send the shopper. An attempt still open is closed, so only the
 * newest can settle in the ordinary way.
 */
export async function startPayment(
  userId: number,
  input: { reference: string; method: OnlineMethod; expectOwed: string; locale: "en" | "ar"; origin: string },
  now = new Date(),
): Promise<StartedOnline> {
  const db = await handle();
  const offer = await onlineOffer();
  const gateway = offer ? gatewayForNow(offer.test) : null;
  if (!gateway || !gateway.methods.includes(input.method)) throw new PaymentRefused("orders.payUnavailable");

  const started = await db.transaction(async (raw): Promise<{ id: number; amount: string } | { refused: PaymentRefused["reason"]; orderId?: number }> => {
    const tx = raw as unknown as Db;
    const found = await lockedOrder(tx, and(eq(orders.reference, input.reference), eq(orders.userId, userId)));
    if (!found) return { refused: "orders.payNotFound" };
    if (found.order.status === "awaiting_payment") {
      if (found.lines.every(line => line.fulfilment === "cancelled")) return { refused: "orders.payLapsed" };
      if (holdLapsed(found.order.placedAt, now)) return { refused: "orders.payLapsed", orderId: found.order.id };
    } else {
      const window = onlinePayWindow(found.order, found.lines);
      if (!window.open) return { refused: window.reason };
    }
    if (compareMoney(found.owed, "0") <= 0) return { refused: "orders.payNothingOwed" };
    if (compareMoney(found.owed, input.expectOwed) !== 0) return { refused: "orders.payMoved" };
    await tx.update(orderPayments).set({ status: "failed" }).where(and(eq(orderPayments.orderId, found.order.id), eq(orderPayments.status, "started")));
    const [row] = await tx
      .insert(orderPayments)
      .values({ orderId: found.order.id, provider: gateway.provider, method: input.method, amount: found.owed, status: "started" })
      .returning({ id: orderPayments.id });
    return { id: row!.id, amount: found.owed };
  });
  if ("refused" in started) {
    if (started.orderId !== undefined) await dropUnpaidOrder(started.orderId, { now });
    throw new PaymentRefused(started.refused);
  }

  const answer = await within(gateway.start({
    paymentId: started.id,
    orderReference: input.reference,
    amount: started.amount,
    method: input.method,
    locale: input.locale,
    returnUrl: `${input.origin}/api/payments/return/${encodeURIComponent(input.reference)}`,
    noticeUrl: `${input.origin}/api/payments/notice/${gateway.provider}`,
  }), "starting a payment");
  if (!answer || !isSafeDestination(answer.url)) {
    await db.update(orderPayments).set({ status: "failed" }).where(and(eq(orderPayments.id, started.id), eq(orderPayments.status, "started")));
    throw new PaymentRefused("orders.payNoAnswer");
  }
  await db.update(orderPayments).set({ providerRef: answer.providerRef.slice(0, 128) }).where(eq(orderPayments.id, started.id));
  return { paymentId: started.id, url: answer.url };
}

/** The gateway's page over https, or a page of NetLet's own. */
function isSafeDestination(url: string): boolean {
  if (/^\/(?!\/)/.test(url)) return true;
  try {
    return new URL(url).protocol === "https:";
  } catch {
    return false;
  }
}

/* ------------------------------------------------------------- settling --- */

export type Settled =
  | "paid"
  | "failed"
  | "waiting"
  /* It answered for a payment it does not match; NetLet is told. */
  | "refused"
  /* The money came after the order had gone, and is on its way back. */
  | "late"
  | "unknown";

type Loaded = { id: number; orderId: number; provider: PaymentProvider; providerRef: string | null; method: string; amount: string; status: string };

/**
 * What a gateway said about one payment, put to the rule and written down.
 * Every word is recorded once under `eventKey`.
 */
export async function settlePayment(paymentId: number, read: GatewayConfirmation, kind: PaymentEventKind, eventKey: string, now = new Date()): Promise<Settled> {
  const db = await handle();
  type Outcome = {
    settled: Settled;
    orderId: number;
    problem?: string;
    failedBy?: number | null;
    refund?: number | null;
    announce?: { id: number; reference: string; userId: number | null };
  };
  const outcome = await db.transaction(async (raw): Promise<Outcome | null> => {
    const tx = raw as unknown as Db;
    const [named] = await tx.select({ orderId: orderPayments.orderId }).from(orderPayments).where(eq(orderPayments.id, paymentId));
    if (!named) return null;
    const found = await lockedOrder(tx, eq(orders.id, named.orderId));
    const [payment] = await tx
      .select({ id: orderPayments.id, orderId: orderPayments.orderId, provider: orderPayments.provider, providerRef: orderPayments.providerRef, method: orderPayments.method, amount: orderPayments.amount, status: orderPayments.status })
      .from(orderPayments)
      .where(eq(orderPayments.id, paymentId))
      .for("update");
    if (!found || !payment) return null;
    const { order, lines, owed } = found;
    const at = { orderId: order.id };

    const problem = settlementProblem({ provider: payment.provider, providerRef: payment.providerRef, orderReference: order.reference, amount: payment.amount, currency: order.currency }, read);
    await tx
      .insert(paymentEvents)
      .values({ provider: payment.provider, eventKey: eventKey.slice(0, 128), paymentId, kind, status: read.status, problem: problem === "notPaid" ? null : problem })
      .onConflictDoNothing();

    if (payment.status === "paid") return { ...at, settled: "paid" };
    if (payment.status === "refunded") return { ...at, settled: "late" };
    if (problem === "notPaid") {
      if (read.status !== "failed") return { ...at, settled: "waiting" };
      const closed = await tx.update(orderPayments).set({ status: "failed" }).where(and(eq(orderPayments.id, paymentId), eq(orderPayments.status, "started"))).returning({ id: orderPayments.id });
      return { ...at, settled: "failed", failedBy: closed.length > 0 ? order.userId : null };
    }
    if (problem) return { ...at, settled: "refused", problem };

    /* Paid, and it matches. Is there still an order for it? One closed by a
       second try is taken too: the money is the shopper's and it has moved. */
    const test = payment.provider === "test";
    const waiting = order.status === "awaiting_payment" && lines.some(line => line.fulfilment !== "cancelled");
    const cash = order.status !== "awaiting_payment" && onlinePayWindow(order, lines).open && compareMoney(owed, payment.amount) === 0;
    if (!waiting && !cash) {
      await tx.update(orderPayments).set(test ? { status: "failed" } : { status: "refunded", paidAt: now }).where(eq(orderPayments.id, paymentId));
      return { ...at, settled: "late", refund: test ? null : await askLateRefund(tx, payment), problem: test ? undefined : "late" };
    }

    await tx.update(orderPayments).set({ status: "failed" }).where(and(eq(orderPayments.orderId, order.id), eq(orderPayments.status, "started"), sql`${orderPayments.id} <> ${paymentId}`));
    await tx.update(orderPayments).set({ status: "paid", paidAt: now }).where(eq(orderPayments.id, paymentId));
    /* A test payment never touches the books (`onlinePayment.ts`): the order
       is placed, unpaid, and off cash. */
    await tx
      .update(orders)
      .set(test
        ? { status: "pending_payment", paymentMethod: payment.method }
        : { status: "paid", paymentMethod: payment.method, paymentCollectedAt: now })
      .where(eq(orders.id, order.id));
    return { ...at, settled: "paid", announce: waiting ? { id: order.id, reference: order.reference, userId: order.userId } : undefined };
  });
  if (!outcome) return "unknown";

  /* After the commit, and none of it able to undo the payment. */
  if (outcome.failedBy) await recordPaymentFailure(outcome.failedBy).catch(error => console.error("[payments] could not count a failed payment", error));
  if (outcome.problem) await tellPaymentProblem(outcome.orderId, `payment:${paymentId}:${outcome.problem}`);
  if (outcome.refund) await sendRefundQuietly(outcome.refund);
  if (outcome.announce) {
    const lines = await db.select({ productId: orderItems.productId, vendorId: orderItems.vendorId }).from(orderItems).where(eq(orderItems.orderId, outcome.orderId));
    await announceOrder(db, outcome.announce, lines);
  }
  if (outcome.settled === "paid") await completeOnlineOrder(outcome.orderId);
  return outcome.settled;
}

/** Ask the gateway what became of a payment, and settle on its answer. */
async function askAbout(payment: Loaded, kind: PaymentEventKind, eventKey?: string, now = new Date()): Promise<Settled> {
  const gateway = gatewayNamed(payment.provider);
  if (!gateway || !payment.providerRef) return "waiting";
  const read = await within(gateway.read(payment.providerRef), "reading a payment");
  if (!read) return "waiting";
  return settlePayment(payment.id, read, kind, eventKey ?? `${kind}:${payment.providerRef}:${read.status}`, now);
}

const loaded = {
  id: orderPayments.id, orderId: orderPayments.orderId, provider: orderPayments.provider, providerRef: orderPayments.providerRef,
  method: orderPayments.method, amount: orderPayments.amount, status: orderPayments.status,
};

/* An order's attempts, newest first: a closed one may have been paid all the same. */
async function attemptsOf(db: Db, orderId: number): Promise<Loaded[]> {
  return db.select(loaded).from(orderPayments).where(eq(orderPayments.orderId, orderId)).orderBy(desc(orderPayments.id)).limit(MAX_ATTEMPTS_ASKED);
}
/* As many as an account may start in an hour, so none in an order's fifteen minutes is left out. */
const MAX_ATTEMPTS_ASKED = 10;

/** Ask about every attempt whose money has not been accounted for, the closed ones too. Answers whether one had paid. */
async function askAboutAll(attempts: readonly Loaded[], kind: PaymentEventKind, now: Date): Promise<boolean> {
  for (const attempt of attempts) {
    if (attempt.provider === "test" || attempt.status === "paid" || attempt.status === "refunded") continue;
    if ((await askAbout(attempt, kind, undefined, now)) === "paid") return true;
  }
  return false;
}

/** The gateway's own notice: already proven to be from it, and still only a reason to ask. */
export async function hearNotice(provider: string, notice: { eventKey: string; providerRef: string }): Promise<Settled> {
  const db = await getDb();
  if (!db || !(await foundationReady(db))) return "unknown";
  const [payment] = await db
    .select(loaded)
    .from(orderPayments)
    .where(and(eq(orderPayments.provider, provider as PaymentProvider), eq(orderPayments.providerRef, notice.providerRef)))
    .limit(1);
  return payment ? askAbout(payment, "notice", `notice:${notice.eventKey}`) : "unknown";
}

/**
 * NetLet's test page answering. A cash order being switched is
 * `finishTestPayment`'s; one waiting for its payment is placed by it, through
 * the same door a gateway's word goes through.
 */
export async function answerTestPayment(userId: number, paymentId: number, outcome: "paid" | "cancelled", now = new Date()): Promise<void> {
  const db = await handle();
  const [payment] = await db
    .select({ ...loaded, reference: orders.reference, currency: orders.currency, orderStatus: orders.status })
    .from(orderPayments)
    .innerJoin(orders, eq(orders.id, orderPayments.orderId))
    .where(and(eq(orderPayments.id, paymentId), eq(orders.userId, userId)))
    .limit(1);
  if (!payment || payment.provider !== "test") throw new PaymentRefused("orders.payNotFound");
  if (payment.orderStatus !== "awaiting_payment") {
    await finishTestPayment(userId, paymentId, outcome);
    return;
  }
  if (payment.status !== "started" || !payment.providerRef) return;
  await settlePayment(paymentId, {
    provider: "test", providerRef: payment.providerRef, orderReference: payment.reference, amount: payment.amount, currency: payment.currency,
    status: outcome === "paid" ? "paid" : "failed",
  }, "return", `return:${payment.providerRef}:${outcome}`, now);
}

/* ------------------------------------------------------------- the page --- */

export type OnlineOrderView = {
  reference: string;
  stage: OnlineOrderStage;
  /** What is being paid, and how: the attempt's method, else the one chosen at checkout. */
  amount: string;
  currency: string;
  method: OnlineMethod | null;
  /**
   * When the goods stop being held, while they are. Null for an order already
   * placed to be paid in cash: nothing holds its goods against the clock, and
   * there is nothing here to cancel.
   */
  payBy: string | null;
  /** Whether the last attempt did not go through. */
  lastFailed: boolean;
  /** Where the open attempt is being paid on NetLet's test page, to go back to it. */
  testPaymentId: number | null;
  offer: OnlineOffer | null;
};

/**
 * An order's payment, for the page that takes the shopper to the gateway and
 * back. `ask` is their return: the gateway is asked before the page is told
 * anything. An order whose time has run out is let go here too.
 */
export async function onlineOrderFor(userId: number, reference: string, ask = false, now = new Date()): Promise<OnlineOrderView | null> {
  const db = await getDb();
  if (!db || !(await foundationReady(db))) return null;
  const find = async () => {
    const [order] = await db
      .select({ id: orders.id, reference: orders.reference, status: orders.status, placedAt: orders.placedAt, grandTotal: orders.grandTotal, deliveryBreakdown: orders.deliveryBreakdown, currency: orders.currency, method: orders.paymentMethod })
      .from(orders)
      .where(and(eq(orders.reference, reference), eq(orders.userId, userId)))
      .limit(1);
    if (!order) return null;
    const [lines, attempts] = await Promise.all([
      db.select({ fulfilment: orderItems.fulfilment }).from(orderItems).where(eq(orderItems.orderId, order.id)),
      attemptsOf(db, order.id),
    ]);
    return { order, lines, attempts };
  };
  let found = await find();
  if (!found) return null;
  const awaiting = found.order.status === "awaiting_payment" && found.lines.some(line => line.fulfilment !== "cancelled");
  if (awaiting && holdLapsed(found.order.placedAt, now)) {
    await dropUnpaidOrder(found.order.id, { now });
    found = (await find())!;
  } else if (ask && !found.attempts.some(attempt => attempt.status === "paid")) {
    /* The closed ones too: somebody who paid just after their order was let go
       comes back here, and their money has to be found and sent back. */
    await askAboutAll(found.attempts.slice(0, 3), "return", now);
    found = (await find())!;
  }

  const { order, lines, attempts } = found;
  const last = attempts[0];
  const stage = onlineOrderStage(order, {
    everyLineCancelled: lines.every(line => line.fulfilment === "cancelled"),
    attemptOpen: last?.status === "started",
    attemptPaid: attempts.some(attempt => attempt.status === "paid"),
  }, now);
  const method = last?.method ?? order.method;
  /* A cash order is paid online at what the driver would still collect, which
     is less than it was placed at once a store cancelled part of it. */
  const owed = order.status === "pending_payment" ? (await stillOwedFor(db, [order])).get(order.id)?.owed : undefined;
  return {
    reference: order.reference,
    stage,
    amount: last && stage === "paid" ? last.amount : owed ?? order.grandTotal,
    currency: order.currency,
    method: isOnlineMethod(method) ? method : null,
    payBy: order.status === "awaiting_payment" && (stage === "waiting" || stage === "checking") ? payBy(order.placedAt).toISOString() : null,
    lastFailed: last?.status === "failed",
    testPaymentId: last?.status === "started" && last.provider === "test" ? last.id : null,
    offer: await onlineOffer(),
  };
}

/** The shopper's own orders still waiting for a payment: the cart and My orders offer the way back. */
export async function awaitingPayments(userId: number, now = new Date()): Promise<{ reference: string; amount: string; payBy: string }[]> {
  const db = await getDb();
  if (!db || !(await foundationReady(db))) return [];
  const rows = await db
    .select({ reference: orders.reference, amount: orders.grandTotal, placedAt: orders.placedAt })
    .from(orders)
    .where(and(
      eq(orders.userId, userId),
      eq(orders.status, "awaiting_payment"),
      gt(orders.placedAt, new Date(now.getTime() - PAYMENT_HOLD_MS)),
      sql`exists (select 1 from ${orderItems} where ${orderItems.orderId} = ${orders.id} and ${orderItems.fulfilment} <> 'cancelled')`,
    ))
    .orderBy(desc(orders.placedAt), desc(orders.id))
    .limit(5);
  return rows.map(row => ({ reference: row.reference, amount: row.amount, payBy: payBy(row.placedAt).toISOString() }));
}

/* -------------------------------------------------------------- letting go --- */

/**
 * Let go of an order nobody paid for: its time ran out, or the shopper said so
 * (`force`). The gateway is asked about its attempts first, and an order that
 * turns out to be paid is kept. Answers whether it was dropped.
 */
export async function dropUnpaidOrder(orderId: number, options: { force?: boolean; now?: Date } = {}): Promise<boolean> {
  const db = await handle();
  const now = options.now ?? new Date();
  if (!(await foundationReady(db))) return false;
  if (await askAboutAll(await attemptsOf(db, orderId), "check", now)) return false;
  const products = await db.select({ productId: orderItems.productId }).from(orderItems).where(eq(orderItems.orderId, orderId));
  return withProductAlerts(products.map(row => row.productId), () => db.transaction(async raw => {
    const tx = raw as unknown as Db;
    const [order] = await tx.select({ status: orders.status, placedAt: orders.placedAt }).from(orders).where(eq(orders.id, orderId)).for("update");
    if (!order || order.status !== "awaiting_payment" || (!options.force && !holdLapsed(order.placedAt, now))) return false;
    const dropped = await dropAwaitingOrder(tx, orderId);
    await tx.update(orderPayments).set({ status: "failed" }).where(and(eq(orderPayments.orderId, orderId), eq(orderPayments.status, "started")));
    return dropped;
  }));
}

/** The shopper backing out: the goods go back at once rather than in fifteen minutes. */
export async function cancelUnpaidOrder(userId: number, reference: string): Promise<{ dropped: boolean }> {
  const db = await handle();
  const [order] = await db.select({ id: orders.id, status: orders.status }).from(orders).where(and(eq(orders.reference, reference), eq(orders.userId, userId))).limit(1);
  if (!order) throw new PaymentRefused("orders.payNotFound");
  if (order.status !== "awaiting_payment") throw new PaymentRefused("orders.payAlready");
  return { dropped: await dropUnpaidOrder(order.id, { force: true }) };
}

/** How long after it was started a payment is still asked about by the scheduler: the daily call, and room to miss an hour. */
const FOUND_LATE_MS = 26 * 60 * 60_000;
/** A sweep stops starting new questions after this, so a silent gateway never holds a server past its limit. */
const SWEEP_FOR_MS = 25_000;

/**
 * Payments nobody came back to and no notice told NetLet about: a cash order
 * paid online by somebody who closed the page, or money that moved just after
 * its order was let go. Without this a lost notice was money nobody at NetLet
 * knew of. The minute's sweep asks about the ones still open from the last
 * hour; the scheduler's (`wide`) about every unsettled one of the last day.
 */
async function findLatePayments(db: Db, now: Date, wide: boolean, limit: number, until: number): Promise<number> {
  const rows = await db
    .select(loaded)
    .from(orderPayments)
    .where(and(
      ne(orderPayments.provider, "test"),
      inArray(orderPayments.status, wide ? ["started", "failed"] : ["started"]),
      gt(orderPayments.createdAt, new Date(now.getTime() - (wide ? FOUND_LATE_MS : 60 * 60_000))),
      lt(orderPayments.createdAt, new Date(now.getTime() - 2 * 60_000)),
    ))
    .orderBy(desc(orderPayments.createdAt), desc(orderPayments.id))
    .limit(limit);
  let settled = 0;
  for (const row of rows) {
    if (Date.now() > until) break;
    try {
      const outcome = await askAbout(row, "check", undefined, now);
      if (outcome === "paid" || outcome === "late") settled += 1;
    } catch (error) {
      console.error(`[payments] payment ${row.id} was not asked about`, error);
    }
  }
  return settled;
}

/** Every order whose time has run out, every payment nobody reported and every refund never handed over. */
export async function sweepUnpaid(now = new Date(), limit = 20, wide = false): Promise<{ dropped: number; found: number; refunds: number }> {
  const db = await getDb();
  if (!db || !(await foundationReady(db))) return { dropped: 0, found: 0, refunds: 0 };
  const until = Date.now() + SWEEP_FOR_MS;
  const due = await db
    .select({ id: orders.id })
    .from(orders)
    .where(and(
      eq(orders.status, "awaiting_payment"),
      lt(orders.placedAt, new Date(now.getTime() - PAYMENT_HOLD_MS)),
      sql`exists (select 1 from ${orderItems} where ${orderItems.orderId} = ${orders.id} and ${orderItems.fulfilment} = 'pending')`,
    ))
    .orderBy(asc(orders.placedAt), asc(orders.id))
    .limit(limit);
  let dropped = 0;
  for (const order of due) {
    if (Date.now() > until) break;
    try {
      if (await dropUnpaidOrder(order.id, { now })) dropped += 1;
    } catch (error) {
      console.error(`[payments] order ${order.id} was not let go`, error);
    }
  }
  const found = await findLatePayments(db, now, wide, limit, until);
  return { dropped, found, refunds: await sendAskedRefunds(now) };
}

/* A server that is answering shoppers looks at the clock for them: at most
   once a minute for each instance, after the answer, and never failing it. The
   scheduler's calls sweep too, for an hour nobody visits. */
const SWEEP_EVERY_MS = 60_000;
let sweptAt = 0;

export function sweepSoon(now = Date.now()): Promise<unknown> | null {
  if (now - sweptAt < SWEEP_EVERY_MS) return null;
  sweptAt = now;
  return sweepUnpaid(new Date(now)).catch(error => console.error("[payments] the sweep failed", error));
}
