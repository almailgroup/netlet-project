/**
 * The filters, drawn three ways from one list: the wide screen's rail, the
 * phone's Filter sheet with every group down its side, and the one group a
 * chip opens.
 *
 * Every group is derived from the products on the page (`facetsFor`) and, on
 * a subcategory's page, from the filters NetLet offers for it
 * (`subcategoryFields.ts`), in the order `panelGroups` gives all three — so a
 * chip never names a group the sheet does not draw. The number beside an
 * answer is what ticking it would leave with everything else as it is ticked
 * (`facetCounts`).
 */
import { useEffect, useId, useMemo, useRef, useState, type KeyboardEvent, type ReactNode } from "react";
import { StarRow } from "@/components/ui/StarRow";
import { useDinars, useTranslation } from "@/hooks/useTranslation";
import {
  panelGroups, priceBandValue,
  type BrowseFilters, type FacetCounts, type Facets, type FilterGroup as Group, type FilterGroupKey,
} from "@shared/commerce/browse";
import type { DeliverySpeed } from "@shared/commerce/deliverySpeed";
import { AnswerRow, Answers, FilterGroup } from "./FilterGroup";
import { answersOf, isTick, useFilterWords, type FilterWords } from "./filterWords";

export type FilterProps = {
  facets: Facets;
  filters: BrowseFilters;
  counts: FacetCounts;
  groups: Group[];
  onChange: (patch: Partial<BrowseFilters>) => void;
  onSelectCategory: (category: string) => void;
};

/** How many groups of the rail open by themselves; the rest are a press away. */
const OPEN_GROUPS = 5;
/** How many answers the rail's lists, sizes and colours open on. */
const RAIL_LIMITS = { list: 7, tiles: 12, swatches: 9 } as const;

const toggled = (list: readonly string[], value: string) => (list.includes(value) ? list.filter(entry => entry !== value) : [...list, value]);

type Section = {
  title: string;
  /** What is ticked in it, in words. */
  summary: string;
  body: ReactNode;
};

/** A group's name, what is ticked in it and its controls, for a finger or for a pointer. */
function useSections({ facets, filters, counts, onChange, onSelectCategory }: FilterProps, roomy: boolean) {
  const { t } = useTranslation();
  const words = useFilterWords(facets);

  return (key: FilterGroupKey): Section => {
    const title = words.title(key);
    const limits = roomy ? null : RAIL_LIMITS;
    /** A group of plain values: how it is laid out, what is ticked, and a tick's effect. */
    const choices = (
      values: { value: string; count: number }[],
      ticked: readonly string[],
      set: (value: string) => void,
      look: "list" | "tiles" | "swatches" = "list",
      note?: string,
    ): Section => ({
      title,
      summary: ticked.map(value => words.answer(key, value)).join(" · "),
      body: (
        <>
          {note ? <p className="mb-2 text-[13px] leading-5 ink-muted">{note}</p> : null}
          <Answers
            title={title}
            answers={answersOf(key, values.length ? values : ticked.map(value => ({ value, count: 0 })), words, counts)}
            ticked={ticked}
            look={look}
            limit={limits?.[look]}
            roomy={roomy}
            empty={t("browse.nothingToChoose")}
            onToggle={set}
          />
        </>
      ),
    });

    switch (key) {
      case "category": {
        const chosen = filters.category === "all" ? [] : [filters.category];
        return choices(facets.categories, chosen, value => onSelectCategory(filters.category === value ? "all" : value));
      }
      case "brand": return choices(facets.brands, filters.brands, value => onChange({ brands: toggled(filters.brands, value) }));
      case "seller": return choices(facets.sellers, filters.sellers, value => onChange({ sellers: toggled(filters.sellers, value) }));
      case "speed": return choices(facets.speeds, filters.speeds, value => onChange({ speeds: toggled(filters.speeds, value) as DeliverySpeed[] }));
      case "price": return { title, summary: priceSummary(filters, words), body: <PriceChoice facets={facets} filters={filters} counts={counts} words={words} roomy={roomy} onChange={onChange} /> };
      case "rating":
        return {
          title,
          summary: filters.minRating === null ? "" : words.answer(key, String(filters.minRating)),
          body: facets.ratings.length || filters.minRating !== null ? (
            (facets.ratings.length ? facets.ratings : [{ value: String(filters.minRating), count: 0 }]).map(({ value }) => {
              const stars = Number(value);
              return (
                <AnswerRow
                  key={value}
                  label={<span className="flex items-center gap-2"><StarRow value={stars} size={roomy ? 17 : 15} />{words.answer(key, value)}</span>}
                  count={counts(key, value)}
                  checked={filters.minRating === stars}
                  spent={counts(key, value) === 0}
                  roomy={roomy}
                  onChange={() => onChange({ minRating: filters.minRating === stars ? null : stars })}
                />
              );
            })
          ) : <p className="py-1 text-[13px] leading-5 ink-muted">{t("browse.nothingToChoose")}</p>,
        };
      case "offers": {
        /* Each row where it can narrow the page or is ticked — the groups' own rule. */
        const narrows = (count: number) => count > 0 && count < facets.total;
        const rows = [
          { value: "stock", on: filters.inStock, drawn: narrows(facets.inStock), set: { inStock: !filters.inStock } },
          { value: "offer", on: filters.onOffer, drawn: narrows(facets.onOffer), set: { onOffer: !filters.onOffer } },
          { value: "express", on: filters.express, drawn: narrows(facets.express), set: { express: !filters.express } },
        ].filter(row => row.on || row.drawn);
        return {
          title,
          summary: rows.filter(row => row.on).map(row => words.answer(key, row.value)).join(" · "),
          body: rows.map(row => (
            <AnswerRow
              key={row.value}
              label={words.answer(key, row.value)}
              count={counts(key, row.value)}
              checked={row.on}
              spent={counts(key, row.value) === 0}
              roomy={roomy}
              onChange={() => onChange(row.set)}
            />
          )),
        };
      }
      default: {
        if (key.startsWith("spec:")) {
          const row = key.slice("spec:".length);
          const spec = facets.specs.find(entry => entry.field.key === row);
          const ticked = filters.specs[row] ?? [];
          const set = (value: string) => onChange({ specs: { ...filters.specs, [row]: toggled(ticked, value) } });
          const silent = spec ? spec.values.every(entry => entry.count === 0) : false;
          const drawn = choices(spec?.values ?? [], ticked, set, spec?.field.look, silent ? t("browse.specNone", { name: title }) : undefined);
          /* A filter of one tick is said by its own name, "Noise cancelling: Yes" being its name twice. */
          return isTick(spec?.field) && ticked.length ? { ...drawn, summary: words.answer(key, "Yes") } : drawn;
        }
        const name = key.slice("option:".length);
        const ticked = filters.options[name] ?? [];
        return choices(
          facets.options.find(option => option.name === name)?.values ?? [],
          ticked,
          value => onChange({ options: { ...filters.options, [name]: toggled(ticked, value) } }),
        );
      }
    }
  };
}

function priceSummary(filters: BrowseFilters, words: FilterWords): string {
  if (filters.minPrice === null && filters.maxPrice === null) return "";
  return words.band({ min: filters.minPrice, max: filters.maxPrice });
}

/**
 * The price: bands cut from the page's own prices, and two boxes for a range
 * of the shopper's own. In dinars throughout, because that is what the boxes
 * take and the shop charges.
 */
function PriceChoice({ facets, filters, counts, words, roomy, onChange }: Pick<FilterProps, "facets" | "filters" | "counts" | "onChange"> & { words: FilterWords; roomy: boolean }) {
  const { t } = useTranslation();
  const dinars = useDinars();
  /* Typed, so held here until it is applied — narrowing on every key would
     fight the shopper as they type the "1" of "150". */
  const [min, setMin] = useState("");
  const [max, setMax] = useState("");
  useEffect(() => {
    setMin(filters.minPrice === null ? "" : String(filters.minPrice));
    setMax(filters.maxPrice === null ? "" : String(filters.maxPrice));
  }, [filters.minPrice, filters.maxPrice]);

  const apply = () => {
    const parse = (raw: string) => {
      const value = Number(raw);
      return raw.trim() === "" || !Number.isFinite(value) || value < 0 ? null : value;
    };
    const low = parse(min);
    const high = parse(max);
    /* A reversed range returns nothing and reads as a bug, so it is swapped rather than obeyed. */
    onChange(low !== null && high !== null && low > high ? { minPrice: high, maxPrice: low } : { minPrice: low, maxPrice: high });
  };
  const field = `w-full min-w-0 rounded-lg border border-[#d5dfeb] bg-white px-2.5 text-[13.5px] text-[#0a285a] outline-none focus:border-[#0a285a] ${roomy ? "h-11" : "h-9"}`;
  const box = (value: string, set: (value: string) => void, name: string) => (
    <input
      inputMode="decimal"
      dir="ltr"
      value={value}
      onChange={event => set(event.target.value)}
      onKeyDown={event => { if (event.key === "Enter") apply(); }}
      aria-label={name}
      placeholder={name}
      className={field}
    />
  );

  return (
    <>
      {facets.priceBands.map(band => {
        const on = filters.minPrice === band.min && filters.maxPrice === band.max;
        const count = counts("price", priceBandValue(band));
        return (
          <AnswerRow
            key={priceBandValue(band)}
            label={words.band(band)}
            count={count}
            checked={on}
            spent={count === 0}
            roomy={roomy}
            onChange={() => onChange(on ? { minPrice: null, maxPrice: null } : { minPrice: band.min, maxPrice: band.max })}
          />
        );
      })}
      {!facets.priceBands.length && facets.priceBounds ? (
        <p className="mb-2 text-[13px] ink-muted">
          {t("browse.priceRange", { min: dinars(facets.priceBounds.min), max: dinars(facets.priceBounds.max) })}
        </p>
      ) : null}
      <div className={`flex items-center gap-2 ${facets.priceBands.length ? "mt-2.5" : ""}`}>
        {box(min, setMin, t("browse.priceMin"))}
        <span aria-hidden className="ink-muted">–</span>
        {box(max, setMax, t("browse.priceMax"))}
        <button
          type="button"
          onClick={apply}
          className={`shrink-0 rounded-lg border border-[#0a285a] bg-white px-3 text-[13px] font-bold text-[#0a285a] hover:bg-[#f0f2f5] ${roomy ? "h-11" : "h-9"}`}
        >
          {t("browse.priceApply")}
        </button>
      </div>
    </>
  );
}

/** The wide screen's column: how many are on, and every group, the first few open. */
export function FilterRail(props: FilterProps & { active: number; onClearAll: () => void }) {
  const { t } = useTranslation();
  const section = useSections(props, false);
  const ordered = panelGroups(props.groups, props.facets);
  const silent = new Set(props.facets.specs.filter(spec => !spec.narrows).map(spec => `spec:${spec.field.key}`));
  return (
    <div className="text-[#0a285a]">
      <div className="flex min-h-12 items-center justify-between gap-2 border-b border-[#e6e9ef]">
        <h2 className="flex items-center gap-2 text-[15px] font-extrabold">
          {t("browse.filters")}
          {props.active ? <span className="grid h-5 min-w-5 place-items-center rounded-full bg-[#0a285a] px-1.5 text-[12px] font-bold text-white">{props.active}</span> : null}
        </h2>
        {props.active ? (
          <button type="button" onClick={props.onClearAll} className="text-[12.5px] font-bold ink-accent underline underline-offset-4">{t("browse.clearAll")}</button>
        ) : null}
      </div>
      {ordered.map((group, index) => {
        const { title, summary, body } = section(group.key);
        const opens = group.active > 0 || (index < OPEN_GROUPS && !silent.has(group.key) && !group.key.startsWith("option:"));
        return <FilterGroup key={group.key} title={title} summary={summary} defaultOpen={opens}>{body}</FilterGroup>;
      })}
    </div>
  );
}

/** One group, for a finger: what a chip opens. */
export function FilterOne({ group, ...props }: FilterProps & { group: FilterGroupKey }) {
  const { body } = useSections(props, true)(group);
  return <div className="py-3 text-[#0a285a]">{body}</div>;
}

/**
 * Every filter on a phone: the groups down the side and the chosen one's
 * answers beside them, so moving from storage to colour is one press and
 * never a scroll past everything between. The side is the WAI-ARIA tablist
 * stood on end: one stop, the up and down arrows moving along it.
 */
export function FilterPanes(props: FilterProps) {
  const { t } = useTranslation();
  const words = useFilterWords(props.facets);
  const ordered = useMemo(() => panelGroups(props.groups, props.facets), [props.groups, props.facets]);
  const [at, setAt] = useState<FilterGroupKey | null>(() => (ordered.find(group => group.active) ?? ordered[0])?.key ?? null);
  const current = ordered.find(group => group.key === at) ?? ordered[0];
  const section = useSections(props, true);
  const side = useRef<HTMLDivElement>(null);
  const answers = useRef<HTMLDivElement>(null);
  const id = useId();
  if (!current) return <p className="flex-1 px-5 py-6 text-[14px] ink-muted">{t("browse.nothingToChoose")}</p>;

  const open = (key: FilterGroupKey) => {
    setAt(key);
    answers.current?.scrollTo({ top: 0 });
  };
  const onKeyDown = (event: KeyboardEvent) => {
    const step = event.key === "ArrowDown" ? 1 : event.key === "ArrowUp" ? -1 : 0;
    const index = ordered.indexOf(current);
    const next = event.key === "Home" ? 0 : event.key === "End" ? ordered.length - 1 : step ? (index + step + ordered.length) % ordered.length : -1;
    if (next < 0) return;
    event.preventDefault();
    open(ordered[next].key);
    side.current?.querySelectorAll<HTMLElement>("[role=tab]")[next]?.focus();
  };
  const { title, body } = section(current.key);
  return (
    <div className="grid min-h-0 flex-1 grid-cols-[minmax(112px,36%)_minmax(0,1fr)]">
      <div
        ref={side}
        role="tablist"
        aria-orientation="vertical"
        aria-label={t("browse.filterGroups")}
        onKeyDown={onKeyDown}
        className="hide-scrollbar overflow-y-auto bg-[#eef1f6]"
      >
        {ordered.map(group => {
          const chosen = group.key === current.key;
          return (
            <button
              key={group.key}
              type="button"
              role="tab"
              id={`${id}-${group.key}-tab`}
              aria-selected={chosen}
              aria-controls={chosen ? `${id}-panel` : undefined}
              tabIndex={chosen ? 0 : -1}
              onClick={() => open(group.key)}
              className={`relative flex min-h-[52px] w-full items-center justify-between gap-1.5 py-2 pe-2.5 ps-4 text-start text-[14px] leading-[18px] text-[#0a285a] focus-visible:-outline-offset-2 ${chosen ? "bg-white font-bold" : "font-medium"}`}
            >
              {chosen ? <span aria-hidden className="absolute inset-y-2.5 start-0 w-1 rounded-e-full bg-[#0a285a]" /> : null}
              <span dir="auto" className="align-parent min-w-0">{words.title(group.key)}</span>
              {group.active ? (
                <span className="grid h-5 min-w-5 shrink-0 place-items-center rounded-full bg-[#0a285a] px-1.5 text-[12px] font-bold text-white">{group.active}</span>
              ) : null}
            </button>
          );
        })}
      </div>
      <div ref={answers} role="tabpanel" id={`${id}-panel`} aria-labelledby={`${id}-${current.key}-tab`} tabIndex={-1} className="overflow-y-auto px-4 py-2 text-[#0a285a]">
        {/* Keyed by the group, so a list's search box and "Show all" start afresh. */}
        <div key={current.key} aria-label={title}>{body}</div>
      </div>
    </div>
  );
}
