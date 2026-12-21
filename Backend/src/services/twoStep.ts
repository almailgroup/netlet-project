/**
 * Two-step sign-in's database half (migration 0098; the rules are
 * `Shared/auth/twoStep.ts`, the arithmetic `core/totp.ts`).
 *
 * An account sets it up in two moves: `beginTwoStep` makes a key the account's
 * authenticator app is shown, unconfirmed, and `confirmTwoStep` turns it on
 * when the first code the app shows comes back — so a QR code scanned wrongly
 * never locks anybody out. From then on every sign-in but the phone's own Face
 * ID or fingerprint asks for a code (`routes/auth.ts`'s `startSession`).
 *
 * **Required for administrators, NetLet's team and a store's owners and
 * managers, on the owner's word.** Until such an account has set it up, its
 * requests carry none of those rights (`twoStepGate`, read by
 * `authenticateRequest`): the portal asks for it before anything else.
 * `TWO_STEP=off` in Vercel lifts the requirement for the day an owner is
 * locked out of their own phone. **A full administrator may make it optional
 * for the team** (`setTeamTwoStepOptional`, the NetLet team page): a member
 * holding a role and an employee with a grant are then not held, while a full
 * administrator, the owner and a store's owners and managers still are.
 *
 * **Closed, not broken, until 0098 is pasted**: with no table nobody is held
 * and no sign-in asks for a code.
 */
import { and, eq, isNotNull, isNull, lt, or, sql } from "drizzle-orm";
import { platformSettings, staffGrants, teamMembers, twoFactor, users, vendorMembers } from "../../database/schema.js";
import { otpauthUri, readCode, readRecoveryCode, twoStepRequired } from "../../../Shared/auth/twoStep.js";
import { isOwnerEmail } from "../core/owner.js";
import { hashRecoveryCode, matchingStep, newRecoveryCodes, newSecret, openSecret, sealSecret } from "../core/totp.js";
import { getDb } from "./db.js";
import { teamReady } from "./teamSeats.js";

type Db = NonNullable<Awaited<ReturnType<typeof getDb>>>;

const ASK_AGAIN_MS = 60_000;
let present = false;
let checkedAt = 0;

/** Has 0098 been pasted? */
export async function twoStepReady(db?: Db): Promise<boolean> {
  if (present) return true;
  if (checkedAt !== 0 && Date.now() - checkedAt < ASK_AGAIN_MS) return false;
  const handle = db ?? (await getDb());
  if (!handle) return false;
  try {
    const result = await handle.execute<{ ready: boolean }>(sql`select to_regclass('public.two_factor') is not null as ready`);
    const rows = Array.isArray(result) ? result : (result as { rows: { ready: boolean }[] }).rows;
    present = Boolean(rows[0]?.ready);
  } catch {
    present = false;
  }
  checkedAt = Date.now();
  return present;
}

export function forgetTwoStepReadiness(): void {
  present = false;
  checkedAt = 0;
  gateMemory.clear();
}

/** Whether the requirement is lifted for the whole shop (`TWO_STEP=off`). */
export function twoStepRuleOff(): boolean {
  return (process.env.TWO_STEP ?? "").trim().toLowerCase() === "off";
}

export class TwoStepError extends Error {}

/** Where the team's switch is kept: one row of the settings table, outside the switchboard's list (no migration). */
export const TEAM_TWO_STEP_KEY = "twoStep:team";
const TEAM_OPTIONAL = "optional";

/** Whether a full administrator made two-step sign-in optional for NetLet's team. No row is required. */
export async function teamTwoStepOptional(db?: Db): Promise<boolean> {
  const handle = db ?? (await getDb());
  if (!handle) return false;
  const [row] = await handle.select({ value: platformSettings.value }).from(platformSettings).where(eq(platformSettings.key, TEAM_TWO_STEP_KEY)).limit(1);
  return row?.value === TEAM_OPTIONAL;
}

/** Writes the team's switch, and forgets every account's gate on this instance so the change holds at once here. */
export async function setTeamTwoStepOptional(optional: boolean, by: number): Promise<void> {
  const db = await getDb();
  if (!db) throw new Error("Database is not configured");
  if (optional) {
    await db
      .insert(platformSettings)
      .values({ key: TEAM_TWO_STEP_KEY, value: TEAM_OPTIONAL, updatedBy: by })
      .onConflictDoUpdate({ target: platformSettings.key, set: { value: TEAM_OPTIONAL, updatedBy: by, updatedAt: new Date() } });
  } else {
    await db.delete(platformSettings).where(eq(platformSettings.key, TEAM_TWO_STEP_KEY));
  }
  forgetGate();
}

export type TwoStepFacts = { ready: boolean; enrolled: boolean; required: boolean; backupLeft: number; pending: boolean };

/** Whether an account holds a seat on the team (before 0090 nobody does). */
function seatedSql(userId: number, ready: boolean) {
  return ready ? sql`exists(select 1 from ${teamMembers} where ${teamMembers.userId} = ${userId})` : sql`false`;
}

/** Where an account stands. `admin` is the account's own role, read before any device held it back. */
export async function twoStepFacts(userId: number, admin: boolean): Promise<TwoStepFacts> {
  const db = await getDb();
  if (!db || !(await twoStepReady(db))) return { ready: false, enrolled: false, required: false, backupLeft: 0, pending: false };
  const [row] = await db.select().from(twoFactor).where(eq(twoFactor.userId, userId)).limit(1);
  const ranks = admin ? [] : (await db.select({ role: vendorMembers.role }).from(vendorMembers).where(eq(vendorMembers.userId, userId))).map(member => member.role);
  const team = await teamFacts(db, userId);
  return {
    ready: true,
    enrolled: Boolean(row?.confirmedAt),
    required: !twoStepRuleOff() && twoStepRequired({ admin, storeRanks: ranks, ...team }),
    backupLeft: row?.confirmedAt ? row.recoveryCodes.length : 0,
    pending: Boolean(row && !row.confirmedAt),
  };
}

type TeamFacts = { seated: boolean; granted: boolean; owner: boolean; teamOptional: boolean };

async function teamFacts(db: Db, userId: number): Promise<TeamFacts> {
  const result = await db.execute<{ seated: boolean; granted: boolean; email: string | null; team_optional: boolean }>(sql`
    select
      ${seatedSql(userId, await teamReady(db))} as seated,
      exists(select 1 from ${staffGrants} where ${staffGrants.userId} = ${userId}) as granted,
      (select ${users.email} from ${users} where ${users.id} = ${userId}) as email,
      exists(select 1 from ${platformSettings} where ${platformSettings.key} = ${TEAM_TWO_STEP_KEY} and ${platformSettings.value} = ${TEAM_OPTIONAL}) as team_optional
  `);
  const rows = Array.isArray(result) ? result : (result as { rows: { seated: boolean; granted: boolean; email: string | null; team_optional: boolean }[] }).rows;
  const row = rows[0];
  return {
    seated: Boolean(row?.seated),
    granted: Boolean(row?.granted),
    owner: isOwnerEmail(row?.email ?? null),
    teamOptional: Boolean(row?.team_optional),
  };
}

/**
 * What a request's account may carry (read beside the account in
 * `authenticateRequest`): held when it must use two-step sign-in and has not
 * set it up. `"admin"` for an administrator or a member of NetLet's team,
 * `"vendor"` for a store's owner or manager. With the team's switch on
 * optional, a member holding a role and an employee with a grant are not held
 * on NetLet's side, and a store's owner or manager still is on the store's.
 */
export async function twoStepGate(userId: number, admin: boolean | Promise<boolean>): Promise<"admin" | "vendor" | null> {
  if (twoStepRuleOff()) return null;
  const facts = await gateFacts(userId);
  if (!facts || facts.enrolled) return null;
  if (await admin) {
    return twoStepRequired({ admin: true, storeRanks: [], seated: facts.seated, owner: facts.owner, teamOptional: facts.teamOptional }) ? "admin" : null;
  }
  if (facts.granted && !facts.teamOptional) return "admin";
  return facts.ranked ? "vendor" : null;
}

type GateFacts = { enrolled: boolean; ranked: boolean } & TeamFacts;

/**
 * What the gate reads, kept a little while per instance: every request asks,
 * and a pool of five connections is not to be spent on the same answer
 * twice a second. Setting it up, or turning it off, forgets the account's at
 * once (`forgetGate`); a store rank, a grant given or the team's switch moved
 * on another instance lands within the half-minute.
 */
const GATE_MEMORY_MS = 30_000;
const GATE_MEMORY_MOST = 5_000;
const gateMemory = new Map<number, { at: number; facts: GateFacts }>();

async function gateFacts(userId: number): Promise<GateFacts | null> {
  const kept = gateMemory.get(userId);
  if (kept && Date.now() - kept.at < GATE_MEMORY_MS) return kept.facts;
  const db = await getDb();
  if (!db || !(await twoStepReady(db))) return null;
  type Row = { enrolled: boolean; ranked: boolean; granted: boolean; seated: boolean; email: string | null; team_optional: boolean };
  const result = await db.execute<Row>(sql`
    select
      exists(select 1 from ${twoFactor} where ${twoFactor.userId} = ${userId} and ${twoFactor.confirmedAt} is not null) as enrolled,
      exists(select 1 from ${vendorMembers} where ${vendorMembers.userId} = ${userId} and ${vendorMembers.role} in ('owner', 'manager')) as ranked,
      exists(select 1 from ${staffGrants} where ${staffGrants.userId} = ${userId}) as granted,
      ${seatedSql(userId, await teamReady(db))} as seated,
      (select ${users.email} from ${users} where ${users.id} = ${userId}) as email,
      exists(select 1 from ${platformSettings} where ${platformSettings.key} = ${TEAM_TWO_STEP_KEY} and ${platformSettings.value} = ${TEAM_OPTIONAL}) as team_optional
  `);
  const rows = Array.isArray(result) ? result : (result as { rows: Row[] }).rows;
  const row = rows[0];
  if (!row) return null;
  const facts: GateFacts = {
    enrolled: Boolean(row.enrolled),
    ranked: Boolean(row.ranked),
    granted: Boolean(row.granted),
    seated: Boolean(row.seated),
    owner: isOwnerEmail(row.email),
    teamOptional: Boolean(row.team_optional),
  };
  if (gateMemory.size >= GATE_MEMORY_MOST) gateMemory.clear();
  gateMemory.set(userId, { at: Date.now(), facts });
  return facts;
}

/** Forgets what the gate read for an account (it set two-step up, or turned it off). */
export function forgetGate(userId?: number): void {
  if (userId === undefined) gateMemory.clear();
  else gateMemory.delete(userId);
}

/** Whether a sign-in must ask for a code: the account has two-step sign-in on. */
export async function asksSecondStep(userId: number): Promise<boolean> {
  const db = await getDb();
  if (!db || !(await twoStepReady(db))) return false;
  const [row] = await db.select({ on: twoFactor.confirmedAt }).from(twoFactor).where(eq(twoFactor.userId, userId)).limit(1);
  return Boolean(row?.on);
}

/**
 * Starts setting it up: a new key, kept unconfirmed until its first code comes
 * back. Starting again replaces an unconfirmed key; one already on is refused.
 */
export async function beginTwoStep(userId: number, account: string): Promise<{ secret: string; uri: string }> {
  const db = await getDb();
  if (!db || !(await twoStepReady(db))) throw new TwoStepError("twoStep.unavailable");
  const [row] = await db.select({ on: twoFactor.confirmedAt }).from(twoFactor).where(eq(twoFactor.userId, userId)).limit(1);
  if (row?.on) throw new TwoStepError("twoStep.alreadyOn");
  const secret = newSecret();
  await db
    .insert(twoFactor)
    .values({ userId, secret: sealSecret(secret), recoveryCodes: [] })
    .onConflictDoUpdate({ target: twoFactor.userId, set: { secret: sealSecret(secret), confirmedAt: null, lastStep: null, recoveryCodes: [], createdAt: new Date() } });
  return { secret, uri: otpauthUri({ secret, account }) };
}

/** Turns it on with the first code; answers the ten backup codes, shown once. */
export async function confirmTwoStep(userId: number, typed: string, now = Date.now()): Promise<string[]> {
  const db = await getDb();
  if (!db || !(await twoStepReady(db))) throw new TwoStepError("twoStep.unavailable");
  const code = readCode(typed);
  if (!code) throw new TwoStepError("twoStep.codeShape");
  const [row] = await db.select().from(twoFactor).where(eq(twoFactor.userId, userId)).limit(1);
  if (!row) throw new TwoStepError("twoStep.notStarted");
  if (row.confirmedAt) throw new TwoStepError("twoStep.alreadyOn");
  const secret = openSecret(row.secret);
  if (!secret) throw new TwoStepError("twoStep.notStarted");
  const step = matchingStep(secret, code, now, null);
  if (step === null) throw new TwoStepError("twoStep.wrongCode");
  const { codes, hashes } = newRecoveryCodes();
  const [done] = await db
    .update(twoFactor)
    .set({ confirmedAt: new Date(now), lastStep: step, recoveryCodes: hashes })
    .where(and(eq(twoFactor.userId, userId), isNull(twoFactor.confirmedAt)))
    .returning({ userId: twoFactor.userId });
  if (!done) throw new TwoStepError("twoStep.alreadyOn");
  forgetGate(userId);
  return codes;
}

/**
 * Checks the second step: a code from the app (each works once — the step is
 * written with the last one in the predicate, so two sign-ins racing with one
 * code cannot both pass) or a backup code (struck off as it is used).
 */
export async function checkSecondStep(userId: number, typed: string, now = Date.now()): Promise<"code" | "backup" | null> {
  const db = await getDb();
  if (!db || !(await twoStepReady(db))) return null;
  const [row] = await db.select().from(twoFactor).where(and(eq(twoFactor.userId, userId), isNotNull(twoFactor.confirmedAt))).limit(1);
  if (!row) return null;
  const code = readCode(typed);
  if (code) {
    const secret = openSecret(row.secret);
    if (!secret) return null;
    const step = matchingStep(secret, code, now, row.lastStep ?? null);
    if (step === null) return null;
    const [used] = await db
      .update(twoFactor)
      .set({ lastStep: step })
      .where(and(eq(twoFactor.userId, userId), or(isNull(twoFactor.lastStep), lt(twoFactor.lastStep, step))))
      .returning({ userId: twoFactor.userId });
    return used ? "code" : null;
  }
  const backup = readRecoveryCode(typed);
  if (!backup) return null;
  const hash = hashRecoveryCode(backup);
  const [used] = await db
    .update(twoFactor)
    .set({ recoveryCodes: sql`array_remove(${twoFactor.recoveryCodes}, ${hash})` })
    .where(and(eq(twoFactor.userId, userId), sql`${hash} = any(${twoFactor.recoveryCodes})`))
    .returning({ userId: twoFactor.userId });
  return used ? "backup" : null;
}

/** Ten new backup codes in place of the old ones. */
export async function renewBackupCodes(userId: number): Promise<string[]> {
  const db = await getDb();
  if (!db || !(await twoStepReady(db))) throw new TwoStepError("twoStep.unavailable");
  const { codes, hashes } = newRecoveryCodes();
  const [done] = await db
    .update(twoFactor)
    .set({ recoveryCodes: hashes })
    .where(and(eq(twoFactor.userId, userId), isNotNull(twoFactor.confirmedAt)))
    .returning({ userId: twoFactor.userId });
  if (!done) throw new TwoStepError("twoStep.notOn");
  return codes;
}

/** Turns it off (the account's own choice, after a code; or NetLet's, for somebody who lost their phone). */
export async function turnOffTwoStep(userId: number): Promise<boolean> {
  const db = await getDb();
  if (!db || !(await twoStepReady(db))) return false;
  const gone = await db.delete(twoFactor).where(eq(twoFactor.userId, userId)).returning({ userId: twoFactor.userId });
  forgetGate(userId);
  return gone.length > 0;
}
