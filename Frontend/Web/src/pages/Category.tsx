/**
 * Category listing: the page a department link actually leads to.
 *
 * Before this, clicking a category scrolled the home page to a rail showing
 * four of its products. That is a teaser, not a department — there was no way
 * to see everything in one, no way to narrow it, and no link to send anyone.
 *
 * Filters live in the query string rather than in state alone, so a narrowed
 * list is a thing you can bookmark, share and go back to. The sidebar's facets
 * are derived from the products on the page, so they describe this catalog
 * rather than an assumed one.
 *
 * It is also the search results page. `/search?q=lamp` is the whole catalog
 * narrowed by a term, and a department page takes the same `q`, so pressing
 * Enter in the header lands on the layout every department already has —
 * filters, sort, the empty state — rather than on a model's answer.
 */
import { failedToLoad } from "@/lib/queryState";
import { toastHeart } from "@/lib/heartToast";
import { DEPARTMENT_SHELF, shelfAddressOf, useBrowseShelf, useRefurbishedSummary, useShopEmpty } from "@/hooks/useCatalog";
import { REFURBISHED_PATH, refurbishedPath } from "@/lib/refurbished";
import { SEARCH_LIMIT } from "@/lib/routeData";
import { SponsoredShelf } from "@/components/product/SponsoredShelf";
import { FilterOne, FilterPanes, FilterRail } from "@/components/browse/FilterPanel";
import { isTick, useFilterWords } from "@/components/browse/filterWords";
import { DealShelves } from "@/components/browse/DealShelves";
import { dealShelves } from "@shared/commerce/deals";
import { ProductCard } from "@/components/product/ProductCard";
import { QuickView } from "@/components/product/QuickView";
import { BUTTON_PRIMARY, Breadcrumbs, EmptyState, PageBody, PageHeading } from "@/components/layout/Page";
import { ShopOpening } from "@/components/layout/ShopOpening";
import { usePageChrome } from "@/components/layout/StorefrontShell";
import { useCustomer } from "@/contexts/CustomerContext";
import { trpc } from "@/lib/trpc";
import { SITE_URL, usePageMeta, withTitle } from "@/hooks/usePageMeta";
import { useTranslation } from "@/hooks/useTranslation";
import { useOverlay } from "@/hooks/useOverlay";
import {
  activeFilterCount,
  browse,
  categoryFromSlug,
  categorySlug,
  knownCategories,
  applyFilters,
  sortProducts,
  searchPath,
  searchTermFrom,
  searchWithTerm,
  EMPTY_FILTERS,
  facetCounts,
  facetsFor,
  filtersFromSearch,
  productsInCategory,
  BROWSE_SORTS,
  clearFilterGroup,
  chipRows,
  filterGroups,
  type BrowseFilters,
  type BrowseSort,
  type FilterGroup,
  type FilterGroupKey,
} from "@shared/commerce/browse";
import type { Product } from "@shared/commerce/types";
import { ALL_DEPARTMENTS, SHOP_DEPARTMENTS, hiddenFromShop } from "@shared/commerce/departments";
import { categoryMessageKey } from "@/content/homeLayout";
import { departmentMeta, privatePageMeta, refurbishedMeta } from "@shared/seo";
import { findSubcategory, subcategoriesOf, subcategoryName, type Subcategory } from "@shared/commerce/subcategories";
import { shownSubcategoryPicture } from "@shared/commerce/subcategoryPictures";
import { SubcategoryIcon } from "@/components/browse/SubcategoryIcon";
import { DepartmentArt } from "@/components/browse/DepartmentArt";
import { appPath } from "@/lib/basePath";
import { filterFieldsFor, type FilterField } from "@shared/commerce/filterFields";
import { occasionFromSlug, productsForOccasion } from "@shared/commerce/occasions";
import { curatedProducts, occasionName } from "@shared/commerce/occasionDesk";
import { OccasionBanner } from "@/components/home/ProductShelf";
import type { MessageKey } from "@shared/i18n/dictionary";
import {
  ArrowUpDown, BadgePercent, Banknote, Check, ChevronDown, LayoutGrid, ListFilter, PackageOpen, Recycle, SlidersHorizontal, Star, Store, Tag, Truck, X,
  type LucideIcon,
} from "lucide-react";
import { useEffect, useMemo, useRef, useState } from "react";
import { Link, useLocation, useRoute, useSearch } from "wouter";
import { matchesSearch } from "@shared/commerce/search";
import { isolate } from "@/lib/isolate";
import { PageSearchMissed } from "@/components/layout/PageSearch";
import { StoresSellingRow } from "@/components/store/StoresSellingRow";
import { Select } from "@/components/ui/Select";
import { NoticeDot } from "@/components/ui/CountBadge";
import { useMediaQuery } from "@/hooks/useMediaQuery";

const SORT_LABELS: Record<BrowseSort, MessageKey> = {
  relevance: "browse.sort.relevance",
  "price-low": "browse.sort.priceLow",
  "price-high": "browse.sort.priceHigh",
  discount: "browse.sort.discount",
  rating: "browse.sort.rating",
  newest: "browse.sort.newest",
};

/* Each filter group's picture on its chip, after the owner's reference: a
   tag for brands, a note for price, a badge for offers. */
const GROUP_ICONS: Record<Exclude<FilterGroupKey, `option:${string}` | `spec:${string}`>, LucideIcon> = {
  offers: BadgePercent,
  brand: Tag,
  price: Banknote,
  category: LayoutGrid,
  rating: Star,
  seller: Store,
  speed: Truck,
};

/** Which sheet a phone has open: every filter, one group of them, or the sort. */
type Sheet = { kind: "filters"; group: FilterGroupKey | null } | { kind: "sort" };

export default function Category() {
  const [, params] = useRoute("/category/:slug");
  const [onSearchPage] = useRoute("/search");
  /*
   * The refurbished section, on the owner's word ("a section for used
   * products, completely separate from the new products"): this page over the
   * refurbished shelf alone, at its own addresses, with its own search — the
   * new shop's shelf never holds a refurbished product, and this one holds
   * nothing else (`Shared/commerce/condition.ts`).
   */
  const [onRefurbishedAll] = useRoute(REFURBISHED_PATH);
  const [, refurbishedParams] = useRoute(`${REFURBISHED_PATH}/:slug`);
  const refurbished = onRefurbishedAll || Boolean(refurbishedParams);
  const [location, navigate] = useLocation();
  const { t, locale } = useTranslation();
  const { heartedIds, toggleSaved } = useCustomer();
  const slug = onSearchPage ? "all" : refurbished ? refurbishedParams?.slug ?? "all" : params?.slug ?? "all";
  /*
   * wouter's `location` is the path only, so the query string is read from the
   * browser — again whenever the address moves, the page's own search writing
   * its words into it in place included. Never `useSearch`'s own answer, which
   * wouter has decoded once: a brand called "Dolce, Co" is written with its
   * comma escaped twice (`brandPath`), and read decoded it was two brands
   * nobody sells.
   */
  const addressQuery = useSearch();
  const [queryString, setQueryString] = useState(() => window.location.search);
  useEffect(() => { setQueryString(window.location.search); }, [location, addressQuery]);
  /* The page's own shelf from the server, looked for over everything on sale
     (`browseShelfInputs`): a department's, a subcategory's (`?sub=`), the
     shop's savings, a season's, and the whole of a brand ticked — never the
     shop's newest hundred narrowed here. */
  const { shelf, products: catalog, looking, unread } = useBrowseShelf(shelfAddressOf(slug, refurbished, queryString, onSearchPage));
  /* The departments the section holds, for its chips, counted by the server. */
  const refurbishedCounts = useRefurbishedSummary();

  const [sheet, setSheet] = useState<Sheet | null>(null);
  const [quickProduct, setQuickProduct] = useState<Product | null>(null);
  useOverlay(sheet !== null, () => setSheet(null));
  /* Focus goes into a sheet as it opens — after `useOverlay`, which records
     the opener to hand it back to. */
  const sheetClose = useRef<HTMLButtonElement>(null);
  useEffect(() => { if (sheet) sheetClose.current?.focus(); }, [sheet]);

  const basePath = onSearchPage ? "/search" : refurbished ? refurbishedPath(slug) : `/category/${slug}`;
  /* Grocery's old address is the whole shop, and says so in the address too:
     the shop shows no Grocery while it waits for NetLet Groceries, on the
     owner's word, and a link already shared still lands somewhere useful. */
  useEffect(() => {
    if (!hiddenFromShop(slug)) return;
    navigate(`${refurbished ? refurbishedPath("all") : "/category/all"}${window.location.search}`, { replace: true });
  }, [slug, refurbished, navigate]);

  /* What the URL searched for; the header field starts from it and Enter writes it back. */
  const term = searchTermFrom(queryString);

  const categories = useMemo(
    () => knownCategories(SHOP_DEPARTMENTS.map(department => department.name), catalog),
    [catalog],
  );
  const category = categoryFromSlug(slug, categories);
  const filters: BrowseFilters = useMemo(
    () => filtersFromSearch(queryString, category),
    [queryString, category],
  );
  /*
   * The Deals page searches itself, on the owner's word ("the search bar
   * should only search for what's in the specific page … deals"): the header's
   * field reads "Search deals" there and narrows the deals on the page, never
   * the shop (`PageSearch.tsx`).
   */
  const onDeals = !onSearchPage && !refurbished && category === "all" && filters.onOffer;
  /* The department row marks where the shopper is; a search spans them all, so it marks none. */
  usePageChrome({
    activeDepartment: onSearchPage || refurbished ? null : category === "all" ? ALL_DEPARTMENTS.query : category,
    /* The section searches itself, as the Deals page does: the header's field narrows what is here. */
    pageSearch: onDeals ? { placeholder: "search.inDeals" } : refurbished ? { placeholder: "search.inRefurbished" } : null,
  });

  /*
   * A search is answered by the server, over the whole catalogue
   * (`Backend/src/services/productSearch.ts`). It used to run here, over the hundred newest
   * products this page had fetched, so the hundred-and-first could not be
   * found by any search. The page searches what the address says — the term
   * Enter wrote — not every keystroke in the header field, so a results page
   * is the same page for anybody holding the link.
   */
  const typed = term.trim();
  /* On the Deals page the words narrow the deals here; anywhere else they search the shop. */
  const searching = typed.length > 0 && !onDeals && !refurbished;
  const answer = trpc.search.products.useQuery(
    /* With the stores that sell what matched, drawn over the products (`StoresSellingRow`). */
    { q: typed, department: category === "all" ? null : category, locale, limit: SEARCH_LIMIT, stores: true },
    { enabled: searching, placeholderData: previous => previous, staleTime: 30_000 },
  );
  const matched = useMemo(() => (searching ? answer.data?.products ?? [] : []), [searching, answer.data]);
  /*
   * An occasion's page (`?occasion=`). NetLet may have curated it — its own
   * name, picture and chosen products, which the server answers — or taken
   * one of the calendar's over, or switched it off; so the page asks before
   * it draws, and the calendar's own rule decides only when NetLet has
   * nothing published at that address.
   */
  const occasionSlug = onSearchPage ? null : filters.occasion;
  const occasionPage = trpc.occasions.bySlug.useQuery(
    { slug: occasionSlug ?? "", locale },
    { enabled: Boolean(occasionSlug), staleTime: 60_000 },
  );
  const occasionLoading = Boolean(occasionSlug) && occasionPage.isLoading;

  // Facets describe what is in the department, before the sidebar narrows it —
  // otherwise ticking "Sony" would remove every other brand from the list you
  // used to tick it. On a search, what is in it is what the search found.
  const inCategory = useMemo(() => productsInCategory(catalog, category), [catalog, category]);
  /* An occasion's shelf, the products the stores tagged for it (`?occasion=`): the page, like a subcategory. */
  const curatedOccasion = occasionSlug ? occasionPage.data?.occasion ?? null : null;
  const activeOccasion = occasionSlug && !curatedOccasion && !occasionPage.data?.hidden ? occasionFromSlug(occasionSlug) : null;
  const chosenForOccasion = occasionPage.data?.products;
  /* A subcategory or an occasion is the page rather than a facet, so its facets are its own products'. */
  const inPage = useMemo(() => {
    const within = (products: Product[]) => (filters.sub ? products.filter(product => product.subcategory === filters.sub) : products);
    const narrowed = within(inCategory);
    /* NetLet's own: what it chose, in its order, then what the stores tagged for it. */
    if (curatedOccasion) return curatedProducts(curatedOccasion, within(productsInCategory(chosenForOccasion ?? [], category)), narrowed);
    /* An address naming no occasion, or one switched off, narrows to nothing, never to everything. */
    if (occasionSlug) return activeOccasion ? productsForOccasion(narrowed, activeOccasion) : [];
    return narrowed;
  }, [inCategory, filters.sub, activeOccasion, curatedOccasion, chosenForOccasion, occasionSlug, category]);
  /*
   * The Deals page, on the owner's word: the whole shop narrowed to what is on
   * offer — the Deals tab, and the footer's "On offer" — drawn as a shelf per
   * kind of thing (`DealShelves`) under the filter chips. "On offer" is the
   * page rather than a filter on it: it is not counted, not a chip, and
   * Clear all keeps it, and the facets are those of what is on offer, so a
   * brand ticked here has deals to show.
   */
  const dealsPage = onDeals;
  const shownFilters = useMemo(() => (dealsPage ? { ...filters, onOffer: false } : filters), [dealsPage, filters]);
  /*
   * A subcategory's own filters, on the owner's word ("in any subcategory, it
   * must show filter options specific to that category only"): its rows in
   * `subcategoryFields.ts`, every one whether or not a product says it yet.
   */
  const subDepartment = SHOP_DEPARTMENTS.find(entry => entry.slug === slug)?.slug ?? null;
  const pageFields = useMemo<FilterField[]>(
    () => (!onSearchPage && !searching && !refurbished && filters.sub ? filterFieldsFor(subDepartment, filters.sub) : []),
    [onSearchPage, searching, refurbished, filters.sub, subDepartment],
  );
  /* What the filters are made from and counted over: the page before anything is ticked. */
  const unfiltered = useMemo(
    () => (searching ? matched : dealsPage ? applyFilters(inPage, { ...EMPTY_FILTERS, onOffer: true }) : inPage),
    [searching, matched, inPage, dealsPage],
  );
  const facets = useMemo(() => facetsFor(unfiltered, pageFields), [unfiltered, pageFields]);
  /* The occasion has already narrowed the page, so it is not asked of each product again. */
  const counts = useMemo(() => facetCounts(unfiltered, { ...shownFilters, occasion: null }), [unfiltered, shownFilters]);
  const words = useFilterWords(facets);

  /*
   * The server has already ranked the matches, corrected a misspelling when the
   * words as typed found nothing (said above the grid rather than silently
   * swapped), and counted what the whole shop has when a department had
   * nothing — "no phone" on the Beauty page is not "NetLet sells no phones".
   * The sidebar narrows what it found; a chosen order wins over the ranking.
   */
  const results = useMemo(() => {
    if (searching) {
      const narrowed = applyFilters(matched, filters);
      return filters.sort === "relevance" ? narrowed : sortProducts(narrowed, filters.sort);
    }
    if (occasionSlug) {
      /* The occasion has already narrowed the page (`inPage`); the facets narrow it further.
         One NetLet curated keeps the order it was chosen in until the shopper picks another. */
      const narrowed = applyFilters(inPage, { ...filters, occasion: null });
      return curatedOccasion && filters.sort === "relevance" ? narrowed : sortProducts(narrowed, filters.sort);
    }
    /* The Deals page narrowed by its own search: the deals whose words hold every word typed. */
    if ((dealsPage || refurbished) && typed) return browse(catalog, filters).filter(product => matchesSearch(product, typed));
    return browse(catalog, filters);
  }, [searching, catalog, matched, filters, occasionSlug, inPage, curatedOccasion, dealsPage, refurbished, typed]);
  /* A brand whose products are all older than the page's hundred is still
     being looked for: an outline, never "no products match". */
  const isLoading = (searching ? answer.isLoading : shelf.isLoading || (looking && results.length === 0)) || occasionLoading;
  /* Only a read with nothing to show is an error here: a refresh that fails
     behind a grid already drawn leaves the grid (`failedToLoad`). A brand that
     could not be looked for past the page's hundred is one too — "no products
     match" would be a claim about the shop nobody had asked. */
  const asked = searching ? answer : !failedToLoad(shelf) && !results.length && unread ? unread : shelf;
  const error = failedToLoad(asked) ? asked.error : null;
  const refetch = asked.refetch;
  /*
   * The stores that sell it, over the products, on the owner's word: what a
   * search found (asked with the search), or what a subcategory or a whole
   * department holds (`storesSelling`) — not the Deals page or an occasion,
   * which are shelves of their own.
   */
  const asksStores = !onSearchPage && !searching && category !== "all" && !dealsPage && !occasionSlug && !refurbished;
  const subStores = trpc.commerce.storesSelling.useQuery(
    { department: category, sub: filters.sub, locale },
    { enabled: asksStores, staleTime: 5 * 60 * 1000 },
  );
  const sellingStores = searching ? answer.data?.stores ?? [] : asksStores ? subStores.data ?? [] : [];
  const storeHref = (slug: string) => `/stores/${encodeURIComponent(slug)}${searching ? `?q=${encodeURIComponent(typed)}` : `?dept=${categorySlug(category)}`}`;
  const correctedTo = searching ? answer.data?.correctedTo ?? null : null;
  const elsewhere = searching && category !== "all" && !results.length ? answer.data?.elsewhere ?? 0 : 0;
  /* More matched than one page holds: the best of them are here, and the page says how many there were. */
  const moreThanShown = searching && answer.data && answer.data.total > matched.length ? answer.data.total : 0;

  // Translated where NetLet knows the department, shown as the merchant typed
  // it otherwise — a product type is their words, not ours.
  /* A department NetLet keeps, by the slug in the address — its subcategories are the chips under the heading. */
  const knownDepartment = SHOP_DEPARTMENTS.find(entry => entry.slug === slug);
  const activeSub = onSearchPage ? null : findSubcategory(knownDepartment?.slug, filters.sub);
  const translatedName = category === "all" ? null : categoryMessageKey(category);
  const departmentName = category === "all"
    ? t("browse.allProducts")
    : translatedName ? t(translatedName) : category;
  /* A search reads as what was searched for, in the department it was searched in. */
  const searched = dealsPage || refurbished ? "" : typed;
  /* The footer's "New arrivals" and "On offer" land here with a sort or a
     filter, and the heading read "All products" for both — the list was
     right and the page said it was something else. Named when the view is
     exactly that and nothing more. */
  /* The deals with nothing else narrowing them, which can only be empty because nothing is on offer. */
  const dealsView = dealsPage && !typed && activeFilterCount(shownFilters) === 0;
  /* The section, or one of its departments, with nothing in it: never "no products match" over a filter nobody set. */
  const refurbishedView = refurbished && !typed && activeFilterCount(filters) === 0 && !filters.sub;
  const viewName = category === "all" && !searched
    ? dealsPage ? t("nav.deals")
      : filters.sort === "newest" && activeFilterCount(filters) === 0 ? t("footer.newArrivals")
      : null
    : null;
  const title = refurbished && !activeSub
    ? category === "all" ? t("refurbished.title") : t("refurbished.inDepartment", { name: departmentName })
    : searched
    ? category === "all" ? t("browse.searchTitle", { query: searched }) : t("browse.searchInTitle", { query: searched, name: departmentName })
    : viewName ?? (curatedOccasion
      ? occasionName(curatedOccasion, locale === "ar")
      : activeOccasion ? t(activeOccasion.label) : activeSub ? subcategoryName(activeSub, locale === "ar") : departmentName);

  /* A department page is a page to be found; a search or a filtered view is not. */
  usePageMeta(
    refurbished
      ? !typed && !activeFilterCount(filters) && !filters.sub && (slug === "all" || knownDepartment)
        ? withTitle(refurbishedMeta(SITE_URL, knownDepartment ? { name: knownDepartment.name, slug: knownDepartment.slug } : undefined), title)
        : privatePageMeta(title)
      : !onSearchPage && !searched && !activeFilterCount(filters) && !filters.sub && !filters.occasion && knownDepartment
      ? withTitle(departmentMeta(knownDepartment.name, knownDepartment.slug, SITE_URL), title)
      : privatePageMeta(title),
  );

  const activeCount = activeFilterCount(shownFilters);
  /*
   * A page with nothing on it before anything is ticked has nothing to sort
   * and nothing to filter by, so it draws neither: a pill, three chips and an
   * empty box headed "Filters" stood over "nothing here yet".
   */
  const bare = !isLoading && !error && unfiltered.length === 0 && activeCount === 0;
  const shopEmpty = useShopEmpty();
  /*
   * A department holding more than its page's hundred says which hundred and
   * how many there are, rather than "100 products" over a shelf of 143 — the
   * count is the server's (`departmentCounts`, the navigation's own).
   */
  const departmentTotals = trpc.commerce.departmentCounts.useQuery(undefined, { staleTime: 5 * 60_000 });
  /* A subcategory's page says the same of its own shelf, and a full
     department's chips count its whole shelf, from the Categories page's own
     counts — asked only once a hundred is full, since under it the shelf is
     every product and counts itself. */
  const quotesTotal = Boolean(knownDepartment) && !refurbished && !dealsPage && !searching && !onSearchPage;
  const shelfSize = shelf.data?.length ?? 0;
  const shelfFull = quotesTotal && shelfSize >= DEPARTMENT_SHELF;
  const subTotals = trpc.commerce.subcategoryCounts.useQuery(undefined, { staleTime: 5 * 60_000, enabled: shelfFull });
  const departmentTotal = !quotesTotal || !knownDepartment ? 0
    : filters.sub ? subTotals.data?.[knownDepartment.slug]?.[filters.sub] ?? 0
    : departmentTotals.data?.[knownDepartment.slug] ?? 0;
  const shelfCapped = departmentTotal > shelfSize && activeCount === 0 && !occasionSlug ? departmentTotal : 0;
  /* Everything has no count of its own to quote (a product in no department
     counts toward none), so a full shelf says it is the newest ones. */
  const everythingCapped = !knownDepartment && !refurbished && !dealsPage && !searching && !onSearchPage && activeCount === 0
    && !filters.sub && !occasionSlug && shelfSize >= DEPARTMENT_SHELF;
  /* How many of this shelf's products each subcategory holds, and the chips worth a press. */
  const wholeShelfCounts = shelfFull && knownDepartment ? subTotals.data?.[knownDepartment.slug] : undefined;
  const subCounts = useMemo(() => {
    if (wholeShelfCounts) return new Map(Object.entries(wholeShelfCounts));
    const counted = new Map<string, number>();
    for (const product of inCategory) if (product.subcategory) counted.set(product.subcategory, (counted.get(product.subcategory) ?? 0) + 1);
    return counted;
  }, [inCategory, wholeShelfCounts]);
  /* The pictures a subcategory's chip leads with: the one kept on the portal,
     else the subcategory's own file (`shownSubcategoryPicture`), so the chips
     draw their files at once and the list only stands a kept one in. */
  const subPictures = trpc.subcategoryPictures.list.useQuery(undefined, { staleTime: 5 * 60_000, enabled: Boolean(knownDepartment) }).data;
  const subChips = knownDepartment && !searching && !onSearchPage
    ? subcategoriesOf(knownDepartment.slug).filter(entry => (subCounts.get(entry.slug) ?? 0) > 0 || entry.slug === filters.sub)
    : [];
  /* The departments of the refurbished section with something in them, in the departments' own order. */
  const refurbishedDepartments = useMemo(() => {
    const counts = refurbishedCounts.data?.departments ?? {};
    return SHOP_DEPARTMENTS.flatMap(department => ((counts[department.slug] ?? 0) > 0 ? [{ department, count: counts[department.slug] ?? 0 }] : []));
  }, [refurbishedCounts.data]);

  /** Writes the filters into the URL, which is the only place they live. */
  const setFilters = (patch: Partial<BrowseFilters>) => {
    const next = { ...filters, ...patch };
    const query = searchWithTerm(next, term);
    navigate(`${basePath}${query}`, { replace: true });
    setQueryString(query);
  };

  /*
   * A subcategory is a page of its own, with its own filters: a press on one
   * goes there as a new page, so Back comes back to the department, and the
   * rows the last subcategory filtered by do not follow it.
   */
  const openSub = (sub: string | null) => {
    if ((sub ?? null) === (filters.sub ?? null)) return;
    const query = searchWithTerm({ ...filters, sub, specs: {} }, term);
    navigate(`${basePath}${query}`);
    setQueryString(query);
  };

  const selectCategory = (nextCategory: string) => {
    // Switching department drops the old one's filters: a brand that existed in
    // Electronics rarely exists in Grocery, and carrying it over lands the
    // shopper on an empty page they did not ask for.
    setSheet(null);
    const target = nextCategory === "all" ? "all" : categorySlug(nextCategory);
    /* The search term survives a change of department; the facets do not. */
    const query = searchWithTerm({ ...EMPTY_FILTERS, sort: filters.sort }, term);
    navigate(`${refurbished ? refurbishedPath(target) : `/category/${target}`}${query}`);
    setQueryString(query);
  };

  /* Clears the facets and keeps what was searched for: "Clear all" sits beside the filters, not the search box. */
  const clearAll = () => {
    /* The subcategory or the occasion is the page, not a filter, so it stays. */
    const query = searchWithTerm({ ...EMPTY_FILTERS, sub: filters.sub, occasion: filters.occasion, onOffer: dealsPage }, term);
    navigate(`${basePath}${query}`, { replace: true });
    setQueryString(query);
  };




  /** The removable chips above the grid, one per selected value. */
  const chips: { key: string; label: string; clear: () => void }[] = [
    ...filters.brands.map(brand => ({
      key: `brand-${brand}`,
      label: brand,
      clear: () => setFilters({ brands: filters.brands.filter(entry => entry !== brand) }),
    })),
    ...filters.sellers.map(seller => ({
      key: `seller-${seller}`,
      label: t("browse.soldBy", { name: seller }),
      clear: () => setFilters({ sellers: filters.sellers.filter(entry => entry !== seller) }),
    })),
    ...filters.speeds.map(speed => ({
      key: `speed-${speed}`,
      label: t(`speed.${speed}` as MessageKey),
      clear: () => setFilters({ speeds: filters.speeds.filter(entry => entry !== speed) }),
    })),
    ...Object.entries(filters.options).flatMap(([name, values]) => values.map(value => ({
      key: `opt-${name}-${value}`,
      label: `${name}: ${value}`,
      clear: () => setFilters({ options: { ...filters.options, [name]: values.filter(entry => entry !== value) } }),
    }))),
    ...Object.entries(filters.specs).flatMap(([key, values]) => values.map(value => ({
      key: `spec-${key}-${value}`,
      /* A filter of one tick is its own name: "Noise cancelling", not "Noise cancelling: Yes". */
      label: isTick(words.fieldOf(`spec:${key}`)) ? words.title(`spec:${key}`) : `${words.title(`spec:${key}`)}: ${words.answer(`spec:${key}`, value)}`,
      clear: () => setFilters({ specs: { ...filters.specs, [key]: values.filter(entry => entry !== value) } }),
    }))),
    ...(filters.minPrice !== null || filters.maxPrice !== null ? [{
      key: "price",
      label: words.band({ min: filters.minPrice, max: filters.maxPrice }),
      clear: () => setFilters({ minPrice: null, maxPrice: null }),
    }] : []),
    ...(filters.minRating !== null ? [{
      key: "rating",
      label: t("browse.ratingAndUp", { stars: filters.minRating }),
      clear: () => setFilters({ minRating: null }),
    }] : []),
    ...(filters.inStock ? [{ key: "stock", label: t("browse.inStock"), clear: () => setFilters({ inStock: false }) }] : []),
    ...(shownFilters.onOffer ? [{ key: "offer", label: t("browse.onOffer"), clear: () => setFilters({ onOffer: false }) }] : []),
    ...(filters.express ? [{ key: "express", label: t("browse.expressOnly"), clear: () => setFilters({ express: false }) }] : []),
  ];

  /*
   * On a phone, sort and filter are the owner's reference: a row of chips
   * under the title, one per group that can narrow the page (`filterGroups`),
   * each opening that group alone; and a navy "Sort | Filter" pill at the end
   * of the title's line, with a dot while anything is ticked — at the top of
   * the page, on the owner's word ("move the sort and filter option to the
   * top, not here at the bottom"): it floated over the tab bar, where it
   * covered the grid's foot and folded the assistant to its mark. A wide
   * screen keeps its sidebar and its sort beside the title — one structure at
   * a time, never both with one hidden.
   */
  const wide = useMediaQuery("(min-width: 1024px)");
  const groups = useMemo(() => filterGroups(facets, shownFilters), [facets, shownFilters]);
  /* On the Deals page a change never takes "On offer" away: it is the page. */
  const setShownFilters = (patch: Partial<BrowseFilters>) => setFilters(dealsPage ? { ...patch, onOffer: true } : patch);
  /* Starts with the word drawn, so somebody driving the page by voice can say it. */
  const filtersLabel = activeCount ? `${t("browse.filter")}, ${activeCount}` : undefined;
  /*
   * The phone's two rows, on the owner's word: on a department's page its
   * subcategories, compact and in one line that scrolls; on a subcategory's
   * its own filters; and always Store, Brand and Price under them.
   */
  const onSubPage = pageFields.length > 0;
  const pageKind = onSubPage ? "subcategory" : subChips.length && !filters.sub ? "department" : "other";
  const rows = chipRows(groups, shownFilters, pageKind);
  const openGroup = sheet?.kind === "filters" ? sheet.group : null;
  const openGroupActive = openGroup ? groups.find(group => group.key === openGroup)?.active ?? 0 : 0;
  const sortSelect = (className: string) => (
    <Select
      aria-label={t("browse.sortBy")}
      value={filters.sort}
      onChange={event => setFilters({ sort: event.target.value as BrowseSort })}
      className={className}
    >
      {BROWSE_SORTS.map(sort => <option key={sort} value={sort}>{t(SORT_LABELS[sort])}</option>)}
    </Select>
  );

  /*
   * A chip of the phone's top row says what it is narrowed to: "Storage: 256
   * GB" for one answer, how many for several, and its own name alone for a
   * filter that is one tick.
   */
  const chipTicked = (group: FilterGroup): string | null => {
    if (group.active !== 1) return null;
    if (group.key.startsWith("spec:")) return isTick(words.fieldOf(group.key)) ? "" : words.answer(group.key, shownFilters.specs[group.key.slice("spec:".length)]?.[0] ?? "");
    if (group.key.startsWith("option:")) return shownFilters.options[group.key.slice("option:".length)]?.[0] ?? null;
    return null;
  };
  const filterProps = { facets, filters: shownFilters, counts, groups, onChange: setShownFilters, onSelectCategory: selectCategory };

  return (
    <>
      <PageBody>
        <Breadcrumbs
          trail={onSearchPage
            ? [{ label: t("browse.searchCrumb") }]
            : refurbished
              ? category === "all"
                ? [{ label: t("refurbished.title") }]
                : activeSub
                ? [{ label: t("refurbished.title"), href: REFURBISHED_PATH }, { label: departmentName, href: basePath }, { label: subcategoryName(activeSub, locale === "ar") }]
                : [{ label: t("refurbished.title"), href: REFURBISHED_PATH }, { label: departmentName }]
            : dealsPage
              ? [{ label: t("nav.deals") }]
              : activeSub
              ? [{ label: departmentName, href: basePath }, { label: subcategoryName(activeSub, locale === "ar") }]
              : curatedOccasion || activeOccasion
              ? [{ label: departmentName, href: basePath }, { label: curatedOccasion ? occasionName(curatedOccasion, locale === "ar") : t(activeOccasion!.label) }]
              : [{ label: departmentName }]}
        />
        {/* One of NetLet's occasions with a picture opens on it, over its name. */}
        {curatedOccasion?.imageUrl && !searched ? <OccasionBanner src={curatedOccasion.imageUrl} eager /> : null}
        {/* The count under the name rather than as the heading: "No results for Beauty"
            read as a search that failed, for a department that simply has nothing yet. */}
        <PageHeading
          title={title}
          note={
            <span aria-live="polite">
              {isLoading || error ? "\u00a0" : dealsPage && typed
                ? t("deals.searchShown", { term: isolate(typed), count: results.length })
                : refurbished && typed
                ? t("refurbished.searchShown", { term: isolate(typed), count: results.length })
                : results.length === 0
                ? t("browse.countNone")
                : results.length === 1
                  ? t("browse.countOne")
                  : moreThanShown
                    ? t("browse.countBestOf", { count: results.length, total: moreThanShown })
                    : shelfCapped
                    ? t("browse.countNewestOf", { count: results.length, total: shelfCapped })
                    : everythingCapped
                    ? t("browse.countNewest", { count: results.length })
                    : t("browse.countMany", { count: results.length })}
            </span>
          }
          actions={bare ? undefined : wide ? (
            <label className="flex cursor-pointer items-center gap-2 rounded-xl border border-[#d5dfeb] bg-white transition-colors hover:bg-[#f0f2f5] px-3 py-2 text-[13px] font-bold text-[#536b8c] has-[:focus-visible]:outline-2 has-[:focus-visible]:outline-offset-2 has-[:focus-visible]:outline-[#f2683a]">
              <SlidersHorizontal className="size-3.5 shrink-0" aria-hidden />
              {t("browse.sortBy")}
              {sortSelect("bg-transparent font-extrabold text-[#0a285a] outline-none")}
            </label>
          ) : (
            /* Sort and Filter, one navy pill at the end of the title's line —
               level with the count, or under it when the title takes the
               line — rather than floating over the tab bar. */
            <div data-testid="sort-filter" className="flex h-11 items-center rounded-full bg-[#0a285a] text-white">
              <button
                type="button"
                aria-haspopup="dialog"
                aria-label={`${t("browse.sortBy")}: ${t(SORT_LABELS[filters.sort])}`}
                onClick={() => setSheet({ kind: "sort" })}
                className="flex h-full items-center gap-1.5 rounded-s-full ps-4 pe-3.5 text-[14px] font-bold hover:bg-white/[.12]"
              >
                {t("browse.sort")}
                <ArrowUpDown className="size-4" aria-hidden />
              </button>
              <span aria-hidden className="h-5 w-px bg-white/30" />
              <button
                type="button"
                aria-haspopup="dialog"
                aria-label={filtersLabel}
                onClick={() => setSheet({ kind: "filters", group: null })}
                className="relative flex h-full items-center gap-1.5 rounded-e-full ps-3.5 pe-4 text-[14px] font-bold hover:bg-white/[.12]"
              >
                {t("browse.filter")}
                <ListFilter className="size-4" aria-hidden />
                {activeCount ? <NoticeDot className="absolute end-2.5 top-2" /> : null}
              </button>
            </div>
          )}
        />

        {/* What refurbished means here, said once at the top of the section: the
            seller's own words say each product's condition, and the returns
            are the shop's own rules, the same as for anything new. */}
        {refurbished ? (
          <p className="-mt-2 mb-4 flex items-start gap-2.5 rounded-2xl border border-[#d7e7df] bg-[#f1f8f4] px-4 py-3 text-[14px] leading-6 text-[#1f4d36]">
            <Recycle className="mt-1 size-4 shrink-0" aria-hidden />
            <span>{t("refurbished.note")}</span>
          </p>
        ) : null}

        {/* The section's departments, each with how many it holds: a press
            opens that department of the refurbished section, never the new one's. */}
        {refurbished && category === "all" && refurbishedDepartments.length > 1 ? (
          <nav
            aria-label={t("refurbished.departments")}
            className="-mx-4 -mt-1 mb-4 flex gap-2 overflow-x-auto overflow-y-hidden px-4 pb-1 [scrollbar-width:none] sm:mx-0 sm:flex-wrap sm:overflow-visible sm:px-0"
          >
            {refurbishedDepartments.map(({ department, count }) => (
              <Link
                key={department.slug}
                href={refurbishedPath(department.slug)}
                className="flex h-10 shrink-0 items-center gap-1.5 rounded-full border border-[#d5dfeb] bg-white px-4 text-[14px] font-semibold text-[#0a285a] hover:bg-[#f0f2f5]"
              >
                {t(department.label)}
                <span className="ink-muted">{count}</span>
              </Link>
            ))}
          </nav>
        ) : null}

        {/* The department's subcategories, on the owner's word ("compact, in
            one line, where you can scroll through them"): the ones with
            something on this shelf. A press opens the subcategory as a page of
            its own, with its own filters, and Back comes back here. */}
        {subChips.length && !filters.sub ? (
          <div
            role="group"
            aria-label={t("categories.subcategories")}
            className="-mx-4 -mt-2 mb-1 flex gap-2 overflow-x-auto overflow-y-hidden px-4 py-1.5 [scrollbar-width:none] lg:mx-0 lg:px-0"
          >
            {[null, ...subChips].map(entry => {
              const pressed = (entry?.slug ?? null) === (filters.sub ?? null);
              const count = entry ? subCounts.get(entry.slug) ?? 0
                : wholeShelfCounts && knownDepartment ? departmentTotals.data?.[knownDepartment.slug] ?? inCategory.length : inCategory.length;
              return (
                <button
                  key={entry?.slug ?? "all"}
                  type="button"
                  aria-pressed={pressed}
                  onClick={() => openSub(entry?.slug ?? null)}
                  className={`compact-chip flex h-[34px] shrink-0 items-center gap-1.5 rounded-full border pe-3 ps-1 text-[13px] font-semibold ${
                    pressed ? "border-[#0a285a] bg-[#0a285a] text-white hover:bg-[#0d3372]" : "border-[#d5dfeb] bg-white text-[#0a285a] hover:bg-[#f0f2f5]"
                  }`}
                >
                  {/* Its picture first, on the owner's word ("icons shown in the
                      subcategories at the top"); All, the department's own. */}
                  {entry && knownDepartment
                    ? <ChipPicture entry={entry} picture={shownSubcategoryPicture(subPictures, knownDepartment.slug, entry.slug)} />
                    : knownDepartment ? (
                      <span aria-hidden className="grid size-[26px] shrink-0 place-items-center overflow-hidden rounded-full border border-[#e3e8ef] bg-white">
                        <DepartmentArt slug={knownDepartment.slug} className="size-[22px]" />
                      </span>
                    ) : null}
                  <span className="whitespace-nowrap">{entry ? subcategoryName(entry, locale === "ar") : t("categories.allSub")}</span>
                  <span className={pressed ? "text-white/80" : "ink-muted"}>{count}</span>
                </button>
              );
            })}
          </div>
        ) : null}

        {/* The row above Store, Brand and Price: a subcategory's own filters,
            or elsewhere the groups that are not those three — compact, one
            line, each opening its own group. */}
        {!wide && !bare && rows.top.length ? (
          <div
            role="group"
            aria-label={onSubPage ? t("browse.subFilters", { name: title }) : t("browse.moreFilters")}
            className="-mx-4 -mt-2 mb-1 flex gap-2 overflow-x-auto overflow-y-hidden px-4 py-1.5 [scrollbar-width:none]"
          >
            {rows.top.map(group => {
              const on = group.active > 0;
              const ticked = chipTicked(group);
              return (
                <button
                  key={group.key}
                  type="button"
                  aria-haspopup="dialog"
                  aria-label={on ? `${words.chip(group.key)}, ${ticked || group.active}` : undefined}
                  onClick={() => setSheet({ kind: "filters", group: group.key })}
                  className={`filter-chip compact-chip flex h-[34px] shrink-0 items-center gap-1.5 rounded-full border ps-3 pe-2.5 text-[13px] text-[#0a285a] ${
                    on ? "border-[#0a285a] bg-[#eef2f8] font-bold hover:bg-[#0a285a]/[.06]" : "border-[#d5dfeb] bg-white font-semibold hover:bg-[#f0f2f5]"
                  }`}
                >
                  <span dir="auto" className="max-w-[13rem] truncate whitespace-nowrap">{ticked ? `${words.chip(group.key)}: ${ticked}` : words.chip(group.key)}</span>
                  {on && ticked === null ? (
                    <span className="grid h-5 min-w-5 place-items-center rounded-full bg-[#0a285a] px-1.5 text-[11px] font-bold text-white">{group.active}</span>
                  ) : null}
                  <ChevronDown className="size-3.5 shrink-0 ink-muted" aria-hidden />
                </button>
              );
            })}
          </div>
        ) : null}

        {/* Store, Brand and Price, always, on the owner's word: three equal
            chips under the row above, each opening its own group. */}
        {!wide && !bare ? (
          <div role="group" aria-label={t("browse.filterBy")} className="mb-1 grid grid-cols-3 gap-2 py-1.5">
            {rows.main.map(group => {
              const Icon = GROUP_ICONS[group.key as keyof typeof GROUP_ICONS];
              const on = group.active > 0;
              return (
                <button
                  key={group.key}
                  type="button"
                  aria-haspopup="dialog"
                  aria-label={on ? `${words.chip(group.key)}, ${group.active}` : undefined}
                  onClick={() => setSheet({ kind: "filters", group: group.key })}
                  className={`filter-chip compact-chip flex h-9 min-w-0 items-center justify-center gap-1.5 rounded-full border px-2.5 text-[13px] text-[#0a285a] ${
                    on ? "border-[#0a285a] bg-[#eef2f8] font-bold hover:bg-[#0a285a]/[.06]" : "border-[#d5dfeb] bg-white font-semibold hover:bg-[#f0f2f5]"
                  }`}
                >
                  <Icon className="size-3.5 shrink-0 max-[359px]:hidden" aria-hidden />
                  <span className="truncate">{words.chip(group.key)}</span>
                  {on ? (
                    <span className="grid h-5 min-w-5 shrink-0 place-items-center rounded-full bg-[#0a285a] px-1.5 text-[11px] font-bold text-white">{group.active}</span>
                  ) : (
                    <ChevronDown className="size-3.5 shrink-0 ink-muted" aria-hidden />
                  )}
                </button>
              );
            })}
          </div>
        ) : null}

        {/* Then the stores that sell it, as the owner's picture draws a shop's
            brands: after the filters, over the products. */}
        {/* The row's outline holds its room only while there can be stores:
            on a page whose shelf has nothing in it, no store sells it, and the
            outline vanished from above "still being filled", which jumped up
            209px. */}
        <StoresSellingRow stores={sellingStores} hrefFor={storeHref} pending={searching ? answer.isLoading : asksStores && subStores.isLoading && (isLoading || inPage.length > 0)} />

        <div className={bare ? "" : "grid gap-6 lg:grid-cols-[264px_minmax(0,1fr)] lg:gap-7"}>
          {/* Sticky so the filters stay reachable through a long grid, and
              independently scrollable so a long facet list cannot trap the page. */}
          {bare ? null : <aside className="hidden lg:block">
            <div className="hide-scrollbar sticky top-[92px] max-h-[calc(100vh-112px)] overflow-y-auto rounded-2xl border border-[#e6e9ef] bg-white px-4 py-1">
              {/* Drawn once the products are in, and afresh on another page: which
                  groups open by themselves is decided as each is first drawn. */}
              {wide && !isLoading ? (
                <FilterRail key={`${slug}/${filters.sub ?? ""}/${typed}`} {...filterProps} active={activeCount} onClearAll={clearAll} />
              ) : (
                <div aria-hidden className="space-y-4 py-4">
                  {Array.from({ length: 6 }, (_, index) => <div key={index} className="h-16 animate-pulse rounded-xl bg-[#eef1f6]" />)}
                </div>
              )}
            </div>
          </aside>}

          <section aria-label={t("browse.resultsRegion")} className="min-w-0">
            {chips.length ? (
              <div className="mb-4 flex flex-wrap items-center gap-2">
                {chips.map(chip => (
                  <button
                    key={chip.key}
                    onClick={chip.clear}
                    aria-label={t("browse.remove", { name: chip.label })}
                    className="pressable inline-flex items-center gap-1.5 rounded-full border border-[#d5dfeb] bg-white px-3 py-1.5 text-[12px] font-bold text-[#0a285a] hover:border-[#f2683a] hover:bg-[#f0f2f5]"
                  >
                    <span dir="auto">{chip.label}</span>
                    <X className="size-3 ink-muted" aria-hidden />
                  </button>
                ))}
                <button onClick={clearAll} className="text-[12px] font-extrabold ink-accent underline underline-offset-4">
                  {t("browse.clearAll")}
                </button>
              </div>
            ) : null}

            {/* Paid placements for this department (3.3.15): a strip of their
                own above the grid, so the grid stays the order the shopper chose. */}
            {slug !== "all" && !searched && !refurbished ? (
              <SponsoredShelf
                slot="department"
                departmentSlug={slug}
                layout="strip"
                saved={heartedIds}
                onSave={product => toastHeart(toggleSaved(product.id), product.title, t)}
                onQuickView={setQuickProduct}
              />
            ) : null}

            {isLoading ? (
              <div className="mt-5 grid grid-cols-2 gap-3 sm:grid-cols-3 xl:grid-cols-4">
                {Array.from({ length: 8 }, (_, index) => (
                  <div key={index} className="h-[380px] animate-pulse rounded-2xl border border-[#d5dfeb] bg-white/60" />
                ))}
              </div>
            ) : error ? (
              <div className="mt-5">
                <EmptyState icon={<PackageOpen className="size-6" />} title={t("home.catalogSlow")} note={t("home.refreshNote")}>
                  <button type="button" onClick={() => void refetch()} className={BUTTON_PRIMARY}>{t("home.refreshCatalog")}</button>
                </EmptyState>
              </div>
            ) : results.length ? (
              <>
                {correctedTo ? (
                  <p className="mt-4 rounded-xl border border-[#e1e7ef] bg-white px-4 py-3 text-[14px] text-[#0a285a] [overflow-wrap:anywhere]" role="status">
                    {t("browse.showingFor", { term: correctedTo })}{" "}
                    <span className="ink-muted">{t("browse.noneFor", { term: typed })}</span>
                  </p>
                ) : null}
                {/* The cards are h3s, and the page heading is the result count,
                    so without this the outline skips a level. Hidden because
                    the region is already visibly obvious; it is the screen
                    reader's outline that needs the rung. */}
                {dealsPage ? (
                  <DealShelves
                    shelves={dealShelves(results, { deepestFirst: filters.sort === "relevance" })}
                    saved={heartedIds}
                    onSave={product => toastHeart(toggleSaved(product.id), product.title, t)}
                    onQuickView={setQuickProduct}
                  />
                ) : (
                <>
                <h2 className="sr-only">{t("browse.resultsRegion")}</h2>
                <div className="mt-5 grid grid-cols-2 gap-3 sm:grid-cols-3 xl:grid-cols-4">
                {results.map(product => (
                  <ProductCard
                    key={product.id}
                    product={product}
                    compact
                    saved={heartedIds.includes(product.id)}
                    onSave={() => toastHeart(toggleSaved(product.id), product.title, t)}
                    onQuickView={() => setQuickProduct(product)}
                  />
                ))}
                </div>
                </>
                )}
              </>
            ) : bare && shopEmpty ? (
              <div className="mt-5"><ShopOpening /></div>
            ) : (dealsPage || refurbished) && typed && !activeCount ? (
              <div className="mt-5"><PageSearchMissed term={typed} /></div>
            ) : refurbishedView ? (
              <div className="mt-5">
                <EmptyState
                  icon={<Recycle className="size-6" />}
                  title={category === "all" ? t("refurbished.empty") : t("refurbished.emptyIn", { name: departmentName })}
                  note={t("refurbished.emptyNote")}
                >
                  <Link href={category === "all" ? "/category/all" : REFURBISHED_PATH} className={BUTTON_PRIMARY}>
                    {t(category === "all" ? "refurbished.shopNew" : "refurbished.seeAll")}
                  </Link>
                </EmptyState>
              </div>
            ) : (
              <div className="mt-5">
                <EmptyState
                  icon={dealsView ? <BadgePercent className="size-6" /> : <PackageOpen className="size-6" />}
                  title={dealsView ? t("browse.noDeals") : elsewhere ? t("browse.emptyHere", { name: departmentName }) : activeCount ? t("browse.empty") : searched ? t("browse.emptySearch") : t("browse.emptyIn", { name: isolate(title) })}
                  note={dealsView ? t("browse.noDealsNote") : activeCount ? t("browse.emptyNote") : searched ? t("browse.emptySearchNote") : t("browse.emptyInNote")}
                >
                  {/* Nothing on offer is not a filter the shopper set: the way on is everything. */}
                  {dealsView ? (
                    <button type="button" onClick={() => { setSheet(null); navigate("/category/all"); setQueryString(""); }} className={BUTTON_PRIMARY}>
                      {t("browse.browseEverything")}
                    </button>
                  ) : elsewhere ? (
                    <Link href={searchPath(typed)} className={BUTTON_PRIMARY}>
                      {t(elsewhere === 1 ? "browse.searchAllOne" : "browse.searchAllMany", { count: elsewhere })}
                    </Link>
                  ) : activeCount ? (
                    <button type="button" onClick={clearAll} className={BUTTON_PRIMARY}>{t("browse.clearAll")}</button>
                  ) : activeSub && (departmentTotals.data?.[knownDepartment?.slug ?? ""] ?? 0) > 0 ? (
                    /* An empty subcategory's nearest shelf is its own department. */
                    <button type="button" onClick={() => openSub(null)} className={BUTTON_PRIMARY}>{t("browse.seeDepartment", { name: departmentName })}</button>
                  ) : (
                    /* Everything means everything: the search term goes as well. */
                    <button type="button" onClick={() => { setSheet(null); navigate("/category/all"); setQueryString(""); }} className={BUTTON_PRIMARY}>
                      {t("browse.browseEverything")}
                    </button>
                  )}
                </EmptyState>
              </div>
            )}
          </section>
        </div>
      </PageBody>

      {sheet?.kind === "sort" ? (
        <div className="sheet-scrim fixed inset-0 z-[70] bg-[#061b3b]/35 lg:hidden" onClick={() => setSheet(null)}>
          <div
            role="dialog"
            aria-modal="true"
            aria-labelledby="sort-sheet-title"
            className="sheet-rise absolute inset-x-0 bottom-0 rounded-t-[1.5rem] bg-background pb-[max(1rem,env(safe-area-inset-bottom))]"
            onClick={event => event.stopPropagation()}
          >
            <div className="flex items-center justify-between border-b border-[#e6e9ef] px-5 py-4">
              <h2 id="sort-sheet-title" className="text-[16px] font-extrabold text-[#0a285a]">{t("browse.sortBy")}</h2>
              <button ref={sheetClose} type="button" onClick={() => setSheet(null)} aria-label={t("common.close")} className="grid size-11 place-items-center rounded-full hover:bg-[#f0f2f5]">
                <X className="size-5 text-[#0a285a]" aria-hidden />
              </button>
            </div>
            <div role="radiogroup" aria-labelledby="sort-sheet-title" className="px-3 py-2">
              {BROWSE_SORTS.map(sort => {
                const chosen = filters.sort === sort;
                return (
                  <button
                    key={sort}
                    type="button"
                    role="radio"
                    aria-checked={chosen}
                    onClick={() => { setFilters({ sort }); setSheet(null); }}
                    className={`flex min-h-[52px] w-full items-center justify-between gap-3 rounded-xl px-3 text-start text-[15px] text-[#0a285a] hover:bg-[#f0f2f5] ${chosen ? "font-bold" : "font-medium"}`}
                  >
                    {t(SORT_LABELS[sort])}
                    {chosen ? <Check className="size-5 shrink-0 text-[#0a285a]" aria-hidden /> : null}
                  </button>
                );
              })}
            </div>
          </div>
        </div>
      ) : null}

      {sheet?.kind === "filters" ? (
        <div className="sheet-scrim fixed inset-0 z-[70] bg-[#061b3b]/35 lg:hidden" onClick={() => setSheet(null)}>
          <div
            role="dialog"
            aria-modal="true"
            aria-labelledby="filter-sheet-title"
            className={`sheet-rise absolute inset-x-0 bottom-0 flex flex-col overflow-hidden rounded-t-[1.5rem] bg-white ${openGroup ? "max-h-[78svh]" : "h-[86svh]"}`}
            onClick={event => event.stopPropagation()}
          >
            <div className="flex items-center justify-between gap-3 border-b border-[#e6e9ef] px-5 py-3">
              <h2 id="filter-sheet-title" dir="auto" className="min-w-0 truncate text-[16px] font-extrabold text-[#0a285a]">
                {openGroup ? words.title(openGroup) : t("browse.filters")}
              </h2>
              <div className="flex shrink-0 items-center gap-1">
                {openGroup ? (
                  openGroupActive ? (
                    <button type="button" onClick={() => setShownFilters(clearFilterGroup(shownFilters, openGroup))} className="min-h-11 px-2 text-[13px] font-extrabold ink-accent underline underline-offset-4">
                      {t("browse.clearGroup")}
                    </button>
                  ) : null
                ) : activeCount ? (
                  <button type="button" onClick={clearAll} className="min-h-11 px-2 text-[13px] font-extrabold ink-accent underline underline-offset-4">
                    {t("browse.clearAll")}
                  </button>
                ) : null}
                <button ref={sheetClose} type="button" onClick={() => setSheet(null)} aria-label={t("browse.closeFilters")} className="grid size-11 place-items-center rounded-full hover:bg-[#f0f2f5]">
                  <X className="size-5 text-[#0a285a]" aria-hidden />
                </button>
              </div>
            </div>
            {openGroup
              ? <div className="min-h-0 flex-1 overflow-y-auto px-5"><FilterOne {...filterProps} group={openGroup} /></div>
              : <FilterPanes {...filterProps} />}
            <div className="border-t border-[#e6e9ef] p-4 pb-[max(1rem,env(safe-area-inset-bottom))]">
              <button
                type="button"
                onClick={() => setSheet(null)}
                className="h-12 w-full rounded-full bg-[#0a285a] text-[15px] font-bold text-white hover:bg-[#0d3372]"
              >
                {t("browse.showResults", { count: results.length })}
              </button>
            </div>
          </div>
        </div>
      ) : null}
      <QuickView product={quickProduct} onClose={() => setQuickProduct(null)} />
    </>
  );
}

/**
 * A subcategory chip's picture: a white disc at the chip's start with the
 * subcategory's picture fitted whole, or its icon where the picture cannot be
 * read. For the eye alone; the chip's name is what a screen reader says.
 */
function ChipPicture({ entry, picture }: { entry: Subcategory; picture: string | null }) {
  const [failed, setFailed] = useState<string | null>(null);
  const shown = picture && failed !== picture ? picture : null;
  return (
    <span aria-hidden data-testid={`sub-chip-picture-${entry.slug}`} className="grid size-[26px] shrink-0 place-items-center overflow-hidden rounded-full border border-[#e3e8ef] bg-white text-[#2b3a55]">
      {shown
        ? <img src={appPath(shown)} alt="" loading="eager" decoding="async" width={26} height={26} onError={() => setFailed(shown)} className="size-full object-contain p-[2px]" />
        : <SubcategoryIcon icon={entry.icon} className="size-[15px]" />}
    </span>
  );
}
