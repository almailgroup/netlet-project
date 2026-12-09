/**
 * A delivery a driver could not make (0096), against a real Postgres: who may
 * record one, that the parcel stays with the driver, that the shopper is told
 * once in NetLet's words, what the board and the shopper's order then say,
 * and that nothing breaks before the table is pasted.
 */
import { PGlite } from "@electric-sql/pglite";
import { drizzle } from "drizzle-orm/pglite";
import { eq, sql } from "drizzle-orm";
import { readFileSync, readdirSync } from "node:fs";
import path from "node:path";
import { beforeAll, beforeEach, describe, expect, it, vi } from "vitest";
import {
  cartItems,
  carts,
  courierMembers,
  couriers,
  deliveryAttempts,
  notifications,
  orderItems,
  orders,
  productVariants,
  products,
  users,
  vendors,
} from "../../database/schema.js";
import type { Actor } from "../../../Shared/inventory/permissions.js";

let db: ReturnType<typeof drizzle>;
let dispatch: typeof import("./dispatch.js");
let attempts: typeof import("./deliveryAttempts.js");
let ordersModule: typeof import("./orders.js");

const ids = { admin: 0, shopper: 0, driver: 0, colleague: 0, rivalDriver: 0, acme: 0, lampVariant: 0, swift: 0, rival: 0 };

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
  dispatch = await import("./dispatch.js");
  attempts = await import("./deliveryAttempts.js");
  ordersModule = await import("./orders.js");

  const [admin] = await db.insert(users).values({ email: "admin@netlet.test", role: "admin" }).returning();
  const [shopper] = await db.insert(users).values({ email: "shopper@example.test" }).returning();
  const [driver] = await db.insert(users).values({ email: "driver@swift.test", name: "Hamad" }).returning();
  const [colleague] = await db.insert(users).values({ email: "second@swift.test", name: "Salem" }).returning();
  const [rivalDriver] = await db.insert(users).values({ email: "driver@rival.test" }).returning();
  Object.assign(ids, { admin: admin.id, shopper: shopper.id, driver: driver.id, colleague: colleague.id, rivalDriver: rivalDriver.id });

  const [acme] = await db.insert(vendors).values({
    slug: "acme", name: "Acme Home", nameAr: "أكمي للمنزل", status: "approved",
    addressLine: "Shuwaikh, Block 1, Street 5", governorate: "capital", contactPhone: "22001122",
  }).returning();
  ids.acme = acme.id;
  const [lamp] = await db.insert(products).values({ vendorId: acme.id, handle: "lamp", title: "Brass lamp", status: "published" }).returning();
  const [lampVariant] = await db.insert(productVariants).values({ productId: lamp.id, title: "Default", sku: "LAMP", price: "12.500", stock: 50 }).returning();
  ids.lampVariant = lampVariant.id;
}, 60_000);

const adminActor = (): Actor => ({ kind: "admin", userId: ids.admin });
const driverActor = (): Actor => ({ kind: "courier", userId: ids.driver, courierId: ids.swift });
const colleagueActor = (): Actor => ({ kind: "courier", userId: ids.colleague, courierId: ids.swift });
const rivalActor = (): Actor => ({ kind: "courier", userId: ids.rivalDriver, courierId: ids.rival });

/** An order of one lamp, given to Swift, and — unless told otherwise — collected by Hamad. */
async function parcelOnTheWay(collect = true) {
  const [cart] = await db.insert(carts).values({ id: `cart-${Math.random().toString(36).slice(2)}`, userId: ids.shopper }).returning();
  await db.insert(cartItems).values({ cartId: cart.id, variantId: ids.lampVariant, quantity: 1 });
  const placed = await ordersModule.placeOrder(cart.id, {
    email: "shopper@example.test", contactName: "A Shopper", contactPhone: "+96550000000",
    deliveryZoneId: "hawalli", addressLine: "Block 4, Street 12, House 7", userId: ids.shopper,
  });
  await db.update(orderItems).set({ fulfilment: "preparing" }).where(eq(orderItems.orderId, placed.order.id));
  const [parcel] = (await dispatch.loadBoard(adminActor(), { state: "waiting" })).parcels.filter(one => one.orderId === placed.order.id);
  await dispatch.assignParcel(adminActor(), placed.order.id, parcel.key, ids.swift);
  if (collect) await dispatch.moveParcel(driverActor(), placed.order.id, parcel.key, "shipped");
  return { orderId: placed.order.id, reference: placed.order.reference, key: parcel.key };
}

beforeEach(async () => {
  await db.execute(sql`delete from delivery_attempts`);
  await db.delete(notifications);
  await db.delete(orderItems);
  await db.delete(orders);
  await db.delete(cartItems);
  await db.delete(carts);
  await db.delete(courierMembers);
  await db.delete(couriers);
  const [swift] = await db.insert(couriers).values({ name: "Swift Couriers", nameAr: "سويفت" }).returning();
  const [rival] = await db.insert(couriers).values({ name: "Rival Express" }).returning();
  ids.swift = swift.id;
  ids.rival = rival.id;
  await db.insert(courierMembers).values([
    { courierId: swift.id, userId: ids.driver },
    { courierId: swift.id, userId: ids.colleague },
    { courierId: rival.id, userId: ids.rivalDriver },
  ]);
  attempts.forgetAttemptsReadiness();
});

describe("a driver's board", () => {
  it("says whose a parcel is, where to collect it and that attempts can be recorded", async () => {
    const parcel = await parcelOnTheWay();
    const mine = (await dispatch.loadBoard(driverActor(), { state: "transit" })).parcels.find(one => one.orderId === parcel.orderId)!;
    expect(mine.carriedByMe).toBe(true);
    expect(mine.carrierName).toBe("Hamad");
    expect(mine.pickup).toEqual({ name: "Acme Home", nameAr: "أكمي للمنزل", addressLine: "Shuwaikh, Block 1, Street 5", governorate: "capital", phone: "22001122" });
    const theirs = (await dispatch.loadBoard(colleagueActor(), { state: "transit" })).parcels.find(one => one.orderId === parcel.orderId)!;
    expect(theirs.carriedByMe).toBe(false);
    expect((await dispatch.loadBoard(driverActor(), { state: "transit" })).attemptsOpen).toBe(true);
  });
});

describe("recording a delivery that could not be made", () => {
  it("keeps the parcel with the driver, tells the shopper once in NetLet's words, and shows it to NetLet", async () => {
    const parcel = await parcelOnTheWay();
    await attempts.recordAttempt(driverActor(), { orderId: parcel.orderId, key: parcel.key, reason: "no_answer", note: "  Gate locked,   guard away " });

    const lines = await db.select().from(orderItems).where(eq(orderItems.orderId, parcel.orderId));
    expect(lines.every(line => line.fulfilment === "shipped" && line.carriedBy === ids.driver)).toBe(true);

    const told = await db.select().from(notifications).where(eq(notifications.userId, ids.shopper));
    const notice = told.filter(row => row.kind === "delivery_attempt");
    expect(notice).toHaveLength(1);
    expect(notice[0].messageKey).toBe("attempt.shopper.no_answer");
    expect(notice[0].params).toEqual({ reference: parcel.reference, store: "Acme Home", storeAr: "أكمي للمنزل" });
    /* The driver's note never reaches the shopper. */
    expect(JSON.stringify(notice[0].params)).not.toContain("Gate");

    const board = (await dispatch.loadBoard(adminActor(), { state: "transit" })).parcels.find(one => one.orderId === parcel.orderId)!;
    expect(board.attempts).toHaveLength(1);
    expect(board.attempts[0]).toMatchObject({ reason: "no_answer", note: "Gate locked, guard away", driverName: "Hamad" });
  });

  it("says the last attempt on the shopper's order, never the note", async () => {
    const parcel = await parcelOnTheWay();
    await attempts.recordAttempt(driverActor(), { orderId: parcel.orderId, key: parcel.key, reason: "wrong_address", note: "No such block" });
    const [order] = await db.select().from(orders).where(eq(orders.id, parcel.orderId));
    const lines = await db.select().from(orderItems).where(eq(orderItems.orderId, parcel.orderId));
    const track = await ordersModule.orderStepsFor(order, lines);
    expect(track.parcels[0].attempt?.reason).toBe("wrong_address");
    expect(JSON.stringify(track)).not.toContain("No such block");
  });

  it("refuses a second knock within minutes, two at once included, and tells the shopper once", async () => {
    const parcel = await parcelOnTheWay();
    const both = await Promise.allSettled([
      attempts.recordAttempt(driverActor(), { orderId: parcel.orderId, key: parcel.key, reason: "no_answer" }),
      attempts.recordAttempt(driverActor(), { orderId: parcel.orderId, key: parcel.key, reason: "no_answer" }),
    ]);
    expect(both.filter(one => one.status === "fulfilled")).toHaveLength(1);
    expect(both.find(one => one.status === "rejected")).toMatchObject({ reason: { message: "attempt.tooSoon" } });
    expect(await db.select().from(deliveryAttempts)).toHaveLength(1);
    expect((await db.select().from(notifications).where(eq(notifications.kind, "delivery_attempt")))).toHaveLength(1);
  });

  it("is the carrying driver's alone", async () => {
    const parcel = await parcelOnTheWay();
    const input = { orderId: parcel.orderId, key: parcel.key, reason: "refused" };
    await expect(attempts.recordAttempt(colleagueActor(), input)).rejects.toThrow("attempt.anotherDriver");
    await expect(attempts.recordAttempt(rivalActor(), input)).rejects.toThrow("dispatch.notYours");
    await expect(attempts.recordAttempt(adminActor(), input)).rejects.toThrow("attempt.driversOnly");
    await expect(attempts.recordAttempt({ kind: "customer", userId: ids.shopper }, input)).rejects.toThrow("FORBIDDEN:delivery.move");
    expect(await db.select().from(deliveryAttempts)).toHaveLength(0);
  });

  it("asks for a note with 'something else', and only on a parcel on its way", async () => {
    const parcel = await parcelOnTheWay();
    await expect(attempts.recordAttempt(driverActor(), { orderId: parcel.orderId, key: parcel.key, reason: "other", note: "   " })).rejects.toThrow("attempt.noteNeeded");
    await expect(attempts.recordAttempt(driverActor(), { orderId: parcel.orderId, key: parcel.key, reason: "lost" })).rejects.toThrow("attempt.reasonMissing");
    const waiting = await parcelOnTheWay(false);
    await expect(attempts.recordAttempt(driverActor(), { orderId: waiting.orderId, key: waiting.key, reason: "no_answer" })).rejects.toThrow("attempt.notOnTheWay");
    await expect(attempts.recordAttempt(driverActor(), { orderId: parcel.orderId, key: "nope", reason: "no_answer" })).rejects.toThrow("dispatch.unknownParcel");
  });

  /* A parcel NetLet marked on its way for the company names no driver: any of
     the company's drivers may say what happened at its door. */
  it("takes a parcel nobody collected by name from any of the company's drivers", async () => {
    const parcel = await parcelOnTheWay(false);
    await dispatch.moveParcel(adminActor(), parcel.orderId, parcel.key, "shipped");
    await attempts.recordAttempt(colleagueActor(), { orderId: parcel.orderId, key: parcel.key, reason: "later" });
    expect(await db.select().from(deliveryAttempts)).toHaveLength(1);
  });
});

describe("before 0096 is pasted", () => {
  it("draws no button, refuses to record and reads no attempts, with nothing failing", async () => {
    const parcel = await parcelOnTheWay();
    await db.execute(sql`alter table delivery_attempts rename to delivery_attempts_away`);
    attempts.forgetAttemptsReadiness();
    try {
      const board = await dispatch.loadBoard(driverActor(), { state: "transit" });
      expect(board.attemptsOpen).toBe(false);
      expect(board.parcels[0].attempts).toEqual([]);
      await expect(attempts.recordAttempt(driverActor(), { orderId: parcel.orderId, key: parcel.key, reason: "no_answer" })).rejects.toThrow("attempt.notOpen");
      const [order] = await db.select().from(orders).where(eq(orders.id, parcel.orderId));
      const lines = await db.select().from(orderItems).where(eq(orderItems.orderId, parcel.orderId));
      expect((await ordersModule.orderStepsFor(order, lines)).parcels[0].attempt).toBeNull();
    } finally {
      await db.execute(sql`alter table delivery_attempts_away rename to delivery_attempts`);
      attempts.forgetAttemptsReadiness();
    }
  });
});
