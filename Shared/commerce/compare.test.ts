import { describe, expect, it } from "vitest";
import { cheapest, cleanCompared, comparedFromLink, comparePath, compareRows, compareSuggestions, MAX_COMPARE, rowDiffers, withCompared } from "./compare.js";
import { specifications } from "./specifications.js";
import type { Product, ProductAttribute } from "./types.js";

/* The iPhone's CompareTests and Android's CompareRulesTest are these cases. */
const spec = (key: string, label: string, value: string): ProductAttribute => ({ namespace: "spec", key, label, value });
const product = (id: string, over: Partial<Product> = {}): Product => ({
  id, handle: `p-${id}`, title: `Product ${id}`, description: "", descriptionHtml: "", productType: "Electronics", vendor: "Acme", vendorBadges: [], tags: [],
  attributes: [], images: [], media: [], options: [], variants: [],
  priceRange: { min: { amount: "10.000", currencyCode: "KWD" }, max: { amount: "10.000", currencyCode: "KWD" } },
  ...over,
} as unknown as Product);
const at = (amount: string) => ({ min: { amount, currencyCode: "KWD" }, max: { amount, currencyCode: "KWD" } });

describe("which products are compared", () => {
  it("adds one at the end, and one already there changes nothing", () => {
    const one = withCompared([], product("1")).list;
    expect(withCompared(one, product("2")).list.map(entry => entry.id)).toEqual(["1", "2"]);
    expect(withCompared(one, product("1"))).toEqual({ list: one, full: false });
  });

  it("starts a new comparison for another kind of thing", () => {
    const phones = withCompared(withCompared([], product("1")).list, product("2")).list;
    expect(withCompared(phones, product("9", { productType: "Style" })).list).toEqual([{ id: "9", kind: "Style" }]);
  });

  it("refuses a fifth rather than dropping one the shopper chose", () => {
    let list = withCompared([], product("1")).list;
    for (const id of ["2", "3", "4"]) list = withCompared(list, product(id)).list;
    expect(list).toHaveLength(MAX_COMPARE);
    expect(withCompared(list, product("5"))).toEqual({ list, full: true });
  });

  it("reads back only what is well formed, once each, of one kind", () => {
    expect(cleanCompared([{ id: "1", kind: "Electronics" }, { id: "1", kind: "Electronics" }, { id: "2", kind: "Style" }, { id: 3 }, null, { id: "4", kind: "Electronics" }]).map(entry => entry.id)).toEqual(["1", "4"]);
    expect(cleanCompared("x")).toEqual([]);
  });

  it("writes and reads its link", () => {
    expect(comparePath(["12", "40"])).toBe("/compare?ids=12,40");
    expect(comparePath([])).toBe("/compare");
    expect(comparedFromLink("12,40,12, 7 ,<b>,1,2,3")).toEqual(["12", "40", "7", "1"]);
    expect(comparedFromLink(null)).toEqual([]);
  });

  it("offers the same kind alone, never one already there", () => {
    const offered = compareSuggestions([product("1")], [product("1"), product("2"), product("3", { productType: "Style" }), product("2"), product("4")]);
    expect(offered.map(entry => entry.id)).toEqual(["2", "4"]);
    /* A phone beside a phone before a phone beside headphones. */
    const phone = { subcategory: "phones" };
    expect(compareSuggestions([product("1", phone)], [product("2", { subcategory: "audio" }), product("3", phone), product("4")]).map(entry => entry.id)).toEqual(["3", "2", "4"]);
  });
});

describe("the rows", () => {
  it("puts one row's answers side by side by the department's own name and unit", () => {
    const rows = compareRows([
      product("1", { attributes: [spec("ram", "Ram Size", "12"), spec("colour", "Colour", "Blue")] }),
      product("2", { attributes: [spec("ram", "Memory (GB)", "12GB")] }),
    ]);
    const memory = rows.find(row => row.key === "ram")!;
    expect(memory).toEqual({ key: "ram", label: "Memory", values: ["12 GB", "12 GB"], differs: false });
    expect(rows.find(row => row.values.includes("Blue"))).toMatchObject({ values: ["Blue", null], differs: true });
  });

  it("keeps a row no schema knows, by the seller's label whatever its case", () => {
    const rows = compareRows([product("1", { attributes: [spec("x1", "Box Contents", "Cable")] }), product("2", { attributes: [spec("y2", "box contents", "Case")] })]);
    expect(rows).toEqual([{ key: "own:box contents", label: "Box Contents", values: ["Cable", "Case"], differs: true }]);
  });

  it("leads with the options, and joins an answer given twice", () => {
    const rows = compareRows([
      product("1", { options: [{ name: "Size", values: ["S", "M"] }], attributes: [spec("x", "Fit", "Loose"), spec("y", "Fit", "Long")] }),
      product("2", { options: [{ name: "size", values: ["M"] }] }),
    ]);
    expect(rows[0]).toMatchObject({ label: "Size", values: ["S, M", "M"], differs: true });
    expect(rows[1]).toMatchObject({ label: "Fit", values: ["Loose, Long", null] });
  });

  it("names a row in Arabic on the Arabic page, as the product page does", () => {
    const one = product("1", { attributes: [spec("ram", "Ram Size", "12")] });
    expect(compareRows([one], { arabic: true })[0].label).toBe(specifications(one, { arabic: true }).rows[0].label);
    expect(compareRows([one], { arabic: true })[0].label).toBe("الذاكرة");
  });

  it("counts a missing answer as a difference, and spacing and case as none", () => {
    expect(rowDiffers(["12 GB", "12gb"])).toBe(false);
    expect(rowDiffers(["12 GB", null])).toBe(true);
  });

  it("names the cheapest, and nobody when they cost the same", () => {
    expect(cheapest([product("1", { priceRange: at("30.000") }), product("2", { priceRange: at("9.500") }), product("3", { priceRange: at("9.500") })])).toEqual([1, 2]);
    expect(cheapest([product("1"), product("2")])).toEqual([]);
    expect(cheapest([product("1")])).toEqual([]);
  });
});
