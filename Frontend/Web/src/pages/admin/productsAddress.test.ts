/**
 * The products list keeps its filters, its order and its page in the address.
 *
 * They lived in the page's state, so a store that sorted by lowest stock,
 * opened a product to restock it and pressed Back came back to every product,
 * recently changed, on page one — and a narrowed list could not be linked to.
 * Walked: sorted, filtered to live, searched, on page two, a product opened and
 * Back pressed, the address and the first row the same.
 */
import { readFileSync } from "node:fs";
import { describe, expect, it } from "vitest";

const page = readFileSync(new URL("./Products.tsx", import.meta.url), "utf8");

describe("the products list's address", () => {
  it("is where every filter, the order and the page are read from", () => {
    for (const key of ["status", "dept", "stock", "photos", "sort", "page", "q", "vendor"]) {
      expect(page, key).toContain(`.get("${key}")`);
    }
  });

  it("holds none of them in the page's state", () => {
    expect(page).not.toMatch(/const \[page, setPage\] = useState/);
    expect(page).not.toMatch(/useState<Filter>/);
    expect(page).not.toMatch(/useState<ProductSort>/);
    expect(page).not.toMatch(/const \[(department|stockFilter|photoFilter), /);
  });
});
