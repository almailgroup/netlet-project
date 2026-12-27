/**
 * NetLet's view of the money taken online: what is waiting for a person, and
 * the newest payments. Read by the money area (`finance.view`); trying a
 * refund again and marking one by hand are `payouts.record`, asked in
 * `paymentRefunds.ts` beside the writes.
 */
import { desc, eq, inArray, isNotNull, ne } from "drizzle-orm";
import { orderPayments, orders, paymentEvents, paymentRefunds } from "../../database/schema.js";
import { assertCan, type Actor } from "../../../Shared/inventory/permissions.js";
import { connectedGateway } from "../core/paymentGateways.js";
import { getDb } from "./db.js";
import { featureOn } from "./features.js";
import { foundationReady } from "./paymentStatus.js";

/** The most of each list the desk carries. */
export const PAYMENT_DESK_LIMIT = 30;

export async function onlinePaymentsDesk(actor: Actor) {
  assertCan(actor, "finance.view");
  const gateway = connectedGateway()?.provider ?? null;
  const testPage = gateway === null && await featureOn("testPayments");
  const db = await getDb();
  if (!db || !(await foundationReady(db))) return { ready: false, gateway, testPage, refunds: [], problems: [], payments: [] };

  const refundFields = {
    id: paymentRefunds.id, reference: orders.reference, amount: paymentRefunds.amount, reason: paymentRefunds.reason,
    status: paymentRefunds.status, problem: paymentRefunds.problem, method: orderPayments.method, createdAt: paymentRefunds.createdAt,
  };
  const refundsWhere = (open: boolean) => db
    .select(refundFields)
    .from(paymentRefunds)
    .innerJoin(orders, eq(orders.id, paymentRefunds.orderId))
    .innerJoin(orderPayments, eq(orderPayments.id, paymentRefunds.paymentId))
    .where(open ? ne(paymentRefunds.status, "done") : eq(paymentRefunds.status, "done"))
    .orderBy(desc(paymentRefunds.id))
    .limit(open ? PAYMENT_DESK_LIMIT * 2 : PAYMENT_DESK_LIMIT);
  const [open, done, problems, payments] = await Promise.all([
    refundsWhere(true),
    refundsWhere(false),
    db
      .select({ id: paymentEvents.id, reference: orders.reference, kind: paymentEvents.kind, status: paymentEvents.status, problem: paymentEvents.problem, amount: orderPayments.amount, receivedAt: paymentEvents.receivedAt })
      .from(paymentEvents)
      .leftJoin(orderPayments, eq(orderPayments.id, paymentEvents.paymentId))
      .leftJoin(orders, eq(orders.id, orderPayments.orderId))
      .where(isNotNull(paymentEvents.problem))
      .orderBy(desc(paymentEvents.id))
      .limit(PAYMENT_DESK_LIMIT),
    db
      .select({ id: orderPayments.id, reference: orders.reference, provider: orderPayments.provider, method: orderPayments.method, amount: orderPayments.amount, status: orderPayments.status, createdAt: orderPayments.createdAt, paidAt: orderPayments.paidAt })
      .from(orderPayments)
      .innerJoin(orders, eq(orders.id, orderPayments.orderId))
      .where(inArray(orderPayments.status, ["paid", "refunded"]))
      .orderBy(desc(orderPayments.id))
      .limit(PAYMENT_DESK_LIMIT),
  ]);
  /* What needs somebody first, then what went back. */
  return { ready: true, gateway, testPage, refunds: [...open, ...done], problems, payments };
}
