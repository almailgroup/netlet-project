/**
 * A list inside a sentence takes the page's own comma.
 *
 * The team page listed what a role opens as "الكتالوج, الطلبات, المال" — a
 * Latin comma in Arabic — and the payout run's skipped stores the other way,
 * "Acme، Gadget" in English. `Intl.ListFormat`'s Arabic "and" was not the
 * answer either: it joins the و to the next word, and a Latin store name read
 * "وGadget Hub". Found on the team page at 390 in Arabic.
 */
import { readFileSync, readdirSync } from "node:fs";
import path from "node:path";
import { describe, expect, it } from "vitest";
import { listText } from "./listText";

describe("a list in a sentence", () => {
  it("takes the page's comma", () => {
    expect(listText(["Catalogue", "Orders", "Money"], "en")).toBe("Catalogue, Orders, Money");
    expect(listText(["الكتالوج", "الطلبات", "المال"], "ar")).toBe("الكتالوج، الطلبات، المال");
    expect(listText(["Acme Home"], "ar")).toBe("Acme Home");
    expect(listText([], "en")).toBe("");
  });

  it("is never joined by hand where it is drawn", () => {
    const src = path.resolve(import.meta.dirname, "..");
    const found: string[] = [];
    const walk = (dir: string) => {
      for (const entry of readdirSync(dir, { withFileTypes: true })) {
        const full = path.join(dir, entry.name);
        if (entry.isDirectory()) walk(full);
        else if (entry.name.endsWith(".tsx")) {
          readFileSync(full, "utf8").split("\n").forEach((line, index) => {
            // A form's value (tags typed as "a, b") and a file picker's list are data, not words.
            if (/\.join\("[,،] "\)/.test(line) && !/tags|accept=/.test(line)) found.push(`${path.relative(src, full)}:${index + 1}`);
          });
        }
      }
    };
    walk(src);
    expect(found).toEqual([]);
  });
});
