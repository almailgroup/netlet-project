/**
 * The phone's floating buy bar never cuts its price.
 *
 * The price was `truncate` beside Add to cart and Buy now, and on the Arabic
 * page their longer words left it "39.900 …", the currency lost (a product page
 * at 390). It breaks between the figure and the currency now when short of
 * room (the formatter's non-breaking space opened), as the app's bar keeps its
 * price whole.
 */
import { readFileSync } from "node:fs";
import { describe, expect, it } from "vitest";

describe("the phone's buy bar", () => {
  it("draws its price whole", () => {
    const source = readFileSync(new URL("./ProductDetail.tsx", import.meta.url), "utf8");
    const start = source.indexOf("function StickyBuyBar(");
    const bar = source.slice(start, source.indexOf("\n}\n", start));
    const price = /<p className="([^"]*)">\{price\.replace\(\/\[\\u00a0\\u202f\]\/g, " "\)\}<\/p>/.exec(bar)?.[1] ?? "";
    expect(price).not.toBe("");
    expect(price).not.toMatch(/\btruncate\b/);
  });
});

describe("the cart's and checkout's floating bars", () => {
  /* The same `truncate` round a total beside one button: a large total at
     320 ("1,234.500 د.ك.") beside "Checkout (3)" would lose its currency. */
  for (const page of ["Cart.tsx", "Checkout.tsx"]) {
    it(`${page} draws its total whole`, () => {
      const source = readFileSync(new URL(`./${page}`, import.meta.url), "utf8");
      const start = source.indexOf("<PhoneActionBar");
      const bar = source.slice(start, source.indexOf("</PhoneActionBar>", start));
      expect(bar).toMatch(/\.replace\(\/\[\\u00a0\\u202f\]\/g, " "\)/);
      expect(bar).not.toMatch(/\btruncate\b/);
    });
  }
});
