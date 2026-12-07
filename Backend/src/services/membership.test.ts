/**
 * NetLet membership (4.1) against a real Postgres.
 *
 * The rules are proved pure in `Shared/commerce/membership.test.ts` and
 * `shopperPrice.test.ts`. What needs a database is that the bag and checkout
 * agree for a member — price, delivery and total — that the permit gate holds
 * on the read, that the order freezes what it was given, and that granting is
 * NetLet's alone.
 */
import { PGlite } from "@electric-sql/pglite";
import { drizzle } from "drizzle-orm/pglite";
import { and, eq } from "drizzle-orm";
import { readFileSync, readdirSync } from "node:fs";
import path from "node:path";
import { beforeAll, describe, expect, it, vi } from "vitest";
import { auditLog, cartItems, carts, memberships, orderItems, orders, pointEntries, productVariants, products, users, vendors } from "../../database/schema.js";
import type { Actor } from "../../../Shared/inventory/permissions.js";

let db: ReturnType<typeof drizzle>;
let membership: typeof import("./membership.js");
let catalog: typeof import("./catalog.js");
let ordersModule: typeof import("./orders.js");
let dispatch: typeof import("./dispatch.js");
let inventory: typeof import("./inventory.js");
const ids = { admin: 0, noura: 0, fahad: 0, acme: 0, beta: 0, lamp: 0, lampProduct: 0, rug: 0 };
const admin = (): Actor => ({ kind: "admin", userId: ids.admin });
const manager = (): Actor => ({ kind: "vendor", userId: ids.fahad, vendorId: ids.acme, role: "manager" });
let carted = 0;

async function basket(userId: number) {
  const [cart] = await db.insert(carts).values({ id: `cart-m-${carted++}`, userId }).returning();
  await db.insert(cartItems).values([{ cartId: cart.id, variantId: ids.lamp, quantity: 1 }, { cartId: cart.id, variantId: ids.rug, quantity: 1 }]);
  return cart.id;
}
const place = (cartId: string, userId: number) => ordersModule.placeOrder(cartId, { email: "x@shop.test", userId, contactName: "N", contactPhone: "+96550000000", deliveryZoneId: "hawalli", addressLine: "Block 4", paymentMethod: "cod" });

beforeAll(async () => {
  const client = new PGlite();
  db = drizzle(client);
  const dir = path.resolve(import.meta.dirname, "../../database");
  for (const file of readdirSync(dir).filter(n => n.endsWith(".sql")).sort()) {
    for (const statement of readFileSync(path.join(dir, file), "utf-8").split("--> statement-breakpoint")) {
      if (statement.trim()) await client.exec(statement);
    }
  }
  vi.doMock("./db", async importOriginal => ({ ...(await importOriginal<typeof import("./db.js")>()), getDb: async () => db }));
  membership = await import("./membership.js");
  catalog = await import("./catalog.js");
  ordersModule = await import("./orders.js");
  dispatch = await import("./dispatch.js");
  inventory = await import("./inventory.js");

  for (const [key, email, role] of [["admin", "owner@netlet.test", "admin"], ["noura", "noura@shop.test", "user"], ["fahad", "fahad@shop.test", "user"]] as const) {
    ids[key] = (await db.insert(users).values({ email, role }).returning())[0].id;
  }
  const nextYear = new Date(Date.now() + 365 * 86_400_000);
  ids.acme = (await db.insert(vendors).values({ slug: "acme", name: "Acme", status: "approved", deliveryFlat: "1.500", discountLicenceNumber: "MOC-1", discountLicenceExpiresAt: nextYear }).returning())[0].id;
  /* No permit: Beta's member price must not reach anybody. */
  ids.beta = (await db.insert(vendors).values({ slug: "beta", name: "Beta", status: "approved", deliveryFlat: "2.000" }).returning())[0].id;
  const [lampProduct] = await db.insert(products).values({ vendorId: ids.acme, handle: "lamp", title: "Lamp", status: "published" }).returning();
  ids.lampProduct = lampProduct.id;
  ids.lamp = (await db.insert(productVariants).values({ productId: lampProduct.id, title: "Default", price: "20.000", memberPrice: "17.000", stock: 50 }).returning())[0].id;
  const [rugProduct] = await db.insert(products).values({ vendorId: ids.beta, handle: "rug", title: "Rug", status: "published" }).returning();
  ids.rug = (await db.insert(productVariants).values({ productId: rugProduct.id, title: "Default", price: "30.000", memberPrice: "25.000", stock: 50 }).returning())[0].id;
}, 60_000);

describe("granting", () => {
  it("is NetLet's alone, by an account's email", async () => {
    await expect(membership.grantMembership(manager(), { email: "noura@shop.test", months: 3 })).rejects.toThrow("FORBIDDEN:membership.manage");
    await expect(membership.grantMembership(admin(), { email: "nobody@shop.test", months: 3 })).rejects.toMatchObject({ reason: "membership.noSuchAccount" });
    await expect(membership.grantMembership(admin(), { email: "noura@shop.test", months: 13 })).rejects.toMatchObject({ reason: "membership.badMonths" });
  });

  it("extends rather than overlaps when granted again", async () => {
    const first = await membership.grantMembership(admin(), { email: " Noura@Shop.test ", months: 3, note: "Pilot" });
    const second = await membership.grantMembership(admin(), { email: "noura@shop.test", months: 1 });
    expect(second.startsAt).toEqual(first.endsAt);
    const mine = await membership.myMembership(ids.noura);
    expect(mine).toMatchObject({ member: true, until: second.endsAt, freeDeliveryOver: null });
    expect((await membership.myMembership(ids.fahad)).member).toBe(false);
  });
});

describe("a member's basket", () => {
  it("shows the member price only where the permit allows, and waives every seller's delivery", async () => {
    const cart = (await catalog.getCart(await basket(ids.noura)))!;
    const lamp = cart.items.find(item => item.productTitle === "Lamp")!;
    const rug = cart.items.find(item => item.productTitle === "Rug")!;
    expect(lamp).toMatchObject({ unitPrice: { amount: "17.000" }, priceReason: "member", agreedFrom: { amount: "20.000" } });
    expect(rug).toMatchObject({ unitPrice: { amount: "30.000" }, priceReason: null });
    expect(cart.delivery.total.amount).toBe("0.000");
    expect(cart.delivery.memberWaived?.amount).toBe("3.500");
    /* Fast included (4.1), so the bag's Fast choice says free. */
    expect(cart.delivery.memberFree).toBe(true);
    expect(cart.total.amount).toBe("47.000");
  });

  it("is charged exactly what the bag said, and the order freezes what NetLet carried", async () => {
    const cartId = await basket(ids.noura);
    const shown = (await catalog.getCart(cartId))!;
    const placed = await place(cartId, ids.noura);
    expect(placed.order.grandTotal).toBe(shown.total.amount);
    const [order] = await db.select().from(orders).where(eq(orders.id, placed.order.id));
    expect(order).toMatchObject({ member: true, deliveryWaived: "3.500", deliveryTotal: "0.000" });
    expect(order.deliveryBreakdown).toEqual([
      { vendorId: ids.acme, vendorName: "Acme", destinationLabel: null, fee: "0.000", waived: "1.500" },
      { vendorId: ids.beta, vendorName: "Beta", destinationLabel: null, fee: "0.000", waived: "2.000" },
    ]);
    const lines = await db.select().from(orderItems).where(eq(orderItems.orderId, placed.order.id));
    expect(lines.find(line => line.productTitle === "Lamp")?.unitPrice).toBe("17.000");
  });

  it("pays delivery like anybody under NetLet's minimum", async () => {
    await membership.setTerms(admin(), { freeDeliveryOver: "100.000" });
    expect((await catalog.getCart(await basket(ids.noura)))!.delivery.memberFree).toBe(false);
    const placed = await place(await basket(ids.noura), ids.noura);
    const [order] = await db.select().from(orders).where(eq(orders.id, placed.order.id));
    expect(order).toMatchObject({ member: true, deliveryWaived: "0.000", deliveryTotal: "3.500" });
    await membership.setTerms(admin(), { freeDeliveryOver: null });
  });
});

describe("everybody else", () => {
  it("pays the shelf and the delivery, and sees no member price", async () => {
    const cart = (await catalog.getCart(await basket(ids.fahad)))!;
    expect(cart.items.find(item => item.productTitle === "Lamp")).toMatchObject({ unitPrice: { amount: "20.000" }, priceReason: null, agreedFrom: null });
    expect(cart.delivery).toMatchObject({ total: { amount: "3.500" }, memberWaived: null, memberFree: false });
    const placed = await place(await basket(ids.fahad), ids.fahad);
    const [order] = await db.select().from(orders).where(eq(orders.id, placed.order.id));
    expect(order).toMatchObject({ member: false, deliveryWaived: "0.000" });
  });
});

describe("the dispatch board", () => {
  it("puts a member's parcels first, and says why", async () => {
    await db.update(orderItems).set({ fulfilment: "preparing" });
    const board = await dispatch.loadBoard(admin(), { state: "waiting" });
    const firstNonMember = board.parcels.findIndex(parcel => !parcel.member);
    const lastMember = board.parcels.map(parcel => parcel.member).lastIndexOf(true);
    expect(lastMember).toBeGreaterThanOrEqual(0);
    expect(lastMember).toBeLessThan(firstNonMember);
  });
});

describe("ending a membership", () => {
  it("stops the benefits from now on", async () => {
    const { rows } = await membership.listMemberships(admin(), { current: true });
    for (const row of rows) await membership.endMembership(admin(), row.id);
    await expect(membership.endMembership(admin(), rows[0].id)).rejects.toMatchObject({ reason: "membership.notFound" });
    const cart = (await catalog.getCart(await basket(ids.noura)))!;
    expect(cart.items.find(item => item.productTitle === "Lamp")?.unitPrice.amount).toBe("20.000");
    expect(cart.delivery.total.amount).toBe("3.500");
  });
});

describe("a seller's member price", () => {
  it("is below the shelf, or refused", async () => {
    await expect(inventory.saveVariant(manager(), { id: ids.lamp, productId: ids.lampProduct, title: "Default", price: "20.000", memberPrice: "21.000" })).rejects.toThrow("membership.priceNotBelow");
    await inventory.saveVariant(manager(), { id: ids.lamp, productId: ids.lampProduct, title: "Default", price: "20.000", memberPrice: null });
    const [variant] = await db.select().from(productVariants).where(eq(productVariants.id, ids.lamp));
    expect(variant.memberPrice).toBeNull();
    /* And the save did not touch the stock. */
    expect(variant.stock).toBeGreaterThan(0);
  });
});

describe("buying with points", () => {
  async function shopperWith(points: number) {
    const [user] = await db.insert(users).values({ email: `buyer-${Math.random().toString(36).slice(2)}@shop.test` }).returning();
    if (points > 0) await db.insert(pointEntries).values({ userId: user.id, points, reason: "admin_adjustment", pot: "points" });
    return user.id;
  }

  it("is not for sale until NetLet sets a price, and only NetLet sets it", async () => {
    const buyer = await shopperWith(50_000);
    await expect(membership.buyMembership(buyer, 1)).rejects.toMatchObject({ reason: "membership.notForSale" });
    expect(await membership.myMembership(buyer)).toMatchObject({ pointsPerMonth: 0, points: 0 });
    await expect(membership.setPointsPrice(manager(), "5000")).rejects.toThrow("FORBIDDEN:membership.manage");
    await expect(membership.setPointsPrice(admin(), "5.5")).rejects.toMatchObject({ reason: "membership.badPrice" });
    expect(await membership.setPointsPrice(admin(), "5000")).toEqual({ pointsPerMonth: 5000 });
    const [audit] = await db.select().from(auditLog).where(eq(auditLog.action, "membership.setPrice"));
    expect(audit).toBeTruthy();
    expect(await membership.myMembership(buyer)).toMatchObject({ member: false, pointsPerMonth: 5000, points: 50_000 });
  });

  it("spends the points, queues the months and makes the shopper a member", async () => {
    await membership.setPointsPrice(admin(), "5000");
    const buyer = await shopperWith(12_000);
    const bought = await membership.buyMembership(buyer, 2);
    expect(bought.points).toBe(10_000);
    const mine = await membership.myMembership(buyer);
    expect(mine).toMatchObject({ member: true, points: 2_000 });
    const [row] = await db.select().from(memberships).where(eq(memberships.userId, buyer));
    expect(row.source).toBe("points");
    const spent = await db.select().from(pointEntries).where(and(eq(pointEntries.userId, buyer), eq(pointEntries.reason, "membership_bought")));
    expect(spent.map(entry => entry.points)).toEqual([-10_000]);
  });

  it("refuses more months than the points pay for, and a bad number of months", async () => {
    await membership.setPointsPrice(admin(), "5000");
    const buyer = await shopperWith(4_999);
    await expect(membership.buyMembership(buyer, 1)).rejects.toMatchObject({ reason: "membership.notEnoughPoints" });
    await expect(membership.buyMembership(buyer, 13)).rejects.toMatchObject({ reason: "membership.badMonths" });
    expect((await membership.myMembership(buyer)).member).toBe(false);
  });

  it("is refused when the price moved after the card showed what it costs, and nothing is spent", async () => {
    await membership.setPointsPrice(admin(), "5000");
    const buyer = await shopperWith(40_000);
    /* The card said 3 months for 15,000 points; NetLet's desk then raised
       the month's price before the press. */
    await membership.setPointsPrice(admin(), "6000");
    await expect(membership.buyMembership(buyer, 3, new Date(), 15_000)).rejects.toMatchObject({ reason: "membership.priceMoved" });
    expect(await db.select().from(memberships).where(eq(memberships.userId, buyer))).toHaveLength(0);
    expect((await membership.myMembership(buyer)).points).toBe(40_000);
    /* Read again, the new cost is the one confirmed. */
    expect((await membership.buyMembership(buyer, 3, new Date(), 18_000)).points).toBe(18_000);
    /* A fall is a change too, and an app that sends no cost buys at the
       price of the moment, as every purchase did. */
    await membership.setPointsPrice(admin(), "5000");
    await expect(membership.buyMembership(buyer, 1, new Date(), 6_000)).rejects.toMatchObject({ reason: "membership.priceMoved" });
    expect((await membership.buyMembership(buyer, 1)).points).toBe(5_000);
  });

  it("cannot spend the same points twice when pressed twice at once", async () => {
    await membership.setPointsPrice(admin(), "5000");
    const buyer = await shopperWith(5_000);
    const results = await Promise.allSettled([membership.buyMembership(buyer, 1), membership.buyMembership(buyer, 1)]);
    expect(results.filter(result => result.status === "fulfilled")).toHaveLength(1);
    expect(await db.select().from(memberships).where(eq(memberships.userId, buyer))).toHaveLength(1);
    expect((await membership.myMembership(buyer)).points).toBe(0);
  });
});

describe("the desk", () => {
  it("grants to an account made with a phone alone, by its number typed any way", async () => {
    const [phoned] = await db.insert(users).values({ email: null, phone: "+96566112233", name: "Dalal Al-Ali" }).returning();
    await membership.grantMembership(admin(), { account: "6611 2233", months: 2 });
    await membership.grantMembership(admin(), { account: "٠٠٩٦٥٦٦١١٢٢٣٣", months: 1 });
    expect(await db.select().from(memberships).where(eq(memberships.userId, phoned.id))).toHaveLength(2);
    /* A number that is not a Kuwaiti mobile, and one nobody has, are refused alike. */
    await expect(membership.grantMembership(admin(), { account: "2222 3333", months: 1 })).rejects.toMatchObject({ reason: "membership.noSuchAccount" });
    await expect(membership.grantMembership(admin(), { account: "5555 0000", months: 1 })).rejects.toMatchObject({ reason: "membership.noSuchAccount" });
    /* An older app's `email` still grants. */
    await membership.grantMembership(admin(), { email: "fahad@shop.test", months: 1 });
  });

  it("says who a grant is for without an email, and finds it by email, name or number, counting each view", async () => {
    const all = await membership.listMemberships(admin(), {});
    const dalal = all.rows.find(row => row.name === "Dalal Al-Ali");
    expect(dalal).toMatchObject({ email: null, phone: "+96566112233" });

    const byName = await membership.listMemberships(admin(), { query: "dalal" });
    expect(byName.rows.map(row => row.name)).toEqual(["Dalal Al-Ali", "Dalal Al-Ali"]);
    expect(byName.counts).toEqual({ current: 2, all: 2 });
    const byNumber = await membership.listMemberships(admin(), { query: "6611 2233" });
    expect(byNumber.total).toBe(2);
    expect((await membership.listMemberships(admin(), { query: "+965 ٦٦١١ ٢٢٣٣" })).total).toBe(2);
    expect((await membership.listMemberships(admin(), { query: "6611" })).total).toBe(2);
    const byEmail = await membership.listMemberships(admin(), { query: "fahad@shop" });
    expect(byEmail.rows.every(row => row.email === "fahad@shop.test")).toBe(true);
    expect(byEmail.total).toBeGreaterThan(0);
    const nobody = await membership.listMemberships(admin(), { query: "zz-nobody" });
    expect(nobody).toMatchObject({ total: 0, counts: { current: 0, all: 0 } });
    /* A `%` is the letter, not a wildcard. */
    expect((await membership.listMemberships(admin(), { query: "%" })).total).toBe(0);
    /* The counts are over the search, whichever view is shown. */
    const current = await membership.listMemberships(admin(), { current: true });
    expect(current.counts.all).toBe(all.total);
    expect(current.counts.current).toBe(current.total);
  });
});
