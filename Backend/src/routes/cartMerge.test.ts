/**
 * A guest's bag joins the account's at sign-in (`services/cartMerge.ts`, on
 * the owner's word), driven through the procedure every sign-in calls —
 * `customer.profile.update` with the bag on the device — against a real
 * Postgres.
 *
 * Before, the guest's bag was claimed and the account pointed at it, so the
 * account's own bag dropped out of sight: the first test failed on exactly
 * that, the answer naming the guest's bag and the account's still holding two
 * lines.
 */
import { PGlite } from "@electric-sql/pglite";
import { drizzle } from "drizzle-orm/pglite";
import { asc, eq } from "drizzle-orm";
import { readFileSync, readdirSync } from "node:fs";
import path from "node:path";
import { beforeAll, describe, expect, it, vi } from "vitest";
import {
  cartDeliverySlots,
  cartItemAddons,
  cartItems,
  carts,
  customerPreferences,
  productAddons,
  products,
  productVariants,
  users,
  vendors,
} from "../../database/schema.js";
import type { TrpcContext } from "../core/context.js";
import type { User } from "../../database/schema.js";

let db: ReturnType<typeof drizzle>;
let appRouter: any;

function contextFor(user: User | null): TrpcContext {
  return {
    user,
    req: { protocol: "https", headers: {} } as TrpcContext["req"],
    res: { cookie: () => {}, clearCookie: () => {} } as unknown as TrpcContext["res"],
  };
}

const ids = { vendor: 0, lamp: 0, kettle: 0, mug: 0, lampProduct: 0, installation: 0, oneYear: 0, twoYears: 0 };
let shoppers = 0;

beforeAll(async () => {
  const client = new PGlite();
  db = drizzle(client);
  const dir = path.resolve(import.meta.dirname, "../../database");
  for (const file of readdirSync(dir).filter(n => n.endsWith(".sql")).sort()) {
    for (const statement of readFileSync(path.join(dir, file), "utf-8").split("--> statement-breakpoint")) {
      if (statement.trim()) await client.exec(statement);
    }
  }
  vi.doMock("../services/db", async importOriginal => {
    const actual = await importOriginal<typeof import("../services/db")>();
    return { ...actual, getDb: async () => db, touchLastSignedIn: async () => {} };
  });
  vi.stubEnv("JWT_SECRET", "a-test-secret-for-signing-sessions-0123456789");
  vi.stubEnv("DATABASE_URL", "postgres://unused@localhost:5432/unused");
  ({ appRouter } = await import("./index.js"));

  const [vendor] = await db.insert(vendors).values({ slug: "acme", name: "Acme", status: "approved" }).returning();
  ids.vendor = vendor.id;
  const product = async (handle: string) =>
    (await db.insert(products).values({ vendorId: vendor.id, handle, title: handle, status: "published" }).returning())[0].id;
  ids.lampProduct = await product("lamp");
  const variant = async (productId: number) =>
    (await db.insert(productVariants).values({ productId, title: "Default", price: "10.000", stock: 200 }).returning())[0].id;
  ids.lamp = await variant(ids.lampProduct);
  ids.kettle = await variant(await product("kettle"));
  ids.mug = await variant(await product("mug"));
  const addon = async (kind: string, label: string, warrantyMonths: number | null) =>
    (await db.insert(productAddons).values({ productId: ids.lampProduct, kind, label, price: "2.000", warrantyMonths }).returning())[0].id;
  ids.installation = await addon("installation", "Installation", null);
  ids.oneYear = await addon("warranty", "1-year warranty", 12);
  ids.twoYears = await addon("warranty", "2-year warranty", 24);
}, 60_000);

async function shopper(): Promise<User> {
  shoppers += 1;
  const [row] = await db.insert(users).values({ email: `merge${shoppers}@example.com` }).returning();
  return row as User;
}

let bagCount = 0;
async function bag(owner: number | null, lines: [variantId: number, quantity: number][]): Promise<{ id: string; lines: number[] }> {
  bagCount += 1;
  const id = `bag-${bagCount}-${"x".repeat(24)}`;
  await db.insert(carts).values({ id, userId: owner });
  const made: number[] = [];
  for (const [variantId, quantity] of lines) {
    const [row] = await db.insert(cartItems).values({ cartId: id, variantId, quantity }).returning();
    made.push(row.id);
  }
  return { id, lines: made };
}

const linesOf = async (cartId: string) =>
  db.select({ id: cartItems.id, variantId: cartItems.variantId, quantity: cartItems.quantity, deliveryChoice: cartItems.deliveryChoice })
    .from(cartItems).where(eq(cartItems.cartId, cartId)).orderBy(asc(cartItems.variantId));
const pointer = async (userId: number) =>
  (await db.select({ cartId: customerPreferences.cartId }).from(customerPreferences).where(eq(customerPreferences.userId, userId)))[0]?.cartId ?? null;

describe("a guest's bag at sign-in", () => {
  it("joins the bag the account already has, which keeps its id", async () => {
    const user = await shopper();
    const account = await bag(user.id, [[ids.lamp, 2], [ids.mug, 1]]);
    await db.insert(customerPreferences).values({ userId: user.id, cartId: account.id });
    const guest = await bag(null, [[ids.lamp, 1], [ids.kettle, 3]]);

    const answer = await appRouter.createCaller(contextFor(user)).customer.profile.update({ cartId: guest.id });

    expect(answer.cartId).toBe(account.id);
    expect(await pointer(user.id)).toBe(account.id);
    expect(await linesOf(account.id)).toEqual([
      { id: account.lines[0], variantId: ids.lamp, quantity: 3, deliveryChoice: "regular" },
      { id: guest.lines[1], variantId: ids.kettle, quantity: 3, deliveryChoice: "regular" },
      { id: account.lines[1], variantId: ids.mug, quantity: 1, deliveryChoice: "regular" },
    ].sort((a, b) => a.variantId - b.variantId));
    /* The guest's bag is gone, so no other tab can fill it on its own. */
    expect(await db.select().from(carts).where(eq(carts.id, guest.id))).toEqual([]);
    /* Which line each guest line is now, so the page can carry what was chosen. */
    expect(answer.merged).toEqual({
      cartId: account.id,
      lines: [
        { from: String(guest.lines[0]), to: String(account.lines[0]) },
        { from: String(guest.lines[1]), to: String(guest.lines[1]) },
      ],
      all: [account.lines[0], account.lines[1], guest.lines[1]].sort((a, b) => a - b).map(String),
    });
    /* The merged bag reads as one bag of three lines. */
    const read = await appRouter.createCaller(contextFor(user)).commerce.cart.get({ cartId: account.id });
    expect(read.items.map((item: { quantity: number }) => item.quantity).sort()).toEqual([1, 3, 3]);
  });

  it("holds a merged line to the line ceiling", async () => {
    const user = await shopper();
    const account = await bag(user.id, [[ids.lamp, 80]]);
    await db.insert(customerPreferences).values({ userId: user.id, cartId: account.id });
    const guest = await bag(null, [[ids.lamp, 40]]);
    await appRouter.createCaller(contextFor(user)).customer.profile.update({ cartId: guest.id });
    expect((await linesOf(account.id))[0].quantity).toBe(99);
  });

  it("carries the guest's extras into a line both had, a warranty replacing another", async () => {
    const user = await shopper();
    const account = await bag(user.id, [[ids.lamp, 1]]);
    await db.insert(customerPreferences).values({ userId: user.id, cartId: account.id });
    await db.insert(cartItemAddons).values({ cartItemId: account.lines[0], addonId: ids.oneYear });
    const guest = await bag(null, [[ids.lamp, 1]]);
    await db.update(cartItems).set({ deliveryChoice: "fast" }).where(eq(cartItems.id, guest.lines[0]));
    await db.insert(cartItemAddons).values([
      { cartItemId: guest.lines[0], addonId: ids.twoYears },
      { cartItemId: guest.lines[0], addonId: ids.installation },
    ]);

    await appRouter.createCaller(contextFor(user)).customer.profile.update({ cartId: guest.id });

    const extras = await db.select({ addonId: cartItemAddons.addonId }).from(cartItemAddons).where(eq(cartItemAddons.cartItemId, account.lines[0]));
    expect(extras.map(row => row.addonId).sort()).toEqual([ids.installation, ids.twoYears].sort());
    expect((await linesOf(account.id))[0]).toMatchObject({ quantity: 2, deliveryChoice: "fast" });
  });

  it("moves the guest's day and time for a store the account's bag has none for", async () => {
    const user = await shopper();
    const account = await bag(user.id, [[ids.mug, 1]]);
    await db.insert(customerPreferences).values({ userId: user.id, cartId: account.id });
    const guest = await bag(null, [[ids.kettle, 1]]);
    await db.insert(cartDeliverySlots).values({ cartId: guest.id, vendorId: ids.vendor, deliveryDate: "2030-01-06", timeWindow: "evening" });

    await appRouter.createCaller(contextFor(user)).customer.profile.update({ cartId: guest.id });

    expect(await db.select({ date: cartDeliverySlots.deliveryDate }).from(cartDeliverySlots).where(eq(cartDeliverySlots.cartId, account.id)))
      .toEqual([{ date: "2030-01-06" }]);
  });

  it("is claimed as it was when the account has no bag of its own", async () => {
    const user = await shopper();
    const guest = await bag(null, [[ids.kettle, 1]]);
    const answer = await appRouter.createCaller(contextFor(user)).customer.profile.update({ cartId: guest.id });
    expect(answer.cartId).toBe(guest.id);
    expect(answer.merged).toBeNull();
    expect((await db.select({ userId: carts.userId }).from(carts).where(eq(carts.id, guest.id)))[0].userId).toBe(user.id);
  });

  it("leaves a bag that is already the account's as the one pointed at, merging nothing", async () => {
    const user = await shopper();
    const older = await bag(user.id, [[ids.mug, 1]]);
    await db.insert(customerPreferences).values({ userId: user.id, cartId: older.id });
    const mine = await bag(user.id, [[ids.kettle, 1]]);
    const answer = await appRouter.createCaller(contextFor(user)).customer.profile.update({ cartId: mine.id });
    expect(answer.cartId).toBe(mine.id);
    expect(answer.merged).toBeNull();
    expect(await linesOf(older.id)).toHaveLength(1);
  });

  it("never touches somebody else's bag", async () => {
    const user = await shopper();
    const stranger = await shopper();
    const account = await bag(user.id, [[ids.mug, 1]]);
    await db.insert(customerPreferences).values({ userId: user.id, cartId: account.id });
    const theirs = await bag(stranger.id, [[ids.kettle, 5]]);
    const answer = await appRouter.createCaller(contextFor(user)).customer.profile.update({ cartId: theirs.id });
    expect(answer.cartId).toBe(account.id);
    expect(answer.merged).toBeNull();
    expect(await linesOf(theirs.id)).toHaveLength(1);
    expect(await linesOf(account.id)).toHaveLength(1);
  });

  it("merges once when two tabs sign in with one guest bag", async () => {
    const user = await shopper();
    const account = await bag(user.id, [[ids.lamp, 1]]);
    await db.insert(customerPreferences).values({ userId: user.id, cartId: account.id });
    const guest = await bag(null, [[ids.lamp, 2]]);
    const me = appRouter.createCaller(contextFor(user));
    const answers = await Promise.all([me.customer.profile.update({ cartId: guest.id }), me.customer.profile.update({ cartId: guest.id })]);
    expect(answers.map(answer => answer.cartId)).toEqual([account.id, account.id]);
    expect((await linesOf(account.id))[0].quantity).toBe(3);
  });
});
