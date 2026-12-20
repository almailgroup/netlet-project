/**
 * A store's payout account changes, and the hold that follows
 * (`Shared/inventory/payoutHold.ts`, migration 0098).
 *
 * `recordPayoutAccountChange` keeps the change (the last four characters,
 * never the account) before a store's new IBAN is saved, and
 * `tellOwnersOfPayoutChange` tells every owner once it is. `holdsFor` is what
 * the payout run asks. **Closed, not
 * broken, until 0098 is pasted**: no table, nothing recorded and nothing held.
 */
import { and, desc, eq, gt, inArray, sql } from "drizzle-orm";
import { payoutAccountChanges, vendorMembers, vendors } from "../../database/schema.js";
import { PAYOUT_HOLD_HOURS, PAYOUT_HOLD_MS, heldUntil, lastFour } from "../../../Shared/inventory/payoutHold.js";
import { normaliseIban } from "../../../Shared/inventory/storeProfile.js";
import { getDb } from "./db.js";
import { notifyQuietly } from "./notifications.js";

type Db = NonNullable<Awaited<ReturnType<typeof getDb>>>;
type Reader = Pick<Db, "execute" | "select">;

const ASK_AGAIN_MS = 60_000;
let present = false;
let checkedAt = 0;

export async function payoutHoldReady(db?: Reader): Promise<boolean> {
  if (present) return true;
  if (checkedAt !== 0 && Date.now() - checkedAt < ASK_AGAIN_MS) return false;
  const handle = db ?? (await getDb());
  if (!handle) return false;
  try {
    const result = await handle.execute<{ ready: boolean }>(sql`select to_regclass('public.payout_account_changes') is not null as ready`);
    const rows = Array.isArray(result) ? result : (result as { rows: { ready: boolean }[] }).rows;
    present = Boolean(rows[0]?.ready);
  } catch {
    present = false;
  }
  checkedAt = Date.now();
  return present;
}

export function forgetPayoutHoldReadiness(): void {
  present = false;
  checkedAt = 0;
}

/** The stores among these whose payouts are held now, and until when. */
export async function holdsFor(db: Reader, vendorIds: readonly number[], now = new Date()): Promise<Map<number, Date>> {
  const held = new Map<number, Date>();
  if (vendorIds.length === 0 || !(await payoutHoldReady(db))) return held;
  const rows = await db
    .select({ vendorId: payoutAccountChanges.vendorId, at: payoutAccountChanges.changedAt })
    .from(payoutAccountChanges)
    .where(and(inArray(payoutAccountChanges.vendorId, [...vendorIds]), gt(payoutAccountChanges.changedAt, new Date(now.getTime() - PAYOUT_HOLD_MS))))
    .orderBy(desc(payoutAccountChanges.changedAt));
  for (const row of rows) if (!held.has(row.vendorId)) held.set(row.vendorId, heldUntil(row.at));
  return held;
}

/**
 * Whether saving this IBAN on the store moves where its money goes: a new
 * account where there was another or none. Clearing it sends nothing
 * anywhere, and the same account typed again moves nothing.
 */
export async function payoutAccountMove(vendorId: number, typed: string | null): Promise<{ storeName: string; before: string | null; after: string } | null> {
  const after = normaliseIban(typed ?? "") || null;
  if (!after) return null;
  const db = await getDb();
  if (!db) return null;
  const [store] = await db.select({ name: vendors.name, iban: vendors.payoutIban }).from(vendors).where(eq(vendors.id, vendorId)).limit(1);
  if (!store) return null;
  const before = store.iban ? normaliseIban(store.iban) || null : null;
  return before === after ? null : { storeName: store.name, before, after };
}

/**
 * Keeps a change of a store's payout account, before the account is saved: a
 * change that could not be kept is a change that would not be held, so a
 * failure here refuses the save rather than letting it through unheld.
 */
export async function recordPayoutAccountChange(input: { vendorId: number; changedBy: number; before: string | null; after: string | null; now?: Date }): Promise<Date> {
  const now = input.now ?? new Date();
  const db = await getDb();
  if (!db || !(await payoutHoldReady(db))) return now;
  await db.insert(payoutAccountChanges).values({
    vendorId: input.vendorId,
    changedBy: input.changedBy,
    oldLast4: lastFour(input.before),
    newLast4: lastFour(input.after),
    changedAt: now,
  });
  return now;
}

/** Tells every owner of the store, by email whatever their switches, once the new account is saved. */
export async function tellOwnersOfPayoutChange(input: { vendorId: number; storeName: string; after: string | null; at: Date }): Promise<void> {
  const db = await getDb();
  if (!db) return;
  const owners = await db
    .select({ userId: vendorMembers.userId })
    .from(vendorMembers)
    .where(and(eq(vendorMembers.vendorId, input.vendorId), eq(vendorMembers.role, "owner")));
  await notifyQuietly(
    owners.map(owner => ({
      userId: owner.userId,
      kind: "seller_payout_account_changed" as const,
      params: { store: input.storeName, last4: lastFour(input.after) ?? "—", hours: String(PAYOUT_HOLD_HOURS) },
      link: "/admin/payouts",
      dedupe: `payout-account:${input.vendorId}:${input.at.getTime()}`,
    })),
  );
}
