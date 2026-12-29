/**
 * What an order is still owed, once some of it is not arriving.
 *
 * Pure, for the reason the order arithmetic is: what it decides is money a
 * shopper hands a driver.
 *
 * `orders.grand_total` is frozen at checkout and is right to be — an order is an
 * obligation, and every number in it is copied at the moment of sale. But it is
 * the obligation *as placed*. A seller who is out of sofas cancels that line,
 * and the order still reads the sofa's price, so the board told the driver to
 * collect KWD 267.400 for a delivery of cushions and olive oil. Nothing
 * recomputes the frozen total — this subtracts from it what is no longer coming,
 * using the figures that were frozen beside it.
 *
 * **What comes off is what was frozen for it, and nothing is re-priced.** A
 * line's own total, as charged — which already carries its add-ons
 * (`freezeLine` folds them in so `commission + vendorNet === lineTotal` holds),
 * so they are not subtracted a second time. A seller's delivery fee comes
 * off only when *every* line they were sending to that door is gone — one sofa
 * cancelled out of three items still needs the van.
 *
 * **Order-level reductions stay whole while something is still coming.** A
 * discount, points or a gift card were given against the order, and this does
 * not claw any of them back when part of it falls away; a shopper who lost a
 * line to a seller's stock-out keeps the whole discount on what remains. The
 * figure is floored at zero so a large voucher on a small remainder cannot turn
 * into a debt — and **what the floor hides is not lost**: points and a gift
 * card are the shopper's own money, so the part the order no longer comes to
 * goes back to them once it is settled (`storedValueOver`).
 */
import { fromFils, toFils } from "../money.js";
import type { FrozenDelivery } from "./delivery.js";
import type { FulfilmentState } from "./fulfilment.js";

/** A line the shopper is not receiving: cancelled before it left, or sent back. */
export function isKept(state: FulfilmentState | string): boolean {
  return state !== "cancelled" && state !== "returned";
}

/** A line that came, whether or not it was sent back since: only a cancelled one is out. */
export function countsReturned(state: FulfilmentState | string): boolean {
  return state !== "cancelled";
}

export type OwedLine = {
  vendorId: number | null;
  /** The destination's label, or null for the order's own address — the key delivery was frozen against. */
  destinationLabel: string | null;
  /** As frozen: the units and their add-ons together. */
  lineTotal: string;
  /**
   * The tax added on it at checkout (0087), as frozen; absent or nothing for
   * an untaxed line. A line no longer coming takes its tax with it.
   */
  tax?: string | null;
  fulfilment: FulfilmentState | string;
  /**
   * The trip it rides (3.2.5). A fast parcel is a door of its own with a fee
   * of its own, so it is dropped when its own lines are gone — not held by a
   * regular parcel of the same store to the same door, nor holding it.
   */
  choice?: string | null;
};

export type StillOwed = {
  /** What the shopper owes now. */
  owed: string;
  /** The goods no longer coming, add-ons and their tax included. */
  droppedGoods: string;
  /** The delivery fees of sellers with nothing left to send to a door. */
  droppedDelivery: string;
  /** Whether anything came off — so a page draws the explanation only when there is one. */
  reduced: boolean;
};

const doorKey = (vendorId: number | null, label: string | null | undefined, fast = false) => `${vendorId ?? "none"}|${label ?? ""}${fast ? "|fast" : ""}`;

export function stillOwed(
  order: { grandTotal: string; deliveryBreakdown: FrozenDelivery | null },
  lines: OwedLine[],
  /**
   * Which lines still count. An order paid online keeps a returned line in it
   * here (`countsReturned`): what a return gives back is its own refund,
   * worked out from that line, and must not be taken off a second time.
   */
  kept: (state: FulfilmentState | string) => boolean = isKept,
): StillOwed {
  let droppedGoods = 0n;
  const doors = new Map<string, { kept: number; gone: number }>();

  for (const line of lines) {
    const key = doorKey(line.vendorId, line.destinationLabel, line.choice === "fast");
    const door = doors.get(key) ?? { kept: 0, gone: 0 };
    if (kept(line.fulfilment)) {
      door.kept += 1;
    } else {
      door.gone += 1;
      droppedGoods += toFils(line.lineTotal) + toFils(line.tax ?? "0.000");
    }
    doors.set(key, door);
  }

  let droppedDelivery = 0n;
  for (const charge of order.deliveryBreakdown ?? []) {
    const door = doors.get(doorKey(charge.vendorId, charge.destinationLabel, charge.choice === "fast"));
    /* A fee with no lines behind it at all is not this function's to drop: it
       means the breakdown and the lines disagree, and quietly zeroing a charge
       is the wrong way to find that out. */
    if (door && door.kept === 0 && door.gone > 0) droppedDelivery += toFils(charge.fee);
  }

  const before = toFils(order.grandTotal);
  const after = before - droppedGoods - droppedDelivery;
  const owed = after > 0n ? after : 0n;
  return {
    owed: fromFils(owed),
    droppedGoods: fromFils(droppedGoods),
    droppedDelivery: fromFils(droppedDelivery),
    reduced: owed !== before,
  };
}

/**
 * The points and gift card an order used beyond what it still comes to: a
 * KWD 61 sofa cancelled by its store on an order a KWD 50 card paid for, with
 * a KWD 0.750 mug still coming. The card first, then the points — the order
 * change's own order — and never the discount, which was not theirs to keep.
 *
 * A returned line still counts: what a return gives back is its own refund.
 */
export function storedValueOver(
  order: { grandTotal: string; deliveryBreakdown: FrozenDelivery | null; pointsValue: string; giftCardValue: string },
  lines: OwedLine[],
): { giftCard: string; points: string } {
  const dropped = stillOwed(order, lines, countsReturned);
  let over = toFils(dropped.droppedGoods) + toFils(dropped.droppedDelivery) - toFils(order.grandTotal);
  if (over <= 0n) return { giftCard: "0.000", points: "0.000" };
  const card = over < toFils(order.giftCardValue) ? over : toFils(order.giftCardValue);
  over -= card;
  const points = over < toFils(order.pointsValue) ? over : toFils(order.pointsValue);
  return { giftCard: fromFils(card), points: fromFils(points) };
}
