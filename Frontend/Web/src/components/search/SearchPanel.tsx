/**
 * What the search opens: what it offers an empty field, and what it found.
 *
 * `LiveSearch` decides and this draws. One structure at every width, sized by
 * the room the panel has: a phone's sheet is one column with the ways to
 * narrow in a row that scrolls sideways, so the products are on the screen
 * above the keyboard; a wide screen's card is two columns, the ways to narrow
 * beside the products (or the departments beside what is trending).
 *
 * Every option is a plate of white on the panel's glass, and pressing one
 * never takes the focus from the field (`onMouseDown`), which is the WAI-ARIA
 * combobox's rule: the field keeps the keyboard and names the option it is on.
 */
import { ArrowRight, Clock, Search, Tag } from "lucide-react";
import type { ComponentType, ReactNode } from "react";
import { Link } from "wouter";
import { DepartmentArt } from "@/components/browse/DepartmentArt";
import { DepartmentIcon } from "@/components/browse/DepartmentIcon";
import { Thumb } from "@/components/product/Thumb";
import type { SearchEntry } from "@/components/search/LiveSearch";
import { StoreMark } from "@/components/store/StoreCard";
import { categoryMessageKey } from "@/content/homeLayout";
import { useMoney, useTranslation } from "@/hooks/useTranslation";
import { noteViewSource } from "@/lib/productViews";
import { ALL_DEPARTMENTS, type Department } from "@shared/commerce/departments";
import { savingsPercent } from "@shared/commerce/productDetail";
import { highlightParts } from "@shared/commerce/search";
import type { Product } from "@shared/commerce/types";
import type { MessageKey } from "@shared/i18n/dictionary";

const PLATE = "border border-white/80 bg-white/90 shadow-[0_1px_2px_rgba(10,40,90,.06)]";
const keepFocus = (event: React.MouseEvent) => event.preventDefault();

function Heading({ children, end }: { children: ReactNode; end?: ReactNode }) {
  return (
    <div className="flex min-h-8 items-center justify-between gap-3 pb-2">
      <h2 className="text-[14px] font-bold text-[#0a285a]">{children}</h2>
      {end}
    </div>
  );
}

/** A product's price the way a card says it: what it costs, what it was, and the saving. */
function Price({ product }: { product: Product }) {
  const { t } = useTranslation();
  const money = useMoney();
  const { min, max } = product.priceRange;
  const variant = product.variants.find(entry => entry.availableForSale) ?? product.variants[0];
  const several = Number(min.amount) < Number(max.amount);
  const was = several ? null : variant?.compareAtPrice ?? null;
  const saving = was && variant ? savingsPercent(variant.price, was) : 0;
  return (
    <span className="flex flex-wrap items-center gap-x-2 gap-y-0.5">
      <span className="text-[14px] font-bold text-[#0a285a]">{several ? t("browse.priceFrom", { min: money(min) }) : money(min)}</span>
      {was && saving > 0 ? (
        <>
          <span className="text-[12px] text-[#536b8c] line-through">{money(was)}</span>
          <span dir="ltr" className="rounded bg-[#f2683a] px-1 text-[12px] font-bold leading-[18px] text-[#0a285a]">−{saving}%</span>
        </>
      ) : null}
    </span>
  );
}

const photo = (product: Product, size: string) => (
  <Thumb src={product.images[0]?.url} alt="" className={`${size} shrink-0 rounded-xl object-contain`} fallbackClassName="bg-[#eef1f6] text-[#8a99b2]" icon={<Search className="size-4" />} />
);

/** Before anything is typed: the quick links, what this device searched for, what is trending, and the departments. */
export function SearchStart({ wide, recent, listboxId, optionId, activeIndex, onHighlight, onRecent, onClearRecent, shortcuts, trending, departments, onFollow }: {
  wide: boolean;
  recent: string[];
  listboxId: string;
  optionId: (index: number) => string;
  activeIndex: number;
  onHighlight: (index: number) => void;
  onRecent: (term: string) => void;
  onClearRecent: () => void;
  shortcuts: { key: string; href: string; label: MessageKey; icon: ComponentType<{ className?: string }> }[];
  trending: Product[];
  departments: readonly Department[];
  /** A link was followed: the search puts itself and the keyboard away. */
  onFollow: () => void;
}) {
  const { t } = useTranslation();
  const beside = wide && trending.length > 0;
  return (
    <div className={beside ? "grid grid-cols-[minmax(0,1fr)_17rem] gap-5" : undefined}>
      <div className="min-w-0 space-y-4">
        {/* One row, first: it was under five rows of departments, off the foot of every phone. */}
        <nav aria-label={t("header.searchShortcuts")} className={wide ? "flex flex-wrap gap-2" : "-mx-4 flex gap-2 overflow-x-auto overflow-y-hidden px-4 pb-0.5 sm:mx-0 sm:px-0 [scrollbar-width:none] [&::-webkit-scrollbar]:hidden"}>
          {shortcuts.map(({ key, href, label, icon: Icon }) => (
            <Link key={key} href={href} onMouseDown={keepFocus} onClick={onFollow} className={`tint-on-hover flex shrink-0 items-center gap-2 rounded-full ${PLATE} font-bold text-[#0a285a] ${wide ? "min-h-10 pe-3.5 ps-3 text-[13px]" : "min-h-11 pe-4 ps-3.5 text-[14px]"}`}>
              <Icon className="size-[18px] shrink-0 ink-accent" aria-hidden />
              {t(label)}
            </Link>
          ))}
        </nav>

        {recent.length ? (
          <section>
            <Heading end={
              <button type="button" onMouseDown={keepFocus} onClick={onClearRecent} aria-label={t("header.clearRecentAria")} className="tap-target tint-on-hover rounded-full bg-white/80 px-3 py-1 text-[13px] font-bold ink-accent">
                {t("header.clearRecent")}
              </button>
            }>{t("header.recentSearches")}</Heading>
            {/* Chips rather than rows: six searches in two lines, not six lines. */}
            <div id={listboxId} role="listbox" aria-label={t("header.recentSearches")} className="flex flex-wrap gap-2">
              {recent.map((term, index) => (
                <button
                  key={term}
                  id={optionId(index)}
                  type="button"
                  role="option"
                  aria-selected={activeIndex === index}
                  tabIndex={-1}
                  onMouseDown={keepFocus}
                  onMouseEnter={() => onHighlight(index)}
                  onClick={() => onRecent(term)}
                  className={`tint-on-hover flex min-h-10 max-w-full items-center gap-1.5 rounded-full border px-3 text-[14px] font-medium text-[#0a285a] shadow-[0_1px_2px_rgba(10,40,90,.06)] ${activeIndex === index ? "border-[#0a285a]/40 bg-white" : "border-white/80 bg-white/90"}`}
                >
                  <Clock className="size-4 shrink-0 text-[#536b8c]" aria-hidden />
                  <span dir="auto" className="min-w-0 truncate">{term}</span>
                </button>
              ))}
            </div>
          </section>
        ) : null}

        {trending.length && !beside ? (
          <section>
            <Heading>{t("rail.trending.title")}</Heading>
            <ul className="-mx-4 flex gap-2 overflow-x-auto overflow-y-hidden px-4 pb-1 sm:-mx-6 sm:px-6 [scrollbar-width:none] [&::-webkit-scrollbar]:hidden">
              {trending.map(product => (
                <li key={product.id} className="w-[8.25rem] shrink-0">
                  <Link href={`/products/${encodeURIComponent(product.handle)}`} onMouseDown={keepFocus} onClick={() => { noteViewSource("search"); onFollow(); }} className={`tint-on-hover flex h-full flex-col gap-1.5 rounded-2xl ${PLATE} p-2`}>
                    {photo(product, "aspect-square w-full")}
                    <span dir="auto" className="align-parent line-clamp-2 min-h-[2.1rem] text-[13px] font-medium leading-[1.05rem] text-[#0a285a]">{product.title}</span>
                    <Price product={product} />
                  </Link>
                </li>
              ))}
            </ul>
          </section>
        ) : null}

        {/* By the panel's own room, never the window's: under a narrow field a
            window's breakpoint drew tiles too small for their names. */}
        <section className="@container">
          <Heading end={
            <Link href="/category/all" onMouseDown={keepFocus} onClick={onFollow} className="tap-target tint-on-hover rounded-full bg-white/80 px-3 py-1 text-[13px] font-bold ink-accent">
              {t(ALL_DEPARTMENTS.label)}
            </Link>
          }>{t("header.shopByDepartment")}</Heading>
          <ul className="grid grid-cols-3 gap-2 @min-[20.5rem]:grid-cols-4 @2xl:grid-cols-6">
            {departments.map(department => (
              <li key={department.slug} className="min-w-0">
                <Link href={`/category/${department.slug}`} onMouseDown={keepFocus} onClick={onFollow} className={`tint-on-hover flex h-full flex-col items-center rounded-2xl ${PLATE} px-1 pb-2 pt-1.5 text-center`}>
                  <DepartmentArt slug={department.slug} className="aspect-[4/3] w-full max-w-[5.5rem]" />
                  <span className="mt-1 line-clamp-2 text-[12px] font-bold leading-[1.15] text-[#0a285a]">{t(department.label)}</span>
                </Link>
              </li>
            ))}
          </ul>
        </section>
      </div>

      {beside ? (
        <section className="min-w-0">
          <Heading>{t("rail.trending.title")}</Heading>
          <ul className="space-y-2">
            {trending.map(product => (
              <li key={product.id}>
                <Link href={`/products/${encodeURIComponent(product.handle)}`} onMouseDown={keepFocus} onClick={() => { noteViewSource("search"); onFollow(); }} className={`tint-on-hover flex items-center gap-3 rounded-2xl ${PLATE} p-2`}>
                  {photo(product, "size-16")}
                  <span className="min-w-0 flex-1">
                    <span dir="auto" className="align-parent line-clamp-2 text-[13px] font-medium leading-[1.15rem] text-[#0a285a]">{product.title}</span>
                    <Price product={product} />
                  </span>
                </Link>
              </li>
            ))}
          </ul>
        </section>
      ) : null}
    </div>
  );
}

/** What was found: the ways to narrow it, then the products, one list to the arrow keys. */
export function SearchFound({ wide, entries, typed, highlight, busy, listboxId, optionId, activeIndex, onHighlight, onChoose }: {
  wide: boolean;
  entries: SearchEntry[];
  typed: string;
  /** The words a title's match is drawn bold for: the catalogue's own spelling once it has corrected them. */
  highlight: string;
  busy: boolean;
  listboxId: string;
  optionId: (index: number) => string;
  activeIndex: number;
  onHighlight: (index: number) => void;
  onChoose: (entry: SearchEntry) => void;
}) {
  const { t } = useTranslation();
  const ways = entries.filter(entry => entry.kind !== "product").length;
  const products = entries.length - ways;
  const split = wide && ways > 0 && products > 0;

  const option = (entry: SearchEntry, index: number, className: string, children: ReactNode) => (
    <button
      key={entry.key}
      id={optionId(index)}
      type="button"
      role="option"
      aria-selected={activeIndex === index}
      tabIndex={-1}
      onMouseDown={keepFocus}
      onMouseEnter={() => onHighlight(index)}
      onClick={() => onChoose(entry)}
      className={`${className} scroll-my-2 text-start text-[#0a285a] ${activeIndex === index ? "bg-[#0a285a]/[.06]" : "hover:bg-[#0a285a]/[.06]"}`}
    >
      {children}
    </button>
  );

  const counted = (count: number) => (count === 1 ? t("browse.countOne") : t("browse.countMany", { count }));
  const mark = (icon: ReactNode) => <span className={`grid shrink-0 place-items-center rounded-full bg-[#eef1f6] ${wide ? "size-9" : "size-8"}`}>{icon}</span>;
  const way = (entry: SearchEntry, index: number) => {
    let face: ReactNode;
    let words: ReactNode;
    let line: string;
    if (entry.kind === "store") {
      face = <StoreMark name={entry.store.name} logoUrl={entry.store.logoUrl} size="sm" />;
      words = <bdi dir="auto">{entry.store.name}</bdi>;
      line = `${t("search.kindStore")} · ${counted(entry.store.matching)}`;
    } else if (entry.kind === "within") {
      face = mark(<DepartmentIcon query={entry.department.name} className="size-4 text-[#0a285a]" />);
      words = <><bdi dir="auto">{typed}</bdi> <span className="font-medium">{t("search.inDepartment", { department: t(entry.department.label) })}</span></>;
      line = counted(entry.count);
    } else if (entry.kind === "department") {
      face = mark(<DepartmentIcon query={entry.department.name} className="size-4 text-[#0a285a]" />);
      words = t(entry.department.label);
      line = t("search.kindDepartment");
    } else if (entry.kind === "brand") {
      face = mark(<Tag className="size-4 text-[#0a285a]" aria-hidden />);
      words = <bdi dir="auto">{entry.brand}</bdi>;
      line = t("search.kindBrand");
    } else return null;
    return wide
      ? option(entry, index, "flex w-full items-center gap-3 rounded-xl px-2 py-1.5", <>
          {face}
          <span className="min-w-0 flex-1">
            <span className="line-clamp-2 text-[14px] font-bold leading-[1.15rem]">{words}</span>
            <span className="block truncate text-[12px] text-[#536b8c]">{line}</span>
          </span>
          <ArrowRight className="size-4 shrink-0 ink-muted rtl:-scale-x-100" aria-hidden />
        </>)
      : option(entry, index, `flex min-h-12 max-w-[15rem] shrink-0 items-center gap-2 rounded-2xl ${PLATE} py-1 pe-3.5 ps-1.5`, <>
          {face}
          <span className="min-w-0">
            <span className="block truncate text-[14px] font-bold leading-[1.1rem]">{words}</span>
            <span className="block truncate text-[12px] leading-4 text-[#536b8c]">{line}</span>
          </span>
        </>);
  };

  const found = (product: Product) => {
    const key = product.productType ? categoryMessageKey(product.productType) : null;
    const department = key ? t(key) : product.productType;
    return (
      <>
        {photo(product, "size-14 sm:size-16")}
        <span className="min-w-0 flex-1">
          {/* The words searched for in bold, matched as the search matches them; two lines, since a phone's one line cut nearly every name. */}
          <span dir="auto" className="align-parent line-clamp-2 text-[14px] font-medium leading-[1.2rem]">
            {highlightParts(product.title, highlight).map((part, index) => (
              part.hit ? <strong key={index} className="font-extrabold">{part.text}</strong> : <span key={index}>{part.text}</span>
            ))}
          </span>
          <span className="mt-0.5 flex flex-wrap items-center gap-x-2">
            <Price product={product} />
            {product.variants.some(variant => variant.availableForSale) ? null : <span className="text-[12px] font-bold text-[#a13a2a]">{t("product.soldOut")}</span>}
          </span>
          {department ? <span className="block truncate text-[12px] text-[#536b8c]">{department}</span> : null}
        </span>
      </>
    );
  };

  return (
    <div id={listboxId} role="listbox" aria-label={t("header.matchingCatalog")} aria-busy={busy || undefined} className={split ? "grid grid-cols-[16rem_minmax(0,1fr)] items-start gap-3" : "space-y-2"}>
      {ways ? (
        <div role="group" aria-label={t("search.suggestions")} className={wide ? `rounded-2xl ${PLATE} p-1.5` : "-mx-4 flex gap-2 overflow-x-auto overflow-y-hidden px-4 pb-0.5 sm:-mx-6 sm:px-6 [scrollbar-width:none] [&::-webkit-scrollbar]:hidden"}>
          {entries.map((entry, index) => way(entry, index))}
        </div>
      ) : null}
      {products ? (
        <div role="group" aria-label={t("search.products")} className={`@container rounded-2xl ${PLATE} p-1.5`}>
          <div role="presentation" className="grid grid-cols-1 gap-0.5 @2xl:grid-cols-2">
            {entries.map((entry, index) => (entry.kind === "product" ? option(entry, index, "flex w-full items-center gap-3 rounded-xl p-1.5 pe-3", found(entry.product)) : null))}
          </div>
        </div>
      ) : null}
    </div>
  );
}

/** The first answer on its way: the rows it will arrive in, so nothing moves when it lands. */
export function SearchWaiting() {
  return (
    <div aria-hidden className={`space-y-0.5 rounded-2xl ${PLATE} p-1.5`}>
      {[0, 1, 2, 3].map(row => (
        <div key={row} className="flex items-center gap-3 p-1.5">
          <span className="size-14 shrink-0 animate-pulse rounded-xl bg-[#eef1f5] sm:size-16" />
          <span className="flex-1 space-y-2">
            <span className="block h-3 w-4/5 animate-pulse rounded bg-[#eef1f5]" />
            <span className="block h-3 w-1/3 animate-pulse rounded bg-[#eef1f5]" />
          </span>
        </div>
      ))}
    </div>
  );
}
