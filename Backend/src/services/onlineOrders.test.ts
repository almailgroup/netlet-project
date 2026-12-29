/**
 * An order paid online, from Confirm to the money and back (0099), against a
 * real Postgres and a gateway that answers as Tahseel will: nobody but its
 * shopper sees an unpaid order, only the gateway's own answer pays it, at the
 * exact figure and once; fifteen minutes and it is let go with everything
 * handed back; money that comes late goes straight back; a cancelled item is
 * refunded by itself and a returned one on NetLet's press.
 */
import { PGlite } from "@electric-sql/pglite";
import { drizzle } from "drizzle-orm/pglite";
import { eq } from "drizzle-orm";
import { readFileSync, readdirSync } from "node:fs";
import path from "node:path";
import { afterAll, beforeAll, beforeEach, describe, expect, it, vi } from "vitest";
import {
  auditLog,
  cartItems,
  carts,
  featureSwitches,
  invoices,
  notifications,
  orderItems,
  orderPayments,
  orders,
  paymentEvents,
  paymentRefunds,
  pointEntries,
  productVariants,
  products,
  returnRequests,
  users,
  vendorMembers,
  vendorPaymentMethods,
  vendors,
} from "../../database/schema.js";
import type { GatewayConfirmation } from "../../../Shared/commerce/paymentSettlement.js";
import type { Actor } from "../../../Shared/inventory/permissions.js";
import type { GatewayRefund, GatewayRefundAnswer, GatewayStart, PaymentGateway } from "../core/paymentGateways.js";

let client: PGlite;
let db: ReturnType<typeof drizzle>;
let shop: typeof import("./orders.js");
let online: typeof import("./onlineOrders.js");
let refunds: typeof import("./paymentRefunds.js");
let gateways: typeof import("../core/paymentGateways.js");
let returns: typeof import("./returns.js");
let invoicing: typeof import("./invoices.js");
let status: typeof import("./paymentStatus.js");
let desk: typeof import("./paymentDesk.js");
let offer: typeof import("./onlineOffer.js");

const ids = { admin: 0, shopper: 0, stranger: 0, owner: 0, acme: 0, lamp: 0, mug: 0 };
const admin = (): Actor => ({ kind: "admin", userId: ids.admin });
const store = (): Actor => ({ kind: "vendor", userId: ids.owner, vendorId: ids.acme, role: "owner" });
const minutes = (count: number) => new Date(Date.now() + count * 60_000);

/** A gateway whose books the test writes. */
class StandIn implements PaymentGateway {
  readonly provider = "tahseel" as const;
  readonly test = false;
  readonly methods = ["knet", "card", "apple_pay"] as const;
  books = new Map<string, GatewayConfirmation>();
  started: GatewayStart[] = [];
  refunded: GatewayRefund[] = [];
  refundAnswer: GatewayRefundAnswer | "silent" = { state: "done", providerRef: "rf_1" };
  down = false;
  async start(input: GatewayStart) {
    if (this.down) return null;
    this.started.push(input);
    const providerRef = `tp_${input.paymentId}`;
    this.books.set(providerRef, { provider: "tahseel", providerRef, orderReference: input.orderReference, amount: input.amount, currency: "KWD", status: "pending" } as GatewayConfirmation);
    return { providerRef, url: `https://pay.example.test/${providerRef}` };
  }
  async read(providerRef: string) { return this.down ? null : this.books.get(providerRef) ?? null; }
  async refund(input: GatewayRefund) {
    this.refunded.push(input);
    if (this.refundAnswer === "silent") throw new Error("no answer");
    return this.refundAnswer;
  }
  /** What the bank decided. */
  say(paymentId: number, change: Partial<GatewayConfirmation>) {
    const ref = `tp_${paymentId}`;
    this.books.set(ref, { ...this.books.get(ref)!, ...change } as GatewayConfirmation);
  }
}
let gateway: StandIn;

beforeAll(async () => {
  process.env.JWT_SECRET ??= "a-test-secret-that-is-long-enough-for-hmac";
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
  shop = await import("./orders.js");
  online = await import("./onlineOrders.js");
  refunds = await import("./paymentRefunds.js");
  gateways = await import("../core/paymentGateways.js");
  returns = await import("./returns.js");
  invoicing = await import("./invoices.js");
  status = await import("./paymentStatus.js");
  desk = await import("./paymentDesk.js");
  offer = await import("./onlineOffer.js");

  const [a] = await db.insert(users).values({ email: "admin@netlet.test", role: "admin" }).returning();
  const [s] = await db.insert(users).values({ email: "shopper@example.test" }).returning();
  const [x] = await db.insert(users).values({ email: "stranger@example.test" }).returning();
  const [o] = await db.insert(users).values({ email: "owner@acme.test" }).returning();
  const [acme] = await db.insert(vendors).values({ slug: "acme", name: "Acme", status: "approved", deliveryFlat: "2.000" }).returning();
  await db.insert(vendorMembers).values({ vendorId: acme!.id, userId: o!.id, role: "owner" });
  const [lamp] = await db.insert(products).values({ vendorId: acme!.id, handle: "lamp", title: "Desk Lamp", status: "published" }).returning();
  const [lampVariant] = await db.insert(productVariants).values({ productId: lamp!.id, title: "Default", price: "12.000", stock: 5 }).returning();
  const [mug] = await db.insert(products).values({ vendorId: acme!.id, handle: "mug", title: "Mug", status: "published" }).returning();
  const [mugVariant] = await db.insert(productVariants).values({ productId: mug!.id, title: "Default", price: "4.000", stock: 5 }).returning();
  Object.assign(ids, { admin: a!.id, shopper: s!.id, stranger: x!.id, owner: o!.id, acme: acme!.id, lamp: lampVariant!.id, mug: mugVariant!.id });
}, 60_000);

beforeEach(async () => {
  gateway = new StandIn();
  gateways.connectGateway(gateway);
  for (const table of [paymentEvents, paymentRefunds, returnRequests, invoices, orderPayments, orderItems, orders, cartItems, carts, notifications, auditLog, featureSwitches, vendorPaymentMethods]) await db.delete(table);
  await db.update(productVariants).set({ stock: 5 });
});
afterAll(() => gateways.connectGateway(null));

async function place(lines: [number, number][] = [[ids.lamp, 1]], method = "knet", more: Record<string, unknown> = {}) {
  const [cart] = await db.insert(carts).values({ id: `cart-${Math.random().toString(36).slice(2)}`, userId: ids.shopper }).returning();
  for (const [variantId, quantity] of lines) await db.insert(cartItems).values({ cartId: cart!.id, variantId, quantity });
  const placed = await shop.placeOrder(cart!.id, {
    email: "shopper@example.test", contactName: "A Shopper", contactPhone: "+96550000000", deliveryZoneId: "hawalli",
    addressLine: "Block 4, Street 12, House 7", paymentMethod: method, awaitsPayment: true, userId: ids.shopper, ...more,
  } as never);
  return placed.order;
}
const pay = (reference: string, expectOwed = "14.000", now?: Date) =>
  online.startPayment(ids.shopper, { reference, method: "knet", expectOwed, locale: "en", origin: "https://netlet.net" }, now);
async function paid(lines?: [number, number][], owed?: string) {
  const order = await place(lines);
  const started = await pay(order.reference, owed);
  gateway.say(started.paymentId, { status: "paid" });
  expect((await online.onlineOrderFor(ids.shopper, order.reference, true))?.stage).toBe("paid");
  return { order, paymentId: started.paymentId };
}
const orderRow = async (id: number) => (await db.select().from(orders).where(eq(orders.id, id)))[0]!;
const lineRows = async (id: number) => db.select().from(orderItems).where(eq(orderItems.orderId, id)).orderBy(orderItems.id);
const stock = async (id: number) => (await db.select().from(productVariants).where(eq(productVariants.id, id)))[0]!.stock;
const paymentRow = async (id: number) => (await db.select().from(orderPayments).where(eq(orderPayments.id, id)))[0]!;
const told = async (userId: number) => (await db.select().from(notifications).where(eq(notifications.userId, userId))).map(row => row.kind).sort();

describe("an order nobody has paid for yet", () => {
  it("holds the goods and is seen by nobody but its shopper's payment page", async () => {
    const order = await place();
    expect(order.status).toBe("awaiting_payment");
    expect(await stock(ids.lamp)).toBe(4);
    expect((await shop.listOrdersForUser(ids.shopper)).total).toBe(0);
    expect(await shop.getOrderForUser(ids.shopper, order.reference)).toBeNull();
    expect((await shop.listOrdersFor(store())).total).toBe(0);
    expect((await shop.listOrdersFor(admin())).total).toBe(0);
    expect(await shop.getOrderFor(store(), order.id)).toBeNull();
    /* Nobody was told of an order that is not one yet. */
    expect(await told(ids.shopper)).toEqual([]);
    expect(await told(ids.owner)).toEqual([]);
    expect(await shop.recordCashCollected(admin(), order.id)).toBe(false);

    expect(await online.onlineOrderFor(ids.shopper, order.reference)).toMatchObject({ stage: "waiting", amount: "14.000", method: "knet", lastFailed: false });
    expect(await online.onlineOrderFor(ids.stranger, order.reference)).toBeNull();
    expect(await online.awaitingPayments(ids.shopper)).toMatchObject([{ reference: order.reference, amount: "14.000" }]);
    expect(await online.awaitingPayments(ids.stranger)).toEqual([]);
  });

  it("is refused where a store does not take that way to pay, and takes no stock", async () => {
    await db.insert(vendorPaymentMethods).values({ vendorId: ids.acme, onlineMethods: ["card"] });
    await expect(place()).rejects.toMatchObject({ reason: "order.paymentUnavailable" });
    expect(await stock(ids.lamp)).toBe(5);
  });
});

describe("the payment", () => {
  it("is started at the figure the page showed, and sent back to NetLet's own address", async () => {
    const order = await place();
    await expect(pay(order.reference, "13.000")).rejects.toMatchObject({ reason: "orders.payMoved" });
    await expect(online.startPayment(ids.stranger, { reference: order.reference, method: "knet", expectOwed: "14.000", locale: "en", origin: "https://netlet.net" })).rejects.toMatchObject({ reason: "orders.payNotFound" });
    const started = await pay(order.reference);
    expect(started.url).toBe(`https://pay.example.test/tp_${started.paymentId}`);
    expect(gateway.started).toHaveLength(1);
    expect(gateway.started[0]).toMatchObject({
      amount: "14.000", orderReference: order.reference,
      returnUrl: `https://netlet.net/api/payments/return/${order.reference}`,
      noticeUrl: "https://netlet.net/api/payments/notice/tahseel",
    });
    expect((await online.onlineOrderFor(ids.shopper, order.reference))?.stage).toBe("checking");
  });

  it("places the order once the gateway says it is paid, and tells the shopper and the store once", async () => {
    const { order, paymentId } = await paid();
    expect(await orderRow(order.id)).toMatchObject({ status: "paid", paymentMethod: "knet" });
    expect((await shop.listOrdersFor(store())).total).toBe(1);
    expect((await shop.listOrdersForUser(ids.shopper)).total).toBe(1);
    expect(await told(ids.shopper)).toEqual(["order_placed"]);
    /* The gateway's own notice after the shopper is back changes nothing. */
    expect(await online.hearNotice("tahseel", { eventKey: "ev_1", providerRef: `tp_${paymentId}` })).toBe("paid");
    expect(await online.hearNotice("tahseel", { eventKey: "ev_1", providerRef: `tp_${paymentId}` })).toBe("paid");
    expect(await told(ids.shopper)).toEqual(["order_placed"]);
    expect((await db.select().from(paymentEvents)).filter(row => row.kind === "notice")).toHaveLength(1);
    await expect(pay(order.reference)).rejects.toMatchObject({ reason: "orders.payAlready" });
  });

  it("settles by the notice alone, for a shopper who closed the page", async () => {
    const order = await place();
    const started = await pay(order.reference);
    gateway.say(started.paymentId, { status: "paid" });
    expect(await online.hearNotice("tahseel", { eventKey: "ev_9", providerRef: `tp_${started.paymentId}` })).toBe("paid");
    expect((await orderRow(order.id)).status).toBe("paid");
    expect(await online.hearNotice("tahseel", { eventKey: "ev_x", providerRef: "somebody-elses" })).toBe("unknown");
  });

  it("two answers at once pay once", async () => {
    const order = await place();
    const started = await pay(order.reference);
    gateway.say(started.paymentId, { status: "paid" });
    await Promise.all([
      online.onlineOrderFor(ids.shopper, order.reference, true),
      online.hearNotice("tahseel", { eventKey: "ev_2", providerRef: `tp_${started.paymentId}` }),
    ]);
    expect((await db.select().from(orderPayments)).filter(row => row.status === "paid")).toHaveLength(1);
    expect(await told(ids.shopper)).toEqual(["order_placed"]);
    expect(gateway.refunded).toEqual([]);
  });

  it.each([
    ["a smaller figure", { amount: "1.000" }],
    ["another order", { orderReference: "NL-20260101-AAAAA" }],
    ["another currency", { currency: "USD" }],
  ])("refuses a payment for %s, and tells NetLet", async (_what, wrong) => {
    const order = await place();
    const started = await pay(order.reference);
    gateway.say(started.paymentId, { status: "paid", ...wrong });
    expect((await online.onlineOrderFor(ids.shopper, order.reference, true))?.stage).toBe("checking");
    expect((await orderRow(order.id)).status).toBe("awaiting_payment");
    expect(await told(ids.admin)).toEqual(["staff_payment_problem"]);
    expect((await desk.onlinePaymentsDesk(admin())).problems).toHaveLength(1);
  });

  it("can be tried again after a refusal, on the same clock", async () => {
    const order = await place();
    const first = await pay(order.reference);
    gateway.say(first.paymentId, { status: "failed" });
    expect(await online.onlineOrderFor(ids.shopper, order.reference, true)).toMatchObject({ stage: "waiting", lastFailed: true });
    const second = await pay(order.reference);
    gateway.say(second.paymentId, { status: "paid" });
    expect((await online.onlineOrderFor(ids.shopper, order.reference, true))?.stage).toBe("paid");
    expect((await paymentRow(first.paymentId)).status).toBe("failed");
  });

  it("takes the first try's money when it turns out to be the one that went through", async () => {
    const order = await place();
    const first = await pay(order.reference);
    const second = await pay(order.reference);
    expect((await paymentRow(first.paymentId)).status).toBe("failed");
    gateway.say(first.paymentId, { status: "paid" });
    expect(await online.hearNotice("tahseel", { eventKey: "ev_3", providerRef: `tp_${first.paymentId}` })).toBe("paid");
    expect((await orderRow(order.id)).status).toBe("paid");
    /* And if the second goes through as well, that one is given back. */
    gateway.say(second.paymentId, { status: "paid" });
    expect(await online.hearNotice("tahseel", { eventKey: "ev_4", providerRef: `tp_${second.paymentId}` })).toBe("late");
    expect(gateway.refunded).toMatchObject([{ providerRef: `tp_${second.paymentId}`, amount: "14.000" }]);
    expect((await orderRow(order.id)).status).toBe("paid");
  });

  it("says so when the gateway does not answer, and leaves the order to be paid", async () => {
    const order = await place();
    gateway.down = true;
    await expect(pay(order.reference)).rejects.toMatchObject({ reason: "orders.payNoAnswer" });
    expect((await online.onlineOrderFor(ids.shopper, order.reference))?.stage).toBe("waiting");
  });

  it("moves a cash order to paid online, at what the door would collect", async () => {
    const order = await place([[ids.lamp, 1]], "cod", { awaitsPayment: false });
    const started = await pay(order.reference);
    gateway.say(started.paymentId, { status: "paid" });
    await online.onlineOrderFor(ids.shopper, order.reference, true);
    expect(await orderRow(order.id)).toMatchObject({ status: "paid", paymentMethod: "knet" });
    /* It was already placed: nobody is told of a new order twice. */
    expect((await told(ids.shopper)).filter(kind => kind === "order_placed")).toHaveLength(1);
  });

  it("leaves a cash order as cash when its shopper did not finish paying online", async () => {
    const order = await place([[ids.lamp, 1]], "cod", { awaitsPayment: false });
    expect((await online.onlineOrderFor(ids.shopper, order.reference))?.stage).toBe("cash");
    const started = await pay(order.reference);
    expect((await online.onlineOrderFor(ids.shopper, order.reference))?.stage).toBe("checking");
    gateway.say(started.paymentId, { status: "failed" });
    /* It read as paid once: an order that is not waiting was taken for one that had been. */
    expect(await online.onlineOrderFor(ids.shopper, order.reference, true)).toMatchObject({ stage: "cash", lastFailed: true });
    expect((await orderRow(order.id)).status).toBe("pending_payment");
  });
});

describe("a cash order being paid another way", () => {
  it("has no clock and nothing to cancel, and asks for what the driver would collect", async () => {
    const order = await place([[ids.lamp, 1], [ids.mug, 1]], "cod", { awaitsPayment: false });
    const mug = (await lineRows(order.id)).find(line => line.variantId === ids.mug)!;
    await shop.setLineFulfilment(store(), mug.id, "cancelled");
    const started = await pay(order.reference, "14.000");
    /* It read "held for 1 more minute" on an order placed yesterday, offered to
       cancel it, and asked for the mug's price too — a figure Pay then refused. */
    expect(await online.onlineOrderFor(ids.shopper, order.reference)).toMatchObject({ stage: "checking", payBy: null, amount: "14.000" });
    gateway.say(started.paymentId, { status: "failed" });
    expect(await online.onlineOrderFor(ids.shopper, order.reference, true)).toMatchObject({ stage: "cash", payBy: null });
  });
});

describe("fifteen minutes", () => {
  it("lets the order go and puts the goods back, once", async () => {
    const order = await place([[ids.lamp, 2]]);
    expect(await stock(ids.lamp)).toBe(3);
    expect((await online.sweepUnpaid(minutes(14))).dropped).toBe(0);
    expect((await online.sweepUnpaid(minutes(16))).dropped).toBe(1);
    expect((await online.sweepUnpaid(minutes(17))).dropped).toBe(0);
    expect(await stock(ids.lamp)).toBe(5);
    expect((await online.onlineOrderFor(ids.shopper, order.reference))?.stage).toBe("dropped");
    expect(await online.awaitingPayments(ids.shopper, minutes(16))).toEqual([]);
    /* Never an order: no list says it was cancelled either. */
    expect((await shop.listOrdersForUser(ids.shopper)).total).toBe(0);
    expect((await shop.listOrdersFor(admin())).total).toBe(0);
    await expect(pay(order.reference, "26.000")).rejects.toMatchObject({ reason: "orders.payLapsed" });
  });

  it("refuses to start a payment after it, and lets it go then", async () => {
    const order = await place();
    await expect(pay(order.reference, "14.000", minutes(16))).rejects.toMatchObject({ reason: "orders.payLapsed" });
    expect(await stock(ids.lamp)).toBe(5);
  });

  it("asks the gateway first, and keeps an order that turns out to be paid", async () => {
    const order = await place();
    const started = await pay(order.reference);
    gateway.say(started.paymentId, { status: "paid" });
    expect((await online.sweepUnpaid(minutes(16))).dropped).toBe(0);
    expect((await orderRow(order.id)).status).toBe("paid");
    expect(await stock(ids.lamp)).toBe(4);
  });

  it("sends money that comes after it straight back, and tells NetLet", async () => {
    const order = await place();
    const started = await pay(order.reference);
    await online.sweepUnpaid(minutes(16));
    gateway.say(started.paymentId, { status: "paid" });
    expect(await online.hearNotice("tahseel", { eventKey: "ev_5", providerRef: `tp_${started.paymentId}` })).toBe("late");
    expect(await online.hearNotice("tahseel", { eventKey: "ev_6", providerRef: `tp_${started.paymentId}` })).toBe("late");
    expect(gateway.refunded).toHaveLength(1);
    expect((await orderRow(order.id)).status).toBe("awaiting_payment");
    expect(await stock(ids.lamp)).toBe(5);
    expect(await told(ids.admin)).toEqual(["staff_payment_problem"]);
  });

  it("finds money that came just after it when its shopper returns, with no notice sent", async () => {
    const order = await place();
    const started = await pay(order.reference);
    await online.sweepUnpaid(minutes(16));
    gateway.say(started.paymentId, { status: "paid" });
    expect((await online.onlineOrderFor(ids.shopper, order.reference, true, minutes(17)))?.stage).toBe("dropped");
    expect(gateway.refunded.map(refund => refund.amount)).toEqual(["14.000"]);
    /* Looking again does not send it twice. */
    await online.onlineOrderFor(ids.shopper, order.reference, true, minutes(18));
    expect(gateway.refunded).toHaveLength(1);
  });

  it("finds it on the scheduler's round when nobody returns and no notice comes", async () => {
    const order = await place();
    const started = await pay(order.reference);
    await online.sweepUnpaid(minutes(16));
    gateway.say(started.paymentId, { status: "paid" });
    expect((await online.sweepUnpaid(minutes(75), 200, true)).found).toBe(1);
    expect((await online.sweepUnpaid(minutes(135), 200, true)).found).toBe(0);
    expect(gateway.refunded).toHaveLength(1);
    expect((await orderRow(order.id)).status).toBe("awaiting_payment");
  });

  it("finds a cash order paid online by somebody who closed the page, before the driver asks for the money", async () => {
    const order = await place([[ids.lamp, 1]], "cod", { awaitsPayment: false });
    const started = await pay(order.reference);
    gateway.say(started.paymentId, { status: "paid" });
    expect((await online.sweepUnpaid(minutes(3))).found).toBe(1);
    expect((await orderRow(order.id)).status).toBe("paid");
  });

  it("the shopper can let it go sooner", async () => {
    const order = await place();
    await expect(online.cancelUnpaidOrder(ids.stranger, order.reference)).rejects.toMatchObject({ reason: "orders.payNotFound" });
    expect(await online.cancelUnpaidOrder(ids.shopper, order.reference)).toEqual({ dropped: true });
    expect(await stock(ids.lamp)).toBe(5);
    const { order: done } = await paid();
    await expect(online.cancelUnpaidOrder(ids.shopper, done.reference)).rejects.toMatchObject({ reason: "orders.payAlready" });
  });
});

describe("giving it back", () => {
  it("a whole order cancelled before a driver has it is refunded by itself, whole", async () => {
    const { order, paymentId } = await paid();
    await shop.cancelOrderForShopper(ids.shopper, order.reference);
    expect(gateway.refunded).toEqual([{ providerRef: `tp_${paymentId}`, refundKey: `cancel:${order.id}:1`, amount: "14.000" }]);
    expect((await paymentRow(paymentId)).status).toBe("refunded");
    expect(await stock(ids.lamp)).toBe(5);
    expect(await told(ids.shopper)).toContain("payment_refund_sent");
    expect((await db.select().from(auditLog)).map(row => row.action)).toContain("payment.refund");
  });

  it("a store cancelling one item gives back that item alone", async () => {
    const { order } = await paid([[ids.lamp, 1], [ids.mug, 1]], "18.000");
    const mug = (await lineRows(order.id)).find(line => line.variantId === ids.mug)!;
    await shop.setLineFulfilment(store(), mug.id, "cancelled");
    expect(gateway.refunded).toMatchObject([{ amount: "4.000" }]);
    const lamp = (await lineRows(order.id)).find(line => line.variantId === ids.lamp)!;
    await shop.setLineFulfilment(store(), lamp.id, "cancelled");
    /* The rest, delivery included, and never more than was paid. */
    expect(gateway.refunded.map(one => one.amount)).toEqual(["4.000", "14.000"]);
  });

  it("a refund the gateway refuses waits for NetLet, who tries it again", async () => {
    const { order } = await paid();
    gateway.refundAnswer = { state: "failed", problem: "limit" };
    await shop.cancelOrderForShopper(ids.shopper, order.reference);
    const [refund] = await db.select().from(paymentRefunds);
    expect(refund).toMatchObject({ status: "failed", problem: "limit" });
    expect(await told(ids.admin)).toContain("staff_payment_problem");
    await expect(refunds.retryRefund(store(), refund!.id)).rejects.toThrow();
    gateway.refundAnswer = { state: "done" };
    expect(await refunds.retryRefund(admin(), refund!.id)).toBe("done");
    await expect(refunds.retryRefund(admin(), refund!.id)).rejects.toMatchObject({ reason: "payments.refundMoved" });
  });

  it("one that never answered is not sent again by itself", async () => {
    const { order } = await paid();
    gateway.refundAnswer = "silent";
    await shop.cancelOrderForShopper(ids.shopper, order.reference);
    const [refund] = await db.select().from(paymentRefunds);
    expect(refund).toMatchObject({ status: "sent", problem: "noAnswer" });
    await online.sweepUnpaid(minutes(60));
    expect(gateway.refunded).toHaveLength(1);
    expect(await refunds.markRefund(admin(), refund!.id, true)).toBe("done");
  });

  it("a returned item is refunded on NetLet's press and nobody else's", async () => {
    const { order } = await paid();
    const [line] = await lineRows(order.id);
    await db.update(orderItems).set({ fulfilment: "delivered", deliveredAt: new Date() }).where(eq(orderItems.id, line!.id));
    await returns.requestReturn(ids.shopper, { reference: order.reference, orderItemId: line!.id, kind: "refund", reason: "defective" });
    const [request] = await db.select().from(returnRequests);
    await returns.markCollected(store(), request!.id);
    await returns.receiveReturn(store(), request!.id, { restock: false });
    expect(gateway.refunded).toEqual([]);

    const seen = async (who: Actor) => (await returns.listReturns(who)).find(row => row.id === request!.id)!;
    expect(await seen(store())).toMatchObject({ paidOnline: true });
    expect((await seen(store())).actions).not.toContain("markRefundPaid");
    expect((await seen(admin())).actions).toContain("markRefundPaid");
    await expect(returns.markRefundPaid(store(), request!.id)).rejects.toThrow();

    await returns.markRefundPaid(admin(), request!.id);
    expect(gateway.refunded).toMatchObject([{ refundKey: `return:${request!.id}` }]);
    expect((await db.select().from(returnRequests))[0]!.refundPaidAt).not.toBeNull();
    await expect(returns.markRefundPaid(admin(), request!.id)).rejects.toThrow();
    expect(gateway.refunded).toHaveLength(1);
  });

  /* The mug went after the lamp had come back: its money leaves the payment,
     so what the lamp was promised in money is more than is left of it, and
     the rest is owed back as the points it was paid with. */
  it("an item cancelled after another came back still gives back what was paid, and no more", async () => {
    await db.insert(pointEntries).values({ userId: ids.shopper, points: 13_000, reason: "admin_adjustment" });
    const order = await place([[ids.lamp, 1], [ids.mug, 1]], "knet", { usePoints: true });
    const started = await pay(order.reference, "5.000");
    gateway.say(started.paymentId, { status: "paid" });
    await online.onlineOrderFor(ids.shopper, order.reference, true);
    const [lamp, mug] = await lineRows(order.id);
    await db.update(orderItems).set({ fulfilment: "delivered", deliveredAt: new Date() }).where(eq(orderItems.id, lamp!.id));
    await returns.requestReturn(ids.shopper, { reference: order.reference, orderItemId: lamp!.id, kind: "refund", reason: "defective" });
    const [request] = await db.select().from(returnRequests);
    await returns.markCollected(store(), request!.id);
    expect(await returns.receiveReturn(store(), request!.id, { restock: false })).toMatchObject({ refundAmount: "3.334", storedBack: "8.666" });

    await shop.setLineFulfilment(store(), mug!.id, "cancelled");
    await returns.markRefundPaid(admin(), request!.id);
    expect(gateway.refunded.map(sent => sent.amount)).toEqual(["4.000", "1.000"]);
    const back = (await db.select().from(pointEntries).where(eq(pointEntries.reason, "item_returned"))).reduce((total, entry) => total + entry.points, 0);
    /* KWD 12 of lamp and KWD 4 of mug, in the two ways they were paid; delivery stays paid. */
    expect(back).toBe(11_000);

    /* Written only now, the invoice still lists the lamp that came and went back. */
    expect(await invoicing.ensureDocuments(order.id)).toHaveLength(2);
    const papers = (await db.select().from(invoices).where(eq(invoices.orderId, order.id))).map(row => row.document as { kind: string; goods: string; total: string });
    expect(papers.find(paper => paper.kind === "invoice")).toMatchObject({ goods: "12.000" });
    expect(papers.find(paper => paper.kind === "credit_note")).toMatchObject({ goods: "12.000" });
    await db.delete(pointEntries);
  });

  it("an invoice waits until what was paid for has arrived", async () => {
    const { order } = await paid([[ids.lamp, 1], [ids.mug, 1]], "18.000");
    expect(await invoicing.ensureDocuments(order.id)).toEqual([]);
    const [lamp, mug] = await lineRows(order.id);
    await shop.setLineFulfilment(store(), mug!.id, "cancelled");
    for (const state of ["preparing", "shipped", "delivered"] as const) await shop.setLineFulfilment(store(), lamp!.id, state);
    expect(await invoicing.ensureDocuments(order.id)).toHaveLength(1);
  });
});

describe("while no gateway is connected", () => {
  beforeEach(() => gateways.connectGateway(null));

  it("offers nothing, and nothing can be started", async () => {
    expect(await offer.onlineOffer()).toBeNull();
    const order = await place();
    await expect(pay(order.reference)).rejects.toMatchObject({ reason: "orders.payUnavailable" });
  });

  it("the test page places an order and never touches the books", async () => {
    await db.insert(featureSwitches).values({ key: "testPayments", enabled: true });
    expect(await offer.onlineOffer()).toMatchObject({ test: true });
    const order = await place();
    const started = await pay(order.reference);
    expect(started.url).toBe(`/pay/test/${started.paymentId}`);
    expect(await online.onlineOrderFor(ids.shopper, order.reference)).toMatchObject({ stage: "checking", testPaymentId: started.paymentId });
    await expect(online.answerTestPayment(ids.stranger, started.paymentId, "paid")).rejects.toMatchObject({ reason: "orders.payNotFound" });
    await online.answerTestPayment(ids.shopper, started.paymentId, "paid");
    expect(await orderRow(order.id)).toMatchObject({ status: "pending_payment", paymentMethod: "knet", paymentCollectedAt: null });
    expect((await shop.listOrdersFor(store())).total).toBe(1);
    await shop.cancelOrderForShopper(ids.shopper, order.reference);
    expect(await db.select().from(paymentRefunds)).toEqual([]);
  });

  it("is closed, not broken, until 0099 is pasted", async () => {
    await client.exec(`ALTER TABLE payment_refunds RENAME TO payment_refunds_away`);
    status.forgetFoundationReadiness();
    gateways.connectGateway(gateway);
    try {
      expect(await offer.onlineOffer()).toBeNull();
      expect(await online.awaitingPayments(ids.shopper)).toEqual([]);
      expect(await online.sweepUnpaid()).toEqual({ dropped: 0, found: 0, refunds: 0 });
      expect(await desk.onlinePaymentsDesk(admin())).toMatchObject({ ready: false });
      const order = await place([[ids.lamp, 1]], "cod", { awaitsPayment: false });
      await shop.cancelOrderForShopper(ids.shopper, order.reference);
      expect(await stock(ids.lamp)).toBe(5);
    } finally {
      await client.exec(`ALTER TABLE payment_refunds_away RENAME TO payment_refunds`);
      status.forgetFoundationReadiness();
    }
  });
});
