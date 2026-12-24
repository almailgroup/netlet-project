/**
 * A page's first data, asked for the moment the shop starts — beside its code,
 * not after it.
 *
 * A product page asked for its product only once the product page's own code
 * had arrived and drawn, so a cold visit waited for two downloads in a row:
 * on a phone the request went out more than a second after the press. The
 * address already says what the page will ask for, so this asks for it while
 * the code is still coming; the page's own query then finds the answer in
 * flight or already there (React Query keeps one request per key), and draws
 * with it. The inputs are the pages' own, built by the same functions, so a
 * prefetch can never ask a question the page does not.
 *
 * The public reads a page opens on, and the session check every page makes
 * anyway — the account page decides between the sign-in form and the account
 * on it, and while the app held its first draw for the page's code it was
 * that check, not the code, that the account page ended up waiting for.
 * Nothing about the shopper beyond what that check already asks.
 */
import type { QueryClient } from "@tanstack/react-query";
import { createTRPCQueryUtils } from "@trpc/react-query";
import type { CreateTRPCClient } from "@trpc/client";
import type { AppRouter } from "../../../../Backend/src/routes";
import { searchTermFrom } from "@shared/commerce/browse";
import { PORTAL_SIDE } from "@/lib/portalHost";
import { internalPath } from "@shared/portal";
import { BASE_PATH } from "@/lib/basePath";
import { HOME_DEALS, browseShelfInputs, catalogInput, dealsInput, productInput, shelfAddressOf } from "@/hooks/useCatalog";
import type { LocaleCode } from "@shared/i18n/dictionary";

/** What the header asks for on every shopping page: the shelf it suggests from. */
export const HEADER_SHELF = 24;
/** What a department and a search page read their facets from. */
export { DEPARTMENT_SHELF } from "@/hooks/useCatalog";
/** How many a search page ranks. */
export const SEARCH_LIMIT = 200;

export function prefetchRouteData(
  client: CreateTRPCClient<AppRouter>,
  queryClient: QueryClient,
  locale: LocaleCode,
  location: { pathname: string; search: string } = window.location,
): void {
  const utils = createTRPCQueryUtils({ client, queryClient });
  const bare = location.pathname.startsWith(BASE_PATH) ? location.pathname.slice(BASE_PATH.length) || "/" : location.pathname;
  /* On a portal's own address, `/orders` is the app's `/admin/orders`. */
  const path = PORTAL_SIDE ? internalPath(bare) : bare;
  const ask = (work: Promise<unknown>) => void work.catch(() => undefined);
  ask(utils.auth.me.prefetch());

  /* The portal's frame decides what to draw from who is asking and whether
     this device may carry their rights. Asked with the session, in the same
     request, rather than one after another once each answer is in — a
     signed-out visitor's answer to the first is a refusal, which costs
     nothing extra in a request already going. */
  if (path.startsWith("/admin")) {
    ask(utils.devices.access.prefetch());
    ask(utils.inventory.me.prefetch());
    /* The switches the portal's pages ask about, in the same request. */
    ask(utils.features.states.prefetch());
    return;
  }

  /* The shop's frame, on every shopping page. */
  if (!path.startsWith("/admin") && !path.startsWith("/checkout")) {
    ask(utils.commerce.products.list.prefetch(catalogInput(HEADER_SHELF, locale)));
    ask(utils.commerce.departmentCounts.prefetch());
    ask(utils.features.states.prefetch());
    /* Whether the assistants can answer: the corner button on every page and
       the product page's panel under its photo, which otherwise appeared a
       round trip after the page and moved what was under it. */
    ask(utils.ai.available.prefetch());
  }

  const product = /^\/products\/([^/?#]+)\/?$/.exec(path);
  if (product) {
    ask(utils.commerce.products.byHandle.prefetch(productInput(decodeURIComponent(product[1]), locale)));
    return;
  }
  /* A browse page's shelf, and what the whole of it holds of a brand ticked. */
  const askShelf = (slug: string, refurbished: boolean, onSearchPage = false) => {
    const { page, narrowed } = browseShelfInputs(shelfAddressOf(slug, refurbished, location.search, onSearchPage), locale);
    ask(utils.commerce.products.list.prefetch(page));
    if (narrowed) ask(utils.commerce.products.list.prefetch(narrowed));
  };
  const refurbishedPage = /^\/refurbished(?:\/([^/?#]+))?\/?$/.exec(path);
  if (refurbishedPage) {
    askShelf(decodeURIComponent(refurbishedPage[1] ?? "all"), true);
    ask(utils.commerce.refurbishedSummary.prefetch());
    return;
  }
  const departmentPage = /^\/category\/([^/?#]+)\/?$/.exec(path);
  if (departmentPage || /^\/search\/?$/.test(path)) {
    askShelf(departmentPage ? decodeURIComponent(departmentPage[1]) : "all", false, !departmentPage);
    const term = searchTermFrom(location.search).trim();
    /* A department's own search depends on which department the slug names,
       which needs the catalogue; the results page searches them all. */
    if (term && path.startsWith("/search")) ask(utils.search.products.prefetch({ q: term, department: null, locale, limit: SEARCH_LIMIT, stores: true }));
    return;
  }
  /* The home page's Trending and Bestsellers are the server's own shelves, and
     its deals are every saving in the shop. */
  if (path === "/") {
    ask(utils.commerce.products.list.prefetch(dealsInput(HOME_DEALS, locale)));
    ask(utils.commerce.trending.prefetch({ locale }));
    ask(utils.commerce.bestsellers.prefetch({ locale }));
    /* The big tile's uploaded pictures, so NetLet's own are not shown first. */
    ask(utils.homeBanner.list.prefetch());
  }
  /* The sign-in form's other ways in (Apple, Google, a phone number) arrived a
     round trip after the form, and on a wide screen the card is centred in
     the page, so it moved up by half their height as they came (0.10 at
     1024). Asked with the session, they are usually in before the first
     paint. A signed-out `/account` is the same form. */
  if (/^\/(signin|signup|login|register|account)\/?$/.test(path)) ask(utils.auth.providers.prefetch());
  /* The Categories page opens each department onto its subcategories' pictures. */
  if (/^\/categories\/?$/.test(path)) ask(utils.subcategoryPictures.list.prefetch());
  /* The account's home asked for its tiles, its counts and its rows only once
     the session check had answered, a second round trip after the first; asked
     with it, they are one request. For a guest the answers are refusals, which
     say what the session check says, and the page is the sign-in form. */
  if (/^\/account\/?$/.test(path)) {
    ask(utils.customer.details.get.prefetch());
    ask(utils.orders.list.prefetch({ pageSize: 4 }));
    ask(utils.rewards.mine.prefetch());
    ask(utils.frequent.list.prefetch({ locale }));
    ask(utils.notifications.unread.prefetch());
    ask(utils.support.unread.prefetch());
    ask(utils.orders.onTheWay.prefetch());
    ask(utils.inventory.me.prefetch());
    ask(utils.subscriptions.mine.prefetch());
    ask(utils.offers.list.prefetch());
    ask(utils.customer.photo.get.prefetch());
    ask(utils.membership.mine.prefetch());
    ask(utils.affiliates.code.prefetch());
  }
  const store = /^\/stores\/([^/?#]+)\/?$/.exec(path);
  if (store) ask(utils.commerce.store.prefetch({ slug: decodeURIComponent(store[1]), locale }));
  /* The guides list is the help page's too. */
  if (/^\/(guides|help)\/?$/.test(path)) ask(utils.guides.published.prefetch());
  const guide = /^\/guides\/([^/?#]+)\/?$/.exec(path);
  if (guide) ask(utils.guides.bySlug.prefetch({ slug: decodeURIComponent(guide[1]) }));
}
