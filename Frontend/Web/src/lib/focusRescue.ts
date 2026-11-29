/**
 * The keyboard is never left on <body> because its control left the page.
 *
 * Removing a cart line, moving a saved product to the cart or taking it out
 * of Saved removes the very button the keyboard was on, and the browser then
 * puts focus on <body>: the next Tab starts from the top of the page and a
 * screen reader is told nothing. Each list could hand focus on by itself, and
 * the help centre's acts and the address book do; this catches the rest. It
 * remembers where the focused element sat (its index in each parent, a few
 * levels up, and its place among its item's tab stops), and when that element
 * is gone with focus on <body> it moves focus to the same control on the item
 * now in its place, the one before it when the last went, or what follows an
 * emptied list — never across a page that was swapped, which is the router's
 * business (`focusRescue.test.ts`).
 */

/** One level of where the focused element was: its ancestor's parent, the
 *  ancestor's index in it, and the element's place among the ancestor's tab
 *  stops. */
export interface TrailStep<N> {
  parent: N;
  index: number;
  stop: number;
}

/** What `pickStop` needs to know about a node, so the rule is testable without a page. */
export interface TrailApi<N, S> {
  connected(node: N): boolean;
  isPageRoot(node: N): boolean;
  children(node: N): N[];
  stops(node: N): S[];
}

/** The stop the keyboard should go to, or null to leave it where it is. */
export function pickStop<N, S>(trail: readonly TrailStep<N>[], api: TrailApi<N, S>): S | null {
  for (const step of trail) {
    if (!api.connected(step.parent)) continue;
    if (api.isPageRoot(step.parent)) return null;
    const kids = api.children(step.parent);
    const order = [...kids.slice(step.index), ...kids.slice(0, step.index).reverse()];
    for (const kid of order) {
      const stops = api.stops(kid);
      if (stops.length) return stops[Math.min(Math.max(step.stop, 0), stops.length - 1)];
    }
  }
  return null;
}

const TAB_STOPS = "a[href], button, input, select, textarea, summary, [tabindex], [contenteditable='true']";
const LEVELS = 8;

function stopsIn(element: Element): HTMLElement[] {
  const inside = Array.from(element.querySelectorAll<HTMLElement>(TAB_STOPS));
  const all = element instanceof HTMLElement && element.matches(TAB_STOPS) ? [element, ...inside] : inside;
  return all.filter(stop =>
    stop.tabIndex >= 0 &&
    !(stop as HTMLButtonElement).disabled &&
    !stop.closest("[inert], [aria-hidden='true']") &&
    stop.getClientRects().length > 0,
  );
}

const DOM: TrailApi<Element, HTMLElement> = {
  connected: node => node.isConnected && !node.closest("[inert]"),
  isPageRoot: node => node === document.body || node.id === "root" || node.id === "main" || node.id === "admin-main" || node.tagName === "MAIN",
  children: node => Array.from(node.children),
  stops: stopsIn,
};

let held: { element: HTMLElement; trail: TrailStep<Element>[] } | null = null;

function remember(event: FocusEvent) {
  const element = event.target;
  if (!(element instanceof HTMLElement) || element === document.body) return;
  const trail: TrailStep<Element>[] = [];
  let node: Element = element;
  while (node.parentElement && trail.length < LEVELS) {
    const parent = node.parentElement;
    trail.push({ parent, index: Array.prototype.indexOf.call(parent.children, node), stop: stopsIn(node).indexOf(element) });
    if (DOM.isPageRoot(parent)) break;
    node = parent;
  }
  held = { element, trail };
}

function rescue() {
  if (!held || held.element.isConnected) return;
  const { trail } = held;
  held = null;
  if (document.activeElement && document.activeElement !== document.body) return;
  pickStop(trail, DOM)?.focus({ preventScroll: true });
}

/** Started once, as the app starts. */
export function startFocusRescue() {
  if (typeof document === "undefined" || typeof MutationObserver === "undefined") return;
  document.addEventListener("focusin", remember);
  new MutationObserver(() => {
    if (held && !held.element.isConnected) queueMicrotask(rescue);
  }).observe(document.body, { childList: true, subtree: true });
}
