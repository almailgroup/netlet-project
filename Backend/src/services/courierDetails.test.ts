/**
 * A delivery company's details (0097) and the driver logins NetLet makes,
 * against a real Postgres: who may, what is stored and audited, a driver's
 * login made and put on the company, and nothing broken before the columns
 * are pasted.
 */
import { PGlite } from "@electric-sql/pglite";
import { drizzle } from "drizzle-orm/pglite";
import { and, eq, sql } from "drizzle-orm";
import { readFileSync, readdirSync } from "node:fs";
import path from "node:path";
import { beforeAll, describe, expect, it, vi } from "vitest";
import { auditLog, courierMembers, couriers, users } from "../../database/schema.js";
import type { Actor } from "../../../Shared/inventory/permissions.js";
import { EMPTY_COURIER, type CourierDraft } from "../../../Shared/inventory/courierProfile.js";

let db: ReturnType<typeof drizzle>;
let client: PGlite;
let details: typeof import("./courierDetails.js");

const ids = { admin: 0, driver: 0, swift: 0, taken: 0 };
const adminActor = (): Actor => ({ kind: "admin", userId: ids.admin });
const driverActor = (): Actor => ({ kind: "courier", userId: ids.driver, courierId: ids.swift });
const draft = (overrides: Partial<CourierDraft> = {}): CourierDraft => ({ ...EMPTY_COURIER, name: "Fast Wheels", ...overrides });

beforeAll(async () => {
  client = new PGlite();
  db = drizzle(client);
  const dir = path.resolve(import.meta.dirname, "../../database");
  for (const file of readdirSync(dir).filter(n => n.endsWith(".sql")).sort()) {
    for (const statement of readFileSync(path.join(dir, file), "utf-8").split("--> statement-breakpoint")) {
      if (statement.trim()) await client.exec(statement);
    }
  }
  vi.doMock("./db", async importOriginal => ({
    ...(await importOriginal<typeof import("./db.js")>()),
    getDb: async () => db,
  }));
  details = await import("./courierDetails.js");

  const [admin] = await db.insert(users).values({ email: "admin@netlet.test", role: "admin" }).returning();
  const [driver] = await db.insert(users).values({ email: "driver@swift.test", name: "Hamad" }).returning();
  const [taken] = await db.insert(users).values({ email: "taken@example.test" }).returning();
  const [swift] = await db.insert(couriers).values({ name: "Swift Delivery" }).returning();
  await db.insert(courierMembers).values({ courierId: swift.id, userId: driver.id });
  Object.assign(ids, { admin: admin.id, driver: driver.id, swift: swift.id, taken: taken.id });
});

describe("a delivery company's details", () => {
  it("records a company with everything it carries, and puts it on the trail", async () => {
    const made = await details.createCourierWithDetails(adminActor(), draft({
      contactName: "Yousef",
      contactPhone: "5080 8606",
      governorate: "hawalli",
      areas: ["capital", "hawalli"],
      vehicles: ["bike", "van"],
      workDays: ["sun", "mon"],
      worksFrom: "09:00",
      worksUntil: "21:00",
      cashLimit: "250",
      payoutIban: "kw81 cbku 0000 0000 0000 1234 5601 01",
      notes: "Careful with glass.",
    }));
    const [row] = await db.select().from(couriers).where(eq(couriers.id, made.id));
    expect(row.areas).toEqual(["capital", "hawalli"]);
    expect(row.vehicles).toEqual(["bike", "van"]);
    expect(row.worksFrom).toBe("09:00:00");
    expect(Number(row.cashLimit)).toBe(250);
    expect(row.payoutIban).toBe("KW81CBKU0000000000001234560101");
    expect(row.collectsCash).toBe(true);

    const [entry] = await db.select().from(auditLog).where(and(eq(auditLog.action, "delivery.createCompany"), eq(auditLog.subjectId, made.id)));
    expect(entry).toBeDefined();
    /* The trail is read by more people than the payout account is. */
    expect(JSON.stringify(entry.after)).not.toContain("1234560101");
  });

  it("refuses what the form refuses, and a company's own driver", async () => {
    await expect(details.createCourierWithDetails(adminActor(), draft({ payoutIban: "KW00NBOK0000000000001234567890" }))).rejects.toThrow("error.invalidInput");
    await expect(details.createCourierWithDetails(adminActor(), draft({ name: " " }))).rejects.toThrow("error.invalidInput");
    await expect(details.createCourierWithDetails(driverActor(), draft())).rejects.toThrow(/FORBIDDEN/);
    await expect(details.listCourierDetails(driverActor())).rejects.toThrow(/FORBIDDEN/);
  });

  it("saves a change and records only what changed", async () => {
    const made = await details.createCourierWithDetails(adminActor(), draft({ name: "Steady Vans" }));
    await details.updateCourier(adminActor(), made.id, draft({ name: "Steady Vans", collectsCash: false, notes: "Monthly invoice." }));
    const [row] = await db.select().from(couriers).where(eq(couriers.id, made.id));
    expect(row.collectsCash).toBe(false);
    expect(row.notes).toBe("Monthly invoice.");
    const [entry] = await db.select().from(auditLog).where(and(eq(auditLog.action, "delivery.updateCompany"), eq(auditLog.subjectId, made.id)));
    expect(Object.keys(entry.after as object).sort()).toEqual(["collectsCash", "notes"]);
    await expect(details.updateCourier(adminActor(), 99999, draft())).rejects.toThrow("dispatch.unknownCourier");
  });

  it("lists every company with its details and how many drivers it has", async () => {
    const { ready, companies } = await details.listCourierDetails(adminActor());
    expect(ready).toBe(true);
    const swift = companies.find(company => company.id === ids.swift);
    expect(swift?.drivers).toBe(1);
    expect(companies.find(company => company.name === "Fast Wheels")?.vehicles).toEqual(["bike", "van"]);
  });
});

describe("a driver's login", () => {
  it("is made and put on the company in one step", async () => {
    const made = await details.addDriverWithNewAccount(adminActor(), ids.swift, { name: "Ali Hassan", email: "Ali@Swift.test", password: "a-long-enough-password" });
    const [account] = await db.select().from(users).where(eq(users.id, made.userId));
    expect(account.email).toBe("ali@swift.test");
    expect(account.name).toBe("Ali Hassan");
    /* A driver, never an administrator: being on a company is the membership row. */
    expect(account.role).toBe("user");
    const [member] = await db.select().from(courierMembers).where(and(eq(courierMembers.courierId, ids.swift), eq(courierMembers.userId, made.userId)));
    expect(member).toBeDefined();
    const [entry] = await db.select().from(auditLog).where(and(eq(auditLog.action, "delivery.createDriver"), eq(auditLog.subjectId, made.userId)));
    expect(entry).toBeDefined();
  });

  it("refuses an address that already has an account, a company that is not one, and a driver", async () => {
    await expect(details.addDriverWithNewAccount(adminActor(), ids.swift, { name: "X", email: "taken@example.test", password: "a-long-enough-password" })).rejects.toThrow("admin.emailTaken");
    await expect(details.addDriverWithNewAccount(adminActor(), 99999, { name: "X", email: "nowhere@swift.test", password: "a-long-enough-password" })).rejects.toThrow("dispatch.unknownCourier");
    await expect(details.addDriverWithNewAccount(driverActor(), ids.swift, { name: "X", email: "friend@swift.test", password: "a-long-enough-password" })).rejects.toThrow(/FORBIDDEN/);
    const [none] = await db.select({ count: sql<number>`count(*)::int` }).from(users).where(eq(users.email, "nowhere@swift.test"));
    expect(Number(none.count)).toBe(0);
  });

  it("sends a password link only to one of the company's own drivers", async () => {
    await expect(details.sendDriverReset(adminActor(), ids.swift, ids.taken, "en")).rejects.toThrow("admin.noSuchAccount");
  });
});

describe("before 0097 is pasted", () => {
  it("still records a company by its name, phone and email, and says the details wait", async () => {
    await client.exec(`alter table couriers drop column collects_cash, drop column cash_limit, drop column notes, drop column payout_iban,
      drop column payout_account_name, drop column contact_name, drop column address_line, drop column governorate,
      drop column commercial_registration, drop column trade_licence, drop column licence_expires_on, drop column areas,
      drop column vehicles, drop column work_days, drop column works_from, drop column works_until`);
    details.forgetCourierDetails();
    const listed = await details.listCourierDetails(adminActor());
    expect(listed.ready).toBe(false);
    expect(listed.companies.length).toBeGreaterThan(0);
    expect(listed.companies[0].collectsCash).toBe(true);
    const made = await details.createCourierWithDetails(adminActor(), draft({ name: "Old Way", contactPhone: "5080 8606" }));
    expect(made.name).toBe("Old Way");
    await expect(details.createCourierWithDetails(adminActor(), draft({ name: "Too Soon", notes: "x" }))).rejects.toThrow("courier.detailsUnavailable");
    await expect(details.updateCourier(adminActor(), made.id, draft({ name: "Old Way" }))).rejects.toThrow("courier.detailsUnavailable");
  });
});
