/**
 * Every portal search box that asks the server asks once typing pauses.
 *
 * Nine of them asked on every letter: "wireless earbuds" was sixteen requests,
 * sixteen function calls on Vercel, and the three product pickers that kept no
 * previous answer emptied their list between letters. `usePausedSearch` is the
 * one pause; a box that narrows only what the page already holds, or asks on
 * Enter, is named below with why.
 */
import { readdirSync, readFileSync } from "node:fs";
import path from "node:path";
import { describe, expect, it } from "vitest";

const ROOTS = ["../../pages/admin", "../../components/admin"].map(dir => path.resolve(import.meta.dirname, dir));

/* Narrows what the page already holds, so there is nothing to ask. */
const LOCAL = new Set(["ProductViews.tsx"]);
/* Asks when the search is sent, not as it is typed. */
const ON_ENTER = new Set(["Invoices.tsx"]);
/* The box itself (`SearchBox`): the page that draws it decides when to ask. */
const THE_BOX = new Set(["ui.tsx"]);

describe("the portal's search boxes", () => {
  it("ask the server once typing pauses", () => {
    const boxes: string[] = [];
    const asking: string[] = [];
    for (const root of ROOTS) {
      for (const name of readdirSync(root).filter(file => file.endsWith(".tsx"))) {
        const source = readFileSync(path.join(root, name), "utf8");
        if (!source.includes('type="search"') && !source.includes("<SearchBox")) continue;
        boxes.push(name);
        if (LOCAL.has(name) || ON_ENTER.has(name) || THE_BOX.has(name)) continue;
        if (!/usePausedSearch\(|SEARCH_PAUSE_MS/.test(source)) asking.push(name);
      }
    }
    expect(boxes.length).toBeGreaterThanOrEqual(11);
    expect(asking).toEqual([]);
  });
});
