/**
 * A delivery company's details, and the logins NetLet makes for its drivers.
 *
 * On the owner's word, of `/admin/couriers`: "expand the options available for
 * creating a delivery company … from there you should be able to create a new
 * delivery account. And then you give it to the delivery person for them to
 * sign into it." So a company now carries who NetLet deals with, its office,
 * its papers, where and when it works, what it drives, whether it takes cash
 * and how much, and where NetLet would pay it (migration 0097,
 * `Shared/inventory/courierProfile.ts` the rule); and its page makes a
 * driver's login in one step, as a store's page makes a member's.
 *
 * **Closed, not broken, until 0097 is pasted.** Drizzle names every column it
 * knows, so an insert written against the new table, deployed first, would
 * fail every new company. Until a read finds the columns the company list
 * answers `ready: false` with the old fields, a new company is written
 * through `couriersBefore0097`, and saving details is refused
 * (`courier.detailsUnavailable`). Once found, they are there for good.
 *
 * Every act here is `delivery.assign` — which companies carry NetLet's parcels
 * and who acts for them is the delivery desk's arrangement — and is on the
 * audit trail, since a login that reaches a NetLet interface is NetLet
 * handing out access.
 */
import { and, asc, eq, sql } from "drizzle-orm";
import { pgTable, serial, timestamp, varchar } from "drizzle-orm/pg-core";
import { courierMembers, couriers, users } from "../../database/schema.js";
import { assertCan, type Actor } from "../../../Shared/inventory/permissions.js";
import { courierColumns, courierProblems, type CourierDraft } from "../../../Shared/inventory/courierProfile.js";
import { createAccount } from "../core/accounts.js";
import { canSendReset, sendReset } from "../core/passwordStore.js";
import { recordAudit } from "./audit.js";
import { getDb } from "./db.js";
import { DispatchError } from "./dispatch.js";
import { auditActor } from "./inventory.js";

type Db = NonNullable<Awaited<ReturnType<typeof getDb>>>;

async function handle(): Promise<Db> {
  const db = await getDb();
  if (!db) throw new Error("Database is not configured");
  return db;
}

/** How long a "not yet" stands before the database is asked again. */
const ASK_AGAIN_MS = 60_000;
let pasted = false;
let askedAt = -Infinity;

/** Whether migration 0097's columns are on `couriers`. */
export async function courierDetailsReady(db: Pick<Db, "execute">): Promise<boolean> {
  if (pasted) return true;
  if (Date.now() - askedAt < ASK_AGAIN_MS) return false;
  askedAt = Date.now();
  try {
    const result = (await db.execute(sql`
      select count(*)::int as found from information_schema.columns
      where table_schema = current_schema() and table_name = 'couriers' and column_name = 'collects_cash'`)) as unknown;
    const rows = (Array.isArray(result) ? result : (result as { rows?: unknown[] }).rows ?? []) as { found?: number | string }[];
    pasted = Number(rows[0]?.found ?? 0) === 1;
  } catch {
    pasted = false;
  }
  return pasted;
}

/** For a test that takes the columns away and puts them back. */
export function forgetCourierDetails() {
  pasted = false;
  askedAt = -Infinity;
}

/* The table as it was before 0097, for a new company until it is pasted. */
const couriersBefore0097 = pgTable("couriers", {
  id: serial("id").primaryKey(),
  name: varchar("name", { length: 160 }).notNull(),
  nameAr: varchar("name_ar", { length: 160 }),
  contactPhone: varchar("contact_phone", { length: 40 }),
  contactEmail: varchar("contact_email", { length: 320 }),
  status: varchar("status", { length: 20 }).notNull().default("active"),
  createdAt: timestamp("created_at", { withTimezone: true }).notNull().defaultNow(),
  updatedAt: timestamp("updated_at", { withTimezone: true }).notNull().defaultNow(),
});

const BASIC = {
  id: couriers.id,
  name: couriers.name,
  nameAr: couriers.nameAr,
  contactPhone: couriers.contactPhone,
  contactEmail: couriers.contactEmail,
  status: couriers.status,
} as const;

const DETAILS = {
  ...BASIC,
  contactName: couriers.contactName,
  addressLine: couriers.addressLine,
  governorate: couriers.governorate,
  commercialRegistration: couriers.commercialRegistration,
  tradeLicence: couriers.tradeLicence,
  licenceExpiresOn: couriers.licenceExpiresOn,
  areas: couriers.areas,
  vehicles: couriers.vehicles,
  workDays: couriers.workDays,
  worksFrom: couriers.worksFrom,
  worksUntil: couriers.worksUntil,
  collectsCash: couriers.collectsCash,
  cashLimit: couriers.cashLimit,
  payoutIban: couriers.payoutIban,
  payoutAccountName: couriers.payoutAccountName,
  notes: couriers.notes,
} as const;

export type CourierDetailsRow = {
  id: number;
  name: string;
  nameAr: string | null;
  contactPhone: string | null;
  contactEmail: string | null;
  status: string;
  contactName: string | null;
  addressLine: string | null;
  governorate: string | null;
  commercialRegistration: string | null;
  tradeLicence: string | null;
  licenceExpiresOn: string | null;
  areas: string[] | null;
  vehicles: string[] | null;
  workDays: string[] | null;
  worksFrom: string | null;
  worksUntil: string | null;
  collectsCash: boolean;
  cashLimit: string | null;
  payoutIban: string | null;
  payoutAccountName: string | null;
  notes: string | null;
  drivers: number;
};

/** What a company is before 0097: its old fields, and nothing recorded since. */
const NOTHING_MORE = {
  contactName: null,
  addressLine: null,
  governorate: null,
  commercialRegistration: null,
  tradeLicence: null,
  licenceExpiresOn: null,
  areas: null,
  vehicles: null,
  workDays: null,
  worksFrom: null,
  worksUntil: null,
  collectsCash: true,
  cashLimit: null,
  payoutIban: null,
  payoutAccountName: null,
  notes: null,
} as const;

/**
 * Every company with all it carries, and how many logins it has. The delivery
 * desk's alone: NetLet's notes and the payout account are never the
 * company's to read, so a company's own people keep `dispatch.couriers.list`.
 */
export async function listCourierDetails(actor: Actor): Promise<{ ready: boolean; companies: CourierDetailsRow[] }> {
  assertCan(actor, "delivery.assign");
  const db = await handle();
  const ready = await courierDetailsReady(db);
  const drivers = sql<number>`(select count(*)::int from ${courierMembers} where ${courierMembers.courierId} = ${couriers.id})`;
  if (!ready) {
    const rows = await db.select({ ...BASIC, drivers }).from(couriers).orderBy(asc(couriers.name), asc(couriers.id));
    return { ready, companies: rows.map(row => ({ ...row, ...NOTHING_MORE, drivers: Number(row.drivers) })) };
  }
  const rows = await db.select({ ...DETAILS, drivers }).from(couriers).orderBy(asc(couriers.name), asc(couriers.id));
  return { ready, companies: rows.map(row => ({ ...row, drivers: Number(row.drivers) })) };
}

/** A draft that would be refused, by the rule the form asks first. */
function refuseProblems(draft: CourierDraft) {
  if (Object.keys(courierProblems(draft)).length > 0) throw new DispatchError("error.invalidInput");
}

/** Whether the draft records anything 0097 is needed for. */
function hasDetails(draft: CourierDraft): boolean {
  const columns = courierColumns(draft);
  return Boolean(
    columns.contactName || columns.addressLine || columns.governorate || columns.commercialRegistration ||
    columns.tradeLicence || columns.licenceExpiresOn || columns.areas || columns.vehicles || columns.workDays ||
    columns.worksFrom || columns.worksUntil || !columns.collectsCash || columns.cashLimit || columns.payoutIban ||
    columns.payoutAccountName || columns.notes,
  );
}

export async function createCourierWithDetails(actor: Actor, draft: CourierDraft): Promise<{ id: number; name: string }> {
  assertCan(actor, "delivery.assign");
  refuseProblems(draft);
  const db = await handle();
  const ready = await courierDetailsReady(db);
  const columns = courierColumns(draft);
  let row: { id: number; name: string } | undefined;
  if (ready) {
    [row] = await db.insert(couriers).values(columns).returning({ id: couriers.id, name: couriers.name });
  } else {
    if (hasDetails(draft)) throw new DispatchError("courier.detailsUnavailable");
    [row] = await db
      .insert(couriersBefore0097)
      .values({ name: columns.name, nameAr: columns.nameAr, contactPhone: columns.contactPhone, contactEmail: columns.contactEmail })
      .returning({ id: couriersBefore0097.id, name: couriersBefore0097.name });
  }
  if (!row) throw new Error("The company was not written");
  await recordAudit(await auditActor(actor), {
    action: "delivery.createCompany",
    subjectType: "courier",
    subjectId: row.id,
    subjectLabel: row.name,
    before: null,
    after: auditable(columns),
  });
  return row;
}

/** Saves the whole form over the company, and records what changed. */
export async function updateCourier(actor: Actor, courierId: number, draft: CourierDraft): Promise<void> {
  assertCan(actor, "delivery.assign");
  refuseProblems(draft);
  const db = await handle();
  if (!(await courierDetailsReady(db))) throw new DispatchError("courier.detailsUnavailable");
  const [before] = await db.select(DETAILS).from(couriers).where(eq(couriers.id, courierId)).limit(1);
  if (!before) throw new DispatchError("dispatch.unknownCourier");
  const columns = courierColumns(draft);
  await db.update(couriers).set(columns).where(eq(couriers.id, courierId));
  const was = auditable({ ...before, cashLimit: before.cashLimit === null ? null : String(Number(before.cashLimit)), worksFrom: before.worksFrom?.slice(0, 5) ?? null, worksUntil: before.worksUntil?.slice(0, 5) ?? null });
  const now = auditable(columns);
  const changed = Object.keys(now).filter(key => JSON.stringify(was[key]) !== JSON.stringify(now[key]));
  if (changed.length === 0) return;
  await recordAudit(await auditActor(actor), {
    action: "delivery.updateCompany",
    subjectType: "courier",
    subjectId: courierId,
    subjectLabel: columns.name,
    before: Object.fromEntries(changed.map(key => [key, was[key]])),
    after: Object.fromEntries(changed.map(key => [key, now[key]])),
  });
}

/**
 * What the trail keeps of a company: everything but the IBAN's digits, which
 * the trail is read by more people than the payout account is.
 */
function auditable(columns: Record<string, unknown>): Record<string, unknown> {
  const { id: _id, status: _status, drivers: _drivers, payoutIban, ...rest } = columns as Record<string, unknown> & { payoutIban?: string | null };
  return { ...rest, payoutIban: payoutIban ? `${String(payoutIban).slice(0, 4)}••••${String(payoutIban).slice(-4)}` : null };
}

/**
 * Makes a driver's login and puts it on the company, in one step (on the
 * owner's word: "create a new delivery account … you give it to the delivery
 * person for them to sign into it").
 *
 * The password is the one typed on the page, held to the shop's own floor by
 * the procedure's schema, and NetLet keeps none of it: the page shows it once,
 * for handing over, from what was typed. An address that already has an
 * account is refused before anything is made, so a refusal never leaves an
 * account belonging to no company.
 */
export async function addDriverWithNewAccount(
  actor: Actor,
  courierId: number,
  input: { name: string; email: string; password: string },
): Promise<{ userId: number; email: string }> {
  assertCan(actor, "delivery.assign");
  const db = await handle();
  const [company] = await db.select({ id: couriers.id, name: couriers.name }).from(couriers).where(eq(couriers.id, courierId)).limit(1);
  if (!company) throw new DispatchError("dispatch.unknownCourier");

  const email = input.email.trim().toLowerCase();
  const [taken] = await db.select({ id: users.id }).from(users).where(eq(users.email, email)).limit(1);
  if (taken) throw new DispatchError("admin.emailTaken");

  let account: Awaited<ReturnType<typeof createAccount>>;
  try {
    account = await createAccount({ email, password: input.password, name: input.name.trim() || null });
  } catch (error) {
    if (error instanceof Error && error.message === "EMAIL_TAKEN") throw new DispatchError("admin.emailTaken");
    throw error;
  }
  await db.insert(courierMembers).values({ courierId, userId: account.id }).onConflictDoNothing();

  await recordAudit(await auditActor(actor), {
    action: "delivery.createDriver",
    subjectType: "user",
    subjectId: account.id,
    subjectLabel: account.email,
    before: null,
    after: { courierId, company: company.name, createdAccount: true },
  });
  return { userId: account.id, email };
}

/**
 * Sends one of a company's drivers a link to choose a new password. It says
 * whether it went, unlike the shop's reset, because it is asked about a login
 * already on the screen in front of the person pressing.
 */
export async function sendDriverReset(actor: Actor, courierId: number, userId: number, locale: "en" | "ar"): Promise<{ sent: boolean; email: string }> {
  assertCan(actor, "delivery.assign");
  const db = await handle();
  const [member] = await db
    .select({ email: users.email })
    .from(courierMembers)
    .innerJoin(users, eq(users.id, courierMembers.userId))
    .where(and(eq(courierMembers.courierId, courierId), eq(courierMembers.userId, userId)))
    .limit(1);
  if (!member) throw new DispatchError("admin.noSuchAccount");
  if (!member.email) throw new DispatchError("admin.noEmailToReset");
  await sendReset(member.email, locale);
  await recordAudit(await auditActor(actor), {
    action: "delivery.sendDriverReset",
    subjectType: "user",
    subjectId: userId,
    subjectLabel: member.email,
    before: null,
    after: { courierId },
  });
  /* Whether a mail could go at all: with no auth service there is none, and
     "sent" then would leave somebody waiting for nothing. */
  return { sent: canSendReset(), email: member.email };
}
