/**
 * The Categories button at the start of a wide screen's department row, and
 * the menu it opens (`CategoryMenuPanel`) — on the owner's word ("add a
 * category option that lets the user choose what category they want").
 *
 * **It took the place of the "All departments" link**, which leads the menu
 * now: the row's links are the departments with something on sale, by name;
 * the button is the whole shop, every department and its subcategories.
 *
 * **It opens for a press, the keyboard's Down arrow, or a pointer resting on
 * it** (`OPEN_MS`). Opened by the pointer it closes once the pointer has left
 * it and the menu (`LEAVE_MS`, time to cross the gap between them); opened by
 * a press it stays until Escape (focus back on the button), a press elsewhere,
 * focus leaving it, or a link followed — and a press on a button the pointer
 * has already opened keeps it open rather than closing it under the pointer.
 * It is the disclosure pattern — `aria-expanded` on the button, the menu
 * right after it in the page — not a modal: the page around it stays usable.
 *
 * **Its code waits for intent**: the menu is fetched once the pointer rests
 * on the button or the keyboard reaches it (`lazyPage`), with the counts and
 * pictures it draws, so the header's first download carries the button alone.
 */
import { Suspense, useEffect, useId, useRef, useState } from "react";
import { ChevronDown } from "lucide-react";
import { useLocation, useSearch } from "wouter";
import { DepartmentIcon } from "@/components/browse/DepartmentIcon";
import { useTranslation } from "@/hooks/useTranslation";
import { lazyPage } from "@/lib/lazyPage";
import { trpc } from "@/lib/trpc";
import { ALL_DEPARTMENTS } from "@shared/commerce/departments";

const CategoryMenuPanel = lazyPage(() => import("@/components/layout/CategoryMenuPanel"));

/** How long the pointer rests on the button before the menu opens by itself. */
export const OPEN_MS = 140;
/** How long the menu waits for a pointer crossing from the button to it, or back. */
export const LEAVE_MS = 260;

const FRESH = { staleTime: 5 * 60 * 1000 } as const;

export function CategoryMenu({ current }: {
  /** The department the page is in, by its query, or null — the menu marks it. */
  current: string | null;
}) {
  const { t } = useTranslation();
  const [open, setOpen] = useState(false);
  /* Opened by a resting pointer, which leaving puts away; a press keeps it. */
  const [byPointer, setByPointer] = useState(false);
  /* Asked by the keyboard's Down arrow to take focus into the menu, counted
     so that asking again while it is open — opened by the pointer — moves
     focus too; nothing while it is closed. */
  const [focusAsk, setFocusAsk] = useState(0);
  const menuId = useId();
  const wrap = useRef<HTMLDivElement>(null);
  const button = useRef<HTMLButtonElement>(null);
  const opening = useRef<number | null>(null);
  const leaving = useRef<number | null>(null);
  const utils = trpc.useUtils();

  const clearTimers = () => {
    if (opening.current) window.clearTimeout(opening.current);
    if (leaving.current) window.clearTimeout(leaving.current);
    opening.current = null;
    leaving.current = null;
  };
  useEffect(() => clearTimers, []);

  /* The menu's code, and what it draws, as soon as somebody looks like opening it. */
  const warm = () => {
    void CategoryMenuPanel.preload().catch(() => undefined);
    void utils.commerce.departmentCounts.prefetch(undefined, FRESH);
    void utils.commerce.subcategoryCounts.prefetch(undefined, FRESH);
    void utils.subcategoryPictures.list.prefetch(undefined, FRESH);
  };
  const show = (pointer: boolean) => {
    clearTimers();
    setByPointer(pointer);
    setOpen(true);
  };
  const close = () => {
    clearTimers();
    setFocusAsk(0);
    setOpen(false);
  };

  /* A move to another page puts it away, a link in the menu included. */
  const [location] = useLocation();
  const query = useSearch();
  useEffect(() => { close(); }, [location, query]);

  /* Escape puts it away and hands focus back; a press elsewhere puts it away. */
  useEffect(() => {
    if (!open) return;
    const key = (event: KeyboardEvent) => {
      if (event.key !== "Escape" || event.defaultPrevented) return;
      if (document.querySelector("[aria-modal=true]")) return;
      close();
      button.current?.focus();
    };
    const outside = (event: PointerEvent) => {
      if (!wrap.current?.contains(event.target as Node)) close();
    };
    document.addEventListener("keydown", key);
    document.addEventListener("pointerdown", outside);
    return () => {
      document.removeEventListener("keydown", key);
      document.removeEventListener("pointerdown", outside);
    };
  }, [open]);

  return (
    <div
      ref={wrap}
      className="relative shrink-0"
      onPointerEnter={event => {
        if (event.pointerType !== "mouse") return;
        warm();
        if (leaving.current) { window.clearTimeout(leaving.current); leaving.current = null; }
        if (!open && !opening.current) opening.current = window.setTimeout(() => { opening.current = null; show(true); }, OPEN_MS);
      }}
      onPointerLeave={event => {
        if (event.pointerType !== "mouse") return;
        if (opening.current) { window.clearTimeout(opening.current); opening.current = null; }
        if (open && byPointer) leaving.current = window.setTimeout(close, LEAVE_MS);
      }}
      onBlur={event => {
        /* Focus moving somewhere outside it, by Tab or a press on another
           control. A press on nothing in particular leaves no target, and the
           press-elsewhere rule answers that one. */
        const next = event.relatedTarget as Node | null;
        if (next && !wrap.current?.contains(next)) close();
      }}
    >
      <button
        ref={button}
        type="button"
        aria-expanded={open}
        aria-controls={open ? menuId : undefined}
        onFocus={warm}
        onClick={() => {
          if (!open) show(false);
          else if (byPointer) setByPointer(false);
          else close();
        }}
        onKeyDown={event => {
          if (event.key !== "ArrowDown") return;
          event.preventDefault();
          warm();
          show(false);
          setFocusAsk(asked => asked + 1);
        }}
        className={`flex h-9 shrink-0 items-center gap-2 rounded-full pe-2.5 ps-3 text-[14px] font-bold transition-colors ${
          open ? "glass glass-navy" : "tint-on-hover bg-[#eef1f6] text-[#0a285a]"
        }`}
      >
        <DepartmentIcon query={ALL_DEPARTMENTS.query} className="size-4 shrink-0" strokeWidth={2.1} />
        {t("nav.categories")}
        <ChevronDown aria-hidden className={`size-4 shrink-0 transition-transform duration-200 ${open ? "rotate-180" : ""}`} strokeWidth={2.25} />
      </button>
      {open ? (
        <Suspense fallback={null}>
          <CategoryMenuPanel id={menuId} current={current} focusAsk={focusAsk} onChosen={close} />
        </Suspense>
      ) : null}
    </div>
  );
}
