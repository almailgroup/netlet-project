/**
 * The orders the portal's products list can be read in.
 *
 * It was "recently changed" and nothing else, so a store with thousands of
 * products could not find its cheapest, its lowest stock or the listings it
 * added first. The server sorts — over the whole list, not the page on screen,
 * for the reason the search and the filters are the server's — and the page and
 * the app offer exactly these. Price is the cheapest option's, which is the
 * figure the list shows; stock is every option's together, as the list shows.
 */
export const PRODUCT_SORTS = ["updated", "newest", "oldest", "name", "priceLow", "priceHigh", "stockLow"] as const;

export type ProductSort = (typeof PRODUCT_SORTS)[number];

export const DEFAULT_PRODUCT_SORT: ProductSort = "updated";

/** A sort from the address, or the default for anything else. */
export function productSortFrom(value: string | null | undefined): ProductSort {
  return (PRODUCT_SORTS as readonly string[]).includes(value ?? "") ? (value as ProductSort) : DEFAULT_PRODUCT_SORT;
}
