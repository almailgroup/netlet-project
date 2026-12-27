/**
 * Which orders are orders yet, and whether the payment foundation (0099) is
 * in the database.
 *
 * **An order waiting to be paid online is not a sale.** `awaiting_payment`
 * holds goods for fifteen minutes and may come to nothing, so no store,
 * driver, report, list or count reads it: every one of them names the states
 * it does read. Naming them is also what lets this deploy before 0099 is
 * pasted — `status <> 'awaiting_payment'` would fail on a database whose enum
 * has no such value, and these lists hold only the ones it always had.
 */
import { and, eq, inArray, ne, sql } from "drizzle-orm";
import { orderPayments, orders } from "../../database/schema.js";
import { isMissingTable } from "../core/describeError.js";
import type { getDb } from "./db.js";

type Database = NonNullable<Awaited<ReturnType<typeof getDb>>>;
type Tx = Parameters<Parameters<Database["transaction"]>[0]>[0];

/** A sale, whether or not its money has arrived: what the reports count. */
export const SALE_STATUSES = ["pending_payment", "paid", "refunded"] as const;
/** Every order anybody but the payment page is shown, a cancelled one included. */
export const PLACED_STATUSES = [...SALE_STATUSES, "cancelled"] as const;

/** `where` conditions over `orders`: a sale, and an order that was really placed. */
export const isSale = () => inArray(orders.status, [...SALE_STATUSES]);
export const isPlaced = () => inArray(orders.status, [...PLACED_STATUSES]);

export function wasPlaced(status: string): boolean {
  return (PLACED_STATUSES as readonly string[]).includes(status);
}

/* Asked once and kept once found; while missing, asked again a minute later,
   so the paste is noticed without a deploy (`storePayments.ts`' rule). */
const ASK_AGAIN_MS = 60_000;
let present = false;
let checkedAt = 0;

/** Whether 0099 is in: the order state and both tables. Never aborts a transaction. */
export async function foundationReady(database: Database | Tx): Promise<boolean> {
  if (present) return true;
  if (checkedAt !== 0 && Date.now() - checkedAt < ASK_AGAIN_MS) return false;
  const result = await database.execute<{ ready: boolean }>(sql`
    select (to_regclass('public.order_payments') is not null
      and to_regclass('public.payment_events') is not null
      and to_regclass('public.payment_refunds') is not null
      and exists (select 1 from pg_enum e join pg_type t on t.oid = e.enumtypid
        where t.typname = 'order_status' and e.enumlabel = 'awaiting_payment')) as ready`);
  const rows = Array.isArray(result) ? result : (result as { rows: { ready: boolean }[] }).rows;
  present = Boolean(rows[0]?.ready);
  checkedAt = Date.now();
  return present;
}

/** For tests that rename the tables away and back. */
export function forgetFoundationReadiness(): void {
  present = false;
  checkedAt = 0;
}

/**
 * Which of these orders were paid through a gateway and still hold that money
 * — a payment of its own that went through and has not all gone back, NetLet's
 * test page never counting. The order's method alone does not say: an
 * exchange's replacement copies it and nobody paid.
 */
export async function gatewayPaid(database: Database | Tx, orderIds: readonly number[]): Promise<Set<number>> {
  const ids = [...new Set(orderIds)];
  if (ids.length === 0 || !(await foundationReady(database))) return new Set();
  try {
    const rows = await database
      .select({ orderId: orderPayments.orderId })
      .from(orderPayments)
      .where(and(
        inArray(orderPayments.orderId, ids),
        eq(orderPayments.status, "paid"),
        ne(orderPayments.provider, "test"),
      ));
    return new Set(rows.map(row => row.orderId));
  } catch (error) {
    if (!isMissingTable(error)) throw error;
    forgetFoundationReadiness();
    return new Set();
  }
}

export async function isGatewayPaid(database: Database | Tx, orderId: number): Promise<boolean> {
  return (await gatewayPaid(database, [orderId])).has(orderId);
}
