/**
 * Session authentication, self-contained.
 *
 * Replaces the previous Manus OAuth integration. A session is a JWT signed with
 * JWT_SECRET, carried in an httpOnly cookie, holding only the user's id — the
 * record is re-read on every request, so a change of role or a deleted account
 * takes effect immediately instead of lingering until the token expires.
 *
 * No third-party identity provider and no new dependency: `jose` was already
 * here for signing, and password hashing uses Node's own scrypt.
 */
import { COOKIE_NAME, ONE_YEAR_MS } from "../../../Shared/const.js";
import { parse as parseCookies } from "cookie";
import type { Request } from "express";
import { randomUUID } from "node:crypto";
import { SignJWT, jwtVerify } from "jose";
import { BIOMETRIC_CHALLENGE_MS } from "../../../Shared/auth/biometricKey.js";
import { TWO_STEP_TICKET_MS } from "../../../Shared/auth/twoStep.js";
import type { User } from "../../database/schema.js";
import { getUserById } from "../services/db.js";
import { browserOnShop, gateAdminRights, startDeviceLookup, type AdminDeviceClaim } from "../services/adminDevices.js";
import { checkSession, createSession, legacySid } from "../services/sessions.js";
import { twoStepGate } from "../services/twoStep.js";
import { ENV } from "./env.js";
import { portalDomain, portalOfHost, type PortalSide } from "../../../Shared/portal.js";
import { sessionSideFor, SHORT_SESSION, type SessionSide } from "../../../Shared/auth/sessionRules.js";
import { getSessionCookieOptions } from "./cookies.js";
import { hostOf } from "./portalAddress.js";

const ISSUER = "netlet";
const AUDIENCE = "netlet-web";
export const SESSION_MAX_AGE_MS = ONE_YEAR_MS;
/**
 * The longest a session lasts when somebody signs in without "Keep me signed
 * in" — on a shared or borrowed device. Its cookie has no expiry, so it ends
 * when the browser closes; this is the ceiling for a browser that restores its
 * session cookies on restart, which several do.
 */
export const SHORT_SESSION_MS = 24 * 60 * 60 * 1000;

function secretKey(): Uint8Array {
  if (!ENV.cookieSecret) {
    throw new Error("JWT_SECRET is required to issue or verify sessions");
  }
  return new TextEncoder().encode(ENV.cookieSecret);
}

/**
 * A session's token. `sid` is the session's secret (migration 0098,
 * `services/sessions.ts`): the server keeps only its hash and can end it.
 * Without one — before 0098 is pasted — the token is the old stateless kind.
 */
export async function signSession(userId: number, lifetimeMs: number = SESSION_MAX_AGE_MS, sid?: string): Promise<string> {
  return new SignJWT({ sub: String(userId), ...(sid ? { sid } : {}) })
    .setProtectedHeader({ alg: "HS256" })
    .setIssuedAt()
    .setIssuer(ISSUER)
    .setAudience(AUDIENCE)
    .setExpirationTime(new Date(Date.now() + lifetimeMs))
    .sign(secretKey());
}

export type SessionClaim = { userId: number; sid: string | null; issuedAtMs: number; expiresAtMs: number };

/** What a session token says, or null for anything unverifiable. Never throws. */
export async function readSession(token: string | undefined): Promise<SessionClaim | null> {
  if (!token) return null;
  try {
    const { payload } = await jwtVerify(token, secretKey(), {
      issuer: ISSUER,
      audience: AUDIENCE,
    });
    const userId = Number(payload.sub);
    if (!Number.isInteger(userId) || userId <= 0) return null;
    const sid = typeof payload.sid === "string" && payload.sid.length >= 20 && payload.sid.length <= 100 ? payload.sid : null;
    return { userId, sid, issuedAtMs: (payload.iat ?? 0) * 1000, expiresAtMs: (payload.exp ?? 0) * 1000 };
  } catch {
    // Expired, tampered with, or signed under a rotated secret. All are simply
    // "not signed in" — an invalid cookie must not fail the request.
    return null;
  }
}

/** Returns the user id, or null for anything unverifiable. Never throws. */
export async function verifySession(token: string | undefined): Promise<number | null> {
  return (await readSession(token))?.userId ?? null;
}

/** Which kind of sign-in a request makes (`Shared/auth/sessionRules.ts`). */
export function sessionSideOf(req: { headers?: Record<string, unknown> & { host?: string }; hostname?: string }): SessionSide {
  const portal = portalOfHost(hostOf(req as Parameters<typeof hostOf>[0]), portalDomain(process.env.PORTAL_DOMAIN))?.side ?? null;
  const agent = req.headers?.["user-agent"];
  const value = Array.isArray(agent) ? agent[0] : agent;
  return sessionSideFor(portal, typeof value === "string" && /^Mozilla\//.test(value));
}

/*
 * A pass onto a portal's own address (`Shared/portal.ts`): each address keeps
 * its own session cookie, so somebody signed in on the shop who belongs on a
 * portal is handed a pass that signs them in there once. It is a token of its
 * own kind — another audience, so a pass is never a session and a session
 * never a pass — good for `PORTAL_PASS_MS`, naming the account, the portal it
 * is for, whether the sign-in it came from was to be remembered, and an id the
 * server spends on first use (`spendPortalPass`).
 */
const PASS_AUDIENCE = "netlet-portal-pass";
export const PORTAL_PASS_MS = 60 * 1000;

export type PortalPass = { userId: number; side: PortalSide; remember: boolean; id: string };

const PASS_SIDES: readonly string[] = ["admin", "vendor", "delivery"] satisfies readonly PortalSide[];

export async function signPortalPass(userId: number, side: PortalPass["side"], remember: boolean): Promise<string> {
  return new SignJWT({ sub: String(userId), side, remember })
    .setProtectedHeader({ alg: "HS256" })
    .setIssuedAt()
    .setIssuer(ISSUER)
    .setAudience(PASS_AUDIENCE)
    .setJti(randomUUID())
    .setExpirationTime(new Date(Date.now() + PORTAL_PASS_MS))
    .sign(secretKey());
}

/** The pass's facts, or null for anything expired, tampered with or not a pass. Never throws. */
export async function verifyPortalPass(token: string): Promise<PortalPass | null> {
  try {
    const { payload } = await jwtVerify(token, secretKey(), { issuer: ISSUER, audience: PASS_AUDIENCE });
    const userId = Number(payload.sub);
    const side = payload.side;
    if (!Number.isInteger(userId) || userId <= 0 || typeof side !== "string" || !PASS_SIDES.includes(side) || typeof payload.jti !== "string") return null;
    return { userId, side: side as PortalSide, remember: payload.remember !== false, id: payload.jti };
  } catch {
    return null;
  }
}

/*
 * A two-step ticket (`Shared/auth/twoStep.ts`): what a sign-in that passed its
 * first step hands back in place of a session, good for `TWO_STEP_TICKET_MS`,
 * naming the account, whether to remember it and where to hand it on. It is
 * spent the first time a second step passes (`spendTwoStepTicket`), so a
 * ticket cannot start two sessions; until then it writes nothing.
 */
const TWO_STEP_AUDIENCE = "netlet-two-step";

export type TwoStepTicket = { userId: number; remember: boolean; portal: boolean; id: string };

export async function signTwoStepTicket(userId: number, remember: boolean, portal: boolean): Promise<string> {
  return new SignJWT({ sub: String(userId), remember, portal })
    .setProtectedHeader({ alg: "HS256" })
    .setIssuedAt()
    .setIssuer(ISSUER)
    .setAudience(TWO_STEP_AUDIENCE)
    .setJti(randomUUID())
    .setExpirationTime(new Date(Date.now() + TWO_STEP_TICKET_MS))
    .sign(secretKey());
}

/** The ticket's facts, or null for anything expired, tampered with or not a ticket. Never throws. */
export async function verifyTwoStepTicket(token: string): Promise<TwoStepTicket | null> {
  try {
    const { payload } = await jwtVerify(token, secretKey(), { issuer: ISSUER, audience: TWO_STEP_AUDIENCE });
    const userId = Number(payload.sub);
    if (!Number.isInteger(userId) || userId <= 0 || typeof payload.jti !== "string") return null;
    return { userId, remember: payload.remember !== false, portal: payload.portal === true, id: payload.jti };
  } catch {
    return null;
  }
}

/*
 * A Face ID sign-in challenge (`Shared/auth/biometricKey.ts`): a token of its
 * own audience naming the phone's key, good for `BIOMETRIC_CHALLENGE_MS`, with
 * an id the server spends the first time a signature over it is checked — so
 * a signature watched once cannot be sent again. Stateless until it is spent,
 * so asking for one writes nothing.
 */
const FACE_AUDIENCE = "netlet-face-id";

export async function signFaceChallenge(keyId: string): Promise<string> {
  return new SignJWT({ key: keyId })
    .setProtectedHeader({ alg: "HS256" })
    .setIssuedAt()
    .setIssuer(ISSUER)
    .setAudience(FACE_AUDIENCE)
    .setJti(randomUUID())
    .setExpirationTime(new Date(Date.now() + BIOMETRIC_CHALLENGE_MS))
    .sign(secretKey());
}

/** The challenge's key and id, or null for anything expired, tampered with or not a challenge. Never throws. */
export async function verifyFaceChallenge(token: string): Promise<{ keyId: string; id: string } | null> {
  try {
    const { payload } = await jwtVerify(token, secretKey(), { issuer: ISSUER, audience: FACE_AUDIENCE });
    if (typeof payload.key !== "string" || typeof payload.jti !== "string") return null;
    return { keyId: payload.key, id: payload.jti };
  } catch {
    return null;
  }
}

/**
 * A signed-in user as a request sees them: the account, and what the device
 * the request came from may do with it (`services/adminDevices.ts`). An
 * administrator on a device the owner has not authorised is read as a
 * shopper for that request.
 */
export type SessionUser = User & {
  adminDevice?: AdminDeviceClaim;
  /** This request's session (`services/sessions.ts`), or absent for the old stateless kind. */
  sessionId?: string;
  /**
   * Rights held back until two-step sign-in is set up (`services/twoStep.ts`):
   * an administrator's (the role then reads as a shopper's) or a store
   * owner's or manager's.
   */
  twoStepHeld?: "admin" | "vendor";
};

type CookieSetter = { cookie: (name: string, value: string, options: object) => void };

/** Reads the session cookie and resolves the current user, or null. */
export async function authenticateRequest(req: Request, res?: CookieSetter): Promise<SessionUser | null> {
  // Parsed here rather than via cookie-parser: the app registers no such
  // middleware, and `cookie` is already a dependency.
  const token = parseCookies(req.headers.cookie ?? "")[COOKIE_NAME];
  const claim = await readSession(token);
  if (!claim) return null;
  /* The device's row is read beside the account, not after it: one round
     trip to the database for every request an administrator makes, not two. */
  const lookup = startDeviceLookup(claim.userId, req);
  const userRead = getUserById(claim.userId);
  /* The session's row is read beside the account too (migration 0098). */
  const verdictRead = checkSession(claim, { admin: userRead.then(found => found?.role === "admin"), address: req.ip ?? null });
  verdictRead.catch(() => undefined);
  /* And whether it must set up two-step sign-in first (migration 0098). */
  const heldRead = twoStepGate(claim.userId, userRead.then(found => found?.role === "admin"));
  heldRead.catch(() => undefined);
  const user = await userRead;
  if (!user) return null;
  /* An administrator's session on the shop's website, from before they were
     turned away from signing in there (`startSession`), is not honoured
     either: on the shop's address in a browser they are signed out. */
  if (user.role === "admin" && browserOnShop(req)) return null;
  /* The session itself (migration 0098): ended on another device, by a
     changed password or "Sign out everywhere", or past its clocks, and the
     request is signed out. A sign-in from before 0098 is given a session of
     its own here, on a request that can carry a cookie back. */
  const verdict = await verdictRead;
  if (verdict.kind === "refused") return null;
  let sessionId: string | undefined = verdict.kind === "live" ? verdict.rowId : undefined;
  if (verdict.kind === "legacy" && res && token) {
    const remembered = claim.expiresAtMs - claim.issuedAtMs > SHORT_SESSION.absoluteMs + 60 * 60 * 1000;
    const made = await createSession(
      { userId: user.id, side: sessionSideOf(req), admin: user.role === "admin", remembered, userAgent: req.headers["user-agent"] ?? null, address: req.ip ?? null },
      legacySid(token),
    ).catch(() => null);
    if (made) {
      sessionId = made.rowId;
      const fresh = await signSession(user.id, made.lifetime.absoluteMs, made.sid);
      res.cookie(COOKIE_NAME, fresh, remembered ? { ...getSessionCookieOptions(req), maxAge: made.lifetime.absoluteMs } : getSessionCookieOptions(req));
    }
  }
  const gated = await gateAdminRights(user, req, lookup);
  /* An administrator on a device the owner authorised, or a store's owner or
     manager, who has not set up two-step sign-in: none of those rights until
     they have. The portal asks for it before anything else. A device not
     authorised is asked about first. */
  const held = await heldRead.catch(() => null);
  /* An administrator held back by the device is not held here as well; one
     who is not an administrator and is held as "admin" holds a grant. */
  const twoStepHeld = held === "vendor" || (held === "admin" && (gated.role === "admin" || user.role !== "admin")) ? held : undefined;
  const signed: SessionUser = twoStepHeld === "admin" ? { ...gated, role: "user", twoStepHeld } : twoStepHeld ? { ...gated, twoStepHeld } : gated;
  return sessionId ? { ...signed, sessionId } : signed;
}
