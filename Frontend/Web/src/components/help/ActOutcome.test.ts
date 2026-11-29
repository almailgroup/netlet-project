/**
 * An act done from help hands the keyboard to what it says happened.
 *
 * Confirm on an act card (cancel the item, return it, buy it again) replaced
 * the whole card — the button the keyboard was on included — with a line
 * saying what happened, inserted as a status. Focus fell to the page's body
 * and a screen reader often said nothing. The line takes focus as it arrives,
 * which reads it out and keeps the keyboard where the shopper was.
 */
import { readFileSync } from "node:fs";
import { describe, expect, it } from "vitest";

const source = readFileSync(new URL("./SelfHelp.tsx", import.meta.url), "utf8");
const card = source.slice(source.indexOf("function ActCard("), source.indexOf("export function PersonCard("));

describe("an act's outcome", () => {
  it("reads the act card", () => {
    expect(card).toContain("setOutcome");
  });

  it("can take focus and takes it as it arrives", () => {
    expect(card).toMatch(/<p ref=\{said\} tabIndex=\{-1\} role="status"/);
    expect(card).toMatch(/useEffect\(\(\) => \{\s*if \(outcome\) said\.current\?\.focus\(\);\s*\}, \[outcome\]\);/);
  });
});
