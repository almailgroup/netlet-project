/**
 * The portal's frame pieces: the side menu and the drawer it is on a phone.
 * The bar's search is `PortalSearch`.
 *
 * **The menu is always there on a wide screen, and folds to its icons.** A
 * deep navy column at the page's start, one group per kind of work, the page
 * you are on marked by a lighter plate and an orange edge; a press at its foot
 * folds it to a rail of icons (each named, so a screen reader and a pointer's
 * tooltip still say what it opens), remembered on the device. Below `lg` it
 * is a drawer from the same edge, over a dimmed page, a modal there
 * (`useOverlay`): Escape, the dim or a link closes it.
 *
 * **A link says how much waits behind it** (`waiting`, added up from the
 * overview's own list by `menuBadges.ts`): a count at its end, a dot on its
 * icon while the menu is a rail. The count is part of the link's name ("Orders,
 * 7 waiting"), so it is never colour or position alone.
 *
 * **A group folds.** Forty-odd links are more than anybody works with in a
 * day, so a group's heading is a press that puts its links away (the
 * disclosure pattern: `aria-expanded`, the heading the button), kept on the
 * device. A folded group still says what waits inside it, and going to a page
 * inside one opens it, so the page you are on is never out of sight by
 * surprise. The rail has no headings and so nothing to fold.
 */
import { useTranslation } from "@/hooks/useTranslation";
import { useOverlay } from "@/hooks/useOverlay";
import { appPath } from "@/lib/basePath";
import { footerLogoImage } from "@/lib/brandAssets";
import { readStored, writeStored } from "@/lib/browserStore";
import type { MessageKey } from "@shared/i18n/dictionary";
import { ChevronDown, ChevronsLeft, Store, X } from "lucide-react";
import { useEffect, useId, useRef, useState, type ReactNode } from "react";
import { badgeText, parseFolded, serialiseFolded } from "@/components/admin/menuBadges";
import { createPortal } from "react-dom";
import { Link, useLocation } from "wouter";

export type FrameLink = { href: string; label: MessageKey; icon: ReactNode; /** How much waits behind this page. */ waiting?: number };
export type FrameGroup = { label: MessageKey | null; links: FrameLink[] };

const RAIL_KEY = "portal:rail";
const GROUPS_KEY = "portal:menuFolded";

/** Which of the menu's groups are folded away, kept on the device. */
export function useFoldedGroups(): [ReadonlySet<string>, (group: string, folded: boolean) => void] {
  const [folded, setFolded] = useState(() => parseFolded(readStored(GROUPS_KEY)));
  return [folded, (group: string, shut: boolean) => {
    setFolded(before => {
      if (before.has(group) === shut) return before;
      const next = new Set(before);
      if (shut) next.add(group);
      else next.delete(group);
      writeStored(GROUPS_KEY, serialiseFolded(next));
      return next;
    });
  }];
}

/** Whether the wide menu is folded to its icons, kept on the device. */
export function useRail(): [boolean, (folded: boolean) => void] {
  const [folded, setFolded] = useState(() => readStored(RAIL_KEY) === "1");
  return [folded, (next: boolean) => {
    setFolded(next);
    writeStored(RAIL_KEY, next ? "1" : "0");
  }];
}

/** A product's page is still Products; Overview alone must match exactly. */
export function isActiveHref(location: string, href: string): boolean {
  return location === href || (href !== "/admin" && location.startsWith(`${href}/`));
}

/** How much waits, as a small count: navy on the brand's orange (4.65:1). */
function WaitingBadge({ count, className = "" }: { count: number; className?: string }) {
  return (
    <span aria-hidden className={`grid h-5 min-w-5 shrink-0 place-items-center rounded-full bg-[#f2683a] px-1.5 text-[11px] font-bold tabular-nums leading-none text-[#0a1f45] ${className}`}>
      <bdi dir="ltr">{badgeText(count)}</bdi>
    </span>
  );
}

type FoldState = { folded: ReadonlySet<string>; setFolded: (group: string, shut: boolean) => void };

function MenuList({ groups, folded, fold, onNavigate }: { groups: FrameGroup[]; folded: boolean; fold: FoldState; onNavigate?: () => void }) {
  const { t } = useTranslation();
  const [location] = useLocation();
  const listId = useId();
  /* Going to a page inside a folded group opens the group: the page somebody
     is on is never put out of sight by a choice made on another day. */
  const { folded: shutGroups, setFolded: setShut } = fold;
  const here = groups.find(group => group.label && group.links.some(link => isActiveHref(location, link.href)))?.label ?? null;
  useEffect(() => {
    if (here && shutGroups.has(here)) setShut(here, false);
    /* On a move alone: folding the group you are in by hand is allowed. */
  }, [location]);
  return (
    <div className={folded ? "space-y-3" : "space-y-4"}>
      {groups.map((group, index) => {
        const shut = !folded && group.label !== null && shutGroups.has(group.label);
        const inside = group.links.reduce((sum, link) => sum + (link.waiting ?? 0), 0);
        const id = `${listId}-${index}`;
        return (
          <div key={group.label ?? "top"}>
            {group.label ? (
              folded
                ? <div aria-hidden className="mx-auto mb-2 h-px w-8 bg-white/15" />
                : (
                  <button
                    type="button"
                    aria-expanded={!shut}
                    aria-controls={id}
                    onClick={() => setShut(group.label!, !shut)}
                    className="mb-1 flex min-h-9 w-full items-center gap-2 rounded-lg px-3 text-start text-[12px] font-semibold text-white/60 hover:bg-white/[.12] hover:text-white"
                  >
                    <span className="min-w-0 flex-1">{t(group.label)}</span>
                    {/* Folded, the group still says what waits inside it. */}
                    {shut && inside > 0 ? (
                      <>
                        <WaitingBadge count={inside} />
                        <span className="sr-only">{t("shell.waitingCount", { count: inside })}</span>
                      </>
                    ) : null}
                    <ChevronDown aria-hidden className={`size-4 shrink-0 ${shut ? "-rotate-90 rtl:rotate-90" : ""}`} />
                  </button>
                )
            ) : null}
            {/* The group's name for a screen reader too, when the rail hides it. */}
            <ul id={id} hidden={shut} className="space-y-0.5" aria-label={group.label ? t(group.label) : undefined}>
              {group.links.map(link => {
                const active = isActiveHref(location, link.href);
                const label = t(link.label);
                const waiting = link.waiting ?? 0;
                const waitingWords = waiting > 0 ? t("shell.waitingCount", { count: waiting }) : "";
                return (
                  <li key={link.href}>
                    <Link
                      href={link.href}
                      aria-current={active ? "page" : undefined}
                      title={folded ? (waiting > 0 ? `${label} · ${waitingWords}` : label) : undefined}
                      onClick={onNavigate}
                      className={`portal-link relative flex items-center gap-3 rounded-xl text-[14px] font-semibold ${folded ? "mx-auto size-11 justify-center" : "px-3 py-2.5"} ${active ? "bg-white/[.13] text-white" : "text-white/80 hover:bg-white/[.12] hover:text-white"}`}
                    >
                      {active ? <span aria-hidden className="absolute inset-y-2 start-0 w-[3px] rounded-full bg-[#f2683a]" /> : null}
                      <span aria-hidden className="relative shrink-0 [&_svg]:size-[18px]">
                        {link.icon}
                        {/* The rail has no room for a number: a dot says something waits. */}
                        {folded && waiting > 0 ? <span className="absolute -end-1.5 -top-1.5 size-2.5 rounded-full bg-[#f2683a] ring-2 ring-[#0a1f45]" /> : null}
                      </span>
                      <span className={folded ? "sr-only" : "min-w-0 flex-1 leading-5"}>{label}</span>
                      {waiting > 0 ? (
                        <>
                          {folded ? null : <WaitingBadge count={waiting} />}
                          {/* Read with the link's name: "Orders, 7 waiting". */}
                          <span className="sr-only">, {waitingWords}</span>
                        </>
                      ) : null}
                    </Link>
                  </li>
                );
              })}
            </ul>
          </div>
        );
      })}
    </div>
  );
}

function Brand({ folded }: { folded: boolean }) {
  const { t } = useTranslation();
  return (
    <Link href="/admin" aria-label={t("admin.overview")} className={`flex h-16 shrink-0 items-center ${folded ? "justify-center" : "px-5"}`}>
      {folded
        ? <img src={appPath("/brand/icon-192.png")} alt="" loading="eager" decoding="async" className="size-9 rounded-lg" />
        : <img src={footerLogoImage} alt="NetLet" loading="eager" decoding="async" className="h-7 w-auto object-contain" />}
    </Link>
  );
}

/** The wide screen's menu: a column at the page's start, folding to a rail. */
export function Sidebar({ groups, folded, onFold, fold }: { groups: FrameGroup[]; folded: boolean; onFold: (folded: boolean) => void; fold: FoldState }) {
  const { t } = useTranslation();
  return (
    <nav
      aria-label={t("admin.title")}
      className={`portal-sidebar sticky top-0 hidden h-screen shrink-0 flex-col bg-[#0a1f45] lg:flex ${folded ? "w-[76px]" : "w-[256px]"}`}
    >
      <Brand folded={folded} />
      <div className={`hide-scrollbar min-h-0 flex-1 overflow-y-auto pb-4 ${folded ? "px-2.5" : "px-3"}`}>
        <MenuList groups={groups} folded={folded} fold={fold} />
      </div>
      <div className={`border-t border-white/10 p-3 ${folded ? "flex justify-center" : ""}`}>
        <button
          type="button"
          onClick={() => onFold(!folded)}
          aria-expanded={!folded}
          aria-label={folded ? t("shell.expandMenu") : t("shell.collapseMenu")}
          title={folded ? t("shell.expandMenu") : undefined}
          className={`flex h-10 items-center gap-2.5 rounded-xl text-[13px] font-semibold text-white/75 hover:bg-white/[.12] hover:text-white ${folded ? "w-11 justify-center" : "w-full px-3"}`}
        >
          <ChevronsLeft aria-hidden className={`size-[18px] shrink-0 transition-transform rtl:-scale-x-100 ${folded ? "rotate-180" : ""}`} />
          {folded ? null : <span>{t("shell.collapseMenu")}</span>}
        </button>
      </div>
    </nav>
  );
}

/** Below `lg`: the same menu as a drawer from the page's start. */
export function MenuDrawer({ groups, open, onClose, fold }: { groups: FrameGroup[]; open: boolean; onClose: () => void; fold: FoldState }) {
  const { t } = useTranslation();
  useOverlay(open, onClose);
  const close = useRef<HTMLButtonElement>(null);
  useEffect(() => {
    if (open) close.current?.focus();
  }, [open]);
  if (!open) return null;
  return createPortal(
    <div className="fixed inset-0 z-50 lg:hidden">
      <button type="button" aria-label={t("shell.closeMenu")} tabIndex={-1} onClick={onClose} className="sheet-scrim absolute inset-0 bg-[#06142e]/55" />
      <div role="dialog" aria-modal="true" aria-label={t("admin.title")} className="portal-drawer absolute inset-y-0 start-0 flex w-[min(300px,86vw)] flex-col bg-[#0a1f45] shadow-2xl">
        <div className="flex items-center justify-between pe-3">
          <Brand folded={false} />
          <button ref={close} type="button" onClick={onClose} aria-label={t("shell.closeMenu")} className="grid size-11 place-items-center rounded-xl text-white/80 hover:bg-white/[.12] hover:text-white">
            <X className="size-5" aria-hidden />
          </button>
        </div>
        <nav aria-label={t("admin.title")} className="hide-scrollbar min-h-0 flex-1 overflow-y-auto px-3 pb-6">
          <MenuList groups={groups} folded={false} fold={fold} onNavigate={onClose} />
        </nav>
        {/* The bar's way back to the shop, which a phone's bar has no room for. */}
        <div className="border-t border-white/10 p-3 sm:hidden">
          <Link href="/" onClick={onClose} className="flex min-h-11 items-center gap-3 rounded-xl px-3 text-[14px] font-semibold text-white/80 hover:bg-white/[.12] hover:text-white">
            <Store aria-hidden className="size-[18px] shrink-0" />
            <span>{t("admin.backToStore")}</span>
          </Link>
        </div>
      </div>
    </div>,
    document.body,
  );
}

/** Ctrl or ⌘ with K opens the portal's search (`PortalSearch`) from anywhere in the portal. */
export function useJumpShortcut(onOpen: () => void) {
  const open = useRef(onOpen);
  open.current = onOpen;
  useEffect(() => {
    const onKey = (event: KeyboardEvent) => {
      if ((event.metaKey || event.ctrlKey) && !event.altKey && (event.key === "k" || event.key === "K" || event.code === "KeyK")) {
        event.preventDefault();
        open.current();
      }
    };
    window.addEventListener("keydown", onKey);
    return () => window.removeEventListener("keydown", onKey);
  }, []);
}
