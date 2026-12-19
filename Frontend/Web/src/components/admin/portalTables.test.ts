/**
 * A portal table keeps its words whole and scrolls.
 *
 * The portal's `<main>` lets any word break anywhere, so a long typed email
 * cannot push a phone's page sideways. A table inherited that too, and since
 * every column could then shrink to a letter, the commission table squeezed
 * into the phone instead of scrolling in its box: its Save button read one
 * letter a line ("ح ف ظ") and "Gadget Hub" broke as "Gadg / et / Hub".
 * Found on /admin/commission at 390 in Arabic.
 */
import { readdirSync, readFileSync } from "node:fs";
import { describe, expect, it } from "vitest";

describe("a portal table", () => {
  it("does not inherit the page's break-anywhere", () => {
    const css = readFileSync(new URL("../../index.css", import.meta.url), "utf8");
    expect(css).toMatch(/#admin-main table\s*\{[^}]*overflow-wrap:\s*normal/);
  });

  it("is inside the main that breaks anywhere", () => {
    const shell = readFileSync(new URL("./AdminShell.tsx", import.meta.url), "utf8");
    expect(shell).toMatch(/<main id="admin-main"[^>]*\[overflow-wrap:anywhere\]/);
  });
});

/*
 * A hidden label (`sr-only`, which is `position: absolute`) inside a sideways
 * scroller with no positioned ancestor takes the viewport as its containing
 * block, so the scroller cannot clip it and the whole page scrolls sideways:
 * the payouts table's "Not owed yet" pushed the Arabic page 23px at 390. Every
 * portal scroller is the positioned box itself.
 */
describe("the portal's sideways scrollers", () => {
  it("are each the positioned box a hidden label inside them is placed in", () => {
    const roots = ["../../pages/admin", "."].map(dir => new URL(`${dir}/`, import.meta.url));
    const found: string[] = [];
    let read = 0;
    for (const root of roots) {
      for (const name of readdirSync(root).filter(file => file.endsWith(".tsx"))) {
        const source = readFileSync(new URL(name, root), "utf8");
        for (const match of source.matchAll(/className=\{?[`"]([^`"]*overflow-x-auto[^`"]*)/g)) {
          read += 1;
          if (!/(^|\s)relative(\s|$)/.test(match[1])) found.push(`${name}: ${match[1].slice(0, 60)}`);
        }
      }
    }
    expect(read).toBeGreaterThanOrEqual(4);
    expect(found).toEqual([]);
  });
});

/*
 * A table that can scroll sideways on a phone is reached by the keyboard, or
 * its last columns are a pointer's alone (axe's scrollable-region-focusable):
 * the codes desk's gift cards, at 320 in English, scrolled with no way in.
 * A wrapper drawn only from `md` up (`hidden md:block`) is wide enough there.
 * Its name is not also a section's around it, or a screen reader meets two
 * landmarks of one name (axe's landmark-unique, which the first fix drew).
 */
describe("a portal table drawn on a phone", () => {
  it("is a named region the keyboard can reach", () => {
    const roots = ["../../pages/admin", "."].map(dir => new URL(`${dir}/`, import.meta.url));
    const found: string[] = [];
    let read = 0;
    for (const root of roots) {
      for (const name of readdirSync(root).filter(file => file.endsWith(".tsx"))) {
        const source = readFileSync(new URL(name, root), "utf8");
        for (const match of source.matchAll(/<div\b[^>]*tableClass\.wrap[^>]*>/g)) {
          read += 1;
          const tag = match[0];
          if (/hidden md:block/.test(tag)) continue;
          if (!/tabIndex=\{0\}/.test(tag) || !/role="region"/.test(tag) || !/aria-label(ledby)?=/.test(tag)) {
            found.push(`${name}: ${tag.slice(0, 90)}`);
          }
          const by = /aria-labelledby="([^"]+)"/.exec(tag)?.[1];
          if (by && new RegExp(`<section\\b[^>]*aria-labelledby="${by}"`).test(source)) {
            found.push(`${name}: a section is named by ${by} too`);
          }
        }
      }
    }
    expect(read).toBeGreaterThanOrEqual(8);
    expect(found).toEqual([]);
  });
});
