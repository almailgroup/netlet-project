/**
 * A shop page's tab title is in the page's language.
 *
 * The title is what the browser's tab, a bookmark, the history and a screen
 * reader announcing a new page all say, and most shop pages wrote it as an
 * English literal or took the search engines' English one from `Shared/seo.ts`
 * as it was — so the Arabic site's tabs read "Your cart — NetLet", "Help —
 * NetLet", "Categories — NetLet". Found by reading every page's title on the
 * Arabic site. The server's head for crawlers stays as `Shared/seo.ts` writes it.
 */
import { readFileSync, readdirSync } from "node:fs";
import path from "node:path";
import { describe, expect, it } from "vitest";
import { withTitle } from "@/hooks/usePageMeta";

const pagesDir = path.resolve(import.meta.dirname, "../pages");
const pages = readdirSync(pagesDir).filter(name => name.endsWith(".tsx") && !name.endsWith(".test.tsx"));

const SEO_BUILDERS = ["homeMeta", "categoriesMeta", "storesMeta", "guidesMeta", "legalMeta", "departmentMeta", "refurbishedMeta"];

describe("a shop page's title", () => {
  it("reads every shop page", () => {
    expect(pages.length).toBeGreaterThan(20);
  });

  it("is never an English literal", () => {
    const literal: string[] = [];
    for (const name of pages) {
      const source = readFileSync(path.join(pagesDir, name), "utf8");
      if (/privatePageMeta\(\s*["'`]/.test(source)) literal.push(`${name}: privatePageMeta("…")`);
      if (/usePageMeta\(\s*\{\s*title:\s*["'`]/.test(source)) literal.push(`${name}: usePageMeta({ title: "…" })`);
    }
    expect(literal).toEqual([]);
  });

  it("takes the page's own words over a search engine's title", () => {
    const bare: string[] = [];
    for (const name of pages) {
      const source = readFileSync(path.join(pagesDir, name), "utf8");
      for (const builder of SEO_BUILDERS) {
        if (builder === "homeMeta") continue;
        const uses = source.match(new RegExp(`\\b${builder}\\(`, "g"))?.length ?? 0;
        const wrapped = source.match(new RegExp(`withTitle\\(\\s*${builder}\\(`, "g"))?.length ?? 0;
        if (uses > wrapped) bare.push(`${name}: ${builder}`);
      }
    }
    expect(bare).toEqual([]);
  });

  it("on the home page is the dictionary's own sentence", () => {
    const source = readFileSync(path.join(pagesDir, "Home.tsx"), "utf8");
    expect(source).toMatch(/usePageMeta\(\{ \.\.\.homeMeta\(SITE_URL\), title: t\("home\.pageTitle"\) \}\)/);
  });

  it("keeps the search engines' description and address and names the shop", () => {
    const meta = { title: "Categories — NetLet", description: "Every department", canonical: "https://netlet.net/categories", type: "website" as const };
    expect(withTitle(meta, "الأقسام")).toEqual({ ...meta, title: "الأقسام — NetLet" });
  });
});
