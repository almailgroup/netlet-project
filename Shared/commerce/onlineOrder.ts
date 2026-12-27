/**
 * An order placed to be paid online — KNET, a card or Apple Pay chosen at
 * checkout — from the press on Confirm until the money has arrived.
 *
 * Pure and shared. The database half is `Backend/src/services/onlineOrders.ts`,
 * and the gateway (Tahseel, on the owner's word) plugs in behind
 * `Backend/src/core/paymentGateways.ts`.
 *
 * ## An order nobody has paid for is not a sale yet
 *
 * It is placed `awaiting_payment` (0099): the goods are held for it, and no
 * store, driver, report or list sees it until it is paid. A cash order is an
 * obligation from the moment it is placed; this one is a question put to the
 * shopper's bank.
 *
 * ## Fifteen minutes, on the owner's word
 *
 * The goods are held for `PAYMENT_HOLD_MINUTES` from the moment the order was
 * placed, and a second try at paying does not start the clock again, or a
 * failing card could keep the last lamp off the shelf all evening. After it
 * the order is dropped: the goods go back on sale, and the points, the gift
 * card and the codes go back to the shopper. **The gateway is asked before
 * anything is dropped**, because a bank's answer can be slower than the clock,
 * and money that arrives after an order has gone is sent straight back.
 *
 * ## What goes back
 *
 * An order paid online owes its shopper whatever it no longer delivers:
 * `refundDue` is what was paid, less what has been given back, less what the
 * order still comes to. A cancelled item is given back by itself, on the
 * owner's word; a returned one when somebody at NetLet presses Refund.
 */
import { fromFils, toFils } from "../money.js";

/** How long the goods are held while the shopper pays. */
export const PAYMENT_HOLD_MINUTES = 15;
export const PAYMENT_HOLD_MS = PAYMENT_HOLD_MINUTES * 60_000;

/** The moment an unpaid order is dropped. */
export function payBy(placedAt: Date | string): Date {
  return new Date(new Date(placedAt).getTime() + PAYMENT_HOLD_MS);
}

/** Whether the hold has run out. */
export function holdLapsed(placedAt: Date | string, now: Date = new Date()): boolean {
  return now.getTime() >= payBy(placedAt).getTime();
}

/** Whole minutes left, never below nothing: "14 minutes left". Rounded up, so the last minute reads as one. */
export function minutesLeft(placedAt: Date | string, now: Date = new Date()): number {
  return Math.max(0, Math.ceil((payBy(placedAt).getTime() - now.getTime()) / 60_000));
}

/**
 * Where an order placed to be paid online stands, for the page that takes the
 * shopper to the gateway and back.
 *
 * - `waiting`: not paid, and the goods are still held.
 * - `checking`: a payment was started and the gateway has not said yet.
 * - `dropped`: the time ran out or the shopper let it go; nothing was charged.
 * - `paid`: it went through and the order is placed like any other.
 * - `cash`: an order already placed, whose shopper tried to pay online instead
 *   and did not finish. It stands as it did: the driver collects the money.
 */
export type OnlineOrderStage = "waiting" | "checking" | "dropped" | "paid" | "cash";

export function onlineOrderStage(
  order: { status: string; placedAt: Date | string },
  facts: { everyLineCancelled: boolean; attemptOpen: boolean; attemptPaid: boolean },
  now: Date = new Date(),
): OnlineOrderStage {
  if (order.status === "cancelled") return "dropped";
  if (order.status === "pending_payment") return facts.attemptPaid ? "paid" : facts.attemptOpen ? "checking" : "cash";
  if (order.status !== "awaiting_payment") return "paid";
  if (facts.everyLineCancelled) return "dropped";
  if (facts.attemptOpen) return "checking";
  return holdLapsed(order.placedAt, now) ? "dropped" : "waiting";
}

/**
 * What an order paid online still owes its shopper: paid, less every refund
 * already asked for, less what the order still comes to. Never below nothing
 * — an order whose tax or delivery came to more than was paid is NetLet's to
 * argue about, not a refund.
 */
export function refundDue(money: { paid: string; refunded: string; owed: string }): string {
  const due = toFils(money.paid) - toFils(money.refunded) - toFils(money.owed);
  return fromFils(due > 0n ? due : 0n);
}

/** What a returned line may give back: its own figure, never more than is left of the payment. */
export function refundForReturn(money: { asked: string; paid: string; refunded: string }): string {
  const left = toFils(money.paid) - toFils(money.refunded);
  const asked = toFils(money.asked);
  const amount = asked < left ? asked : left;
  return fromFils(amount > 0n ? amount : 0n);
}
