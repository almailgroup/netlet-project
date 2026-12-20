/**
 * Sessions NetLet can end (migration 0098; the rules are
 * `Shared/auth/sessionRules.ts`).
 *
 * A session's cookie carries a random secret, `sid`, inside the signed token;
 * the row is keyed by its SHA-256, so the table alone signs nobody in. Every
 * request reads its row (`authenticateRequest`), so a session ended on
 * another device, by a changed password or by "Sign out everywhere" is
 * refused from the next request rather than lasting the token's year.
 *
 * **A sign-in from before 0098 carries no `sid`.** It is accepted while no
 * "Sign out everywhere" came after it (`session_resets`), and its next request
 * through the API is given a session of its own — the row's id derived from
 * the old token itself, so a page's twenty requests at once make one row.
 *
 * **Closed, not broken, until 0098 is pasted**: with no table every session is
 * the old stateless one, and nothing here refuses anything.
 */
import { createHash, randomBytes } from "node:crypto";
import { and, desc, eq, isNull, ne, sql } from "drizzle-orm";
import { sessionResets, userSessions } from "../../database/schema.js";
import {
  MOST_SESSIONS_LISTED,
  legacyAllowed,
  lifetimeFor,
  standing,
  wantsTouch,
  type SessionLifetime,
  type SessionSide,
} from "../../../Shared/auth/sessionRules.js";
import { deviceNameFrom } from "../../../Shared/auth/adminDevice.js";
import { getDb } from "./db.js";

type Db = NonNullable<Awaited<ReturnType<typeof getDb>>>;

const ASK_AGAIN_MS = 60_000;
let present = false;
let checkedAt = 0;

/** Has 0098 been pasted? Found once, it stays found; missing, it is asked again a minute later. */
export async function sessionsReady(db?: Db): Promise<boolean> {
  if (present) return true;
  if (checkedAt !== 0 && Date.now() - checkedAt < ASK_AGAIN_MS) return false;
  const handle = db ?? (await getDb());
  if (!handle) return false;
  try {
    const result = await handle.execute<{ ready: boolean }>(
      sql`select to_regclass('public.user_sessions') is not null and to_regclass('public.session_resets') is not null as ready`,
    );
    const rows = Array.isArray(result) ? result : (result as { rows: { ready: boolean }[] }).rows;
    present = Boolean(rows[0]?.ready);
  } catch {
    present = false;
  }
  checkedAt = Date.now();
  return present;
}

/** For tests that rename the tables away and back. */
export function forgetSessionsReadiness(): void {
  present = false;
  checkedAt = 0;
}

/** The row's id for a session's secret. */
export function rowIdOf(sid: string): string {
  return createHash("sha256").update(sid).digest("hex");
}

/** The secret a sign-in from before 0098 is given: the same for every request carrying that token. */
export function legacySid(token: string): string {
  return createHash("sha256").update(`netlet-legacy-session:${token}`).digest("base64url");
}

export function newSid(): string {
  return randomBytes(32).toString("base64url");
}

export type NewSession = {
  userId: number;
  side: SessionSide;
  admin: boolean;
  remembered: boolean;
  userAgent?: string | null;
  address?: string | null;
};

/**
 * Writes a session and answers its secret and when it ends, or null before
 * 0098 is pasted (the caller then issues the old stateless token). An `sid`
 * may be given — a sign-in from before 0098 being given its row — and a row
 * that already exists for it is kept as it is.
 */
export async function createSession(input: NewSession, sid = newSid(), now = new Date()): Promise<{ sid: string; rowId: string; lifetime: SessionLifetime; expiresAt: Date } | null> {
  const db = await getDb();
  if (!db || !(await sessionsReady(db))) return null;
  const lifetime = lifetimeFor(input);
  const expiresAt = new Date(now.getTime() + lifetime.absoluteMs);
  const rowId = rowIdOf(sid);
  await db
    .insert(userSessions)
    .values({
      id: rowId,
      userId: input.userId,
      side: input.side,
      device: deviceNameFrom(input.userAgent).slice(0, 120),
      address: input.address?.slice(0, 64) ?? null,
      remembered: input.remembered,
      createdAt: now,
      lastSeenAt: now,
      expiresAt,
    })
    .onConflictDoNothing();
  return { sid, rowId, lifetime, expiresAt };
}

export type SessionVerdict =
  | { kind: "stateless" }
  | { kind: "live"; rowId: string }
  | { kind: "refused" }
  | { kind: "legacy" };

/**
 * Whether a token's session may sign its request in. A token with an `sid`
 * stands or falls by its row; one without stands while no reset came after
 * it, and the caller then gives it a session (`legacy`). Before 0098 is
 * pasted everything is `stateless`, as it was. `admin` may be a promise, so the
 * row is read beside the account rather than after it.
 */
export async function checkSession(
  claim: { userId: number; sid: string | null; issuedAtMs: number },
  facts: { admin: boolean | Promise<boolean>; address?: string | null },
  now = new Date(),
): Promise<SessionVerdict> {
  const db = await getDb();
  if (!db || !(await sessionsReady(db))) return { kind: "stateless" };
  if (!claim.sid) {
    const [reset] = await db.select({ at: sessionResets.at }).from(sessionResets).where(eq(sessionResets.userId, claim.userId)).limit(1);
    return legacyAllowed(claim.issuedAtMs, reset?.at ?? null) ? { kind: "legacy" } : { kind: "refused" };
  }
  const rowId = rowIdOf(claim.sid);
  const [row] = await db.select().from(userSessions).where(and(eq(userSessions.id, rowId), eq(userSessions.userId, claim.userId))).limit(1);
  if (!row) return { kind: "refused" };
  const lifetime = lifetimeFor({ side: row.side as SessionSide, admin: await facts.admin, remembered: row.remembered });
  const verdict = standing(row, lifetime, now);
  if (verdict !== "live") {
    if (!row.endedAt) {
      await db.update(userSessions).set({ endedAt: now }).where(and(eq(userSessions.id, rowId), isNull(userSessions.endedAt))).catch(() => undefined);
    }
    return { kind: "refused" };
  }
  if (wantsTouch(row.lastSeenAt, now)) {
    db.update(userSessions)
      .set({ lastSeenAt: now, ...(facts.address ? { address: facts.address.slice(0, 64) } : {}) })
      .where(eq(userSessions.id, rowId))
      .catch(() => undefined);
  }
  return { kind: "live", rowId };
}

/** Ends one of the account's sessions. Answers whether one was ended. */
export async function endSession(userId: number, rowId: string, now = new Date()): Promise<boolean> {
  const db = await getDb();
  if (!db || !(await sessionsReady(db))) return false;
  const ended = await db
    .update(userSessions)
    .set({ endedAt: now })
    .where(and(eq(userSessions.id, rowId), eq(userSessions.userId, userId), isNull(userSessions.endedAt)))
    .returning({ id: userSessions.id });
  return ended.length > 0;
}

/**
 * Ends every session of the account but `keep` (this device's, or none), and
 * refuses every sign-in from before 0098 made before now. What "Sign out
 * everywhere", a changed password and a reset do. Answers how many ended.
 */
export async function endOtherSessions(userId: number, keep: string | null, now = new Date()): Promise<number> {
  const db = await getDb();
  if (!db || !(await sessionsReady(db))) return 0;
  const ended = await db
    .update(userSessions)
    .set({ endedAt: now })
    .where(and(eq(userSessions.userId, userId), isNull(userSessions.endedAt), ...(keep ? [ne(userSessions.id, keep)] : [])))
    .returning({ id: userSessions.id });
  await db
    .insert(sessionResets)
    .values({ userId, at: now })
    .onConflictDoUpdate({ target: sessionResets.userId, set: { at: now } });
  return ended.length;
}

export type ListedSession = {
  id: string;
  side: SessionSide;
  device: string | null;
  address: string | null;
  createdAt: Date;
  lastSeenAt: Date;
  current: boolean;
};

/** The account's live sessions, this one first, then by last use. */
export async function listSessions(userId: number, current: string | null, admin: boolean, now = new Date()): Promise<{ ready: boolean; sessions: ListedSession[] }> {
  const db = await getDb();
  if (!db || !(await sessionsReady(db))) return { ready: false, sessions: [] };
  const rows = await db
    .select()
    .from(userSessions)
    .where(and(eq(userSessions.userId, userId), isNull(userSessions.endedAt)))
    .orderBy(desc(userSessions.lastSeenAt), desc(userSessions.id))
    .limit(MOST_SESSIONS_LISTED * 2);
  const live = rows.filter(row => standing(row, lifetimeFor({ side: row.side as SessionSide, admin, remembered: row.remembered }), now) === "live");
  const listed = live
    .map(row => ({
      id: row.id,
      side: row.side as SessionSide,
      device: row.device,
      address: row.address,
      createdAt: row.createdAt,
      lastSeenAt: row.lastSeenAt,
      current: row.id === current,
    }))
    .sort((a, b) => Number(b.current) - Number(a.current))
    .slice(0, MOST_SESSIONS_LISTED);
  return { ready: true, sessions: listed };
}

/** When one of the account's sessions began, or null for none (or before 0098). */
export async function sessionStartedAt(userId: number, rowId: string | null | undefined): Promise<Date | null> {
  if (!rowId) return null;
  const db = await getDb();
  if (!db || !(await sessionsReady(db))) return null;
  const [row] = await db
    .select({ at: userSessions.createdAt })
    .from(userSessions)
    .where(and(eq(userSessions.id, rowId), eq(userSessions.userId, userId), isNull(userSessions.endedAt)))
    .limit(1);
  return row?.at ?? null;
}
