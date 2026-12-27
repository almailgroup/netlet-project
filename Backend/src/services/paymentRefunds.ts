/**
 * Money sent back through the gateway that took it (0099) — the database half
 * of `refundDue` and `refundForReturn` in `Shared/commerce/onlineOrder.ts`.
 *
 * **A cancelled item is given back by itself, a returned one on NetLet's
 * press**, on the owner's word. Both are a row first and a request to the
 * gateway second: the row is written in the transaction that cancelled the
 * item, so an item can never be cancelled with nobody owing the refund, and it
 * is sent after the commit, so no gateway is waited for while an order is
 * locked.
 *
 * **Never sent twice.** The row's key is what the refund is for and is unique;
 * it is claimed (`asked` to `sent`) by the predicate in the write before the
 * gateway is asked, and a gateway that did not answer leaves it `sent`: it may
 * have paid, so nothing here asks again by itself. A person looks at the
 * gateway's own page and says which it was (`markRefund`). Only a refund the
 * gateway refused in words is tried again, on a press.
 *
 * Nothing here is reached for a payment NetLet's test page took: no money
 * moved, so there is none to send back.
 */
import { and, asc, eq, inArray, lt, ne, sql } from "drizzle-orm";
import { orderPayments, orders, paymentEvents, paymentRefunds, returnRequests, users } from "../../database/schema.js";
import { countsReturned } from "../../../Shared/commerce/collection.js";
import { refundDue, refundForReturn } from "../../../Shared/commerce/onlineOrder.js";
import type { PaymentRefundState } from "../../../Shared/commerce/onlinePayment.js";
import { assertCan, type Actor } from "../../../Shared/inventory/permissions.js";
import { fromFils, toFils } from "../../../Shared/money.js";
import { gatewayNamed, within } from "../core/paymentGateways.js";
import { recordAudit } from "./audit.js";
import { getDb } from "./db.js";
import { auditActor } from "./inventory.js";
import { notifyQuietly, notifyStaff, orderLink, tellReturn } from "./notifications.js";
import { stillOwedFor } from "./owed.js";
import { foundationReady } from "./paymentStatus.js";
import { outer } from "./sqlRefs.js";

type Db = NonNullable<Awaited<ReturnType<typeof getDb>>>;

const sum = (amounts: readonly string[]) => fromFils(amounts.reduce((total, amount) => total + toFils(amount), 0n));

/** The payment a gateway took for this order, given back since or not. NetLet's test page never counts. */
export async function gatewayPaymentOf(database: Db, orderId: number) {
  if (!(await foundationReady(database))) return null;
  const [payment] = await database
    .select({ id: orderPayments.id, amount: orderPayments.amount, status: orderPayments.status, provider: orderPayments.provider, providerRef: orderPayments.providerRef })
    .from(orderPayments)
    /* One that arrived after its order had gone was sent straight back and is no payment of the order's. */
    .where(and(
      eq(orderPayments.orderId, orderId),
      inArray(orderPayments.status, ["paid", "refunded"]),
      ne(orderPayments.provider, "test"),
      sql`not exists (select 1 from ${paymentRefunds} where ${paymentRefunds.refundKey} = 'late:' || ${outer(orderPayments.id)}::text)`,
    ))
    .orderBy(asc(orderPayments.id))
    .limit(1);
  return payment ?? null;
}

async function refundsOf(database: Db, paymentId: number) {
  return database
    .select({ id: paymentRefunds.id, amount: paymentRefunds.amount, reason: paymentRefunds.reason, status: paymentRefunds.status, key: paymentRefunds.refundKey })
    .from(paymentRefunds)
    .where(eq(paymentRefunds.paymentId, paymentId));
}

/**
 * What an order paid online no longer delivers, asked for in the transaction
 * that cancelled it. Null when nothing is due: a cash order, one paid on the
 * test page, or an order whose delivery fee grew by as much as the item cost.
 */
export async function askRefundOfCancelled(tx: Db, orderId: number, requestedBy: number | null): Promise<number | null> {
  if (!(await foundationReady(tx))) return null;
  const [order] = await tx
    .select({ id: orders.id, grandTotal: orders.grandTotal, deliveryBreakdown: orders.deliveryBreakdown })
    .from(orders)
    .where(eq(orders.id, orderId))
    .for("update");
  const payment = order ? await gatewayPaymentOf(tx, orderId) : null;
  if (!order || !payment) return null;

  const already = await refundsOf(tx, payment.id);
  const owed = (await stillOwedFor(tx, [order], countsReturned)).get(orderId)?.owed ?? order.grandTotal;
  const due = refundDue({ paid: payment.amount, refunded: sum(already.filter(row => row.reason !== "returned").map(row => row.amount)), owed });
  const amount = refundForReturn({ asked: due, paid: payment.amount, refunded: sum(already.map(row => row.amount)) });
  if (toFils(amount) <= 0n) return null;
  const [row] = await tx
    .insert(paymentRefunds)
    .values({
      paymentId: payment.id,
      orderId,
      amount,
      reason: "cancelled",
      refundKey: `cancel:${orderId}:${already.filter(refund => refund.reason === "cancelled").length + 1}`,
      requestedBy,
    })
    .returning({ id: paymentRefunds.id });
  return row!.id;
}

/** Money that arrived after its order had gone: all of it goes back. Once, by the key. */
export async function askLateRefund(tx: Db, payment: { id: number; orderId: number; amount: string }): Promise<number | null> {
  const [row] = await tx
    .insert(paymentRefunds)
    .values({ paymentId: payment.id, orderId: payment.orderId, amount: payment.amount, reason: "other", refundKey: `late:${payment.id}` })
    .onConflictDoNothing({ target: paymentRefunds.refundKey })
    .returning({ id: paymentRefunds.id });
  return row?.id ?? null;
}

/** Hand an asked-for refund to the gateway. Null when somebody else already has. */
export async function sendRefund(refundId: number, now = new Date()): Promise<PaymentRefundState | null> {
  const db = await getDb();
  if (!db) return null;
  const [refund] = await db
    .update(paymentRefunds)
    .set({ status: "sent", problem: null, updatedAt: now })
    .where(and(eq(paymentRefunds.id, refundId), eq(paymentRefunds.status, "asked")))
    .returning({ id: paymentRefunds.id, paymentId: paymentRefunds.paymentId, amount: paymentRefunds.amount, key: paymentRefunds.refundKey });
  if (!refund) return null;

  const [payment] = await db
    .select({ provider: orderPayments.provider, providerRef: orderPayments.providerRef })
    .from(orderPayments)
    .where(eq(orderPayments.id, refund.paymentId));
  const gateway = payment ? gatewayNamed(payment.provider) : null;
  if (!payment?.providerRef || !gateway || gateway.test) return finishRefund(refundId, "failed", { problem: "notConnected" }, now);

  const answer = await within(gateway.refund({ providerRef: payment.providerRef, refundKey: refund.key, amount: refund.amount }), "a refund");
  if (answer === null) {
    await db.update(paymentRefunds).set({ problem: "noAnswer", updatedAt: now }).where(and(eq(paymentRefunds.id, refundId), eq(paymentRefunds.status, "sent")));
    await tellStaffOf(refundId, "noAnswer");
    return "sent";
  }
  return finishRefund(refundId, answer.state, { providerRef: answer.providerRef, problem: answer.problem }, now);
}

/** Send one after an act that is already done: never throws into it. */
export async function sendRefundQuietly(refundId: number | null): Promise<void> {
  if (refundId === null) return;
  try {
    await sendRefund(refundId);
  } catch (error) {
    console.error(`[payments] refund ${refundId} was not sent`, error);
  }
}

/** What became of a refund handed over: written once, by the state it was in. */
async function finishRefund(
  refundId: number,
  state: "done" | "sent" | "failed",
  said: { providerRef?: string | null; problem?: string | null },
  now = new Date(),
): Promise<PaymentRefundState | null> {
  const db = await getDb();
  if (!db) return null;
  const moved = await db.transaction(async raw => {
    const tx = raw as unknown as Db;
    const [refund] = await tx
      .update(paymentRefunds)
      .set({
        status: state,
        ...(said.providerRef ? { providerRef: said.providerRef.slice(0, 128) } : {}),
        problem: state === "failed" ? (said.problem ?? "refused").slice(0, 200) : null,
        updatedAt: now,
      })
      .where(and(eq(paymentRefunds.id, refundId), eq(paymentRefunds.status, "sent")))
      .returning();
    if (!refund) return null;
    const [payment] = await tx
      .select({ id: orderPayments.id, provider: orderPayments.provider, amount: orderPayments.amount })
      .from(orderPayments)
      .where(eq(orderPayments.id, refund.paymentId))
      .for("update");
    await tx
      .insert(paymentEvents)
      .values({
        provider: payment!.provider,
        eventKey: `refund:${refundId}:${state}:${now.getTime()}`,
        paymentId: refund.paymentId,
        kind: "refund",
        status: state,
        problem: state === "failed" ? "refused" : null,
      })
      .onConflictDoNothing();
    if (state === "done") {
      const back = (await refundsOf(tx, refund.paymentId)).filter(row => row.status === "done").map(row => row.amount);
      if (toFils(sum(back)) >= toFils(payment!.amount)) {
        await tx.update(orderPayments).set({ status: "refunded" }).where(eq(orderPayments.id, payment!.id));
      }
      if (refund.returnRequestId !== null) {
        await tx
          .update(returnRequests)
          .set({ refundPaidAt: now })
          .where(and(eq(returnRequests.id, refund.returnRequestId), sql`${returnRequests.refundPaidAt} is null`));
      }
    }
    return refund;
  });
  if (!moved) return null;
  if (state === "done") await tellDone(moved);
  if (state === "failed") await tellStaffOf(refundId, "refused");
  return state;
}

async function tellDone(refund: typeof paymentRefunds.$inferSelect): Promise<void> {
  const db = await getDb();
  if (!db) return;
  const [order] = await db.select({ reference: orders.reference, userId: orders.userId }).from(orders).where(eq(orders.id, refund.orderId));
  if (!order) return;
  const [by] = refund.requestedBy
    ? await db.select({ email: users.email, role: users.role }).from(users).where(eq(users.id, refund.requestedBy))
    : [];
  await recordAudit({ id: refund.requestedBy, email: by?.email ?? null, role: by?.role ?? null }, {
    action: "payment.refund",
    subjectType: "payment",
    subjectId: refund.paymentId,
    subjectLabel: order.reference,
    after: { amount: refund.amount, reason: refund.reason },
  });
  /* A returned item's refund has a notice of its own, which names the item. */
  if (refund.returnRequestId !== null) return tellReturn(refund.returnRequestId, "refundPaid", { amount: refund.amount });
  if (order.userId === null) return;
  await notifyQuietly({
    userId: order.userId,
    kind: "payment_refund_sent",
    params: { reference: order.reference, amount: refund.amount },
    link: orderLink(order.reference),
    dedupe: `payment-refund:${refund.id}`,
  });
}

/** Tell NetLet a payment or a refund needs a person: told once for each thing that went wrong. */
export async function tellPaymentProblem(orderId: number, what: string): Promise<void> {
  const db = await getDb();
  if (!db) return;
  const [order] = await db.select({ reference: orders.reference }).from(orders).where(eq(orders.id, orderId));
  if (!order) return;
  await notifyStaff({
    kind: "staff_payment_problem",
    params: { reference: order.reference },
    link: "/admin/finance",
    dedupe: `payment-problem:${what}`.slice(0, 120),
  }, "finance.view");
}

async function tellStaffOf(refundId: number, what: string): Promise<void> {
  const db = await getDb();
  if (!db) return;
  const [refund] = await db.select({ orderId: paymentRefunds.orderId }).from(paymentRefunds).where(eq(paymentRefunds.id, refundId));
  if (refund) await tellPaymentProblem(refund.orderId, `refund:${refundId}:${what}`);
}

/* -------------------------------------------------------- a returned item --- */

export type ReturnRefundOutcome =
  /* Taken in cash: whoever holds the money hands it back, as always. */
  | "cash"
  | "done"
  | "sent"
  | "failed"
  /* The gateway already has it, or nothing of the payment is left to give. */
  | "onItsWay"
  | "nothingLeft";

/** Whether this order's money came through a gateway, so its refunds go back that way. */
export async function refundsThroughGateway(database: Db, orderId: number): Promise<boolean> {
  return (await gatewayPaymentOf(database, orderId)) !== null;
}

/** For the returns desk: which orders were paid through a gateway, and which requests' refunds it already has. */
export async function onlineRefundsFor(database: Db, rows: readonly { id: number; orderId: number }[]): Promise<{ online: Set<number>; underWay: Set<number> }> {
  if (rows.length === 0 || !(await foundationReady(database))) return { online: new Set(), underWay: new Set() };
  const [paid, asked] = await Promise.all([
    database
      .select({ orderId: orderPayments.orderId })
      .from(orderPayments)
      .where(and(inArray(orderPayments.orderId, [...new Set(rows.map(row => row.orderId))]), inArray(orderPayments.status, ["paid", "refunded"]), ne(orderPayments.provider, "test"))),
    database
      .select({ requestId: paymentRefunds.returnRequestId })
      .from(paymentRefunds)
      .where(and(inArray(paymentRefunds.returnRequestId, rows.map(row => row.id)), inArray(paymentRefunds.status, ["asked", "sent"]))),
  ]);
  return { online: new Set(paid.map(row => row.orderId)), underWay: new Set(asked.flatMap(row => (row.requestId === null ? [] : [row.requestId]))) };
}

/**
 * Give a received item's money back through the gateway. NetLet's press on
 * the returns desk; one refund for a request, tried again only if the gateway
 * refused the last.
 */
export async function refundReturn(request: { id: number; orderId: number; orderItemId: number; refundAmount: string | null }, by: number): Promise<ReturnRefundOutcome> {
  const db = await getDb();
  if (!db) return "cash";
  const key = `return:${request.id}`;
  const asked = await db.transaction(async (raw): Promise<{ id: number } | "cash" | "onItsWay" | "nothingLeft"> => {
    const tx = raw as unknown as Db;
    if (!(await foundationReady(tx))) return "cash";
    await tx.select({ id: orders.id }).from(orders).where(eq(orders.id, request.orderId)).for("update");
    const payment = await gatewayPaymentOf(tx, request.orderId);
    if (!payment) return "cash";
    const already = await refundsOf(tx, payment.id);
    const mine = already.find(row => row.key === key);
    if (mine) {
      const [again] = await tx
        .update(paymentRefunds)
        .set({ status: "asked", requestedBy: by, updatedAt: new Date() })
        .where(and(eq(paymentRefunds.id, mine.id), eq(paymentRefunds.status, "failed")))
        .returning({ id: paymentRefunds.id });
      return again ?? "onItsWay";
    }
    const amount = refundForReturn({ asked: request.refundAmount ?? "0", paid: payment.amount, refunded: sum(already.map(row => row.amount)) });
    if (toFils(amount) <= 0n) return "nothingLeft";
    const [row] = await tx
      .insert(paymentRefunds)
      .values({
        paymentId: payment.id,
        orderId: request.orderId,
        orderItemId: request.orderItemId,
        returnRequestId: request.id,
        amount,
        reason: "returned",
        refundKey: key,
        requestedBy: by,
      })
      .returning({ id: paymentRefunds.id });
    return row!;
  });
  if (typeof asked === "string") return asked;
  const state = await sendRefund(asked.id);
  return state === "done" || state === "failed" ? state : "sent";
}

/* --------------------------------------------------------- NetLet's desk --- */

export class PaymentDeskRefused extends Error {
  constructor(public readonly reason: "payments.refundMoved") {
    super(reason);
    this.name = "PaymentDeskRefused";
  }
}

async function noteOnTrail(actor: Actor, action: "payment.refundRetry" | "payment.refundMark", refund: { paymentId: number; orderId: number; amount: string }, after: Record<string, unknown>) {
  const db = await getDb();
  const [order] = db ? await db.select({ reference: orders.reference }).from(orders).where(eq(orders.id, refund.orderId)) : [];
  await recordAudit(await auditActor(actor), {
    action,
    subjectType: "payment",
    subjectId: refund.paymentId,
    subjectLabel: order?.reference ?? null,
    after: { amount: refund.amount, ...after },
  });
}

/** Try a refund the gateway refused again. */
export async function retryRefund(actor: Actor, refundId: number): Promise<PaymentRefundState> {
  assertCan(actor, "payouts.record");
  const db = await getDb();
  if (!db) throw new Error("Database is not configured");
  const [refund] = await db
    .update(paymentRefunds)
    .set({ status: "asked", requestedBy: actor.userId, updatedAt: new Date() })
    .where(and(eq(paymentRefunds.id, refundId), eq(paymentRefunds.status, "failed")))
    .returning();
  if (!refund) throw new PaymentDeskRefused("payments.refundMoved");
  await noteOnTrail(actor, "payment.refundRetry", refund, {});
  return (await sendRefund(refundId)) ?? "asked";
}

/** What a person read on the gateway's own page about a refund it never answered for. */
export async function markRefund(actor: Actor, refundId: number, paidBack: boolean): Promise<PaymentRefundState> {
  assertCan(actor, "payouts.record");
  const db = await getDb();
  if (!db) throw new Error("Database is not configured");
  const state = await finishRefund(refundId, paidBack ? "done" : "failed", { problem: "notPaidBack" });
  if (!state) throw new PaymentDeskRefused("payments.refundMoved");
  const [refund] = await db.select().from(paymentRefunds).where(eq(paymentRefunds.id, refundId));
  await noteOnTrail(actor, "payment.refundMark", refund!, { status: state });
  return state;
}

/** Send what was asked for and never handed over — a server that stopped between the two. */
export async function sendAskedRefunds(now = new Date(), limit = 20): Promise<number> {
  const db = await getDb();
  if (!db || !(await foundationReady(db))) return 0;
  const rows = await db
    .select({ id: paymentRefunds.id })
    .from(paymentRefunds)
    .where(and(eq(paymentRefunds.status, "asked"), lt(paymentRefunds.updatedAt, new Date(now.getTime() - 60_000))))
    .orderBy(asc(paymentRefunds.createdAt), asc(paymentRefunds.id))
    .limit(limit);
  for (const row of rows) await sendRefundQuietly(row.id);
  return rows.length;
}
