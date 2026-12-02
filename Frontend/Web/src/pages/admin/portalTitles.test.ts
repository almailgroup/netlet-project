/**
 * A portal page's tab title is in the page's language.
 *
 * Every portal page wrote its title as an English literal
 * (`usePageMeta(privatePageMeta("Returns"))`), so the Arabic portal's tabs,
 * bookmarks and history read "Returns — NetLet": the shop's fault
 * (`pageTitles.test.ts`), found again by reading the Arabic portal's tabs.
 * Each page names a dictionary key through `usePortalTitle`, the key its menu
 * link or heading uses.
 */
import { readFileSync, readdirSync } from "node:fs";
import path from "node:path";
import { describe, expect, it } from "vitest";
import { en, ar } from "@shared/i18n/everyMessage";

const dir = import.meta.dirname;
const pages = readdirSync(dir).filter(name => name.endsWith(".tsx") && !name.endsWith(".test.tsx"));

describe("a portal page's title", () => {
  it("reads every portal page", () => {
    expect(pages.length).toBeGreaterThan(40);
  });

  it("is never an English literal", () => {
    const literal = pages.filter(name => /privatePageMeta\(\s*["'`]|usePageMeta\(\s*\{\s*title:\s*["'`]/.test(readFileSync(path.join(dir, name), "utf8")));
    expect(literal).toEqual([]);
  });

  it("is a key in both languages, on every page", () => {
    const missing: string[] = [];
    for (const name of pages) {
      const found = /usePortalTitle\("([^"]+)"\)/.exec(readFileSync(path.join(dir, name), "utf8"));
      if (!found) missing.push(`${name}: no usePortalTitle`);
      else if (!(found[1] in en) || !(found[1] in ar)) missing.push(`${name}: ${found[1]}`);
    }
    expect(missing).toEqual([]);
  });
});
