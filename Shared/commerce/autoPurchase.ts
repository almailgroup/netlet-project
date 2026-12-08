/**
 * Auto purchase: products a shopper chooses, ordered for them at an hour they
 * choose, once or again and again, paid the way their account pays by default
 * (on the owner's word: "the user can set what they want to auto purchase at
 * a given time, with their default payment method"; migration 0095).
 *
 * Pure, and shared, because what it decides is an order placed with nobody
 * pressing anything — the strongest version of the reason the order
 * arithmetic is pure — and the page has to offer exactly the hours and the
 * repeats the server keeps.
 *
 * ## It is not Subscribe & Save
 *
 * A standing order (`subscriptions.ts`) is one product a store chose to offer
 * at a saving, every one to eight weeks, on a day. An auto purchase is any
 * products the shop sells, several in one plan, at no saving, on the hour the
 * shopper picks — the owner's choice of a separate feature, so neither has to
 * bend to the other's rules.
 *
 * ## An hour is Kuwait's
 *
 * A plan runs at a Kuwaiti day and hour. Kuwait keeps UTC+3 all year, so the
 * instant is that hour less three, and a plan set for 9 runs at 9 whatever the
 * phone's own zone says. The scheduler asks every hour, a few minutes past, so
 * an order is placed within the hour chosen.
 *
 * ## A plan is a promise about price
 *
 * Each item keeps the price of one the shopper saw when they added it, and a
 * run never charges above it: an item whose price rose, that sold out or that
 * the shop stopped selling is **left out**, the rest is ordered, and the
 * shopper is told what was left out and why (the owner's choice). A price that
 * falls is simply passed on. Charging somebody more than they agreed to, with
 * nobody pressing anything, is the one thing this must never do.
 *
 * ## A missed hour is one order, not three
 *
 * If the scheduler was down for a day, a plan that repeats daily places one
 * order and moves on to the next hour still ahead — what somebody who orders
 * water every morning actually wants — the standing order's rule.
 */
import { KUWAIT_OFFSET_MS } from "../kuwaitDay.js";
import { toFils } from "../money.js";

/** How often a plan runs. "once" runs at its hour and is then done. */
export const AUTO_REPEATS = ["once", "daily", "weekly", "biweekly", "monthly"] as const;
export type AutoRepeat = (typeof AUTO_REPEATS)[number];

/** How many plans one account may hold that have not finished. */
export const MAX_AUTO_PURCHASES = 20;
/** How many products one plan may carry. */
export const MAX_AUTO_ITEMS = 20;
/** The most of one product a plan may order each time. */
export const MAX_AUTO_QUANTITY = 20;
/** How far ahead a plan's first hour may be set. */
export const MAX_AUTO_AHEAD_DAYS = 90;
/** The longest name a shopper may give a plan. */
export const AUTO_NAME_MAX = 80;
/** How many past runs a plan shows. */
export const AUTO_RUNS_SHOWN = 5;

export function isAutoRepeat(value: unknown): value is AutoRepeat {
  return typeof value === "string" && (AUTO_REPEATS as readonly string[]).includes(value);
}

/* --------------------------------------------------------------- hours --- */

const DAY_MS = 24 * 60 * 60 * 1000;
const HOUR_MS = 60 * 60 * 1000;
const DAY_ONLY = /^\d{4}-\d{2}-\d{2}$/;

/** A real calendar day as `yyyy-mm-dd`, and not "2026-02-31". */
export function isCalendarDay(day: string): boolean {
  if (!DAY_ONLY.test(day)) return false;
  const time = Date.parse(`${day}T00:00:00Z`);
  return Number.isFinite(time) && new Date(time).toISOString().slice(0, 10) === day;
}

export function isRunHour(hour: unknown): hour is number {
  return typeof hour === "number" && Number.isInteger(hour) && hour >= 0 && hour <= 23;
}

/** The instant a Kuwaiti day and hour begin: "2026-12-10", 9 → 2026-12-10T06:00:00Z. */
export function slotAt(day: string, hour: number): Date {
  return new Date(Date.parse(`${day}T00:00:00Z`) + hour * HOUR_MS - KUWAIT_OFFSET_MS);
}

/** The Kuwaiti day and hour an instant falls in. */
export function slotOf(when: Date): { day: string; hour: number } {
  const local = new Date(when.getTime() + KUWAIT_OFFSET_MS);
  return { day: local.toISOString().slice(0, 10), hour: local.getUTCHours() };
}

function addDays(day: string, days: number): string {
  return new Date(Date.parse(`${day}T00:00:00Z`) + days * DAY_MS).toISOString().slice(0, 10);
}

function daysInMonth(year: number, month: number): number {
  return new Date(Date.UTC(year, month + 1, 0)).getUTCDate();
}

/**
 * The day a month after `day`, on the plan's own day of the month — the 31st
 * where the month has one, else its last day — so a plan started on the 31st
 * runs on 28 February and is back on 31 March, rather than drifting to the
 * 28th for good.
 */
function nextMonthDay(day: string, anchorDay: number): string {
  const [year, month] = day.split("-").map(Number);
  const nextYear = month === 12 ? year + 1 : year;
  const nextMonth = month === 12 ? 0 : month; // 0-based for Date.UTC
  const date = Math.min(anchorDay, daysInMonth(nextYear, nextMonth));
  return new Date(Date.UTC(nextYear, nextMonth, date)).toISOString().slice(0, 10);
}

/** The slot one repeat after `day`, at `hour`. */
function stepAfter(day: string, repeat: Exclude<AutoRepeat, "once">, anchorDay: number): string {
  switch (repeat) {
    case "daily": return addDays(day, 1);
    case "weekly": return addDays(day, 7);
    case "biweekly": return addDays(day, 14);
    case "monthly": return nextMonthDay(day, anchorDay);
  }
}

/**
 * The next hour a plan runs after the one that was due, never at or before
 * `now`; null for a plan that runs once.
 */
export function nextSlotAfter(due: Date, plan: { repeat: AutoRepeat; runHour: number; anchorDay: number }, now: Date): Date | null {
  if (plan.repeat === "once") return null;
  let day = slotOf(due).day;
  let next = slotAt(stepAfter(day, plan.repeat, plan.anchorDay), plan.runHour);
  /* A scheduler down for a fortnight places one order, then the next hour
     still ahead — never three to catch up. Bounded, because a year of daily
     steps is the most a plan can have missed. */
  for (let i = 0; next.getTime() <= now.getTime() && i < 400; i++) {
    day = slotOf(next).day;
    next = slotAt(stepAfter(day, plan.repeat, plan.anchorDay), plan.runHour);
  }
  return next;
}

/**
 * The first hour a plan rescheduled or resumed now can run at: its own slot
 * while that is still ahead, else the next repeat after now. A one-off whose
 * hour has passed has no slot until the shopper picks one.
 */
export function resumeSlot(plan: { repeat: AutoRepeat; runHour: number; anchorDay: number; nextRunAt: Date | null }, now: Date): Date | null {
  if (plan.nextRunAt && plan.nextRunAt.getTime() > now.getTime()) return plan.nextRunAt;
  if (plan.repeat === "once") return null;
  const from = plan.nextRunAt ?? slotAt(slotOf(now).day, plan.runHour);
  return nextSlotAfter(from, plan, now);
}

/* ------------------------------------------------------------- requests --- */

export type AutoPlanProblem =
  | "auto.badRepeat"
  | "auto.badHour"
  | "auto.badDate"
  | "auto.tooSoon"
  | "auto.tooFar"
  | "auto.nameTooLong";

export type AutoSchedule = { repeat: string; day: string; hour: number };

/**
 * What is wrong with a schedule, or null. Its first hour must be ahead of now
 * (an hour already begun has had its run) and within `MAX_AUTO_AHEAD_DAYS`.
 */
export function scheduleProblem(schedule: AutoSchedule, now: Date): AutoPlanProblem | null {
  if (!isAutoRepeat(schedule.repeat)) return "auto.badRepeat";
  if (!isRunHour(schedule.hour)) return "auto.badHour";
  if (!isCalendarDay(schedule.day)) return "auto.badDate";
  const at = slotAt(schedule.day, schedule.hour);
  if (at.getTime() <= now.getTime()) return "auto.tooSoon";
  if (at.getTime() > now.getTime() + MAX_AUTO_AHEAD_DAYS * DAY_MS) return "auto.tooFar";
  return null;
}

/** A plan's name as kept: trimmed, blank as none. */
export function cleanPlanName(name: string | null | undefined): string | null {
  const trimmed = (name ?? "").replace(/\s+/g, " ").trim();
  return trimmed ? trimmed : null;
}

export function nameProblem(name: string | null | undefined): AutoPlanProblem | null {
  return [...(cleanPlanName(name) ?? "")].length > AUTO_NAME_MAX ? "auto.nameTooLong" : null;
}

/** The first hour a shopper is offered: the next whole hour, or 9 tomorrow when it is late. */
export function suggestedSlot(now: Date): { day: string; hour: number } {
  const here = slotOf(now);
  if (here.hour < 21) return { day: here.day, hour: here.hour + 1 };
  return { day: addDays(here.day, 1), hour: 9 };
}

/* ----------------------------------------------------------------- runs --- */

/** Why an item was left out of a run. */
export const LEFT_OUT_REASONS = ["priceRose", "soldOut", "unavailable", "notTaken"] as const;
export type LeftOutReason = (typeof LEFT_OUT_REASONS)[number];

/** What an item is when its run comes, read fresh. */
export type ItemAtRun = {
  /** Null when the product or its option is gone, or the shop no longer sells it. */
  priceNow: string | null;
  ceiling: string;
  quantity: number;
  /** How many could be ordered right now: the larger of the shelf and a pre-order allowance. */
  orderable: number;
  /** Whether the item's store takes the way the account pays. */
  storeTakesPayment: boolean;
};

/**
 * Whether one item goes in this run's order, or why not. In the order a
 * shopper would want to hear it: gone before sold out before dearer.
 */
export function judgeItem(item: ItemAtRun): LeftOutReason | null {
  if (item.priceNow === null) return "unavailable";
  if (item.orderable < item.quantity) return "soldOut";
  if (toFils(item.priceNow) > toFils(item.ceiling)) return "priceRose";
  if (!item.storeTakesPayment) return "notTaken";
  return null;
}

/** What a run did, for the plan's page. */
export const RUN_OUTCOMES = ["placed", "partial", "skipped", "refused"] as const;
export type AutoRunOutcome = (typeof RUN_OUTCOMES)[number];

/** A run's outcome from how many items went in and how many were left out. */
export function runOutcome(ordered: number, leftOut: number): AutoRunOutcome {
  if (ordered === 0) return "skipped";
  return leftOut > 0 ? "partial" : "placed";
}

/** Why a plan is waiting rather than running. */
export const AUTO_PAUSE_REASONS = ["byShopper", "noAddress", "noPayment"] as const;
export type AutoPauseReason = (typeof AUTO_PAUSE_REASONS)[number];

export const AUTO_STATUSES = ["active", "paused", "done"] as const;
export type AutoStatus = (typeof AUTO_STATUSES)[number];
