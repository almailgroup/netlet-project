/**
 * The audit trail.
 *
 * Two rules, and both are what make it worth having:
 *
 * **It is written next to the operation, not at the router.** A router-level
 * wrapper misses any second caller added later — the same reasoning that puts
 * the permission guard in the data layer. An audit trail with a hole in it is
 * worse than none, because it is trusted.
 *
 * **It never fails the operation it records.** If writing the row throws — the
 * database is briefly unavailable, a column is missing after a bad migration —
 * the commission edit that was the point of the request still succeeds, and
 * the failure is logged instead. The alternative is an audit system that takes
 * the site down, which is how audit logging gets switched off.
 */
import { and, desc, eq, gte, inArray, or, sql } from "drizzle-orm";
import { auditLog, staffGrants, users } from "../../database/schema.js";
import { assertCan, type Actor } from "../../../Shared/inventory/permissions.js";
import { auditAreaOf, type AuditArea } from "../../../Shared/inventory/auditAreas.js";
import { likeContains, searchWords } from "../../../Shared/likePattern.js";
import { clampPage, clampPageSize, offsetFor, type Page } from "../../../Shared/pagination.js";
import { describeError } from "../core/describeError.js";
import { getDb } from "./db.js";

/*
 * The sensitive operations the requirements name, and nothing else.
 *
 * A list rather than only a union, so a test can ask that every act the trail
 * records has words on the audit page — three of them were printed as their
 * raw names ("vendor.update") because a label was never written.
 */
export const AUDIT_ACTIONS = [
  "delivery.createCompany",
  "delivery.updateCompany",
  "delivery.createDriver",
  "delivery.sendDriverReset",
  "vendor.create",
  "vendor.update",
  "vendor.setCommission",
  "vendor.setStatus",
  "vendor.addMember",
  "vendor.removeMember",
  "product.review",
  /* A submission NetLet AI and the rule's checks both found nothing in, put on
     the shelf without a person (3.3.6) — on the trail so a person can take it down. */
  "product.autoApprove",
  "product.setStatus",
  /* A product moved between the new shop and the refurbished section. */
  "product.setCondition",
  "product.priceChange",
  /* The level a shelf counts as running low at: which shelves somebody is told to refill. */
  "stock.setReorderPoint",
  "product.create",
  "product.delete",
  /* A product handed from one store to another, by an administrator. */
  "product.move",
  "user.setAdmin",
  /* Two-step sign-in cleared for somebody who lost their phone: who let them back in. */
  "user.resetTwoStep",
  "user.sendPasswordReset",
  "admin.signIn",
  /* Money assigned between two companies (3.4.2): who pays for a broken box. */
  "delivery.decideClaim",
  /* A feature switched on or off for the whole shop (2.3). */
  "platform.setFeature",
  /* An affiliate approved, suspended, or given a new rate (3.7). */
  "affiliate.update",
  /* Money sent to a seller (3.3.21): frozen, filed, downloaded, sent or cancelled. */
  "payout.prepare",
  "payout.file",
  /* The file carries every seller's account number, so reading it is recorded too. */
  "payout.download",
  "payout.record",
  "payout.cancel",
  /* A placement booked, or stopped (3.3.15): money the store commits to spend. */
  "ads.book",
  "ads.cancel",
  /* NetLet's answer on a home banner: what runs on its own front page. */
  "ads.bannerApprove",
  "ads.bannerReject",
  /* Sponsored products: a store asking, paying, withdrawing or stopping, and
     NetLet answering, confirming a transfer or saying it did not arrive. */
  "sponsor.request",
  "sponsor.approve",
  "sponsor.decline",
  "sponsor.withdraw",
  "sponsor.payEarnings",
  "sponsor.sendTransfer",
  "sponsor.confirm",
  "sponsor.notReceived",
  "sponsor.stop",
  /* A store's answer to a set another store made with its products (3.3.11):
     the moment it agrees to give up a share of its own price, or says no. */
  "bundle.agree",
  "bundle.decline",
  /* What a month of membership costs in points (4.1): a price every shopper pays. */
  "membership.setPrice",
  /* A guide published, taken down or deleted (3.5.3): NetLet speaking in public. */
  "guide.setStatus",
  "guide.delete",
  /* An occasion published, taken down, switched off or deleted: what NetLet's
     own front page says is in season. */
  "occasion.setStatus",
  "occasion.delete",
  /* A person's hand on a return (3.6.3): a request no rule could decide, the
     item received and what became of it, the cash handed back. The decisions
     a rule makes the moment a shopper asks are the rule's, and are not here. */
  "return.decide",
  "return.receive",
  "return.refundPaid",
  /* An administrator's confirmation of an outcome a rule could not reach
     (3.5.2): only then is the shopper told. */
  "return.confirm",
  /* A number an administrator sets without a deploy — a referral rate (3.1.15). */
  "platform.setSetting",
  /* A store offering a product to affiliates at a rate it funds, or withdrawing it (3.7.1). */
  "product.setAffiliate",
  /* A commission proposal made, and NetLet's answer to it (3.3.2). */
  "commission.propose",
  "commission.decide",
  /* One capability granted to an account, or taken back, by an administrator (3.3.9). */
  "user.grant",
  "user.revokeGrant",
  /* A warning issued to a store, or withdrawn (3.3.18): the third standing one suspends it. */
  "vendor.warn",
  "vendor.withdrawWarning",
  /* A shopper's own change to their order before a driver collected it — an
     item cancelled, a quantity lowered, the address moved — with what the
     driver collects before and after. The order keeps no history of its own. */
  "order.shopperChange",
  "order.shopperAddress",
  /* A device asking for an administrator's rights, and the owner's answer
     (`Shared/auth/adminDevice.ts`): who may use the admin panel, and from where. */
  "device.request",
  "device.approve",
  /* What blocking was recorded as before removing and blocking were two acts. */
  "device.deny",
  "device.revoke",
  "device.rename",
  /* Blocked (it can never ask again), removed from the list (it may ask
     again), declined while it waited, unblocked, and every other authorised
     device removed at once. */
  "device.block",
  "device.remove",
  "device.decline",
  "device.unblock",
  "device.removeOthers",
  /* The recent sign-ins hidden from the Devices page (the trail keeps them). */
  "device.clearSignIns",
  /* A subcategory's picture kept or taken off the shop's Categories page. */
  "subcategory.setPicture",
  "homeBanner.set",
  /* A paper added to a store's documents, or taken out of them — by NetLet or
     by the store's owner (`Shared/inventory/storeDocuments.ts`). */
  "vendor.document.add",
  "vendor.document.remove",
  /* The ways a store's shoppers may pay, chosen by its owner, a manager or
     NetLet (`Shared/commerce/storePayments.ts`). */
  "vendor.setPayments",
  /* A PDF put under a product, taken off it, or NetLet's answer to one
     waiting for a look (`Shared/inventory/productCatalogues.ts`). */
  "product.catalogue.add",
  "product.catalogue.remove",
  "product.catalogue.decide",
  /* A product marked taxed or not taxed by NetLet, or put back on the shop's
     default (`Shared/commerce/tax.ts`). The switch and the rate are
     `platform.setFeature` and `platform.setSetting`. */
  "product.setTax",
  /* NetLet's team (`Shared/inventory/team.ts`): somebody put on it with a
     role, given another, or taken off; and a role made, changed or deleted —
     who may open which part of the admin panel. */
  "team.add",
  "team.setRole",
  "team.remove",
  "team.role.create",
  "team.role.update",
  "team.role.delete",
  /* Two-step sign-in made required or optional for the team, and a member's
     name, email or password changed by a full administrator. */
  "team.setTwoStep",
  "team.editMember",
  /* Money sent back through the payment gateway (0099): who asked for it and
     how much, a refused one tried again, and one a person marked after
     reading the gateway's own page. */
  "payment.refund",
  "payment.refundRetry",
  "payment.refundMark",
] as const;

export type AuditAction = (typeof AUDIT_ACTIONS)[number];

export type AuditActor = {
  id?: number | null;
  email?: string | null;
  /** `admin`, `owner`, `manager`, `staff` — what they were at the time. */
  role?: string | null;
};

export type AuditRecord = {
  action: AuditAction;
  subjectType: "vendor" | "product" | "user" | "session" | "variant" | "claim" | "feature" | "setting" | "affiliate" | "payout" | "payoutFile" | "placement" | "guide" | "occasion" | "return" | "proposal" | "order" | "device" | "teamRole" | "bundle" | "courier" | "payment";
  subjectId?: number | null;
  subjectLabel?: string | null;
  vendorId?: number | null;
  before?: Record<string, unknown> | null;
  after?: Record<string, unknown> | null;
};

/**
 * The acts that carry the authorisation chain as well as the actor.
 *
 * Deliberately a short list rather than every row. These are the acts no
 * vendor rank can reach at any level — the ones where "and who let them?" is
 * the real question, which is exactly how requirement 3.3.9 words it about
 * commission. Resolving the chain costs one extra query, and spending it on a
 * stock adjustment would be paying for an answer nobody asks.
 */
export const CHAIN_ACTIONS: ReadonlySet<AuditAction> = new Set([
  "vendor.setCommission",
  "user.setAdmin",
  "user.resetTwoStep",
  "vendor.setStatus",
  /* Admin-only and money, like commission: who authorised the decider matters. */
  "delivery.decideClaim",
  /* Admin-only, and it changes what every store and shopper can do. */
  "platform.setFeature",
  /* Who NetLet pays, and how much: the commission question again. */
  "affiliate.update",
  "payout.prepare",
  "payout.record",
  "payout.cancel",
  /* What a referral pays, and NetLet's answer on a commission: money again. */
  "platform.setSetting",
  "commission.decide",
  /* Who gave whom a capability, which is the chain 3.3.9 asks for by name. */
  "user.grant",
  "user.revokeGrant",
  /* Who reaches which part of the admin panel, and who let them. */
  "team.add",
  "team.setRole",
  "team.remove",
  "team.role.create",
  "team.role.update",
  "team.role.delete",
  "team.setTwoStep",
  "team.editMember",
  /* A warning counts towards suspension, so who was allowed to issue it matters. */
  "vendor.warn",
  "vendor.withdrawWarning",
  "return.confirm",
  "payment.refundRetry",
  "payment.refundMark",
]);

/** The grantable capability each act is done under, for the chain of a granted employee. */
const GRANT_FOR: Partial<Record<AuditAction, string>> = {
  "vendor.setCommission": "vendor.setCommission",
  "commission.decide": "vendor.setCommission",
};

/**
 * Who made this actor an administrator.
 *
 * Read out of the trail's own `user.setAdmin` rows rather than from a second
 * table: the grant was already recorded, and a parallel record of the same
 * fact is one that eventually disagrees. The most recent grant wins, because
 * an administrator revoked and restored was authorised by whoever restored
 * them.
 *
 * Returns null rather than guessing. The first administrator of an
 * installation was made one by whoever ran the bootstrap, and there is no row
 * to point at — inventing "system" there would be asserting something the
 * trail does not know.
 */
async function authorisedBy(
  db: NonNullable<Awaited<ReturnType<typeof getDb>>>,
  actor: AuditActor,
  action: AuditAction,
): Promise<{ id: number | null; email: string | null }> {
  const actorId = actor.id;
  if (!actorId) return { id: null, email: null };
  /* Somebody who is not an administrator did this under a grant (3.3.9): the
     chain is the administrator who granted that one capability — "which admin
     granted that employee this specific permission". */
  const capability = GRANT_FOR[action];
  if (capability && actor.role !== "admin") {
    const [held] = await db
      .select({ id: staffGrants.grantedBy, email: users.email })
      .from(staffGrants)
      .leftJoin(users, eq(users.id, staffGrants.grantedBy))
      .where(and(eq(staffGrants.userId, actorId), eq(staffGrants.capability, capability)))
      .limit(1);
    if (held) return { id: held.id ?? null, email: held.email ?? null };
  }
  const [grant] = await db
    .select({ id: auditLog.actorId, email: auditLog.actorEmail })
    .from(auditLog)
    .where(
      and(
        /* Made an administrator, put on NetLet's team, or given the role they
           hold now: whichever came last is who let them do this. */
        inArray(auditLog.action, ["user.setAdmin", "team.add", "team.setRole"]),
        eq(auditLog.subjectId, actorId),
        /* The grant, not the revocation: `user.setAdmin` records both, and a
           demotion followed by a promotion would otherwise name whoever took
           the rights away as the person who conferred them. */
        sql`${auditLog.after} ->> 'role' = 'admin'`,
      ),
    )
    .orderBy(desc(auditLog.createdAt), desc(auditLog.id))
    .limit(1);
  return { id: grant?.id ?? null, email: grant?.email ?? null };
}

export async function recordAudit(actor: AuditActor, record: AuditRecord): Promise<void> {
  try {
    const db = await getDb();
    if (!db) return;
    const chain = CHAIN_ACTIONS.has(record.action)
      ? await authorisedBy(db, actor, record.action)
      : { id: null, email: null };
    await db.insert(auditLog).values({
      action: record.action,
      subjectType: record.subjectType,
      subjectId: record.subjectId ?? null,
      subjectLabel: record.subjectLabel ?? null,
      actorId: actor.id ?? null,
      actorEmail: actor.email ?? null,
      actorRole: actor.role ?? null,
      authorisedById: chain.id,
      authorisedByEmail: chain.email,
      vendorId: record.vendorId ?? null,
      before: record.before ?? null,
      after: record.after ?? null,
    });
  } catch (error) {
    // Deliberately swallowed — see the note at the top of the file.
    console.error(`[audit] failed to record ${record.action}: ${describeError(error)}`);
  }
}

/**
 * Reading it back.
 *
 * Admin-only, enforced by the caller's `audit.view` guard. Newest first,
 * because the question is almost always "what just happened".
 */
export async function listAudit(options: {
  action?: AuditAction;
  subjectType?: string;
  vendorId?: number;
  since?: Date;
  limit?: number;
} = {}) {
  const db = await getDb();
  if (!db) return [];
  return db
    .select()
    .from(auditLog)
    .where(
      and(
        options.action ? eq(auditLog.action, options.action) : undefined,
        options.subjectType ? eq(auditLog.subjectType, options.subjectType) : undefined,
        options.vendorId ? eq(auditLog.vendorId, options.vendorId) : undefined,
        options.since ? gte(auditLog.createdAt, options.since) : undefined,
      ),
    )
    /*
     * Ends on the id, which is unique. `createdAt` alone ties — several rows
     * written inside one request share a microsecond — and Postgres orders
     * ties freely between two queries, so "the most recent entry" was a coin
     * toss and the page could show the same act twice in a different order on
     * a refresh. The same rule every paged admin list already follows; this
     * one was missed because it is capped rather than paged.
     */
    .orderBy(desc(auditLog.createdAt), desc(auditLog.id))
    .limit(options.limit ?? 100);
}

/**
 * The trail a page at a time, narrowed by area, store and words.
 *
 * `listAudit` is the newest hundred, which the page showed without saying so:
 * on a busy shop a hundred rows is the last afternoon, and "who changed this
 * store's commission last month" was simply not on it. This is the trail as
 * every other admin list is — counted, paged and ended on the id — with the
 * three ways to find one act: what kind of act (`auditAreaOf`, the rule the
 * page offers), which store, and words in who did it or what it was done to.
 */
export async function listAuditPage(options: {
  area?: AuditArea;
  vendorId?: number;
  query?: string;
  page?: number;
  pageSize?: number;
} = {}): Promise<Page<typeof auditLog.$inferSelect>> {
  const db = await getDb();
  const pageSize = clampPageSize(options.pageSize);
  if (!db) return { rows: [], total: 0, page: 1, pageSize };

  /* The area as the acts that make it, named exactly: a constant list, so
     nothing typed reaches the filter. */
  const acts = options.area ? AUDIT_ACTIONS.filter(action => auditAreaOf(action) === options.area) : null;
  const words = searchWords(options.query);
  const where = and(
    acts ? inArray(auditLog.action, acts) : undefined,
    options.vendorId ? eq(auditLog.vendorId, options.vendorId) : undefined,
    ...words.map(word => sql`(lower(coalesce(${auditLog.actorEmail}, '')) like ${likeContains(word)} or lower(coalesce(${auditLog.subjectLabel}, '')) like ${likeContains(word)})`),
  );

  const [counted] = await db.select({ n: sql<number>`count(*)::int` }).from(auditLog).where(where);
  const total = counted?.n ?? 0;
  const page = clampPage(options.page ?? 1, total, pageSize);
  const rows = await db
    .select()
    .from(auditLog)
    .where(where)
    .orderBy(desc(auditLog.createdAt), desc(auditLog.id))
    .limit(pageSize)
    .offset(offsetFor(page, pageSize));
  return { rows, total, page, pageSize };
}

/**
 * The ranks that are a seller rather than NetLet.
 *
 * A list rather than "not admin", because a null role — a row written before
 * the column existed, or by something with no actor at all — is not evidence
 * that a seller did it, and counting it as one would put NetLet's own
 * automatic acts in a report about vendors.
 */
const SELLER_ROLES = ["owner", "manager", "staff"] as const;

/** The acts a seller performs on their own catalogue and store, which an admin watches. */
const SELLER_ACTIONS: AuditAction[] = [
  "product.create",
  "product.delete",
  "product.priceChange",
  "product.setStatus",
  "product.setCondition",
  "product.setAffiliate",
  "commission.propose",
  /* A store's owner adding a paper to the store's documents, or removing one:
     how NetLet hears that a licence was renewed without anybody writing in. */
  "vendor.document.add",
  "vendor.document.remove",
  /* A store choosing how its shoppers may pay. */
  "vendor.setPayments",
  /* A store putting a catalogue under one of its products, or taking one off. */
  "product.catalogue.add",
  "product.catalogue.remove",
  /* A store asking to sponsor a product, paying for it, or taking it back. */
  "sponsor.request",
  "sponsor.payEarnings",
  "sponsor.sendTransfer",
  "sponsor.withdraw",
  "sponsor.stop",
  "bundle.agree",
  "bundle.decline",
];

/**
 * What sellers changed, and how much of it is new to this administrator.
 *
 * Requirement 3.3.8 asks for a vendor's product changes to be *visible to an
 * admin*. They were already logged, which is not the same thing: a trail
 * nobody opens is a filing cabinet, and the requirement is about being told.
 *
 * `since` is the administrator's own last read rather than a fixed window, so
 * the count answers "what have I not seen" instead of "what happened this
 * week" — the second is a number that never reaches zero and therefore never
 * means anything.
 */
export async function sellerChanges(options: { since?: Date | null; vendorId?: number; limit?: number } = {}) {
  const db = await getDb();
  if (!db) return { rows: [], unseen: 0 };

  /* A listing NetLet AI put on the shelf is a seller's change no person has
     looked at, so it is counted with theirs: "an administrator can take it
     down" needs an administrator to be told it went up. */
  const scope = and(
    or(
      and(inArray(auditLog.actorRole, [...SELLER_ROLES]), inArray(auditLog.action, SELLER_ACTIONS)),
      eq(auditLog.action, "product.autoApprove"),
    ),
    options.vendorId ? eq(auditLog.vendorId, options.vendorId) : undefined,
  );

  /* The page and its count are asked together. */
  const [rows, [counted]] = await Promise.all([
    db
      .select()
      .from(auditLog)
      .where(scope)
      // Ends on the id for the reason `listAudit` does: `createdAt` ties.
      .orderBy(desc(auditLog.createdAt), desc(auditLog.id))
      .limit(options.limit ?? 100),
    /* Counted in SQL rather than over the page just fetched: a count taken from
       100 loaded rows silently stops at 100 and reports a shop that has been
       busy as one that has been quiet. */
    db
      .select({ n: sql<number>`count(*)::int` })
      .from(auditLog)
      .where(options.since ? and(scope, gte(auditLog.createdAt, options.since)) : scope),
  ]);

  return { rows, unseen: counted?.n ?? 0 };
}

/**
 * The seller changes waiting for this administrator, and how many are new.
 *
 * Guarded here rather than in the router alone, next to the query it protects
 * — the rule the whole data layer follows. `audit.view`, because this is
 * every seller's activity and a vendor reading it would be reading their
 * competitors'.
 */
export async function sellerChangesForAdmin(actor: Actor, limit = 100) {
  assertCan(actor, "audit.view");
  const db = await getDb();
  if (!db) return { rows: [], unseen: 0, seenAt: null };

  const [me] = await db
    .select({ seenAt: users.auditSeenAt })
    .from(users)
    .where(eq(users.id, actor.userId))
    .limit(1);

  const { rows, unseen } = await sellerChanges({ since: me?.seenAt ?? null, limit });
  return { rows, unseen, seenAt: me?.seenAt ?? null };
}

/**
 * Mark the trail read, up to now.
 *
 * Called when an administrator actually opens the page rather than when the
 * count is fetched: a badge that clears itself because a tile rendered
 * somewhere else is a badge that hides work.
 */
export async function markAuditSeen(actor: Actor): Promise<void> {
  assertCan(actor, "audit.view");
  const db = await getDb();
  if (!db) return;
  await db.update(users).set({ auditSeenAt: new Date() }).where(eq(users.id, actor.userId));
}
