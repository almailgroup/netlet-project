/**
 * NetLet membership (4.1), the database half. The rules — who is a member,
 * what a member pays, what a waived delivery records — are
 * `Shared/commerce/membership.ts`.
 *
 * Granting is NetLet's alone (`membership.manage`): until payments exist it is
 * the only way in, and it is NetLet spending its own money on somebody's
 * delivery. A shopper reads only their own membership.
 */
import { and, desc, eq, gt, gte, isNull, lte, sql } from "drizzle-orm";
import { memberships, membershipTerms, orders, platformSettings, pointEntries, users } from "../../database/schema.js";
import {
  MAX_GRANT_NOTE,
  buyProblem,
  grantWindow,
  memberUntil,
  membershipCost,
  pointsPriceOf,
  validMonths,
  type MembershipRow,
} from "../../../Shared/commerce/membership.js";
import { assertCan, type Actor } from "../../../Shared/inventory/permissions.js";
import { clampPage, clampPageSize, offsetFor, type Page } from "../../../Shared/pagination.js";
import { KUWAIT_OFFSET_MS } from "../../../Shared/kuwaitDay.js";
import { kuwaitMobile } from "../../../Shared/auth/phone.js";
import { likeContains, searchWords } from "../../../Shared/likePattern.js";
import { recordAudit } from "./audit.js";
import { getDb } from "./db.js";
import { auditActor } from "./inventory.js";
import { balanceFor } from "./referral.js";

type Db = NonNullable<Awaited<ReturnType<typeof getDb>>>;

export type MembershipRefusal =
  | "membership.noSuchAccount"
  | "membership.badMonths"
  | "membership.notFound"
  | "membership.badAmount"
  | "membership.badPrice"
  | "membership.notForSale"
  | "membership.notEnoughPoints"
  | "membership.priceMoved";

export class MembershipRefused extends Error {
  constructor(readonly reason: MembershipRefusal) {
    super(reason);
    this.name = "MembershipRefused";
  }
}

async function handle(): Promise<Db> {
  const db = await getDb();
  if (!db) throw new Error("Database is not configured");
  return db;
}

async function rowsFor(db: Db | Parameters<Parameters<Db["transaction"]>[0]>[0], userId: number): Promise<MembershipRow[]> {
  return db
    .select({ id: memberships.id, startsAt: memberships.startsAt, endsAt: memberships.endsAt, cancelledAt: memberships.cancelledAt })
    .from(memberships)
    .where(eq(memberships.userId, userId));
}

/** Whether this account is a member right now. Asked by checkout, the bag and the board's freeze. */
export async function isMemberNow(db: Db, userId: number | null, now = new Date()): Promise<boolean> {
  if (userId === null) return false;
  return memberUntil(await rowsFor(db, userId), now) !== null;
}

/** The programme's one setting: where a member's free delivery starts. Null is every order. */
export async function freeDeliveryOver(db: Db): Promise<string | null> {
  const [row] = await db.select({ over: membershipTerms.freeDeliveryOver }).from(membershipTerms).where(eq(membershipTerms.id, 1)).limit(1);
  return row?.over ?? null;
}

/** Where NetLet's price in points per month is kept: one row of the settings table, outside the switchboard's list. */
const POINTS_PRICE_KEY = "membership:pointsPerMonth";

/** What a month of membership costs in points; 0 is not for sale. */
export async function pointsPerMonth(db: Db | Parameters<Parameters<Db["transaction"]>[0]>[0]): Promise<number> {
  const [row] = await db.select({ value: platformSettings.value }).from(platformSettings).where(eq(platformSettings.key, POINTS_PRICE_KEY)).limit(1);
  return row ? pointsPriceOf(row.value) ?? 0 : 0;
}

export type MyMembership = {
  member: boolean;
  until: Date | null;
  freeDeliveryOver: string | null;
  /** What a month costs in points, or 0 while memberships are not for sale. */
  pointsPerMonth: number;
  /** The points the account may spend now, so the page says whether it is enough. */
  points: number;
};

/** The shopper's own membership, for the account page. Nothing about a non-member's history leaks: it is "not a member". */
export async function myMembership(userId: number, now = new Date()): Promise<MyMembership> {
  const db = await handle();
  const until = memberUntil(await rowsFor(db, userId), now);
  const price = await pointsPerMonth(db);
  return {
    member: until !== null,
    until,
    freeDeliveryOver: until ? await freeDeliveryOver(db) : null,
    pointsPerMonth: price,
    points: price > 0 ? await balanceFor(db as never, userId, "points", now) : 0,
  };
}

/**
 * Buy months of membership with points (4.1). Under a lock on the account's
 * row, the price and the balance are read again and the problem asked again,
 * so two presses at once cannot spend the same points twice; the points come
 * off as a `membership_bought` entry and the months are queued after any the
 * account already has, in one transaction.
 *
 * `expectPoints` is what the card said the months cost when the shopper
 * confirmed. The price is NetLet's to change at any moment, and one changed
 * between the card being drawn and the press is refused for the shopper to
 * see the new cost first, never charged at a figure nobody confirmed (an
 * order's `expectTotal`, for points). Null from an app that sends none.
 */
export async function buyMembership(userId: number, months: number, now = new Date(), expectPoints: number | null = null): Promise<{ startsAt: Date; endsAt: Date; points: number }> {
  const db = await handle();
  return db.transaction(async tx => {
    const [locked] = await tx.select({ id: users.id }).from(users).where(eq(users.id, userId)).limit(1).for("update");
    if (!locked) throw new MembershipRefused("membership.noSuchAccount");
    const price = await pointsPerMonth(tx);
    const balance = await balanceFor(tx as never, userId, "points", now);
    const problem = buyProblem({ pointsPerMonth: price, months, balance });
    /* Off sale, or a number of months nobody offers, says so first. */
    if (problem && problem !== "membership.notEnoughPoints") throw new MembershipRefused(problem);
    const cost = membershipCost(price, months);
    if (expectPoints !== null && expectPoints !== cost) throw new MembershipRefused("membership.priceMoved");
    if (problem) throw new MembershipRefused(problem);
    const window = grantWindow(await rowsFor(tx, userId), months, now);
    const [row] = await tx
      .insert(memberships)
      .values({ userId, ...window, source: "points", grantedBy: null, note: null, createdAt: now })
      .returning({ id: memberships.id, startsAt: memberships.startsAt, endsAt: memberships.endsAt });
    await tx.insert(pointEntries).values({ userId, points: -cost, reason: "membership_bought", pot: "points", createdAt: now });
    return { startsAt: row.startsAt, endsAt: row.endsAt, points: cost };
  });
}

/**
 * Grant a membership by email, for whole months, queued after whatever the
 * account already has so a second grant extends rather than overlaps. Under a
 * lock on the account's row, so two grants pressed at once queue rather than
 * both starting today.
 */
/**
 * The account a grant is for, as NetLet's people type it: an email, or a
 * Kuwaiti mobile in any spelling for an account made with a phone alone
 * (migration 0077), which has no email to find it by. A number that is not a
 * Kuwaiti mobile is read as an email and so names nobody.
 */
function accountTyped(typed: string) {
  const phone = typed.includes("@") ? null : kuwaitMobile(typed);
  return phone ? eq(users.phone, phone) : eq(users.email, typed.trim().toLowerCase());
}

export async function grantMembership(actor: Actor, input: { account?: string; email?: string; months: number; note?: string | null }, now = new Date()): Promise<{ id: number; startsAt: Date; endsAt: Date }> {
  assertCan(actor, "membership.manage");
  if (!validMonths(input.months)) throw new MembershipRefused("membership.badMonths");
  /* `email` is what an older app sends. */
  const typed = (input.account ?? input.email ?? "").trim();
  if (!typed) throw new MembershipRefused("membership.noSuchAccount");
  const db = await handle();
  return db.transaction(async tx => {
    const [user] = await tx.select({ id: users.id }).from(users).where(accountTyped(typed)).limit(1).for("update");
    if (!user) throw new MembershipRefused("membership.noSuchAccount");
    const window = grantWindow(await rowsFor(tx, user.id), input.months, now);
    const [row] = await tx
      .insert(memberships)
      .values({ userId: user.id, ...window, source: "granted", grantedBy: actor.userId, note: input.note?.trim().slice(0, MAX_GRANT_NOTE) || null, createdAt: now })
      .returning({ id: memberships.id, startsAt: memberships.startsAt, endsAt: memberships.endsAt });
    return row;
  });
}

/** End a grant now. Orders already placed keep their member price and free delivery — they were frozen. */
export async function endMembership(actor: Actor, id: number, now = new Date()): Promise<void> {
  assertCan(actor, "membership.manage");
  const db = await handle();
  const [row] = await db
    .update(memberships)
    .set({ cancelledAt: now })
    .where(and(eq(memberships.id, id), isNull(memberships.cancelledAt)))
    .returning({ id: memberships.id });
  if (!row) throw new MembershipRefused("membership.notFound");
}

export type MembershipListRow = {
  id: number;
  email: string | null;
  /** Who it is for when there is no email to say it: the account's name and number. */
  name: string | null;
  phone: string | null;
  startsAt: Date;
  endsAt: Date;
  cancelledAt: Date | null;
  source: string;
  note: string | null;
  active: boolean;
};

/**
 * Every grant, newest first, paged; `current` narrows to the ones not yet
 * over, and `query` to the accounts whose email, name or number holds every
 * word. `counts` are both views over the words, so the filter can say how
 * many each holds.
 */
export async function listMemberships(
  actor: Actor,
  request: { current?: boolean; query?: string; page?: number; pageSize?: number } = {},
  now = new Date(),
): Promise<Page<MembershipListRow> & { counts: { current: number; all: number } }> {
  assertCan(actor, "membership.manage");
  const db = await handle();
  const isCurrent = and(isNull(memberships.cancelledAt), gte(memberships.endsAt, now));
  const words = searchWords(request.query);
  /* A number typed whole, in any spelling, is that number; anything with a
     letter in it is words. */
  const typedPhone = request.query && /^[\d\s+()\-\u0660-\u0669\u06f0-\u06f9]+$/.test(request.query) ? kuwaitMobile(request.query) : null;
  const searched = words.length
    ? typedPhone
      ? eq(users.phone, typedPhone)
      : and(...words.map(word => sql`(lower(coalesce(${users.email}, '')) like ${likeContains(word)} or lower(coalesce(${users.name}, '')) like ${likeContains(word)} or coalesce(${users.phone}, '') like ${likeContains(word)})`))
    : undefined;
  const where = and(searched, request.current ? isCurrent : undefined);
  const pageSize = clampPageSize(request.pageSize ?? 25);
  const [counted] = await db
    .select({ all: sql<number>`count(*)::int`, current: sql<number>`(count(*) filter (where ${isCurrent}))::int` })
    .from(memberships)
    .innerJoin(users, eq(memberships.userId, users.id))
    .where(searched);
  const total = request.current ? counted.current : counted.all;
  const page = clampPage(request.page ?? 1, total, pageSize);
  const rows = await db
    .select({ row: memberships, email: users.email, name: users.name, phone: users.phone })
    .from(memberships)
    .innerJoin(users, eq(memberships.userId, users.id))
    .where(where)
    .orderBy(desc(memberships.createdAt), desc(memberships.id))
    .limit(pageSize)
    .offset(offsetFor(page, pageSize));
  return {
    rows: rows.map(({ row, email, name, phone }) => ({
      id: row.id,
      email,
      name,
      phone,
      startsAt: row.startsAt,
      endsAt: row.endsAt,
      cancelledAt: row.cancelledAt,
      source: row.source,
      note: row.note,
      active: row.cancelledAt === null && row.startsAt <= now && now < row.endsAt,
    })),
    total,
    page,
    pageSize,
    counts: { current: counted.current, all: counted.all },
  };
}

export async function getTerms(actor: Actor): Promise<{ freeDeliveryOver: string | null; pointsPerMonth: number }> {
  assertCan(actor, "membership.manage");
  const db = await handle();
  return { freeDeliveryOver: await freeDeliveryOver(db), pointsPerMonth: await pointsPerMonth(db) };
}

/**
 * Set what a month costs in points; 0 takes memberships off sale. On the
 * trail, being a price every shopper pays.
 */
export async function setPointsPrice(actor: Actor, value: string): Promise<{ pointsPerMonth: number }> {
  assertCan(actor, "membership.manage");
  const points = pointsPriceOf(value);
  if (points === null) throw new MembershipRefused("membership.badPrice");
  const db = await handle();
  const before = await pointsPerMonth(db);
  await db
    .insert(platformSettings)
    .values({ key: POINTS_PRICE_KEY, value: String(points), updatedBy: actor.userId, updatedAt: new Date() })
    .onConflictDoUpdate({ target: platformSettings.key, set: { value: String(points), updatedBy: actor.userId, updatedAt: new Date() } });
  await recordAudit(await auditActor(actor), {
    action: "membership.setPrice",
    subjectType: "setting",
    subjectLabel: POINTS_PRICE_KEY,
    before: { pointsPerMonth: before },
    after: { pointsPerMonth: points },
  });
  return { pointsPerMonth: points };
}

/** Set where free delivery starts; blank is every order. */
export async function setTerms(actor: Actor, input: { freeDeliveryOver: string | null }): Promise<void> {
  assertCan(actor, "membership.manage");
  if (input.freeDeliveryOver !== null && !/^\d{1,9}(\.\d{1,3})?$/.test(input.freeDeliveryOver)) throw new MembershipRefused("membership.badAmount");
  const db = await handle();
  await db
    .insert(membershipTerms)
    .values({ id: 1, freeDeliveryOver: input.freeDeliveryOver, updatedBy: actor.userId, updatedAt: new Date() })
    .onConflictDoUpdate({ target: membershipTerms.id, set: { freeDeliveryOver: input.freeDeliveryOver, updatedBy: actor.userId, updatedAt: new Date() } });
}

/**
 * What the programme is costing, this calendar month (UTC, like the finance
 * panel): how many members there are now, how many orders they placed, and
 * the delivery NetLet carried for them.
 */
export async function programmeReport(actor: Actor, now = new Date()): Promise<{ members: number; orders: number; waived: string }> {
  assertCan(actor, "membership.manage");
  const db = await handle();
  const [{ members }] = await db
    .select({ members: sql<number>`count(distinct ${memberships.userId})::int` })
    .from(memberships)
    .where(and(isNull(memberships.cancelledAt), lte(memberships.startsAt, now), gt(memberships.endsAt, now)));
  /* This month as Kuwait counts it: the first starts at 9pm UTC the night before. */
  const local = new Date(now.getTime() + KUWAIT_OFFSET_MS);
  const monthStart = new Date(Date.UTC(local.getUTCFullYear(), local.getUTCMonth(), 1) - KUWAIT_OFFSET_MS);
  const [sums] = await db
    .select({ orders: sql<number>`count(*)::int`, waived: sql<string>`coalesce(sum(${orders.deliveryWaived}), 0)::numeric(12,3)::text` })
    .from(orders)
    .where(and(eq(orders.member, true), gte(orders.placedAt, monthStart)));
  return { members, orders: sums?.orders ?? 0, waived: sums?.waived ?? "0.000" };
}
