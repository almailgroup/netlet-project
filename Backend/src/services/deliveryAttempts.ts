/**
 * A delivery a driver could not make (migration 0096, on the owner's word:
 * "record it, tell the shopper"). `Shared/commerce/deliveryAttempts.ts` is the
 * rule; this is the part that needs a database.
 *
 * **Nothing here moves the parcel.** It stays `shipped` and with the driver
 * for another try — the owner's choice — so a failed knock is a row beside
 * the parcel, never a state of it, and every rule that reads a line's state
 * (the driver's cash, the shopper's cancel, the seller's desk) reads what it
 * always read.
 *
 * **Only the driver who has it records it**: a delivery company's person, on
 * a parcel their company carries, on its way, that they collected — or that
 * nobody collected by name (NetLet marked it on its way for them). An
 * administrator reads attempts and records none: the reason is what the
 * driver saw at the door.
 *
 * **Closed, not broken, until 0096 is pasted**: `attemptsReady` asks
 * `to_regclass` (kept once found, asked again a minute later while missing),
 * the readers answer nothing and recording refuses with `attempt.notOpen`, so
 * the order of the paste and the deploy does not matter.
 */
import { and, desc, eq, gt, inArray, sql } from "drizzle-orm";
import { deliveryAttempts, orderItems, orders, users, vendors } from "../../database/schema.js";
import {
  ATTEMPT_GAP_MS,
  ATTEMPT_SHOPPER_KEY,
  attemptProblem,
  cleanAttemptNote,
  type AttemptReason,
} from "../../../Shared/commerce/deliveryAttempts.js";
import { parcelState, parcelsOf, type ParcelLine } from "../../../Shared/commerce/parcels.js";
import { dedupe } from "../../../Shared/commerce/notices.js";
import { assertCan, type Actor } from "../../../Shared/inventory/permissions.js";
import { getDb } from "./db.js";
import { notifyQuietly } from "./notifications.js";

type Db = NonNullable<Awaited<ReturnType<typeof getDb>>>;

/** Refused for a reason the driver can act on, as a message key. */
export class AttemptRefused extends Error {}

const ASK_AGAIN_MS = 60_000;
let present = false;
let checkedAt = 0;

/** Whether migration 0096 has been pasted. Kept once found; asked again a minute later while missing. */
export async function attemptsReady(db: Db): Promise<boolean> {
  if (present) return true;
  if (checkedAt !== 0 && Date.now() - checkedAt < ASK_AGAIN_MS) return false;
  const result = await db.execute<{ ready: boolean }>(sql`select to_regclass('public.delivery_attempts') is not null as ready`);
  const rows = Array.isArray(result) ? result : (result as { rows: { ready: boolean }[] }).rows;
  present = Boolean(rows[0]?.ready);
  checkedAt = Date.now();
  return present;
}

/** For tests that rename the table away and back. */
export function forgetAttemptsReadiness(): void {
  present = false;
  checkedAt = 0;
}

async function handle(): Promise<Db> {
  const db = await getDb();
  if (!db) throw new Error("Database is not configured");
  return db;
}

/** One attempt as NetLet and the driver's company read it. */
export type AttemptRow = {
  id: number;
  orderId: number;
  parcelKey: string;
  reason: AttemptReason;
  note: string | null;
  createdAt: Date;
  /** The driver's name as their account gives it, or null once the account is gone. */
  driverName: string | null;
};

/**
 * Every attempt on these orders, oldest first, by order. Nothing before 0096
 * is pasted. Scoped by the caller, who has already decided which orders the
 * reader may see (the board's own read).
 */
export async function attemptsForOrders(db: Db, orderIds: readonly number[]): Promise<Map<number, AttemptRow[]>> {
  const byOrder = new Map<number, AttemptRow[]>();
  if (orderIds.length === 0 || !(await attemptsReady(db))) return byOrder;
  const rows = await db
    .select({
      id: deliveryAttempts.id,
      orderId: deliveryAttempts.orderId,
      parcelKey: deliveryAttempts.parcelKey,
      reason: deliveryAttempts.reason,
      note: deliveryAttempts.note,
      createdAt: deliveryAttempts.createdAt,
      driverName: users.name,
    })
    .from(deliveryAttempts)
    .leftJoin(users, eq(users.id, deliveryAttempts.driverId))
    .where(inArray(deliveryAttempts.orderId, [...orderIds]))
    .orderBy(deliveryAttempts.createdAt, deliveryAttempts.id);
  for (const row of rows) {
    const held = byOrder.get(row.orderId) ?? [];
    held.push({ ...row, reason: row.reason as AttemptReason });
    byOrder.set(row.orderId, held);
  }
  return byOrder;
}

/**
 * The last attempt on each of one order's parcels, for the shopper: the reason
 * and when, never the note or who. Nothing before 0096 is pasted.
 */
export async function lastAttemptsForShopper(orderId: number): Promise<Map<string, { reason: AttemptReason; at: string }>> {
  const last = new Map<string, { reason: AttemptReason; at: string }>();
  const db = await getDb();
  if (!db) return last;
  for (const row of (await attemptsForOrders(db, [orderId])).get(orderId) ?? []) {
    last.set(row.parcelKey, { reason: row.reason, at: row.createdAt.toISOString() });
  }
  return last;
}

/**
 * Records that a parcel could not be delivered, and tells the shopper.
 *
 * Asked under a lock on the parcel (an advisory lock on its order and key),
 * so two presses at once — a double tap, two of the company's phones — record
 * one attempt and tell the shopper once. A second within `ATTEMPT_GAP_MS` is
 * the same knock and is refused with `attempt.tooSoon`.
 */
export async function recordAttempt(
  actor: Actor,
  input: { orderId: number; key: string; reason: string; note?: string | null },
): Promise<{ id: number }> {
  assertCan(actor, "delivery.move");
  if (actor.kind !== "courier") throw new AttemptRefused("attempt.driversOnly");
  const problem = attemptProblem(input);
  if (problem) throw new AttemptRefused(problem);
  const reason = input.reason as AttemptReason;
  const note = cleanAttemptNote(input.note);

  const db = await handle();
  if (!(await attemptsReady(db))) throw new AttemptRefused("attempt.notOpen");

  const written = await db.transaction(async tx => {
    await tx.execute(sql`select pg_advisory_xact_lock(hashtext(${`attempt:${input.orderId}:${input.key}`}))`);

    const lines = await tx
      .select({
        lineId: orderItems.id,
        vendorId: orderItems.vendorId,
        vendorName: orderItems.vendorName,
        productTitle: orderItems.productTitle,
        variantTitle: orderItems.variantTitle,
        quantity: orderItems.quantity,
        fulfilment: orderItems.fulfilment,
        sizeClass: orderItems.sizeClass,
        weightGrams: orderItems.weightGrams,
        destination: orderItems.destination,
        courierId: orderItems.courierId,
        centreId: orderItems.centreId,
        deliveryChoice: orderItems.deliveryChoice,
        carriedBy: orderItems.carriedBy,
      })
      .from(orderItems)
      .where(eq(orderItems.orderId, input.orderId))
      .orderBy(orderItems.id);
    const parcel = parcelsOf(lines as (ParcelLine & { carriedBy: number | null })[]).find(one => one.key === input.key);
    if (!parcel) throw new AttemptRefused("dispatch.unknownParcel");
    const held = parcel.lines as (ParcelLine & { carriedBy: number | null })[];
    /* Not their company's: refused rather than answered, the board's rule. */
    if (!held.every(line => line.courierId === actor.courierId)) throw new AttemptRefused("dispatch.notYours");
    if (parcelState(held) !== "shipped") throw new AttemptRefused("attempt.notOnTheWay");
    /* Another driver collected it: theirs to say what happened at the door. */
    if (held.some(line => line.carriedBy !== null && line.carriedBy !== actor.userId)) throw new AttemptRefused("attempt.anotherDriver");

    const [recent] = await tx
      .select({ id: deliveryAttempts.id })
      .from(deliveryAttempts)
      .where(and(
        eq(deliveryAttempts.orderId, input.orderId),
        eq(deliveryAttempts.parcelKey, input.key),
        gt(deliveryAttempts.createdAt, new Date(Date.now() - ATTEMPT_GAP_MS)),
      ))
      .orderBy(desc(deliveryAttempts.createdAt))
      .limit(1);
    if (recent) throw new AttemptRefused("attempt.tooSoon");

    const [row] = await tx
      .insert(deliveryAttempts)
      .values({ orderId: input.orderId, parcelKey: input.key, courierId: actor.courierId, driverId: actor.userId, reason, note })
      .returning({ id: deliveryAttempts.id });
    return { id: row.id, vendorId: parcel.vendorId, vendorName: parcel.vendorName };
  });

  await tellShopper(db, input.orderId, written.id, reason, written.vendorId, written.vendorName);
  return { id: written.id };
}

/* The shopper hears it in NetLet's words, the store named in both languages;
   never thrown into the act, which has happened. */
async function tellShopper(db: Db, orderId: number, attemptId: number, reason: AttemptReason, vendorId: number | null, vendorName: string | null): Promise<void> {
  try {
    const [order] = await db.select({ reference: orders.reference, userId: orders.userId }).from(orders).where(eq(orders.id, orderId)).limit(1);
    if (!order?.userId) return;
    const [store] = vendorId === null ? [] : await db.select({ nameAr: vendors.nameAr }).from(vendors).where(eq(vendors.id, vendorId)).limit(1);
    await notifyQuietly({
      userId: order.userId,
      kind: "delivery_attempt",
      key: ATTEMPT_SHOPPER_KEY[reason],
      params: { reference: order.reference, store: vendorName ?? "NetLet", ...(store?.nameAr ? { storeAr: store.nameAr } : {}) },
      link: `/account/orders?order=${encodeURIComponent(order.reference)}`,
      dedupe: dedupe.attempt(attemptId),
    });
  } catch (error) {
    console.error(`[attempts] attempt ${attemptId} not told: ${error instanceof Error ? error.message : String(error)}`);
  }
}
