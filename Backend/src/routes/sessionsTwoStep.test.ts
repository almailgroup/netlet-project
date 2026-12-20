/**
 * Sessions NetLet can end, and two-step sign-in, through the router and the
 * request's own check (`authenticateRequest`), against a real Postgres
 * (migration 0098).
 *
 * What must hold: every sign-in is a session the account can see and end;
 * signing out ends it for good, so a copied cookie is refused; a changed
 * password and a reset sign every other device out; a sign-in from before
 * 0098 is given a session of its own, and "sign out everywhere" refuses it;
 * a session past its clocks is refused. An account with two-step sign-in on
 * is handed a ticket in place of a session, and only the right code — each
 * once — starts one; five wrong codes refuse even the right one. An
 * administrator, a granted employee and a store's owner or manager carry
 * none of their rights until they have set it up. With the tables missing,
 * signing in works as it always did.
 */
import { PGlite } from "@electric-sql/pglite";
import { drizzle } from "drizzle-orm/pglite";
import { eq, sql } from "drizzle-orm";
import { readFileSync, readdirSync } from "node:fs";
import path from "node:path";
import { afterEach, beforeAll, describe, expect, it, vi } from "vitest";
import { auditLog, authAttempts, notifications, staffGrants, twoFactor, userSessions, users, vendorMembers, vendors, type User } from "../../database/schema.js";
import { COOKIE_NAME } from "../../../Shared/const.js";
import { portalSideFor } from "../../../Shared/portal.js";
import { MAX_TWO_STEP_MISSES } from "../../../Shared/auth/twoStep.js";

let db: ReturnType<typeof drizzle>;
let client: PGlite;
let appRouter: any;
let auth: typeof import("../core/auth.js");
let totp: typeof import("../core/totp.js");
let twoStep: typeof import("../services/twoStep.js");
let sessions: typeof import("../services/sessions.js");
let actorOf: typeof import("../services/inventory.js")["resolveActor"];
const PASSWORD = "a-long-enough-password";
let serial = 0;

/** One browser: its cookies, kept the way a browser keeps them. */
function browser(host = "netlet.test", ua = "Mozilla/5.0 (Macintosh; Intel Mac OS X 14_0) AppleWebKit/605.1.15 (KHTML, like Gecko) Version/17.0 Safari/605.1.15") {
  const jar = new Map<string, string>();
  return {
    jar,
    req() {
      const cookie = [...jar].map(([name, value]) => `${name}=${value}`).join("; ");
      return { protocol: "https", hostname: host, ip: "10.20.0.1", headers: { host, "user-agent": ua, ...(cookie ? { cookie } : {}) } } as never;
    },
    res() {
      return {
        cookie: (name: string, value: string) => { jar.set(name, value); },
        clearCookie: (name: string) => { jar.delete(name); },
      } as never;
    },
  };
}
type Browser = ReturnType<typeof browser>;

/** NetLet's app on a phone: an administrator is not turned away there, as in a browser on the shop. */
const app = () => browser("netlet.test", "NetLet/1.0 (iPhone; iOS 18.0)");

/** What a request from this browser is signed in as. */
const seen = (device: Browser) => auth.authenticateRequest(device.req(), device.res());

async function callerFor(device: Browser) {
  return appRouter.createCaller({ user: await seen(device), req: device.req(), res: device.res() });
}

async function account(role: "user" | "admin" = "user"): Promise<User> {
  const { hashPassword } = await import("../core/password.js");
  serial += 1;
  const [row] = await db
    .insert(users)
    .values({ email: `session${serial}@example.com`, passwordHash: await hashPassword(PASSWORD), name: `Person ${serial}`, role })
    .returning();
  return row as User;
}

async function signIn(user: User, device = browser()): Promise<Browser> {
  await appRouter.createCaller({ user: null, req: device.req(), res: device.res() }).auth.login({ email: user.email, password: PASSWORD });
  return device;
}

/** Two-step sign-in set up for an account signed in on this browser; answers the key and the backup codes. */
async function turnOn(device: Browser): Promise<{ secret: string; backup: string[] }> {
  const caller = await callerFor(device);
  const { secret } = await caller.auth.twoStepBegin();
  const { backupCodes } = await caller.auth.twoStepConfirm({ code: totp.codeFor(secret, totp.stepAt(Date.now())) });
  return { secret, backup: backupCodes };
}

/** The ticket a sign-in hands back in place of a session. */
async function ticketFor(user: User, device = browser()): Promise<string> {
  try {
    await appRouter.createCaller({ user: null, req: device.req(), res: device.res() }).auth.login({ email: user.email, password: PASSWORD });
  } catch (error) {
    expect((error as Error).message).toBe("auth.twoStepNeeded");
    return (error as { ticket: string }).ticket;
  }
  throw new Error("the sign-in asked for no second step");
}

beforeAll(async () => {
  client = new PGlite();
  db = drizzle(client);
  const dir = path.resolve(import.meta.dirname, "../../database");
  for (const file of readdirSync(dir).filter(n => n.endsWith(".sql")).sort()) {
    for (const statement of readFileSync(path.join(dir, file), "utf-8").split("--> statement-breakpoint")) {
      if (statement.trim()) await client.exec(statement);
    }
  }
  vi.doMock("../services/db", async importOriginal => {
    const actual = await importOriginal<typeof import("../services/db")>();
    return {
      ...actual,
      getDb: async () => db,
      getUserById: async (id: number) => (await db.select().from(users).where(eq(users.id, id)).limit(1))[0],
      touchLastSignedIn: async () => {},
    };
  });
  vi.stubEnv("JWT_SECRET", "a-test-secret-for-signing-sessions-0123456789");
  vi.stubEnv("DATABASE_URL", "postgres://unused@localhost:5432/unused");
  ({ appRouter } = await import("./index.js"));
  auth = await import("../core/auth.js");
  totp = await import("../core/totp.js");
  twoStep = await import("../services/twoStep.js");
  sessions = await import("../services/sessions.js");
  ({ resolveActor: actorOf } = await import("../services/inventory.js"));
}, 60_000);

afterEach(async () => {
  await db.delete(authAttempts);
  twoStep.forgetGate();
  vi.unstubAllEnvs();
  vi.stubEnv("JWT_SECRET", "a-test-secret-for-signing-sessions-0123456789");
  vi.stubEnv("DATABASE_URL", "postgres://unused@localhost:5432/unused");
});

describe("sessions NetLet can end", () => {
  it("makes every sign-in a session the account can see, and end from another device", async () => {
    const user = await account();
    const laptop = await signIn(user);
    const phone = await signIn(user, browser("netlet.test", "NetLet/1.0 (iPhone; iOS 18.0)"));
    const here = await seen(laptop);
    expect(here?.sessionId).toMatch(/^[0-9a-f]{64}$/);
    const listed = await (await callerFor(laptop)).auth.sessions();
    expect(listed.ready).toBe(true);
    expect(listed.sessions).toHaveLength(2);
    expect(listed.sessions[0]).toMatchObject({ current: true, side: "shop", device: "Safari on Mac" });
    expect(listed.sessions[1]).toMatchObject({ current: false, side: "app" });
    expect(await seen(phone)).not.toBeNull();
    await (await callerFor(laptop)).auth.endSession({ id: listed.sessions[1].id });
    expect(await seen(phone)).toBeNull();
    expect(await seen(laptop)).not.toBeNull();
  });

  it("ends the session for good on signing out, so a copy of the cookie is refused", async () => {
    const user = await account();
    const laptop = await signIn(user);
    const copied = laptop.jar.get(COOKIE_NAME)!;
    await (await callerFor(laptop)).auth.logout();
    const thief = browser();
    thief.jar.set(COOKIE_NAME, copied);
    expect(await seen(thief)).toBeNull();
  });

  it("signs every other device out when the password changes", async () => {
    const user = await account();
    const laptop = await signIn(user);
    const phone = await signIn(user);
    await (await callerFor(laptop)).auth.changePassword({ currentPassword: PASSWORD, newPassword: "another-long-enough-password" });
    expect(await seen(phone)).toBeNull();
    expect(await seen(laptop)).not.toBeNull();
  });

  it("gives a sign-in from before 0098 a session of its own, and refuses it after signing out everywhere", async () => {
    const user = await account();
    const old = browser();
    old.jar.set(COOKIE_NAME, await auth.signSession(user.id));
    const otherOld = browser();
    otherOld.jar.set(COOKIE_NAME, await auth.signSession(user.id));
    const before = old.jar.get(COOKIE_NAME);
    const upgraded = await seen(old);
    expect(upgraded?.sessionId).toMatch(/^[0-9a-f]{64}$/);
    expect(old.jar.get(COOKIE_NAME)).not.toBe(before);
    expect((await auth.readSession(old.jar.get(COOKIE_NAME)))?.sid).toBeTruthy();
    /* The other old cookie is still a sign-in before anybody signs out everywhere. */
    await new Promise(resolve => setTimeout(resolve, 1100));
    const fresh = await signIn(user);
    const ended = await (await callerFor(fresh)).auth.endOtherSessions();
    expect(ended.ended).toBeGreaterThanOrEqual(1);
    const stale = browser();
    stale.jar.set(COOKIE_NAME, (otherOld.jar.get(COOKIE_NAME))!);
    expect(await seen(stale)).toBeNull();
    expect(await seen(old)).toBeNull();
    expect(await seen(fresh)).not.toBeNull();
  });

  it("refuses a session past its idle clock, an administrator's sooner", async () => {
    const shopper = await account();
    const admin = await account("admin");
    const a = await signIn(shopper);
    const b = await signIn(admin, app());
    await db.update(userSessions).set({ lastSeenAt: sql`now() - interval '3 days'` }).where(eq(userSessions.userId, shopper.id));
    await db.update(userSessions).set({ lastSeenAt: sql`now() - interval '3 days'` }).where(eq(userSessions.userId, admin.id));
    expect(await seen(a)).not.toBeNull();
    expect(await seen(b)).toBeNull();
    await db.update(userSessions).set({ lastSeenAt: sql`now() - interval '91 days'` }).where(eq(userSessions.userId, shopper.id));
    expect(await seen(a)).toBeNull();
  });
});

describe("two-step sign-in", () => {
  it("asks for a code once it is on, and starts the session only on the right one", async () => {
    const user = await account();
    const laptop = await signIn(user);
    const phone = await signIn(user);
    const { secret } = await turnOn(laptop);
    /* Turning it on signed the other device out: from now on it needs a code too. */
    expect(await seen(phone)).toBeNull();
    expect(await seen(laptop)).not.toBeNull();

    const device = browser();
    const ticket = await ticketFor(user, device);
    expect(device.jar.has(COOKIE_NAME)).toBe(false);
    const anonymous = appRouter.createCaller({ user: null, req: device.req(), res: device.res() });
    await expect(anonymous.auth.twoStepVerify({ ticket, code: "000000" })).rejects.toThrow("auth.twoStepWrongCode");
    /* The next step's code: the one turnOn spent cannot be used again. */
    const next = totp.codeFor(secret, totp.stepAt(Date.now()) + 1);
    const signed = await anonymous.auth.twoStepVerify({ ticket, code: next });
    expect(signed.id).toBe(user.id);
    expect(signed.usedBackupCode).toBe(false);
    expect(await seen(device)).not.toBeNull();
    /* A ticket starts one session; a code works once. */
    await expect(anonymous.auth.twoStepVerify({ ticket, code: next })).rejects.toThrow();
    const again = await ticketFor(user);
    await expect(anonymous.auth.twoStepVerify({ ticket: again, code: next })).rejects.toThrow("auth.twoStepWrongCode");
  });

  it("takes each backup code once", async () => {
    const user = await account();
    const { backup } = await turnOn(await signIn(user));
    expect(backup).toHaveLength(10);
    const device = browser();
    const anonymous = appRouter.createCaller({ user: null, req: device.req(), res: device.res() });
    const first = await anonymous.auth.twoStepVerify({ ticket: await ticketFor(user), code: backup[0].toLowerCase() });
    expect(first.usedBackupCode).toBe(true);
    await expect(anonymous.auth.twoStepVerify({ ticket: await ticketFor(user), code: backup[0] })).rejects.toThrow("auth.twoStepWrongCode");
    expect((await (await callerFor(device)).auth.twoStep()).backupLeft).toBe(9);
  });

  it("refuses even the right code after five wrong ones", async () => {
    const user = await account();
    const { secret } = await turnOn(await signIn(user));
    const device = browser();
    const anonymous = appRouter.createCaller({ user: null, req: device.req(), res: device.res() });
    for (let miss = 0; miss < MAX_TWO_STEP_MISSES; miss++) {
      await expect(anonymous.auth.twoStepVerify({ ticket: await ticketFor(user), code: "123456" })).rejects.toThrow("auth.twoStepWrongCode");
    }
    const right = totp.codeFor(secret, totp.stepAt(Date.now()) + 1);
    await expect(anonymous.auth.twoStepVerify({ ticket: await ticketFor(user), code: right })).rejects.toThrow("auth.tooManyAttempts");
  });

  it("carries the ticket back in the error the page reads", async () => {
    const user = await account();
    await turnOn(await signIn(user));
    let caught: unknown;
    try {
      await ticketFor(user);
      await appRouter.createCaller({ user: null, req: browser().req(), res: browser().res() }).auth.login({ email: user.email, password: PASSWORD });
    } catch (error) {
      caught = error;
    }
    const formatter = appRouter._def._config.errorFormatter;
    const shape = formatter({ shape: { message: "auth.twoStepNeeded", code: -32001, data: { code: "UNAUTHORIZED" } }, error: caught, ctx: undefined, path: "auth.login", input: undefined, type: "mutation" });
    expect(shape.data.twoStepTicket).toBe((caught as { ticket: string }).ticket);
  });

  it("asks for the password, or a sign-in a moment ago, before setting it up", async () => {
    const user = await account();
    const laptop = await signIn(user);
    await db.update(userSessions).set({ createdAt: sql`now() - interval '1 hour'` }).where(eq(userSessions.userId, user.id));
    const caller = await callerFor(laptop);
    await expect(caller.auth.twoStepBegin()).rejects.toThrow("twoStep.signInAgain");
    await expect(caller.auth.twoStepBegin({ password: "not-the-password" })).rejects.toThrow("auth.wrongCurrentPassword");
    expect((await caller.auth.twoStepBegin({ password: PASSWORD })).uri).toMatch(/^otpauth:\/\/totp\/NetLet:/);
  });

  it("turns off only with a code", async () => {
    const user = await account();
    const laptop = await signIn(user);
    const { secret } = await turnOn(laptop);
    const caller = await callerFor(laptop);
    await expect(caller.auth.twoStepOff({ code: "999999" })).rejects.toThrow("auth.twoStepWrongCode");
    await caller.auth.twoStepOff({ code: totp.codeFor(secret, totp.stepAt(Date.now()) + 1) });
    const [row] = await db.select().from(twoFactor).where(eq(twoFactor.userId, user.id));
    expect(row).toBeUndefined();
    expect((await appRouter.createCaller({ user: null, req: browser().req(), res: browser().res() }).auth.login({ email: user.email, password: PASSWORD })).id).toBe(user.id);
  });
});

describe("rights held back until two-step sign-in is set up", () => {
  it("holds an administrator's, and gives them back once it is on", async () => {
    const admin = await account("admin");
    const device = await signIn(admin, browser("admin.netlet.test"));
    vi.stubEnv("PORTAL_DOMAIN", "netlet.test");
    const held = await seen(device);
    expect(held?.role).toBe("user");
    expect(held?.twoStepHeld).toBe("admin");
    const actor = await actorOf(held!);
    expect(actor).toMatchObject({ kind: "customer", twoStepNeeded: "admin" });
    expect(portalSideFor(actor)).toBe("admin");
    expect((await (await callerFor(device)).auth.twoStep()).required).toBe(true);
    await turnOn(device);
    const after = await seen(device);
    expect(after?.role).toBe("admin");
    expect(after?.twoStepHeld).toBeUndefined();
  });

  it("holds a store owner's and manager's, not a store's staff", async () => {
    const owner = await account();
    const staff = await account();
    const [store] = await db.insert(vendors).values({ slug: `held-${serial}`, name: "Held store" }).returning();
    await db.insert(vendorMembers).values([{ vendorId: store.id, userId: owner.id, role: "owner" }, { vendorId: store.id, userId: staff.id, role: "staff" }]);
    const ownersDevice = await signIn(owner);
    const staffDevice = await signIn(staff);
    const heldOwner = await seen(ownersDevice);
    expect(heldOwner?.twoStepHeld).toBe("vendor");
    expect(await actorOf(heldOwner!)).toMatchObject({ kind: "customer", twoStepNeeded: "vendor" });
    const staffSeen = await seen(staffDevice);
    expect(staffSeen?.twoStepHeld).toBeUndefined();
    expect(await actorOf(staffSeen!)).toMatchObject({ kind: "vendor", role: "staff" });
    vi.stubEnv("TWO_STEP", "off");
    twoStep.forgetGate();
    expect((await seen(ownersDevice))?.twoStepHeld).toBeUndefined();
  });

  it("holds a granted employee's", async () => {
    const employee = await account();
    await db.insert(staffGrants).values({ userId: employee.id, capability: "vendor.setCommission" });
    const device = await signIn(employee, app());
    const held = await seen(device);
    expect(held?.twoStepHeld).toBe("admin");
    expect(await actorOf(held!)).toMatchObject({ kind: "customer", twoStepNeeded: "admin" });
  });
});

describe("an administrator clearing two-step sign-in for a lost phone", () => {
  it("clears it, signs the account out everywhere, and is on the trail; never one's own or the owner's", async () => {
    const admin = await account("admin");
    const desk = await signIn(admin, app());
    await turnOn(desk);
    const shopper = await account();
    const phone = await signIn(shopper);
    await turnOn(phone);
    expect((await db.select().from(twoFactor).where(eq(twoFactor.userId, shopper.id))).length).toBe(1);

    const caller = await callerFor(desk);
    expect(await caller.inventory.people.resetTwoStep({ userId: shopper.id })).toEqual({ reset: true });
    expect(await db.select().from(twoFactor).where(eq(twoFactor.userId, shopper.id))).toEqual([]);
    /* The shopper's phone is signed out: whoever has it cannot carry on. */
    expect(await seen(phone)).toBeNull();
    const trail = await db.select().from(auditLog).where(eq(auditLog.action, "user.resetTwoStep"));
    expect(trail.map(row => row.subjectId)).toContain(shopper.id);
    /* Asked again, there is nothing to reset, and nothing more on the trail. */
    expect(await caller.inventory.people.resetTwoStep({ userId: shopper.id })).toEqual({ reset: false });
    expect((await db.select().from(auditLog).where(eq(auditLog.action, "user.resetTwoStep"))).length).toBe(trail.length);

    await expect(caller.inventory.people.resetTwoStep({ userId: admin.id })).rejects.toThrow("twoStep.resetSelf");

    /* A shopper cannot reach it at all. */
    const other = await account();
    const otherDevice = await signIn(other);
    await expect((await callerFor(otherDevice)).inventory.people.resetTwoStep({ userId: shopper.id })).rejects.toThrow();
  });

  it("refuses the owner's", async () => {
    const owner = await account("admin");
    const admin = await account("admin");
    const { ENV } = await import("../core/env.js");
    const before = ENV.ownerEmail;
    ENV.ownerEmail = owner.email!;
    vi.stubEnv("ADMIN_DEVICES", "off");
    try {
      const desk = await signIn(admin, app());
      await turnOn(desk);
      await expect((await callerFor(desk)).inventory.people.resetTwoStep({ userId: owner.id })).rejects.toThrow("twoStep.resetOwner");
    } finally {
      ENV.ownerEmail = before;
    }
  });
});

describe("a spike of failed sign-ins", () => {
  it("tells NetLet's administrators once, when failures across the shop pass the line", async () => {
    const { SIGN_IN_SPIKE_FAILURES } = await import("../../../Shared/auth/rateLimit.js");
    const rate = await import("../services/rateLimit.js");
    const admin = await account("admin");
    const told = async () => (await db.select().from(notifications).where(eq(notifications.kind, "staff_sign_in_spike"))).filter(row => row.userId === admin.id);
    /* One short of the line, from many addresses: nothing said. */
    await db.insert(authAttempts).values(Array.from({ length: SIGN_IN_SPIKE_FAILURES - 2 }, (_, n) => ({ bucket: `address:10.9.${Math.floor(n / 250)}.${n % 250}`, kind: "login" as const })));
    rate.forgetSpikeWatch();
    const someone = await account();
    const wrong = (device: Browser) => appRouter.createCaller({ user: null, req: device.req(), res: device.res() }).auth.login({ email: someone.email, password: "not-the-password-at-all" });
    await expect(wrong(browser())).rejects.toThrow();
    expect(await told()).toEqual([]);
    /* The next failure crosses it. */
    rate.forgetSpikeWatch();
    await expect(wrong(browser())).rejects.toThrow();
    const first = await told();
    expect(first).toHaveLength(1);
    expect(first[0]!.params).toMatchObject({ minutes: "15" });
    /* More failures in the same hour say nothing more. */
    rate.forgetSpikeWatch();
    await expect(wrong(browser())).rejects.toThrow();
    expect(await told()).toHaveLength(1);
  });
});

describe("before 0098 is pasted", () => {
  it("signs in as it always did, with nothing asked and nothing held", async () => {
    const admin = await account("admin");
    const laptop = await signIn(admin, app());
    await turnOn(laptop);
    await client.exec(`alter table two_factor rename to two_factor_away; alter table user_sessions rename to user_sessions_away; alter table session_resets rename to session_resets_away;`);
    twoStep.forgetTwoStepReadiness();
    sessions.forgetSessionsReadiness();
    try {
      const device = await signIn(admin, app());
      const signed = await seen(device);
      expect(signed?.role).toBe("admin");
      expect(signed?.sessionId).toBeUndefined();
      expect((await (await callerFor(device)).auth.sessions()).ready).toBe(false);
    } finally {
      await client.exec(`alter table two_factor_away rename to two_factor; alter table user_sessions_away rename to user_sessions; alter table session_resets_away rename to session_resets;`);
      twoStep.forgetTwoStepReadiness();
      sessions.forgetSessionsReadiness();
    }
  });
});
