/**
 * Auto purchase against a real Postgres (migration 0095).
 *
 * The hours, the repeats and what is left out are proved pure in
 * `Shared/commerce/autoPurchase.test.ts`. What needs a database is what a run
 * actually does: place an ordinary order at the hour, exactly once however
 * often it is called, never above the price agreed, with the account's
 * default way to pay — and say what it left out.
 */
import { PGlite } from "@electric-sql/pglite";
import { drizzle } from "drizzle-orm/pglite";
import { and, eq, sql } from "drizzle-orm";
import { readFileSync, readdirSync } from "node:fs";
import path from "node:path";
import { beforeAll, beforeEach, describe, expect, it, vi } from "vitest";
import {
  autoPurchaseItems,
  autoPurchaseRuns,
  autoPurchases,
  cartItems,
  carts,
  customerAddresses,
  customerDefaults,
  invoiceCounters,
  invoices,
  notifications,
  orderItems,
  orders,
  productVariants,
  products,
  users,
  vendors,
  type User,
} from "../../database/schema.js";
import { slotAt, slotOf } from "../../../Shared/commerce/autoPurchase.js";

let db: ReturnType<typeof drizzle>;
let auto: typeof import("./autoPurchase.js");

const people = {} as Record<"noura" | "fahad", User>;
const ids = { acme: 0, cashless: 0, rice: 0, riceVariant: 0, oil: 0, oilVariant: 0, tea: 0, teaVariant: 0, home: 0, office: 0, fahadHome: 0 };
/* 09:05 on 10 December in Kuwait. */
const NOW = new Date("2026-12-10T06:05:00Z");
const at = (day: string, hour: number) => slotAt(day, hour);

beforeAll(async () => {
  const client = new PGlite();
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
  auto = await import("./autoPurchase.js");

  for (const who of ["noura", "fahad"] as const) {
    const [row] = await db.insert(users).values({ email: `${who}@shop.test`, name: who }).returning();
    people[who] = row;
  }
  const [acme] = await db.insert(vendors).values({ slug: "acme", name: "Acme", status: "approved" }).returning();
  const [cashless] = await db.insert(vendors).values({ slug: "cardonly", name: "Card Only", status: "approved", acceptsCod: false }).returning();
  ids.acme = acme.id; ids.cashless = cashless.id;
  const product = async (vendorId: number, handle: string, title: string, price: string) => {
    const [row] = await db.insert(products).values({ vendorId, handle, title, status: "published" }).returning();
    const [variant] = await db.insert(productVariants).values({ productId: row.id, title: "Default", sku: handle, price, stock: 50 }).returning();
    return [row.id, variant.id] as const;
  };
  [ids.rice, ids.riceVariant] = await product(acme.id, "rice", "Basmati Rice", "10.000");
  [ids.oil, ids.oilVariant] = await product(acme.id, "oil", "Olive Oil", "4.500");
  [ids.tea, ids.teaVariant] = await product(cashless.id, "tea", "Green Tea", "2.000");
  const [home] = await db.insert(customerAddresses).values({ userId: people.noura.id, label: "Home", governorate: "hawalli", addressLine: "Block 4, Street 12", contactPhone: "+96550000000" }).returning();
  const [office] = await db.insert(customerAddresses).values({ userId: people.noura.id, label: "Office", governorate: "capital", addressLine: "Block 1, Street 2" }).returning();
  const [fahadHome] = await db.insert(customerAddresses).values({ userId: people.fahad.id, label: "Home", addressLine: "Block 1" }).returning();
  ids.home = home.id; ids.office = office.id; ids.fahadHome = fahadHome.id;
}, 60_000);

beforeEach(async () => {
  await db.delete(autoPurchases);
  await db.delete(notifications);
  await db.delete(invoices);
  await db.delete(invoiceCounters);
  await db.delete(orderItems);
  await db.delete(orders);
  await db.delete(cartItems);
  await db.delete(carts);
  await db.delete(customerDefaults);
  for (const [variant, price] of [[ids.riceVariant, "10.000"], [ids.oilVariant, "4.500"], [ids.teaVariant, "2.000"]] as const) {
    await db.update(productVariants).set({ price, stock: 50 }).where(eq(productVariants.id, variant));
  }
  await db.update(products).set({ status: "published" });
});

const plan = (overrides: Partial<Parameters<typeof auto.createPlan>[1]> = {}) => ({
  name: "Weekly shop",
  repeat: "weekly",
  day: "2026-12-10",
  hour: 10,
  addressId: ids.home,
  items: [{ variantId: ids.riceVariant, quantity: 2, expectPrice: "10.000" }, { variantId: ids.oilVariant, quantity: 1 }],
  ...overrides,
});

const ordersOf = (userId: number) => db.select().from(orders).where(eq(orders.userId, userId));
const noticesOf = async (userId: number) => (await db.select().from(notifications).where(eq(notifications.userId, userId))).map(row => row.kind).sort();

describe("setting one up", () => {
  it("keeps the hour, the repeat, the address and each item at the price shown", async () => {
    const made = await auto.createPlan(people.noura.id, plan(), NOW);
    expect(made.nextRunAt?.toISOString()).toBe(at("2026-12-10", 10).toISOString());
    const mine = await auto.myPlans(people.noura.id);
    expect(mine).toMatchObject({ ready: true, payment: "cod" });
    expect(mine.plans).toHaveLength(1);
    expect(mine.plans[0]).toMatchObject({ name: "Weekly shop", repeat: "weekly", runHour: 10, anchorDay: 10, status: "active", address: { id: ids.home, label: "Home" }, estimate: "24.500" });
    expect(mine.plans[0].items.map(item => [item.title, item.quantity, item.priceCeiling, item.leftOut])).toEqual([["Basmati Rice", 2, "10.000", null], ["Olive Oil", 1, "4.500", null]]);
    /* Nothing is placed by setting it up. */
    expect(await ordersOf(people.noura.id)).toEqual([]);
  });

  it("refuses an hour already begun, a price that moved and a product not on sale", async () => {
    await expect(auto.createPlan(people.noura.id, plan({ hour: 9 }), NOW)).rejects.toThrow("auto.tooSoon");
    await expect(auto.createPlan(people.noura.id, plan({ items: [{ variantId: ids.riceVariant, quantity: 1, expectPrice: "9.000" }] }), NOW)).rejects.toThrow("auto.priceMoved");
    await db.update(products).set({ status: "draft" }).where(eq(products.id, ids.oil));
    await expect(auto.createPlan(people.noura.id, plan(), NOW)).rejects.toThrow("auto.unavailable");
    await expect(auto.createPlan(people.noura.id, plan({ items: [] }), NOW)).rejects.toThrow("auto.needsItems");
  });

  it("takes the account's default address, and asks for one when there is none", async () => {
    await expect(auto.createPlan(people.noura.id, plan({ addressId: null }), NOW)).rejects.toThrow("auto.needsAddress");
    await db.insert(customerDefaults).values({ userId: people.noura.id, addressId: ids.office });
    const made = await auto.createPlan(people.noura.id, plan({ addressId: null }), NOW);
    const [row] = await db.select().from(autoPurchases).where(eq(autoPurchases.id, made.id));
    expect(row.addressId).toBe(ids.office);
  });

  it("is the shopper's own: another's plan, item and address are not found", async () => {
    await expect(auto.createPlan(people.noura.id, plan({ addressId: ids.fahadHome }), NOW)).rejects.toThrow("auto.unknownAddress");
    const made = await auto.createPlan(people.noura.id, plan(), NOW);
    await expect(auto.changePlan(people.fahad.id, made.id, { action: "pause" }, NOW)).rejects.toThrow("auto.notFound");
    const [item] = await db.select().from(autoPurchaseItems).where(eq(autoPurchaseItems.planId, made.id));
    await expect(auto.changeItem(people.fahad.id, item.id, { action: "remove" })).rejects.toThrow("auto.notFound");
    await expect(auto.addToPlan(people.fahad.id, made.id, { variantId: ids.teaVariant, quantity: 1 })).rejects.toThrow("auto.notFound");
    expect((await auto.myPlans(people.fahad.id)).plans).toEqual([]);
  });
});

describe("a run", () => {
  it("places one ordinary order at its hour, with the default way to pay, and moves to the next", async () => {
    const made = await auto.createPlan(people.noura.id, plan(), NOW);
    /* Not yet: the hour has not come. */
    expect((await auto.runDueAutoPurchases(NOW)).due).toBe(0);
    const tenPast = new Date(at("2026-12-10", 10).getTime() + 5 * 60_000);
    expect(await auto.runDueAutoPurchases(tenPast)).toMatchObject({ due: 1, placed: 1 });
    const placed = await ordersOf(people.noura.id);
    expect(placed).toHaveLength(1);
    expect(placed[0].paymentMethod).toBe("cod");
    const lines = await db.select().from(orderItems).where(eq(orderItems.orderId, placed[0].id));
    expect(lines.map(line => [line.variantId, line.quantity]).sort()).toEqual([[ids.riceVariant, 2], [ids.oilVariant, 1]].sort());
    const [row] = await db.select().from(autoPurchases).where(eq(autoPurchases.id, made.id));
    expect(slotOf(row.nextRunAt!)).toEqual({ day: "2026-12-17", hour: 10 });
    expect(row.status).toBe("active");
    const [run] = await db.select().from(autoPurchaseRuns).where(eq(autoPurchaseRuns.planId, made.id));
    expect(run).toMatchObject({ outcome: "placed", orderId: placed[0].id, skipped: [] });
    /* The order's own confirmation says it; nothing of the plan's is added. */
    expect(await noticesOf(people.noura.id)).toEqual(["order_placed"]);
  });

  it("places once however often it is asked, even at the same moment", async () => {
    await auto.createPlan(people.noura.id, plan({ repeat: "daily" }), NOW);
    const later = new Date(at("2026-12-10", 10).getTime() + 60_000);
    const results = await Promise.all([auto.runDueAutoPurchases(later), auto.runDueAutoPurchases(later), auto.runDueAutoPurchases(later)]);
    expect(results.reduce((sum, r) => sum + r.placed, 0)).toBe(1);
    expect(await ordersOf(people.noura.id)).toHaveLength(1);
  });

  it("claims an hour stored finer than JavaScript keeps it", async () => {
    /* A time written by the database (or by hand) carries microseconds, and
       its copy in JavaScript does not: compared for equality, nobody could
       ever claim the run. */
    const made = await auto.createPlan(people.noura.id, plan({ repeat: "daily" }), NOW);
    await db.execute(sql`update auto_purchases set next_run_at = now() - interval '1 minute' + interval '123 microseconds' where id = ${made.id}`);
    expect(await auto.runDueAutoPurchases(new Date())).toMatchObject({ due: 1, placed: 1 });
    expect(await ordersOf(people.noura.id)).toHaveLength(1);
    await auto.changePlan(people.noura.id, made.id, { action: "skip" }, new Date());
    await db.execute(sql`update auto_purchases set next_run_at = now() + interval '1 hour' + interval '456 microseconds' where id = ${made.id}`);
    const before = (await db.select().from(autoPurchases).where(eq(autoPurchases.id, made.id)))[0].nextRunAt!;
    await auto.changePlan(people.noura.id, made.id, { action: "skip" }, new Date());
    const after = (await db.select().from(autoPurchases).where(eq(autoPurchases.id, made.id)))[0].nextRunAt!;
    expect(after.getTime()).toBeGreaterThan(before.getTime());
  });

  it("runs a one-off once and is done", async () => {
    const made = await auto.createPlan(people.noura.id, plan({ repeat: "once" }), NOW);
    const later = new Date(at("2026-12-10", 10).getTime() + 60_000);
    await auto.runDueAutoPurchases(later);
    await auto.runDueAutoPurchases(new Date(later.getTime() + 7 * 86_400_000));
    expect(await ordersOf(people.noura.id)).toHaveLength(1);
    const [row] = await db.select().from(autoPurchases).where(eq(autoPurchases.id, made.id));
    expect(row).toMatchObject({ status: "done", nextRunAt: null });
    /* A finished one-off can be given a new hour, and runs again. */
    await auto.changePlan(people.noura.id, made.id, { action: "schedule", repeat: "once", day: "2026-12-12", hour: 8 }, later);
    expect((await db.select().from(autoPurchases).where(eq(autoPurchases.id, made.id)))[0]).toMatchObject({ status: "active" });
  });

  it("places one order after missed days, then the next hour still ahead", async () => {
    const made = await auto.createPlan(people.noura.id, plan({ repeat: "daily" }), NOW);
    const fourDaysOn = new Date(at("2026-12-14", 11).getTime());
    expect(await auto.runDueAutoPurchases(fourDaysOn)).toMatchObject({ due: 1, placed: 1 });
    expect(await auto.runDueAutoPurchases(fourDaysOn)).toMatchObject({ due: 0 });
    const [row] = await db.select().from(autoPurchases).where(eq(autoPurchases.id, made.id));
    expect(slotOf(row.nextRunAt!)).toEqual({ day: "2026-12-15", hour: 10 });
  });

  it("never charges above the price agreed: a dearer item is left out, the rest is ordered, and the shopper is told", async () => {
    const made = await auto.createPlan(people.noura.id, plan(), NOW);
    await db.update(productVariants).set({ price: "10.500" }).where(eq(productVariants.id, ids.riceVariant));
    const later = new Date(at("2026-12-10", 10).getTime() + 60_000);
    expect(await auto.runDueAutoPurchases(later)).toMatchObject({ partial: 1 });
    const placed = await ordersOf(people.noura.id);
    const lines = await db.select().from(orderItems).where(eq(orderItems.orderId, placed[0].id));
    expect(lines.map(line => line.variantId)).toEqual([ids.oilVariant]);
    const [run] = await db.select().from(autoPurchaseRuns).where(eq(autoPurchaseRuns.planId, made.id));
    expect(run.outcome).toBe("partial");
    expect(run.skipped).toEqual([expect.objectContaining({ title: "Basmati Rice", reason: "priceRose" })]);
    expect(await noticesOf(people.noura.id)).toEqual(["auto_purchase_left_out", "order_placed"]);
    /* The page says so too, and accepting the new price is refused unless it is the one shown. */
    const view = (await auto.myPlans(people.noura.id)).plans[0];
    const rice = view.items.find(item => item.variantId === ids.riceVariant)!;
    expect(rice).toMatchObject({ priceNow: "10.500", priceCeiling: "10.000", leftOut: "priceRose" });
    await expect(auto.changeItem(people.noura.id, rice.id, { action: "acceptPrice", price: "10.400" })).rejects.toThrow("auto.priceChanged");
    await auto.changeItem(people.noura.id, rice.id, { action: "acceptPrice", price: "10.500" });
    expect((await auto.myPlans(people.noura.id)).plans[0].items.find(item => item.id === rice.id)).toMatchObject({ priceCeiling: "10.500", leftOut: null });
  });

  it("places nothing when nothing can go, and says why", async () => {
    const made = await auto.createPlan(people.noura.id, plan(), NOW);
    await db.update(productVariants).set({ stock: 0 }).where(eq(productVariants.id, ids.riceVariant));
    await db.update(products).set({ status: "archived" }).where(eq(products.id, ids.oil));
    const later = new Date(at("2026-12-10", 10).getTime() + 60_000);
    expect(await auto.runDueAutoPurchases(later)).toMatchObject({ skipped: 1 });
    expect(await ordersOf(people.noura.id)).toEqual([]);
    const [run] = await db.select().from(autoPurchaseRuns).where(eq(autoPurchaseRuns.planId, made.id));
    expect(run.skipped.map(entry => entry.reason).sort()).toEqual(["soldOut", "unavailable"]);
    expect(await noticesOf(people.noura.id)).toEqual(["auto_purchase_not_placed"]);
    /* A repeating plan keeps going: next week may be on the shelf. */
    expect((await db.select().from(autoPurchases).where(eq(autoPurchases.id, made.id)))[0].status).toBe("active");
  });

  it("leaves out a store that does not take the way the account pays", async () => {
    const made = await auto.createPlan(people.noura.id, plan({ items: [{ variantId: ids.teaVariant, quantity: 1 }, { variantId: ids.oilVariant, quantity: 1 }] }), NOW);
    const later = new Date(at("2026-12-10", 10).getTime() + 60_000);
    expect(await auto.runDueAutoPurchases(later)).toMatchObject({ partial: 1 });
    const [run] = await db.select().from(autoPurchaseRuns).where(eq(autoPurchaseRuns.planId, made.id));
    expect(run.skipped).toEqual([expect.objectContaining({ title: "Green Tea", reason: "notTaken" })]);
  });

  it("waits for an address once its own is gone, and runs again when given one", async () => {
    const [spare] = await db.insert(customerAddresses).values({ userId: people.noura.id, label: "Spare", addressLine: "Block 9" }).returning();
    const made = await auto.createPlan(people.noura.id, plan({ addressId: spare.id, repeat: "daily" }), NOW);
    await db.delete(customerAddresses).where(eq(customerAddresses.id, spare.id));
    const later = new Date(at("2026-12-10", 10).getTime() + 60_000);
    expect(await auto.runDueAutoPurchases(later)).toMatchObject({ paused: 1 });
    expect(await ordersOf(people.noura.id)).toEqual([]);
    expect((await db.select().from(autoPurchases).where(eq(autoPurchases.id, made.id)))[0]).toMatchObject({ status: "paused", pausedReason: "noAddress" });
    expect(await noticesOf(people.noura.id)).toEqual(["auto_purchase_paused"]);
    await auto.changePlan(people.noura.id, made.id, { action: "address", addressId: ids.home }, later);
    const [row] = await db.select().from(autoPurchases).where(eq(autoPurchases.id, made.id));
    expect(row).toMatchObject({ status: "active", addressId: ids.home });
    expect(slotOf(row.nextRunAt!)).toEqual({ day: "2026-12-11", hour: 10 });
  });

  it("does not run while paused, and resumes at its next hour still ahead", async () => {
    const made = await auto.createPlan(people.noura.id, plan({ repeat: "daily" }), NOW);
    await auto.changePlan(people.noura.id, made.id, { action: "pause" }, NOW);
    const later = new Date(at("2026-12-12", 11).getTime());
    expect((await auto.runDueAutoPurchases(later)).due).toBe(0);
    await auto.changePlan(people.noura.id, made.id, { action: "resume" }, later);
    const [row] = await db.select().from(autoPurchases).where(eq(autoPurchases.id, made.id));
    expect(slotOf(row.nextRunAt!)).toEqual({ day: "2026-12-13", hour: 10 });
  });

  it("skips one hour of a repeating plan and not a one-off", async () => {
    const weekly = await auto.createPlan(people.noura.id, plan(), NOW);
    await auto.changePlan(people.noura.id, weekly.id, { action: "skip" }, NOW);
    expect(slotOf((await db.select().from(autoPurchases).where(eq(autoPurchases.id, weekly.id)))[0].nextRunAt!)).toEqual({ day: "2026-12-17", hour: 10 });
    const once = await auto.createPlan(people.noura.id, plan({ repeat: "once" }), NOW);
    await expect(auto.changePlan(people.noura.id, once.id, { action: "skip" }, NOW)).rejects.toThrow("auto.cannotSkip");
  });
});

describe("its items", () => {
  it("adds a product, or sets how many of one already in it", async () => {
    const made = await auto.createPlan(people.noura.id, plan(), NOW);
    expect(await auto.addToPlan(people.noura.id, made.id, { variantId: ids.teaVariant, quantity: 3 })).toMatchObject({ added: true });
    expect(await auto.addToPlan(people.noura.id, made.id, { variantId: ids.riceVariant, quantity: 5 })).toMatchObject({ added: false });
    const items = (await auto.myPlans(people.noura.id)).plans[0].items;
    expect(items.map(item => [item.title, item.quantity])).toEqual([["Basmati Rice", 5], ["Olive Oil", 1], ["Green Tea", 3]]);
  });

  it("keeps a plan at least one item long", async () => {
    const made = await auto.createPlan(people.noura.id, plan(), NOW);
    const [first, second] = await db.select().from(autoPurchaseItems).where(eq(autoPurchaseItems.planId, made.id));
    await auto.changeItem(people.noura.id, first.id, { action: "remove" });
    await expect(auto.changeItem(people.noura.id, second.id, { action: "remove" })).rejects.toThrow("auto.lastItem");
    await expect(auto.changeItem(people.noura.id, second.id, { action: "quantity", quantity: 21 })).rejects.toThrow("auto.badQuantity");
    await auto.changePlan(people.noura.id, made.id, { action: "delete" }, NOW);
    expect(await db.select().from(autoPurchaseItems).where(and(eq(autoPurchaseItems.planId, made.id)))).toEqual([]);
  });
});

describe("before 0095 is pasted", () => {
  it("is closed, not broken", async () => {
    await db.execute(sql`alter table auto_purchase_runs rename to auto_purchase_runs_away`);
    auto.forgetAutoPurchaseReadiness();
    try {
      expect(await auto.myPlans(people.noura.id)).toMatchObject({ ready: false, plans: [] });
      await expect(auto.createPlan(people.noura.id, plan(), NOW)).rejects.toThrow("auto.notOpen");
      expect(await auto.runDueAutoPurchases(NOW)).toMatchObject({ due: 0 });
    } finally {
      await db.execute(sql`alter table auto_purchase_runs_away rename to auto_purchase_runs`);
      auto.forgetAutoPurchaseReadiness();
    }
  });
});
