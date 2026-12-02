/**
 * A portal list that opens a page of its own keeps where it was in the address.
 *
 * The products list keeps its filters, its order and its page there.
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
const read = (name: string) => readFileSync(new URL(`./${name}.tsx`, import.meta.url), "utf8");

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

/* The stores list opens a store, and the review queue, the stock page and the
   guides open a product or a guide: each came back to page one, and the stores
   to every store unsearched. */
describe("the other lists that open a page", () => {
  it("keep the stores list's status, search and page in the address", () => {
    const stores = read("Vendors");
    for (const key of ["status", "q", "page"]) expect(stores, key).toContain(`.get("${key}")`);
    expect(stores).not.toMatch(/const \[(page|filter), set\w+\] = useState/);
  });

  it("keep the review queue's, the stock page's and the guides' page there", () => {
    for (const name of ["Review", "Stock", "Guides"]) {
      const text = read(name);
      expect(text, name).toContain("useAddressPage()");
      expect(text, name).not.toMatch(/const \[page, setPage\] = useState/);
    }
  });
});
