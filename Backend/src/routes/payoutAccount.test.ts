/**
 * A store's payout account, through the router against a real Postgres
 * (migration 0098, `services/payoutHold.ts`).
 *
 * What must hold: a new IBAN is saved only with the saver's own password or a
 * code from their authenticator app; a wrong one changes nothing; the same
 * IBAN typed again, or one cleared, asks nothing. A saved change is kept (the
 * last four characters), every owner of the store is told, and the store's
 * payouts wait 72 hours — a run is refused until then. With the table
 * missing, the change is still confirmed and nothing is held.
 */
import { PGlite } from "@electric-sql/pglite";
import { drizzle } from "drizzle-orm/pglite";
import { eq, sql } from "drizzle-orm";
import { readFileSync, readdirSync } from "node:fs";
import path from "node:path";
import { afterEach, beforeAll, describe, expect, it, vi } from "vitest";
import { authAttempts, notifications, payoutAccountChanges, users, vendorMembers, vendors, type User } from "../../database/schema.js";
import { PAYOUT_HOLD_MS } from "../../../Shared/inventory/payoutHold.js";

let db: ReturnType<typeof drizzle>;
let client: PGlite;
let appRouter: any;
let auth: typeof import("../core/auth.js");
let totp: typeof import("../core/totp.js");
let twoStep: typeof import("../services/twoStep.js");
let hold: typeof import("../services/payoutHold.js");
const PASSWORD = "a-long-enough-password";
const FIRST = "KW81CBKU0000000000001234560101";
const SECOND = "KW14NBOK0000000000009876543210";
let serial = 0;

/** NetLet's app on a phone, where an administrator signs in. */
function app() {
  const jar = new Map<string, string>();
  return {
    req() {
      const cookie = [...jar].map(([name, value]) => `${name}=${value}`).join("; ");
      return { protocol: "https", hostname: "netlet.test", ip: "10.30.0.1", headers: { host: "netlet.test", "user-agent": "NetLet/1.0 (iPhone; iOS 18.0)", ...(cookie ? { cookie } : {}) } } as never;
    },
    res() {
      return { cookie: (name: string, value: string) => { jar.set(name, value); }, clearCookie: (name: string) => { jar.delete(name); } } as never;
    },
  };
}
type Device = ReturnType<typeof app>;

async function callerFor(device: Device) {
  return appRouter.createCaller({ user: await auth.authenticateRequest(device.req(), device.res()), req: device.req(), res: device.res() });
}

async function account(role: "user" | "admin"): Promise<User> {
  const { hashPassword } = await import("../core/password.js");
  serial += 1;
  const [row] = await db.insert(users).values({ email: `payout${serial}@example.com`, passwordHash: await hashPassword(PASSWORD), name: `Person ${serial}`, role }).returning();
  return row as User;
}

/** An administrator signed in on the app with two-step sign-in set up, as NetLet's people must be. */
async function administrator(): Promise<{ device: Device; secret: string }> {
  const user = await account("admin");
  const device = app();
  await appRouter.createCaller({ user: null, req: device.req(), res: device.res() }).auth.login({ email: user.email, password: PASSWORD });
  const caller = await callerFor(device);
  const { secret } = await caller.auth.twoStepBegin();
  await caller.auth.twoStepConfirm({ code: totp.codeFor(secret, totp.stepAt(Date.now())) });
  return { device, secret };
}

/** A store with an account on file and an owner to tell. */
async function store(iban: string | null = FIRST): Promise<{ id: number; owner: User }> {
  serial += 1;
  const [row] = await db.insert(vendors).values({ name: `Payout Store ${serial}`, slug: `payout-store-${serial}`, status: "approved", payoutIban: iban }).returning();
  const owner = await account("user");
  await db.insert(vendorMembers).values({ vendorId: row.id, userId: owner.id, role: "owner" });
  return { id: row.id, owner };
}

const ibanOf = async (vendorId: number) => (await db.select({ iban: vendors.payoutIban }).from(vendors).where(eq(vendors.id, vendorId)))[0]?.iban;
const refusal = (promise: Promise<unknown>) => promise.then(() => "saved", (error: Error) => error.message);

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
  hold = await import("../services/payoutHold.js");
}, 60_000);

afterEach(async () => {
  await db.delete(authAttempts);
  twoStep.forgetGate();
});

describe("a store's payout account", () => {
  it("is changed only with the saver's own password or code, and the owners are told", async () => {
    const { device, secret } = await administrator();
    const shop = await store();
    const caller = await callerFor(device);

    expect(await refusal(caller.inventory.vendors.updateProfile({ vendorId: shop.id, payoutIban: SECOND }))).toBe("payout.confirmNeeded");
    expect(await refusal(caller.inventory.vendors.updateProfile({ vendorId: shop.id, payoutIban: SECOND, confirm: "not-the-password" }))).toBe("payout.confirmWrong");
    expect(await ibanOf(shop.id)).toBe(FIRST);
    expect(await db.select().from(payoutAccountChanges).where(eq(payoutAccountChanges.vendorId, shop.id))).toHaveLength(0);

    /* A code from the app, after the wrong one: the account is changed. */
    const code = totp.codeFor(secret, totp.stepAt(Date.now() + 30_000));
    expect(await refusal(caller.inventory.vendors.updateProfile({ vendorId: shop.id, payoutIban: SECOND, confirm: code }))).toBe("saved");
    expect(await ibanOf(shop.id)).toBe(SECOND);
    const [change] = await db.select().from(payoutAccountChanges).where(eq(payoutAccountChanges.vendorId, shop.id));
    expect(change).toMatchObject({ oldLast4: "0101", newLast4: "3210" });
    const told = await db.select().from(notifications).where(eq(notifications.userId, shop.owner.id));
    expect(told.map(notice => notice.kind)).toEqual(["seller_payout_account_changed"]);
    expect(told[0].params).toMatchObject({ last4: "3210", hours: "72" });

    /* The same account typed again, with spaces, moves nothing and asks nothing. */
    expect(await refusal(caller.inventory.vendors.updateProfile({ vendorId: shop.id, payoutIban: "KW14 NBOK 0000 0000 0000 9876 5432 10" }))).toBe("saved");
    /* Nor does clearing it: nothing is sent anywhere. */
    expect(await refusal(caller.inventory.vendors.updateProfile({ vendorId: shop.id, payoutIban: "" }))).toBe("saved");
    expect(await ibanOf(shop.id)).toBeNull();
    /* Setting one on a store with none is still a move, and asks. */
    expect(await refusal(caller.inventory.vendors.updateProfile({ vendorId: shop.id, payoutIban: FIRST }))).toBe("payout.confirmNeeded");
    expect(await refusal(caller.inventory.vendors.updateProfile({ vendorId: shop.id, payoutIban: FIRST, confirm: PASSWORD }))).toBe("saved");
    expect(await db.select().from(payoutAccountChanges).where(eq(payoutAccountChanges.vendorId, shop.id))).toHaveLength(2);
  });

  it("holds the store's payouts for 72 hours after a change", async () => {
    const { device } = await administrator();
    const shop = await store();
    const caller = await callerFor(device);
    await caller.inventory.vendors.updateProfile({ vendorId: shop.id, payoutIban: SECOND, confirm: PASSWORD });

    expect(await refusal(caller.finance.preparePayout({ vendorId: shop.id }))).toBe("payouts.accountHeld");
    const held = await hold.holdsFor(db as never, [shop.id]);
    expect(held.get(shop.id)!.getTime()).toBeGreaterThan(Date.now() + PAYOUT_HOLD_MS - 60_000);

    /* 73 hours on, the hold has passed: the run asks the ledger again (and
       finds nothing owed, this store having sold nothing). */
    await db.update(payoutAccountChanges).set({ changedAt: new Date(Date.now() - PAYOUT_HOLD_MS - 3_600_000) }).where(eq(payoutAccountChanges.vendorId, shop.id));
    expect(await refusal(caller.finance.preparePayout({ vendorId: shop.id }))).toBe("payouts.nothingDue");
  });

  it("refuses a store's own people, who may not change it, without asking them anything", async () => {
    const shop = await store();
    const device = app();
    await appRouter.createCaller({ user: null, req: device.req(), res: device.res() }).auth.login({ email: shop.owner.email, password: PASSWORD });
    const caller = await callerFor(device);
    const answer = await refusal(caller.inventory.vendors.updateProfile({ vendorId: shop.id, payoutIban: SECOND }));
    expect(answer).not.toBe("saved");
    expect(answer).not.toBe("payout.confirmNeeded");
    expect(await ibanOf(shop.id)).toBe(FIRST);
  });

  it("still asks, and holds nothing, before 0098 is pasted", async () => {
    const { device } = await administrator();
    const shop = await store();
    const caller = await callerFor(device);
    await db.execute(sql`alter table payout_account_changes rename to payout_account_changes_away`);
    hold.forgetPayoutHoldReadiness();
    try {
      expect(await refusal(caller.inventory.vendors.updateProfile({ vendorId: shop.id, payoutIban: SECOND }))).toBe("payout.confirmNeeded");
      expect(await refusal(caller.inventory.vendors.updateProfile({ vendorId: shop.id, payoutIban: SECOND, confirm: PASSWORD }))).toBe("saved");
      expect(await refusal(caller.finance.preparePayout({ vendorId: shop.id }))).toBe("payouts.nothingDue");
    } finally {
      await db.execute(sql`alter table payout_account_changes_away rename to payout_account_changes`);
      hold.forgetPayoutHoldReadiness();
    }
  });
});
