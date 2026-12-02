/**
 * A typed term inside a SQL `LIKE`, as itself.
 *
 * `%` and `_` are wildcards there, so a search for "_" listed every row and
 * "50%" matched everything starting "50" — in every portal search built as
 * `like '%' || term || '%'`. Postgres's default escape character is the
 * backslash, so a backslash is escaped too. `likePattern.test.ts` refuses a
 * search built the old way anywhere in `Backend/src`.
 */
import { latinDigits } from "./commerce/kuwaitAddress.js";

export function likeContains(term: string): string {
  return `%${escapeLike(term)}%`;
}

export function likeEndsWith(term: string): string {
  return `%${escapeLike(term)}`;
}

function escapeLike(term: string): string {
  return term.replace(/[\\%_]/g, character => `\\${character}`);
}

/**
 * What somebody typed into a portal search, as the search compares it:
 * trimmed, lower case, and digits typed on an Arabic keyboard read as digits,
 * since references, SKUs and phone numbers are stored in Latin ones. Empty is
 * no search.
 */
export function searchTerm(typed: string | null | undefined): string {
  return latinDigits(typed ?? "").trim().toLowerCase();
}
