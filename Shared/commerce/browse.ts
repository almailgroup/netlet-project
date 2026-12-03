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
import { brandOf, cleanSearchTerm } from "./search.js";
import { SPEC_NAMESPACE, fieldFor, type AttributeField } from "./attributeSchema.js";
import { departmentSlugOf } from "./subcategories.js";
import { latinDigits } from "./typedQuantity.js";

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
   * Selected values per specification row a subcategory's page filters by,
   * by the row's key — `{ storage: ["128", "256"] }` (`subcategoryFields.ts`).
   * A row's value and a variant's option of the same name are one filter
   * (`specValuesOf`).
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

/** Every option value a product offers, as "Option:Value" pairs. */
function optionPairs(product: Product): [string, string][] {
  return product.options.flatMap((option) =>
    option.values.map((value) => [option.name, value] as [string, string]),
  );
}

/* ---------------------------------------------------- specification rows --- */

/** The department whose rows a product's own follow, shown or not. */
function departmentOfProduct(product: Product): string | null {
  return product.specsFrom ?? departmentSlugOf(product.productType);
}

/** A name compared as a seller might have spelled it: case and spaces aside. */
function foldName(name: string): string {
  return name.trim().toLowerCase().replace(/\s+/g, " ");
}

/**
 * A recorded answer as a filter groups it: spaces tidied and Arabic-Indic
 * digits read as digits; one of the field's own answers, typed in any case or
 * in Arabic, as that answer; and a number given with the field's unit written
 * after it ("128GB", "128 gb") as the number alone, which is how the editor
 * records it — so a row's "128" and a variant's "128 GB" are one value. Null
 * for nothing.
 */
export function specValue(field: AttributeField, raw: string): string | null {
  let value = latinDigits(raw).replace(/\s+/g, " ").trim();
  if (!value) return null;
  if (field.options?.length) {
    const lower = value.toLowerCase();
    const english = field.options.findIndex(option => option.toLowerCase() === lower);
    if (english >= 0) return field.options[english];
    const arabic = field.optionsAr?.findIndex(option => option === value) ?? -1;
    if (arabic >= 0) return field.options[arabic] ?? value;
  }
  if (field.unit) {
    const unit = field.unit.toLowerCase();
    if (value.toLowerCase().endsWith(unit)) {
      const number = value.slice(0, value.length - unit.length).trim();
      if (/\d$/.test(number)) value = number;
    }
  }
  return value;
}

/**
 * What a product says for a field: its specification row, and any variant
 * option named for the field (its label in either language, its key, or one
 * of its other names) — so a phone that keeps its storage as variants is
 * found by the Storage filter as one that keeps it as a row.
 */
export function specValuesOf(product: Product, field: AttributeField): string[] {
  const values = new Set<string>();
  for (const row of product.attributes) {
    if (row.namespace !== SPEC_NAMESPACE || row.key !== field.key) continue;
    const value = specValue(field, row.value);
    if (value) values.add(value);
  }
  const names = new Set([field.key, field.label, field.labelAr, ...(field.aliases ?? [])].map(foldName));
  for (const option of product.options) {
    if (!names.has(foldName(option.name))) continue;
    for (const raw of option.values) {
      const value = specValue(field, raw);
      if (value) values.add(value);
    }
  }
  return Array.from(values);
}

/** Whether a variant option is one of these fields, and so drawn as it. */
function optionIsField(name: string, fields: AttributeField[]): boolean {
  const folded = foldName(name);
  return fields.some(field => [field.key, field.label, field.labelAr, ...(field.aliases ?? [])].some(other => foldName(other) === folded));
}

/** A field's values in the order a shopper reads them: its own answers', or the numbers' rising, or the most common first. */
function orderSpecValues(field: AttributeField, values: FacetValue[]): FacetValue[] {
  const options = field.options ?? [];
  const numeric = values.length > 0 && values.every(entry => /^\d+(\.\d+)?$/.test(entry.value));
  return values.slice().sort((left, right) => {
    const a = options.indexOf(left.value);
    const b = options.indexOf(right.value);
    if (a >= 0 || b >= 0) return (a < 0 ? options.length : a) - (b < 0 ? options.length : b);
    if (numeric) return Number(left.value) - Number(right.value);
    return right.count - left.count || left.value.localeCompare(right.value);
  });
}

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
/** One specification row a subcategory filters by, with what its products say. */
export type SpecFacet = { field: AttributeField; values: FacetValue[] };

export type Facets = {
  /** How many products the facets were counted over, so a page can tell whether one value narrows anything. */
  total: number;
  categories: FacetValue[];
  brands: FacetValue[];
  sellers: FacetValue[];
  speeds: FacetValue[];
  options: OptionFacet[];
  /**
   * The subcategory's own filters, every one of them in its order whether or
   * not anything on the page says it yet — on the owner's word, "it should
   * show all the filters for mobile phones". Empty outside a subcategory.
   */
  specs: SpecFacet[];
  /** Absent when nothing is priced, so the page can hide the control. */
  priceBounds: { min: number; max: number } | null;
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
export function facetsFor(products: Product[], fields: AttributeField[] = []): Facets {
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
    specs: fields.map((field) => ({
      field,
      values: orderSpecValues(field, tally(products.flatMap((product) => specValuesOf(product, field)))),
    })),
    priceBounds: prices.length ? { min: Math.floor(Math.min(...prices)), max: Math.ceil(Math.max(...prices)) } : null,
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
      /* A key the product's department does not know is read as a bare row, never as everything. */
      const field = fieldFor(departmentOfProduct(product), key) ?? { key, label: key, labelAr: key };
      if (!specValuesOf(product, field).some((value) => wanted.includes(value))) return false;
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
      // Newest first, as the catalog is returned oldest-first by the adapter.
      return sorted.reverse();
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
  /* A subcategory's own filters, every one, so its page shows them all. */
  const specKeys = facets.specs.map(spec => spec.field.key);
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

function positiveNumber(raw: string | null): number | null {
  if (raw === null || raw.trim() === "") return null;
  const value = Number(raw);
  return Number.isFinite(value) && value >= 0 ? value : null;
}

export function filtersFromSearch(search: string, category = "all"): BrowseFilters {
  const params = new URLSearchParams(search.startsWith("?") ? search.slice(1) : search);
  const list = (key: string) => params.getAll(key).flatMap((value) => value.split(",")).filter(Boolean);

  const options: Record<string, string[]> = {};
  const specs: Record<string, string[]> = {};
  for (const [key, value] of Array.from(params.entries())) {
    if (key.startsWith(SPEC_PREFIX)) {
      /* A row's key and nothing else: it is matched against the field's own, never shown. */
      const rowKey = key.slice(SPEC_PREFIX.length);
      if (/^[a-z0-9]{1,40}$/.test(rowKey)) specs[rowKey] = [...(specs[rowKey] ?? []), ...value.split(",").filter(Boolean)];
      continue;
    }
    if (!key.startsWith(OPTION_PREFIX)) continue;
    const name = key.slice(OPTION_PREFIX.length);
    if (!name) continue;
    options[name] = [...(options[name] ?? []), ...value.split(",").filter(Boolean)];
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
  if (filters.brands.length) params.set("brand", filters.brands.join(","));
  if (filters.sellers.length) params.set("seller", filters.sellers.join(","));
  if (filters.speeds.length) params.set("speed", filters.speeds.join(","));
  for (const [name, values] of Object.entries(filters.options)) {
    if (values.length) params.set(`${OPTION_PREFIX}${name}`, values.join(","));
  }
  for (const [key, values] of Object.entries(filters.specs ?? {})) {
    if (values.length) params.set(`${SPEC_PREFIX}${key}`, values.join(","));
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
