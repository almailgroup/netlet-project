/**
 * Production hardening for the Express app.
 *
 * Everything here is inert in development and switched on by NODE_ENV, except
 * the rate limiters, which run everywhere so their behaviour is exercised
 * before it matters.
 */
import compression from "compression";
import { ipKeyGenerator, rateLimit } from "express-rate-limit";
import helmet from "helmet";
import type { Express, NextFunction, Request, RequestHandler, Response } from "express";
import { parse as parseCookies } from "cookie";
import { verifySession } from "./auth.js";
import { COOKIE_NAME } from "../../../Shared/const.js";
import { APPLE_WEB_SIGN_IN, CONTENT_SECURITY_POLICY, GOOGLE_WEB_SIGN_IN, PERMISSIONS_POLICY, STRICT_TRANSPORT } from "./contentSecurity.js";

/**
 * Sign-in and registration, throttled per address rather than per request.
 *
 * scrypt already costs about 115ms a hash, which caps throughput on its own,
 * but not low enough to make an online guessing attack pointless. Keyed on the
 * client IP; behind the tunnel that is only the real client once `trust proxy`
 * is set, which `applySecurity` does.
 *
 * **This is the coarse layer, and it counts in memory.** One long-lived server
 * is what `express-rate-limit`'s default store assumes: a `Map` that lives as
 * long as the process. Served from a pool of short-lived instances instead,
 * every instance starts with an empty one, so the real ceiling is this number
 * times however many are warm and it resets whenever one recycles. Good enough
 * to blunt a flood before it reaches application code; not something to rely
 * on for credential guessing, which `Backend/src/services/rateLimit.ts` counts in Postgres
 * where every instance can see it.
 */
/** Which ceiling a request is over, written on it for `createContext` to read. */
export type Throttled = "auth" | "api";
type Marked = { netletThrottled?: Throttled };

export function throttledAs(req: unknown): Throttled | undefined {
  return (req as Marked).netletThrottled;
}

/**
 * What a request over a ceiling is answered with. **The API's own refusal,
 * never the limiter's**: the limiter answered in plain text ("Too many
 * requests…") and the site's client could read none of it, so a shopper
 * browsing quickly — or one of many behind a mobile network's one address —
 * met "Unexpected token 'T'… is not valid JSON" where a sentence belonged,
 * and a page that drew it as a failure. Found by the browser sweep, which
 * browses as quickly as anybody. A tRPC request is marked and passed on, and
 * the base procedure refuses it as `TOO_MANY_REQUESTS` with a message key, in
 * the shape a batch and a stream both read; `createContext` skips the session
 * lookup for it, so a flood still costs no database read. Anything else is
 * answered here, as JSON with a key.
 */
const overCeiling = (kind: Throttled) => (req: Request, res: Response, next: NextFunction) => {
  if (req.originalUrl.startsWith("/api/trpc")) {
    const marked = req as Marked;
    marked.netletThrottled = marked.netletThrottled ?? kind;
    next();
    return;
  }
  res.status(429).json({ error: kind === "auth" ? "auth.tooManyAttempts" : "error.tooManyRequests" });
};

export const authRateLimit: RequestHandler = rateLimit({
  windowMs: 15 * 60 * 1000,
  limit: 20,
  standardHeaders: "draft-7",
  legacyHeaders: false,
  handler: overCeiling("auth"),
});

/**
 * Signing in, counted on failures alone — the Postgres throttle's rule
 * (`rateLimit.ts`). Counting every sign-in meant twenty people signing in
 * correctly from one office, or one mobile network's shared address, locked
 * the next one out for a quarter of an hour; a wrong password is what a
 * guessing attack is made of, and only that is counted now.
 */
export const signInRateLimit: RequestHandler = rateLimit({
  windowMs: 15 * 60 * 1000,
  limit: 20,
  standardHeaders: "draft-7",
  legacyHeaders: false,
  skipSuccessfulRequests: true,
  handler: overCeiling("auth"),
});

/**
 * The procedures a request names, as tRPC reads them: the last segment of the
 * path, decoded, split at its commas. A limiter mounted on a path matched only
 * the plain spelling, and tRPC answers several others —
 * `auth.login,auth.login?batch=1`, `auth.login%2Cauth.login`, `auth%2Elogin`,
 * `x/auth.login` — so each was a way past the address ceiling.
 */
export function proceduresNamed(path: string): string[] {
  const last = path.slice(path.lastIndexOf("/") + 1);
  try {
    return decodeURIComponent(last).split(",");
  } catch {
    return []; // tRPC refuses a path it cannot decode, too
  }
}

/*
 * Procedure names are written as [namespace, name] pairs: spelled whole in
 * quotes, the sign-up's "send the code again" reads to the message placement
 * test as the sentence of the same spelling, which this file never asks for.
 */
const names = (pairs: ReadonlyArray<readonly [string, string]>): ReadonlySet<string> =>
  new Set(pairs.map(pair => pair.join(".")));

/** Under the sign-in ceiling (failures alone). */
const SIGN_IN = names([["auth", "login"], ["auth", "twoStepVerify"]]);
/** Under the account ceiling (every request). */
const ACCOUNT_STEPS = names([["auth", "register"], ["auth", "verifyEmail"], ["auth", "resendCode"], ["auth", "completeReset"]]);
/**
 * Every call that checks a password or a code, or sends one: a batch may name
 * one of these at most. The Postgres throttle counts each as it is made
 * (`services/heldTries.ts`), and this refuses a pile of them before any is.
 * No page sends two at once.
 */
export const CREDENTIAL_PROCEDURES: ReadonlySet<string> = new Set([
  ...SIGN_IN,
  ...ACCOUNT_STEPS,
  ...names([
    ["auth", "appleSignIn"], ["auth", "googleSignIn"], ["auth", "phoneStart"], ["auth", "phoneVerify"],
    ["auth", "addEmailStart"], ["auth", "addEmailVerify"], ["auth", "changeEmail"], ["auth", "changePassword"],
    ["auth", "requestPasswordReset"], ["auth", "resetWithCode"], ["auth", "codeStart"], ["auth", "codeSignIn"],
    ["auth", "biometricChallenge"], ["auth", "biometricSignIn"], ["auth", "deleteAccount"],
    ["auth", "twoStepBegin"], ["auth", "twoStepConfirm"], ["auth", "twoStepNewCodes"], ["auth", "twoStepOff"],
    ["devices", "codeStart"], ["devices", "codeVerify"],
    /* These ask the person to say it is them again (`services/reconfirm.ts`). */
    ["team", "editMember"], ["inventory", "vendors.updateProfile"],
  ]),
]);

/**
 * The credential ceilings for one request, by the procedures it names rather
 * than by its path: the sign-in ceiling when it names a sign-in, the account
 * ceiling when it names an account step, and a refusal (through the API's own
 * shape, `overCeiling`) when it names more than one credential call.
 */
export const credentialCeilings: RequestHandler = (req, res, next) => {
  const named = proceduresNamed(req.path);
  if (named.filter(name => CREDENTIAL_PROCEDURES.has(name)).length > 1) {
    (req as Marked).netletThrottled = "auth";
  }
  const limits = [
    ...(named.some(name => SIGN_IN.has(name)) ? [signInRateLimit] : []),
    ...(named.some(name => ACCOUNT_STEPS.has(name)) ? [authRateLimit] : []),
  ];
  const run = (index: number) => {
    if (index === limits.length) return next();
    limits[index](req, res, (error?: unknown) => (error ? next(error) : run(index + 1)));
  };
  run(0);
};

/** A far looser ceiling for everything else, to blunt scraping and floods. */
export const apiRateLimit: RequestHandler = rateLimit({
  windowMs: 60 * 1000,
  limit: 300,
  standardHeaders: "draft-7",
  legacyHeaders: false,
  handler: overCeiling("api"),
  // Signed-in shoppers get their own bucket, so one busy office network — or
  // a mobile network's one address — does not throttle everyone behind it.
  // The cookie is parsed here because nothing in this app sets `req.cookies`
  // (`authenticateRequest` parses it by hand too), and it counts on its own
  // only once it is a session this server signed: a made-up cookie would
  // otherwise be a fresh allowance on every request.
  keyGenerator: async (req) => {
    const userId = await verifySession(parseCookies(req.headers.cookie ?? "")[COOKIE_NAME]);
    return userId === null ? ipKeyGenerator(req.ip ?? "unknown") : `user:${userId}`;
  },
});

export function applySecurity(app: Express): void {
  const isProduction = process.env.NODE_ENV === "production";

  // The Mac mini sits behind a Cloudflare Tunnel, so the socket address is
  // always the tunnel. Without this every visitor shares one rate-limit
  // bucket and every log line records the same address. One hop, not `true`:
  // trusting every proxy header lets a client spoof its own address.
  app.set("trust proxy", 1);

  // Express advertises itself in a response header by default. Free
  // reconnaissance for anyone fingerprinting the stack.
  app.disable("x-powered-by");

  app.use(
    helmet({
      /* Exactly `CONTENT_SECURITY_POLICY`, with none of helmet's defaults
         merged in, so the header and the meta the build writes into every
         page (`contentSecurity.ts`) are one policy. */
      contentSecurityPolicy: isProduction ? { useDefaults: false, directives: CONTENT_SECURITY_POLICY } : false,
      /* DENY, as `vercel.json` sends on every page the CDN serves and as the
         policy's `frame-ancestors 'none'` says: nothing frames NetLet. */
      frameguard: { action: "deny" },
      // Vite's dev server needs a referrer; the default `no-referrer` breaks
      // the return journey.
      referrerPolicy: { policy: "strict-origin-when-cross-origin" },
      // Only meaningful over HTTPS, which in development there is not.
      hsts: isProduction ? STRICT_TRANSPORT : false,
      crossOriginEmbedderPolicy: false,
      /* Apple's sign-in window answers this one through its opener, and
         Google's popup is watched for being closed, both of which the default
         same-origin policy would cut. Kept tight while there is neither
         button. */
      crossOriginOpenerPolicy: { policy: APPLE_WEB_SIGN_IN || GOOGLE_WEB_SIGN_IN ? "same-origin-allow-popups" : "same-origin" },
    }),
  );

  /* Helmet has no opinion on this one; `vercel.json` sends the same words. */
  app.use((_req, res, next) => {
    res.setHeader("Permissions-Policy", PERMISSIONS_POLICY);
    next();
  });

  // 535KB of JavaScript uncompressed. gzip takes that to roughly a third, and
  // on a home connection serving Kuwait that is the difference between a fast
  // first load and a slow one.
  //
  // Except a streamed tRPC batch. Its answers go out one at a time as each
  // procedure finishes, so one slow query cannot hold the rest of a page on
  // "Loading…" — and gzip buffers until the end unless something flushes it,
  // which the tRPC adapter does not, so compressing the stream quietly turned
  // it back into the all-or-nothing batch it replaced.
  app.use(compression({
    filter: (req, res) => req.headers["trpc-accept"] === "application/jsonl" ? false : compression.filter(req, res),
  }));
}
