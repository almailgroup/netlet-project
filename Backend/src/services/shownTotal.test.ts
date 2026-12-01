/**
 * An order is placed at the total the shopper was shown.
 *
 * The order reads every price one last time as it is placed, which is right:
 * a cart stores no price. But the page a shopper confirms on was drawn from a
 * read made a moment, or ten minutes, before the press, and a seller who raised
 * a price in between had the order placed at a figure the shopper never saw —
 * 44.900 over a page that said 39.900, with nothing said. So the page sends
 * the bag's total as it showed it, and a total that has moved refuses the
 * order before anything is taken, for the shopper to see the new one first.
 *
 * Driven through the shop's own procedures against a real Postgres, since the
 * figure compared is the one `commerce.cart.get` hands the page.
 */
import { PGlite } from "@electric-sql/pglite";
import { drizzle } from "drizzle-orm/pglite";
import { readFileSync, readdirSync } from "node:fs";
import path from "node:path";
import { beforeAll, describe, expect, it, vi } from "vitest";
import { eq } from "drizzle-orm";
import { cartItems, discountCodes, orders, pointEntries, productVariants, products, users, vendors } from "../../database/schema.js";
import type { TrpcContext } from "../core/context.js";
import type { User } from "../../database/schema.js";

let db: ReturnType<typeof drizzle>;
let shopper: any;
const ids = { variant: 0, other: 0 };

function contextFor(user: User | null): TrpcContext {
  return {
    user,
    req: { protocol: "https", headers: {} } as TrpcContext["req"],
    res: { cookie: () => {}, clearCookie: () => {} } as unknown as TrpcContext["res"],
  };
}

const door = {
  paymentMethod: "cod" as const,
  contactName: "Noura Al-Sabah",
  contactPhone: "50001234",
  deliveryZoneId: "hawalli",
  addressParts: { area: "Salmiya", block: "5", street: "Salem Al-Mubarak", building: "12" },
};

beforeAll(async () => {
  const client = new PGlite();
  db = drizzle(client);
  const dir = path.resolve(import.meta.dirname, "../../database");
  for (const file of readdirSync(dir).filter(n => n.endsWith(".sql")).sort()) {
    for (const statement of readFileSync(path.join(dir, file), "utf-8").split("--> statement-breakpoint")) {
      if (statement.trim()) await client.exec(statement);
    }
  }
  vi.doMock("./db", () => ({ getDb: async () => db }));
  const { appRouter } = await import("../routes/index.js");

  const [buyer] = await db.insert(users).values({ email: "noura@example.test", name: "Noura" }).returning();
  const [store] = await db.insert(vendors).values({ slug: "acme", name: "Acme", status: "approved", commissionPercent: "10.00" }).returning();
  const [lamp] = await db.insert(products).values({ vendorId: store.id, handle: "acme-lamp", title: "Harbour Desk Lamp", status: "published" }).returning();
  const [variant] = await db.insert(productVariants).values({ productId: lamp.id, title: "Charcoal", sku: "LAMP-CH", price: "24.375", stock: 20 }).returning();
  const [kettle] = await db.insert(products).values({ vendorId: store.id, handle: "acme-kettle", title: "Copper Kettle", status: "published" }).returning();
  const [second] = await db.insert(productVariants).values({ productId: kettle.id, title: "Default", sku: "KETTLE", price: "11.250", stock: 20 }).returning();
  ids.variant = variant.id;
  ids.other = second.id;
  shopper = appRouter.createCaller(contextFor(buyer as User));
}, 60_000);

const setPrice = (price: string) => db.update(productVariants).set({ price }).where(eq(productVariants.id, ids.variant));
const stock = async () => (await db.select({ stock: productVariants.stock }).from(productVariants).where(eq(productVariants.id, ids.variant)))[0].stock;
const orderCount = async () => (await db.select({ id: orders.id }).from(orders)).length;

describe("an order and the total the shopper was shown", () => {
  it("is refused when a price moved after the page was drawn, and nothing is taken", async () => {
    await setPrice("24.375");
    const cart = await shopper.commerce.cart.create({ lines: [{ variantId: String(ids.variant), quantity: 1 }] });
    const shown = cart.total.amount;
    expect(shown).toBe("24.375");
    const before = { stock: await stock(), orders: await orderCount() };

    await setPrice("29.375");
    await expect(shopper.orders.place({ cartId: cart.id, ...door, expectTotal: shown })).rejects.toMatchObject({ message: "order.totalMoved" });
    expect(await stock()).toBe(before.stock);
    expect(await orderCount()).toBe(before.orders);
    /* The bag is as it was, for the page to read again. */
    expect((await db.select().from(cartItems).where(eq(cartItems.cartId, cart.id))).length).toBe(1);

    /* Read again, the new total is the one confirmed. */
    const again = await shopper.commerce.cart.get({ cartId: cart.id });
    expect(again.total.amount).toBe("29.375");
    const placed = await shopper.orders.place({ cartId: cart.id, ...door, expectTotal: again.total.amount });
    expect(placed.total).toBe("29.375");
    expect(await stock()).toBe(before.stock - 1);
  });

  it("is refused when the price fell, too: the shopper is shown the figure they will pay", async () => {
    await setPrice("24.375");
    const cart = await shopper.commerce.cart.create({ lines: [{ variantId: String(ids.variant), quantity: 2 }] });
    await setPrice("20.000");
    await expect(shopper.orders.place({ cartId: cart.id, ...door, expectTotal: cart.total.amount })).rejects.toMatchObject({ message: "order.totalMoved" });
  });

  it("places the order when the total is the one shown, however it is written", async () => {
    await setPrice("24.000");
    const cart = await shopper.commerce.cart.create({ lines: [{ variantId: String(ids.variant), quantity: 1 }, { variantId: String(ids.other), quantity: 2 }] });
    expect(cart.total.amount).toBe("46.500");
    const placed = await shopper.orders.place({ cartId: cart.id, ...door, expectTotal: "46.5" });
    expect(placed.total).toBe("46.500");
  });

  it("holds the total of what is being checked out, not of the whole bag", async () => {
    await setPrice("24.000");
    const cart = await shopper.commerce.cart.create({ lines: [{ variantId: String(ids.variant), quantity: 1 }, { variantId: String(ids.other), quantity: 1 }] });
    const kettleLine = cart.items.find((item: { variantId: string }) => item.variantId === String(ids.other)).lineId;
    const narrowed = await shopper.commerce.cart.get({ cartId: cart.id, skip: [kettleLine] });
    expect(narrowed.total.amount).toBe("24.000");
    const placed = await shopper.orders.place({ cartId: cart.id, skip: [kettleLine], ...door, expectTotal: narrowed.total.amount });
    expect(placed.total).toBe("24.000");
  });

  it("is the bag's own total: a code and points come off after it, and do not move it", async () => {
    await setPrice("24.000");
    await db.insert(discountCodes).values({ code: "SHOWN10", kind: "percent", value: "10" });
    const [buyer] = await db.select({ id: users.id }).from(users).where(eq(users.email, "noura@example.test"));
    await db.insert(pointEntries).values({ userId: buyer.id, points: 500, reason: "admin_adjustment" });
    const cart = await shopper.commerce.cart.create({ lines: [{ variantId: String(ids.variant), quantity: 1 }] });
    expect(cart.total.amount).toBe("24.000");
    const placed = await shopper.orders.place({ cartId: cart.id, ...door, voucherCode: "SHOWN10", usePoints: true, expectTotal: cart.total.amount });
    /* 24.000 less ten percent (2.400) less 500 points (0.500). */
    expect(placed.total).toBe("21.100");
  });

  it("still places an order from an app that sends no total", async () => {
    await setPrice("24.000");
    const cart = await shopper.commerce.cart.create({ lines: [{ variantId: String(ids.variant), quantity: 1 }] });
    await setPrice("25.000");
    const placed = await shopper.orders.place({ cartId: cart.id, ...door });
    expect(placed.total).toBe("25.000");
  });

  it("leaves an emptied bag to the order's own refusal", async () => {
    await setPrice("24.000");
    const cart = await shopper.commerce.cart.create({ lines: [{ variantId: String(ids.variant), quantity: 1 }] });
    await db.delete(cartItems).where(eq(cartItems.cartId, cart.id));
    const refusal = await shopper.orders.place({ cartId: cart.id, ...door, expectTotal: cart.total.amount }).catch((error: Error) => error.message);
    expect(refusal).not.toBe("order.totalMoved");
    expect(String(refusal)).toMatch(/^order\./);
  });
});
