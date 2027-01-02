/**
 * Browsing a category: what can be filtered, and what filtering does.
 *
 * Kept here, pure and tested, for the same reason as the rest of
 * `Shared/commerce` — the page that renders a facet list should not also be
 * the thing that decides what a facet is. It means a filter can be proved
 * correct against a catalog fixture rather than by clicking one.
 *
 * The facets are derived from the catalog rather than declared. A storefront
 * that hard-codes "Ram Size" has a filter that is wrong for shoes; one that
 * reads the product options a merchant actually configured has the right
 * filters for whatever they sell, on the day they add it. Every facet also
 * carries a count, because a filter that leads to an empty page is worse than
 * no filter at all.
 */
import { isExpressEligible, productStars } from "./productDetail.js";
import { isOccasionProduct, occasionFromSlug } from "./occasions.js";
import type { Product } from "./types.js";
import { withPlacement } from "./placement.js";
import { DELIVERY_SPEEDS, type DeliverySpeed } from "./deliverySpeed.js";
import type { FilterField } from "./filterFields.js";
import { brandOf, cleanSearchTerm } from "./search.js";

/* The search itself lives in `search.ts`; re-exported for the callers that
   have always taken it from here. */
export { matchesSearch, rankBySearch, correctionFor } from "./search.js";

export type BrowseSort = "relevance" | "price-low" | "price-high" | "discount" | "rating" | "newest";

export const BROWSE_SORTS: BrowseSort[] = ["relevance", "price-low", "price-high", "discount", "rating", "newest"];

export type BrowseFilters = {
  /** Merchant product type, or "all". */
  category: string;
  /** The maker, from the product's own Brand row. */
  brands: string[];
  /** The store selling it. "Brand" used to mean this, which is not what a shopper ticking "Samsung" means. */
  sellers: string[];
  /** How soon it ships, by the seller's own band. */
  speeds: DeliverySpeed[];
  /** Selected values per product option, e.g. { Colour: ["Charcoal"] }. */
  options: Record<string, string[]>;
  /**
   * Selected answers per filter of a subcategory's own, by the row's key —
   * `{ storage: ["128", "256"] }` (`subcategoryFields.ts`), each a value of
   * `filterFields.ts`' answers and matched against `Product.facts`.
   */
  specs: Record<string, string[]>;
  minPrice: number | null;
  maxPrice: number | null;
  /** Minimum star rating, e.g. 4 for "4 and up". */
  minRating: number | null;
  inStock: boolean;
  onOffer: boolean;
  express: boolean;
  /**
   * One of the department's subcategories, by slug (`?sub=`), or null for
   * the whole department. The page it names rather than a facet that narrows
   * it, so it is not counted among the filters and "Clear all" keeps it.
   */
  sub: string | null;
  /**
   * An occasion's shelf, by slug (`?occasion=`): the products the stores
   * tagged for it (`Shared/commerce/occasions.ts`). The page it names, like a
   * subcategory, so it is not counted among the filters and "Clear all"
   * keeps it.
   */
  occasion: string | null;
  sort: BrowseSort;
};

export const EMPTY_FILTERS: BrowseFilters = {
  category: "all",
  brands: [],
  sellers: [],
  speeds: [],
  options: {},
  specs: {},
  minPrice: null,
  maxPrice: null,
  minRating: null,
  inStock: false,
  onOffer: false,
  express: false,
  sub: null,
  occasion: null,
  sort: "relevance",
};

/* --------------------------------------------------------------- slugs --- */

/**
 * A category name as it appears in a URL.
 *
 * Product types are merchant-written — "Home & Kitchen", "Health & Nutrition" —
 * and percent-encoding them produces a link nobody can read or trust. The slug
 * is lossy on purpose; `categoryFromSlug` resolves it back against the catalog
 * rather than trying to invert it.
 */
export function categorySlug(category: string): string {
  return category
    .toLowerCase()
    .replace(/&/g, " and ")
    .replace(/[^a-z0-9]+/g, "-")
    .replace(/^-+|-+$/g, "") || "all";
}

/** The product type a slug refers to, or "all" when nothing matches. */
export function categoryFromSlug(slug: string, categories: string[]): string {
  if (!slug || slug === "all") return "all";
  return categories.find((category) => categorySlug(category) === slug) ?? "all";
}

/**
 * Every department a slug may name: NetLet's own, whether or not anything is
 * on their shelves yet, and any product type a merchant typed.
 *
 * Resolving against the catalog alone is what sent `/category/home-and-kitchen`
 * to "2 results for All products": a department with nothing in it was not a
 * product type of anything, so the slug matched nothing and fell back to the
 * whole shop. A department exists before its first product does.
 */
export function knownCategories(departmentNames: readonly string[], products: Product[]): string[] {
  const types = products.map((product) => product.productType).filter((type): type is string => Boolean(type));
  return Array.from(new Set([...departmentNames, ...types]));
}

/* --------------------------------------------------------------- search --- */

/**
 * The query-string key a search term travels under. Not a facet: it narrows
 * whatever department the page is showing, and `/search` is that page for the
 * whole catalog.
 */
export const SEARCH_PARAM = "q";

/** Where a search for this term lands: the ordinary results page, not a model. */
export function searchPath(term: string): string {
  const trimmed = term.trim();
  return trimmed ? `/search?${SEARCH_PARAM}=${encodeURIComponent(trimmed)}` : "/search";
}

/** The term in a query string, as the search takes it (`cleanSearchTerm`), or "". */
export function searchTermFrom(search: string): string {
  const params = new URLSearchParams(search.startsWith("?") ? search.slice(1) : search);
  return cleanSearchTerm(params.get(SEARCH_PARAM) ?? "");
}

/** The query string for these filters with a search term kept beside them. */
export function searchWithTerm(filters: BrowseFilters, term: string): string {
  const query = searchFromFilters(filters);
  const trimmed = term.trim();
  if (!trimmed) return query;
  const param = `${SEARCH_PARAM}=${encodeURIComponent(trimmed)}`;
  return query ? `${query}&${param}` : `?${param}`;
}

/* -------------------------------------------------------------- helpers --- */

function priceOf(product: Product): number {
  return Number(product.priceRange.min.amount);
}

function isAvailable(product: Product): boolean {
  return product.variants.some((variant) => variant.availableForSale);
}

/**
 * A saving the shop may advertise on any variant. Exported because the home
 * page's deal shelves and the personal deals rail ask the same question, and
 * `compareAtPrice` is already null unless the store's permit allows it now.
 */
export function isOnOffer(product: Product): boolean {
  return product.variants.some((variant) => variant.compareAtPrice !== null);
}

/** How deep the best discount on a product goes, as a fraction. */
function discountOf(product: Product): number {
  let best = 0;
  for (const variant of product.variants) {
    const was = Number(variant.compareAtPrice?.amount ?? 0);
    const now = Number(variant.price.amount);
    if (was > now && was > 0) best = Math.max(best, (was - now) / was);
  }
  return best;
}

function ratingOf(product: Product): number {
  const rating = productStars(product);
  if (!rating) return 0;
  // Normalised to five, so a store publishing out of ten still sorts sanely.
  return (rating.value / rating.scaleMax) * 5;
}

/** What the product answers one of its subcategory's filters with; the key may come out of an address. */
const factsOf = (product: Product, key: string): string[] => (product.facts && Object.hasOwn(product.facts, key) ? product.facts[key] : []) ?? [];

/** Every option value a product offers, as "Option:Value" pairs. */
function optionPairs(product: Product): [string, string][] {
  return product.options.flatMap((option) =>
    option.values.map((value) => [option.name, value] as [string, string]),
  );
}

/* --------------------------------------------- a subcategory's own rows --- */

/*
 * What a product says for a subcategory's filters is worked out on the server
 * and comes with it (`Product.facts`, `productFacts.ts`): the seller's rows,
 * the variants' options and the name, read once by one rule. This file is in
 * the first download of every page and the rule's words are not, so nothing
 * here reads a specification itself.
 */

/** A name compared as a seller might have spelled it: case and spaces aside. */
function foldName(name: string): string {
  return name.trim().toLowerCase().replace(/\s+/g, " ");
}

/** Whether a variant option is one of these fields, and so drawn as it. */
function optionIsField(name: string, fields: FilterField[]): boolean {
  const folded = foldName(name);
  return fields.some(field => [field.key, field.label, field.labelAr, ...(field.aliases ?? [])].some(other => foldName(other) === folded));
}

/**
 * A filter's answers as its page lists them: the ones it always offers first,
 * in their own order and with nothing where no product has them, so "512 GB"
 * is there to look for on a day nobody sells one; then whatever else sellers
 * wrote, numbers rising and words by how common they are.
 */
function specAnswers(field: FilterField, found: FacetValue[]): FacetValue[] {
  const counts = new Map(found.map(entry => [entry.value, entry.count]));
  const standard = field.answers.map(answer => ({ value: answer.value, count: counts.get(answer.value) ?? 0 }));
  const own = found.filter(entry => !field.answers.some(answer => answer.value === entry.value));
  const numeric = own.length > 0 && own.every(entry => /^\d+(\.\d+)?$/.test(entry.value));
  return [...standard, ...(numeric ? own.sort((left, right) => Number(left.value) - Number(right.value)) : own)];
}

/* ---------------------------------------------------------- price bands --- */

/** A stretch of prices, both ends in it; null for an open end. */
export type PriceBand = { min: number | null; max: number | null };

const PRICE_LADDER = [1, 2, 3, 5, 10, 15, 20, 30, 50, 75, 100, 150, 200, 300, 500, 750, 1000, 1500, 2000, 3000, 5000];
/** Fewer products than this are a list, not something to cut into bands. */
const PRICE_BAND_FLOOR = 5;

const inBand = (price: number, band: PriceBand) =>
  (band.min === null || price >= band.min) && (band.max === null || price <= band.max);

/**
 * The price bands a page offers, from its own prices: round numbers near a
 * fifth, two, three and four fifths of the way up the shelf, so each band
 * holds something and none holds nearly everything. Laptops are cut at
 * hundreds and phone cases at one and three dinars, without a table saying
 * so. None for a handful of products or a shelf at one price.
 */
export function priceBandsOf(products: Product[]): PriceBand[] {
  const prices = products.map(priceOf).filter(price => Number.isFinite(price)).sort((left, right) => left - right);
  if (prices.length < PRICE_BAND_FLOOR) return [];
  const cuts: number[] = [];
  for (const share of [0.2, 0.4, 0.6, 0.8]) {
    const price = prices[Math.min(prices.length - 1, Math.floor(share * prices.length))];
    const nearest = PRICE_LADDER.reduce((best, step) => (Math.abs(step - price) < Math.abs(best - price) ? step : best), PRICE_LADDER[0]);
    if (nearest > prices[0] && nearest < prices[prices.length - 1] && !cuts.includes(nearest)) cuts.push(nearest);
  }
  if (!cuts.length) return [];
  const bands: PriceBand[] = [{ min: null, max: cuts[0] }];
  for (let index = 0; index < cuts.length - 1; index += 1) bands.push({ min: cuts[index], max: cuts[index + 1] });
  bands.push({ min: cuts[cuts.length - 1], max: null });
  return bands.filter(band => prices.some(price => inBand(price, band)));
}

/** A band as `facetCounts` is asked about it. */
export const priceBandValue = (band: PriceBand): string => `${band.min ?? ""}-${band.max ?? ""}`;

/* --------------------------------------------------------------- facets --- */

/**
 * Whether a facet's values can change what is shown: two or more, or one that
 * not every product carries — "Samsung (2)" on a page of five narrows to two.
 */
export function facetNarrows(values: FacetValue[], total: number): boolean {
  return values.length > 1 || (values.length === 1 && values[0].count < total);
}

export type FacetValue = { value: string; count: number };
export type OptionFacet = { name: string; values: FacetValue[] };
/** One filter of a subcategory's own, with its answers and how many products have each. */
export type SpecFacet = {
  field: FilterField;
  values: FacetValue[];
  /** Ticking something in it would change the page. */
  narrows: boolean;
};

export type Facets = {
  /** How many products the facets were counted over, so a page can tell whether one value narrows anything. */
  total: number;
  categories: FacetValue[];
  brands: FacetValue[];
  sellers: FacetValue[];
  speeds: FacetValue[];
  options: OptionFacet[];
  /**
   * The subcategory's own filters, every one of them whether or not anything
   * on the page says it yet — on the owner's word, "it should show all the
   * filters for mobile phones" — the ones that can narrow this page first and
   * the table's own order otherwise. Empty outside a subcategory.
   */
  specs: SpecFacet[];
  /** Absent when nothing is priced or everything costs the same: a price nobody can narrow by is not a filter. */
  priceBounds: { min: number; max: number } | null;
  priceBands: PriceBand[];
  ratings: FacetValue[];
  inStock: number;
  onOffer: number;
  express: number;
};

function tally(values: string[]): FacetValue[] {
  const counts = new Map<string, number>();
  for (const value of values) counts.set(value, (counts.get(value) ?? 0) + 1);
  return Array.from(counts.entries())
    .map(([value, count]) => ({ value, count }))
    .sort((left, right) => right.count - left.count || left.value.localeCompare(right.value));
}

/** The filters that can change this page before the ones nothing here answers yet; each half keeps its order. */
const usableFirst = (specs: SpecFacet[]): SpecFacet[] => [...specs.filter(spec => spec.narrows), ...specs.filter(spec => !spec.narrows)];

/**
 * What can be filtered, given these products.
 *
 * Counts are over the products passed in, so a page that has already narrowed
 * by category shows how many of *those* are Sony rather than how many exist in
 * the whole catalog — which is what a shopper reads the number as.
 *
 * A facet with only one value is dropped: offering "Brand: Sony (12)" on a page
 * where every product is a Sony is a control that cannot change anything.
 */
export function facetsFor(products: Product[], fields: FilterField[] = []): Facets {
  const optionValues = new Map<string, string[]>();
  for (const product of products) {
    for (const [name, value] of optionPairs(product)) {
      // A product with nothing to choose has no option dimensions at all, so
      // there is no placeholder name to skip here — see optionsFromVariants.
      if (!name) continue;
      /* An option one of the page's fields reads is that field's filter, not a second chip. */
      if (optionIsField(name, fields)) continue;
      optionValues.set(name, [...(optionValues.get(name) ?? []), value]);
    }
  }

  const prices = products.map(priceOf).filter((price) => Number.isFinite(price));

  return {
    total: products.length,
    categories: tally(products.map((p) => p.productType).filter((t): t is string => Boolean(t))),
    brands: tally(products.map(brandOf).filter((b): b is string => Boolean(b))),
    sellers: tally(products.map((p) => p.vendor).filter((v): v is string => Boolean(v))),
    /* In the bands' own order, fastest first, rather than by count. */
    speeds: tally(products.map((p) => p.deliverySpeed).filter((v): v is DeliverySpeed => Boolean(v)))
      .sort((left, right) => DELIVERY_SPEEDS.indexOf(left.value as DeliverySpeed) - DELIVERY_SPEEDS.indexOf(right.value as DeliverySpeed)),
    options: Array.from(optionValues.entries())
      .map(([name, values]) => ({ name, values: tally(values) }))
      .filter((facet) => facet.values.length > 1)
      .sort((left, right) => left.name.localeCompare(right.name)),
    specs: usableFirst(fields.map((field) => {
      const found = tally(products.flatMap((product) => factsOf(product, field.key)));
      return { field, values: specAnswers(field, found), narrows: facetNarrows(found, products.length) };
    })),
    priceBounds: new Set(prices).size > 1 ? { min: Math.floor(Math.min(...prices)), max: Math.ceil(Math.max(...prices)) } : null,
    priceBands: priceBandsOf(products),
    // Cumulative — "4 and up" includes the fives — and dropped when the
    // threshold matches everything on the page. A row that cannot remove a
    // single product is a control that looks like it does something.
    ratings: [4, 3, 2, 1]
      .map((threshold) => ({ value: String(threshold), count: products.filter((p) => ratingOf(p) >= threshold).length }))
      .filter((entry) => entry.count > 0 && entry.count < products.length),
    inStock: products.filter(isAvailable).length,
    onOffer: products.filter(isOnOffer).length,
    express: products.filter(isExpressEligible).length,
  };
}

/* ---------------------------------------------------------------- apply --- */

/** Products in `category`, before any of the sidebar's filters are applied. */
export function productsInCategory(products: Product[], category: string): Product[] {
  if (category === "all") return products;
  return products.filter(
    (product) => product.productType === category || product.tags.includes(category),
  );
}

/**
 * The sidebar's filters, applied.
 *
 * Values within one facet are OR-ed and separate facets are AND-ed, which is
 * what a shopper means by ticking "Sony" and "Philips" under Brand while also
 * ticking "In stock": either brand, but in stock.
 */
export function applyFilters(products: Product[], filters: BrowseFilters): Product[] {
  return products.filter((product) => {
    if (filters.brands.length) {
      const brand = brandOf(product);
      if (!(brand && filters.brands.includes(brand))) return false;
    }
    if (filters.sellers.length && !(product.vendor && filters.sellers.includes(product.vendor))) return false;
    if (filters.speeds.length && !(product.deliverySpeed && filters.speeds.includes(product.deliverySpeed))) return false;

    for (const [name, wanted] of Object.entries(filters.options)) {
      if (!wanted.length) continue;
      const has = optionPairs(product).some(([optionName, value]) => optionName === name && wanted.includes(value));
      if (!has) return false;
    }

    for (const [key, wanted] of Object.entries(filters.specs ?? {})) {
      if (!wanted.length) continue;
      /* A key nothing answers narrows to nothing, never to everything. */
      if (!factsOf(product, key).some((value) => wanted.includes(value))) return false;
    }

    const price = priceOf(product);
    if (filters.minPrice !== null && price < filters.minPrice) return false;
    if (filters.maxPrice !== null && price > filters.maxPrice) return false;

    if (filters.minRating !== null && ratingOf(product) < filters.minRating) return false;
    if (filters.inStock && !isAvailable(product)) return false;
    if (filters.onOffer && !isOnOffer(product)) return false;
    if (filters.express && !isExpressEligible(product)) return false;
    if (filters.sub && product.subcategory !== filters.sub) return false;
    if (filters.occasion) {
      const occasion = occasionFromSlug(filters.occasion);
      /* A slug naming no occasion narrows to nothing, never to everything. */
      if (!occasion || !isOccasionProduct(product, occasion)) return false;
    }

    return true;
  });
}

/**
 * Sorted for display.
 *
 * "Relevance" keeps catalog order — the merchant's own arrangement — rather
 * than inventing a score from data we do not have. Every other order falls back
 * to price so the result is stable rather than dependent on array order.
 *
 * "Newest" is the day the product was last changed, which is the order the
 * server answers in already — so a list whose products carry no date (a demo
 * catalogue, an answer from before the date was sent) keeps the order it came
 * in. It was turned round here, and "Newest first" opened on the oldest.
 *
 * **Discount placement applies to relevance and to nothing else** (3.4.20).
 * A seller who is actually discounting comes first among equals on the default
 * view; the moment a shopper picks an order of their own, their choice wins
 * outright. A "price low to high" that quietly puts discounters first is not
 * price low to high, and a shop where promotion beats what somebody asked for
 * is an advert.
 */
export function sortProducts(products: Product[], sort: BrowseSort): Product[] {
  const sorted = products.slice();
  switch (sort) {
    case "price-low":
      return sorted.sort((a, b) => priceOf(a) - priceOf(b));
    case "price-high":
      return sorted.sort((a, b) => priceOf(b) - priceOf(a));
    case "discount":
      return sorted.sort((a, b) => discountOf(b) - discountOf(a) || priceOf(a) - priceOf(b));
    case "rating":
      return sorted.sort((a, b) => ratingOf(b) - ratingOf(a) || priceOf(a) - priceOf(b));
    case "newest":
      return sorted.every(product => product.updatedAt)
        ? sorted.sort((a, b) => Date.parse(b.updatedAt!) - Date.parse(a.updatedAt!))
        : sorted;
    default:
      return withPlacement(sorted);
  }
}

/** Category, then filters, then order — the whole pipeline in one call. */
export function browse(products: Product[], filters: BrowseFilters): Product[] {
  return sortProducts(applyFilters(productsInCategory(products, filters.category), filters), filters.sort);
}

/** How many filters are on, for the "clear all" affordance and the badge. */
export function activeFilterCount(filters: BrowseFilters): number {
  return (
    filters.brands.length +
    filters.sellers.length +
    filters.speeds.length +
    Object.values(filters.options).reduce((total, values) => total + values.length, 0) +
    Object.values(filters.specs ?? {}).reduce((total, values) => total + values.length, 0) +
    (filters.minPrice !== null || filters.maxPrice !== null ? 1 : 0) +
    (filters.minRating !== null ? 1 : 0) +
    Number(filters.inStock) +
    Number(filters.onOffer) +
    Number(filters.express)
  );
}

/* --------------------------------------------------------------- counts --- */

/** What a product answers for one group, as the group's values. */
function valuesIn(product: Product, key: FilterGroupKey): string[] {
  const one = (value: string | null | undefined) => (value ? [value] : []);
  switch (key) {
    case "brand": return one(brandOf(product));
    case "seller": return one(product.vendor);
    case "speed": return one(product.deliverySpeed);
    case "category": return one(product.productType);
    case "rating": return [1, 2, 3, 4].filter(stars => ratingOf(product) >= stars).map(String);
    case "offers": case "price": return [];
    default:
      if (key.startsWith("spec:")) return factsOf(product, key.slice("spec:".length));
      return optionPairs(product).filter(([name]) => name === key.slice("option:".length)).map(([, value]) => value);
  }
}

export type FacetCounts = (key: FilterGroupKey, value: string) => number;

/**
 * How many products an answer would leave, given everything ticked in the
 * *other* groups — what the number beside it means to somebody reading it.
 * With Samsung ticked, "256 GB (4)" is four Samsungs; and the brands' own
 * counts are still every brand's, since another tick there adds to the first.
 * Counted over the whole page it said 31 beside an answer that led to
 * nothing. The offers are the exception, being asked together: "On offer"
 * with "In stock" ticked is what is both.
 *
 * `products` is what `facetsFor` was given. Each group is worked out the first
 * time it is asked about.
 */
export function facetCounts(products: Product[], filters: BrowseFilters): FacetCounts {
  const groups = new Map<FilterGroupKey, Map<string, number>>();
  const shelves = new Map<FilterGroupKey, Product[]>();
  const shelf = (key: FilterGroupKey) => {
    const known = shelves.get(key);
    if (known) return known;
    const left = applyFilters(products, clearFilterGroup(filters, key));
    shelves.set(key, left);
    return left;
  };
  return (key, value) => {
    if (key === "offers") {
      const asked = value === "stock" ? { inStock: true } : value === "offer" ? { onOffer: true } : { express: true };
      return applyFilters(products, { ...filters, ...asked }).length;
    }
    if (key === "price") {
      const [min, max] = value.split("-").map(end => (end === "" ? null : Number(end)));
      return shelf(key).filter(product => inBand(priceOf(product), { min, max })).length;
    }
    let counted = groups.get(key);
    if (!counted) {
      counted = new Map(tally(shelf(key).flatMap(product => valuesIn(product, key))).map(entry => [entry.value, entry.count]));
      groups.set(key, counted);
    }
    return counted.get(value) ?? 0;
  };
}

/* --------------------------------------------------------------- groups --- */

/** A group of filters: what one chip in the phone's row names and its sheet draws. */
export type FilterGroupKey = "offers" | "brand" | "price" | "category" | "rating" | "seller" | "speed" | `spec:${string}` | `option:${string}`;

export type FilterGroup = { key: FilterGroupKey; active: number };

/**
 * The groups that can narrow this page, in the phone's chip order — offers,
 * brand, price and department first, as the owner's reference has them, then
 * rating, seller, delivery speed and the merchants' own options — each with
 * how many of its values are ticked. A group is there when ticking it could
 * change something (`facetNarrows`, the sidebar's rule) or when something in
 * it is already ticked, so a chip never vanishes from under a shopper who has
 * just used it. The sidebar asks the same question, so a chip never names a
 * group its sheet does not draw. The app's `FilterGroups` is this, rule for
 * rule.
 */
export function filterGroups(facets: Facets, filters: BrowseFilters): FilterGroup[] {
  const narrows = (count: number) => count > 0 && count < facets.total;
  const groups: FilterGroup[] = [];
  const offers = Number(filters.inStock) + Number(filters.onOffer) + Number(filters.express);
  if (offers || narrows(facets.inStock) || narrows(facets.onOffer) || narrows(facets.express)) {
    groups.push({ key: "offers", active: offers });
  }
  if (filters.brands.length || facetNarrows(facets.brands, facets.total)) {
    groups.push({ key: "brand", active: filters.brands.length });
  }
  const priced = filters.minPrice !== null || filters.maxPrice !== null;
  if (priced || facets.priceBounds) groups.push({ key: "price", active: priced ? 1 : 0 });
  if (facets.categories.length > 1) groups.push({ key: "category", active: 0 });
  if (filters.minRating !== null || facets.ratings.length) {
    groups.push({ key: "rating", active: filters.minRating !== null ? 1 : 0 });
  }
  if (filters.sellers.length || facetNarrows(facets.sellers, facets.total)) {
    groups.push({ key: "seller", active: filters.sellers.length });
  }
  if (filters.speeds.length || facetNarrows(facets.speeds, facets.total)) {
    groups.push({ key: "speed", active: filters.speeds.length });
  }
  /* A subcategory's own filters, every one, so its page shows them all; the
     ones that can narrow it, and any already ticked, first. */
  const first = facets.specs.filter(spec => spec.narrows || filters.specs?.[spec.field.key]?.length);
  const specKeys = [...first, ...facets.specs.filter(spec => !first.includes(spec))].map(spec => spec.field.key);
  for (const key of Object.keys(filters.specs ?? {})) {
    if (filters.specs[key]?.length && !specKeys.includes(key)) specKeys.push(key);
  }
  for (const key of specKeys) {
    groups.push({ key: `spec:${key}`, active: filters.specs?.[key]?.length ?? 0 });
  }
  const optionNames = [...facets.options.map(option => option.name)];
  for (const name of Object.keys(filters.options)) {
    if (filters.options[name].length && !optionNames.includes(name)) optionNames.push(name);
  }
  for (const name of optionNames) {
    groups.push({ key: `option:${name}`, active: filters.options[name]?.length ?? 0 });
  }
  return groups;
}

/**
 * Every group in the order a filter panel lists them — the wide screen's rail
 * and the phone's Filter sheet: the department on a page that spans them, the
 * brand and the price most narrowing starts with, the subcategory's own
 * filters that can change this page, then the store, the offers, the stars,
 * the delivery and the sellers' own options, and last the filters nothing
 * here answers yet, which are there to be found and not to be scrolled past.
 */
export function panelGroups(groups: FilterGroup[], facets: Facets): FilterGroup[] {
  const quiet = new Set(facets.specs.filter(spec => !spec.narrows).map(spec => `spec:${spec.field.key}`));
  const isQuiet = (group: FilterGroup) => !group.active && quiet.has(group.key);
  const named = (key: FilterGroupKey) => groups.filter(group => group.key === key);
  return [
    ...named("category"), ...named("brand"), ...named("price"),
    ...groups.filter(group => group.key.startsWith("spec:") && !isQuiet(group)),
    ...named("seller"), ...named("offers"), ...named("rating"), ...named("speed"),
    ...groups.filter(group => group.key.startsWith("option:")),
    ...groups.filter(isQuiet),
  ];
}

/** The fewest answers a list opens on. */
const LEAST_ANSWERS = 4;

/**
 * The answers a long list opens on: the ones something here has and any
 * already ticked, up to `limit` — in the list's own order, so "Show all" adds
 * answers between them rather than moving any. A page with next to nothing to
 * say for a filter still opens on a few of its answers, so the list is seen
 * for what it is; otherwise the ones nobody here has wait behind "Show all".
 */
export function answersShown(values: FacetValue[], ticked: readonly string[], limit: number): FacetValue[] {
  if (values.length <= limit) return values;
  const shown = new Set(ticked);
  for (const entry of values) if (entry.count > 0 && shown.size < limit) shown.add(entry.value);
  for (const entry of values) if (shown.size < Math.min(limit, LEAST_ANSWERS)) shown.add(entry.value);
  return values.filter(entry => shown.has(entry.value));
}

/** The filters with one group's values taken off — its sheet's Clear. */
export function clearFilterGroup(filters: BrowseFilters, key: FilterGroupKey): BrowseFilters {
  switch (key) {
    case "offers": return { ...filters, inStock: false, onOffer: false, express: false };
    case "brand": return { ...filters, brands: [] };
    case "price": return { ...filters, minPrice: null, maxPrice: null };
    case "category": return filters;
    case "rating": return { ...filters, minRating: null };
    case "seller": return { ...filters, sellers: [] };
    case "speed": return { ...filters, speeds: [] };
    default: {
      if (key.startsWith("spec:")) {
        const specs = { ...(filters.specs ?? {}) };
        delete specs[key.slice("spec:".length)];
        return { ...filters, specs };
      }
      const name = key.slice("option:".length);
      const options = { ...filters.options };
      delete options[name];
      return { ...filters, options };
    }
  }
}

/**
 * The three the owner asked to always find under the page's own row —
 * "Store, Brand and price" — in that order.
 */
export const MAIN_FILTER_GROUPS: readonly FilterGroupKey[] = ["seller", "brand", "price"];

/** How many of a group's values are ticked, whether or not the page can narrow by it. */
function activeIn(filters: BrowseFilters, key: FilterGroupKey): number {
  switch (key) {
    case "seller": return filters.sellers.length;
    case "brand": return filters.brands.length;
    case "price": return filters.minPrice !== null || filters.maxPrice !== null ? 1 : 0;
    default: return 0;
  }
}

/**
 * The phone's two rows of chips under a page's title, on the owner's word:
 * "compact, in one line … and there should be 3 options below them. Store,
 * Brand and price. And in any subcategory, it must show filter options
 * specific to that category only."
 *
 * `main` is always Store, Brand and Price, each with how many are ticked,
 * whether or not the page can narrow by it yet. `top` is the row above
 * them: on a subcategory's page its own filters (`spec:` groups) and the
 * sellers' own options it has; on a department's page nothing — the
 * department's subcategories are that row, which the page draws itself; and
 * elsewhere (a search, the whole shop, the Deals page) the groups that are
 * not the main three. Everything is still in the Filter pill's sheet.
 */
export function chipRows(groups: FilterGroup[], filters: BrowseFilters, page: "subcategory" | "department" | "other"): { top: FilterGroup[]; main: FilterGroup[] } {
  const main = MAIN_FILTER_GROUPS.map(key => groups.find(group => group.key === key) ?? { key, active: activeIn(filters, key) });
  const rest = groups.filter(group => !MAIN_FILTER_GROUPS.includes(group.key));
  if (page === "department") return { top: [], main };
  if (page === "subcategory") return { top: rest.filter(group => group.key.startsWith("spec:") || group.key.startsWith("option:")), main };
  return { top: rest, main };
}

/* ------------------------------------------------------------------ url --- */

/*
 * Filters live in the query string, not in component state alone.
 *
 * A narrowed list is a thing shoppers send each other and come back to. Holding
 * it only in memory means the link is wrong, the back button leaves the page
 * instead of the filter, and a reload silently shows something else.
 *
 * Option selections are namespaced `opt.<name>` so a merchant option called
 * "sort" or "brand" cannot collide with the reserved keys.
 */
const OPTION_PREFIX = "opt.";
const SPEC_PREFIX = "spec.";

/*
 * Several values share one parameter, a comma between them — so a comma inside
 * a value is written as `%2C`, and a percent sign as `%25` to tell the two
 * apart. A brand is a name somebody typed: "Acme, Inc." came back as two
 * brands nobody sells, and the page under it was empty.
 */
const joined = (values: readonly string[]) => values.map(value => value.replace(/%/g, "%25").replace(/,/g, "%2C")).join(",");
const split = (raw: string) => raw.split(",").filter(Boolean).map(value => value.replace(/%2C/gi, ",").replace(/%25/g, "%"));

/** The whole shop narrowed to one brand: where a brand's tile and a suggestion lead. */
export const brandPath = (brand: string) => `/category/all${searchFromFilters({ ...EMPTY_FILTERS, brands: [brand] })}`;

function positiveNumber(raw: string | null): number | null {
  if (raw === null || raw.trim() === "") return null;
  const value = Number(raw);
  return Number.isFinite(value) && value >= 0 ? value : null;
}

export function filtersFromSearch(search: string, category = "all"): BrowseFilters {
  const params = new URLSearchParams(search.startsWith("?") ? search.slice(1) : search);
  const list = (key: string) => params.getAll(key).flatMap(split);

  /* No prototype: these are looked up by a name out of the address, and on an
     ordinary object `?opt.constructor=x` found one it never had. */
  const options: Record<string, string[]> = Object.create(null);
  const specs: Record<string, string[]> = Object.create(null);
  for (const [key, value] of Array.from(params.entries())) {
    if (key.startsWith(SPEC_PREFIX)) {
      /* A row's key and nothing else: it is matched against the field's own, never shown. */
      const rowKey = key.slice(SPEC_PREFIX.length);
      if (/^[a-z0-9]{1,40}$/.test(rowKey)) specs[rowKey] = [...(specs[rowKey] ?? []), ...split(value)];
      continue;
    }
    if (!key.startsWith(OPTION_PREFIX)) continue;
    const name = key.slice(OPTION_PREFIX.length);
    if (!name) continue;
    options[name] = [...(options[name] ?? []), ...split(value)];
  }

  const sort = params.get("sort");
  const rating = positiveNumber(params.get("rating"));

  return {
    category,
    brands: list("brand"),
    sellers: list("seller"),
    speeds: list("speed").filter((value): value is DeliverySpeed => (DELIVERY_SPEEDS as readonly string[]).includes(value)),
    options,
    specs,
    minPrice: positiveNumber(params.get("min")),
    maxPrice: positiveNumber(params.get("max")),
    minRating: rating,
    inStock: params.get("stock") === "1",
    onOffer: params.get("offer") === "1",
    express: params.get("express") === "1",
    /* A slug and nothing else: it is matched against the product's own, never shown. */
    sub: /^[a-z0-9-]{1,40}$/.test(params.get("sub") ?? "") ? params.get("sub") : null,
    occasion: /^[a-z0-9-]{1,40}$/.test(params.get("occasion") ?? "") ? params.get("occasion") : null,
    sort: BROWSE_SORTS.includes(sort as BrowseSort) ? (sort as BrowseSort) : "relevance",
  };
}

/**
 * The query string for these filters, with defaults left out.
 *
 * An untouched page should have a clean URL: carrying `?sort=relevance&stock=0`
 * around makes every link look filtered when nothing is.
 */
export function searchFromFilters(filters: BrowseFilters): string {
  const params = new URLSearchParams();
  if (filters.sub) params.set("sub", filters.sub);
  if (filters.occasion) params.set("occasion", filters.occasion);
  if (filters.brands.length) params.set("brand", joined(filters.brands));
  if (filters.sellers.length) params.set("seller", joined(filters.sellers));
  if (filters.speeds.length) params.set("speed", filters.speeds.join(","));
  for (const [name, values] of Object.entries(filters.options)) {
    if (values.length) params.set(`${OPTION_PREFIX}${name}`, joined(values));
  }
  for (const [key, values] of Object.entries(filters.specs ?? {})) {
    if (values.length) params.set(`${SPEC_PREFIX}${key}`, joined(values));
  }
  if (filters.minPrice !== null) params.set("min", String(filters.minPrice));
  if (filters.maxPrice !== null) params.set("max", String(filters.maxPrice));
  if (filters.minRating !== null) params.set("rating", String(filters.minRating));
  if (filters.inStock) params.set("stock", "1");
  if (filters.onOffer) params.set("offer", "1");
  if (filters.express) params.set("express", "1");
  if (filters.sort !== "relevance") params.set("sort", filters.sort);
  const query = params.toString();
  return query ? `?${query}` : "";
}
