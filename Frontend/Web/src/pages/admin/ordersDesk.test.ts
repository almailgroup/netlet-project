/**
 * The orders desk (`/admin/orders`): its headings and its filters.
 *
 * An opened order's "Items" and "Report damage" were third-level headings
 * straight under the page's title, which axe reports as a skipped level
 * (`heading-order`) on every opened order — never seen by the portal's sweep,
 * which loads pages and opens nothing. Found by the desk's own walk.
 */
import { describe, expect, it } from "vitest";
import { readFileSync } from "node:fs";

const source = readFileSync(new URL("./Orders.tsx", import.meta.url), "utf8");

describe("the orders desk", () => {
  it("puts what an opened order holds one level under the page's title", () => {
    expect(source).not.toMatch(/<h3\b/);
    expect(source).toMatch(/<h2[^>]*>\{t\("admin\.orderLines"\)\}<\/h2>/);
  });

  it("keeps the stage and the search in the address, replaced rather than pushed", () => {
    expect(source).toMatch(/navigate\(`\/admin\/orders\$\{tail \? `\?\$\{tail\}` : ""\}`, \{ replace: true \}\)/);
  });
});
