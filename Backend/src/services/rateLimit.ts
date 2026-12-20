/**
 * Throttling for the two doors worth attacking, counted in the database.
 *
 * The Express limiters in `_core/security.ts` are still there and still
 * useful — they blunt floods before a request reaches application code — but
 * they count in this process's memory, which on a platform that answers from a
 * pool of short-lived instances means every instance keeps its own tally and
 * none of them lasts. Anything that has to actually hold, holds here.
 *
 * It lives outside `db.ts` for the reason `profile.ts` does: functions inside
 * `db.ts` call its module-local `getDb`, which nothing outside can redirect,
 * so they cannot be tested against a real database.
 */
import { and, eq, gt, inArray, like, lt, sql } from "drizzle-orm";
import { authAttempts } from "../../database/schema.js";
import {
  ALLOWED,
  ATTEMPT_WINDOW_MS,
  LOOKUP_WINDOW_MS,
  MAX_FAILURES_PER_ACCOUNT,
  MAX_FAILURES_PER_ADDRESS,
  MAX_PHOTO_SEARCH_PER_ADDRESS,
  MAX_RECOMMEND_MODEL_PER_ACCOUNT,
  MAX_SEARCH_REFINE_PER_ADDRESS,
  MAX_PLACE_LOOKUPS_PER_ADDRESS,
  PLACE_LOOKUP_WINDOW_MS,
  RECOMMEND_MODEL_WINDOW_MS,
  SEARCH_REFINE_WINDOW_MS,
  MAX_VOUCHER_MISSES_PER_ADDRESS,
  VOUCHER_MISS_WINDOW_MS,
  MAX_ORDER_LOOKUP_MISSES_PER_ADDRESS,
  ORDER_LOOKUP_WINDOW_MS,
  PHOTO_SEARCH_WINDOW_MS,
  MAX_OFFER_REQUESTS_PER_ACCOUNT,
  OFFER_REQUEST_WINDOW_MS,
  MAX_SHARER_LOOKUPS_PER_ADDRESS,
  SHARER_LOOKUP_WINDOW_MS,
  MAX_LOOKUPS_PER_ADDRESS,
  MAX_IMPORTS_PER_ACCOUNT,
  IMPORT_WINDOW_MS,
  limitVerdict,
  signInSpike,
  strictest,
  type RateVerdict,
} from "../../../Shared/auth/rateLimit.js";
import { getDb } from "./db.js";
import { PAYMENT_TRY_WINDOW_MS } from "../../../Shared/commerce/paymentSettlement.js";

/*
 * `codeSend` counts every sign-up code asked for, sent or resent — like a reset,
 * there is no failure to count, and the abuse is using NetLet to mail somebody
 * else. `codeMiss` counts a wrong code, like a wrong password.
 */
export type AttemptKind = "login" | "reset" | "codeSend" | "codeMiss" | "faceMiss" | "twoStepMiss" | "giftLookup" | "offerRequest" | "imageImport" | "searchRefine" | "recommendModel" | "voucherMiss" | "photoSearch" | "placeLookup";

/**
 * Who is asking, as the two keys the policy checks.
 *
 * Both are optional because either can be missing — a malformed request with
 * no address, a reset with no address typed — and a missing key is simply not
 * counted rather than collapsed into a shared "unknown" bucket, which would
 * throttle unrelated callers against each other.
 */
export type Caller = { email?: string | null; address?: string | null };

const accountBucket = (email: string) => `account:${email.trim().toLowerCase()}`;
const addressBucket = (address: string) => `address:${address.trim()}`;

/**
 * Sign-in, reset and sign-up-code rows older than their window can never
 * affect a verdict again. Only those kinds: the table also holds every hourly and daily
 * ceiling, and pruning them at fifteen minutes — which this did, on every
 * failed sign-in — quietly turned a sixty-an-hour limit into sixty a quarter
 * of an hour and a twelve-a-day one into twelve a quarter of an hour. Each of
 * those kinds prunes its own, at its own window, when it records.
 */
async function prune(db: NonNullable<Awaited<ReturnType<typeof getDb>>>): Promise<void> {
  await db.delete(authAttempts).where(
    and(inArray(authAttempts.kind, ["login", "reset", "codeSend", "codeMiss", "faceMiss", "twoStepMiss"]), lt(authAttempts.createdAt, new Date(Date.now() - ATTEMPT_WINDOW_MS))),
  );
}

async function failuresIn(
  db: NonNullable<Awaited<ReturnType<typeof getDb>>>,
  bucket: string,
  kind: AttemptKind,
): Promise<Date[]> {
  const rows = await db
    .select({ at: authAttempts.createdAt })
    .from(authAttempts)
    .where(
      and(
        eq(authAttempts.bucket, bucket),
        eq(authAttempts.kind, kind),
        gt(authAttempts.createdAt, new Date(Date.now() - ATTEMPT_WINDOW_MS)),
      ),
    );
  return rows.map(row => row.at);
}

/**
 * May this caller try again?
 *
 * With no database configured the answer is yes. A storefront that refuses
 * every sign-in because its limiter cannot reach Postgres has turned a
 * throttle into an outage, and the Express limiter still stands in front.
 */
export async function checkAuthAllowed(caller: Caller, kind: AttemptKind): Promise<RateVerdict> {
  const db = await getDb();
  if (!db) return ALLOWED;

  const [account, address] = await Promise.all([
    caller.email ? failuresIn(db, accountBucket(caller.email), kind) : Promise.resolve([]),
    caller.address ? failuresIn(db, addressBucket(caller.address), kind) : Promise.resolve([]),
  ]);

  return strictest(
    caller.email ? limitVerdict(account, MAX_FAILURES_PER_ACCOUNT) : ALLOWED,
    caller.address ? limitVerdict(address, MAX_FAILURES_PER_ADDRESS) : ALLOWED,
  );
}

/** Record one attempt against both of the caller's keys. */
export async function recordAuthAttempt(caller: Caller, kind: AttemptKind): Promise<void> {
  const db = await getDb();
  if (!db) return;

  const rows = [
    ...(caller.email ? [{ bucket: accountBucket(caller.email), kind }] : []),
    ...(caller.address ? [{ bucket: addressBucket(caller.address), kind }] : []),
  ];
  if (rows.length === 0) return;

  await db.insert(authAttempts).values(rows);
  // Cheap enough to do inline and rare enough not to matter: only a failed
  // attempt reaches here, so this is not on the path a shopper signs in on.
  await prune(db);
  if (kind === "login") await watchForSignInSpike(db);
}

/* Asked at most once a minute per instance: under an attack every failure
   arrives here, and one count a minute is all the alert needs. */
let spikeAskedAt = 0;

/** Forgets when the spike was last asked about (tests). */
export function forgetSpikeWatch(): void {
  spikeAskedAt = 0;
}

/**
 * Tells NetLet's people when failed sign-ins across the shop pass
 * `SIGN_IN_SPIKE_FAILURES` inside the window (`signInSpike`): counted by
 * address, so one failure is one row whichever account it named. Once an hour
 * at most (the notice's dedupe key is the hour), to every full administrator
 * and whoever reads Fraud watch. Never throws into the sign-in it follows.
 */
export async function watchForSignInSpike(db: NonNullable<Awaited<ReturnType<typeof getDb>>>, now = Date.now()): Promise<void> {
  if (now - spikeAskedAt < 60_000) return;
  spikeAskedAt = now;
  try {
    const [row] = await db
      .select({ failures: sql<number>`count(*)::int` })
      .from(authAttempts)
      .where(and(eq(authAttempts.kind, "login"), like(authAttempts.bucket, "address:%"), gt(authAttempts.createdAt, new Date(now - ATTEMPT_WINDOW_MS))));
    const failures = Number(row?.failures ?? 0);
    if (!signInSpike(failures)) return;
    const { notifyStaff } = await import("./notifications.js");
    await notifyStaff(
      {
        kind: "staff_sign_in_spike",
        params: { count: String(failures), minutes: String(Math.round(ATTEMPT_WINDOW_MS / 60_000)) },
        link: "/admin/fraud",
        dedupe: `sign-in-spike:${Math.floor(now / 3_600_000)}`,
      },
      "fraud.view",
    );
  } catch (error) {
    console.error("[sign-in] could not check for a spike of failed sign-ins:", error);
  }
}

/**
 * Forget an account's failures after it signs in successfully.
 *
 * Somebody who mistyped their password nine times and then got it right is not
 * one failure away from a lockout for the next quarter of an hour. The address
 * bucket is deliberately *not* cleared: one successful sign-in should not
 * launder the failures a host accumulated against everybody else's accounts.
 */
export async function clearAccountFailures(email: string): Promise<void> {
  const db = await getDb();
  if (!db) return;
  /* Sign-in failures only. The same bucket holds the account's message, price-request
     and import counts, and clearing those on sign-in let anybody reset a ceiling by
     signing in again. */
  await db.delete(authAttempts).where(and(eq(authAttempts.bucket, accountBucket(email)), eq(authAttempts.kind, "login")));
}

/**
 * May this address look up another gift list?
 *
 * Its own function rather than a third branch of `checkAuthAllowed`, because
 * the two differ in the way that matters: this counts every request rather
 * than every failure, and it counts over an hour rather than a quarter of one.
 * Folding them together would mean a shared helper taking a window and a
 * ceiling and a should-I-count-successes flag, which is three parameters
 * standing in for the one sentence each door actually needs.
 *
 * There is no account key. The caller is usually signed out — that is the
 * whole point of the feature — so the address is all there is, and the owner
 * of the list being looked up is deliberately not a bucket: throttling by the
 * *target* would let anybody lock a stranger's gift list by hammering it.
 */
export async function checkLookupAllowed(address: string | null | undefined): Promise<RateVerdict> {
  const db = await getDb();
  if (!db || !address) return ALLOWED;

  const rows = await db
    .select({ at: authAttempts.createdAt })
    .from(authAttempts)
    .where(
      and(
        eq(authAttempts.bucket, addressBucket(address)),
        eq(authAttempts.kind, "giftLookup"),
        gt(authAttempts.createdAt, new Date(Date.now() - LOOKUP_WINDOW_MS)),
      ),
    );

  return limitVerdict(rows.map(row => row.at), MAX_LOOKUPS_PER_ADDRESS, new Date(), LOOKUP_WINDOW_MS);
}

/** Count one lookup, whatever it found. See `MAX_LOOKUPS_PER_ADDRESS`. */
export async function recordLookup(address: string | null | undefined): Promise<void> {
  const db = await getDb();
  if (!db || !address) return;
  await db.insert(authAttempts).values([{ bucket: addressBucket(address), kind: "giftLookup" }]);
  await db.delete(authAttempts).where(
    and(eq(authAttempts.kind, "giftLookup"), lt(authAttempts.createdAt, new Date(Date.now() - LOOKUP_WINDOW_MS))),
  );
}

/** Whether this address may search with another photo (3.1.6). Address only: whoever is asking is often signed out. */
export async function checkPhotoSearchAllowed(address: string | null | undefined): Promise<RateVerdict> {
  const db = await getDb();
  if (!db || !address) return ALLOWED;
  const rows = await db
    .select({ at: authAttempts.createdAt })
    .from(authAttempts)
    .where(and(
      eq(authAttempts.bucket, addressBucket(address)),
      eq(authAttempts.kind, "photoSearch"),
      gt(authAttempts.createdAt, new Date(Date.now() - PHOTO_SEARCH_WINDOW_MS)),
    ));
  return limitVerdict(rows.map(row => row.at), MAX_PHOTO_SEARCH_PER_ADDRESS, new Date(), PHOTO_SEARCH_WINDOW_MS);
}

/** Count one photo search, read or not — the call cost the same either way. */
export async function recordPhotoSearch(address: string | null | undefined): Promise<void> {
  const db = await getDb();
  if (!db || !address) return;
  await db.insert(authAttempts).values([{ bucket: addressBucket(address), kind: "photoSearch" }]);
  await db.delete(authAttempts).where(
    and(eq(authAttempts.kind, "photoSearch"), lt(authAttempts.createdAt, new Date(Date.now() - PHOTO_SEARCH_WINDOW_MS))),
  );
}

/** Whether this address may ask the model to refine another search. Every request counts. */
export async function checkSearchRefineAllowed(address: string | null | undefined): Promise<RateVerdict> {
  const db = await getDb();
  if (!db || !address) return ALLOWED;
  const rows = await db
    .select({ at: authAttempts.createdAt })
    .from(authAttempts)
    .where(and(
      eq(authAttempts.bucket, addressBucket(address)),
      eq(authAttempts.kind, "searchRefine"),
      gt(authAttempts.createdAt, new Date(Date.now() - SEARCH_REFINE_WINDOW_MS)),
    ));
  return limitVerdict(rows.map(row => row.at), MAX_SEARCH_REFINE_PER_ADDRESS, new Date(), SEARCH_REFINE_WINDOW_MS);
}

/** Count one refinement, answered or not — the call cost the same either way. */
export async function recordSearchRefine(address: string | null | undefined): Promise<void> {
  const db = await getDb();
  if (!db || !address) return;
  await db.insert(authAttempts).values([{ bucket: addressBucket(address), kind: "searchRefine" }]);
  await db.delete(authAttempts).where(
    and(eq(authAttempts.kind, "searchRefine"), lt(authAttempts.createdAt, new Date(Date.now() - SEARCH_REFINE_WINDOW_MS))),
  );
}

/** Whether this address may ask what address another pin is on. Every request counts. */
export async function checkPlaceLookupAllowed(address: string | null | undefined): Promise<RateVerdict> {
  const db = await getDb();
  if (!db || !address) return ALLOWED;
  const rows = await db
    .select({ at: authAttempts.createdAt })
    .from(authAttempts)
    .where(and(
      eq(authAttempts.bucket, addressBucket(address)),
      eq(authAttempts.kind, "placeLookup"),
      gt(authAttempts.createdAt, new Date(Date.now() - PLACE_LOOKUP_WINDOW_MS)),
    ));
  return limitVerdict(rows.map(row => row.at), MAX_PLACE_LOOKUPS_PER_ADDRESS, new Date(), PLACE_LOOKUP_WINDOW_MS);
}

/** Count one address lookup, found or not. */
export async function recordPlaceLookup(address: string | null | undefined): Promise<void> {
  const db = await getDb();
  if (!db || !address) return;
  await db.insert(authAttempts).values([{ bucket: addressBucket(address), kind: "placeLookup" }]);
  await db.delete(authAttempts).where(
    and(eq(authAttempts.kind, "placeLookup"), lt(authAttempts.createdAt, new Date(Date.now() - PLACE_LOOKUP_WINDOW_MS))),
  );
}

/** Whether this address may have another code quoted. Only misses count. */
export async function checkVoucherAllowed(address: string | null | undefined): Promise<RateVerdict> {
  const db = await getDb();
  if (!db || !address) return ALLOWED;
  const rows = await db
    .select({ at: authAttempts.createdAt })
    .from(authAttempts)
    .where(and(
      eq(authAttempts.bucket, addressBucket(address)),
      eq(authAttempts.kind, "voucherMiss"),
      gt(authAttempts.createdAt, new Date(Date.now() - VOUCHER_MISS_WINDOW_MS)),
    ));
  return limitVerdict(rows.map(row => row.at), MAX_VOUCHER_MISSES_PER_ADDRESS, new Date(), VOUCHER_MISS_WINDOW_MS);
}

/** Count a code that named nothing. */
export async function recordVoucherMiss(address: string | null | undefined): Promise<void> {
  const db = await getDb();
  if (!db || !address) return;
  await db.insert(authAttempts).values([{ bucket: addressBucket(address), kind: "voucherMiss" }]);
  await db.delete(authAttempts).where(
    and(eq(authAttempts.kind, "voucherMiss"), lt(authAttempts.createdAt, new Date(Date.now() - VOUCHER_MISS_WINDOW_MS))),
  );
}

/** Whether this address may look an order up once more. Only misses count. */
export async function checkOrderLookupAllowed(address: string | null | undefined): Promise<RateVerdict> {
  return windowVerdict(address, "orderLookupMiss", MAX_ORDER_LOOKUP_MISSES_PER_ADDRESS, ORDER_LOOKUP_WINDOW_MS);
}

export async function recordOrderLookupMiss(address: string | null | undefined): Promise<void> {
  await recordInWindow(address, "orderLookupMiss", ORDER_LOOKUP_WINDOW_MS);
}

/** Whether this address may ask whose affiliate links a checkout came through. Every request counts. */
export async function checkSharerLookupAllowed(address: string | null | undefined): Promise<RateVerdict> {
  return windowVerdict(address, "sharerLookup", MAX_SHARER_LOOKUPS_PER_ADDRESS, SHARER_LOOKUP_WINDOW_MS);
}

export async function recordSharerLookup(address: string | null | undefined): Promise<void> {
  await recordInWindow(address, "sharerLookup", SHARER_LOOKUP_WINDOW_MS);
}

/* The two halves every per-address ceiling above writes out by hand, for the newer ones. */
async function windowVerdict(address: string | null | undefined, kind: string, ceiling: number, windowMs: number): Promise<RateVerdict> {
  const db = await getDb();
  if (!db || !address) return ALLOWED;
  const rows = await db
    .select({ at: authAttempts.createdAt })
    .from(authAttempts)
    .where(and(
      eq(authAttempts.bucket, addressBucket(address)),
      eq(authAttempts.kind, kind),
      gt(authAttempts.createdAt, new Date(Date.now() - windowMs)),
    ));
  return limitVerdict(rows.map(row => row.at), ceiling, new Date(), windowMs);
}

async function recordInWindow(address: string | null | undefined, kind: string, windowMs: number): Promise<void> {
  const db = await getDb();
  if (!db || !address) return;
  await db.insert(authAttempts).values([{ bucket: addressBucket(address), kind }]);
  /* Its own kind only: one table holds every ceiling. */
  await db.delete(authAttempts).where(and(eq(authAttempts.kind, kind), lt(authAttempts.createdAt, new Date(Date.now() - windowMs))));
}

/**
 * Whether the model may reorder this account's rail once more, counting the
 * call if so. One function rather than a check and a record, because the rail
 * is a read: there is no later moment to record it at.
 */
export async function takeRecommendModelCall(userId: number): Promise<boolean> {
  const db = await getDb();
  if (!db) return false;
  const bucket = `user:${userId}`;
  const [counted] = await db
    .select({ n: sql<number>`count(*)::int` })
    .from(authAttempts)
    .where(and(
      eq(authAttempts.bucket, bucket),
      eq(authAttempts.kind, "recommendModel"),
      gt(authAttempts.createdAt, new Date(Date.now() - RECOMMEND_MODEL_WINDOW_MS)),
    ));
  if ((counted?.n ?? 0) >= MAX_RECOMMEND_MODEL_PER_ACCOUNT) return false;
  await db.insert(authAttempts).values([{ bucket, kind: "recommendModel" }]);
  await db.delete(authAttempts).where(
    and(eq(authAttempts.kind, "recommendModel"), lt(authAttempts.createdAt, new Date(Date.now() - RECOMMEND_MODEL_WINDOW_MS))),
  );
  return true;
}

/**
 * May this shopper send another special-price request?
 *
 * Account, not address — the one ceiling here keyed that way, because asking
 * needs signing in and what is being protected is a seller's attention rather
 * than NetLet's bill. Throttling a household's shared address would have four
 * people locking each other out of asking for four different things.
 */
export async function checkOfferRequestAllowed(email: string | null | undefined): Promise<RateVerdict> {
  const db = await getDb();
  if (!db || !email) return ALLOWED;

  const rows = await db
    .select({ at: authAttempts.createdAt })
    .from(authAttempts)
    .where(
      and(
        eq(authAttempts.bucket, accountBucket(email)),
        eq(authAttempts.kind, "offerRequest"),
        gt(authAttempts.createdAt, new Date(Date.now() - OFFER_REQUEST_WINDOW_MS)),
      ),
    );

  return limitVerdict(rows.map(row => row.at), MAX_OFFER_REQUESTS_PER_ACCOUNT, new Date(), OFFER_REQUEST_WINDOW_MS);
}

/** Count one request. A seller reads it whether they accept it or not. */
export async function recordOfferRequest(email: string | null | undefined): Promise<void> {
  const db = await getDb();
  if (!db || !email) return;
  await db.insert(authAttempts).values([{ bucket: accountBucket(email), kind: "offerRequest" }]);
  await db.delete(authAttempts).where(
    and(eq(authAttempts.kind, "offerRequest"), lt(authAttempts.createdAt, new Date(Date.now() - OFFER_REQUEST_WINDOW_MS))),
  );
}

/**
 * May this account ask NetLet to fetch another outside page or image? Counted
 * per account over an hour — `MAX_IMPORTS_PER_ACCOUNT` says why. Keyed on the
 * account's id rather than its email, because an account without an email
 * would otherwise not be counted at all.
 */
const userBucket = (userId: number) => `user:${userId}`;

export async function checkImportAllowed(userId: number): Promise<RateVerdict> {
  const db = await getDb();
  if (!db) return ALLOWED;
  const rows = await db
    .select({ at: authAttempts.createdAt })
    .from(authAttempts)
    .where(
      and(
        eq(authAttempts.bucket, userBucket(userId)),
        eq(authAttempts.kind, "imageImport"),
        gt(authAttempts.createdAt, new Date(Date.now() - IMPORT_WINDOW_MS)),
      ),
    );
  return limitVerdict(rows.map(row => row.at), MAX_IMPORTS_PER_ACCOUNT, new Date(), IMPORT_WINDOW_MS);
}

/** Count one outside fetch. */
export async function recordImport(userId: number): Promise<void> {
  const db = await getDb();
  if (!db) return;
  await db.insert(authAttempts).values([{ bucket: userBucket(userId), kind: "imageImport" }]);
  await db.delete(authAttempts).where(
    and(eq(authAttempts.kind, "imageImport"), lt(authAttempts.createdAt, new Date(Date.now() - IMPORT_WINDOW_MS))),
  );
}

/**
 * One use of an hourly allowance on an account, taken only if there is one
 * left: the drawing features (3.3.4, 3.1.8, 3.5.3), each a model call that
 * costs NetLet a few cents and is asked for by a signed-in person. Counted in
 * the same table as every other ceiling, under a kind of its own, so pruning
 * one never touches another.
 */
export async function takeHourlyAllowance(userId: number, kind: "photoClean" | "photoCopy" | "tryOn" | "guideDraw" | "guideDraft" | "categorise" | "listingScreen" | "reviewPhoto" | "reviewScreen" | "orderHelp" | "profilePhoto" | "adminCopilot" | "subcatDraw" | "storeDocument" | "catalogue" | "photoSquare", max: number): Promise<boolean> {
  const db = await getDb();
  if (!db) return false;
  const bucket = `user:${userId}`;
  const since = new Date(Date.now() - 60 * 60 * 1000);
  const [counted] = await db
    .select({ n: sql<number>`count(*)::int` })
    .from(authAttempts)
    .where(and(eq(authAttempts.bucket, bucket), eq(authAttempts.kind, kind), gt(authAttempts.createdAt, since)));
  if ((counted?.n ?? 0) >= max) return false;
  await db.insert(authAttempts).values([{ bucket, kind }]);
  await db.delete(authAttempts).where(and(eq(authAttempts.kind, kind), lt(authAttempts.createdAt, since)));
  return true;
}


/**
 * This hour's payment tries (`Shared/commerce/paymentSettlement.ts`): the
 * payments this account started, those started from this address across
 * accounts, and this account's payments that failed or were backed out. A
 * card form is how stolen cards are tested, so `orders.paymentStart` asks
 * this first and refuses once any ceiling is reached.
 */
export async function paymentTries(userId: number, address: string | null | undefined): Promise<{ startsByAccount: number; startsByAddress: number; failuresByAccount: number }> {
  const db = await getDb();
  if (!db) return { startsByAccount: 0, startsByAddress: 0, failuresByAccount: 0 };
  const since = new Date(Date.now() - PAYMENT_TRY_WINDOW_MS);
  const counted = (bucket: string, kind: string) => db
    .select({ n: sql<number>`count(*)::int` })
    .from(authAttempts)
    .where(and(eq(authAttempts.bucket, bucket), eq(authAttempts.kind, kind), gt(authAttempts.createdAt, since)))
    .then(rows => rows[0]?.n ?? 0);
  const [startsByAccount, startsByAddress, failuresByAccount] = await Promise.all([
    counted(userBucket(userId), "paymentStart"),
    address ? counted(addressBucket(address), "paymentStart") : Promise.resolve(0),
    counted(userBucket(userId), "paymentFail"),
  ]);
  return { startsByAccount, startsByAddress, failuresByAccount };
}

/** A press on "Pay now", counted against the account and the address. */
export async function recordPaymentStart(userId: number, address: string | null | undefined): Promise<void> {
  const db = await getDb();
  if (!db) return;
  await db.insert(authAttempts).values([
    { bucket: userBucket(userId), kind: "paymentStart" },
    ...(address ? [{ bucket: addressBucket(address), kind: "paymentStart" }] : []),
  ]);
  await prunePaymentTries(db);
}

/** A payment that failed or was backed out, counted against the account. */
export async function recordPaymentFailure(userId: number): Promise<void> {
  const db = await getDb();
  if (!db) return;
  await db.insert(authAttempts).values([{ bucket: userBucket(userId), kind: "paymentFail" }]);
  await prunePaymentTries(db);
}

/* Its own kinds only: one table holds every ceiling. */
async function prunePaymentTries(db: NonNullable<Awaited<ReturnType<typeof getDb>>>): Promise<void> {
  await db.delete(authAttempts).where(and(
    inArray(authAttempts.kind, ["paymentStart", "paymentFail"]),
    lt(authAttempts.createdAt, new Date(Date.now() - PAYMENT_TRY_WINDOW_MS)),
  ));
}

/**
 * Spends a portal pass (`signPortalPass`): true the first time its id is
 * offered, false ever after. A pass travels in an address, so one that was
 * copied, or opened twice, must not sign anybody in a second time.
 *
 * Kept in this table under a kind of its own, the bucket being the pass's id,
 * and checked and written under a lock on that id, so two tabs offering one
 * pass at the same moment cannot both find it unspent. A pass lasts a minute;
 * a spent one is kept ten, then pruned, by its own kind alone.
 */
export async function spendPortalPass(id: string): Promise<boolean> {
  return spendOnce("portalPass", `pass:${id}`);
}

/**
 * Spends a Face ID sign-in challenge (`verifyFaceChallenge`) once, by the
 * portal pass's rule: a signature watched on its way in cannot be sent again.
 */
export async function spendFaceChallenge(id: string): Promise<boolean> {
  return spendOnce("faceChallenge", `face:${id}`);
}

/**
 * Spends a two-step ticket (`verifyTwoStepTicket`) once: a ticket that passed
 * its second step cannot start a second session.
 */
export async function spendTwoStepTicket(id: string): Promise<boolean> {
  return spendOnce("twoStepTicket", `twostep:${id}`);
}

/**
 * Wrong second steps against one account in the window (two-step sign-in):
 * each ticket is one sign-in, so this is what stops a run of tickets guessing
 * the six digits between them.
 */
export async function twoStepMissesFor(userId: number): Promise<number> {
  const db = await getDb();
  if (!db) return 0;
  return (await failuresIn(db, `twostep:${userId}`, "twoStepMiss")).length;
}

export async function recordTwoStepMiss(userId: number, address?: string | null): Promise<void> {
  const db = await getDb();
  if (!db) return;
  await db.insert(authAttempts).values([
    { bucket: `twostep:${userId}`, kind: "twoStepMiss" },
    ...(address ? [{ bucket: addressBucket(address), kind: "twoStepMiss" as const }] : []),
  ]);
  await prune(db);
}

/** Two-step misses from one address, across accounts. */
export async function twoStepMissesFrom(address: string | null | undefined): Promise<number> {
  const db = await getDb();
  if (!db || !address) return 0;
  return (await failuresIn(db, addressBucket(address), "twoStepMiss")).length;
}

/** A second step passed: the account's misses are forgiven, the address's are not. */
export async function clearTwoStepMisses(userId: number): Promise<void> {
  const db = await getDb();
  if (!db) return;
  await db.delete(authAttempts).where(and(eq(authAttempts.bucket, `twostep:${userId}`), eq(authAttempts.kind, "twoStepMiss")));
}

async function spendOnce(kind: "portalPass" | "faceChallenge" | "twoStepTicket", key: string): Promise<boolean> {
  const db = await getDb();
  if (!db) return false;
  const bucket = key.slice(0, 340);
  const spent = await db.transaction(async tx => {
    await tx.execute(sql`select pg_advisory_xact_lock(hashtext(${bucket}))`);
    const [seen] = await tx
      .select({ n: sql<number>`count(*)::int` })
      .from(authAttempts)
      .where(and(eq(authAttempts.bucket, bucket), eq(authAttempts.kind, kind)));
    if ((seen?.n ?? 0) > 0) return false;
    await tx.insert(authAttempts).values([{ bucket, kind }]);
    return true;
  });
  await db.delete(authAttempts).where(and(eq(authAttempts.kind, kind), lt(authAttempts.createdAt, new Date(Date.now() - 10 * 60 * 1000))));
  return spent;
}
