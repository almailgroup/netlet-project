/**
 * Where a search's matches are: "headphones in Electronics, 12".
 *
 * The suggestions say which departments hold what was found, the fullest
 * first, so one press narrows the search instead of opening everything and
 * then a filter. A product counts toward a department by the rule that
 * department's own search asks (`shelfWhere`, `productsInCategory`): its
 * category, or a tag naming the department — so the number beside a department
 * is the number its page opens on.
 *
 * Nothing is offered when one department holds every match: pressing it would
 * change nothing, and a control that changes nothing is worse than none. A
 * department the shop does not show (Grocery) is never named.
 */
import { SHOP_DEPARTMENTS } from "./departments.js";

export type DepartmentMatches = { slug: string; count: number };

/** How many departments a search is offered in. */
export const DEPARTMENTS_OFFERED = 3;

export function departmentsFound(rows: readonly { department: string | null; tags: readonly string[] }[], limit = DEPARTMENTS_OFFERED): DepartmentMatches[] {
  const found = SHOP_DEPARTMENTS
    .map(({ slug, name }) => ({ slug, count: rows.reduce((sum, row) => sum + (row.department === name || row.tags.includes(name) ? 1 : 0), 0) }))
    .filter(entry => entry.count > 0);
  if (found.length < 2 && found[0]?.count === rows.length) return [];
  /* A stable sort, so departments holding as many keep the shop's own order. */
  return found.sort((a, b) => b.count - a.count).slice(0, limit);
}
