import { describe, expect, it } from "vitest";
import { appRouter } from "./index.js";
import { searchTermFrom } from "../../../Shared/commerce/browse.js";
import { MAX_SEARCH_TERM } from "../../../Shared/commerce/search.js";
import { MAX_ORDER_REFERENCE, orderFromAddress } from "../../../Shared/commerce/orderFilters.js";

type Schema = { safeParse: (value: unknown) => { success: boolean } };
const procedures = (appRouter as unknown as { _def: { procedures: Record<string, { _def: { inputs: Schema[] } }> } })._def.procedures;
const takes = (path: string, input: unknown) => procedures[path]._def.inputs[0].safeParse(input).success;

/* The page searches the term its address carries. The address kept 200
   characters and the search took 120, so a link pasted into the search box
   was refused as "not in the shape we expected" and the results page said
   it could not be loaded. One limit now, and this holds the two together. */
describe("the term a results page asks with", () => {
  const link = "https://www.example.com/dp/B0CXXXXXXX/ref=sr_1_1_sspa?crid=2ABCDEFGHIJKL&keywords=lamp&qid=1700000000&sprefix=lamp%2Caps%2C200";

  it("is one the search takes, however long the address's is", () => {
    for (const typed of [link, "x".repeat(3000), "desk lamp", `lamp${"\u0000"}`]) {
      const term = searchTermFrom(`?q=${encodeURIComponent(typed)}`);
      expect(term.length).toBeGreaterThan(0);
      expect(takes("search.products", { q: term }), typed.slice(0, 30)).toBe(true);
      expect(takes("search.refine", { query: term.padEnd(2, "x"), catalogTitles: ["Desk lamp"] }), typed.slice(0, 30)).toBe(true);
    }
  });

  it("is refused past the limit, so the limit is the server's own", () => {
    expect(takes("search.products", { q: "x".repeat(MAX_SEARCH_TERM) })).toBe(true);
    expect(takes("search.products", { q: "x".repeat(MAX_SEARCH_TERM + 1) })).toBe(false);
  });
});

/* The orders page opens the order its address names. What `orderFromAddress`
   lets through is what `orders.get` takes, so a made-up `?order=` is never a
   refused request. */
describe("the order an orders page asks about", () => {
  it("is one the server takes, at its own limit", () => {
    expect(takes("orders.get", { reference: orderFromAddress("x".repeat(MAX_ORDER_REFERENCE)) })).toBe(true);
    expect(takes("orders.get", { reference: "x".repeat(MAX_ORDER_REFERENCE + 1) })).toBe(false);
    expect(orderFromAddress("x".repeat(MAX_ORDER_REFERENCE + 1))).toBeNull();
  });
});
