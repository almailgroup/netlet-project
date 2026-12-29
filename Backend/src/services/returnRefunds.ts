/**
 * What a return gives back — the database half of `Shared/commerce/returnRefund.ts`.
 *
 * What was paid is read off the frozen order; what earlier returns gave is
 * read off what was really written: the money on their requests, the gift
 * card's use row, which falls by what goes back, and the order's
 * `item_returned` points. Nothing about a return is written on the order itself, whose figures
 * go on being what it came to (`giveBackUnusedStoredValue` restates those).
 */
import { and, eq, inArray, isNotNull } from "drizzle-orm";
import { giftCardUses, orders, pointEntries, returnRequests } from "../../database/schema.js";
import { countsReturned, stillOwed } from "../../../Shared/commerce/collection.js";
import type { FrozenDelivery } from "../../../Shared/commerce/delivery.js";
import { FILS_PER_POINT } from "../../../Shared/commerce/referral.js";
import { refundFor } from "../../../Shared/commerce/returnRequests.js";
import { returnSplit } from "../../../Shared/commerce/returnRefund.js";
import { fromFils, toFils } from "../../../Shared/money.js";
import type { getDb } from "./db.js";
import { owedLinesOf } from "./owed.js";

type Db = NonNullable<Awaited<ReturnType<typeof getDb>>>;

export type ReturnBack = { cash: string; giftCard: string; points: string };

type Standing = {
  lines: Awaited<ReturnType<typeof owedLinesOf>> extends Map<number, infer L> ? L : never;
  /** In money, for what came, delivery included. */
  cash: bigint;
  delivery: bigint;
  giftLeft: bigint;
  pointsLeft: bigint;
  stored: bigint;
  /** The money earlier returns gave, or owe. */
  givenCash: bigint;
  refundedLines: Set<number>;
};

/** Where each order's money stands, for the returns on it. */
async function standingsOf(db: Db, orderIds: number[]): Promise<Map<number, Standing>> {
  const ids = [...new Set(orderIds)];
  if (ids.length === 0) return new Map();
  const [rows, lines, refunded, uses, entries] = await Promise.all([
    db
      .select({
        id: orders.id, grandTotal: orders.grandTotal, deliveryTotal: orders.deliveryTotal, deliveryBreakdown: orders.deliveryBreakdown,
        pointsSpent: orders.pointsSpent, giftCardCode: orders.giftCardCode, giftCardValue: orders.giftCardValue,
      })
      .from(orders)
      .where(inArray(orders.id, ids)),
    owedLinesOf(db, ids),
    db
      .select({ orderId: returnRequests.orderId, lineId: returnRequests.orderItemId, amount: returnRequests.refundAmount })
      .from(returnRequests)
      .where(and(inArray(returnRequests.orderId, ids), eq(returnRequests.status, "refunded"), isNotNull(returnRequests.refundAmount))),
    db.select({ orderId: giftCardUses.orderId, amount: giftCardUses.amount }).from(giftCardUses).where(inArray(giftCardUses.orderId, ids)),
    db
      .select({ orderId: pointEntries.orderId, points: pointEntries.points })
      .from(pointEntries)
      .where(and(inArray(pointEntries.orderId, ids), eq(pointEntries.reason, "item_returned"))),
  ]);
  return new Map(rows.map(order => {
    const owed = stillOwed({ grandTotal: order.grandTotal, deliveryBreakdown: (order.deliveryBreakdown as FrozenDelivery | null) ?? null }, lines.get(order.id) ?? [], countsReturned);
    /* The card's use row holds what of it is still in the order. */
    const giftLeft = uses.filter(use => use.orderId === order.id).reduce((sum, use) => sum + toFils(use.amount), 0n);
    const pointsLeft = order.pointsSpent - entries.filter(entry => entry.orderId === order.id).reduce((sum, entry) => sum + entry.points, 0);
    return [order.id, {
      lines: lines.get(order.id) ?? [],
      cash: toFils(owed.owed),
      delivery: toFils(order.deliveryTotal) - toFils(owed.droppedDelivery),
      giftLeft: order.giftCardCode ? giftLeft : 0n,
      pointsLeft: BigInt(Math.max(0, pointsLeft)) * FILS_PER_POINT,
      stored: toFils(order.giftCardValue) + BigInt(order.pointsSpent) * FILS_PER_POINT,
      givenCash: refunded.filter(row => row.orderId === order.id).reduce((sum, row) => sum + toFils(row.amount ?? "0"), 0n),
      refundedLines: new Set(refunded.filter(row => row.orderId === order.id).map(row => row.lineId)),
    }];
  }));
}

/**
 * What each of these items gives back if it is received now: the card's part
 * first, then the points, the order a shopper's own change gives them back in.
 */
export async function returnBacksFor(db: Db, items: readonly { orderId: number; orderItemId: number }[]): Promise<Map<number, ReturnBack>> {
  const standings = await standingsOf(db, items.map(item => item.orderId));
  const back = new Map<number, ReturnBack>();
  for (const item of items) {
    const order = standings.get(item.orderId);
    const line = order?.lines.find(one => one.id === item.orderItemId);
    if (!order || !line) continue;
    const worth = (one: { lineTotal: string; tax?: string | null }) => toFils(refundFor(one));
    const came = order.lines.filter(one => countsReturned(one.fulfilment) || one.id === line.id);
    const split = returnSplit({
      value: fromFils(worth(line)),
      came: fromFils(came.reduce((sum, one) => sum + worth(one), 0n)),
      returned: fromFils(came.filter(one => one.id !== line.id && order.refundedLines.has(one.id)).reduce((sum, one) => sum + worth(one), 0n)),
      paid: { cash: fromFils(order.cash), stored: fromFils(order.stored), delivery: fromFils(order.delivery > 0n ? order.delivery : 0n) },
      given: { cash: fromFils(order.givenCash), stored: fromFils(order.stored - order.giftLeft - order.pointsLeft) },
    });
    const stored = toFils(split.stored);
    const giftCard = stored < order.giftLeft ? stored : order.giftLeft;
    back.set(line.id, { cash: split.cash, giftCard: fromFils(giftCard), points: fromFils(stored - giftCard) });
  }
  return back;
}

/** What of the order's gift card and points no return has given back yet. */
export async function storedLeftIn(db: Db, orderId: number): Promise<{ giftCard: string; points: string }> {
  const order = (await standingsOf(db, [orderId])).get(orderId);
  return { giftCard: fromFils(order?.giftLeft ?? 0n), points: fromFils(order?.pointsLeft ?? 0n) };
}

/**
 * On an order paid online, an item cancelled after another was sent back takes
 * its own money out of the payment, and what is left of it can then be less
 * than the return was given in money. That much is still in the order as
 * points or gift card, and is owed back.
 */
export async function storedOwedAfterReturns(db: Db, orderId: number): Promise<{ giftCard: string; points: string }> {
  const order = (await standingsOf(db, [orderId])).get(orderId);
  if (!order || order.refundedLines.size === 0) return { giftCard: "0.000", points: "0.000" };
  /* Never past what the goods that came were paid: delivery stays paid. */
  const delivery = order.delivery > 0n ? order.delivery : 0n;
  const storedGiven = order.stored - order.giftLeft - order.pointsLeft;
  const cashKept = order.givenCash < order.cash ? order.givenCash : order.cash;
  const left = order.cash + order.stored - delivery - storedGiven - cashKept;
  let over = order.givenCash - order.cash;
  if (over > left) over = left;
  if (over <= 0n) return { giftCard: "0.000", points: "0.000" };
  const giftCard = over < order.giftLeft ? over : order.giftLeft;
  over -= giftCard;
  return { giftCard: fromFils(giftCard), points: fromFils(over < order.pointsLeft ? over : order.pointsLeft) };
}
