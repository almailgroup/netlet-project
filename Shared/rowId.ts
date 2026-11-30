/**
 * A row's id, as an address names it.
 *
 * Every primary key here is a Postgres `serial`, so an id is a whole number
 * from 1 to what an `integer` holds. A portal page reads one from its address
 * (`/admin/products/12`), and each page turned the text into a number its own
 * way: `Number()` alone, or that and "a whole number above nothing". None
 * asked the upper bound, so `/admin/products/2147483648` — one past the
 * largest id there can be — was sent to the server, refused as "not in the
 * shape we expected", and drawn as "This page could not load" over a Try
 * again that was refused the same way. An address that cannot name a row
 * names none: the page says "not found" without asking.
 */

/** The largest value a Postgres `integer` holds. */
export const MAX_ROW_ID = 2_147_483_647;

/** The row an address names, or null when what it carries cannot be an id. */
export function rowIdFromAddress(value: string | null | undefined): number | null {
  const text = (value ?? "").trim();
  // Digits alone, no sign, no exponent, no leading zero: "1e3" and "012" are not ids anybody was given.
  if (!/^[1-9]\d{0,9}$/.test(text)) return null;
  const id = Number(text);
  return id <= MAX_ROW_ID ? id : null;
}
