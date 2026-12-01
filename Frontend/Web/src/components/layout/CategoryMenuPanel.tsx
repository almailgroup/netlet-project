/**
 * What the header's Categories button opens on a wide screen — on the owner's
 * word ("add a category option that lets the user choose what category they
 * want", over a picture of the department row). The row lists only the
 * departments with something on sale, and only their names; this is the whole
 * shop's shape in one place, the wide screen's `/categories`.
 *
 * **Every department down the start side, the chosen one's subcategories
 * beside it.** "All departments" leads the list, as it led the row. A
 * department's row is a link to its page; resting the pointer on it, or the
 * keyboard reaching it, shows its subcategories — each a row with its picture
 * (the subcategory's own file, or the one kept from the portal,
 * `shownSubcategoryPicture`) and how many are on sale, a link to those
 * products (`/category/<slug>?sub=`), under the department's name, its count
 * and "View all". Every department, as the Categories page keeps them, each
 * with its count, so an empty one says so rather than being a surprise.
 *
 * **The pointer can cross to a subcategory without changing the department.**
 * A row takes over only once the pointer has rested on it for `SWITCH_MS`, so
 * a line drawn across three departments on the way to the panel picks none of
 * them.
 *
 * **The keyboard**: the department list is one stop. Tab reaches the chosen
 * department and goes on into its subcategories; the up and down arrows (Home
 * and End too) move between departments, each one shown as it is reached; the
 * arrow toward the panel goes to its first link, and the arrow back returns to
 * the department. A line for a screen reader says so.
 *
 * It is fetched when the button is first rested on, reached or pressed
 * (`lazyPage`), so the header's first download carries the button alone.
 */
import { useEffect, useId, useRef, useState, type KeyboardEvent, type ReactNode } from "react";
import { ChevronRight } from "lucide-react";
import { Link } from "wouter";
import { DepartmentArt } from "@/components/browse/DepartmentArt";
import { DepartmentIcon } from "@/components/browse/DepartmentIcon";
import { SubcategoryIcon } from "@/components/browse/SubcategoryIcon";
import { useTranslation } from "@/hooks/useTranslation";
import { appPath } from "@/lib/basePath";
import { trpc } from "@/lib/trpc";
import { categorySlug } from "@shared/commerce/browse";
import { ALL_DEPARTMENTS, SHOP_DEPARTMENTS } from "@shared/commerce/departments";
import { subcategoriesOf, subcategoryName, type Subcategory } from "@shared/commerce/subcategories";
import { shownSubcategoryPicture } from "@shared/commerce/subcategoryPictures";

/** How long the pointer rests on a department before its subcategories are shown. */
export const SWITCH_MS = 80;

const FRESH = { staleTime: 5 * 60 * 1000 } as const;

/**
 * The department the menu opens on: the one the page is in, else the first
 * with something on sale, else the first.
 */
export function menuStartsOn(current: string | null | undefined, counts: Record<string, number> | undefined): string {
  const here = SHOP_DEPARTMENTS.find(department => department.name === current);
  if (here) return here.slug;
  const stocked = counts ? SHOP_DEPARTMENTS.find(department => (counts[department.slug] ?? 0) > 0) : undefined;
  return (stocked ?? SHOP_DEPARTMENTS[0]).slug;
}

export default function CategoryMenuPanel({ id, current, focusAsk, onChosen }: {
  id: string;
  /** The department the page is in, by its query ("All", "Electronics"), or null — marked as the current page. */
  current: string | null;
  /** Counts the keyboard's Down arrow on the button: each one sends focus to the department shown. */
  focusAsk: number;
  /** A link in the menu was followed. */
  onChosen: () => void;
}) {
  const { t, locale } = useTranslation();
  const arabic = locale === "ar";
  const counts = trpc.commerce.departmentCounts.useQuery(undefined, FRESH).data;
  const subCounts = trpc.commerce.subcategoryCounts.useQuery(undefined, FRESH).data;
  const pictures = trpc.subcategoryPictures.list.useQuery(undefined, FRESH).data;
  const [chosen, setChosen] = useState<string | null>(null);
  const selected = chosen ?? menuStartsOn(current, counts);
  const department = SHOP_DEPARTMENTS.find(entry => entry.slug === selected) ?? SHOP_DEPARTMENTS[0];
  const hintId = useId();
  const titleId = useId();
  const list = useRef<HTMLUListElement>(null);
  const panel = useRef<HTMLDivElement>(null);
  const resting = useRef<number | null>(null);

  const countLine = (count: number) =>
    count === 0 ? t("browse.countNone") : count === 1 ? t("browse.countOne") : t("browse.countMany", { count });
  const departmentLinks = () => [...(list.current?.querySelectorAll<HTMLAnchorElement>("a[data-dept]") ?? [])];
  const selectedLink = () => list.current?.querySelector<HTMLAnchorElement>(`a[data-dept="${department.slug}"]`) ?? null;

  useEffect(() => { if (focusAsk > 0) selectedLink()?.focus(); }, [focusAsk]);
  useEffect(() => () => { if (resting.current) window.clearTimeout(resting.current); }, []);

  const restOn = (slug: string) => {
    if (resting.current) window.clearTimeout(resting.current);
    resting.current = window.setTimeout(() => setChosen(slug), SWITCH_MS);
  };
  const stopResting = () => {
    if (resting.current) window.clearTimeout(resting.current);
    resting.current = null;
  };

  /* The arrow that points at the panel: right on the English page, left on the Arabic. */
  const toPanel = arabic ? "ArrowLeft" : "ArrowRight";
  const toList = arabic ? "ArrowRight" : "ArrowLeft";

  const onListKey = (event: KeyboardEvent<HTMLUListElement>) => {
    const links = departmentLinks();
    const at = links.indexOf(document.activeElement as HTMLAnchorElement);
    if (at < 0) return;
    const go = (index: number) => { event.preventDefault(); links[(index + links.length) % links.length]?.focus(); };
    if (event.key === "ArrowDown") go(at + 1);
    else if (event.key === "ArrowUp") go(at - 1);
    else if (event.key === "Home") go(0);
    else if (event.key === "End") go(links.length - 1);
    else if (event.key === toPanel) {
      const first = panel.current?.querySelector<HTMLAnchorElement>("a");
      if (first) { event.preventDefault(); first.focus(); }
    }
  };
  const onPanelKey = (event: KeyboardEvent<HTMLDivElement>) => {
    if (event.key !== toList) return;
    event.preventDefault();
    selectedLink()?.focus();
  };

  const name = t(department.label);
  const page = `/category/${categorySlug(department.name)}`;
  const subs = subcategoriesOf(department.slug);
  const departmentCount = counts ? counts[department.slug] ?? 0 : null;

  return (
    <div
      id={id}
      /* A link followed puts the menu away, the page it opens included. */
      onClick={event => { if ((event.target as Element).closest("a")) onChosen(); }}
      className="cat-menu absolute start-0 top-full z-[35] mt-1.5 flex h-[min(37rem,calc(100dvh-10rem))] w-[min(70rem,calc(100vw-4rem))] overflow-hidden rounded-2xl border border-[#e2e7ef] bg-white text-start shadow-[0_24px_56px_-16px_rgba(10,40,90,.32)]"
    >
      <div className="w-[15.5rem] shrink-0 overflow-y-auto overscroll-contain border-e border-[#e8ecf2] bg-[#f6f8fb] p-2 xl:w-64">
        <p id={hintId} className="sr-only">{t("categoryMenu.keys")}</p>
        <ul ref={list} aria-label={t("nav.categories")} onKeyDown={onListKey} className="space-y-0.5">
          <li>
            <MenuDepartment
              slug="all"
              href={`/category/${categorySlug(ALL_DEPARTMENTS.query)}`}
              icon={<DepartmentIcon query={ALL_DEPARTMENTS.query} className="size-[18px]" strokeWidth={1.9} />}
              tint="#ffffff"
              name={t(ALL_DEPARTMENTS.label)}
              current={current === ALL_DEPARTMENTS.query}
              selected={false}
              tabbable={false}
            />
          </li>
          <li aria-hidden className="mx-2 my-1.5 h-px bg-[#e3e8ef]" />
          {SHOP_DEPARTMENTS.map(entry => (
            <li key={entry.slug}>
              <MenuDepartment
                slug={entry.slug}
                href={`/category/${categorySlug(entry.name)}`}
                icon={<DepartmentIcon query={entry.name} className="size-[18px]" strokeWidth={1.9} />}
                tint={entry.tint}
                name={t(entry.label)}
                empty={counts ? (counts[entry.slug] ?? 0) === 0 : false}
                current={current === entry.name}
                selected={entry.slug === department.slug}
                tabbable={entry.slug === department.slug}
                describedBy={entry.slug === department.slug ? hintId : undefined}
                onFocus={() => { stopResting(); setChosen(entry.slug); }}
                onRest={() => restOn(entry.slug)}
                onLeave={stopResting}
              />
            </li>
          ))}
        </ul>
      </div>

      <div ref={panel} onKeyDown={onPanelKey} className="flex min-w-0 flex-1 flex-col overflow-y-auto overscroll-contain px-6 pb-6 pt-5">
        <div className="flex flex-wrap items-baseline gap-x-3 gap-y-1">
          <p id={titleId} className="text-[20px] font-extrabold leading-tight text-[#0a285a]">{name}</p>
          {departmentCount !== null ? <span className="text-[13px] font-semibold ink-muted">{countLine(departmentCount)}</span> : null}
          <Link
            href={page}
            aria-label={t("categories.seeAllIn", { name })}
            className="ms-auto inline-flex items-center gap-1 rounded-full px-2 py-1 text-[14px] font-bold text-[#0a285a] hover:bg-[#0a285a]/[.06]"
          >
            {t("home.viewAll")}
            <ChevronRight aria-hidden className="size-4 rtl:-scale-x-100" strokeWidth={2.25} />
          </Link>
        </div>
        {/* Keyed by the department, so a new one's rows settle in together. */}
        <ul key={department.slug} aria-labelledby={titleId} className="cat-menu-swap mt-4 grid grid-cols-2 gap-2.5 xl:grid-cols-3">
          {subs.map(entry => (
            <li key={entry.slug} className="min-w-0">
              <MenuSubcategory
                entry={entry}
                href={`${page}?sub=${entry.slug}`}
                picture={shownSubcategoryPicture(pictures, department.slug, entry.slug)}
                name={subcategoryName(entry, arabic)}
                note={subCounts ? countLine(subCounts[department.slug]?.[entry.slug] ?? 0) : null}
              />
            </li>
          ))}
        </ul>
        {/* The department itself, on its own colour with its own picture, in
            the room its subcategories leave — the home page's art, so the
            menu shows each part of the shop as the home page does. The
            same place as "View all", so it is for the eye and the pointer
            alone: one link to a page is what a keyboard and a screen reader
            meet (the card photo's rule). */}
        <Link
          href={page}
          tabIndex={-1}
          aria-hidden
          key={`art-${department.slug}`}
          className="cat-menu-swap group mt-auto hidden min-h-[9.5rem] items-center gap-4 overflow-hidden rounded-2xl ps-6 pt-5 hover:bg-transparent xl:flex"
          style={{ background: department.tint }}
        >
          <span className="min-w-0 flex-1 pb-5">
            <span className="block text-[18px] font-extrabold leading-tight text-[#0a285a]">{t("categories.seeAllIn", { name })}</span>
            {departmentCount !== null ? <span className="mt-1 block text-[13px] font-semibold text-[#2b3a55]">{countLine(departmentCount)}</span> : null}
            <span className="tint-in-group mt-3 inline-flex items-center gap-1 rounded-full bg-white px-3.5 py-1.5 text-[13px] font-bold text-[#0a285a] shadow-[0_1px_2px_rgba(10,40,90,.12)]">
              {t("home.viewAll")}
              <ChevronRight className="size-3.5 rtl:-scale-x-100" strokeWidth={2.5} />
            </span>
          </span>
          <DepartmentArt slug={department.slug} eager className="h-36 w-48 shrink-0 self-end" />
        </Link>
      </div>
    </div>
  );
}

/** One department in the list: its icon on its own tint, its name, and a chevron while its subcategories are shown. */
function MenuDepartment({ slug, href, icon, tint, name, empty = false, current, selected, tabbable, describedBy, onFocus, onRest, onLeave }: {
  slug: string;
  href: string;
  icon: ReactNode;
  tint: string;
  name: string;
  /** Nothing on sale in it yet: drawn in the muted ink. */
  empty?: boolean;
  current: boolean;
  selected: boolean;
  tabbable: boolean;
  describedBy?: string;
  onFocus?: () => void;
  onRest?: () => void;
  onLeave?: () => void;
}) {
  return (
    <Link
      href={href}
      data-dept={slug}
      tabIndex={tabbable ? 0 : -1}
      aria-current={current ? "page" : undefined}
      aria-describedby={describedBy}
      onFocus={onFocus}
      onPointerEnter={event => { if (event.pointerType === "mouse") onRest?.(); }}
      onPointerLeave={event => { if (event.pointerType === "mouse") onLeave?.(); }}
      className={`relative flex min-h-10 items-center gap-2.5 rounded-xl py-1.5 pe-2 ps-1.5 text-[14px] leading-tight transition-colors ${
        selected
          ? "bg-white font-bold text-[#0a285a] shadow-[0_1px_3px_rgba(10,40,90,.1)]"
          : `font-semibold ${empty ? "ink-muted" : "text-[#0a285a]"} hover:bg-[#0a285a]/[.06]`
      }`}
    >
      <span aria-hidden className="grid size-7 shrink-0 place-items-center rounded-lg text-[#0a285a]" style={{ background: tint }}>
        {icon}
      </span>
      <span className="min-w-0 flex-1">{name}</span>
      {current ? <span aria-hidden className="size-1.5 shrink-0 rounded-full bg-[#f2683a]" /> : null}
      <ChevronRight
        aria-hidden
        className={`size-4 shrink-0 rtl:-scale-x-100 ${selected ? "text-[#0a285a]" : "text-transparent"}`}
        strokeWidth={2.25}
      />
    </Link>
  );
}

/**
 * One subcategory: its picture on white in a pale row, its name and how many
 * are on sale — a link to those products. A picture that cannot be read gives
 * the tile back to the subcategory's icon.
 */
function MenuSubcategory({ entry, href, picture, name, note }: {
  entry: Subcategory;
  href: string;
  picture: string | null;
  name: string;
  note: string | null;
}) {
  const [failed, setFailed] = useState<string | null>(null);
  const shown = picture && failed !== picture ? picture : null;
  return (
    <Link href={href} className="tint-on-hover flex min-h-[4.25rem] items-center gap-3 rounded-xl bg-[#f3f5f9] p-2 text-start">
      {shown ? (
        <span aria-hidden className="grid size-[52px] shrink-0 place-items-center overflow-hidden rounded-lg bg-white">
          <img src={appPath(shown)} alt="" loading="eager" decoding="async" width={52} height={52} onError={() => setFailed(shown)} className="size-full object-contain" />
        </span>
      ) : (
        <span aria-hidden className="grid size-[52px] shrink-0 place-items-center rounded-lg bg-[#e2e6ed] text-[#2b3a55]">
          <SubcategoryIcon icon={entry.icon} />
        </span>
      )}
      <span className="min-w-0 flex-1">
        <span className="block text-[14px] font-bold leading-tight text-[#0a285a]">{name}</span>
        {note ? <span className="mt-0.5 block text-[12px] leading-4 ink-muted">{note}</span> : null}
      </span>
    </Link>
  );
}
