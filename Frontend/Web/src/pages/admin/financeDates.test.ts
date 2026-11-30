/**
 * The finance page says its weeks and months as dates, in the page's language.
 *
 * The payouts table wrote each week as it is keyed — "2026-09-27" — and the
 * month table each month the same way — "2026-11" — on the English page and
 * the Arabic one alike, beside headings and notes in words. The week is a
 * Kuwaiti calendar day (`weekStartOf`), so it is formatted at noon in Kuwait;
 * the month is a UTC bucket, and the page says so, so it is formatted in UTC.
 * The seller agreement's version settled the rule (`agreementVersion.test.ts`).
 */
import { readFileSync } from "node:fs";
import { describe, expect, it } from "vitest";
import { monthLabel } from "@/hooks/useDateFormat";

const finance = readFileSync(new URL("./Finance.tsx", import.meta.url), "utf8");

describe("the finance page's dates", () => {
  it("draws a payout week as the day it starts", () => {
    expect(finance).not.toMatch(/(?<!\$)\{week\.weekStart\}/);
    expect(finance).toMatch(/formatDate\(`\$\{week\.weekStart\}T12:00:00\+03:00`\)/);
  });

  it("draws a month as its name and year", () => {
    expect(finance).not.toMatch(/>\{row\.month\}</);
    expect(finance).toMatch(/formatMonth\(row\.month\)/);
  });

  it("names a UTC month in either language", () => {
    expect(monthLabel("2026-11", false)).toBe("November 2026");
    expect(monthLabel("2026-01", false)).toBe("January 2026");
    expect(monthLabel("2026-11", true)).toMatch(/2026/);
    expect(monthLabel("2026-11", true)).not.toMatch(/[٠-٩]/);
    expect(monthLabel("2026-11", true)).not.toBe(monthLabel("2026-11", false));
  });

  it("leaves a key it cannot read as it is", () => {
    expect(monthLabel("nonsense", false)).toBe("nonsense");
  });
});
