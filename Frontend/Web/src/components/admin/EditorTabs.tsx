/**
 * The product editor's sections as tabs across its top — on the owner's word
 * ("put these options at the top not the side … easy for admin to navigate
 * through the product options … easier and organized"). It was a list of
 * fourteen anchors down the side of one long page; it is seven groups now,
 * one shown at a time, in the order a listing is finished: what it is, how
 * it looks, what it costs, how it travels, what it earns, how it is doing,
 * and the store and deleting it.
 *
 * **Every section stays drawn while its tab is hidden** (`hidden`), so
 * something typed in one tab is still there after a look at another; each
 * section keeps its own Save.
 *
 * **The tab is in the address's fragment** (`#pricing`), replaced rather
 * than pushed, so a reload keeps it and Back leaves the page. A fragment that
 * names a section (`#catalogues`, the CI's picture and the review queue's
 * links) opens its tab and brings the section into view.
 *
 * The WAI-ARIA tabs pattern: one stop for the keyboard, the arrows (mirrored
 * on the Arabic page), Home and End move and choose. A tab holding something
 * Publish would be refused for carries a dot, said to a screen reader.
 */
import { useEffect, useRef, useState, type KeyboardEvent } from "react";
import { Eye, FileText, Images, Percent, Settings2, Tag, Truck, type LucideIcon } from "lucide-react";
import { useTranslation } from "@/hooks/useTranslation";
import type { MessageKey } from "@shared/i18n/dictionary";

export type EditorTab = "details" | "media" | "pricing" | "delivery" | "money" | "views" | "manage";

/** The tabs in order, each with the sections (the cards' ids) it holds. */
export const EDITOR_TABS: readonly { id: EditorTab; label: MessageKey; icon: LucideIcon; sections: readonly string[] }[] = [
  { id: "details", label: "admin.sectionDetails", icon: FileText, sections: ["details", "condition"] },
  { id: "media", label: "editor.tabMedia", icon: Images, sections: ["photos", "catalogues"] },
  { id: "pricing", label: "editor.tabPricing", icon: Tag, sections: ["variants", "sizes", "extras"] },
  { id: "delivery", label: "admin.sectionShipping", icon: Truck, sections: ["shipping"] },
  { id: "money", label: "editor.tabMoney", icon: Percent, sections: ["tax", "affiliates", "propose", "commission"] },
  { id: "views", label: "views.cardTitle", icon: Eye, sections: ["views"] },
  { id: "manage", label: "editor.tabManage", icon: Settings2, sections: ["store", "delete"] },
];

/** The tab a fragment names — a tab's own id, or a section in it — or null. Pure, for the tests. */
export function tabOf(fragment: string): EditorTab | null {
  const name = fragment.replace(/^#/, "");
  if (!name) return null;
  return EDITOR_TABS.find(tab => tab.id === name || tab.sections.includes(name))?.id ?? null;
}

/** The portal bar's height and a little air, for a section brought into view under the tabs. */
const ABOVE = 64 + 72;

/**
 * The tab shown, from the address's fragment, and a way to choose another.
 * `ready` is whether the sections are drawn, so a fragment naming one can
 * bring it into view once it exists.
 */
export function useEditorTab(ready: boolean): [EditorTab, (tab: EditorTab) => void] {
  const [tab, setTab] = useState<EditorTab>(() => (typeof window === "undefined" ? null : tabOf(window.location.hash)) ?? "details");
  const arrived = useRef(false);

  const reveal = (section: string) => {
    window.requestAnimationFrame(() => {
      const card = document.getElementById(section);
      if (!card) return;
      window.scrollTo({ top: Math.max(0, card.getBoundingClientRect().top + window.scrollY - ABOVE), behavior: "instant" });
    });
  };

  /* Arriving on a fragment that names a section: its tab, then the section. */
  useEffect(() => {
    if (!ready || arrived.current) return;
    arrived.current = true;
    const name = window.location.hash.replace(/^#/, "");
    if (name && !EDITOR_TABS.some(each => each.id === name) && tabOf(name)) reveal(name);
  }, [ready]);

  /* A link to a section on the page itself (`href="#commission"`). */
  useEffect(() => {
    const follow = () => {
      const found = tabOf(window.location.hash);
      if (!found) return;
      setTab(found);
      const name = window.location.hash.replace(/^#/, "");
      if (!EDITOR_TABS.some(each => each.id === name)) reveal(name);
    };
    window.addEventListener("hashchange", follow);
    return () => window.removeEventListener("hashchange", follow);
  }, []);

  const choose = (next: EditorTab) => {
    setTab(next);
    window.history.replaceState(window.history.state, "", `${window.location.pathname}${window.location.search}#${next}`);
    /* A tab chosen with the page scrolled past the tabs starts the new one
       at its top, under them, rather than half-way down it. */
    window.requestAnimationFrame(() => {
      const panel = document.getElementById(`editor-panel-${next}`);
      if (!panel) return;
      const top = panel.getBoundingClientRect().top + window.scrollY - ABOVE;
      if (window.scrollY > top) window.scrollTo({ top, behavior: "instant" });
    });
  };
  return [tab, choose];
}

export function EditorTabBar({ tabs, current, onChoose, attention }: {
  tabs: readonly (typeof EDITOR_TABS)[number][];
  current: EditorTab;
  onChoose: (tab: EditorTab) => void;
  /** Tabs holding something Publish would be refused for. */
  attention: ReadonlySet<EditorTab>;
}) {
  const { t, isArabic } = useTranslation();
  const list = useRef<HTMLDivElement>(null);

  const onKey = (event: KeyboardEvent<HTMLDivElement>) => {
    const at = tabs.findIndex(tab => tab.id === current);
    const forward = isArabic ? "ArrowLeft" : "ArrowRight";
    const back = isArabic ? "ArrowRight" : "ArrowLeft";
    let next = -1;
    if (event.key === forward) next = (at + 1) % tabs.length;
    else if (event.key === back) next = (at - 1 + tabs.length) % tabs.length;
    else if (event.key === "Home") next = 0;
    else if (event.key === "End") next = tabs.length - 1;
    if (next < 0) return;
    event.preventDefault();
    onChoose(tabs[next].id);
    list.current?.querySelector<HTMLButtonElement>(`#editor-tab-${tabs[next].id}`)?.focus();
  };

  /* The chosen tab kept in view in the row, which scrolls sideways on a phone. */
  useEffect(() => {
    const chosen = list.current?.querySelector<HTMLElement>(`#editor-tab-${current}`);
    const row = list.current;
    if (!chosen || !row) return;
    const box = chosen.getBoundingClientRect();
    const frame = row.getBoundingClientRect();
    if (box.left < frame.left || box.right > frame.right) row.scrollBy({ left: box.left - frame.left - 12, behavior: "instant" });
  }, [current]);

  return (
    <div className="sticky top-16 z-20 -mx-1 mb-5 bg-[#f4f6fb] px-1 pb-2 pt-2">
      <div
        ref={list}
        role="tablist"
        aria-label={t("editor.tabs")}
        onKeyDown={onKey}
        className="hide-scrollbar relative flex gap-1 overflow-x-auto overflow-y-hidden rounded-2xl border border-[#e3e8f0] bg-white p-1.5 shadow-[0_1px_2px_rgba(10,40,90,0.05)]"
      >
        {tabs.map(tab => {
          const chosen = tab.id === current;
          const Icon = tab.icon;
          const flagged = attention.has(tab.id);
          return (
            <button
              key={tab.id}
              id={`editor-tab-${tab.id}`}
              type="button"
              role="tab"
              aria-selected={chosen}
              aria-controls={`editor-panel-${tab.id}`}
              tabIndex={chosen ? 0 : -1}
              onClick={() => onChoose(tab.id)}
              className={`relative flex h-10 shrink-0 items-center gap-2 whitespace-nowrap rounded-xl px-3.5 text-[14px] font-semibold transition-colors ${
                chosen ? "bg-[#0a285a] text-white" : "text-[#536b8c] hover:bg-[#0a285a]/[.06] hover:text-[#0a285a]"
              }`}
            >
              <Icon className="size-4 shrink-0" aria-hidden />
              {t(tab.label)}
              {flagged ? (
                <>
                  <span aria-hidden className={`size-2 shrink-0 rounded-full ${chosen ? "bg-[#ffb54a]" : "bg-[#d97706]"}`} />
                  <span className="sr-only">{` (${t("editor.needsAttention")})`}</span>
                </>
              ) : null}
            </button>
          );
        })}
      </div>
    </div>
  );
}

/** One tab's sections, drawn always and hidden while another tab is shown. */
export function EditorTabPanel({ id, current, children }: { id: EditorTab; current: EditorTab; children: React.ReactNode }) {
  return (
    <div
      role="tabpanel"
      id={`editor-panel-${id}`}
      aria-labelledby={`editor-tab-${id}`}
      hidden={id !== current}
      className="space-y-5 [&>*]:scroll-mt-36"
    >
      {children}
    </div>
  );
}
