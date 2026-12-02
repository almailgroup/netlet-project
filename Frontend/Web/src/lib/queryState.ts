/**
 * Whether a read failed with nothing to show for it.
 *
 * React Query keeps the last good answer when asking again fails — returning
 * to a tab, a reconnect, a second request after thirty seconds — and sets
 * `error` beside it. A page that drew its error state on `error` alone threw
 * away what was on screen at the first hiccup: a product page left open and
 * refocused on a flaky phone connection became "Product not found … may be
 * sold out or no longer for sale", which is a claim about the shop, not the
 * network. So what is already drawn stays, and the error is drawn only when
 * there is nothing to show — the first read failed, or the answer on screen is
 * a placeholder (another page's, held while this one was asked) rather than
 * this query's own.
 */
export type ReadState = {
  isError: boolean;
  data?: unknown;
  isPlaceholderData?: boolean;
};

export function failedToLoad(query: ReadState): boolean {
  return query.isError && (query.data === undefined || query.isPlaceholderData === true);
}

/**
 * Whether the server refused the name a page's address carries.
 *
 * A store's, a guide's or a gift list's page asks the server about the name
 * in its address, and the server refuses a name that cannot be one — too
 * long, too short, the wrong shape — as a bad request. The pages drew that as
 * "could not be loaded just now" over a Try again that asks the same thing
 * and is refused the same way. A name the server will not even look up names
 * nothing: the page says "not found", as it does for a name that is merely
 * unknown.
 */
export function nameRefused(query: { error?: unknown }): boolean {
  const data = (query.error as { data?: { code?: unknown } | null } | null | undefined)?.data;
  return data?.code === "BAD_REQUEST";
}

/**
 * Whether the server refused this account the thing the address names: a
 * store's owner opening another store's product from an old link, a notice or
 * an address NetLet shared. Asking again is refused the same way, so to this
 * account it is "not found" — never "could not be loaded" over a Try again.
 */
export function accessRefused(query: { error?: unknown }): boolean {
  const data = (query.error as { data?: { code?: unknown } | null } | null | undefined)?.data;
  return data?.code === "FORBIDDEN";
}

/** A read by a name in the address that failed for a reason asking again could mend. */
export function failedToLoadNamed(query: ReadState & { error?: unknown }): boolean {
  return failedToLoad(query) && !nameRefused(query);
}
