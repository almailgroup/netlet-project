import { readFileSync } from "node:fs";
import path from "node:path";
import { describe, expect, it } from "vitest";

/* "Buy someone a gift" is the Wishlists tab's first card, on the owner's word
   ("put the buy someone a gift field at the top"): it followed the tiles, so
   with Private open it sat under the private lists and read as part of them. */
const read = (file: string) => readFileSync(path.resolve(import.meta.dirname, file), "utf8");

describe("the gift finder leads the Wishlists tab", () => {
  it("comes before the intro and the Public and Private tiles for somebody signed in", () => {
    const source = read("WishlistManager.tsx");
    const finder = source.indexOf('aria-labelledby="find-a-list"');
    expect(finder).toBeGreaterThan(0);
    expect(source.indexOf('wish.intro" : "wish.switchedOff"')).toBeGreaterThan(finder);
    expect(source.indexOf("wish-tile-${kind}")).toBeGreaterThan(finder);
    expect(source.match(/aria-labelledby="find-a-list"/g)).toHaveLength(1);
  });

  it("comes before the sign-in for a guest", () => {
    const source = read("../../pages/Saved.tsx");
    const finder = source.indexOf('aria-labelledby="find-a-list"');
    expect(finder).toBeGreaterThan(0);
    expect(source.indexOf('title={t("wish.guestTitle")}')).toBeGreaterThan(finder);
  });
});
