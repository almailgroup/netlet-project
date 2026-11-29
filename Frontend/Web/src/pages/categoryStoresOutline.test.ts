/**
 * "Shop by store"'s outline holds its room only while there can be stores.
 *
 * On a subcategory with nothing on its shelf the outline stood 209px tall
 * over "This department is still being filled" and then vanished, so the
 * page jumped up (a layout shift of 0.12 at 1024 in both languages, the
 * mid-width browser sweep). No store sells what the shelf does not hold.
 */
import { readFileSync } from "node:fs";
import { describe, expect, it } from "vitest";

describe("a department page's stores outline", () => {
  it("is drawn only while the shelf is read or has something on it", () => {
    const source = readFileSync(new URL("./Category.tsx", import.meta.url), "utf8");
    expect(source).toMatch(/asksStores && subStores\.isLoading && \(isLoading \|\| inPage\.length > 0\)/);
  });
});
