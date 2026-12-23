/**
 * The pieces a filter panel is made of: a group that folds, and its answers
 * as a list, a grid of sizes or a grid of colours.
 *
 * Every answer is a real checkbox under the drawing, so the keyboard, a
 * screen reader and a form's own rules work whatever it looks like. **The
 * number beside one is what ticking it would leave** (`facetCounts`), so an
 * answer that would leave nothing is drawn faint and cannot be ticked — it is
 * still there, because "512 GB: none today" is an answer to somebody looking
 * for one. One already ticked can always be unticked.
 */
import { Check, ChevronDown, Search } from "lucide-react";
import { useId, useMemo, useState, type ReactNode } from "react";
import { useTranslation } from "@/hooks/useTranslation";
import { answersShown } from "@shared/commerce/browse";
import { foldText } from "@shared/commerce/search";
import type { Answer } from "./filterWords";

/** Longer than this and a list has a box to find an answer by typing. */
const SEARCH_FROM = 9;

/**
 * One group in the wide screen's rail.
 *
 * The heading is a real button controlling a real region. Folded, it says
 * what is ticked inside, so a rail of a dozen folded groups still reads as
 * what the page is narrowed to.
 */
export function FilterGroup({ title, summary, defaultOpen = true, children }: {
  title: string;
  /** What is ticked in it, in words, or "". */
  summary: string;
  defaultOpen?: boolean;
  children: ReactNode;
}) {
  const [open, setOpen] = useState(defaultOpen);
  const panelId = useId();

  return (
    <div className="border-b border-[#e6e9ef] last:border-b-0">
      <button
        type="button"
        onClick={() => setOpen(current => !current)}
        aria-expanded={open}
        aria-controls={panelId}
        className="flex min-h-12 w-full items-center justify-between gap-2 py-2.5 text-start"
      >
        <span className="min-w-0">
          <span dir="auto" className="block text-[14px] font-bold leading-5 text-[#0a285a]">{title}</span>
          {!open && summary ? <span dir="auto" className="block truncate text-[12px] leading-4 ink-accent">{summary}</span> : null}
        </span>
        <ChevronDown className={`size-4 shrink-0 ink-muted transition-transform duration-200 ${open ? "rotate-180" : ""}`} aria-hidden />
      </button>
      {/* `hidden` rather than unmounting, so a group keeps its scroll position
          and any typed value when it is folded and opened again. */}
      <div id={panelId} hidden={!open} className="pb-4">
        {children}
      </div>
    </div>
  );
}

type RowProps = {
  label: ReactNode;
  count?: number;
  checked: boolean;
  /** Nothing would be left: drawn faint, and not to be ticked unless it already is. */
  spent?: boolean;
  /** A finger's row rather than a pointer's. */
  roomy?: boolean;
  onChange: () => void;
};

/** One answer in a list: its box, its words and how many it leaves. */
export function AnswerRow({ label, count, checked, spent = false, roomy = false, onChange }: RowProps) {
  const off = spent && !checked;
  return (
    <label className={`relative -mx-2 flex items-center gap-2.5 rounded-lg px-2 ${roomy ? "min-h-12 text-[15px]" : "min-h-9 text-[13.5px]"} ${off ? "cursor-default text-[#7a8699] hover:bg-transparent" : "cursor-pointer text-[#2b3a55]"} ${checked ? "font-semibold text-[#0a285a]" : ""}`}>
      <input type="checkbox" checked={checked} disabled={off} onChange={onChange} className="peer sr-only" />
      <span
        aria-hidden
        className={`grid shrink-0 place-items-center rounded-[5px] border-[1.5px] ${roomy ? "size-[21px]" : "size-[18px]"} ${checked ? "border-[#0a285a] bg-[#0a285a] text-white" : `text-transparent ${off ? "border-[#d9e0e9] bg-[#f4f6f9]" : "border-[#a9b6c8] bg-white"}`} peer-focus-visible:outline-2 peer-focus-visible:outline-offset-2 peer-focus-visible:outline-[#f2683a]`}
      >
        <Check className={roomy ? "size-3.5" : "size-3"} strokeWidth={3.5} />
      </span>
      <span dir="auto" className="align-parent min-w-0 flex-1 py-1.5 leading-5">{label}</span>
      {count === undefined ? null : <span className={`shrink-0 text-[12px] tabular-nums ${off ? "" : "ink-muted"}`}>{count}</span>}
    </label>
  );
}

/** One size in a grid: "128 GB", "XL", "42". */
function AnswerTile({ answer, checked, roomy, onChange }: { answer: Answer; checked: boolean; roomy: boolean; onChange: () => void }) {
  const off = answer.count === 0 && !checked;
  return (
    <label className={`relative flex flex-col items-center justify-center rounded-lg border px-1 text-center transition-colors ${roomy ? "min-h-14" : "min-h-12"} ${checked ? "cursor-pointer border-[#0a285a] bg-[#eef2f8] text-[#0a285a] shadow-[inset_0_0_0_1px_#0a285a]" : off ? "cursor-default border-dashed border-[#dfe5ed] text-[#7a8699] hover:bg-transparent" : "cursor-pointer border-[#cfd9e6] bg-white text-[#0a285a] hover:bg-[#f0f2f5]"} has-[:focus-visible]:outline-2 has-[:focus-visible]:outline-offset-2 has-[:focus-visible]:outline-[#f2683a]`}>
      <input type="checkbox" checked={checked} disabled={off} onChange={onChange} className="sr-only" />
      <span dir="auto" className={`leading-5 ${roomy && answer.label.length < 8 ? "text-[14px]" : "text-[13px]"} ${checked ? "font-bold" : off ? "" : "font-semibold"}`}>{answer.label}</span>
      <span className={`text-[12px] leading-4 tabular-nums ${off ? "" : "ink-muted"}`}>{answer.count}</span>
    </label>
  );
}

/** A colour's dot: its own hex, a chequer for clear, every colour for a mix. */
export function Swatch({ swatch, className }: { swatch: string; className: string }) {
  const background = swatch === "clear"
    ? "repeating-conic-gradient(#d5dbe4 0% 25%, #ffffff 0% 50%) 50% / 10px 10px"
    : swatch === "multi"
      ? "conic-gradient(#d6201f, #f2a93b, #f4dc3f, #3f9b52, #2f6fd0, #7a3fb0, #d6201f)"
      : swatch;
  return <span aria-hidden className={`block rounded-full border border-[#0a285a]/20 ${className}`} style={{ background }} />;
}

/** One colour: its dot with its name under it, a ring and a tick once chosen. */
function AnswerSwatch({ answer, checked, roomy, onChange }: { answer: Answer; checked: boolean; roomy: boolean; onChange: () => void }) {
  const off = answer.count === 0 && !checked;
  return (
    <label className={`relative flex flex-col items-center gap-1 rounded-lg px-0.5 py-1.5 text-center ${off ? "cursor-default text-[#7a8699] hover:bg-transparent" : "cursor-pointer text-[#2b3a55]"} has-[:focus-visible]:outline-2 has-[:focus-visible]:outline-[#f2683a]`}>
      <input type="checkbox" checked={checked} disabled={off} onChange={onChange} className="sr-only" />
      <span className={`relative grid place-items-center rounded-full p-[3px] ${checked ? "shadow-[0_0_0_2px_#0a285a]" : ""} ${off ? "opacity-35" : ""}`}>
        <Swatch swatch={answer.swatch ?? "#d5dbe4"} className={roomy ? "size-9" : "size-7"} />
        {checked ? (
          <span aria-hidden className="absolute -end-1 -top-1 grid size-4 place-items-center rounded-full bg-[#0a285a] text-white ring-2 ring-white">
            <Check className="size-2.5" strokeWidth={4} />
          </span>
        ) : null}
      </span>
      <span dir="auto" className={`text-[12px] leading-4 ${checked ? "font-bold text-[#0a285a]" : ""}`}>{answer.label}</span>
      {off ? null : <span className="text-[12px] leading-3 tabular-nums ink-muted">{answer.count}</span>}
    </label>
  );
}

/**
 * A group's answers, laid out as they are best compared.
 *
 * In the rail a long list opens on its first few and "Show all" gives the
 * rest; a phone's sheet is about one group, so it lists them all. A list long
 * enough to hunt through has a box that narrows it as it is typed into.
 */
export function Answers({ title, answers, ticked, look, limit, roomy = false, empty, onToggle }: {
  title: string;
  answers: Answer[];
  ticked: readonly string[];
  look: "list" | "tiles" | "swatches";
  /** How many the list opens on; absent, all of them. */
  limit?: number;
  roomy?: boolean;
  empty: string;
  onToggle: (value: string) => void;
}) {
  const { t } = useTranslation();
  const [typed, setTyped] = useState("");
  const [expanded, setExpanded] = useState(false);
  const term = foldText(typed).trim();
  const matching = useMemo(() => (term ? answers.filter(answer => foldText(answer.label).includes(term)) : answers), [answers, term]);
  const opening = limit === undefined || expanded || term
    ? matching
    : (() => {
        const shown = new Set(answersShown(answers.map(answer => ({ value: answer.value, count: answer.here ? 1 : 0 })), ticked, limit).map(entry => entry.value));
        return answers.filter(answer => shown.has(answer.value));
      })();
  if (!answers.length) return <p className="py-1 text-[13px] leading-5 ink-muted">{empty}</p>;

  const wide = answers.some(answer => answer.label.length > 7);
  return (
    <>
      {look === "list" && answers.length >= SEARCH_FROM ? (
        <div className="relative mb-1.5">
          <Search className="pointer-events-none absolute inset-y-0 start-3 my-auto size-4 ink-muted" aria-hidden />
          <input
            type="search"
            value={typed}
            onChange={event => setTyped(event.target.value)}
            aria-label={t("browse.findIn", { name: title })}
            placeholder={t("browse.findPlaceholder")}
            autoComplete="off"
            className={`w-full rounded-lg border border-[#d5dfeb] bg-white pe-2 ps-9 text-[13.5px] text-[#0a285a] outline-none focus:border-[#0a285a] ${roomy ? "h-11" : "h-9"}`}
          />
        </div>
      ) : null}
      {look === "tiles" ? (
        <div className={`grid gap-2 ${wide ? "grid-cols-[repeat(auto-fill,minmax(82px,1fr))]" : "grid-cols-[repeat(auto-fill,minmax(66px,1fr))]"}`}>
          {opening.map(answer => <AnswerTile key={answer.value} answer={answer} checked={ticked.includes(answer.value)} roomy={roomy} onChange={() => onToggle(answer.value)} />)}
        </div>
      ) : look === "swatches" ? (
        <div className="grid grid-cols-[repeat(auto-fill,minmax(64px,1fr))] gap-x-1 gap-y-1">
          {opening.map(answer => <AnswerSwatch key={answer.value} answer={answer} checked={ticked.includes(answer.value)} roomy={roomy} onChange={() => onToggle(answer.value)} />)}
        </div>
      ) : (
        opening.map(answer => (
          <AnswerRow
            key={answer.value}
            label={answer.label}
            count={answer.count}
            checked={ticked.includes(answer.value)}
            spent={answer.count === 0}
            roomy={roomy}
            onChange={() => onToggle(answer.value)}
          />
        ))
      )}
      {term && !matching.length ? <p role="status" className="py-2 text-[13px] ink-muted">{t("browse.findNone")}</p> : null}
      {limit !== undefined && !term && opening.length < answers.length || expanded ? (
        <button
          type="button"
          onClick={() => setExpanded(current => !current)}
          aria-expanded={expanded}
          className="mt-2 text-[12.5px] font-bold text-[#0a285a] underline underline-offset-4"
        >
          {expanded ? t("browse.showFewer") : t("browse.showAll", { count: answers.length })}
        </button>
      ) : null}
    </>
  );
}
