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

/** At most this many words of a search are asked about. */
export const MAX_SEARCH_WORDS = 6;

/**
 * A portal search as its words: each one has to be found, in any order and
 * in any of the fields searched, so "brass lamp" finds "Brass table lamp".
 * Matched as one phrase it found nothing. The same word twice is asked once.
 */
export function searchWords(typed: string | null | undefined): string[] {
  return [...new Set(searchTerm(typed).split(/\s+/).filter(Boolean))].slice(0, MAX_SEARCH_WORDS);
}
