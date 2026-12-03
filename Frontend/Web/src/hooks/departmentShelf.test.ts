/**
 * A department's page asks the server for that department's shelf.
 *
 * It asked for the shop's newest hundred products and kept the department's
 * among them in the browser, so on a shop of a thousand a department showed
 * only what happened to be among the newest hundred across every department —
 * Electronics with fifty-two products on the server showed a handful. The app
 * always asked for the department (`collectionHandle`), so the two disagreed.
 */
import { readFileSync } from "node:fs";
import path from "node:path";
import { describe, expect, it } from "vitest";
import { departmentShelfInput } from "./useCatalog";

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
    expect(read("../pages/Category.tsx")).toMatch(/useDepartmentShelf\(/);
    expect(read("useCatalog.ts")).toMatch(/useDepartmentShelf[\s\S]*departmentShelfInput\(slug/);
    const routeData = read("../lib/routeData.ts");
    expect(routeData).toMatch(/departmentShelfInput\(/);
    expect(routeData).not.toMatch(/catalogInput\(DEPARTMENT_SHELF/);
    // The page and the first visit both send the address's subcategory.
    expect(read("../pages/Category.tsx")).toMatch(/useDepartmentShelf\(slug, refurbished, addressSub\)/);
    expect(routeData).toMatch(/get\("sub"\)/);
  });
});
