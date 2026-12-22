/**
 * Where an order stands on a seller's desk: what somebody running a store or
 * NetLet has to do about it next.
 *
 * The orders desk was one list, newest first, with nothing to say which of
 * twenty orders still had a parcel to pack and nothing to find one by, so a
 * store with a few hundred orders paged for the one a shopper was asking
 * about. Each order is in exactly one stage, read off the lines the reader may
 * see — a store its own, NetLet every one — so the counts add up to the whole
 * and a store is never told another seller's parcel is late:
 *
 * - **cancelled**: the order was cancelled, or every line the reader holds was.
 * - **toDo**: a line is still to be packed (`pending` or `preparing`).
 * - **onTheWay**: nothing left to pack, and a line is with a driver.
 * - **toCollect**: everything has arrived, and the cash for it has not been
 *   recorded — the one stage that is about money rather than a parcel, and the
 *   one that stops a payout, an invoice and a referral until somebody presses.
 * - **done**: nothing left to do.
 *
 * Pure, so the server's SQL (`deskStageSql` in `services/orders.ts`) is held to
 * it by a test that classifies every order both ways, and so the app's portal
 * can say the same words for the same orders.
 */
import type { FulfilmentState } from "./fulfilment.js";
import { isKept } from "./collection.js";
import { toFils } from "../money.js";

export const DESK_STAGES = ["toDo", "onTheWay", "toCollect", "done", "cancelled"] as const;
export type DeskStage = (typeof DESK_STAGES)[number];

/** The desk's filter: every order, or one stage. */
export const DESK_VIEWS = ["all", ...DESK_STAGES] as const;
export type DeskView = (typeof DESK_VIEWS)[number];

export function isDeskView(value: unknown): value is DeskView {
  return typeof value === "string" && (DESK_VIEWS as readonly string[]).includes(value);
}

/** A search the desk takes: long enough for a whole reference and a name. */
export const MAX_DESK_SEARCH = 80;

type DeskOrder = { status: string; paymentMethod: string | null };
type DeskLine = { fulfilment: FulfilmentState | string };

const TO_PACK = new Set<string>(["pending", "preparing"]);

export function deskStage(order: DeskOrder, lines: readonly DeskLine[]): DeskStage {
  if (order.status === "cancelled" || lines.every(line => line.fulfilment === "cancelled")) return "cancelled";
  const live = order.status !== "refunded";
  if (live && lines.some(line => TO_PACK.has(line.fulfilment))) return "toDo";
  if (live && lines.some(line => line.fulfilment === "shipped")) return "onTheWay";
  if (order.paymentMethod === "cod" && order.status === "pending_payment" && lines.some(line => line.fulfilment === "delivered")) {
    return "toCollect";
  }
  return "done";
}

/** How many of the reader's lines are still to be packed. */
export function toPackCount(lines: readonly DeskLine[]): number {
  return lines.filter(line => TO_PACK.has(line.fulfilment)).length;
}

/**
 * A reference as people type it: a shopper reads "NL-20261012-3NJA9" down the
 * phone as "NL 2026 1012 3NJA9", or without the dashes, or in lower case.
 * Letters and digits alone, upper-cased, so all three find it.
 */
export function referenceKey(value: string): string {
  return value.replace(/[^0-9a-z]/gi, "").toUpperCase();
}

/**
 * Moving several orders along at once: the steps a whole order can be moved
 * to from the desk, forward only. Cancelling stays one line at a time, behind
 * its question, since it hands units back and changes what a driver collects;
 * a step back is a correction, made where the line is.
 */
export const DESK_MOVES = ["preparing", "shipped", "delivered"] as const;
export type DeskMove = (typeof DESK_MOVES)[number];

/** At most this many orders move in one press. */
export const MAX_DESK_MOVE = 50;

/**
 * At most this many orders go into one download of the desk, the newest
 * first; the download says when it reached the ceiling.
 */
export const MAX_DESK_EXPORT = 2000;

const ROAD: readonly string[] = ["pending", "preparing", "shipped", "delivered"];

/**
 * Whether a line still has `to` ahead of it on the road. A line already there
 * or past it is left alone, and so is a cancelled or returned one: moving
 * those is not "along".
 */
export function isBehind(fulfilment: string, to: DeskMove): boolean {
  const at = ROAD.indexOf(fulfilment);
  return at >= 0 && at < ROAD.indexOf(to);
}

/**
 * What a desk row says an order is worth. What is still the reader's
 * (`orderTotal`) while it is something; for an order that came to nothing —
 * cancelled, or sent back — what it was placed at, struck through, since
 * "KWD 0" beside "Cancelled" read as an order that cost nothing (the
 * shopper's list made the same change). An order placed at nothing — an
 * exchange's replacement — says nothing.
 */
export function deskTotal(orderTotal: string, placedTotal: string): { amount: string; struck: boolean } {
  return toFils(orderTotal) === 0n && toFils(placedTotal) > 0n
    ? { amount: placedTotal, struck: true }
    : { amount: orderTotal, struck: false };
}

/** How many of an order's lines a desk row names and pictures. */
export const DESK_PREVIEW = 3;

/**
 * What a desk row says is in the order, from the lines its reader may see:
 * what is still coming or was kept first, in the order they were bought, so a
 * part-cancelled order leads with what somebody still has to pack. Pure.
 */
export function deskPreview<Line extends { id: number; fulfilment: string; quantity: number }>(seen: Line[]): { shown: Line[]; more: number; units: number } {
  const ordered = [...seen].sort((a, b) => Number(isKept(b.fulfilment)) - Number(isKept(a.fulfilment)) || a.id - b.id);
  const kept = ordered.filter(line => isKept(line.fulfilment));
  const counted = kept.length > 0 ? kept : ordered;
  return {
    shown: ordered.slice(0, DESK_PREVIEW),
    more: Math.max(0, ordered.length - DESK_PREVIEW),
    units: counted.reduce((sum, line) => sum + line.quantity, 0),
  };
}
