/**
 * `/compare`: up to four products of one kind, side by side.
 *
 * **The address is the comparison** (`?ids=12,40`), so it can be sent to
 * somebody, and the device keeps the same list (`lib/compareList.ts`) for
 * the next visit. Opened with no ids it takes the device's; opened from
 * somebody's link it shows theirs, and the device's own list is left alone
 * until something here is changed.
 *
 * **What is drawn is what the sellers recorded** (`compareRows`), a dash where
 * one said nothing, and "Only show what differs" leaves the rows worth
 * reading. Prices, stock and delivery are the product page's own lines, read
 * afresh by id.
 *
 * It is a table, one structure at a time: a wide screen has the rows' names
 * down the start side; a phone has each name over its row, so two products
 * share the whole width and a third scrolls in sideways inside the table's
 * own region.
 *
 * Products like the first, and ones this device looked at, are offered under
 * it while there is room; with one product there is nothing to compare yet,
 * so the offer is all that is under it.
 */
import { Columns2, Minus, Plus, Share2, ShoppingBag, X } from "lucide-react";
import { useEffect, useMemo, useState, type ReactNode } from "react";
import { toast } from "sonner";
import { Link, useLocation } from "wouter";
import { cheapest, comparedFromLink, comparePath, compareRows, compareSuggestions, MAX_COMPARE, rowDiffers, withCompared, type Compared } from "@shared/commerce/compare";
import { productStars } from "@shared/commerce/productDetail";
import type { Product } from "@shared/commerce/types";
import { privatePageMeta } from "@shared/seo";
import { BUTTON_PLAIN, BUTTON_PRIMARY, CARD, EmptyState, PageBody, PageHeading } from "@/components/layout/Page";
import { AvailabilityLine } from "@/components/product/Availability";
import { DeliverySpeedLine } from "@/components/product/DeliverySpeedLine";
import { StockReminder } from "@/components/product/StockReminder";
import { Thumb } from "@/components/product/Thumb";
import { StarRow } from "@/components/ui/StarRow";
import { ScrollArrows } from "@/components/ui/ScrollArrows";
import { useCart } from "@/contexts/CartContext";
import { useProductsByIds } from "@/hooks/useCatalog";
import { useMediaQuery } from "@/hooks/useMediaQuery";
import { usePageMeta } from "@/hooks/usePageMeta";
import { useSideScroll } from "@/hooks/useSideScroll";
import { useMoney, useTranslation } from "@/hooks/useTranslation";
import { appPath } from "@/lib/basePath";
import { pressHaptic, refusedHaptic } from "@/lib/haptics";
import { isolate } from "@/lib/isolate";
import { keepCompared, readCompared } from "@/lib/compareList";
import { viewedIds } from "@/lib/recentlyViewed";
import { trpc } from "@/lib/trpc";

const hrefOf = (product: Product) => `/products/${encodeURIComponent(product.handle)}`;
const variantOf = (product: Product) => product.variants.find(entry => entry.availableForSale) ?? product.variants[0];

export default function Compare() {
  const { t, locale, isArabic } = useTranslation();
  const [, navigate] = useLocation();
  const [ids, setIds] = useState<string[]>(() => {
    const named = comparedFromLink(new URLSearchParams(window.location.search).get("ids"));
    return named.length ? named : readCompared().map(entry => entry.id);
  });
  usePageMeta(privatePageMeta(t("compare.title")));

  const { products, byId, settled, missing, waiting, query } = useProductsByIds(ids);
  const shown = useMemo(() => ids.flatMap(id => byId.get(id) ?? []), [ids, byId]);

  /* What is compared is the address, replaced rather than pushed, and the device's own list. */
  const write = (next: Compared[]) => {
    const list = next.map(entry => entry.id);
    setIds(list);
    keepCompared(next);
    navigate(comparePath(list), { replace: true });
  };
  const asList = (list: readonly Product[]): Compared[] => list.map(product => ({ id: product.id, kind: product.productType ?? "" }));
  const [said, setSaid] = useState("");
  const add = (product: Product) => {
    const next = withCompared(asList(shown), product);
    if (next.full) return;
    pressHaptic();
    write(next.list);
    setSaid(t("compare.added", { name: product.title }));
  };
  const remove = (product: Product) => {
    pressHaptic();
    write(asList(shown.filter(entry => entry.id !== product.id)));
    setSaid(t("compare.removed", { name: product.title }));
  };

  /* An address opened bare takes the device's list, so a reload or a share names it. */
  useEffect(() => {
    if (ids.length && !new URLSearchParams(window.location.search).get("ids")) navigate(comparePath(ids), { replace: true });
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, []);

  const share = async () => {
    const url = `${window.location.origin}${appPath(comparePath(shown.map(product => product.id)))}`;
    try {
      if (navigator.share) await navigator.share({ title: t("compare.title"), url });
      else {
        await navigator.clipboard.writeText(url);
        toast.success(t("compare.linkCopied"));
      }
    } catch (error) {
      if ((error as DOMException)?.name !== "AbortError") toast.error(t("compare.shareFailed"));
    }
  };

  const failed = ids.length > 0 && query.isError && !products.length;

  return (
    <PageBody>
      <PageHeading
        title={t("compare.title")}
        note={t("compare.note", { max: MAX_COMPARE })}
        actions={shown.length ? (
          <>
            {shown.length > 1 ? <button type="button" onClick={() => void share()} className={BUTTON_PLAIN}><Share2 className="size-4" aria-hidden />{t("compare.share")}</button> : null}
            <button type="button" onClick={() => write([])} className={BUTTON_PLAIN}>{t("browse.clearAll")}</button>
          </>
        ) : undefined}
      />
      <p role="status" className="sr-only">{said}</p>
      {settled && missing ? <p className="mb-4 text-[14px] ink-muted">{t("compare.gone", { count: missing })}</p> : null}

      {failed ? (
        <EmptyState icon={<Columns2 className="size-6" />} title={t("compare.loadFailed")} note={t("common.loadFailedNote")}>
          <button type="button" onClick={() => void query.refetch()} className={BUTTON_PRIMARY}>{t("home.refreshCatalog")}</button>
        </EmptyState>
      ) : !shown.length && waiting ? (
        <div aria-hidden className={`${CARD} h-[420px] animate-pulse motion-reduce:animate-none`} />
      ) : !shown.length ? (
        <EmptyState icon={<Columns2 className="size-6" />} title={t("compare.emptyTitle")} note={t("compare.emptyNote")}>
          <Link href="/categories" className={BUTTON_PRIMARY}>{t("compare.browse")}</Link>
        </EmptyState>
      ) : shown.length === 1 ? (
        <OneProduct product={shown[0]} onRemove={() => remove(shown[0])} />
      ) : (
        <CompareTable products={shown} arabic={isArabic} onRemove={remove} />
      )}

      {failed ? null : <Suggestions products={shown} locale={locale} onAdd={add} />}
    </PageBody>
  );
}

/** One product chosen so far: what it is, and that one more makes it a comparison. */
function OneProduct({ product, onRemove }: { product: Product; onRemove: () => void }) {
  const { t } = useTranslation();
  const money = useMoney();
  return (
    <div className={`${CARD} flex items-center gap-4 p-3 sm:p-4`}>
      <Link href={hrefOf(product)} tabIndex={-1} aria-hidden className="size-20 shrink-0 overflow-hidden rounded-xl border border-[#e6e9ef] sm:size-24">
        <Thumb src={product.images[0]?.url} alt="" className="size-full bg-white object-contain" icon={<ShoppingBag className="size-5" />} />
      </Link>
      <div className="min-w-0 flex-1">
        <Link href={hrefOf(product)} dir="auto" className="align-parent line-clamp-2 text-[15px] font-bold leading-6 text-[#0a285a] hover:underline">{product.title}</Link>
        <p className="text-[15px] font-extrabold text-[#0a285a]">{money(product.priceRange.min)}</p>
        <p className="mt-1 text-[14px] leading-6 text-[#404553]">{t("compare.oneMore")}</p>
      </div>
      <RemoveButton product={product} onRemove={onRemove} className="self-start" />
    </div>
  );
}

function RemoveButton({ product, onRemove, className = "" }: { product: Product; onRemove: () => void; className?: string }) {
  const { t } = useTranslation();
  const name = t("compare.remove", { name: isolate(product.title) });
  return (
    <button type="button" onClick={onRemove} aria-label={name} title={name} className={`tap-target relative grid size-8 shrink-0 place-items-center rounded-full bg-white text-[#0a285a] shadow-[0_1px_4px_rgba(10,40,90,.18)] hover:bg-[#f0f2f5] ${className}`}>
      <X className="size-4" aria-hidden />
    </button>
  );
}

type Row = { key: string; label: string; cells: ReactNode[]; differs: boolean };

export function CompareTable({ products, arabic, onRemove }: { products: Product[]; arabic: boolean; onRemove: (product: Product) => void }) {
  const { t } = useTranslation();
  const wide = useMediaQuery("(min-width: 768px)");
  const [onlyDiffers, setOnlyDiffers] = useState(false);
  const least = cheapest(products);
  const specs = useMemo(() => compareRows(products, { arabic }), [products, arabic]);

  const rows: Row[] = [];
  const stars = products.map(product => productStars(product));
  if (stars.some(Boolean)) rows.push({
    key: "rating",
    label: t("browse.rating"),
    differs: rowDiffers(stars.map(star => (star ? star.value.toFixed(1) : null))),
    cells: stars.map(star => star ? (
      <span role="img" aria-label={star.count !== null ? t("product.ratingAriaCount", { value: star.value, max: star.scaleMax, count: star.count }) : t("product.ratingAria", { value: star.value, max: star.scaleMax })} className="inline-flex flex-wrap items-center gap-1.5">
        <StarRow value={star.value} scaleMax={star.scaleMax} />
        {star.count !== null ? <bdi dir="ltr" className="text-[12px] ink-muted">({star.count})</bdi> : null}
      </span>
    ) : null),
  });
  rows.push({
    key: "stock",
    label: t("compare.stock"),
    differs: rowDiffers(products.map(product => { const variant = variantOf(product); return variant?.availableForSale ? (variant.preorder ? "later" : "yes") : "no"; })),
    cells: products.map(product => <AvailabilityLine key={product.id} variant={variantOf(product)} size="small" />),
  });
  if (products.some(product => product.deliverySpeed)) rows.push({
    key: "speed",
    label: t("browse.deliverySpeed"),
    differs: rowDiffers(products.map(product => product.deliverySpeed ?? null)),
    cells: products.map(product => product.deliverySpeed ? <DeliverySpeedLine key={product.id} speed={product.deliverySpeed} className="text-[13px]" /> : null),
  });
  if (products.some(product => product.vendor)) rows.push({
    key: "seller",
    label: t("browse.seller"),
    differs: rowDiffers(products.map(product => product.vendor)),
    cells: products.map(product => product.vendor
      ? product.vendorSlug
        ? <Link key={product.id} href={`/stores/${encodeURIComponent(product.vendorSlug)}`} className="font-semibold text-[#0a285a] hover:underline"><bdi>{product.vendor}</bdi></Link>
        : <bdi key={product.id}>{product.vendor}</bdi>
      : null),
  });
  for (const row of specs) rows.push({ key: row.key, label: row.label, differs: row.differs, cells: row.values.map(value => (value === null ? null : <bdi key={value}>{value}</bdi>)) });

  const drawn = onlyDiffers ? rows.filter(row => row.differs) : rows;
  /* Two share a phone's width; a third is what scrolls in. */
  const column = wide ? 190 : 140;
  const names = wide ? 170 : 0;

  return (
    <>
      {rows.some(row => !row.differs) ? (
        <label className="mb-3 inline-flex min-h-11 cursor-pointer items-center gap-3 rounded-xl pe-3 text-[14px] font-semibold text-[#0a285a]">
          <input type="checkbox" role="switch" className="switch" checked={onlyDiffers} onChange={event => setOnlyDiffers(event.target.checked)} />
          {t("compare.onlyDiffers")}
        </label>
      ) : null}
      <div className={`${CARD} relative overflow-x-auto overflow-y-hidden`} tabIndex={0} role="region" aria-label={t("compare.title")} data-testid="compare-table">
        <table className="table-fixed border-collapse text-start" style={{ minWidth: names + products.length * column, width: "100%" }}>
          <colgroup>
            {wide ? <col style={{ width: names }} /> : null}
            {products.map(product => <col key={product.id} />)}
          </colgroup>
          <thead>
            <tr>
              {wide ? <th scope="col" className="p-4 align-bottom text-start text-[13px] font-semibold ink-muted">{t("compare.products", { count: products.length })}</th> : null}
              {products.map((product, index) => (
                <th key={product.id} scope="col" className={`p-2.5 text-start align-top font-normal sm:p-4 ${index || wide ? "border-s border-[#e6e9ef]" : ""}`}>
                  <ProductHead product={product} lowest={least.includes(index)} onRemove={() => onRemove(product)} />
                </th>
              ))}
            </tr>
          </thead>
          {drawn.map(row => (
            <tbody key={row.key} className="border-t border-[#e6e9ef]">
              {wide ? null : (
                <tr><th scope="rowgroup" colSpan={products.length} className="bg-[#f6f8fb] px-2.5 py-1.5 text-start text-[12px] font-semibold ink-muted"><span dir="auto" className="sticky start-2.5 inline-block">{row.label}</span></th></tr>
              )}
              <tr>
                {wide ? <th scope="row" className="bg-[#f6f8fb] px-4 py-3 text-start align-top text-[13px] font-semibold ink-muted"><span dir="auto" className="align-parent block">{row.label}</span></th> : null}
                {row.cells.map((cell, index) => (
                  <td key={products[index].id} className={`px-2.5 py-2.5 align-top text-[14px] leading-6 text-[#1e2633] [overflow-wrap:anywhere] sm:px-4 sm:py-3 ${index || wide ? "border-s border-[#e6e9ef]" : ""}`}>
                    {cell ?? <><Minus className="mt-1 size-4 text-[#8a97ab]" aria-hidden /><span className="sr-only">{t("compare.notSaid")}</span></>}
                  </td>
                ))}
              </tr>
            </tbody>
          ))}
        </table>
      </div>
      {onlyDiffers && !drawn.length ? <p role="status" className="mt-3 text-[14px] text-[#404553]">{t("compare.allSame")}</p> : null}
      {specs.length ? null : <p className="mt-3 text-[14px] ink-muted">{t("compare.noDetails")}</p>}
    </>
  );
}

/** A column's head: the photo, the name, what it costs, and the way to buy it. */
function ProductHead({ product, lowest, onRemove }: { product: Product; lowest: boolean; onRemove: () => void }) {
  const { t } = useTranslation();
  const money = useMoney();
  const { addItem } = useCart();
  const variant = product.variants.find(entry => entry.availableForSale);
  const was = product.variants.length === 1 ? product.variants[0].compareAtPrice : null;
  const buy = "mt-3 flex min-h-11 w-full items-center justify-center gap-1.5 rounded-full px-2 text-[13px] font-bold";
  return (
    <div>
      <div className="relative mx-auto max-w-[200px]">
        <Link href={hrefOf(product)} tabIndex={-1} aria-hidden className="block aspect-square overflow-hidden rounded-xl bg-white">
          <Thumb src={product.images[0]?.url} alt="" className="size-full bg-white object-contain" icon={<ShoppingBag className="size-5" />} />
        </Link>
        <RemoveButton product={product} onRemove={onRemove} className="!absolute end-0 top-0" />
      </div>
      <Link href={hrefOf(product)} dir="auto" className="align-parent mt-2 line-clamp-3 min-h-[60px] text-[13px] font-bold leading-5 text-[#0a285a] hover:underline sm:text-[14px]">{product.title}</Link>
      <p className="mt-1 text-[16px] font-extrabold text-[#0a285a]">{money(product.priceRange.min)}</p>
      {/* One line kept in every column, so the buttons under them line up. */}
      <p className="flex min-h-6 flex-wrap items-center gap-x-2 text-[12px]">
        {was ? <s className="ink-muted">{money(was)}</s> : null}
        {lowest ? <span className="rounded-md bg-[#e3f3e5] px-1.5 py-0.5 font-bold text-[#2f5d33]">{t("compare.lowest")}</span> : null}
      </p>
      {!variant ? (
        <StockReminder productId={product.id} title={product.title} className="mt-3 !rounded-full" />
      ) : product.variants.length > 1 ? (
        <Link href={hrefOf(product)} className={`${buy} border border-[#0a285a]/25 text-[#0a285a] hover:bg-[#f0f2f5]`}>{t("product.chooseOption")}</Link>
      ) : (
        <button
          type="button"
          onClick={() => { pressHaptic(); addItem(variant.id, 1, { product }).catch(() => { refusedHaptic(); toast.error(t("cart.addFailed")); }); }}
          aria-label={`${t("product.addToCart")}: ${product.title}`}
          className={`${buy} bg-[#0a285a] text-white hover:bg-[#0d3372]`}
        >
          <ShoppingBag className="hidden size-4 shrink-0 min-[400px]:block" aria-hidden />{t("product.addToCart")}
        </button>
      )}
    </div>
  );
}

/** What can be added: products like the first, then ones of its kind this device looked at. */
function Suggestions({ products, locale, onAdd }: { products: Product[]; locale: "en" | "ar"; onAdd: (product: Product) => void }) {
  const { t } = useTranslation();
  const money = useMoney();
  const first = products[0];
  const related = trpc.commerce.products.related.useQuery({ id: first?.id ?? "", locale }, { enabled: Boolean(first), staleTime: 5 * 60_000 });
  const [lately] = useState(() => viewedIds());
  const viewed = useProductsByIds(lately, { enabled: lately.length > 0 });
  const offered = compareSuggestions(products, [...(related.data ?? []), ...lately.flatMap(id => viewed.byId.get(id) ?? [])]);
  const scroll = useSideScroll<HTMLUListElement>([offered.length]);
  if (products.length >= MAX_COMPARE) return <p className="mt-6 text-[14px] ink-muted">{t("compare.full", { max: MAX_COMPARE })}</p>;
  if (!offered.length) return null;
  const title = t(products.length ? "compare.suggestTitle" : "compare.viewedTitle");
  return (
    <section aria-labelledby="compare-more" className="mt-8">
      <div className="flex items-center justify-between gap-3">
        <h2 id="compare-more" className="text-[17px] font-extrabold text-[#0a285a] sm:text-xl">{title}</h2>
        <ScrollArrows scroll={scroll} previousLabel={t("home.rowBack", { title })} nextLabel={t("home.rowOn", { title })} />
      </div>
      <ul ref={scroll.trackRef} className="hide-scrollbar -mx-4 mt-3 flex snap-x gap-3 overflow-x-auto overflow-y-hidden scroll-px-4 px-4 pb-1 sm:mx-0 sm:scroll-px-0 sm:px-0">
        {offered.map(product => (
          <li key={product.id} className="flex w-[152px] shrink-0 snap-start flex-col rounded-2xl border border-[#e6e9ef] bg-white p-2 sm:w-[176px]">
            <Link href={hrefOf(product)} tabIndex={-1} aria-hidden className="block aspect-square overflow-hidden rounded-xl bg-white">
              <Thumb src={product.images[0]?.url} alt="" className="size-full bg-white object-contain" icon={<ShoppingBag className="size-5" />} />
            </Link>
            <Link href={hrefOf(product)} dir="auto" className="align-parent mt-2 line-clamp-2 min-h-10 text-[13px] font-bold leading-5 text-[#0a285a] hover:underline">{product.title}</Link>
            <p className="mt-1 text-[14px] font-extrabold text-[#0a285a]">{money(product.priceRange.min)}</p>
            <div className="mt-auto pt-2">
              <button type="button" onClick={() => onAdd(product)} aria-label={t("compare.addName", { name: isolate(product.title) })} className="flex min-h-11 w-full items-center justify-center gap-1.5 rounded-full border border-[#0a285a]/25 text-[13px] font-bold text-[#0a285a] hover:bg-[#f0f2f5]">
                <Plus className="size-4 shrink-0" aria-hidden />{t("compare.add")}
              </button>
            </div>
          </li>
        ))}
      </ul>
    </section>
  );
}
