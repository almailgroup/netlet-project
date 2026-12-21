/**
 * What waits, counted by the menu page that clears it.
 *
 * The overview lists each queue with something in it ("Orders to pack",
 * "Returns waiting"); the menu says the same beside the page's own link, so
 * somebody on any page of the portal sees where work is waiting without going
 * back to the overview. One list feeds both (`useWaiting`), so the two cannot
 * disagree — this is only the adding up.
 *
 * Pure: a queue's link may carry a view or a place on its page
 * (`/admin/orders?view=toDo`, `/admin/review#catalogues`) or name one thing
 * under it (`/admin/vendors/3`), and each counts toward the page the menu
 * links to. A queue whose page is not in this person's menu counts nowhere.
 */

export type CountedQueue = {
  href: string;
  value: number;
  /** False for a standing level rather than a queue (a shelf sold out): the
   *  overview lists it, the menu does not wear it for good. */
  menu?: boolean;
};

/** A link's page: its path, with no view and no place on the page. */
export function pageOf(href: string): string {
  return href.replace(/[?#].*$/, "").replace(/\/+$/, "") || "/";
}

/** The overview's own link: every page is under its address, and none is its. */
const FRONT = "/admin";

/** The menu link a path belongs under: itself, or the longest one above it —
 *  never the overview for a page under it (`isActiveHref`'s rule). */
export function menuPageFor(path: string, pages: readonly string[]): string | null {
  let best: string | null = null;
  for (const page of pages) {
    const under = path === page || (page !== FRONT && path.startsWith(`${page}/`));
    if (under && (best === null || page.length > best.length)) best = page;
  }
  return best;
}

/** How much waits behind each menu page. Pages with nothing are left out. */
export function badgesFor(queues: readonly CountedQueue[], pages: readonly string[]): Map<string, number> {
  const counts = new Map<string, number>();
  for (const queue of queues) {
    if (queue.menu === false || !(queue.value > 0)) continue;
    const page = menuPageFor(pageOf(queue.href), pages);
    if (page === null) continue;
    counts.set(page, (counts.get(page) ?? 0) + queue.value);
  }
  return counts;
}

/** A count as a badge draws it: past 99 it says "99+", so a badge stays a badge. */
export function badgeText(count: number): string {
  return count > 99 ? "99+" : String(count);
}

const FOLDED_SEPARATOR = ",";

/** The folded groups as the device keeps them, and back. */
export function parseFolded(stored: string | null): Set<string> {
  return new Set((stored ?? "").split(FOLDED_SEPARATOR).map(id => id.trim()).filter(Boolean));
}

export function serialiseFolded(folded: ReadonlySet<string>): string {
  return [...folded].sort().join(FOLDED_SEPARATOR);
}
