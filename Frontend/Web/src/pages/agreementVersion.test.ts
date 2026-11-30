/**
 * The seller agreement's version is said as a date, in the page's language.
 *
 * It is the day the text changed, and three pages wrote it raw inside a
 * sentence — "I accept the NetLet seller agreement, version 2026-10-26." —
 * which on the Arabic /sell broke at its hyphen ("2026-10-" over "26."). The
 * application form, the agreement page and the applications desk say it as
 * the date it is. Found on /sell at 390 in Arabic.
 */
import { readFileSync } from "node:fs";
import { describe, expect, it } from "vitest";

const read = (path: string) => readFileSync(new URL(path, import.meta.url), "utf8");

describe("the agreement's version", () => {
  it("is formatted where a shopper accepts it", () => {
    expect(read("./Sell.tsx")).toMatch(/t\("sell\.agreementAccept", \{ version: formatDate\(`\$\{AGREEMENT_VERSION\}T12:00:00\+03:00`\) \}\)/);
  });

  it("is formatted on the agreement page", () => {
    const legal = read("./Legal.tsx");
    expect(legal).not.toMatch(/version: AGREEMENT_VERSION[ ,}]/);
    expect(legal).toMatch(/const version = formatDate\(`\$\{AGREEMENT_VERSION\}T12:00:00\+03:00`\);/);
  });

  it("is formatted on the applications desk", () => {
    expect(read("./admin/Applications.tsx")).toMatch(/t\("admin\.applicationAgreed", \{ version: formatDate\(`\$\{row\.agreementVersion\}T12:00:00\+03:00`\) \}\)/);
  });
});
