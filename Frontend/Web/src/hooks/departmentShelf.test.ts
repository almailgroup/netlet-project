/**
 * A department's page asks the server for that department's shelf.
 *
 * It asked for the shop's newest hundred products and kept the department's
 * among them in the browser, so on a shop of a thousand a department showed
 * only what happened to be among the newest hundred across every department —
 * Electronics with fifty-two products on the server showed a handful. The app
 * always asked for the department (`collectionHandle`), so the two disagreed.
 *
 * And the Deals page, a season's and a brand's narrowed that same hundred in
 * the browser, so on a shop of nine hundred a saving older than the newest
 * hundred was on no page at all, and a brand whose products were all older
 * said "no products match" over a tile that had counted them.
 */
import { readFileSync } from "node:fs";
import path from "node:path";
import { describe, expect, it } from "vitest";
import { browseShelfInputs, departmentShelfInput, shelfAddressOf } from "./useCatalog";

describe("a department's shelf", () => {
  it("asks for the department by its address, and the whole shop otherwise", () => {
    expect(departmentShelfInput("electronics", "en", false)).toEqual({ first: 100, locale: "en", collectionHandle: "electronics" });
    expect(departmentShelfInput("beauty", "ar", true)).toEqual({ first: 100, locale: "ar", condition: "refurbished", collectionHandle: "beauty" });
    // Everything, a department the shop does not show and a merchant's own type read the whole shop.
    expect(departmentShelfInput("all", "en", false)).toEqual({ first: 100, locale: "en" });
    expect(departmentShelfInput("grocery", "en", false)).toEqual({ first: 100, locale: "en" });
    expect(departmentShelfInput("health-and-nutrition", "en", false)).toEqual({ first: 100, locale: "en" });
  });

  it("asks for a subcategory over its department's whole shelf, and only one the department has", () => {
    expect(departmentShelfInput("electronics", "en", false, "phones")).toEqual({ first: 100, locale: "en", collectionHandle: "electronics", subcategory: "phones" });
    // Not a subcategory of Electronics, none named, or the refurbished section: the department alone.
    expect(departmentShelfInput("electronics", "en", false, "skincare")).toEqual({ first: 100, locale: "en", collectionHandle: "electronics" });
    expect(departmentShelfInput("electronics", "en", false, null)).toEqual({ first: 100, locale: "en", collectionHandle: "electronics" });
    expect(departmentShelfInput("electronics", "en", true, "phones")).toEqual({ first: 100, locale: "en", condition: "refurbished", collectionHandle: "electronics" });
    expect(departmentShelfInput("all", "en", false, "phones")).toEqual({ first: 100, locale: "en" });
  });

  it("is what the page asks and what the first visit fetches before the page's code arrives", () => {
    const read = (file: string) => readFileSync(path.resolve(import.meta.dirname, file), "utf8");
    // One reader of the address and one question made of it, asked by both.
    expect(read("../pages/Category.tsx")).toMatch(/useBrowseShelf\(shelfAddressOf\(slug, refurbished, queryString, onSearchPage\)\)/);
    // The browser's own address, never wouter's `useSearch`, which has decoded it once: a brand's escaped comma came apart.
    expect(read("../pages/Category.tsx")).toMatch(/setQueryString\(window\.location\.search\)/);
    expect(read("useCatalog.ts")).toMatch(/useBrowseShelf[\s\S]*browseShelfInputs\(address, locale\)/);
    const routeData = read("../lib/routeData.ts");
    expect(routeData).toMatch(/browseShelfInputs\(shelfAddressOf\(/);
    expect(routeData).not.toMatch(/catalogInput\(DEPARTMENT_SHELF/);
  });
});

describe("a page about more than a department", () => {
  const asks = (slug: string, search: string, refurbished = false, onSearchPage = false) =>
    browseShelfInputs(shelfAddressOf(slug, refurbished, search, onSearchPage), "en");

  it("asks for a department's subcategory from its address", () => {
    expect(asks("electronics", "?sub=phones")).toEqual({ page: { first: 100, locale: "en", collectionHandle: "electronics", subcategory: "phones" }, narrowed: null });
    expect(asks("electronics", "")).toEqual({ page: { first: 100, locale: "en", collectionHandle: "electronics" }, narrowed: null });
  });

  it("asks for the shop's savings on the Deals page, and for a brand among them when one is ticked", () => {
    expect(asks("all", "?offer=1")).toEqual({ page: { first: 100, locale: "en", onOffer: true }, narrowed: null });
    expect(asks("all", "?offer=1&brand=Sony")).toEqual({
      page: { first: 100, locale: "en", onOffer: true },
      narrowed: { first: 100, locale: "en", onOffer: true, brands: ["Sony"] },
    });
    // The page searches itself, so its shelf is still every saving.
    expect(asks("all", "?offer=1&q=lamp").page).toEqual({ first: 100, locale: "en", onOffer: true });
  });

  it("asks what the whole shelf holds of a brand or a saving ticked in a department", () => {
    expect(asks("electronics", "?offer=1")).toEqual({
      page: { first: 100, locale: "en", collectionHandle: "electronics" },
      narrowed: { first: 100, locale: "en", collectionHandle: "electronics", onOffer: true },
    });
    expect(asks("all", "?brand=Sony").narrowed).toEqual({ first: 100, locale: "en", brands: ["Sony"] });
    // A comma of a brand's own is part of its name, not the end of it (`brandPath`).
    expect(asks("all", "?brand=Dolce%252C%20Co").narrowed).toEqual({ first: 100, locale: "en", brands: ["Dolce, Co"] });
  });

  it("asks for what the stores tagged for a season", () => {
    expect(asks("all", "?occasion=ramadan").page).toEqual({ first: 100, locale: "en", occasions: ["ramadan"] });
  });

  it("asks nothing more of the shelf behind a search", () => {
    for (const [slug, search, onSearchPage] of [["all", "?q=phone&brand=Sony&offer=1", true], ["electronics", "?q=phone&brand=Sony", false]] as const) {
      const { page, narrowed } = asks(slug, search, false, onSearchPage);
      expect(narrowed).toBeNull();
      expect(page).not.toHaveProperty("onOffer");
    }
  });
});
