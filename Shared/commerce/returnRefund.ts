/**
 * What a returned item gives back, and as what.
 *
 * Pure, for the reason `collection.ts` is: what it decides is money a shopper
 * is handed. On the owner's word ("limit cash refunds"): the item gives back
 * **its share of what the shopper really paid**, and each part goes back the
 * way it came. A refund used to be the item's full price in cash, so a KWD 10
 * lamp bought with a KWD 2 code came back as KWD 10, and one a gift card paid
 * for came back as money.
 *
 * - The order's own code comes off every item by its price, so an item gives
 *   back its price less its part of the code. A product's own code is already
 *   off its line.
 * - Of that, the part points and a gift card paid goes back to them, in the
 *   proportion they are of what the shopper still has in the order, and only
 *   the rest is money.
 * - Delivery is not an item, and stays paid, as it always did.
 *
 * Worked out from what is left rather than from the order as placed, so
 * several returns on one order never come to more than was paid, whatever was
 * given back before, and the last item to come back takes what the rounding
 * left.
 */
import { fromFils, toFils } from "../money.js";

export type ReturnedMoney = {
  /** The item: its frozen total and its tax. */
  value: string;
  /** Every item that came, this one and those already sent back included. */
  came: string;
  /** The items already received back and refunded. */
  returned: string;
  /** What the shopper paid for what came: in money, in points and gift card, and how much of both was delivery. */
  paid: { cash: string; stored: string; delivery: string };
  /** What earlier returns gave back. */
  given: { cash: string; stored: string };
};

const least = (...values: bigint[]) => values.reduce((a, b) => (a < b ? a : b));
const atLeastNothing = (value: bigint) => (value > 0n ? value : 0n);

export function returnSplit(money: ReturnedMoney): { cash: string; stored: string } {
  const value = toFils(money.value);
  const came = toFils(money.came);
  const before = toFils(money.returned);
  const cash = toFils(money.paid.cash);
  const stored = toFils(money.paid.stored);
  if (value <= 0n || came <= 0n) return { cash: "0.000", stored: "0.000" };

  /* What the goods themselves came to, once the code was off. */
  const goods = least(atLeastNothing(cash + stored - toFils(money.paid.delivery)), came);
  const goodsLeft = atLeastNothing(goods - toFils(money.given.cash) - toFils(money.given.stored));
  const part = before + value >= came ? goodsLeft : (goods * (before + value)) / came - (goods * before) / came;

  const cashLeft = atLeastNothing(cash - toFils(money.given.cash));
  const storedLeft = atLeastNothing(stored - toFils(money.given.stored));
  const back = least(part, value, goodsLeft, cashLeft + storedLeft);
  if (back <= 0n) return { cash: "0.000", stored: "0.000" };
  const toStored = (back * storedLeft) / (cashLeft + storedLeft);
  return { cash: fromFils(back - toStored), stored: fromFils(toStored) };
}
