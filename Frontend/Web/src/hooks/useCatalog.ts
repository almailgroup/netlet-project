/**
 * The storefront's catalogue reads, in the page's language.
 *
 * Every page asked `commerce.products.list` and `.byHandle` without a locale,
 * so a product with an Arabic title and description written by its seller was
 * shown in English on the Arabic page — the review's "product names stay in
 * English". The server has always taken the locale; nothing sent it. These two
 * hooks are the one way the shop reads its catalogue, so a page cannot forget.
 *
 * The department (`productType`) comes back as its canonical name either way:
 * it is the key pages filter and link on, and its label is the dictionary's.
 */
import { filtersFromSearch, searchTermFrom, type BrowseFilters } from "@shared/commerce/browse";
import { SHOP_DEPARTMENTS } from "@shared/commerce/departments";
import { findSubcategory } from "@shared/commerce/subcategories";
import { useTranslation } from "@/hooks/useTranslation";
import { failedToLoad } from "@/lib/queryState";
import { trpc } from "@/lib/trpc";
import { MAX_PRODUCTS_BY_ID, type Product } from "@shared/commerce/types";
import { useQueryClient, type QueryClient } from "@tanstack/react-query";
import { useMemo } from "react";
import type { LocaleCode } from "@shared/i18n/dictionary";

/*
 * The inputs these reads send, built in one place so the read a page makes and
 * the one `routeData` starts before the page's code arrives are one question —
 * a prefetch asking `{ locale, first }` where the page asks `{ first, locale }`
 * would still be the same key, but one asking for 24 where the page wants 100
 * would be a wasted request.
 */
export const catalogInput = (first: number, locale: LocaleCode) => ({ first, locale });
/** The refurbished section's own shelf (`Shared/commerce/condition.ts`): a list of its own, never mixed into the new shop's. */
export const refurbishedInput = (first: number, locale: LocaleCode) => ({ first, locale, condition: "refurbished" as const });
/** How many of the shop's savings the home page draws from: Mega deals' dozen and the Deals shelf's two. */
export const HOME_DEALS = 36;
/** The shop's savings, the deepest first, over everything on sale. */
export const dealsInput = (first: number, locale: LocaleCode) => ({ first, locale, onOffer: true as const });
export const productInput = (handle: string, locale: LocaleCode) => ({ handle, locale });

/** How many a department's page holds: the server's own ceiling. */
export const DEPARTMENT_SHELF = 100;

/**
 * What a department's page asks for: that department's own shelf
 * (`collectionHandle`, which the server narrows by in the query), or the
 * whole shop's for everything, a department the shop does not show and a
 * merchant's own type. It asked for the shop's newest hundred and kept the
 * department's among them in the browser, so on a shop of a thousand a
 * department showed only what was among the newest hundred of all of them.
 */
export function departmentShelfInput(slug: string, locale: LocaleCode, refurbished: boolean, sub?: string | null) {
  const base = refurbished ? refurbishedInput(DEPARTMENT_SHELF, locale) : catalogInput(DEPARTMENT_SHELF, locale);
  const department = SHOP_DEPARTMENTS.some(entry => entry.slug === slug) ? slug : null;
  if (!department) return base;
  /* A subcategory's page asks for that subcategory over the department's
     whole shelf; it narrowed the department's newest hundred, so an older
     product counted on the Categories page was on no page. */
  const subcategory = !refurbished && sub && findSubcategory(department, sub) ? sub : null;
  return subcategory ? { ...base, collectionHandle: department, subcategory } : { ...base, collectionHandle: department };
}

/** Where a browse page is, as its address says it. */
export type ShelfAddress = { slug: string; refurbished: boolean; filters: Pick<BrowseFilters, "sub" | "occasion" | "onOffer" | "brands"> };

/**
 * What a browse page asks for, from its address alone.
 *
 * `page` is the shelf it is about: the department's (`departmentShelfInput`),
 * and for the Deals page the shop's savings, for a season's page what the
 * stores tagged for it — each looked for by the server over everything on
 * sale. Those two, and a brand's page, narrowed the shop's newest hundred in
 * the browser, so on a shop of nine hundred a saving or a brand's older
 * products were on no page at all.
 *
 * `narrowed` is a second question, for a brand or "On offer" ticked: what the
 * whole of that shelf holds of them, drawn with what the page already has.
 * Null when nothing asks it. A page whose shelf came back short of its
 * hundred holds everything there is, so it is not asked there
 * (`useBrowseShelf`).
 */
export function browseShelfInputs({ slug, refurbished, filters }: ShelfAddress, locale: LocaleCode) {
  const base = departmentShelfInput(slug, locale, refurbished, filters.sub);
  const deals = !refurbished && slug === "all" && filters.onOffer;
  const page = {
    ...base,
    ...(deals ? { onOffer: true } : {}),
    ...(filters.occasion ? { occasions: [filters.occasion] } : {}),
  };
  const brands = filters.brands.slice(0, MOST_BRANDS);
  const narrowed = brands.length || (filters.onOffer && !deals)
    ? { ...page, ...(filters.onOffer ? { onOffer: true } : {}), ...(brands.length ? { brands } : {}) }
    : null;
  return { page, narrowed };
}

/**
 * Where a browse page is, read off its address — the page and the first
 * visit's prefetch both ask with this, so they ask one question. A search is
 * answered by its own read over the whole shop, so what is ticked over one
 * asks nothing of the shelf behind it.
 */
export function shelfAddressOf(slug: string, refurbished: boolean, search: string, onSearchPage = false): ShelfAddress {
  const { sub, occasion, onOffer, brands } = filtersFromSearch(search);
  const onDeals = slug === "all" && onOffer && !onSearchPage;
  const searching = onSearchPage || (!refurbished && !onDeals && searchTermFrom(search).trim().length > 0);
  return { slug, refurbished, filters: searching ? { sub, occasion: null, onOffer: false, brands: [] } : { sub, occasion, onOffer, brands } };
}

/** As many brands as the server takes at once. */
const MOST_BRANDS = 20;

/*
 * Half a minute before a read is asked again on its own: an answer that
 * landed while the page's code was still coming is the page's answer, and with
 * no grace the page asked again the moment it drew.
 */
const FRESH_MS = 30_000;

/** A browse page's shelf (`browseShelfInputs`), and what the whole of it holds of a brand or a saving ticked. */
export function useBrowseShelf(address: ShelfAddress) {
  const { locale } = useTranslation();
  const { page, narrowed } = browseShelfInputs(address, locale);
  const shelf = trpc.commerce.products.list.useQuery(page, { staleTime: FRESH_MS });
  /* Asked with the page's own read, so a brand's link waits once; and not at
     all once that read has come back with everything there is. */
  const whole = shelf.data !== undefined && shelf.data.length < DEPARTMENT_SHELF;
  const more = trpc.commerce.products.list.useQuery(narrowed ?? page, {
    enabled: narrowed !== null && !whole,
    staleTime: FRESH_MS,
    placeholderData: previous => previous,
  });
  const extra = narrowed !== null && !whole ? more.data : undefined;
  const products = useMemo(() => {
    const own = shelf.data ?? [];
    if (!extra?.length) return own;
    const held = new Set(own.map(product => product.id));
    return [...own, ...extra.filter(product => !held.has(product.id))];
  }, [shelf.data, extra]);
  return {
    shelf,
    products,
    /** The second question is still being answered: "nothing matches" may not be said yet. */
    looking: narrowed !== null && !whole && (more.isPending || more.isPlaceholderData),
    /** Or could not be asked, which is not "nothing matches" either. */
    unread: narrowed !== null && !whole && failedToLoad(more) ? more : null,
  };
}

export function useCatalog(first: number, options: { enabled?: boolean; staleTime?: number; refurbished?: boolean } = {}) {
  const { locale } = useTranslation();
  const { refurbished = false, ...rest } = options;
  const query = trpc.commerce.products.list.useQuery(refurbished ? refurbishedInput(first, locale) : catalogInput(first, locale), { staleTime: FRESH_MS, ...rest });
  return query;
}

/** What the header asks for on every shopping page: the shelf it suggests from. */
export const HEADER_SHELF = 24;

/** The shop's savings (`dealsInput`). */
export function useDeals(first: number, options: { enabled?: boolean; staleTime?: number } = {}) {
  const { locale } = useTranslation();
  const query = trpc.commerce.products.list.useQuery(dealsInput(first, locale), { staleTime: FRESH_MS, ...options });
  return query;
}

/**
 * How many refurbished products are on sale, in all and per department — the
 * header's, the Categories page's and the home page's way into the section is
 * drawn only while there is something behind it.
 */
export function useRefurbishedSummary() {
  const query = trpc.commerce.refurbishedSummary.useQuery(undefined, { staleTime: 5 * 60_000 });
  return query;
}

/**
 * Whether the shop has nothing on sale at all — not a department, not the
 * refurbished section. False until both have answered, and for a read that
 * failed: "nothing on sale" is a claim about the shop (`ShopOpening`).
 */
export function useShopEmpty(): boolean {
  const shelf = useCatalog(HEADER_SHELF, { staleTime: 5 * 60 * 1000 });
  const refurbished = useRefurbishedSummary();
  return shelf.data?.length === 0 && refurbished.data?.total === 0;
}

/*
 * Reads that answer with whole storefront products — the same `shape` on the
 * server as `byHandle`'s, so a product found in one of them is the product.
 */
const SHELVES = new Set(["commerce.products.list", "commerce.products.byIds", "commerce.bestsellers", "commerce.trending", "search.products"]);

/**
 * The product as a shelf already holds it, and when that shelf was read.
 *
 * A card is a whole product: the list the home page, a department or a search
 * drew it from carries everything the product page draws. So opening one
 * starts from that copy and asks the server again behind it, rather than
 * drawing a grey outline for the length of a request whose answer is already
 * in the browser. The read stays the authority — it replaces the copy the
 * moment it lands, and a copy older than the cache allows is asked for again
 * at once.
 */
export function shelvedProduct(client: QueryClient, handle: string, locale: string): { product: Product; at: number } | null {
  for (const query of client.getQueryCache().getAll()) {
    const [path, key] = query.queryKey as [unknown, { input?: { locale?: string } } | undefined];
    if (!Array.isArray(path) || !SHELVES.has(path.join("."))) continue;
    if ((key?.input?.locale ?? "en") !== locale) continue;
    const data = query.state.data as Product[] | { products?: Product[] } | undefined;
    const list = Array.isArray(data) ? data : data?.products;
    const product = list?.find(entry => entry?.handle === handle);
    if (product) return { product, at: query.state.dataUpdatedAt };
  }
  return null;
}

/**
 * Every product the shelves already hold in this language, once each — what
 * the search box suggests from while the server's answer is on its way.
 */
export function shelvedProducts(client: QueryClient, locale: string): Product[] {
  const seen = new Map<string, Product>();
  for (const query of client.getQueryCache().getAll()) {
    const [path, key] = query.queryKey as [unknown, { input?: { locale?: string } } | undefined];
    if (!Array.isArray(path) || !SHELVES.has(path.join("."))) continue;
    if ((key?.input?.locale ?? "en") !== locale) continue;
    const data = query.state.data as Product[] | { products?: Product[] } | undefined;
    for (const product of (Array.isArray(data) ? data : data?.products) ?? []) {
      if (product?.id && !seen.has(product.id)) seen.set(product.id, product);
    }
  }
  return [...seen.values()];
}

export function useProductByHandle(handle: string) {
  const { locale } = useTranslation();
  const client = useQueryClient();
  const query = trpc.commerce.products.byHandle.useQuery(productInput(handle, locale), {
    enabled: Boolean(handle),
    staleTime: FRESH_MS,
    initialData: () => (handle ? shelvedProduct(client, handle, locale)?.product : undefined),
    initialDataUpdatedAt: () => (handle ? shelvedProduct(client, handle, locale)?.at : undefined),
  });
  return query;
}

/**
 * Products named by id, in the order named — a wishlist, a gift list, Saved.
 *
 * They looked their ids up in the newest hundred products (Saved in the newest
 * sixty), so a list holding anything older showed a bare number for its name
 * and a giver could not buy it. This asks for exactly those ids. While it does,
 * whatever the shelves in this tab already hold is drawn as a placeholder, so
 * a list somebody reached from the shop draws at once; `isPlaceholderData`
 * says when the answer is not the server's yet, which is when "no longer
 * available" must not be counted.
 */
export function useProductsByIds(ids: string[], options: { enabled?: boolean } = {}) {
  const { locale } = useTranslation();
  const client = useQueryClient();
  const wanted = [...new Set(ids)].slice(0, MAX_PRODUCTS_BY_ID);
  const query = trpc.commerce.products.byIds.useQuery({ ids: wanted, locale }, {
    staleTime: FRESH_MS,
    enabled: (options.enabled ?? true) && wanted.length > 0,
    placeholderData: previous => {
      const held = new Map(shelvedProducts(client, locale).map(product => [product.id, product]));
      for (const product of previous ?? []) held.set(product.id, product);
      return wanted.flatMap(id => held.get(id) ?? []);
    },
  });
  const products = wanted.length === 0 ? [] : query.data ?? [];
  return {
    query,
    products,
    byId: new Map(products.map(product => [product.id, product])),
    /** Every id has the server's answer, so one with no product really is gone. */
    settled: wanted.length === 0 || (query.isSuccess && !query.isPlaceholderData),
    /** How many of the ids the shop no longer shows — counted only once settled. */
    missing: query.isSuccess && !query.isPlaceholderData ? wanted.length - products.length : 0,
    /** Nothing the shelves held could stand in for every id, so the page has to wait. */
    waiting: wanted.length > 0 && !query.isError && (query.isPending || (query.isPlaceholderData && products.length < wanted.length)),
  };
}
