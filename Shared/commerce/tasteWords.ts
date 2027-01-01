/**
 * What "Picked for you" says it learned from, in the page's language.
 *
 * The taste profile keeps a department and a tag as a lower-case key
 * (`tasteTerms`), and the rail drew the key: the Arabic page read "بناءً على
 * اهتمامك بـ … home & kitchen، baby، back to school". A term that is a
 * department, or a word that puts a product on exactly one occasion, is said
 * by that department's or occasion's own name; anything else is a seller's
 * own word and stays as they typed it (`tasteWords.test.ts`).
 */
import type { MessageKey } from "../i18n/dictionary.js";
import { departmentByName } from "./departments.js";
import type { TasteReason } from "./taste.js";
import { OCCASIONS, foldTag, occasionKeys } from "./occasions.js";

export type ShownTerm = { key: MessageKey } | { text: string };

export function shownTerm(term: string): ShownTerm {
  const department = departmentByName(term);
  if (department) return { key: department.label };
  const folded = foldTag(term);
  const occasions = OCCASIONS.filter(occasion => occasionKeys(occasion).has(folded));
  if (occasions.length === 1) return { key: occasions[0].label };
  return { text: term };
}

/**
 * What a card says it was picked for, named the same way: the line under the
 * heading said "الأدوات وتحسين المنزل" and every card under it "المزيد من
 * Tools & Home Improvement". A store's name is never looked up — it is a name.
 */
export function shownReason(reason: TasteReason): ShownTerm | null {
  if (reason.key === "taste.becausePrice") return null;
  return reason.key === "taste.becauseVendor" ? { text: reason.value } : shownTerm(reason.value);
}
