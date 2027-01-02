import { describe, expect, it } from "vitest";
import {
  activeFilterCount,
  answersShown,
  applyFilters,
  brandPath,
  browse,
  categoryFromSlug,
  chipRows,
  categorySlug,
  clearFilterGroup,
  EMPTY_FILTERS,
  facetCounts,
  facetsFor,
  filterGroups,
  filtersFromSearch,
  panelGroups,
  priceBandValue,
  priceBandsOf,
  productsInCategory,
  searchFromFilters,
  searchTermFrom,
  sortProducts,
  type BrowseFilters,
} from "./browse.js";
import { filterFieldsFor } from "./filterFields.js";
import { withOwnFacts } from "./productFacts.js";
import { MAX_SEARCH_TERM, cleanSearchTerm } from "./search.js";
import type { Product, ProductVariant } from "./types.js";

const money = (amount: string) => ({ amount, currencyCode: "KWD" });

function variant(price: string, options: { was?: string; sold?: boolean } = {}): ProductVariant {
  return {
    id: `v-${price}-${options.was ?? ""}`,
    title: "Default Title",
    sku: null,
    price: money(price),
    compareAtPrice: options.was ? money(options.was) : null,
    availableForSale: options.sold !== true,
    selectedOptions: [],
  };
}

function product(overrides: Partial<Product> & { id: string }): Product {
  const variants = overrides.variants ?? [variant("10")];
  return {
    handle: overrides.id,
    title: overrides.id,
    description: "",
    descriptionHtml: "",
    productType: null,
    vendor: null,
    tags: [],
    attributes: [],
    images: [],
    options: [],
    priceRange: { min: variants[0].price, max: variants[0].price },
    ...overrides,
    variants,
  };
}

const catalog: Product[] = [
  product({
    id: "lamp",
    productType: "Home & Kitchen",
    vendor: "Lumen",
    variants: [variant("24.5", { was: "31" })],
    priceRange: { min: money("24.5"), max: money("24.5") },
    options: [{ name: "Colour", values: ["Silver", "Black"] }],
    attributes: [{ namespace: "reviews", key: "rating", label: "Rating", value: "4.6" }],
    tags: ["netlet express"],
  }),
  product({
    id: "kettle",
    productType: "Home & Kitchen",
    vendor: "Brew",
    variants: [variant("12")],
    priceRange: { min: money("12"), max: money("12") },
    options: [{ name: "Colour", values: ["Black"] }],
  }),
  product({
    id: "tv",
    productType: "Electronics",
    vendor: "Horizon",
    variants: [variant("129.5", { was: "200", sold: true })],
    priceRange: { min: money("129.5"), max: money("129.5") },
    attributes: [{ namespace: "reviews", key: "rating", label: "Rating", value: "3.2" }],
  }),
];

describe("category slugs", () => {
  it("makes a merchant's category name readable in a URL", () => {
    expect(categorySlug("Home & Kitchen")).toBe("home-and-kitchen");
    expect(categorySlug("Health & Nutrition")).toBe("health-and-nutrition");
    expect(categorySlug("Laptops & Desktops")).toBe("laptops-and-desktops");
  });

  it("resolves a slug back through the catalog rather than by inverting it", () => {
    const categories = ["Home & Kitchen", "Electronics"];
    expect(categoryFromSlug("home-and-kitchen", categories)).toBe("Home & Kitchen");
    expect(categoryFromSlug("electronics", categories)).toBe("Electronics");
  });

  it("falls back to everything for a slug nothing matches", () => {
    // A dead category link should show the catalog, not an empty page.
    expect(categoryFromSlug("typo", ["Electronics"])).toBe("all");
    expect(categoryFromSlug("all", ["Electronics"])).toBe("all");
    expect(categorySlug("!!!")).toBe("all");
  });
});

describe("category membership", () => {
  it("matches on product type or tag, so a curated tag behaves like a department", () => {
    expect(productsInCategory(catalog, "Home & Kitchen").map(p => p.id)).toEqual(["lamp", "kettle"]);
    expect(productsInCategory(catalog, "netlet express").map(p => p.id)).toEqual(["lamp"]);
    expect(productsInCategory(catalog, "all")).toHaveLength(3);
  });
});

describe("facets", () => {
  it("counts over the products given, not the whole catalog", () => {
    const facets = facetsFor(productsInCategory(catalog, "Home & Kitchen"));
    /* The store is the seller; a brand comes only from the product's own Brand row. */
    expect(facets.brands).toEqual([]);
    expect(facets.sellers).toEqual([
      { value: "Brew", count: 1 },
      { value: "Lumen", count: 1 },
    ]);
    expect(facets.categories).toEqual([{ value: "Home & Kitchen", count: 2 }]);
  });

  it("drops an option facet with only one value, which could not change anything", () => {
    const facets = facetsFor([catalog[1]]);
    expect(facets.options).toEqual([]);
  });

  it("keeps an option facet that can actually narrow, most common first", () => {
    const facets = facetsFor(catalog);
    expect(facets.options).toEqual([
      { name: "Colour", values: [{ value: "Black", count: 2 }, { value: "Silver", count: 1 }] },
    ]);
  });

  it("reports price bounds as whole units so a control can step over them", () => {
    expect(facetsFor(catalog).priceBounds).toEqual({ min: 12, max: 130 });
  });

  it("offers no price to narrow by when everything costs the same", () => {
    expect(facetsFor([catalog[0]]).priceBounds).toBeNull();
    expect(filterGroups(facetsFor([catalog[0]]), EMPTY_FILTERS).map(group => group.key)).not.toContain("price");
  });

  it("counts ratings cumulatively, since '4 and up' includes 5", () => {
    const facets = facetsFor(catalog);
    expect(facets.ratings).toEqual([
      { value: "4", count: 1 },
      { value: "3", count: 2 },
      { value: "2", count: 2 },
      { value: "1", count: 2 },
    ]);
  });

  it("drops a rating row that matches everything, which could not narrow", () => {
    // Both products are rated 4+, so every threshold would read the same and
    // ticking any of them would change nothing.
    const allHighlyRated = [catalog[0], { ...catalog[0], id: "lamp-2" }];
    expect(facetsFor(allHighlyRated).ratings).toEqual([]);
  });

  it("counts the three toggles", () => {
    const facets = facetsFor(catalog);
    expect({ inStock: facets.inStock, onOffer: facets.onOffer, express: facets.express })
      .toEqual({ inStock: 2, onOffer: 2, express: 1 });
  });
});

describe("filtering", () => {
  const withFilters = (patch: Partial<BrowseFilters>) => ({ ...EMPTY_FILTERS, ...patch });

  it("ORs values inside a facet and ANDs across facets", () => {
    // Either brand, but only the one that is in stock.
    const filters = withFilters({ sellers: ["Lumen", "Horizon"], inStock: true });
    expect(applyFilters(catalog, filters).map(p => p.id)).toEqual(["lamp"]);
  });

  it("filters on a merchant-configured option", () => {
    const filters = withFilters({ options: { Colour: ["Silver"] } });
    expect(applyFilters(catalog, filters).map(p => p.id)).toEqual(["lamp"]);
  });

  it("ignores an option entry with nothing selected", () => {
    expect(applyFilters(catalog, withFilters({ options: { Colour: [] } }))).toHaveLength(3);
  });

  it("bounds price inclusively at both ends", () => {
    expect(applyFilters(catalog, withFilters({ minPrice: 12, maxPrice: 24.5 })).map(p => p.id))
      .toEqual(["lamp", "kettle"]);
  });

  it("treats a rating threshold as 'and up', normalised to five", () => {
    expect(applyFilters(catalog, withFilters({ minRating: 4 })).map(p => p.id)).toEqual(["lamp"]);
    expect(applyFilters(catalog, withFilters({ minRating: 3 })).map(p => p.id)).toEqual(["lamp", "tv"]);
  });

  it("filters on offers and on express separately", () => {
    expect(applyFilters(catalog, withFilters({ onOffer: true })).map(p => p.id)).toEqual(["lamp", "tv"]);
    expect(applyFilters(catalog, withFilters({ express: true })).map(p => p.id)).toEqual(["lamp"]);
  });
});

describe("sorting", () => {
  it("leaves the merchant's own order alone for relevance", () => {
    expect(sortProducts(catalog, "relevance").map(p => p.id)).toEqual(["lamp", "kettle", "tv"]);
  });

  it("orders by price both ways", () => {
    expect(sortProducts(catalog, "price-low").map(p => p.id)).toEqual(["kettle", "lamp", "tv"]);
    expect(sortProducts(catalog, "price-high").map(p => p.id)).toEqual(["tv", "lamp", "kettle"]);
  });

  it("puts the deepest discount first, not merely the cheapest", () => {
    // The TV is 35% off and the lamp ~21%, though the lamp is far cheaper.
    expect(sortProducts(catalog, "discount").map(p => p.id)).toEqual(["tv", "lamp", "kettle"]);
  });

  it("orders by rating, falling back to price so the result is stable", () => {
    expect(sortProducts(catalog, "rating").map(p => p.id)).toEqual(["lamp", "tv", "kettle"]);
  });

  it("does not mutate the array it was given", () => {
    const original = catalog.map(p => p.id);
    sortProducts(catalog, "price-high");
    expect(catalog.map(p => p.id)).toEqual(original);
  });
});

describe("the whole pipeline", () => {
  it("narrows by category, then by filter, then orders", () => {
    const filters: BrowseFilters = { ...EMPTY_FILTERS, category: "Home & Kitchen", sort: "price-low" };
    expect(browse(catalog, filters).map(p => p.id)).toEqual(["kettle", "lamp"]);
  });
});

describe("filters in the URL", () => {
  it("leaves an untouched page with a clean query string", () => {
    expect(searchFromFilters(EMPTY_FILTERS)).toBe("");
  });

  it("round-trips every filter", () => {
    const filters: BrowseFilters = {
      category: "Electronics",
      brands: ["Samsung"],
      sellers: ["Lumen", "Brew"],
      speeds: ["same_day", "next_day"],
      options: { Colour: ["Silver", "Black"], "Ram Size": ["16 GB"] },
      specs: { storage: ["128", "256"], os: ["iOS"] },
      minPrice: 10,
      maxPrice: 250,
      minRating: 4,
      inStock: true,
      onOffer: true,
      express: true,
      sub: "phones",
      occasion: "back-to-school",
      sort: "price-high",
    };
    const restored = filtersFromSearch(searchFromFilters(filters), "Electronics");
    expect(restored).toEqual(filters);
  });

  it("namespaces options so a merchant option cannot collide with a reserved key", () => {
    const filters: BrowseFilters = { ...EMPTY_FILTERS, options: { sort: ["A"], brand: ["B"] } };
    const restored = filtersFromSearch(searchFromFilters(filters));
    expect(restored.options).toEqual({ sort: ["A"], brand: ["B"] });
    expect(restored.sort).toBe("relevance");
    expect(restored.brands).toEqual([]);
  });

  it("ignores values a hand-edited URL got wrong rather than rendering nothing", () => {
    const restored = filtersFromSearch("?sort=sideways&min=abc&max=-5&rating=");
    expect(restored.sort).toBe("relevance");
    expect(restored.minPrice).toBeNull();
    expect(restored.maxPrice).toBeNull();
    expect(restored.minRating).toBeNull();
  });
});

describe("a subcategory", () => {
  it("narrows to the products filed under it, and only a slug is read from the address", () => {
    const phone = product({ id: "phone", subcategory: "phones" });
    const case_ = product({ id: "case", subcategory: "accessories" });
    const unfiled = product({ id: "unfiled", subcategory: null });
    const only = (sub: string | null) => [phone, case_, unfiled].filter(product => applyFilters([product], { ...EMPTY_FILTERS, sub }).length);
    expect(only("phones")).toEqual([phone]);
    expect(only(null)).toEqual([phone, case_, unfiled]);
    expect(filtersFromSearch("?sub=phones").sub).toBe("phones");
    expect(filtersFromSearch("?sub=<script>").sub).toBeNull();
    expect(searchFromFilters({ ...EMPTY_FILTERS, sub: "phones", sort: "newest" })).toBe("?sub=phones&sort=newest");
  });

  it("is the page, not a filter: it is not counted", () => {
    expect(activeFilterCount({ ...EMPTY_FILTERS, sub: "phones" })).toBe(0);
  });
});

describe("activeFilterCount", () => {
  it("is zero for an untouched page and counts each selected value", () => {
    expect(activeFilterCount(EMPTY_FILTERS)).toBe(0);
    expect(activeFilterCount({
      ...EMPTY_FILTERS,
      brands: ["A", "B"],
      options: { Colour: ["Red"] },
      minPrice: 5,
      inStock: true,
    })).toBe(5);
  });

  // Sort is an ordering, not a narrowing: counting it would put a badge on a
  // page showing everything.
  it("does not count sort", () => {
    expect(activeFilterCount({ ...EMPTY_FILTERS, sort: "price-low" })).toBe(0);
  });
});

/* Requirement 3.4.20: a seller who is actually discounting comes first among
   equals — and only where the shopper has not asked for an order of their own. */
describe("discount placement", () => {
  const discounted = (id: string, price: string, was?: string) =>
    product({ id, variants: [variant(price, was ? { was } : {})] });

  it("lifts a discounting seller on the default view", () => {
    const page = browse([discounted("plain", "100.000"), discounted("cut", "60.000", "100.000")], EMPTY_FILTERS);
    expect(page.map(p => p.id)).toEqual(["cut", "plain"]);
  });

  /*
   * A "price low to high" that quietly puts discounters first is not price low
   * to high. The shopper's own choice wins outright.
   */
  it("does not touch an order the shopper asked for", () => {
    const page = browse(
      [discounted("cheap", "10.000"), discounted("cut", "60.000", "100.000")],
      { ...EMPTY_FILTERS, sort: "price-low" },
    );
    expect(page.map(p => p.id)).toEqual(["cheap", "cut"]);
  });
});

describe("brand, seller and delivery speed", () => {
  const branded = (id: string, brand: string, vendor: string, speed: Product["deliverySpeed"]) =>
    product({ id, vendor, deliverySpeed: speed, attributes: [{ namespace: "specs", key: "brand", label: "Brand", value: brand }] });
  const shelf = [
    branded("s26", "Samsung", "Phone store Hawally", "next_day"),
    branded("a56", "Samsung", "Gadget House", "two_to_four"),
    branded("pixel", "Google", "Gadget House", "same_day"),
  ];

  it("are three facets, not one", () => {
    const facets = facetsFor(shelf);
    expect(facets.brands).toEqual([{ value: "Samsung", count: 2 }, { value: "Google", count: 1 }]);
    expect(facets.sellers).toEqual([{ value: "Gadget House", count: 2 }, { value: "Phone store Hawally", count: 1 }]);
    /* Fastest first, whatever the counts. */
    expect(facets.speeds.map(entry => entry.value)).toEqual(["same_day", "next_day", "two_to_four"]);
  });

  it("each narrows by its own field", () => {
    expect(applyFilters(shelf, { ...EMPTY_FILTERS, brands: ["Samsung"] }).map(p => p.id)).toEqual(["s26", "a56"]);
    expect(applyFilters(shelf, { ...EMPTY_FILTERS, sellers: ["Gadget House"] }).map(p => p.id)).toEqual(["a56", "pixel"]);
    expect(applyFilters(shelf, { ...EMPTY_FILTERS, speeds: ["same_day", "next_day"] }).map(p => p.id)).toEqual(["s26", "pixel"]);
  });

  it("drops a speed a hand-edited URL invented", () => {
    expect(filtersFromSearch("?speed=same_day,teleport").speeds).toEqual(["same_day"]);
  });
});

describe("filter groups — the phone's chip row", () => {
  it("names each group that can narrow, offers, brand, price and department first", () => {
    const groups = filterGroups(facetsFor(catalog), EMPTY_FILTERS);
    expect(groups.map(group => group.key)).toEqual(["offers", "price", "category", "rating", "seller", "option:Colour"]);
    expect(groups.every(group => group.active === 0)).toBe(true);
  });

  it("leaves out a group that could change nothing", () => {
    /* One kettle: one seller, one colour, no saving, nothing to rate. */
    const keys = filterGroups(facetsFor([catalog[1]]), EMPTY_FILTERS).map(group => group.key);
    expect(keys).not.toContain("seller");
    expect(keys).not.toContain("offers");
    expect(keys).not.toContain("option:Colour");
  });

  it("counts what is ticked in each, and keeps a ticked group whatever the facets say", () => {
    const filters: BrowseFilters = {
      ...EMPTY_FILTERS,
      onOffer: true,
      express: true,
      sellers: ["Brew"],
      minPrice: 5,
      brands: ["Gone"],
      options: { Size: ["M"] },
    };
    const groups = filterGroups(facetsFor([catalog[1]]), filters);
    expect(groups).toEqual(expect.arrayContaining([
      { key: "offers", active: 2 },
      { key: "brand", active: 1 },
      { key: "price", active: 1 },
      { key: "seller", active: 1 },
      { key: "option:Size", active: 1 },
    ]));
  });

  it("clears one group and leaves the rest", () => {
    const filters: BrowseFilters = { ...EMPTY_FILTERS, onOffer: true, inStock: true, sellers: ["Brew"], options: { Colour: ["Black"], Size: ["M"] } };
    expect(clearFilterGroup(filters, "offers")).toEqual({ ...filters, onOffer: false, inStock: false });
    expect(clearFilterGroup(filters, "option:Colour").options).toEqual({ Size: ["M"] });
    expect(clearFilterGroup(filters, "seller").sellers).toEqual([]);
    expect(activeFilterCount(clearFilterGroup(filters, "price"))).toBe(activeFilterCount(filters));
  });
});

/* A link pasted into the search box is one word of well over a hundred
   characters. The address kept two hundred of them and the server took a
   hundred and twenty, so the results page said it could not be loaded. */
describe("the term an address carries", () => {
  const link = "https://www.example.com/dp/B0CXXXXXXX/ref=sr_1_1_sspa?crid=2ABCDEFGHIJKL&keywords=lamp&qid=1700000000&sprefix=lamp%2Caps%2C200";

  it("is cut to what the server takes, from its start", () => {
    expect(link.length).toBeGreaterThan(MAX_SEARCH_TERM);
    const term = searchTermFrom(`?q=${encodeURIComponent(link)}`);
    expect(term).toHaveLength(MAX_SEARCH_TERM);
    expect(link.startsWith(term)).toBe(true);
    expect(searchTermFrom("?q=desk%20lamp")).toBe("desk lamp");
  });

  it("carries no control character, which the API refuses whole", () => {
    expect(searchTermFrom("?q=%00")).toBe("");
    expect(searchTermFrom("?q=desk%00lamp%0A")).toBe("desk lamp");
  });

  it("never cuts a character in half", () => {
    const term = cleanSearchTerm("😀".repeat(100));
    expect(term.length).toBeLessThanOrEqual(MAX_SEARCH_TERM);
    expect([...term].every(character => character === "😀")).toBe(true);
  });
});

describe("a subcategory's own filters", () => {
  const phones = filterFieldsFor("electronics", "phones");
  const iphone = product({
    id: "iphone",
    productType: "Electronics",
    subcategory: "phones",
    vendor: "Gadget Hub",
    attributes: [
      { namespace: "spec", key: "os", label: "Operating system", value: "iOS" },
      { namespace: "spec", key: "network", label: "Network", value: "5g" },
    ],
    // Storage kept as variants, written with its unit.
    options: [{ name: "Capacity", values: ["128GB", "256 GB"] }, { name: "Colour", values: ["Black"] }],
  });
  const galaxy = product({
    id: "galaxy",
    productType: "Electronics",
    subcategory: "phones",
    vendor: "Acme",
    attributes: [
      { namespace: "spec", key: "storage", label: "Storage", value: "٢٥٦" },
      { namespace: "spec", key: "os", label: "Operating system", value: "Android" },
    ],
  });

  const keys = phones.map(field => field.key);
  const shelf = [iphone, galaxy].map(withOwnFacts);

  it("are the subcategory's own rows, every one, those that can narrow this page first", () => {
    expect(keys.slice(0, 5)).toEqual(["storage", "ram", "screen", "network", "colour"]);
    expect(keys.length).toBeGreaterThanOrEqual(12);
    const facets = facetsFor(shelf, phones);
    // Said here, by a row, an option or the name (an iPhone has Apple's chip); the rest keep the table's order after them.
    expect(facets.specs.slice(0, 5).map(spec => spec.field.key)).toEqual(["storage", "network", "colour", "os", "processor"]);
    expect(facets.specs.slice(5).map(spec => spec.field.key)).toEqual(keys.filter(key => !["storage", "network", "colour", "os", "processor"].includes(key)));
    // Even with nothing on the shelf, the filters are all there, in the table's order.
    expect(facetsFor([], phones).specs.map(spec => spec.field.key)).toEqual(keys);
    expect(filterGroups(facetsFor([], phones), EMPTY_FILTERS).filter(group => group.key.startsWith("spec:")).map(group => group.key))
      .toEqual(keys.map(key => `spec:${key}`));
    // One already ticked stays among the first, so its chip is not carried off by the tick.
    const ticked = filterGroups(facets, { ...EMPTY_FILTERS, specs: { ram: ["8"] } }).filter(group => group.key.startsWith("spec:"));
    expect(ticked.findIndex(group => group.key === "spec:ram")).toBeLessThan(6);
    expect(ticked.find(group => group.key === "spec:ram")?.active).toBe(1);
  });

  it("always offer the sizes a thing comes in, with how many here are each, then what sellers wrote themselves", () => {
    const facets = facetsFor(shelf, phones);
    const storage = facets.specs.find(spec => spec.field.key === "storage")!;
    expect(storage.values.map(entry => entry.value)).toEqual(storage.field.answers.map(answer => answer.value));
    expect(storage.values.filter(entry => entry.count)).toEqual([{ value: "128", count: 1 }, { value: "256", count: 2 }]);
    const odd = withOwnFacts(product({ id: "odd", productType: "Electronics", subcategory: "phones", attributes: [{ namespace: "spec", key: "storage", label: "Storage", value: "48 GB" }] }));
    const own = facetsFor([...shelf, odd], phones).specs.find(spec => spec.field.key === "storage")!;
    expect(own.values[own.values.length - 1]).toEqual({ value: "48", count: 1 });
    // The option read as Storage is not drawn as a chip of its own; Colour is the colour filter.
    expect(facets.options.map(option => option.name)).toEqual([]);
  });

  it("say how many an answer would leave with the other filters as they are", () => {
    const filters: BrowseFilters = { ...EMPTY_FILTERS, sellers: ["Acme"], specs: { storage: ["256"] } };
    const count = facetCounts(shelf, filters);
    // The other groups narrow it: Acme's phone is 256 GB alone.
    expect(count("spec:storage", "128")).toBe(0);
    expect(count("spec:storage", "256")).toBe(1);
    expect(count("spec:os", "iOS")).toBe(0);
    expect(count("spec:os", "Android")).toBe(1);
    // Its own group does not: ticking the other store adds to this one.
    expect(count("seller", "Gadget Hub")).toBe(1);
    expect(count("seller", "Acme")).toBe(1);
    expect(count("spec:nothing", "x")).toBe(0);
  });

  it("narrow by what a product says, row or option", () => {
    const filters: BrowseFilters = { ...EMPTY_FILTERS, specs: { storage: ["128"] } };
    expect(applyFilters(shelf, filters).map(p => p.id)).toEqual(["iphone"]);
    expect(applyFilters(shelf, { ...EMPTY_FILTERS, specs: { storage: ["256"], os: ["Android"] } }).map(p => p.id)).toEqual(["galaxy"]);
    // A product with no answers, or a filter nothing answers, narrows to nothing rather than to everything.
    expect(applyFilters([iphone], filters)).toEqual([]);
    expect(applyFilters(shelf, { ...EMPTY_FILTERS, specs: { nosuchrow: ["1"] } })).toEqual([]);
    expect(activeFilterCount({ ...EMPTY_FILTERS, specs: { storage: ["128", "256"], os: ["iOS"] } })).toBe(3);
    expect(clearFilterGroup({ ...EMPTY_FILTERS, specs: { storage: ["128"], os: ["iOS"] } }, "spec:storage").specs).toEqual({ os: ["iOS"] });
  });

  it("live in the address as spec.<key>, and only a row's key is read", () => {
    const query = searchFromFilters({ ...EMPTY_FILTERS, sub: "phones", specs: { storage: ["128", "256"] } });
    expect(query).toBe("?sub=phones&spec.storage=128%2C256");
    expect(filtersFromSearch(query).specs).toEqual({ storage: ["128", "256"] });
    expect(filtersFromSearch("?spec.%3Cb%3E=1&spec.os=iOS").specs).toEqual({ os: ["iOS"] });
  });
});

describe("the phone's two rows of chips", () => {
  const facets = facetsFor(catalog);
  const groups = filterGroups(facets, EMPTY_FILTERS);

  it("always has Store, Brand and Price below, in that order, whether or not they can narrow", () => {
    for (const page of ["department", "subcategory", "other"] as const) {
      expect(chipRows(groups, EMPTY_FILTERS, page).main.map(group => group.key)).toEqual(["seller", "brand", "price"]);
    }
    const nothing = filterGroups(facetsFor([]), EMPTY_FILTERS);
    expect(chipRows(nothing, { ...EMPTY_FILTERS, sellers: ["Acme"] }, "other").main).toEqual([
      { key: "seller", active: 1 },
      { key: "brand", active: 0 },
      { key: "price", active: 0 },
    ]);
  });

  it("leaves a department's top row to its subcategories, and gives a subcategory its own filters", () => {
    expect(chipRows(groups, EMPTY_FILTERS, "department").top).toEqual([]);
    const phones = filterGroups(facetsFor([], filterFieldsFor("electronics", "phones")), EMPTY_FILTERS);
    expect(chipRows(phones, EMPTY_FILTERS, "subcategory").top.map(group => group.key))
      .toEqual(filterFieldsFor("electronics", "phones").map(field => `spec:${field.key}`));
    // Elsewhere, the groups that are not the main three.
    const top = chipRows(groups, EMPTY_FILTERS, "other").top.map(group => group.key);
    expect(top).not.toContain("seller");
    expect(top).not.toContain("brand");
    expect(top).not.toContain("price");
  });
});

describe("the price bands", () => {
  const priced = (prices: number[]) => prices.map((price, index) => product({ id: `p${index}`, variants: [variant(String(price))], priceRange: { min: money(String(price)), max: money(String(price)) } }));

  it("are cut at round numbers where this shelf's own prices are", () => {
    expect(priceBandsOf(priced([140, 180, 210, 240, 280, 320, 390, 450, 620, 780]))).toEqual([
      { min: null, max: 200 }, { min: 200, max: 300 }, { min: 300, max: 500 }, { min: 500, max: null },
    ]);
    expect(priceBandsOf(priced([1.5, 2, 2.5, 3.9, 4.5, 6, 9.9]))).toEqual([
      { min: null, max: 2 }, { min: 2, max: 5 }, { min: 5, max: null },
    ]);
  });

  it("are left out for a handful of products or a shelf at one price", () => {
    expect(priceBandsOf(priced([5, 10, 20]))).toEqual([]);
    expect(priceBandsOf(priced([9, 9, 9, 9, 9, 9]))).toEqual([]);
    expect(priceBandsOf([])).toEqual([]);
  });

  it("count what the price boxes would show for the same two numbers", () => {
    const shelf = priced([140, 180, 200, 240, 280, 320, 390, 450, 620, 780]);
    const count = facetCounts(shelf, EMPTY_FILTERS);
    for (const band of priceBandsOf(shelf)) {
      const shown = applyFilters(shelf, { ...EMPTY_FILTERS, minPrice: band.min, maxPrice: band.max }).length;
      expect(count("price", priceBandValue(band))).toBe(shown);
      expect(shown).toBeGreaterThan(0);
    }
  });
});

describe("the counts beside the offers and the stars", () => {
  it("are what each would leave: offers asked together, stars from that many up", () => {
    const count = facetCounts(catalog, { ...EMPTY_FILTERS, inStock: true });
    const left = (patch: Partial<BrowseFilters>) => applyFilters(catalog, { ...EMPTY_FILTERS, inStock: true, ...patch }).length;
    expect(count("offers", "offer")).toBe(left({ onOffer: true }));
    expect(count("offers", "express")).toBe(left({ express: true }));
    expect(count("rating", "4")).toBe(left({ minRating: 4 }));
  });
});

describe("the filter panel", () => {
  const phones = filterFieldsFor("electronics", "phones");
  const phone = (id: string, storage: string, brand: string) => withOwnFacts(product({
    id, title: `Phone ${id}`, productType: "Electronics", subcategory: "phones", vendor: id === "a" ? "Acme" : "Hub",
    /* Two prices, or there is none to narrow by. */
    priceRange: { min: { amount: id === "a" ? "120.000" : "95.000", currencyCode: "KWD" }, max: { amount: "120.000", currencyCode: "KWD" } },
    attributes: [{ namespace: "spec", key: "storage", label: "Storage", value: storage }, { namespace: "spec", key: "brand", label: "Brand", value: brand }],
  }));
  const shelf = [phone("a", "128", "Samsung"), phone("b", "256", "Nokia")];

  it("lists the brand and the price, then the filters this page answers, and the unanswered ones last", () => {
    const facets = facetsFor(shelf, phones);
    const order = panelGroups(filterGroups(facets, EMPTY_FILTERS), facets).map(group => group.key);
    expect(order.slice(0, 3)).toEqual(["brand", "price", "spec:storage"]);
    expect(order.indexOf("seller")).toBeLessThan(order.indexOf("spec:ram"));
    expect(order[order.length - 1]).toBe("spec:waterresistant");
    // Nothing is left out or said twice.
    expect(order.slice().sort()).toEqual(filterGroups(facets, EMPTY_FILTERS).map(group => group.key).sort());
    // A ticked filter is never among the quiet ones.
    const ticked = { ...EMPTY_FILTERS, specs: { waterresistant: ["Yes"] } };
    expect(panelGroups(filterGroups(facets, ticked), facets).map(group => group.key).indexOf("spec:waterresistant")).toBeLessThan(5);
  });

  it("opens a long list on what is here and what is ticked, in the list's own order", () => {
    const values = ["a", "b", "c", "d", "e", "f"].map(value => ({ value, count: value === "e" || value === "c" ? 1 : 0 }));
    expect(answersShown(values, [], 3).map(entry => entry.value)).toEqual(["a", "c", "e"]);
    expect(answersShown(values, ["f"], 3).map(entry => entry.value)).toEqual(["c", "e", "f"]);
    expect(answersShown(values, [], 6)).toBe(values);
    // The ones nothing here has wait behind "Show all" once the list opens on a few.
    const many = ["a", "b", "c", "d", "e", "f", "g", "h"].map(value => ({ value, count: "bdfgh".includes(value) ? 1 : 0 }));
    expect(answersShown(many, [], 6).map(entry => entry.value)).toEqual(["b", "d", "f", "g", "h"]);
    // Ticking more than fit keeps every one of them in view.
    expect(answersShown(values, ["a", "b", "d", "f"], 3).map(entry => entry.value)).toEqual(["a", "b", "d", "f"]);
  });
});

describe("the newest first", () => {
  /** A product last changed on a day of November 2026. */
  const changed = (id: string, day: number) => product({ id, updatedAt: `2026-11-${String(day).padStart(2, "0")}T09:00:00.000Z` });

  it("puts the product changed last first, whatever order they came in", () => {
    const shelf = [changed("middle", 12), changed("oldest", 3), changed("latest", 28)];
    expect(sortProducts(shelf, "newest").map(item => item.id)).toEqual(["latest", "middle", "oldest"]);
  });

  /* The server already answers newest first; it was turned round, so "Newest
     first" and New arrivals opened on the oldest thing in the shop. */
  it("keeps the shop's own order where a product carries no date", () => {
    const shelf = [product({ id: "first" }), changed("second", 28), product({ id: "third" })];
    expect(sortProducts(shelf, "newest").map(item => item.id)).toEqual(["first", "second", "third"]);
  });
});

describe("a filter's words in the address", () => {
  const names = ["Marks & Spencer, Kuwait", "100% Cotton Co.", "%2C", "شركة أ، ب"];

  it("come back whole, a comma in a name included", () => {
    const filters: BrowseFilters = { ...EMPTY_FILTERS, brands: names, sellers: ["Al-Mulla, Sons"], options: { "Colour": ["Black, matte", "White"] }, specs: { colour: ["a,b"] } };
    const restored = filtersFromSearch(searchFromFilters(filters));
    expect(restored.brands).toEqual(names);
    expect(restored.sellers).toEqual(["Al-Mulla, Sons"]);
    expect(restored.options).toEqual({ Colour: ["Black, matte", "White"] });
    expect(restored.specs).toEqual({ colour: ["a,b"] });
  });

  it("reads a link made before a comma was written this way", () => {
    expect(filtersFromSearch("?brand=Samsung,Apple").brands).toEqual(["Samsung", "Apple"]);
    expect(filtersFromSearch("?brand=100%25%20Cotton").brands).toEqual(["100% Cotton"]);
  });

  it("opens a brand's own page by a name with a comma", () => {
    const path = brandPath("Acme, Inc.");
    expect(path.startsWith("/category/all?")).toBe(true);
    expect(filtersFromSearch(path.slice(path.indexOf("?"))).brands).toEqual(["Acme, Inc."]);
  });
});

describe("an address naming something every object has", () => {
  /* `?opt.constructor=x` read the object's own constructor as a list of values
     and the page fell over. */
  it.each(["?opt.constructor=x", "?opt.toString=x", "?opt.__proto__=x", "?spec.constructor=x"])("%s narrows to nothing rather than failing", search => {
    const filters = filtersFromSearch(search);
    const shelf = [product({ id: "one", facts: { storage: ["128"] } })];
    expect(applyFilters(shelf, filters)).toEqual([]);
    const groups = filterGroups(facetsFor(shelf, filterFieldsFor("electronics", "phones")), filters);
    expect(groups.reduce((total, group) => total + group.active, 0)).toBe(1);
    expect(activeFilterCount(filters)).toBe(1);
    const counts = facetCounts(shelf, filters);
    for (const group of groups) counts(group.key, "x");
    expect(filtersFromSearch(searchFromFilters(filters))).toEqual(filters);
  });
});
