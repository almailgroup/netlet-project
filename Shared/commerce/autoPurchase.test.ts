import { describe, expect, it } from "vitest";
import {
  cleanPlanName,
  judgeItem,
  nameProblem,
  nextSlotAfter,
  resumeSlot,
  runOutcome,
  scheduleProblem,
  slotAt,
  slotOf,
  suggestedSlot,
} from "./autoPurchase.js";

describe("an hour is Kuwait's", () => {
  it("is that hour less three, in UTC", () => {
    expect(slotAt("2026-12-10", 9).toISOString()).toBe("2026-12-10T06:00:00.000Z");
    expect(slotAt("2026-12-10", 0).toISOString()).toBe("2026-12-09T21:00:00.000Z");
    expect(slotAt("2026-12-10", 23).toISOString()).toBe("2026-12-10T20:00:00.000Z");
  });

  it("reads back to the same day and hour", () => {
    for (const hour of [0, 1, 2, 3, 9, 20, 21, 23]) {
      expect(slotOf(slotAt("2026-03-01", hour))).toEqual({ day: "2026-03-01", hour });
    }
    /* 22:30 UTC is 01:30 the next morning in Kuwait. */
    expect(slotOf(new Date("2026-12-09T22:30:00Z"))).toEqual({ day: "2026-12-10", hour: 1 });
  });
});

describe("the next hour a plan runs", () => {
  const now = new Date("2026-12-10T06:05:00Z"); // 09:05 in Kuwait
  const due = slotAt("2026-12-10", 9);

  it("is none for a plan that runs once", () => {
    expect(nextSlotAfter(due, { repeat: "once", runHour: 9, anchorDay: 10 }, now)).toBeNull();
  });

  it("steps a day, a week, two weeks", () => {
    expect(nextSlotAfter(due, { repeat: "daily", runHour: 9, anchorDay: 10 }, now)?.toISOString()).toBe(slotAt("2026-12-11", 9).toISOString());
    expect(nextSlotAfter(due, { repeat: "weekly", runHour: 9, anchorDay: 10 }, now)?.toISOString()).toBe(slotAt("2026-12-17", 9).toISOString());
    expect(nextSlotAfter(due, { repeat: "biweekly", runHour: 9, anchorDay: 10 }, now)?.toISOString()).toBe(slotAt("2026-12-24", 9).toISOString());
  });

  it("keeps a monthly plan on its own day, the month's last where it has no such day", () => {
    const plan = { repeat: "monthly" as const, runHour: 8, anchorDay: 31 };
    const jan = slotAt("2027-01-31", 8);
    const feb = nextSlotAfter(jan, plan, jan);
    expect(feb && slotOf(feb)).toEqual({ day: "2027-02-28", hour: 8 });
    const mar = feb && nextSlotAfter(feb, plan, feb);
    expect(mar && slotOf(mar)).toEqual({ day: "2027-03-31", hour: 8 });
    const dec = slotAt("2026-12-31", 8);
    const next = nextSlotAfter(dec, plan, dec);
    expect(next && slotOf(next)).toEqual({ day: "2027-01-31", hour: 8 });
  });

  it("places one order after a missed fortnight, then the next hour still ahead", () => {
    const missed = slotAt("2026-11-20", 9);
    const next = nextSlotAfter(missed, { repeat: "daily", runHour: 9, anchorDay: 20 }, now);
    expect(next && slotOf(next)).toEqual({ day: "2026-12-11", hour: 9 });
  });

  it("an hour that has begun is behind, so today's run is not repeated", () => {
    const later = new Date("2026-12-10T06:00:00Z"); // exactly 09:00
    const next = nextSlotAfter(due, { repeat: "daily", runHour: 9, anchorDay: 10 }, later);
    expect(next && slotOf(next)).toEqual({ day: "2026-12-11", hour: 9 });
  });
});

describe("resuming", () => {
  const now = new Date("2026-12-10T06:05:00Z");

  it("keeps a slot still ahead", () => {
    const ahead = slotAt("2026-12-12", 9);
    expect(resumeSlot({ repeat: "daily", runHour: 9, anchorDay: 12, nextRunAt: ahead }, now)).toEqual(ahead);
  });

  it("moves a repeating plan to its next hour ahead", () => {
    const behind = slotAt("2026-12-01", 9);
    expect(slotOf(resumeSlot({ repeat: "weekly", runHour: 9, anchorDay: 1, nextRunAt: behind }, now)!)).toEqual({ day: "2026-12-15", hour: 9 });
  });

  it("leaves a one-off whose hour passed waiting for a new one", () => {
    expect(resumeSlot({ repeat: "once", runHour: 9, anchorDay: 1, nextRunAt: slotAt("2026-12-01", 9) }, now)).toBeNull();
    expect(resumeSlot({ repeat: "once", runHour: 9, anchorDay: 1, nextRunAt: null }, now)).toBeNull();
  });
});

describe("a schedule's problems", () => {
  const now = new Date("2026-12-10T06:05:00Z"); // 09:05 in Kuwait

  it("takes the next hour and refuses the one begun", () => {
    expect(scheduleProblem({ repeat: "once", day: "2026-12-10", hour: 10 }, now)).toBeNull();
    expect(scheduleProblem({ repeat: "once", day: "2026-12-10", hour: 9 }, now)).toBe("auto.tooSoon");
    expect(scheduleProblem({ repeat: "daily", day: "2026-12-09", hour: 20 }, now)).toBe("auto.tooSoon");
  });

  it("refuses what is not a repeat, an hour or a day", () => {
    expect(scheduleProblem({ repeat: "yearly", day: "2026-12-11", hour: 9 }, now)).toBe("auto.badRepeat");
    expect(scheduleProblem({ repeat: "once", day: "2026-12-11", hour: 24 }, now)).toBe("auto.badHour");
    expect(scheduleProblem({ repeat: "once", day: "2026-12-11", hour: 9.5 }, now)).toBe("auto.badHour");
    expect(scheduleProblem({ repeat: "once", day: "2026-02-31", hour: 9 }, now)).toBe("auto.badDate");
    expect(scheduleProblem({ repeat: "once", day: "11/12/2026", hour: 9 }, now)).toBe("auto.badDate");
  });

  it("refuses an hour more than ninety days ahead", () => {
    expect(scheduleProblem({ repeat: "once", day: "2027-03-09", hour: 9 }, now)).toBeNull();
    expect(scheduleProblem({ repeat: "once", day: "2027-03-11", hour: 9 }, now)).toBe("auto.tooFar");
  });

  it("names: blank is none, and a long one is refused", () => {
    expect(cleanPlanName("  Weekly   water ")).toBe("Weekly water");
    expect(cleanPlanName("   ")).toBeNull();
    expect(nameProblem("x".repeat(80))).toBeNull();
    expect(nameProblem("x".repeat(81))).toBe("auto.nameTooLong");
  });

  it("offers the next whole hour, or 9 tomorrow when it is late", () => {
    expect(suggestedSlot(now)).toEqual({ day: "2026-12-10", hour: 10 });
    expect(suggestedSlot(new Date("2026-12-10T19:30:00Z"))).toEqual({ day: "2026-12-11", hour: 9 }); // 22:30
    expect(scheduleProblem({ repeat: "once", ...suggestedSlot(now) }, now)).toBeNull();
  });
});

describe("an item at its run", () => {
  const base = { priceNow: "2.500", ceiling: "2.500", quantity: 2, orderable: 10, storeTakesPayment: true };

  it("goes in when it can be had at the price agreed or less", () => {
    expect(judgeItem(base)).toBeNull();
    expect(judgeItem({ ...base, priceNow: "2.000" })).toBeNull();
  });

  it("is left out, saying why, when it cannot", () => {
    expect(judgeItem({ ...base, priceNow: "2.501" })).toBe("priceRose");
    expect(judgeItem({ ...base, orderable: 1 })).toBe("soldOut");
    expect(judgeItem({ ...base, priceNow: null })).toBe("unavailable");
    expect(judgeItem({ ...base, storeTakesPayment: false })).toBe("notTaken");
    /* Gone before sold out before dearer. */
    expect(judgeItem({ ...base, priceNow: "9.000", orderable: 0 })).toBe("soldOut");
  });

  it("names a run by what went in", () => {
    expect(runOutcome(3, 0)).toBe("placed");
    expect(runOutcome(2, 1)).toBe("partial");
    expect(runOutcome(0, 3)).toBe("skipped");
  });
});
