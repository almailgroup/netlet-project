/**
 * The portal's search: the bar's box, opened by a press or Ctrl/⌘ K.
 *
 * **It finds the things, not only the pages.** What is typed narrows the menu
 * at once, and once typing pauses every desk this person opens is searched on
 * the server (`portal.search`, `Shared/inventory/portalSearch.ts`): products,
 * orders, stores, people, returns and codes, the first few of each under its
 * name with how many there are, and "See all" opening the desk with the same
 * words in its search. A press opens the thing itself — a product's or a
 * store's page, an order opened on the desk — and every result is a link, so
 * Ctrl, ⌘ or a middle press opens it in a tab.
 *
 * It is the WAI-ARIA combobox: focus stays in the box, the arrows move the
 * highlighted result (named by `aria-activedescendant`), Enter opens it and
 * Escape closes the box. On a phone it is the whole screen; from `sm` a card.
 */
import { Pill } from "@/components/admin/ui";
import type { FrameGroup } from "@/components/admin/frame";
import { StoreAvatar } from "@/components/admin/StoreAvatar";
import { Thumb } from "@/components/product/Thumb";
import { useDateFormat } from "@/hooks/useDateFormat";
import { useOverlay } from "@/hooks/useOverlay";
import { usePausedSearch } from "@/hooks/usePausedSearch";
import { useMoney, useTranslation } from "@/hooks/useTranslation";
import { isolate } from "@/lib/isolate";
import { listText } from "@/lib/listText";
import { trpc } from "@/lib/trpc";
import { highlightParts } from "@shared/commerce/search";
import type { MessageKey } from "@shared/i18n/dictionary";
import type { Actor } from "@shared/inventory/permissions";
import { asksServer, portalSearchTerm, searchableKinds, type PortalHit, type PortalSearchKind } from "@shared/inventory/portalSearch";
import { ArrowUpRight, ChevronLeft, CornerDownLeft, ImageOff, Loader2, Package, Receipt, RotateCcw, Search, Store, Tag, UserRound, X } from "lucide-react";
import { useEffect, useId, useMemo, useRef, useState, type ReactNode } from "react";
import { createPortal } from "react-dom";
import { Link, useLocation } from "wouter";

type Tone = "neutral" | "navy" | "good" | "warning" | "danger";

/* Each kind's own words for its status, and how loud each is. */
const STATUS: Record<PortalSearchKind, Record<string, { key: MessageKey; tone: Tone }>> = {
  product: {
    published: { key: "status.published", tone: "good" },
    pending_review: { key: "status.pending_review", tone: "warning" },
    draft: { key: "status.draft", tone: "neutral" },
    archived: { key: "status.archived", tone: "neutral" },
  },
  order: {
    toDo: { key: "admin.deskToDo", tone: "warning" },
    onTheWay: { key: "admin.deskOnTheWay", tone: "navy" },
    toCollect: { key: "admin.deskToCollect", tone: "warning" },
    done: { key: "admin.deskDone", tone: "good" },
    cancelled: { key: "admin.deskCancelled", tone: "danger" },
  },
  store: {
    approved: { key: "vendorStatus.approved", tone: "good" },
    pending: { key: "vendorStatus.pending", tone: "warning" },
    suspended: { key: "vendorStatus.suspended", tone: "danger" },
  },
  person: {
    admin: { key: "portalSearch.person.admin", tone: "navy" },
    store: { key: "portalSearch.person.store", tone: "neutral" },
    shopper: { key: "portalSearch.person.shopper", tone: "neutral" },
  },
  return: {
    requested: { key: "returns.statusRequested", tone: "warning" },
    review: { key: "returns.statusReview", tone: "warning" },
    approved: { key: "returns.statusApproved", tone: "navy" },
    declined: { key: "returns.statusDeclined", tone: "danger" },
    collected: { key: "returns.statusCollected", tone: "navy" },
    refunded: { key: "returns.statusRefunded", tone: "good" },
    exchanged: { key: "returns.statusExchanged", tone: "good" },
    cancelled: { key: "returns.statusCancelled", tone: "neutral" },
  },
  code: {
    code: { key: "portalSearch.code.code", tone: "neutral" },
    card: { key: "portalSearch.code.card", tone: "navy" },
  },
};

const KIND_ICON: Record<PortalSearchKind, ReactNode> = {
  product: <Package />,
  order: <Receipt />,
  store: <Store />,
  person: <UserRound />,
  return: <RotateCcw />,
  code: <Tag />,
};

/** Folds Arabic's spellings and case so "مخزون" and "Stock" are found however typed. */
function fold(text: string): string {
  return text.toLowerCase().replace(/[أإآ]/g, "ا").replace(/ة/g, "ه").replace(/ى/g, "ي").replace(/[ً-ْـ]/g, "").trim();
}

/** What a page is to the search: its name, its group's, and where it goes. */
type PageOption = { type: "page"; href: string; name: string; group: string | null; icon: ReactNode };
type HitOption = { type: "hit"; hit: PortalHit };
type SeeAllOption = { type: "seeAll"; kind: PortalSearchKind; href: string; total: number };
type Option = PageOption | HitOption | SeeAllOption;

const optionHref = (option: Option) => option.type === "page" ? option.href : option.type === "hit" ? option.hit.path : option.href;

/** The words found, in bold, in the page's direction for the words' own. */
function Marked({ text, term }: { text: string; term: string }) {
  return (
    <bdi>
      {highlightParts(text, term).map((part, index) =>
        part.hit ? <mark key={index} className="bg-transparent font-extrabold text-[#0a285a]">{part.text}</mark> : <span key={index}>{part.text}</span>)}
    </bdi>
  );
}

/** The search's box in the bar: a field that opens it, with the shortcut where there is a keyboard. */
export function PortalSearchButton({ actor, onOpen }: { actor: Actor; onOpen: () => void }) {
  const { t } = useTranslation();
  const placeholder = usePlaceholder(actor);
  const mac = typeof navigator !== "undefined" && /Mac|iPhone|iPad/.test(navigator.platform);
  return (
    <button
      type="button"
      onClick={onOpen}
      aria-keyshortcuts={mac ? "Meta+K" : "Control+K"}
      aria-haspopup="dialog"
      className="flex h-10 min-w-0 items-center gap-2.5 rounded-xl border border-[#dfe5ee] bg-[#f6f8fb] px-3 text-[14px] text-[#536b8c] hover:border-[#c9d3e1] tint-on-hover sm:w-72 xl:w-96"
    >
      <Search className="size-4 shrink-0" aria-hidden />
      <span className="hidden truncate sm:inline">{placeholder}</span>
      <span className="sr-only sm:hidden">{t("portalSearch.label")}</span>
      <kbd aria-hidden className="ms-auto hidden shrink-0 whitespace-nowrap rounded-md border border-[#dfe5ee] bg-white px-1.5 py-0.5 font-sans text-[11px] font-semibold text-[#536b8c] pointer-fine:sm:inline">{mac ? "⌘K" : "Ctrl K"}</kbd>
    </button>
  );
}

/** "Search pages, products, orders…" — only what this person's search finds. */
function usePlaceholder(actor: Actor): string {
  const { t, locale } = useTranslation();
  const things = ["page", ...searchableKinds(actor)].map(kind => t(`portalSearch.thing.${kind}` as MessageKey));
  return t("portalSearch.placeholder", { things: listText(things, locale) });
}

export function PortalSearch({ actor, groups, open, onClose }: { actor: Actor; groups: FrameGroup[]; open: boolean; onClose: () => void }) {
  const { t, isArabic } = useTranslation();
  const [, navigate] = useLocation();
  const money = useMoney();
  const formatDate = useDateFormat();
  const placeholder = usePlaceholder(actor);
  const [typed, setTyped] = useState("");
  const [active, setActive] = useState(0);
  const listId = useId();
  const input = useRef<HTMLInputElement>(null);
  const list = useRef<HTMLDivElement>(null);
  useOverlay(open, onClose);
  useEffect(() => {
    if (!open) return;
    setTyped("");
    setActive(0);
    input.current?.focus();
  }, [open]);

  const term = portalSearchTerm(typed);
  /* Asked once typing pauses; the pages narrow at once, from the menu held here. */
  const asked = usePausedSearch(term);
  const askable = asksServer(asked);
  const found = trpc.portal.search.useQuery(
    { q: asked },
    { enabled: open && askable, placeholderData: previous => previous, staleTime: 30_000, retry: false },
  );
  /* An answer for other words is kept on screen while the new one comes, faded. */
  const stale = found.isPlaceholderData || (askable && asked !== term) || (!askable && asksServer(term));
  const answer = askable ? found.data : undefined;

  const pages = useMemo<PageOption[]>(() => {
    const all = groups.flatMap(group => group.links.map(link => ({
      type: "page" as const, href: link.href, name: t(link.label), group: group.label ? t(group.label) : null, icon: link.icon,
    })));
    const words = fold(term).split(/\s+/).filter(Boolean);
    if (words.length === 0) return all;
    return all.filter(page => words.every(word => fold(`${page.name} ${page.group ?? ""}`).includes(word))).slice(0, 5);
  }, [groups, t, term]);

  /* Every option in the order drawn, so the arrows walk them as the eye does. */
  const sections = term && answer ? answer.sections : [];
  const options: Option[] = useMemo(() => [
    ...pages,
    ...sections.flatMap<Option>(section => [
      ...section.hits.map(hit => ({ type: "hit" as const, hit })),
      ...(section.total > section.hits.length ? [{ type: "seeAll" as const, kind: section.kind, href: section.seeAll, total: section.total }] : []),
    ]),
  ], [pages, sections]);
  useEffect(() => setActive(0), [term, answer]);
  /* The highlighted row is kept in view as the arrows move it. */
  useEffect(() => {
    list.current?.querySelector<HTMLElement>(`[data-index="${active}"]`)?.scrollIntoView({ block: "nearest" });
  }, [active]);

  if (!open) return null;

  const go = (href: string) => {
    onClose();
    navigate(href);
  };
  const searching = askable && (found.isFetching || stale);
  const nothing = term && askable && !stale && found.isSuccess && sections.length === 0 && pages.length === 0;
  const failed = term && askable && found.isError && !found.data;
  const resultCount = pages.length + sections.reduce((sum, section) => sum + section.total, 0);
  let index = -1;
  const optionProps = (option: Option) => {
    index += 1;
    const at = index;
    return {
      id: `${listId}-${at}`,
      role: "option" as const,
      "aria-selected": at === active,
      "data-index": at,
      tabIndex: -1,
      onMouseMove: () => { if (active !== at) setActive(at); },
      onMouseDown: (event: React.MouseEvent) => event.preventDefault(),
      onClick: (event: React.MouseEvent) => {
        /* A press with a modifier is the browser's: a new tab, the dialog kept. */
        if (event.metaKey || event.ctrlKey || event.shiftKey || event.button !== 0) return;
        onClose();
      },
      href: optionHref(option),
      className: `flex items-center gap-3 rounded-xl px-3 py-2.5 outline-none ${at === active ? "bg-[#eef2fb]" : ""}`,
    };
  };

  const statusOf = (hit: PortalHit) => hit.status ? STATUS[hit.kind][hit.status] : undefined;
  const titleOf = (hit: PortalHit) => (isArabic && hit.titleAr) || hit.title;

  return createPortal(
    <div className="fixed inset-0 z-50 flex items-stretch justify-center sm:items-start sm:px-4 sm:pt-[10vh]">
      <button type="button" aria-label={t("common.close")} tabIndex={-1} onClick={onClose} className="sheet-scrim absolute inset-0 hidden bg-[#06142e]/45 sm:block" />
      <div
        role="dialog"
        aria-modal="true"
        aria-label={t("portalSearch.label")}
        className="portal-pop relative flex h-full w-full flex-col overflow-hidden bg-white sm:h-auto sm:max-h-[78vh] sm:max-w-2xl sm:rounded-2xl sm:border sm:border-[#e3e8f0] sm:shadow-[0_24px_60px_-20px_rgba(10,40,90,0.45)]"
      >
        <div className="flex shrink-0 items-center gap-2 border-b border-[#eef1f6] px-2 sm:gap-3 sm:px-4">
          {/* On a phone the box is the screen, so its way out is at its start. */}
          <button type="button" onClick={onClose} aria-label={t("common.close")} className="grid size-11 shrink-0 place-items-center rounded-xl text-[#0a285a] sm:hidden">
            <ChevronLeft className="size-5 rtl:-scale-x-100" aria-hidden />
          </button>
          <span aria-hidden className="hidden shrink-0 text-[#536b8c] sm:block">
            {searching ? <Loader2 className="size-5 animate-spin" /> : <Search className="size-5" />}
          </span>
          <input
            ref={input}
            type="search"
            role="combobox"
            aria-expanded="true"
            aria-controls={listId}
            aria-autocomplete="list"
            aria-activedescendant={options[active] ? `${listId}-${active}` : undefined}
            aria-label={t("portalSearch.label")}
            placeholder={placeholder}
            enterKeyHint="go"
            autoComplete="off"
            spellCheck={false}
            value={typed}
            onChange={event => setTyped(event.target.value)}
            onKeyDown={event => {
              if (event.key === "ArrowDown") {
                event.preventDefault();
                setActive(at => Math.min(options.length - 1, at + 1));
              } else if (event.key === "ArrowUp") {
                event.preventDefault();
                setActive(at => Math.max(0, at - 1));
              } else if (event.key === "Enter" && options[active]) {
                event.preventDefault();
                go(optionHref(options[active]));
              }
            }}
            className="h-14 min-w-0 flex-1 bg-transparent text-[16px] text-[#0a285a] outline-none placeholder:text-[#6b7c93] [&::-webkit-search-cancel-button]:hidden"
          />
          {searching ? <Loader2 aria-hidden className="size-5 shrink-0 animate-spin text-[#536b8c] sm:hidden" /> : null}
          {typed ? (
            <button
              type="button"
              onClick={() => { setTyped(""); input.current?.focus(); }}
              aria-label={t("portalSearch.clear")}
              className="grid size-9 shrink-0 place-items-center rounded-full text-[#536b8c] hover:bg-[#0a285a]/[.06]"
            >
              <X className="size-4" aria-hidden />
            </button>
          ) : null}
          <kbd aria-hidden className="hidden shrink-0 rounded-md border border-[#dfe5ee] bg-white px-1.5 py-0.5 font-sans text-[11px] font-semibold text-[#536b8c] pointer-fine:sm:inline">Esc</kbd>
        </div>

        {/* How much was found, said once the answer is in rather than at every letter. */}
        <p role="status" aria-live="polite" className="sr-only">
          {term && !searching ? (nothing ? t("portalSearch.none", { term: isolate(term) }) : t("portalSearch.results", { count: resultCount })) : ""}
        </p>

        <div ref={list} id={listId} role="listbox" aria-label={t("portalSearch.label")} className={`min-h-0 flex-1 overflow-y-auto overscroll-contain p-2 ${stale && answer ? "[&_[data-hit]]:opacity-60" : ""}`}>
          {!term ? (
            <p className="px-3 pb-1 pt-2 text-[13px] leading-5 ink-muted">{t("portalSearch.hint")}</p>
          ) : null}

          {pages.length ? (
            <div role="group" aria-labelledby={`${listId}-pages`}>
              <p id={`${listId}-pages`} className="px-3 pb-1 pt-3 text-[12px] font-semibold text-[#536b8c]">{t("portalSearch.section.page")}</p>
              {pages.map(page => (
                <Link key={page.href} {...optionProps(page)}>
                  <span aria-hidden className="grid size-9 shrink-0 place-items-center rounded-lg bg-[#f1f4f9] text-[#0a285a] [&_svg]:size-4">{page.icon}</span>
                  <span className="min-w-0 flex-1">
                    <span className="block truncate text-[14px] font-semibold text-[#0a285a]">{page.name}</span>
                    {page.group ? <span className="block truncate text-[12px] ink-muted">{page.group}</span> : null}
                  </span>
                  <CornerDownLeft aria-hidden className="size-4 shrink-0 text-[#536b8c] opacity-0 [[aria-selected=true]_&]:opacity-100 rtl:-scale-x-100" />
                </Link>
              ))}
            </div>
          ) : null}

          {sections.map(section => (
            <div key={section.kind} role="group" aria-labelledby={`${listId}-${section.kind}`} className="mt-1">
              <p id={`${listId}-${section.kind}`} className="flex items-center gap-2 px-3 pb-1 pt-3 text-[12px] font-semibold text-[#536b8c]">
                <span>{t(`portalSearch.section.${section.kind}` as MessageKey)}</span>
                <span className="rounded-full bg-[#eef1f5] px-1.5 py-px text-[11px] tabular-nums">{section.total}</span>
              </p>
              {section.hits.map(hit => {
                const status = statusOf(hit);
                const title = titleOf(hit);
                return (
                  <Link key={`${hit.kind}-${hit.status}-${hit.id}`} data-hit {...optionProps({ type: "hit", hit })}>
                    <HitPicture hit={hit} />
                    <span className="min-w-0 flex-1">
                      <span className="block truncate text-[14px] font-semibold text-[#0a285a]" dir="auto"><Marked text={title} term={term} /></span>
                      <span className="flex min-w-0 items-center gap-1.5 text-[12px] ink-muted">
                        {hit.detail ? <span className="min-w-0 truncate" dir="auto"><Marked text={hit.detail} term={term} /></span> : null}
                        {hit.detail && hit.date ? <span aria-hidden>·</span> : null}
                        {hit.date ? <span className="shrink-0">{formatDate(hit.date)}</span> : null}
                      </span>
                    </span>
                    <span className="flex shrink-0 flex-col items-end gap-1">
                      {status ? <Pill tone={status.tone}>{t(status.key)}</Pill> : null}
                      {hit.amount ? <span className={`text-[12px] font-semibold tabular-nums ${hit.struck ? "text-[#536b8c] line-through" : "text-[#0a285a]"}`}>{money(hit.amount)}</span> : null}
                    </span>
                  </Link>
                );
              })}
              {section.total > section.hits.length ? (
                <Link {...optionProps({ type: "seeAll", kind: section.kind, href: section.seeAll, total: section.total })}>
                  <span aria-hidden className="grid size-9 shrink-0 place-items-center text-[#536b8c]"><ArrowUpRight className="size-4 rtl:-scale-x-100" /></span>
                  <span className="min-w-0 flex-1 truncate text-[13px] font-semibold text-[#0a285a]">
                    {t("portalSearch.seeAll", { count: section.total, things: t(`portalSearch.thing.${section.kind}` as MessageKey) })}
                  </span>
                </Link>
              ) : null}
            </div>
          ))}

          {term && searching && !answer ? (
            <div aria-hidden className="mt-2 space-y-1 px-1">
              {[0, 1, 2].map(row => (
                <div key={row} className="flex items-center gap-3 rounded-xl px-2 py-2.5">
                  <span className="portal-shimmer size-10 shrink-0 rounded-lg" />
                  <span className="flex-1 space-y-1.5">
                    <span className="portal-shimmer block h-3 w-2/3 rounded" />
                    <span className="portal-shimmer block h-2.5 w-1/3 rounded" />
                  </span>
                </div>
              ))}
            </div>
          ) : null}

          {term && !askable && !asksServer(term) && pages.length === 0 ? (
            <p className="px-3 py-6 text-center text-[14px] ink-muted">{t("portalSearch.tooShort")}</p>
          ) : null}

          {nothing ? (
            <div className="px-4 py-8 text-center">
              <p className="text-[15px] font-semibold text-[#0a285a]">{t("portalSearch.none", { term: isolate(term) })}</p>
              <p className="mx-auto mt-1 max-w-sm text-[13px] leading-5 ink-muted">{t("portalSearch.noneHint")}</p>
            </div>
          ) : null}

          {failed ? (
            <div className="px-4 py-6 text-center">
              <p className="text-[14px] text-[#8c2f22]">{t("portalSearch.failed")}</p>
              <button type="button" onClick={() => void found.refetch()} className="mt-2 rounded-full border border-[#dfe5ee] px-4 py-1.5 text-[13px] font-semibold text-[#0a285a] hover:bg-[#f0f2f5]">
                {t("admin.retry")}
              </button>
            </div>
          ) : null}
        </div>

        <div aria-hidden className="hidden shrink-0 items-center gap-4 border-t border-[#eef1f6] px-4 py-2.5 text-[12px] text-[#536b8c] pointer-fine:sm:flex">
          <span className="flex items-center gap-1.5"><Key>↑</Key><Key>↓</Key>{t("portalSearch.keysMove")}</span>
          <span className="flex items-center gap-1.5"><Key>↵</Key>{t("portalSearch.keysOpen")}</span>
          <span className="flex items-center gap-1.5"><Key>Esc</Key>{t("portalSearch.keysClose")}</span>
        </div>
      </div>
    </div>,
    document.body,
  );
}

function Key({ children }: { children: ReactNode }) {
  return <kbd className="rounded border border-[#dfe5ee] bg-white px-1 py-px font-sans text-[11px] font-semibold">{children}</kbd>;
}

/** A product's photo, a store's logo, else the kind's own mark. */
function HitPicture({ hit }: { hit: PortalHit }) {
  if (hit.kind === "store") return <StoreAvatar name={hit.title} logoUrl={hit.photoUrl} />;
  if (hit.kind === "product") {
    return (
      <span className="size-11 shrink-0 overflow-hidden rounded-xl border border-[#e1e7ef] bg-white">
        <Thumb src={hit.photoUrl ?? undefined} alt="" className="size-full object-contain" icon={<ImageOff className="size-4 text-[#536b8c]" />} />
      </span>
    );
  }
  return <span aria-hidden className="grid size-11 shrink-0 place-items-center rounded-xl bg-[#f1f4f9] text-[#0a285a] [&_svg]:size-[18px]">{KIND_ICON[hit.kind]}</span>;
}
