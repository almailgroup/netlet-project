/**
 * The product list — the page a vendor lives on.
 *
 * Scope is not decided here. `products.list` returns one vendor's rows or
 * every vendor's depending on who asks, so this renders whatever it is given
 * and the store column only appears when there is more than one store in the
 * result — which is exactly when it carries information.
 *
 * Stock is summed across variants, because "3 of 4 variants are empty" is what
 * a vendor needs to see from a list, and the per variant figure is one click
 * away.
 *
 * **Every row is a link, not a clickable `<tr>`.** The row used to navigate on
 * click, which a keyboard could not reach at all and a middle-click could not
 * open in a new tab. The name is the link; the whole row still answers a
 * pointer, because a table people scan with a mouse should not make them aim.
 *
 * Below `md` the same rows are a list of cards. Seven columns do not fit a
 * phone, and a table that scrolls sideways hides the price and the delete
 * behind a drag that nobody discovers.
 *
 * **Filters are the server's**: department and stock level go in the query,
 * like the search, because a filter over one page reports a quiet shelf for a
 * store whose empty products are on page four. **A tick box beside each row
 * selects it for a bulk action** — publish, archive, back to draft, a price
 * change by percentage, stock received — and each product is then changed by
 * its own single-product rule, so the answer lists the ones refused and why
 * (`products.bulk`). The selection is the page in view, cleared when the page
 * or a filter changes, so nothing is acted on that is not on screen.
 */
import { usePausedSearch } from "@/hooks/usePausedSearch";
import { usePortalTitle } from "@/hooks/usePortalTitle";
import { conditionOf } from "@shared/commerce/condition";
import { AdminShell } from "@/components/admin/AdminShell";
import { DeleteProductDialog } from "@/components/admin/DeleteProductDialog";
import { Pager } from "@/components/ui/Pager";
import { QueryGate } from "@/components/ui/QueryGate";
import { StatusPill } from "@/components/admin/StatusPill";
import { PageHeader, Segmented, SkeletonRows, buttonClass, fieldClass, smallButtonClass, SearchBox } from "@/components/admin/ui";
import { Thumb } from "@/components/product/Thumb";
import { useMoney, useTranslation } from "@/hooks/useTranslation";
import { trpc } from "@/lib/trpc";
import { sendOnce } from "@/lib/pressGate";
import type { MessageKey } from "@shared/i18n/dictionary";
import { can, type Actor } from "@shared/inventory/permissions";
import { Archive, ChevronDown, Crop, FilePen, FolderInput, ImageDown, ImageOff, PackageCheck, PackagePlus, Percent, Receipt, Recycle, Send, Shapes, SlidersHorizontal, Tag, Trash2, Undo2, Upload, X } from "lucide-react";
import { useEffect, useMemo, useRef, useState } from "react";
import { toast } from "sonner";
import { ConfirmDialog } from "@/components/ui/ConfirmDialog";
import { Notice } from "@/components/admin/ui";
import { departmentByName } from "@shared/commerce/departments";
import { subcategoriesOf, subcategoryName } from "@shared/commerce/subcategories";
import { isMessageKey } from "@shared/i18n/dictionary";
import { BRAND_MAX, BULK_TAX_CHOICES, brandProblem, percentProblem, restockProblem, scalePrice, type BulkAction, type BulkTaxChoice } from "@shared/inventory/productBulk";
import { isOffSite } from "@shared/commerce/media";
import { copyPhotosToNetlet, type CopyRun } from "@/lib/copyPhotos";
import { squarePhotos, type SquareRun, type SquareTarget } from "@/lib/squarePhotos";
import { Link, useLocation, useSearch } from "wouter";
import { rowIdFromAddress } from "@shared/rowId";
import { DEFAULT_PRODUCT_SORT, PRODUCT_SORTS, productSortFrom, type ProductSort } from "@shared/inventory/productSort";
import { Select } from "@/components/ui/Select";
import { failedToLoad } from "@/lib/queryState";

export default function AdminProducts() {
  usePortalTitle("admin.products");
  return <AdminShell need="product.view">{actor => <ProductTable actor={actor} />}</AdminShell>;
}

/** The product ids a link names (`?ids=12,40`), whole positive numbers, at most the list's page. */
function idsFrom(value: string | null): number[] {
  if (!value) return [];
  const ids = value.split(",").map(part => rowIdFromAddress(part)).filter((id): id is number => id !== null);
  return Array.from(new Set(ids)).slice(0, 200);
}

/* The statuses `products.list` filters on, in the order a seller works them. */
const FILTERS = ["all", "draft", "pending_review", "published", "archived"] as const;
type Filter = (typeof FILTERS)[number];

function ProductTable({ actor }: { actor: Actor }) {
  const { t, tError, locale } = useTranslation();
  const money = useMoney();
  const [, navigate] = useLocation();
  /*
   * Every filter, the order and the page are in the address, replaced rather
   * than pushed: they lived in the page's state, so opening a product from a
   * list sorted by lowest stock and pressing Back came back to every product,
   * recently changed, page one — and a narrowed list could not be linked to.
   * A value the address carries that is not one of the choices is no filter.
   */
  const address = useSearch();
  const listParams = new URLSearchParams(address);
  const askedStatus = listParams.get("status") ?? "";
  const filter: Filter = (FILTERS as readonly string[]).includes(askedStatus) ? (askedStatus as Filter) : "all";
  const askedDepartment = listParams.get("dept") ?? "";
  const department = askedDepartment === "none" || rowIdFromAddress(askedDepartment) ? askedDepartment : "";
  const askedStock = listParams.get("stock");
  const stockFilter: "" | "out" | "low" = askedStock === "out" || askedStock === "low" ? askedStock : "";
  /* "Photos on other sites": what "Copy photos to NetLet" is for. */
  const photoFilter: "" | "offsite" = listParams.get("photos") === "offsite" ? "offsite" : "";
  /* The list's order: the server sorts the whole list, not the page on screen. */
  const sort: ProductSort = productSortFrom(listParams.get("sort"));
  const page = Math.min(100_000, Math.max(1, Number.parseInt(listParams.get("page") ?? "", 10) || 1));
  /* A filter changed is page one again, or a narrowed list would open on a page that no longer exists. */
  const writeList = (patch: Record<string, string | number | null>) => {
    const next = new URLSearchParams(address);
    if (!("page" in patch)) next.delete("page");
    for (const [key, value] of Object.entries(patch)) {
      const meansNothing = value === null || value === "" || (key === "page" && value === 1)
        || (key === "status" && value === "all") || (key === "sort" && value === DEFAULT_PRODUCT_SORT);
      if (meansNothing) next.delete(key);
      else next.set(key, String(value));
    }
    const tail = next.toString();
    navigate(`/admin/products${tail ? `?${tail}` : ""}`, { replace: true });
  };
  const setPage = (next: number) => writeList({ page: next });
  const [search, setSearch] = useState(listParams.get("q") ?? "");
  const [deleting, setDeleting] = useState<{ id: number; title: string } | null>(null);
  const [selected, setSelected] = useState<Set<number>>(new Set());
  const [bulk, setBulk] = useState<BulkAction | null>(null);
  const [percent, setPercent] = useState("10");
  const [amount, setAmount] = useState("1");
  /* For "Move to department": the department chosen, by id. */
  const [moveTo, setMoveTo] = useState("");
  /* For "Set brand": the name typed, started from the store's when every selected product is one store's. */
  const [brand, setBrand] = useState("");
  /* A phone's "Filters": the dropdowns folded until asked for. */
  const [filtersOpen, setFiltersOpen] = useState(false);
  /* For "Set subcategory": one of a department's subcategories, as "department/sub". */
  const [subChoice, setSubChoice] = useState("");
  /* For "Set tax" (0087, NetLet's alone): taxed, not taxed, or back to the shop's setting. */
  const [taxChoice, setTaxChoice] = useState<BulkTaxChoice>("taxed");
  /* "Copy photos to NetLet": open, and how far a run has got. */
  const [copyOpen, setCopyOpen] = useState(false);
  const [copyProgress, setCopyProgress] = useState<{ done: number; total: number } | null>(null);
  const [refused, setRefused] = useState<{ id: number; title: string; reason: string }[]>([]);
  /* "Make photos square": open, how far a run has got, and what it squared — offered back one by one. */
  const [squareOpen, setSquareOpen] = useState(false);
  const [squareProgress, setSquareProgress] = useState<{ done: number; total: number } | null>(null);
  const [squareRun, setSquareRun] = useState<SquareRun | null>(null);
  const [putBack, setPutBack] = useState<Set<number>>(new Set());
  /* NetLet AI draws the square picture; without it the button is not drawn. */
  const drawingOn = trpc.media.aiAvailable.useQuery(undefined, { staleTime: 300_000 }).data === true;
  const restore = trpc.inventory.products.photoPutBack.useMutation({
    onSuccess: (_answer, input) => {
      setPutBack(current => new Set(current).add(input.imageId));
      void utils.inventory.products.list.invalidate();
    },
    onError: error => toast.error(tError(error.message)),
  });
  const categories = trpc.inventory.categories.useQuery();

  /*
   * The search term goes to the server, so stepping to page three and typing
   * still searches the whole catalog. Changing it resets to page one, or a
   * narrowed list would open on a page that no longer exists.
   */
  /* Asked once typing pauses, not on every letter. */
  const term = usePausedSearch(search);
  /* The search follows the box into the address once typing pauses, and only when it changed. */
  useEffect(() => {
    if (term.trim() !== (listParams.get("q") ?? "")) writeList({ q: term.trim() || null });
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [term]);
  /*
   * Which store, for an administrator. In the address rather than in state, so
   * a store's page can link to "its products" and the link can be kept — the
   * rule the shop's own filters follow.
   */
  const storeFilter = actor.kind === "admin" ? new URLSearchParams(address).get("vendor") ?? "" : "";
  const stores = trpc.inventory.vendors.list.useQuery({ pageSize: 200 }, { enabled: actor.kind === "admin" });
  /* A store the address names, or every store when what it carries cannot be an id. */
  const storeId = rowIdFromAddress(storeFilter) ?? undefined;
  /* How many of the folded dropdowns narrow or order the list, said on a phone's "Filters". */
  const filtersInUse = [storeId, department, stockFilter, photoFilter].filter(Boolean).length + (sort === DEFAULT_PRODUCT_SORT ? 0 : 1);
  /*
   * A link that names its products (`?ids=12,40,51`) opens those alone, on one
   * page, and with `&square=1` arrives with them chosen and "Make photos
   * square" open — so a list of the photos that need it is one press away.
   */
  const linkIds = useMemo(() => idsFrom(new URLSearchParams(address).get("ids")), [address]);
  const squareOnArrival = new URLSearchParams(address).get("square") === "1";
  const products = trpc.inventory.products.list.useQuery(
    {
      page, query: term || undefined, status: filter === "all" ? undefined : filter, vendorId: storeId,
      categoryId: Number(department) || undefined, noDepartment: department === "none" || undefined, stock: stockFilter || undefined,
      offSitePhotos: photoFilter === "offsite" || undefined,
      sort: sort === DEFAULT_PRODUCT_SORT ? undefined : sort,
      ...(linkIds.length ? { ids: linkIds, pageSize: linkIds.length } : {}),
    },
    { placeholderData: previous => previous },
  );
  /* What is selected is what is on screen: a new page or filter starts again. */
  useEffect(() => setSelected(new Set()), [page, term, filter, storeId, department, stockFilter, photoFilter, sort, linkIds]);
  const utils = trpc.useUtils();
  const runBulk = trpc.inventory.products.bulk.useMutation({
    onSuccess: (result, input) => {
      const titles = new Map((products.data?.rows ?? []).map(row => [row.id, row.title]));
      setRefused(result.refused.map(entry => ({
        id: entry.id,
        title: titles.get(entry.id) ?? `#${entry.id}`,
        reason: isMessageKey(entry.reason) ? t(entry.reason) : t("admin.bulkRefused"),
      })));
      if (result.done) toast.success(t("admin.bulkDone", { count: result.done }));
      setSelected(new Set(result.refused.map(entry => entry.id).filter(id => input.ids.includes(id))));
      setBulk(null);
      void utils.inventory.products.list.invalidate();
      void utils.inventory.overview.invalidate();
    },
    onError: error => toast.error(isMessageKey(error.message) ? t(error.message) : error.message),
  });
  const chooseStore = (value: string) => {
    writeList({ vendor: value || null });
  };

  const rows = products.data?.rows ?? [];
  /* Any filter at all: an empty list then means nothing matches, not an empty shelf. */
  const narrowed = Boolean(term || filter !== "all" || department || stockFilter || photoFilter || linkIds.length);
  const ownVendor = actor.kind === "vendor" ? actor.vendorId : undefined;
  /* Always for an administrator, who reads every store's shelf; a seller's list is all theirs. */
  const showVendor = actor.kind === "admin" || new Set(rows.map(row => row.vendorId)).size > 1;
  const mayBulk = can(actor, "product.edit", ownVendor);
  /* Once: the link's products chosen and the square dialog open, when NetLet AI can draw. */
  const arrived = useRef(false);
  useEffect(() => {
    if (arrived.current || !squareOnArrival || linkIds.length === 0 || !mayBulk || !drawingOn) return;
    if (!products.data || products.isPlaceholderData || products.data.rows.length === 0) return;
    arrived.current = true;
    setSelected(new Set(products.data.rows.map(row => row.id)));
    setSquareOpen(true);
  }, [squareOnArrival, linkIds, mayBulk, drawingOn, products.data, products.isPlaceholderData]);
  /* Every department NetLet keeps, Grocery included: the shop's own list
     leaves it out, and a grocery row read "Grocery" in English on the
     Arabic portal (portalDepartments.test.ts). */
  const departmentName = (name: string | null) => {
    if (!name) return "—";
    const known = departmentByName(name);
    return known ? t(known.label) : name;
  };
  const toggle = (id: number) => setSelected(current => {
    const next = new Set(current);
    if (next.has(id)) next.delete(id); else next.add(id);
    return next;
  });
  const allOnPage = rows.length > 0 && rows.every(row => selected.has(row.id));
  const percentValue = Number(percent.replace("−", "-"));
  const amountValue = Number(amount);
  const fieldProblem = bulk === "reprice" ? percentProblem(percentValue) : bulk === "restock" ? restockProblem(amountValue)
    : bulk === "department" && !Number(moveTo) ? "admin.noSuchDepartment" : bulk === "brand" ? brandProblem(brand)
    : bulk === "subcategory" && !subChoice ? "admin.bulkSubcategoryInvalid" : null;
  /* The subcategories "Set subcategory" offers: those of the selected products' own departments, since a subcategory is a department's. */
  const subOptions = (() => {
    const departments = new Map<string, { slug: string; label: MessageKey }>();
    for (const row of rows) {
      if (!selected.has(row.id) || !row.categoryName) continue;
      const known = departmentByName(row.categoryName);
      if (known && subcategoriesOf(known.slug).length) departments.set(known.slug, known);
    }
    const several = departments.size > 1;
    return [...departments.values()].flatMap(department => subcategoriesOf(department.slug).map(entry => ({
      value: `${department.slug}/${entry.slug}`,
      label: several ? `${t(department.label)} — ${subcategoryName(entry, locale === "ar")}` : subcategoryName(entry, locale === "ar"),
    })));
  })();
  /* The gallery photos of what is selected that still live on another site. */
  const offSite = rows.filter(row => selected.has(row.id)).flatMap(row => row.images)
    .filter(image => image.kind !== "video" && isOffSite(image.url)).map(image => image.id);
  const openBrand = () => {
    const stores = new Set(rows.filter(row => selected.has(row.id)).map(row => row.vendorName ?? ""));
    const [only] = stores;
    setBrand(stores.size === 1 && only ? only.slice(0, BRAND_MAX) : "");
    setBulk("brand");
  };
  /* The photographs of what is selected, wherever they are stored: those already square are left alone by the run. */
  const toSquare: SquareTarget[] = rows.filter(row => selected.has(row.id)).flatMap(row =>
    row.images.filter(image => image.kind !== "video").map(image => ({ imageId: image.id, url: image.url, productTitle: row.title })));
  const runSquare = async (withAi = true) => {
    setSquareProgress({ done: 0, total: toSquare.length });
    setPutBack(new Set());
    setSquareRun(null);
    let run: SquareRun;
    try {
      run = await squarePhotos(toSquare, (done, total) => setSquareProgress({ done, total }), { withAi });
    } finally {
      setSquareProgress(null);
    }
    setSquareRun(run);
    void utils.inventory.products.list.invalidate();
  };
  /* Why photos were kept, in words: the reason that stopped the run, or the last photo's own. */
  const squareWhy = squareRun ? squareRun.stoppedBy ?? (squareRun.kept ? squareRun.lastProblem : null) : null;
  /* NetLet AI could not draw any of them: squaring each on its own edge colours is offered instead. */
  const offerPlain = Boolean(squareRun?.withAi && squareRun.kept > 0 && (squareRun.squared.length === 0 || squareRun.stoppedBy));
  const closeSquare = () => {
    if (squareProgress) return;
    setSquareOpen(false);
    if (squareRun) setSelected(new Set());
    setSquareRun(null);
  };
  const runCopy = async () => {
    setCopyProgress({ done: 0, total: offSite.length });
    let run: CopyRun;
    try {
      run = await copyPhotosToNetlet(offSite, (done, total) => setCopyProgress({ done, total }));
    } finally {
      setCopyProgress(null);
    }
    setCopyOpen(false);
    /* The copied ones may leave the list under "Photos on other sites"; a selection of rows not shown is a bar about nothing. */
    setSelected(new Set());
    if (run.copied) toast.success(t("admin.bulkPhotosDone", { count: run.copied }));
    if (run.stoppedBy) toast.error(t(isMessageKey(run.stoppedBy) ? run.stoppedBy : "media.copyTooMany"));
    else if (run.kept) toast.error(t("admin.bulkPhotosKept", { count: run.kept }));
    void utils.inventory.products.list.invalidate();
  };
  const confirmBulk = () => runBulk.mutate({
    ids: Array.from(selected),
    action: bulk!,
    ...(bulk === "reprice" ? { percent: percentValue } : {}),
    ...(bulk === "restock" ? { amount: amountValue } : {}),
    ...(bulk === "department" ? { categoryId: Number(moveTo) } : {}),
    ...(bulk === "brand" ? { brand: brand.trim() } : {}),
    ...(bulk === "tax" ? { taxChoice } : {}),
    ...(bulk === "subcategory" ? { subcategory: { department: subChoice.split("/")[0], sub: subChoice.split("/")[1] } } : {}),
  });
  const mayCreate = can(actor, "product.create", ownVendor);

  const summarise = (row: (typeof rows)[number]) => {
    const stock = row.variants.reduce((total, variant) => total + variant.stock, 0);
    const cheapest = row.variants.reduce<string | null>(
      (low, variant) => (low === null || Number(variant.price) < Number(low) ? variant.price : low), null);
    const cover = row.images.find(image => image.kind !== "video")?.url;
    return { stock, cheapest, cover, mayDelete: can(actor, "product.delete", row.vendorId) };
  };

  return (
    <>
      <PageHeader
        title={t("admin.products")}
        actions={mayCreate ? (
          <>
            <Link href="/admin/import" className={buttonClass.secondary}>
              <Upload className="size-4" aria-hidden />{t("admin.import")}
            </Link>
            <Link href={storeId ? `/admin/products/new?vendor=${storeId}` : "/admin/products/new"} className={buttonClass.primary}>
              <PackagePlus className="size-4" aria-hidden />{t("admin.newProduct")}
            </Link>
          </>
        ) : null}
      />

      {/* Wraps from lg: six filters and the status row no longer fit one
          line. The search has a line of its own, so its hint is read whole
          rather than cut at "Name, Arabic". Below lg the dropdowns fold
          behind "Filters", saying how many are in use: one under another
          they were 280px before the first product on a phone, and two to a
          row cut what each one says. */}
      <div className="flex flex-col gap-3 lg:flex-row lg:flex-wrap lg:items-center">
        {/* What it finds is a line under the box: in the placeholder it was
            cut on a phone. */}
        <SearchBox
          className="flex-1 lg:basis-full"
          value={search}
          onChange={setSearch}
          label={t("admin.searchProducts")}
          hint={t("admin.searchProductsHint")}
        />
        <button
          type="button"
          aria-expanded={filtersOpen}
          aria-controls="product-filters"
          onClick={() => setFiltersOpen(open => !open)}
          className={`${buttonClass.secondary} self-start lg:hidden`}
        >
          <SlidersHorizontal className="size-4" aria-hidden />
          {t("browse.filters")}
          {filtersInUse ? <span className="grid min-w-5 place-items-center rounded-full bg-[#0a285a] px-1.5 text-[12px] font-bold leading-5 text-white">{filtersInUse}</span> : null}
          <ChevronDown className={`size-4 transition-transform ${filtersOpen ? "rotate-180" : ""}`} aria-hidden />
        </button>
        <div id="product-filters" className={`${filtersOpen ? "flex" : "hidden"} flex-col gap-3 lg:contents`}>
        {/* Drawn while the stores are read too: it arrived with them and
            pushed the status row onto a second line, and the list down 56px. */}
        {actor.kind === "admin" && (stores.isLoading || (stores.data?.rows.length ?? 0) > 1) ? (
          <Select
            value={storeFilter}
            onChange={event => chooseStore(event.target.value)}
            aria-label={t("admin.filterStore")}
            disabled={stores.isLoading}
            className={`${fieldClass} lg:w-56`}
          >
            <option value="">{t("admin.statusAllStores")}</option>
            {(stores.data?.rows ?? []).map(store => <option key={store.id} value={store.id}>{store.name}</option>)}
          </Select>
        ) : null}
        <Select
          value={department}
          onChange={event => writeList({ dept: event.target.value })}
          aria-label={t("admin.filterDepartment")}
          className={`${fieldClass} lg:w-48`}
        >
          <option value="">{t("nav.allDepartments")}</option>
          {/* What a spreadsheet or a maker's page left unfiled, ready to move. */}
          <option value="none">{t("admin.filterNoDepartment")}</option>
          {(categories.data ?? []).map(category => <option key={category.id} value={category.id}>{departmentName(category.name)}</option>)}
        </Select>
        <Select
          value={stockFilter}
          onChange={event => writeList({ stock: event.target.value })}
          aria-label={t("admin.filterStock")}
          className={`${fieldClass} lg:w-40`}
        >
          <option value="">{t("admin.stockAny")}</option>
          <option value="low">{t("admin.stockLow")}</option>
          <option value="out">{t("admin.stockOut")}</option>
        </Select>
        <Select
          value={photoFilter}
          onChange={event => writeList({ photos: event.target.value })}
          aria-label={t("admin.filterPhotos")}
          className={`${fieldClass} lg:w-52`}
        >
          <option value="">{t("admin.photosAny")}</option>
          <option value="offsite">{t("admin.photosOffSite")}</option>
        </Select>
        <Select
          value={sort}
          onChange={event => writeList({ sort: event.target.value })}
          aria-label={t("admin.productSort")}
          className={`${fieldClass} lg:w-60`}
        >
          {PRODUCT_SORTS.map(option => <option key={option} value={option}>{t(`admin.productSort.${option}` as MessageKey)}</option>)}
        </Select>
        </div>
        {/* A segmented control rather than a dropdown: five states read at a
            glance, and the one in force is visible without opening anything. */}
        <Segmented
          label={t("admin.filterStatus")}
          value={filter}
          onChange={option => writeList({ status: option })}
          options={FILTERS.map(option => ({
            value: option,
            label: option === "all" ? t("admin.statusAll") : t(`status.${option}` as MessageKey),
          }))}
        />
      </div>

      {mayBulk && selected.size > 0 ? (
        <div role="region" aria-label={t("admin.bulkActions")} className="sticky top-2 z-20 mt-4 rounded-2xl border border-[#cfd9e6] bg-white p-3 shadow-sm sm:flex sm:flex-wrap sm:items-center sm:gap-2">
          {/* On a phone the actions are one row that scrolls sideways under the
              count: eleven buttons wrapped into a sticky bar covered two
              thirds of a 320 screen, and the list it acts on with it. */}
          <div className="flex items-center gap-2 sm:contents">
            <p className="me-auto text-[14px] font-bold text-[#0a285a]">{t("admin.selectedCount", { count: selected.size })}</p>
            <button type="button" onClick={() => setSelected(new Set())} aria-label={t("admin.bulkClear")} title={t("admin.bulkClear")} className="grid size-10 place-items-center rounded-lg text-[#536b8c] hover:bg-[#f0f2f5] sm:order-last"><X className="size-4" aria-hidden /></button>
          </div>
          <div className="relative -mx-3 mt-2 flex gap-2 overflow-x-auto overflow-y-hidden px-3 [scrollbar-width:none] sm:contents [&>button]:shrink-0 [&>button]:whitespace-nowrap">
            <button type="button" onClick={() => setBulk("publish")} className={buttonClass.secondary}><Send className="size-4" aria-hidden />{t("admin.publish")}</button>
            <button type="button" onClick={() => setBulk("archive")} className={buttonClass.secondary}><Archive className="size-4" aria-hidden />{t("admin.bulkArchive")}</button>
            <button type="button" onClick={() => setBulk("draft")} className={buttonClass.secondary}><FilePen className="size-4" aria-hidden />{t("admin.bulkDraft")}</button>
            <button type="button" onClick={() => setBulk("reprice")} className={buttonClass.secondary}><Percent className="size-4" aria-hidden />{t("admin.bulkReprice")}</button>
            <button type="button" onClick={() => setBulk("department")} className={buttonClass.secondary}><FolderInput className="size-4 rtl:-scale-x-100" aria-hidden />{t("admin.bulkDepartment")}</button>
            <button type="button" onClick={openBrand} className={buttonClass.secondary}><Tag className="size-4 rtl:-scale-x-100" aria-hidden />{t("admin.bulkBrand")}</button>
            <button type="button" onClick={() => { setSubChoice(""); setBulk("subcategory"); }} className={buttonClass.secondary}><Shapes className="size-4" aria-hidden />{t("admin.bulkSubcategory")}</button>
            {can(actor, "platform.configure") ? (
              <button type="button" onClick={() => { setTaxChoice("taxed"); setBulk("tax"); }} className={buttonClass.secondary}><Receipt className="size-4" aria-hidden />{t("admin.bulkTax")}</button>
            ) : null}
            <button type="button" onClick={() => setCopyOpen(true)} className={buttonClass.secondary}><ImageDown className="size-4" aria-hidden />{t("admin.bulkPhotos")}</button>
            {drawingOn ? (
              <button type="button" onClick={() => setSquareOpen(true)} className={buttonClass.secondary}><Crop className="size-4" aria-hidden />{t("admin.bulkSquare")}</button>
            ) : null}
            {can(actor, "stock.adjust", ownVendor) ? (
              <button type="button" onClick={() => setBulk("restock")} className={buttonClass.secondary}><PackageCheck className="size-4" aria-hidden />{t("admin.bulkRestock")}</button>
            ) : null}
          </div>
        </div>
      ) : null}

      {refused.length ? (
        <Notice tone="warning" className="mt-4" action={<button type="button" onClick={() => setRefused([])} aria-label={t("admin.bulkClear")} className="grid size-8 place-items-center rounded-lg hover:bg-[#0a285a]/[.06]"><X className="size-4" aria-hidden /></button>}>
          <p className="font-bold">{t("admin.bulkRefusedTitle", { count: refused.length })}</p>
          <ul className="mt-1 space-y-0.5">
            {refused.map(entry => <li key={entry.id}><bdi className="font-semibold">{entry.title}</bdi>: {entry.reason}</li>)}
          </ul>
        </Notice>
      ) : null}

      {linkIds.length ? (
        <Notice className="mt-4" action={<Link href="/admin/products" className={smallButtonClass.secondary}>{t("admin.linkedShowAll")}</Link>}>
          <p>{t("admin.linkedProducts", { count: products.data?.total ?? linkIds.length })}</p>
        </Notice>
      ) : null}

      <div className="mt-4">
        {products.isLoading ? (
          <SkeletonRows label={t("admin.loading")} />
        ) : failedToLoad(products) ? (
          <QueryGate queries={[products]}>{() => null}</QueryGate>
        ) : rows.length === 0 ? (
          <div className="rounded-2xl border border-dashed border-[#b8c9dc] bg-white px-6 py-14 text-center">
            <p className="text-[15px] font-bold text-[#0a285a]">{t(narrowed ? "admin.noMatches" : "admin.noProducts")}</p>
            {!narrowed ? (
              <>
                <p className="mx-auto mt-2 max-w-xs text-[14px] leading-6 text-[#536b8c]">{t("admin.noProductsNote")}</p>
                {mayCreate ? (
                  <Link href="/admin/products/new" className={`${buttonClass.primary} mt-5`}>
                    <PackagePlus className="size-4" aria-hidden />{t("admin.newProduct")}
                  </Link>
                ) : null}
              </>
            ) : null}
          </div>
        ) : (
          <>
            {/* Phones: one card per product. */}
            <ul className={`space-y-2 md:hidden ${products.isFetching ? "opacity-70" : ""}`}>
              {rows.map(row => {
                const { stock, cheapest, cover, mayDelete } = summarise(row);
                return (
                  <li key={row.id} className="flex items-center gap-3 rounded-2xl border border-[#e3e8f0] bg-white shadow-[0_1px_2px_rgba(10,40,90,0.05)] p-3">
                    {mayBulk ? <PickBox checked={selected.has(row.id)} onChange={() => toggle(row.id)} label={t("admin.selectProduct", { title: row.title })} /> : null}
                    <div className="size-14 shrink-0 overflow-hidden rounded-xl bg-[#f4f6f9]">
                      <Thumb src={cover} alt="" className="size-full object-cover" icon={<ImageOff className="size-4 text-[#536b8c]" />} />
                    </div>
                    <div className="min-w-0 flex-1">
                      <Link href={`/admin/products/${row.id}`} dir="auto" className="line-clamp-2 text-[14px] leading-5 font-bold text-[#0a285a] hover:underline">
                        {row.title}
                      </Link>
                      <div className="mt-1 flex flex-wrap items-center gap-x-2 gap-y-1 text-[13px]">
                        <StatusPill status={row.status} />
                        {conditionOf(row.attributes) === "refurbished" ? <RefurbishedPill /> : null}
                        <span className="font-semibold text-[#0a285a]">{cheapest ? money({ amount: cheapest, currencyCode: "KWD" }) : "—"}</span>
                        <span className={stock === 0 ? "font-semibold text-[#b3261e]" : "ink-muted"}>
                          {stock === 0 ? t("admin.outOfStock") : `${t("admin.columnStock")}: ${stock}`}
                        </span>
                      </div>
                      <p className="mt-0.5 truncate text-[12px] ink-muted">
                        {showVendor && row.vendorName ? <><bdi>{row.vendorName}</bdi> · </> : null}{departmentName(row.categoryName)}
                      </p>
                    </div>
                    {mayDelete ? (
                      <DeleteButton title={row.title} onClick={() => setDeleting({ id: row.id, title: row.title })} />
                    ) : null}
                  </li>
                );
              })}
            </ul>

            {/* Wider: the table. */}
            <div className={`relative hidden overflow-x-auto overflow-y-hidden rounded-2xl border border-[#e3e8f0] bg-white shadow-[0_1px_2px_rgba(10,40,90,0.05)] md:block ${products.isFetching ? "opacity-70" : ""}`}>
              <table className="w-full text-start text-[14px]">
                <thead className="border-b border-[#e1e7ef] bg-[#fafbfd] text-[13px] text-[#536b8c]">
                  <tr>
                    {mayBulk ? (
                      <th scope="col" className="w-12 ps-4 py-3">
                        <PickBox
                          checked={allOnPage}
                          onChange={() => setSelected(allOnPage ? new Set() : new Set(rows.map(row => row.id)))}
                          label={t("admin.selectPage")}
                        />
                      </th>
                    ) : null}
                    <th scope="col" className="px-4 py-3 text-start font-semibold">{t("admin.columnProduct")}</th>
                    {showVendor ? <th scope="col" className="px-4 py-3 text-start font-semibold">{t("admin.columnVendor")}</th> : null}
                    <th scope="col" className="hidden px-4 py-3 text-start font-semibold xl:table-cell">{t("admin.columnCategory")}</th>
                    <th scope="col" className="px-4 py-3 text-start font-semibold">{t("admin.columnStatus")}</th>
                    <th scope="col" className="px-4 py-3 text-end font-semibold">{t("admin.columnStock")}</th>
                    <th scope="col" className="px-4 py-3 text-end font-semibold">{t("admin.columnPrice")}</th>
                    <th scope="col" className="w-14 px-2 py-3"><span className="sr-only">{t("admin.deleteProduct")}</span></th>
                  </tr>
                </thead>
                <tbody>
                  {rows.map(row => {
                    const { stock, cheapest, cover, mayDelete } = summarise(row);
                    return (
                      <tr
                        key={row.id}
                        /* A pointer convenience over a real link: the name below
                           is what a keyboard and a middle-click use. */
                        onClick={event => {
                          if ((event.target as HTMLElement).closest("a, button")) return;
                          navigate(`/admin/products/${row.id}`);
                        }}
                        className={`cursor-pointer border-b border-[#f0f2f6] last:border-b-0 hover:bg-[#0a285a]/[.06] ${selected.has(row.id) ? "bg-[#0a285a]/[.04]" : ""}`}
                      >
                        {mayBulk ? (
                          <td className="w-12 ps-4 py-3">
                            <PickBox checked={selected.has(row.id)} onChange={() => toggle(row.id)} label={t("admin.selectProduct", { title: row.title })} />
                          </td>
                        ) : null}
                        <td className="px-4 py-3">
                          <div className="flex items-center gap-3">
                            <div className="size-11 shrink-0 overflow-hidden rounded-lg bg-[#f4f6f9]">
                              <Thumb src={cover} alt="" className="size-full object-cover" icon={<ImageOff className="size-4 text-[#536b8c]" />} />
                            </div>
                            <div className="min-w-0">
                              <Link href={`/admin/products/${row.id}`} dir="auto" className="line-clamp-1 font-bold text-[#0a285a] hover:underline">
                                {row.title}
                              </Link>
                              <p className="mt-0.5 text-[12px] ink-muted">
                                {conditionOf(row.attributes) === "refurbished" ? <><RefurbishedPill /> </> : null}
                                {row.variants.length === 1 ? t("admin.variantOne") : t("admin.variantCount", { count: row.variants.length })}
                                {row.variants[0]?.sku ? <> · <bdi className="whitespace-nowrap">{row.variants[0].sku}</bdi></> : null}
                                {/* Its own column only from xl: below that the
                                    eight columns did not fit a tablet. */}
                                {row.categoryName ? <span className="xl:hidden"> · {departmentName(row.categoryName)}</span> : null}
                              </p>
                            </div>
                          </div>
                        </td>
                        {showVendor ? (
                          <td className="px-4 py-3">
                            {/* The store's own page, for whoever may open it. */}
                            {actor.kind === "admin" ? (
                              <Link href={`/admin/vendors/${row.vendorId}`} dir="auto" className="text-[#536b8c] hover:text-[#0a285a] hover:underline">
                                {row.vendorName ?? `#${row.vendorId}`}
                              </Link>
                            ) : <span dir="auto" className="text-[#536b8c]">{row.vendorName ?? `#${row.vendorId}`}</span>}
                          </td>
                        ) : null}
                        <td className="hidden px-4 py-3 text-[#536b8c] xl:table-cell">{departmentName(row.categoryName)}</td>
                        <td className="px-4 py-3"><StatusPill status={row.status} /></td>
                        <td className="px-4 py-3 text-end tabular-nums">
                          {stock === 0
                            ? <span className="font-semibold text-[#b3261e]">{t("admin.outOfStock")}</span>
                            : <span className="font-semibold text-[#0a285a]">{stock}</span>}
                        </td>
                        <td className="px-4 py-3 text-end font-semibold whitespace-nowrap">{cheapest ? money({ amount: cheapest, currencyCode: "KWD" }) : "—"}</td>
                        <td className="px-2 py-3 text-end">
                          {mayDelete ? <DeleteButton title={row.title} onClick={() => setDeleting({ id: row.id, title: row.title })} /> : null}
                        </td>
                      </tr>
                    );
                  })}
                </tbody>
              </table>
            </div>
            {products.data ? <Pager page={products.data} onPage={setPage} /> : null}
          </>
        )}
      </div>

      <DeleteProductDialog
        product={deleting}
        onClose={() => setDeleting(null)}
        onDeleted={() => setDeleting(null)}
      />

      {/* One dialog for every bulk act: it says how many, and asks for the
          one figure a price change or a stock receipt needs. */}
      <ConfirmDialog
        open={bulk !== null}
        title={
          bulk === "publish" ? t("admin.bulkPublishTitle", { count: selected.size })
            : bulk === "archive" ? t("admin.bulkArchiveTitle", { count: selected.size })
            : bulk === "draft" ? t("admin.bulkDraftTitle", { count: selected.size })
            : bulk === "reprice" ? t("admin.bulkRepriceTitle", { count: selected.size })
            : bulk === "department" ? t("admin.bulkDepartmentTitle", { count: selected.size })
            : bulk === "brand" ? t("admin.bulkBrandTitle", { count: selected.size })
            : bulk === "subcategory" ? t("admin.bulkSubcategoryTitle", { count: selected.size })
            : bulk === "tax" ? t("admin.bulkTaxTitle")
            : t("admin.bulkRestockTitle", { count: selected.size })
        }
        body={bulk === "reprice" ? t("admin.bulkRepriceBody") : bulk === "restock" ? t("admin.bulkRestockBody") : bulk === "department" ? t("admin.bulkDepartmentBody") : bulk === "brand" ? t("admin.bulkBrandBody") : bulk === "subcategory" ? t(subOptions.length ? "admin.bulkSubcategoryBody" : "admin.bulkSubcategoryNone") : bulk === "tax" ? t("admin.bulkTaxBody") : t("admin.bulkStatusBody")}
        confirmLabel={bulk === "publish" ? t("admin.publish") : bulk === "archive" ? t("admin.bulkArchive") : bulk === "draft" ? t("admin.bulkDraft") : t("admin.bulkApply")}
        pending={runBulk.isPending}
        confirmDisabled={fieldProblem !== null}
        onClose={() => setBulk(null)}
        onConfirm={confirmBulk}
      >
        {bulk === "reprice" ? (
          <label className="block">
            <span className="block text-[13px] font-semibold text-[#0a285a]">{t("admin.bulkPercent")}</span>
            <input dir="ltr" inputMode="decimal" value={percent} onChange={event => setPercent(event.target.value)} aria-invalid={fieldProblem !== null} aria-describedby="bulk-percent-hint" className={`${fieldClass} mt-1.5`} />
            <span id="bulk-percent-hint" className="mt-1.5 block text-[12px] leading-5 ink-muted">
              {fieldProblem ? t(fieldProblem) : t("admin.bulkPercentHint", { example: money({ amount: scalePrice("10.000", percentValue), currencyCode: "KWD" }) })}
            </span>
          </label>
        ) : bulk === "restock" ? (
          <label className="block">
            <span className="block text-[13px] font-semibold text-[#0a285a]">{t("admin.bulkAmount")}</span>
            <input dir="ltr" inputMode="numeric" value={amount} onChange={event => setAmount(event.target.value)} aria-invalid={fieldProblem !== null} aria-describedby="bulk-amount-hint" className={`${fieldClass} mt-1.5`} />
            {fieldProblem ? <span id="bulk-amount-hint" className="mt-1.5 block text-[12px] leading-5 text-[#8c2f22]">{t(fieldProblem)}</span> : null}
          </label>
        ) : bulk === "department" ? (
          <div>
            <label htmlFor="bulk-department" className="block text-[13px] font-semibold text-[#0a285a]">{t("admin.bulkDepartmentPick")}</label>
            <Select id="bulk-department" value={moveTo} onChange={event => setMoveTo(event.target.value)} className={`${fieldClass} mt-1.5`}>
              <option value="" disabled>{t("admin.bulkDepartmentPick")}</option>
              {(categories.data ?? []).map(category => <option key={category.id} value={category.id}>{departmentName(category.name)}</option>)}
            </Select>
          </div>
        ) : bulk === "brand" ? (
          <label className="block">
            <span className="block text-[13px] font-semibold text-[#0a285a]">{t("admin.bulkBrandName")}</span>
            <input dir="auto" value={brand} maxLength={BRAND_MAX} onChange={event => setBrand(event.target.value)} aria-invalid={fieldProblem !== null && brand.trim() !== ""} aria-describedby="bulk-brand-hint" className={`${fieldClass} mt-1.5`} />
            <span id="bulk-brand-hint" className={`mt-1.5 block text-[12px] leading-5 ${fieldProblem && brand.trim() ? "text-[#8c2f22]" : "ink-muted"}`}>
              {fieldProblem && brand.trim() ? t(fieldProblem) : t("admin.bulkBrandHint")}
            </span>
          </label>
        ) : bulk === "subcategory" && subOptions.length ? (
          <div>
            <label htmlFor="bulk-subcategory" className="block text-[13px] font-semibold text-[#0a285a]">{t("admin.bulkSubcategoryPick")}</label>
            <Select id="bulk-subcategory" value={subChoice} onChange={event => setSubChoice(event.target.value)} className={`${fieldClass} mt-1.5`}>
              <option value="" disabled>{t("admin.bulkSubcategoryPick")}</option>
              {subOptions.map(option => <option key={option.value} value={option.value}>{option.label}</option>)}
            </Select>
          </div>
        ) : bulk === "tax" ? (
          <fieldset>
            <legend className="text-[13px] font-semibold text-[#0a285a]">{t("tax.choiceLabel")}</legend>
            <div className="mt-1.5 space-y-1">
              {BULK_TAX_CHOICES.map(choice => (
                <label key={choice} className="flex min-h-11 cursor-pointer items-center gap-2.5 rounded-lg px-2 text-[14px] font-semibold text-[#0a285a]">
                  <input type="radio" name="bulk-tax" value={choice} checked={taxChoice === choice} onChange={() => setTaxChoice(choice)} className="size-4 accent-[#0a285a]" />
                  {t(choice === "taxed" ? "tax.choiceTaxed" : choice === "exempt" ? "tax.choiceExempt" : "tax.choiceFollow")}
                </label>
              ))}
            </div>
          </fieldset>
        ) : null}
      </ConfirmDialog>

      {/* NetLet AI making the selected photos square, the copy's shape: a run
          in this browser that says how far it has got, then what it squared,
          each beside the photo it replaced with a way to put that one back. */}
      <ConfirmDialog
        open={squareOpen}
        title={squareRun ? t("admin.bulkSquareDone", { count: squareRun.squared.length }) : t("admin.bulkSquareTitle", { count: toSquare.length })}
        body={squareRun
          ? [squareRun.alreadySquare ? t("admin.bulkSquareAlready", { count: squareRun.alreadySquare }) : "", squareRun.kept ? t("admin.bulkSquareKept", { count: squareRun.kept }) : "", squareWhy ? t(isMessageKey(squareWhy) ? squareWhy : "drawing.failed") : ""].filter(Boolean).join(" ") || t("admin.bulkSquareReview")
          : toSquare.length ? t("admin.bulkSquareBody") : t("admin.bulkSquareNone")}
        confirmLabel={squareRun ? t("admin.bulkSquareFinish") : t("admin.bulkSquare")}
        pending={squareProgress !== null}
        confirmDisabled={!squareRun && toSquare.length === 0}
        onClose={closeSquare}
        onConfirm={() => { if (squareRun) closeSquare(); else void runSquare(); }}
      >
        {squareProgress ? (
          <div>
            <p role="status" className="text-[13px] font-semibold text-[#0a285a]">{t("admin.bulkSquareProgress", { done: squareProgress.done, total: squareProgress.total })}</p>
            <div className="mt-2 h-2 overflow-hidden rounded-full bg-[#e6e9ef]" aria-hidden>
              <div className="h-full rounded-full bg-[#0a285a] transition-[width]" style={{ width: `${squareProgress.total ? Math.round((squareProgress.done / squareProgress.total) * 100) : 0}%` }} />
            </div>
          </div>
        ) : squareRun?.squared.length ? (
          <ul className="max-h-[50vh] space-y-3 overflow-y-auto">
            {squareRun.squared.map(item => {
              const back = putBack.has(item.imageId);
              return (
                <li key={item.imageId} className="rounded-xl border border-[#e3e8f0] p-3">
                  <p dir="auto" className="line-clamp-1 text-[13px] font-bold text-[#0a285a]">{item.productTitle}</p>
                  <div className="mt-2 grid grid-cols-2 gap-2">
                    <figure>
                      <Thumb src={item.url} alt={t("admin.bulkSquareBefore")} className="aspect-square w-full rounded-lg border border-[#e3e8f0] bg-white object-contain" icon={<ImageOff className="size-4 text-[#536b8c]" />} />
                      <figcaption className="mt-1 text-[12px] ink-muted">{t("admin.bulkSquareBefore")}</figcaption>
                    </figure>
                    <figure>
                      <Thumb src={item.after} alt={t("admin.bulkSquareAfter")} className="aspect-square w-full rounded-lg border border-[#e3e8f0] bg-white object-contain" icon={<ImageOff className="size-4 text-[#536b8c]" />} />
                      <figcaption className="mt-1 text-[12px] ink-muted">{t("admin.bulkSquareAfter")}</figcaption>
                    </figure>
                  </div>
                  {back ? (
                    <p role="status" className="mt-2 text-[12px] font-semibold text-[#0a285a]">{t("admin.bulkSquarePutBackDone")}</p>
                  ) : (
                    <button
                      type="button"
                      onClick={() => sendOnce(restore, { imageId: item.imageId })}
                      disabled={restore.isPending}
                      className={`${smallButtonClass.secondary} mt-2`}
                    >
                      <Undo2 className="size-3.5 rtl:-scale-x-100" aria-hidden />
                      {t("admin.bulkSquarePutBack")}
                    </button>
                  )}
                </li>
              );
            })}
          </ul>
        ) : null}
        {!squareProgress && offerPlain ? (
          <div className="mt-3 rounded-xl border border-[#e3e8f0] bg-[#f7f9fc] p-3">
            <p className="text-[13px] leading-5 text-[#3d5376]">{t("admin.bulkSquarePlainNote")}</p>
            <button type="button" onClick={() => { void runSquare(false); }} className={`${smallButtonClass.secondary} mt-2`}>
              <Crop className="size-3.5" aria-hidden />
              {t("admin.bulkSquarePlain")}
            </button>
          </div>
        ) : null}
      </ConfirmDialog>

      {/* Its own dialog, because it is a run in this browser rather than one
          request: it says how far it has got and cannot be put down mid-run. */}
      <ConfirmDialog
        open={copyOpen}
        title={t("admin.bulkPhotosTitle", { count: offSite.length })}
        body={offSite.length ? t("admin.bulkPhotosBody") : t("admin.bulkPhotosNone")}
        confirmLabel={t("admin.bulkPhotos")}
        pending={copyProgress !== null}
        confirmDisabled={offSite.length === 0}
        onClose={() => { if (!copyProgress) setCopyOpen(false); }}
        onConfirm={() => { void runCopy(); }}
      >
        {copyProgress ? (
          <div>
            <p role="status" className="text-[13px] font-semibold text-[#0a285a]">{t("admin.bulkPhotosProgress", { done: copyProgress.done, total: copyProgress.total })}</p>
            <div className="mt-2 h-2 overflow-hidden rounded-full bg-[#e6e9ef]" aria-hidden>
              <div className="h-full rounded-full bg-[#0a285a] transition-[width]" style={{ width: `${copyProgress.total ? Math.round((copyProgress.done / copyProgress.total) * 100) : 0}%` }} />
            </div>
          </div>
        ) : null}
      </ConfirmDialog>
    </>
  );
}

/** A tick box named by what it selects, at a size a thumb can hit. */
function PickBox({ checked, onChange, label }: { checked: boolean; onChange: () => void; label: string }) {
  return (
    <label className="grid size-10 shrink-0 cursor-pointer place-items-center rounded-lg" onClick={event => event.stopPropagation()}>
      <input type="checkbox" checked={checked} onChange={onChange} aria-label={label} className="size-[18px] cursor-pointer accent-[#0a285a]" />
    </label>
  );
}

/** A bin with the product's name as its own, so a screen reader hears which. */
function DeleteButton({ title, onClick }: { title: string; onClick: () => void }) {
  const { t } = useTranslation();
  const label = t("admin.deleteNamed", { title });
  return (
    <button
      type="button"
      onClick={onClick}
      aria-label={label}
      title={label}
      className="grid size-10 shrink-0 place-items-center rounded-lg text-[#536b8c] transition hover:bg-[#fdeceb] hover:text-[#8c2f22] focus-visible:outline-2 focus-visible:outline-[#0a285a]"
    >
      <Trash2 className="size-4" aria-hidden />
    </button>
  );
}

/** A refurbished product, said in words beside its icon on its row: it is on the refurbished section's shelf, not the new shop's. */
function RefurbishedPill() {
  const { t } = useTranslation();
  return (
    <span className="inline-flex items-center gap-1 rounded-full bg-[#e3f1e8] px-2 py-0.5 text-[11px] font-bold text-[#1f4d36]">
      <Recycle className="size-3" aria-hidden />{t("refurbished.badge")}
    </span>
  );
}
