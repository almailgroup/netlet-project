/**
 * Tries sent together against a ceiling, on a real Postgres.
 *
 * Every ceiling counted and then wrote, so a hundred guesses in one moment all
 * read the same count and all went through. These send them together.
 */
import { PGlite } from "@electric-sql/pglite";
import { drizzle } from "drizzle-orm/pglite";
import { readFileSync, readdirSync } from "node:fs";
import path from "node:path";
import { beforeAll, beforeEach, describe, expect, it, vi } from "vitest";
import { authAttempts, users } from "../../database/schema.js";
import { MAX_FAILURES_PER_ACCOUNT, MAX_FAILURES_PER_ADDRESS, MAX_LOOKUPS_PER_ADDRESS } from "../../../Shared/auth/rateLimit.js";
import { MAX_TWO_STEP_MISSES } from "../../../Shared/auth/twoStep.js";
import { MAX_PAYMENT_STARTS_PER_HOUR } from "../../../Shared/commerce/paymentSettlement.js";

let db: ReturnType<typeof drizzle>;
let limits: typeof import("./rateLimit.js");
let withHeldTries: typeof import("./heldTries.js").withHeldTries;
let router: any;

const PASSWORD = "a-long-enough-password";
const together = <T>(count: number, one: (index: number) => Promise<T>) => Promise.all(Array.from({ length: count }, (_, index) => one(index)));
const signedOut = (address: string) => ({
  user: null,
  req: { protocol: "https", headers: {}, ip: address },
  res: { cookie: () => {}, clearCookie: () => {} },
});

beforeAll(async () => {
  const client = new PGlite();
  db = drizzle(client);
  const dir = path.resolve(import.meta.dirname, "../../database");
  for (const file of readdirSync(dir).filter(name => name.endsWith(".sql")).sort()) {
    for (const statement of readFileSync(path.join(dir, file), "utf-8").split("--> statement-breakpoint")) {
      if (statement.trim()) await client.exec(statement);
    }
  }
  vi.doMock("./db.js", async original => ({
    ...(await original<typeof import("./db.js")>()),
    getDb: async () => db,
    touchLastSignedIn: async () => {},
  }));
  vi.stubEnv("JWT_SECRET", "a-test-secret-for-signing-sessions-0123456789");
  vi.stubEnv("DATABASE_URL", "postgres://unused@localhost:5432/unused");
  limits = await import("./rateLimit.js");
  ({ withHeldTries } = await import("./heldTries.js"));
  router = (await import("../routes/index.js")).appRouter;
}, 60_000);

beforeEach(async () => {
  await db.delete(authAttempts);
});

describe("tries sent together", () => {
  it("lets through no more wrong passwords than the ceiling", async () => {
    const { hashPassword } = await import("../core/password.js");
    await db.insert(users).values({ email: "guessed@example.com", passwordHash: await hashPassword(PASSWORD), name: "Shopper" });
    const answers = await together(24, index =>
      router.createCaller(signedOut(`10.1.0.${index}`)).auth.login({ email: "guessed@example.com", password: "not-the-password" })
        .then(() => "in", (error: { code: string }) => error.code));
    /* The database read each password that was let through; the rest were
       never looked at. */
    expect(answers.filter(answer => answer === "UNAUTHORIZED")).toHaveLength(MAX_FAILURES_PER_ACCOUNT);
    expect(answers.filter(answer => answer === "TOO_MANY_REQUESTS")).toHaveLength(24 - MAX_FAILURES_PER_ACCOUNT);
  }, 30_000);

  it("holds an address to its ceiling across accounts", async () => {
    const passed = await together(60, index => withHeldTries(async () => {
      const caller = { email: `one-of-many-${index}@example.com`, address: "203.0.113.4" };
      if (!(await limits.checkAuthAllowed(caller, "login")).allowed) return false;
      await limits.recordAuthAttempt(caller, "login");
      return true;
    }));
    expect(passed.filter(Boolean)).toHaveLength(MAX_FAILURES_PER_ADDRESS);
  });

  it("holds a second step's guesses to five", async () => {
    const passed = await together(30, index => withHeldTries(async () => {
      if (!(await limits.checkTwoStepAllowed(77, `10.2.0.${index}`))) return false;
      await limits.recordTwoStepMiss(77, `10.2.0.${index}`);
      return true;
    }));
    expect(passed.filter(Boolean)).toHaveLength(MAX_TWO_STEP_MISSES);
  });

  it("holds gift lists, paid model calls and payments to theirs", async () => {
    const lookups = await together(MAX_LOOKUPS_PER_ADDRESS + 20, () => withHeldTries(async () => {
      if (!(await limits.checkLookupAllowed("203.0.113.9")).allowed) return false;
      await limits.recordLookup("203.0.113.9");
      return true;
    }));
    expect(lookups.filter(Boolean)).toHaveLength(MAX_LOOKUPS_PER_ADDRESS);
    expect((await together(20, () => limits.takeHourlyAllowance(5, "tryOn", 8))).filter(Boolean)).toHaveLength(8);
    expect((await together(20, () => limits.takePaymentStart(5, "203.0.113.9"))).filter(Boolean)).toHaveLength(MAX_PAYMENT_STARTS_PER_HOUR);
  });
});

describe("a place that was not needed", () => {
  const caller = { email: "right@example.com", address: "203.0.113.20" };

  it("is given back, so signing in correctly is never counted", async () => {
    for (let time = 0; time < MAX_FAILURES_PER_ACCOUNT + 5; time += 1) {
      const allowed = await withHeldTries(async () => (await limits.checkAuthAllowed(caller, "login")).allowed);
      expect(allowed).toBe(true);
    }
    expect(await db.select().from(authAttempts)).toHaveLength(0);
  });

  it("is given back when the call throws, and kept when the try was recorded", async () => {
    await expect(withHeldTries(async () => {
      await limits.checkAuthAllowed(caller, "login");
      throw new Error("the service did not answer");
    })).rejects.toThrow();
    expect(await db.select().from(authAttempts)).toHaveLength(0);

    await withHeldTries(async () => {
      await limits.checkAuthAllowed(caller, "login");
      await limits.recordAuthAttempt(caller, "login");
    });
    /* One row each for the account and the address: the places it held, not two more. */
    expect(await db.select().from(authAttempts)).toHaveLength(2);
  });

  it("is one place however often the call asks", async () => {
    await withHeldTries(async () => {
      for (let ask = 0; ask < MAX_FAILURES_PER_ACCOUNT + 2; ask += 1) {
        expect((await limits.checkAuthAllowed(caller, "login")).allowed).toBe(true);
      }
      expect(await db.select().from(authAttempts)).toHaveLength(2);
    });
  });
});
