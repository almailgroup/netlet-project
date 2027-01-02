/**
 * Comparing products side by side (`/compare`): which ones are being
 * compared, and the rows that say how they differ. Pure, and the iPhone's
 * `CompareRules` and Android's are this on the same cases.
 *
 * **One kind of thing at a time.** The list is the device's own, and it
 * outlives the visit it was made on: a lamp added a week after two phones
 * would be a table of blanks. So each product is kept with the department it
 * is in, and one from another department starts a new comparison rather than
 * joining the old one.
 *
 * **A row is what the sellers recorded**, by the department's own labels and
 * units (`specificationRows`), so "Ram Size: 12" and "Memory: 12 GB" are one
 * row saying the same thing. A product whose seller recorded nothing for a row
 * says so with a dash; nothing is read out of its name, which is not a
 * promise (the product page's rule).
 */
import { foldText } from "./search.js";
import { specificationRows } from "./specifications.js";
import type { Product } from "./types.js";

/** The most compared at once: what a wide screen shows whole. */
export const MAX_COMPARE = 4;
/** Longer than any product id. */
const MAX_ID = 191;

/** One product being compared, with its department; "" for one in none. */
export type Compared = { id: string; kind: string };

type Kinded = Pick<Product, "id" | "productType">;
const kindOf = (product: Kinded): string => product.productType ?? "";

/** What a stored list still says, each product once, one department alone. */
export function cleanCompared(stored: unknown): Compared[] {
  if (!Array.isArray(stored)) return [];
  const out: Compared[] = [];
  for (const entry of stored) {
    if (!entry || typeof entry !== "object") continue;
    const { id, kind } = entry as { id?: unknown; kind?: unknown };
    if (typeof id !== "string" || !id || id.length > MAX_ID || typeof kind !== "string") continue;
    if (out.some(one => one.id === id) || (out.length && out[0].kind !== kind)) continue;
    out.push({ id, kind });
  }
  return out.slice(0, MAX_COMPARE);
}

/**
 * The list with a product added at its end. One already there changes
 * nothing; one from another department starts a new comparison; and a fifth
 * is refused (`full`), since dropping one the shopper chose would be a guess.
 */
export function withCompared(list: readonly Compared[], product: Kinded): { list: Compared[]; full: boolean } {
  const next = { id: product.id, kind: kindOf(product) };
  if (list.some(entry => entry.id === next.id)) return { list: [...list], full: false };
  if (list.length && list[0].kind !== next.kind) return { list: [next], full: false };
  if (list.length >= MAX_COMPARE) return { list: [...list], full: true };
  return { list: [...list, next], full: false };
}

/** The ids a comparison's link names (`?ids=12,40`), each once. */
export function comparedFromLink(value: string | null | undefined): string[] {
  const ids = (value ?? "").split(",").map(id => id.trim()).filter(id => /^[\w.-]{1,191}$/.test(id));
  return [...new Set(ids)].slice(0, MAX_COMPARE);
}

/** A comparison's address; the page alone with nothing in it. */
export function comparePath(ids: readonly string[]): string {
  return ids.length ? `/compare?ids=${ids.join(",")}` : "/compare";
}

/**
 * What may be added: the same kind of thing, not already compared, each once.
 * Those filed under the first one's subcategory lead — a phone beside a phone
 * before a phone beside headphones — each half in the order given.
 */
export function compareSuggestions(compared: readonly Product[], candidates: readonly Product[], limit = 8): Product[] {
  const kind = compared.length ? kindOf(compared[0]) : null;
  const seen = new Set(compared.map(product => product.id));
  const out: Product[] = [];
  for (const product of candidates) {
    if (seen.has(product.id) || (kind !== null && kindOf(product) !== kind)) continue;
    seen.add(product.id);
    out.push(product);
  }
  const sub = compared[0]?.subcategory;
  const ordered = sub ? [...out.filter(product => product.subcategory === sub), ...out.filter(product => product.subcategory !== sub)] : out;
  return ordered.slice(0, limit);
}

/** One row: a value per product, in their order, null where its seller recorded none. */
export type CompareRow = { key: string; label: string; values: (string | null)[]; differs: boolean };

/* "12 GB" and "12GB" are one answer, whoever typed them. */
const same = (value: string | null) => (value === null ? null : foldText(value).replace(/\s+/g, ""));

/** Whether the products answer a row differently, a missing answer being one of them. */
export function rowDiffers(values: readonly (string | null)[]): boolean {
  return new Set(values.map(same)).size > 1;
}

/**
 * The rows, in the order the products say them: each product's options first
 * (its sizes, its colours), then its specifications. A value a product says
 * twice is joined, and a product with one option alone has none to say.
 */
export function compareRows(products: readonly Product[], options: { arabic?: boolean } = {}): CompareRow[] {
  const rows = new Map<string, { label: string; values: (string | null)[] }>();
  const say = (key: string, label: string, index: number, value: string) => {
    const text = value.trim();
    if (!text) return;
    const row = rows.get(key) ?? { label, values: products.map(() => null) };
    const held = row.values[index];
    row.values[index] = held === null ? text : same(held)?.includes(same(text) ?? "") ? held : `${held}, ${text}`;
    rows.set(key, row);
  };
  products.forEach((product, index) => {
    for (const option of product.options) {
      if (option.values.length) say(`option:${foldText(option.name).trim()}`, option.name, index, option.values.join(", "));
    }
  });
  products.forEach((product, index) => {
    for (const row of specificationRows(product, options)) say(row.key, row.label, index, row.value);
  });
  return [...rows].map(([key, row]) => ({ key, label: row.label, values: row.values, differs: rowDiffers(row.values) }));
}

/** Which products cost least, by position; empty when they all cost the same, or there is one. */
export function cheapest(products: readonly Product[]): number[] {
  const prices = products.map(product => Number(product.priceRange.min.amount));
  const least = Math.min(...prices);
  const at = prices.flatMap((price, index) => (price === least ? [index] : []));
  return at.length === prices.length ? [] : at;
}
