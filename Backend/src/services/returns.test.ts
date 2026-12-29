/**
 * Returns and exchanges, through the API against a real Postgres (3.2.8).
 *
 * The decisions are proved pure in `Shared/commerce/returnRequests.test.ts`.
 * What needs a database is who may do what to whose return, that a refund
 * moves the money every report reads, and that an exchange really sends
 * something — so every call goes through the router as the person it is about.
 */
import { PGlite } from "@electric-sql/pglite";
import { drizzle } from "drizzle-orm/pglite";
import { eq, sql } from "drizzle-orm";
import { readFileSync, readdirSync } from "node:fs";
import path from "node:path";
import { beforeAll, beforeEach, describe, expect, it, vi } from "vitest";
import {
  auditLog,
  cartItems,
  carts,
  categories,
  discountCodes,
  giftCards,
  invoices,
  notifications,
  orderItems,
  orders,
  pointEntries,
  productVariants,
  products,
  returnRequests,
  users,
  vendorMembers,
  vendors,
  type User,
} from "../../database/schema.js";
import type { TrpcContext } from "../core/context.js";

let db: ReturnType<typeof drizzle>;
// eslint-disable-next-line @typescript-eslint/no-explicit-any
let appRouter: any;
let ordersModule: typeof import("./orders.js");

type Who = "shopper" | "stranger" | "admin" | "manager" | "staff" | "rival";
const people = {} as Record<Who, User>;
const ids = { acme: 0, beta: 0, sofaVariant: 0, tomatoVariant: 0, mugVariant: 0 };

const contextFor = (user: User | null): TrpcContext => ({
  user,
  req: { protocol: "https", headers: {}, ip: "10.0.0.1" } as TrpcContext["req"],
  res: { cookie: () => {}, clearCookie: () => {} } as unknown as TrpcContext["res"],
});
const as = (who: Who) => appRouter.createCaller(contextFor(people[who]));
const model = { on: false, answer: null as string | null, asked: [] as { task: string; prompt: string }[] };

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
  /* A stand-in model for the note's reading (3.5.2): off unless a test turns it on. */
  vi.doMock("./gemini", async importOriginal => ({
    ...(await importOriginal<typeof import("./gemini.js")>()),
    modelAvailable: async () => model.on,
    askModel: async (task: string, call: { prompt: string }) => { model.asked.push({ task, prompt: call.prompt }); return model.answer; },
  }));
  appRouter = (await import("../routes/index.js")).appRouter;
  ordersModule = await import("./orders.js");

  for (const who of ["shopper", "stranger", "admin", "manager", "staff", "rival"] as Who[]) {
    const [row] = await db.insert(users).values({
      email: `${who}@netlet.test`, name: who, ...(who === "admin" ? { role: "admin" } : {}),
    }).returning();
    people[who] = row;
  }
  const [acme] = await db.insert(vendors).values({ slug: "acme", name: "Acme", status: "approved" }).returning();
  const [beta] = await db.insert(vendors).values({ slug: "beta", name: "Beta", status: "approved" }).returning();
  ids.acme = acme.id; ids.beta = beta.id;
  await db.insert(vendorMembers).values([
    { vendorId: acme.id, userId: people.manager.id, role: "manager" },
    { vendorId: acme.id, userId: people.staff.id, role: "staff" },
    { vendorId: beta.id, userId: people.rival.id, role: "owner" },
  ]);
  const [grocery] = await db.insert(categories).values({ slug: "grocery", name: "Grocery" }).returning();

  const product = async (vendorId: number, handle: string, price: string, categoryId: number | null = null) => {
    const [row] = await db.insert(products).values({ vendorId, handle, title: handle, status: "published", categoryId }).returning();
    const [variant] = await db.insert(productVariants).values({ productId: row.id, title: "Default", sku: handle, price, stock: 10 }).returning();
    return variant.id;
  };
  ids.sofaVariant = await product(acme.id, "sofa", "240.000");
  ids.tomatoVariant = await product(acme.id, "tomatoes", "0.600", grocery.id);
  ids.mugVariant = await product(beta.id, "mug", "4.000");
}, 60_000);

beforeEach(async () => {
  await db.delete(invoices);
  await db.delete(returnRequests);
  await db.delete(orderItems);
  await db.delete(orders);
  await db.delete(cartItems);
  await db.delete(carts);
  await db.update(productVariants).set({ stock: 10 });
});

/** A paid, delivered order of a sofa, tomatoes and a mug, as the shopper. */
async function delivered(paying: Record<string, unknown> = {}) {
  const [cart] = await db.insert(carts).values({ id: `cart-${Math.random().toString(36).slice(2)}`, userId: people.shopper.id }).returning();
  await db.insert(cartItems).values([
    { cartId: cart.id, variantId: ids.sofaVariant, quantity: 1 },
    { cartId: cart.id, variantId: ids.tomatoVariant, quantity: 2 },
    { cartId: cart.id, variantId: ids.mugVariant, quantity: 1 },
  ]);
  const placed = await ordersModule.placeOrder(cart.id, {
    email: people.shopper.email, userId: people.shopper.id, contactName: "A Shopper",
    contactPhone: "+96550000000", deliveryZoneId: "hawalli", addressLine: "Block 4", paymentMethod: "cod", ...paying,
  });
  await db.update(orderItems).set({ fulfilment: "delivered", deliveredAt: new Date() }).where(eq(orderItems.orderId, placed.order.id));
  await db.update(orders).set({ status: "paid", paymentCollectedAt: new Date() }).where(eq(orders.id, placed.order.id));
  const lines = await db.select().from(orderItems).where(eq(orderItems.orderId, placed.order.id));
  return {
    reference: placed.order.reference,
    orderId: placed.order.id,
    sofa: lines.find(line => line.productTitle === "sofa")!,
    tomatoes: lines.find(line => line.productTitle === "tomatoes")!,
    mug: lines.find(line => line.productTitle === "mug")!,
  };
}

const ask = (who: Who, input: Record<string, unknown>) => as(who).orders.requestReturn(input);

describe("asking", () => {
  it("approves a damaged item at once, and shows it on the order", async () => {
    const order = await delivered();
    const reply = await ask("shopper", { reference: order.reference, orderItemId: order.sofa.id, kind: "refund", reason: "damaged" });
    expect(reply.status).toBe("approved");
    const detail = await as("shopper").orders.get({ reference: order.reference });
    expect(detail.returns).toEqual([expect.objectContaining({ orderItemId: order.sofa.id, status: "approved", decidedBy: "auto" })]);
  });

  it("declines a change of mind on perishable groceries, and leaves 'other' to the seller", async () => {
    const order = await delivered();
    expect((await ask("shopper", { reference: order.reference, orderItemId: order.tomatoes.id, kind: "refund", reason: "changedMind" })))
      .toMatchObject({ status: "declined", declineReason: "returns.perishableNoChangeOfMind" });
    expect((await ask("shopper", { reference: order.reference, orderItemId: order.sofa.id, kind: "refund", reason: "other", note: "Colour clashes" })).status)
      .toBe("requested");
  });

  it("insists 'other' says something", async () => {
    const order = await delivered();
    await expect(ask("shopper", { reference: order.reference, orderItemId: order.sofa.id, kind: "refund", reason: "other" }))
      .rejects.toMatchObject({ message: "returns.needsReason" });
  });

  it("refuses a line that is not returnable, saying why", async () => {
    const order = await delivered();
    await db.update(orders).set({ status: "pending_payment" }).where(eq(orders.id, order.orderId));
    await expect(ask("shopper", { reference: order.reference, orderItemId: order.sofa.id, kind: "refund", reason: "damaged" }))
      .rejects.toMatchObject({ message: "returns.blockedUnpaid" });
    await db.update(orders).set({ status: "paid" }).where(eq(orders.id, order.orderId));
    await db.update(orderItems).set({ deliveredAt: new Date(Date.now() - 30 * 86_400_000) }).where(eq(orderItems.id, order.sofa.id));
    await expect(ask("shopper", { reference: order.reference, orderItemId: order.sofa.id, kind: "refund", reason: "damaged" }))
      .rejects.toMatchObject({ message: "returns.blockedWindowClosed" });
  });

  /* Not "not yours": an answer that differs would confirm the order exists. */
  it("does not find another shopper's order", async () => {
    const order = await delivered();
    await expect(ask("stranger", { reference: order.reference, orderItemId: order.sofa.id, kind: "refund", reason: "damaged" }))
      .rejects.toMatchObject({ code: "NOT_FOUND" });
  });

  /* Two taps on a phone. */
  it("allows one open request per line, enforced by the database", async () => {
    const order = await delivered();
    const input = { reference: order.reference, orderItemId: order.sofa.id, kind: "refund", reason: "damaged" };
    const results = await Promise.allSettled([ask("shopper", input), ask("shopper", input)]);
    expect(results.filter(r => r.status === "fulfilled")).toHaveLength(1);
    expect(results.find(r => r.status === "rejected")).toMatchObject({ reason: { message: "returns.alreadyOpen" } });
  });

  it("lets the shopper withdraw before collection and not after", async () => {
    const order = await delivered();
    const { id } = await ask("shopper", { reference: order.reference, orderItemId: order.sofa.id, kind: "refund", reason: "damaged" });
    await as("shopper").orders.cancelReturn({ requestId: id });
    const { id: again } = await ask("shopper", { reference: order.reference, orderItemId: order.sofa.id, kind: "refund", reason: "damaged" });
    await as("manager").returns.collect({ requestId: again });
    await expect(as("shopper").orders.cancelReturn({ requestId: again })).rejects.toMatchObject({ message: "returns.moved" });
    await expect(as("stranger").orders.cancelReturn({ requestId: again })).rejects.toMatchObject({ message: "returns.moved" });
  });

  /* The account's Returns page: every order's returns, the asker's alone. */
  it("lists the shopper's returns across their orders, newest first, and nobody else's", async () => {
    const first = await delivered();
    const second = await delivered();
    const before = (await as("shopper").orders.myReturns()).length;
    await ask("shopper", { reference: first.reference, orderItemId: first.sofa.id, kind: "refund", reason: "damaged" });
    await ask("shopper", { reference: second.reference, orderItemId: second.tomatoes.id, kind: "refund", reason: "changedMind" });
    const mine = await as("shopper").orders.myReturns();
    expect(mine.length).toBe(before + 2);
    expect(mine[0]).toMatchObject({ orderReference: second.reference, status: "declined", quantity: expect.any(Number) });
    expect(mine[1]).toMatchObject({ orderReference: first.reference, status: "approved", productTitle: expect.any(String) });
    expect(mine[0]).toHaveProperty("photo");
    expect(mine[0]).not.toHaveProperty("decidedBy");
    expect(await as("stranger").orders.myReturns()).toEqual([]);
  });
});

describe("the desk", () => {
  it("shows each store its own returns, and NetLet every one", async () => {
    const order = await delivered();
    await ask("shopper", { reference: order.reference, orderItemId: order.sofa.id, kind: "refund", reason: "damaged" });
    await ask("shopper", { reference: order.reference, orderItemId: order.mug.id, kind: "refund", reason: "defective" });
    expect((await as("manager").returns.list()).map((row: { productTitle: string }) => row.productTitle)).toEqual(["sofa"]);
    expect((await as("rival").returns.list()).map((row: { productTitle: string }) => row.productTitle)).toEqual(["mug"]);
    expect(await as("admin").returns.list()).toHaveLength(2);
    expect(await as("manager").returns.waiting()).toBe(1);
  });

  it("is searched by the order's number or the item, within the store's own", async () => {
    const order = await delivered();
    await ask("shopper", { reference: order.reference, orderItemId: order.sofa.id, kind: "refund", reason: "damaged" });
    await ask("shopper", { reference: order.reference, orderItemId: order.mug.id, kind: "refund", reason: "defective" });
    const titles = (rows: { productTitle: string }[]) => rows.map(row => row.productTitle);
    /* The number however it is typed: a part of it, in lower case. */
    const part = order.reference.slice(-5).toLowerCase();
    expect(titles(await as("admin").returns.list({ query: part }))).toEqual(expect.arrayContaining(["sofa", "mug"]));
    expect(titles(await as("admin").returns.list({ query: `sofa ${part}` }))).toEqual(["sofa"]);
    /* Another store's item is never found by its words. */
    expect(await as("manager").returns.list({ query: "mug" })).toEqual([]);
    expect(await as("admin").returns.list({ query: "nothing-called-this" })).toEqual([]);
    /* A "%" is a percent sign, not every request. */
    expect(await as("admin").returns.list({ query: "%" })).toEqual([]);
  });

  it("is a manager's, not staff's or a shopper's", async () => {
    await expect(as("staff").returns.list()).rejects.toMatchObject({ code: "FORBIDDEN" });
    await expect(as("shopper").returns.list()).rejects.toMatchObject({ code: "FORBIDDEN" });
  });

  it("does not find another store's request", async () => {
    const order = await delivered();
    const { id } = await ask("shopper", { reference: order.reference, orderItemId: order.sofa.id, kind: "refund", reason: "damaged" });
    await expect(as("rival").returns.collect({ requestId: id })).rejects.toMatchObject({ code: "NOT_FOUND" });
  });

  /* 3.5.2: "communicating with the vendor to resolve it, then replying to the customer — requiring only a final confirmation from the admin". */
  it("takes the seller's answer on what a rule could not decide, and NetLet confirms it", async () => {
    const order = await delivered();
    const { id } = await ask("shopper", { reference: order.reference, orderItemId: order.sofa.id, kind: "refund", reason: "other", note: "Too big" });
    await expect(as("manager").returns.decide({ requestId: id, approve: false })).rejects.toMatchObject({ message: "returns.needsReason" });
    await as("manager").returns.decide({ requestId: id, approve: false, reason: "Used and marked" });
    let [row] = await db.select().from(returnRequests).where(eq(returnRequests.id, id));
    expect(row).toMatchObject({ status: "review", decidedBy: "seller", declineReason: "Used and marked", vendorResponse: "Used and marked", confirmedAt: null });
    /* The seller has answered; it is NetLet's now, and the shopper has not been told. */
    expect(await as("manager").returns.waiting()).toBe(0);
    expect(await as("admin").returns.waiting()).toBe(1);
    await expect(as("manager").returns.decide({ requestId: id, approve: true })).rejects.toMatchObject({ message: "returns.moved" });
    const detail = await as("shopper").orders.get({ reference: order.reference });
    expect(detail.returns[0]).toMatchObject({ status: "review" });

    /* Confirming keeps the seller's words for the shopper. */
    await as("admin").returns.decide({ requestId: id, approve: false });
    [row] = await db.select().from(returnRequests).where(eq(returnRequests.id, id));
    expect(row).toMatchObject({ status: "declined", decidedBy: "seller", declineReason: "Used and marked", confirmedBy: people.admin.id });
    const trail = await db.select().from(auditLog).where(eq(auditLog.subjectId, id)).orderBy(auditLog.id);
    expect(trail.map(entry => entry.action)).toEqual(["return.decide", "return.confirm"]);
    expect(trail[0]).toMatchObject({ before: { status: "requested" }, after: { status: "review", proposes: "decline", reason: "Used and marked" } });
  });

  it("lets NetLet overrule the seller, and lets a seller dispute what a rule approved", async () => {
    const order = await delivered();
    const other = await ask("shopper", { reference: order.reference, orderItemId: order.sofa.id, kind: "refund", reason: "other", note: "Smells odd" });
    await as("manager").returns.decide({ requestId: other.id, approve: false, reason: "Nothing wrong" });
    await as("admin").returns.decide({ requestId: other.id, approve: true });
    const [overruled] = await db.select().from(returnRequests).where(eq(returnRequests.id, other.id));
    expect(overruled).toMatchObject({ status: "approved", decidedBy: "admin", declineReason: null });

    const damaged = await ask("shopper", { reference: order.reference, orderItemId: order.mug.id, kind: "refund", reason: "damaged" });
    /* The mug is the rival's: the rival disputes it. */
    await expect(as("rival").returns.decide({ requestId: damaged.id, approve: false })).rejects.toMatchObject({ message: "returns.needsReason" });
    await as("rival").returns.decide({ requestId: damaged.id, approve: false, reason: "Photo shows it whole" });
    const [disputed] = await db.select().from(returnRequests).where(eq(returnRequests.id, damaged.id));
    expect(disputed).toMatchObject({ status: "review", vendorResponse: "Photo shows it whole" });
    /* The shopper may still withdraw while NetLet looks. */
    await as("shopper").orders.cancelReturn({ requestId: damaged.id });
  });

  it("has a model read an 'other' note, never one with contact details, and keeps only a suggestion", async () => {
    model.on = true;
    model.asked = [];
    model.answer = JSON.stringify({ summary: "Says the sofa wobbles on one leg.", suggestion: "approve" });
    try {
      const order = await delivered();
      const read = await ask("shopper", { reference: order.reference, orderItemId: order.sofa.id, kind: "refund", reason: "other", note: "It wobbles" });
      expect(read.status).toBe("requested");
      expect(model.asked).toEqual([expect.objectContaining({ task: "returnRead" })]);
      expect(model.asked[0].prompt).not.toContain(people.shopper.email);
      const [row] = await db.select().from(returnRequests).where(eq(returnRequests.id, read.id));
      expect(row).toMatchObject({ aiSummary: "Says the sofa wobbles on one leg.", aiSuggestion: "approve", status: "requested" });
      const desk = await as("manager").returns.list();
      expect(desk.find((entry: { id: number }) => entry.id === read.id)).toMatchObject({ aiSuggestion: "approve" });

      model.asked = [];
      const withPhone = await ask("shopper", { reference: order.reference, orderItemId: order.mug.id, kind: "refund", reason: "other", note: "Call me on 99887766" });
      expect(model.asked).toEqual([]);
      expect(await as("rival").returns.read({ requestId: withPhone.id })).toBeNull();
      /* A rule's reason is never read. */
      await ask("shopper", { reference: order.reference, orderItemId: order.tomatoes.id, kind: "refund", reason: "damaged" });
      expect(model.asked).toEqual([]);
    } finally {
      model.on = false;
      model.answer = null;
    }
  });

  it("does not dispute what NetLet already confirmed", async () => {
    const order = await delivered();
    const other = await ask("shopper", { reference: order.reference, orderItemId: order.sofa.id, kind: "refund", reason: "other", note: "Wobbles" });
    await as("manager").returns.decide({ requestId: other.id, approve: true });
    await as("admin").returns.decide({ requestId: other.id, approve: true });
    await expect(as("manager").returns.decide({ requestId: other.id, approve: false, reason: "Changed my mind" })).rejects.toMatchObject({ message: "returns.moved" });
  });

  /* 3.6.3 names manual returns among what the trail must hold. */
  it("puts a person's hand on a return on the audit trail, and not a rule's", async () => {
    await db.delete(auditLog);
    const order = await delivered();
    /* Damaged decides itself: the rule's, not a person's, so not on the trail. */
    const automatic = await ask("shopper", { reference: order.reference, orderItemId: order.sofa.id, kind: "refund", reason: "damaged" });
    expect(await db.select().from(auditLog)).toEqual([]);
    await as("manager").returns.collect({ requestId: automatic.id });
    await as("manager").returns.receive({ requestId: automatic.id, restock: false });
    await as("manager").returns.refundPaid({ requestId: automatic.id });

    const trail = await db.select().from(auditLog).orderBy(auditLog.id);
    expect(trail.map(row => row.action)).toEqual(["return.receive", "return.refundPaid"]);
    expect(trail[0]).toMatchObject({
      subjectType: "return",
      subjectId: automatic.id,
      subjectLabel: order.reference,
      actorRole: "manager",
      vendorId: ids.acme,
      after: { status: "refunded", restocked: false, refundAmount: "240.000" },
    });
  });
});

/* On the owner's word: money back only for what was paid in money. */
describe("what goes back", () => {
  const back = async (id: number) => {
    await as("manager").returns.collect({ requestId: id });
    const [desk] = (await as("manager").returns.list({ open: true })).filter((row: { id: number }) => row.id === id);
    const reply = await as("manager").returns.receive({ requestId: id, restock: false });
    return { desk, reply };
  };
  const card = async () => {
    const [row] = await db.insert(giftCards).values({ code: `GC${Math.random().toString(36).slice(2, 10).toUpperCase()}`, initialBalance: "100.000", remaining: "100.000" }).returning();
    return row;
  };
  const left = async (id: number) => (await db.select().from(giftCards).where(eq(giftCards.id, id)))[0].remaining;

  it("is the item's price less its part of the order's code", async () => {
    await db.insert(discountCodes).values({ code: "TENOFF", kind: "percent", value: "10.000" }).onConflictDoNothing();
    const order = await delivered({ voucherCode: "TENOFF" });
    const { id } = await ask("shopper", { reference: order.reference, orderItemId: order.sofa.id, kind: "refund", reason: "damaged" });
    const { desk, reply } = await back(id);
    expect(desk.willRefund).toEqual({ cash: "216.000", stored: "0.000" });
    expect(reply).toMatchObject({ refundAmount: "216.000", storedBack: "0.000" });
    const [note] = await db.select().from(invoices).where(eq(invoices.returnRequestId, id));
    expect(note.total).toBe("216.000");
    expect(note.document).toMatchObject({ goods: "240.000", discount: "24.000" });
  });

  it("puts a gift card's part back on the card, and never twice over two returns", async () => {
    const gift = await card();
    /* 245.200 of goods, 100 of it off the card. */
    const order = await delivered({ giftCardCode: gift.code });
    expect(await left(gift.id)).toBe("0.000");
    const sofa = await ask("shopper", { reference: order.reference, orderItemId: order.sofa.id, kind: "refund", reason: "damaged" });
    const first = (await back(sofa.id)).reply;
    expect(first).toMatchObject({ refundAmount: "142.121", storedBack: "97.879" });
    expect(await left(gift.id)).toBe("97.879");
    const lists = [await as("shopper").orders.get({ reference: order.reference }).then((detail: any) => detail.returns), await as("shopper").orders.myReturns(), await as("manager").returns.list()];
    for (const rows of lists) expect(rows.find((row: { id: number }) => row.id === sofa.id)).toMatchObject({ refundAmount: "142.121", storedBack: "97.879" });

    const mug = await ask("shopper", { reference: order.reference, orderItemId: order.mug.id, kind: "refund", reason: "damaged" });
    await db.update(returnRequests).set({ status: "collected", collectedAt: new Date() }).where(eq(returnRequests.id, mug.id));
    const second = await as("rival").returns.receive({ requestId: mug.id, restock: false });
    expect(Number(second.refundAmount) + Number(second.storedBack)).toBeCloseTo(4, 6);
    const tomatoes = await ask("shopper", { reference: order.reference, orderItemId: order.tomatoes.id, kind: "refund", reason: "damaged" });
    await back(tomatoes.id);
    /* Everything came back, so the card holds what it held and the rest is the money that was paid. */
    expect(await left(gift.id)).toBe("100.000");
    const refunds = await db.select().from(returnRequests).where(eq(returnRequests.orderId, order.orderId));
    expect(refunds.reduce((sum: number, row: { refundAmount: string }) => sum + Number(row.refundAmount), 0).toFixed(3)).toBe("145.200");
  });

  it("gives points back as points, owes no money for them, and says so once", async () => {
    await db.insert(pointEntries).values({ userId: people.shopper.id, points: 300_000, reason: "admin_adjustment" });
    const order = await delivered({ usePoints: true });
    await db.delete(notifications);
    const { id } = await ask("shopper", { reference: order.reference, orderItemId: order.sofa.id, kind: "refund", reason: "damaged" });
    expect((await back(id)).reply).toMatchObject({ refundAmount: "0.000", storedBack: "240.000" });
    const [entry] = await db.select().from(pointEntries).where(eq(pointEntries.reason, "item_returned"));
    expect(entry).toMatchObject({ points: 240_000, orderId: order.orderId, orderItemId: order.sofa.id });
    /* No money is owed, so nobody is asked to hand any back. */
    const [row] = await as("manager").returns.list();
    expect(row.refundPaidAt).not.toBeNull();
    expect(row.actions).toEqual([]);
    const told = await db.select().from(notifications).where(eq(notifications.kind, "refund_done"));
    expect(told).toHaveLength(1);
    expect(told[0].params).toMatchObject({ amount: "240.000" });
    await db.delete(pointEntries);
  });

  it("finds the split again for a credit note written later", async () => {
    const gift = await card();
    const order = await delivered({ giftCardCode: gift.code });
    const { id } = await ask("shopper", { reference: order.reference, orderItemId: order.sofa.id, kind: "refund", reason: "damaged" });
    await back(id);
    const written = (await db.select().from(invoices).where(eq(invoices.returnRequestId, id)))[0].document.paidWith;
    await db.delete(invoices).where(eq(invoices.returnRequestId, id));
    await as("shopper").orders.get({ reference: order.reference });
    await (await import("./invoices.js")).ensureDocuments(order.orderId);
    expect((await db.select().from(invoices).where(eq(invoices.returnRequestId, id)))[0].document.paidWith).toEqual(written);
  });
});

describe("receiving", () => {
  async function collectedRefund() {
    const order = await delivered();
    const { id } = await ask("shopper", { reference: order.reference, orderItemId: order.sofa.id, kind: "refund", reason: "damaged" });
    await as("manager").returns.collect({ requestId: id });
    return { ...order, id };
  }

  it("refunds the line's frozen total, marks it returned, and restocks only when asked", async () => {
    const order = await collectedRefund();
    await db.update(productVariants).set({ price: "999.000" }).where(eq(productVariants.id, ids.sofaVariant));
    const before = (await db.select().from(productVariants).where(eq(productVariants.id, ids.sofaVariant)))[0].stock;

    const reply = await as("manager").returns.receive({ requestId: order.id, restock: true });
    expect(reply).toEqual({ outcome: "refunded", refundAmount: "240.000", storedBack: "0.000", replacementReference: null });

    const [line] = await db.select().from(orderItems).where(eq(orderItems.id, order.sofa.id));
    expect(line.fulfilment).toBe("returned");
    const after = (await db.select().from(productVariants).where(eq(productVariants.id, ids.sofaVariant)))[0].stock;
    expect(after).toBe(before + 1);
    await db.update(productVariants).set({ price: "240.000" }).where(eq(productVariants.id, ids.sofaVariant));
  });

  /* Moved back to "shipped" while the return was open, the line stayed a sale
     beside a refunded request, and finance counted the money twice. */
  it("marks the line returned even if it was moved off delivered meanwhile", async () => {
    const order = await collectedRefund();
    await db.update(orderItems).set({ fulfilment: "shipped", deliveredAt: null }).where(eq(orderItems.id, order.sofa.id));
    await as("manager").returns.receive({ requestId: order.id, restock: false });
    const [line] = await db.select().from(orderItems).where(eq(orderItems.id, order.sofa.id));
    expect(line.fulfilment).toBe("returned");
  });

  /* Two presses cannot refund one line twice. */
  it("refunds once when received twice at once", async () => {
    const order = await collectedRefund();
    const results = await Promise.allSettled([
      as("manager").returns.receive({ requestId: order.id, restock: true }),
      as("admin").returns.receive({ requestId: order.id, restock: true }),
    ]);
    expect(results.filter(r => r.status === "fulfilled")).toHaveLength(1);
    const stock = (await db.select().from(productVariants).where(eq(productVariants.id, ids.sofaVariant)))[0].stock;
    expect(stock).toBe(10); // took one at sale, restocked one once
  });

  it("records the cash handed back, once", async () => {
    const order = await collectedRefund();
    await as("manager").returns.receive({ requestId: order.id, restock: false });
    expect(await as("manager").returns.waiting()).toBe(1);
    /* The tab and the tile count the same work: cash still owed is to do. */
    expect((await as("manager").returns.list({ open: true })).map((row: { id: number }) => row.id)).toEqual([order.id]);
    await as("manager").returns.refundPaid({ requestId: order.id });
    expect(await as("manager").returns.list({ open: true })).toEqual([]);
    await expect(as("manager").returns.refundPaid({ requestId: order.id })).rejects.toMatchObject({ message: "returns.moved" });
    expect(await as("manager").returns.waiting()).toBe(0);
  });

  it("refunds the whole order once every line has come back", async () => {
    const order = await delivered();
    for (const line of [order.sofa, order.tomatoes]) {
      const { id } = await ask("shopper", { reference: order.reference, orderItemId: line.id, kind: "refund", reason: "damaged" });
      await as("manager").returns.collect({ requestId: id });
      await as("manager").returns.receive({ requestId: id, restock: false });
    }
    expect((await db.select().from(orders).where(eq(orders.id, order.orderId)))[0].status).toBe("paid");
    const { id } = await ask("shopper", { reference: order.reference, orderItemId: order.mug.id, kind: "refund", reason: "damaged" });
    await as("rival").returns.collect({ requestId: id });
    await as("rival").returns.receive({ requestId: id, restock: false });
    expect((await db.select().from(orders).where(eq(orders.id, order.orderId)))[0].status).toBe("refunded");
  });

  it("sends an exchange as a new, zero-priced, paid order through normal dispatch", async () => {
    const order = await delivered();
    const { id } = await ask("shopper", { reference: order.reference, orderItemId: order.sofa.id, kind: "exchange", reason: "defective" });
    await as("manager").returns.collect({ requestId: id });
    const reply = await as("manager").returns.receive({ requestId: id, restock: false });
    expect(reply.outcome).toBe("exchanged");

    const [replacement] = await db.select().from(orders).where(eq(orders.reference, reply.replacementReference));
    expect(replacement).toMatchObject({ status: "paid", grandTotal: "0.000", userId: people.shopper.id });
    const [line] = await db.select().from(orderItems).where(eq(orderItems.orderId, replacement.id));
    expect(line).toMatchObject({ productTitle: "sofa", lineTotal: "0.000", vendorNet: "0.000", fulfilment: "pending", vendorId: ids.acme });
    /* The original stays sold: the shopper keeps what they paid for, swapped. */
    expect((await db.select().from(orderItems).where(eq(orderItems.id, order.sofa.id)))[0].fulfilment).toBe("delivered");
    expect((await as("shopper").orders.list()).rows.map((row: { reference: string }) => row.reference)).toContain(reply.replacementReference);

    /* The original is still "delivered" and inside its window; it has had its return. */
    await expect(ask("shopper", { reference: order.reference, orderItemId: order.sofa.id, kind: "refund", reason: "changedMind" }))
      .rejects.toMatchObject({ message: "returns.alreadyHandled" });
  });

  it("receives an item whole or not at all, so a failure half-way can be tried again", async () => {
    const order = await delivered();
    const { id } = await ask("shopper", { reference: order.reference, orderItemId: order.sofa.id, kind: "exchange", reason: "defective" });
    await as("manager").returns.collect({ requestId: id });
    const shelf = async () => (await db.select().from(productVariants).where(eq(productVariants.id, ids.sofaVariant)))[0].stock;
    const [stock, placed] = [await shelf(), (await db.select().from(orders)).length];
    await db.execute(sql`create function no_lines() returns trigger as $$ begin raise exception 'the database went away'; end $$ language plpgsql`);
    await db.execute(sql`create trigger no_lines before insert on order_items for each row execute function no_lines()`);
    try {
      await expect(as("manager").returns.receive({ requestId: id, restock: true })).rejects.toThrow();
    } finally {
      await db.execute(sql`drop trigger no_lines on order_items`);
      await db.execute(sql`drop function no_lines()`);
    }
    expect((await db.select().from(returnRequests).where(eq(returnRequests.id, id)))[0]).toMatchObject({ status: "collected", receivedAt: null });
    expect(await shelf()).toBe(stock);
    expect(await db.select().from(orders)).toHaveLength(placed);
    expect((await as("manager").returns.receive({ requestId: id, restock: true })).outcome).toBe("exchanged");
  });

  it("refunds an exchange when there is nothing on the shelf to send", async () => {
    const order = await delivered();
    const { id } = await ask("shopper", { reference: order.reference, orderItemId: order.sofa.id, kind: "exchange", reason: "defective" });
    await as("manager").returns.collect({ requestId: id });
    await db.update(productVariants).set({ stock: 0 }).where(eq(productVariants.id, ids.sofaVariant));
    const reply = await as("manager").returns.receive({ requestId: id, restock: false });
    expect(reply).toMatchObject({ outcome: "refunded", refundAmount: "240.000" });
    const [row] = await db.select().from(returnRequests).where(eq(returnRequests.id, id));
    expect(row.declineReason).toBe("returns.exchangeOutOfStock");
  });
});

describe("what size returns teach the size guide", () => {
  it("counts too small and too large for the product, and nothing about who", async () => {
    const first = await delivered();
    const second = await delivered();
    await ask("shopper", { reference: first.reference, orderItemId: first.sofa.id, kind: "exchange", reason: "tooSmall" });
    await ask("shopper", { reference: second.reference, orderItemId: second.sofa.id, kind: "refund", reason: "tooLarge" });
    const withdrawn = await delivered();
    const asked = await ask("shopper", { reference: withdrawn.reference, orderItemId: withdrawn.sofa.id, kind: "refund", reason: "tooSmall" });
    await as("shopper").orders.cancelReturn({ requestId: asked.id });

    const anybody = appRouter.createCaller(contextFor(null));
    const productId = String(first.sofa.productId);
    expect(await anybody.returns.fit({ productId })).toEqual({ tooSmall: 1, tooLarge: 1 });
    /* A size return is a change of mind with a reason: approved at once. */
    expect(asked.status).toBe("approved");
    expect(await anybody.returns.fit({ productId: "demo-product-1" })).toEqual({ tooSmall: 0, tooLarge: 0 });
  });
});


/* 3.1.20: a size "based on their past purchases". */
describe("past sizes for the size guide", () => {
  it("hands the shopper their own kept and size-returned lines in the department, and nobody else's", async () => {
    const order = await delivered();
    await db.update(orderItems).set({ variantTitle: "M" }).where(eq(orderItems.id, order.tomatoes.id));
    const [{ productId }] = await db.select({ productId: productVariants.productId }).from(productVariants).where(eq(productVariants.id, ids.tomatoVariant));

    /* Only the grocery line: the sofa and the mug are in no department, so they say nothing here. */
    expect(await as("shopper").returns.mySizes({ productId: String(productId) })).toMatchObject([{ variantTitle: "M", outcome: "kept" }]);

    /* Sent back too small — declined on a perishable, but the shopper still found it too small. */
    await ask("shopper", { reference: order.reference, orderItemId: order.tomatoes.id, kind: "refund", reason: "tooSmall" });
    expect(await as("shopper").returns.mySizes({ productId: String(productId) })).toMatchObject([{ variantTitle: "M", outcome: "tooSmall" }]);

    expect(await as("stranger").returns.mySizes({ productId: String(productId) })).toEqual([]);
    expect(await as("shopper").returns.mySizes({ productId: "demo-product-1" })).toEqual([]);
  });
});
