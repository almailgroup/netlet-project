/**
 * Starting a payment is limited, through the router, against a real Postgres
 * (`Shared/commerce/paymentSettlement.ts`): a card form is how stolen cards
 * are tested, so every press on "Pay now" counts against the account and the
 * address, a run of failed or backed-out payments stops more for the hour,
 * and past a ceiling the press is refused as `payment.tooManyTries` before
 * anything is started.
 */
import { PGlite } from "@electric-sql/pglite";
import { drizzle } from "drizzle-orm/pglite";
import { eq } from "drizzle-orm";
import { readFileSync, readdirSync } from "node:fs";
import path from "node:path";
import { afterEach, beforeAll, describe, expect, it, vi } from "vitest";
import { authAttempts, featureSwitches, users, type User } from "../../database/schema.js";
import {
  MAX_PAYMENT_CHECKS_PER_HOUR,
  MAX_PAYMENT_FAILURES_PER_HOUR,
  MAX_PAYMENT_STARTS_PER_ADDRESS,
  MAX_PAYMENT_STARTS_PER_HOUR,
} from "../../../Shared/commerce/paymentSettlement.js";

let db: ReturnType<typeof drizzle>;
let client: PGlite;
let appRouter: any;
let serial = 0;

beforeAll(async () => {
  client = new PGlite();
  db = drizzle(client);
  const dir = path.resolve(import.meta.dirname, "../../database");
  for (const file of readdirSync(dir).filter(n => n.endsWith(".sql")).sort()) {
    for (const statement of readFileSync(path.join(dir, file), "utf-8").split("--> statement-breakpoint")) {
      if (statement.trim()) await client.exec(statement);
    }
  }
  vi.doMock("../services/db", async importOriginal => ({
    ...(await importOriginal<typeof import("../services/db")>()),
    getDb: async () => db,
  }));
  vi.stubEnv("JWT_SECRET", "a-test-secret-for-signing-sessions-0123456789");
  vi.stubEnv("DATABASE_URL", "postgres://unused@localhost:5432/unused");
  ({ appRouter } = await import("./index.js"));
  await db.insert(featureSwitches).values({ key: "testPayments", enabled: true });
}, 60_000);

afterEach(async () => {
  await db.delete(authAttempts);
});

async function shopper(): Promise<User> {
  serial += 1;
  const [row] = await db.insert(users).values({ email: `payer${serial}@example.com`, name: `Payer ${serial}` }).returning();
  return row as User;
}

function caller(user: User, ip = "10.30.0.1") {
  const req = { protocol: "https", hostname: "netlet.test", ip, headers: { host: "netlet.test" } } as never;
  const res = { cookie: () => {}, clearCookie: () => {} } as never;
  return appRouter.createCaller({ user, req, res });
}

/* A press on "Pay now" for an order that is not this account's: refused as
   not found, and counted like any other press. */
const press = (user: User, ip?: string) =>
  caller(user, ip).orders.paymentStart({ reference: "NL-20261220-NOSUCH", method: "knet", expectOwed: "12.500" });

async function reasonOf(promise: Promise<unknown>): Promise<string> {
  try {
    await promise;
    return "started";
  } catch (error) {
    return (error as Error).message;
  }
}

describe("trying to pay", () => {
  it("lets an account press Pay ten times an hour, then refuses before starting anything", async () => {
    const user = await shopper();
    for (let i = 0; i < MAX_PAYMENT_STARTS_PER_HOUR; i += 1) {
      expect(await reasonOf(press(user))).toBe("orders.payNotFound");
    }
    expect(await reasonOf(press(user))).toBe("payment.tooManyTries");
    // Another account on another address is untouched.
    expect(await reasonOf(press(await shopper(), "10.30.0.2"))).toBe("orders.payNotFound");
  });

  it("counts the address across its accounts", async () => {
    const accounts = await Promise.all(Array.from({ length: Math.ceil(MAX_PAYMENT_STARTS_PER_ADDRESS / 5) + 1 }, () => shopper()));
    let pressed = 0;
    for (const user of accounts) {
      for (let i = 0; i < 5 && pressed < MAX_PAYMENT_STARTS_PER_ADDRESS; i += 1, pressed += 1) {
        expect(await reasonOf(press(user, "10.30.0.9"))).toBe("orders.payNotFound");
      }
    }
    expect(await reasonOf(press(accounts.at(-1)!, "10.30.0.9"))).toBe("payment.tooManyTries");
    expect(await reasonOf(press(accounts.at(-1)!, "10.30.0.10"))).toBe("orders.payNotFound");
  });

  it("stops an account whose payments keep failing", async () => {
    const user = await shopper();
    await db.insert(authAttempts).values(
      Array.from({ length: MAX_PAYMENT_FAILURES_PER_HOUR }, () => ({ bucket: `user:${user.id}`, kind: "paymentFail" })),
    );
    expect(await reasonOf(press(user))).toBe("payment.tooManyTries");
    const rows = await db.select().from(authAttempts).where(eq(authAttempts.kind, "paymentStart"));
    expect(rows).toHaveLength(0);
  });

  it("asks the gateway about a payment only so often, and answers all the same", async () => {
    const online = await import("../services/onlineOrders.js");
    const asked = vi.spyOn(online, "onlineOrderFor");
    try {
      const user = await shopper();
      await db.insert(authAttempts).values(
        Array.from({ length: MAX_PAYMENT_CHECKS_PER_HOUR - 1 }, () => ({ bucket: `user:${user.id}`, kind: "paymentCheck" })),
      );
      const check = () => caller(user).orders.onlinePaymentCheck({ reference: "NL-20261220-NOSUCH" });
      await check();
      await check();
      expect(asked.mock.calls.map(call => call[2])).toEqual([true, false]);
    } finally {
      asked.mockRestore();
    }
  });

  it("forgets the hour once it has passed", async () => {
    const user = await shopper();
    const old = new Date(Date.now() - 61 * 60 * 1000);
    await db.insert(authAttempts).values(
      Array.from({ length: MAX_PAYMENT_STARTS_PER_HOUR }, () => ({ bucket: `user:${user.id}`, kind: "paymentStart", createdAt: old })),
    );
    expect(await reasonOf(press(user))).toBe("orders.payNotFound");
  });
});
