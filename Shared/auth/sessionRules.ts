/**
 * How long a sign-in lasts, and when it has ended (migration 0098, on the
 * owner's word: "sessions that can be ended"). Pure, so the server, the tests
 * and the pages that list a shopper's sign-ins read one rule.
 *
 * A session has two clocks: how long it may last from the sign-in at all
 * (`absoluteMs`), and how long it may go unused (`idleMs`). Both are shorter
 * where the account can do more: an administrator's sign-in lasts a week and
 * ends after two days unused, a store's or a driver's a month and a week, a
 * shopper's a year and ninety days — or, signed in without "Keep me signed
 * in", a day.
 */

export const SESSION_SIDES = ["shop", "app", "admin", "vendor", "delivery"] as const;
export type SessionSide = (typeof SESSION_SIDES)[number];

const HOUR = 60 * 60 * 1000;
const DAY = 24 * HOUR;

export type SessionLifetime = { absoluteMs: number; idleMs: number };

/** Not remembered: the browser drops the cookie when it closes, and a day is the ceiling for one that restores it. */
export const SHORT_SESSION: SessionLifetime = { absoluteMs: DAY, idleMs: DAY };
export const SHOPPER_SESSION: SessionLifetime = { absoluteMs: 365 * DAY, idleMs: 90 * DAY };
export const PORTAL_SESSION: SessionLifetime = { absoluteMs: 30 * DAY, idleMs: 7 * DAY };
export const ADMIN_SESSION: SessionLifetime = { absoluteMs: 7 * DAY, idleMs: 2 * DAY };

/** How often a session's "last used" is written: once in this long, not on every request. */
export const SESSION_TOUCH_MS = 5 * 60 * 1000;

/** At most this many sign-ins are listed on "Your profile"; older ones still end with "Sign out everywhere". */
export const MOST_SESSIONS_LISTED = 30;

export function lifetimeFor(input: { side: SessionSide; admin: boolean; remembered: boolean }): SessionLifetime {
  if (input.admin) return ADMIN_SESSION;
  if (input.side === "vendor" || input.side === "delivery") return PORTAL_SESSION;
  return input.remembered ? SHOPPER_SESSION : SHORT_SESSION;
}

/**
 * Which kind of sign-in a request starts: the portal's own address names it;
 * otherwise a browser is the shop and anything else is one of NetLet's apps.
 */
export function sessionSideFor(portal: "admin" | "vendor" | "delivery" | null, browser: boolean): SessionSide {
  if (portal) return portal;
  return browser ? "shop" : "app";
}

export type SessionStanding = "live" | "ended" | "expired" | "idle";

/**
 * Whether a stored session may still sign its request in. `ended` is a person's
 * doing (signed out, the password changed, ended from another device);
 * `expired` and `idle` are the clocks'.
 */
export function standing(
  row: { createdAt: Date; lastSeenAt: Date; expiresAt: Date; endedAt: Date | null },
  lifetime: SessionLifetime,
  now: Date,
): SessionStanding {
  if (row.endedAt) return "ended";
  const at = now.getTime();
  if (row.expiresAt.getTime() <= at || row.createdAt.getTime() + lifetime.absoluteMs <= at) return "expired";
  if (row.lastSeenAt.getTime() + lifetime.idleMs <= at) return "idle";
  return "live";
}

/** Whether a session's "last used" is old enough to write again. */
export function wantsTouch(lastSeenAt: Date, now: Date): boolean {
  return now.getTime() - lastSeenAt.getTime() >= SESSION_TOUCH_MS;
}

/**
 * A sign-in from before 0098 carries no session of its own. It is accepted
 * while no "Sign out everywhere" came after it, and is given a session on its
 * next request.
 */
export function legacyAllowed(issuedAtMs: number, resetAt: Date | null): boolean {
  return !resetAt || issuedAtMs > resetAt.getTime();
}
