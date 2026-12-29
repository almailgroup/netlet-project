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
 *
 * **Asking takes a place** (`takePlaces`): the count and the row are one step
 * under a lock, so tries sent together cannot all read the same count and all
 * pass. `heldTries.ts` says how a place is kept or given back.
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
import { MAX_TWO_STEP_MISSES } from "../../../Shared/auth/twoStep.js";
import { getDb } from "./db.js";
import { hold, holdKey, holdsOpen, isHeld, keepHold } from "./heldTries.js";
import { mayStartPayment, PAYMENT_TRY_WINDOW_MS } from "../../../Shared/commerce/paymentSettlement.js";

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
const userBucket = (userId: number) => `user:${userId}`;
const twoStepBucket = (userId: number) => `twostep:${userId}`;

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

type Db = NonNullable<Awaited<ReturnType<typeof getDb>>>;
type Tx = Parameters<Parameters<Db["transaction"]>[0]>[0];
/** One thing being counted: tries of a kind against a bucket, and how many are let through. */
type Counted = { bucket: string; kind: string; max: number };

async function triesIn(db: Db | Tx, bucket: string, kind: string, windowMs: number): Promise<Date[]> {
  const rows = await db
    .select({ at: authAttempts.createdAt })
    .from(authAttempts)
    .where(and(eq(authAttempts.bucket, bucket), eq(authAttempts.kind, kind), gt(authAttempts.createdAt, new Date(Date.now() - windowMs))));
  return rows.map(row => row.at);
}

/** Waits for whoever else is counting against these, in one order so two callers cannot wait on each other. */
async function lockCounts(tx: Tx, keys: string[]): Promise<void> {
  for (const key of [...new Set(keys)].sort()) {
    await tx.execute(sql`select pg_advisory_xact_lock(hashtext(${key}))`);
  }
}

/**
 * Whether one more try is let through, taking its place in the same step.
 *
 * `counts` writes the place down for good, for a ceiling every request counts
 * against. `holds` keeps it only until the call ends unless the try is
 * recorded (`heldTries.ts`), for one that counts failures; outside a call
 * there is nobody to give it back, so it only looks. A refusal takes nothing.
 */
async function takePlaces(db: Db, what: Counted[], windowMs: number, mode: "counts" | "holds"): Promise<RateVerdict> {
  if (mode === "holds") {
    /* A call that asks twice about one thing is one try. */
    what = what.filter(one => !isHeld(holdKey(one.bucket, one.kind)));
  }
  if (what.length === 0) return ALLOWED;
  const verdictOf = async (from: Db | Tx) => {
    let verdict: RateVerdict = ALLOWED;
    for (const one of what) {
      verdict = strictest(verdict, limitVerdict(await triesIn(from, one.bucket, one.kind, windowMs), one.max, new Date(), windowMs));
    }
    return verdict;
  };
  if (mode === "holds" && !holdsOpen()) return verdictOf(db);
  return db.transaction(async tx => {
    await lockCounts(tx, what.map(one => holdKey(one.bucket, one.kind)));
    const verdict = await verdictOf(tx);
    if (!verdict.allowed) return verdict;
    const taken = await tx
      .insert(authAttempts)
      .values(what.map(({ bucket, kind }) => ({ bucket, kind })))
      .returning({ id: authAttempts.id, bucket: authAttempts.bucket, kind: authAttempts.kind });
    if (mode === "holds") for (const row of taken) hold(holdKey(row.bucket, row.kind), row.id);
    return verdict;
  });
}

/** Writes tries down: the place already held for one, or a new row. */
async function record(db: Db, tries: { bucket: string; kind: string }[]): Promise<void> {
  const fresh = tries.filter(one => !keepHold(holdKey(one.bucket, one.kind)));
  if (fresh.length > 0) await db.insert(authAttempts).values(fresh);
}

/** Drops a kind's rows once they are past its own window; the table holds every ceiling, so never another's. */
async function pruneKind(db: Db, kind: string, windowMs: number): Promise<void> {
  await db.delete(authAttempts).where(and(eq(authAttempts.kind, kind), lt(authAttempts.createdAt, new Date(Date.now() - windowMs))));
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

  return takePlaces(
    db,
    [
      ...(caller.email ? [{ bucket: accountBucket(caller.email), kind, max: MAX_FAILURES_PER_ACCOUNT }] : []),
      ...(caller.address ? [{ bucket: addressBucket(caller.address), kind, max: MAX_FAILURES_PER_ADDRESS }] : []),
    ],
    ATTEMPT_WINDOW_MS,
    "holds",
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

  await record(db, rows);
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
  return windowVerdict(address ? addressBucket(address) : null, "giftLookup", MAX_LOOKUPS_PER_ADDRESS, LOOKUP_WINDOW_MS);
}

/** Count one lookup, whatever it found. See `MAX_LOOKUPS_PER_ADDRESS`. */
export async function recordLookup(address: string | null | undefined): Promise<void> {
  await recordInWindow(address ? addressBucket(address) : null, "giftLookup", LOOKUP_WINDOW_MS);
}

/** Whether this address may search with another photo (3.1.6). Address only: whoever is asking is often signed out. */
export async function checkPhotoSearchAllowed(address: string | null | undefined): Promise<RateVerdict> {
  return windowVerdict(address ? addressBucket(address) : null, "photoSearch", MAX_PHOTO_SEARCH_PER_ADDRESS, PHOTO_SEARCH_WINDOW_MS);
}

/** Count one photo search, read or not — the call cost the same either way. */
export async function recordPhotoSearch(address: string | null | undefined): Promise<void> {
  await recordInWindow(address ? addressBucket(address) : null, "photoSearch", PHOTO_SEARCH_WINDOW_MS);
}

/** Whether this address may ask the model to refine another search. Every request counts. */
export async function checkSearchRefineAllowed(address: string | null | undefined): Promise<RateVerdict> {
  return windowVerdict(address ? addressBucket(address) : null, "searchRefine", MAX_SEARCH_REFINE_PER_ADDRESS, SEARCH_REFINE_WINDOW_MS);
}

/** Count one refinement, answered or not — the call cost the same either way. */
export async function recordSearchRefine(address: string | null | undefined): Promise<void> {
  await recordInWindow(address ? addressBucket(address) : null, "searchRefine", SEARCH_REFINE_WINDOW_MS);
}

/** Whether this address may ask what address another pin is on. Every request counts. */
export async function checkPlaceLookupAllowed(address: string | null | undefined): Promise<RateVerdict> {
  return windowVerdict(address ? addressBucket(address) : null, "placeLookup", MAX_PLACE_LOOKUPS_PER_ADDRESS, PLACE_LOOKUP_WINDOW_MS);
}

/** Count one address lookup, found or not. */
export async function recordPlaceLookup(address: string | null | undefined): Promise<void> {
  await recordInWindow(address ? addressBucket(address) : null, "placeLookup", PLACE_LOOKUP_WINDOW_MS);
}

/** Whether this address may have another code quoted. Only misses count. */
export async function checkVoucherAllowed(address: string | null | undefined): Promise<RateVerdict> {
  return windowVerdict(address ? addressBucket(address) : null, "voucherMiss", MAX_VOUCHER_MISSES_PER_ADDRESS, VOUCHER_MISS_WINDOW_MS);
}

/** Count a code that named nothing. */
export async function recordVoucherMiss(address: string | null | undefined): Promise<void> {
  await recordInWindow(address ? addressBucket(address) : null, "voucherMiss", VOUCHER_MISS_WINDOW_MS);
}

/** Whether this address may look an order up once more. Only misses count. */
export async function checkOrderLookupAllowed(address: string | null | undefined): Promise<RateVerdict> {
  return windowVerdict(address ? addressBucket(address) : null, "orderLookupMiss", MAX_ORDER_LOOKUP_MISSES_PER_ADDRESS, ORDER_LOOKUP_WINDOW_MS);
}

export async function recordOrderLookupMiss(address: string | null | undefined): Promise<void> {
  await recordInWindow(address ? addressBucket(address) : null, "orderLookupMiss", ORDER_LOOKUP_WINDOW_MS);
}

/** Whether this address may ask whose affiliate links a checkout came through. Every request counts. */
export async function checkSharerLookupAllowed(address: string | null | undefined): Promise<RateVerdict> {
  return windowVerdict(address ? addressBucket(address) : null, "sharerLookup", MAX_SHARER_LOOKUPS_PER_ADDRESS, SHARER_LOOKUP_WINDOW_MS);
}

export async function recordSharerLookup(address: string | null | undefined): Promise<void> {
  await recordInWindow(address ? addressBucket(address) : null, "sharerLookup", SHARER_LOOKUP_WINDOW_MS);
}

/* The two halves of a ceiling with one key. */
async function windowVerdict(bucket: string | null, kind: string, max: number, windowMs: number): Promise<RateVerdict> {
  const db = await getDb();
  if (!db || !bucket) return ALLOWED;
  return takePlaces(db, [{ bucket, kind, max }], windowMs, "holds");
}

async function recordInWindow(bucket: string | null, kind: string, windowMs: number): Promise<void> {
  const db = await getDb();
  if (!db || !bucket) return;
  await record(db, [{ bucket, kind }]);
  await pruneKind(db, kind, windowMs);
}

/* One use of an account's allowance, counted whatever comes of it. */
async function takeAllowance(userId: number, kind: string, max: number, windowMs: number): Promise<boolean> {
  const db = await getDb();
  if (!db) return false;
  if (!(await takePlaces(db, [{ bucket: userBucket(userId), kind, max }], windowMs, "counts")).allowed) return false;
  await pruneKind(db, kind, windowMs);
  return true;
}

/**
 * Whether the model may reorder this account's rail once more, counting the
 * call if so. One function rather than a check and a record, because the rail
 * is a read: there is no later moment to record it at.
 */
export async function takeRecommendModelCall(userId: number): Promise<boolean> {
  return takeAllowance(userId, "recommendModel", MAX_RECOMMEND_MODEL_PER_ACCOUNT, RECOMMEND_MODEL_WINDOW_MS);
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
  return windowVerdict(email ? accountBucket(email) : null, "offerRequest", MAX_OFFER_REQUESTS_PER_ACCOUNT, OFFER_REQUEST_WINDOW_MS);
}

/** Count one request. A seller reads it whether they accept it or not. */
export async function recordOfferRequest(email: string | null | undefined): Promise<void> {
  await recordInWindow(email ? accountBucket(email) : null, "offerRequest", OFFER_REQUEST_WINDOW_MS);
}

/**
 * May this account ask NetLet to fetch another outside page or image? Counted
 * per account over an hour — `MAX_IMPORTS_PER_ACCOUNT` says why. Keyed on the
 * account's id rather than its email, because an account without an email
 * would otherwise not be counted at all. Taken before the fetch: a page that
 * times out has still been asked for.
 */
export async function takeImport(userId: number): Promise<boolean> {
  const db = await getDb();
  if (!db) return true;
  return takeAllowance(userId, "imageImport", MAX_IMPORTS_PER_ACCOUNT, IMPORT_WINDOW_MS);
}

/**
 * One use of an hourly allowance on an account, taken only if there is one
 * left: the drawing features (3.3.4, 3.1.8, 3.5.3), each a model call that
 * costs NetLet a few cents and is asked for by a signed-in person. Counted in
 * the same table as every other ceiling, under a kind of its own, so pruning
 * one never touches another.
 */
export async function takeHourlyAllowance(userId: number, kind: "photoClean" | "photoCopy" | "tryOn" | "guideDraw" | "guideDraft" | "categorise" | "listingScreen" | "reviewPhoto" | "reviewScreen" | "orderHelp" | "profilePhoto" | "adminCopilot" | "subcatDraw" | "storeDocument" | "catalogue" | "photoSquare" | "paymentCheck", max: number): Promise<boolean> {
  return takeAllowance(userId, kind, max, 60 * 60 * 1000);
}


/**
 * This hour's payment tries (`Shared/commerce/paymentSettlement.ts`): the
 * payments this account started, those started from this address across
 * accounts, and this account's payments that failed or were backed out. A
 * card form is how stolen cards are tested, so `orders.paymentStart` takes
 * its place first (`takePaymentStart`) and refuses once any ceiling is reached.
 */
export async function paymentTries(userId: number, address: string | null | undefined): Promise<{ startsByAccount: number; startsByAddress: number; failuresByAccount: number }> {
  const db = await getDb();
  if (!db) return { startsByAccount: 0, startsByAddress: 0, failuresByAccount: 0 };
  return countPaymentTries(db, userId, address);
}

async function countPaymentTries(db: Db | Tx, userId: number, address: string | null | undefined): Promise<{ startsByAccount: number; startsByAddress: number; failuresByAccount: number }> {
  const counted = async (bucket: string, kind: string) => (await triesIn(db, bucket, kind, PAYMENT_TRY_WINDOW_MS)).length;
  return {
    startsByAccount: await counted(userBucket(userId), "paymentStart"),
    startsByAddress: address ? await counted(addressBucket(address), "paymentStart") : 0,
    failuresByAccount: await counted(userBucket(userId), "paymentFail"),
  };
}

/**
 * One press on "Pay now", let through and counted in one step, against the
 * account and the address: false once any of the hour's ceilings is reached.
 */
export async function takePaymentStart(userId: number, address: string | null | undefined): Promise<boolean> {
  const db = await getDb();
  if (!db) return true;
  const starts = [
    { bucket: userBucket(userId), kind: "paymentStart" },
    ...(address ? [{ bucket: addressBucket(address), kind: "paymentStart" }] : []),
  ];
  const allowed = await db.transaction(async tx => {
    await lockCounts(tx, starts.map(one => holdKey(one.bucket, one.kind)));
    if (!mayStartPayment(await countPaymentTries(tx, userId, address))) return false;
    await tx.insert(authAttempts).values(starts);
    return true;
  });
  await prunePaymentTries(db);
  return allowed;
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
 * Whether one more second step may be tried (two-step sign-in): fewer than
 * `MAX_TWO_STEP_MISSES` wrong ones against the account in the window, and the
 * sign-in's own ceiling from the address, across accounts. Each ticket is one
 * sign-in, so this is what stops a run of tickets guessing the six digits
 * between them.
 */
export async function checkTwoStepAllowed(userId: number, address?: string | null): Promise<boolean> {
  const db = await getDb();
  if (!db) return true;
  const verdict = await takePlaces(
    db,
    [
      { bucket: twoStepBucket(userId), kind: "twoStepMiss", max: MAX_TWO_STEP_MISSES },
      ...(address ? [{ bucket: addressBucket(address), kind: "twoStepMiss", max: MAX_FAILURES_PER_ADDRESS }] : []),
    ],
    ATTEMPT_WINDOW_MS,
    "holds",
  );
  return verdict.allowed;
}

export async function recordTwoStepMiss(userId: number, address?: string | null): Promise<void> {
  const db = await getDb();
  if (!db) return;
  await record(db, [
    { bucket: twoStepBucket(userId), kind: "twoStepMiss" },
    ...(address ? [{ bucket: addressBucket(address), kind: "twoStepMiss" }] : []),
  ]);
  await prune(db);
}

/** A second step passed: the account's misses are forgiven, the address's are not. */
export async function clearTwoStepMisses(userId: number): Promise<void> {
  const db = await getDb();
  if (!db) return;
  await db.delete(authAttempts).where(and(eq(authAttempts.bucket, twoStepBucket(userId)), eq(authAttempts.kind, "twoStepMiss")));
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
