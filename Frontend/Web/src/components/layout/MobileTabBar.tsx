/**
 * The bottom bar on a phone.
 *
 * It existed only on the home page, so a shopper who tapped into a category or
 * a product lost every way of moving around except one "continue shopping"
 * pill. On a phone that bar *is* the navigation; it belongs on every shopping
 * page, which is what it is now.
 *
 * **Five tabs in a floating pill — Home, Categories, Deals, Profile, Cart —
 * bold icons and no words, on the owner's word**, in the order of the picture
 * they sent of a shop's bar (`content/tabIcons.ts` says how the icons came to
 * be). The current tab sits in a pale grey pill with its icon filled in navy,
 * the rest are near-black outlines — but Deals, a red bag drawn a little
 * larger, which keeps its red either way; each tab's word is its name to a screen
 * reader. Saved left the bar with an earlier picture; it is the Saved tile on
 * the account page, one press under Profile. Categories opens `/categories`,
 * the departments as a page, and Deals the shop's on-offer products
 * (`/category/all?offer=1`, the department page's own view of them).
 *
 * **Its background is the header's liquid glass** (`.glass-bar-surface` with
 * `.glass-bar-round`, in `index.css`): the page blurs under it as it scrolls
 * past, while the tabs on it stay solid. The words are dark rather than the
 * muted ink they once were, because the tint keeps dark ink at 4.5:1 over the
 * darkest thing that passes under it, and the current tab's pill is solid for
 * the same reason.
 *
 * **It floats above the home indicator rather than growing over it**: the
 * bar's foot is `max(0.75rem, safe area)`, so on an iPhone it is the same
 * pill, lifted, instead of a pill with a thick bottom edge.
 *
 * **The grey pill is one element that slides to the tab chosen**, on the
 * owner's word (`.tab-pill` in `index.css`). It moves on the press, not when
 * the page arrives — a page whose code is still coming keeps the old one up
 * for as long as `MAX_WAIT_MS`, and a highlight that waited with it would read
 * as a press that had not taken — and settles wherever the address lands.
 * Categories holds it on the department pages too, since that is where the tab
 * leads. On a page no tab names (a product, a search) it
 * fades where it is, and it fades in rather than slides when one is reached
 * again, since a slide from a tab nobody was on describes no move. The word
 * and icon follow the pill; `aria-current` follows the address.
 *
 * **It slides out of the way on a scroll down and back on a scroll up**, on
 * the owner's word — once the shopper has gone down a little, never on the
 * first pixel (`tabBarScroll.ts` is the rule, `.tab-bar` in `index.css` the
 * motion). It is an attribute on `<html>`, written by the listener directly,
 * so a scroll never re-renders the bar; what floats over it follows it down.
 */
import { inRefurbished } from "@/lib/refurbished";
import { CountBadge } from "@/components/ui/CountBadge";
import { useCart } from "@/contexts/CartContext";
import { useAccountSignals } from "@/hooks/useAccountSignals";
import { useTranslation } from "@/hooks/useTranslation";
import { TAB_ICONS, TAB_ICON_SIZE, TAB_ICON_STROKE, type TabIconName } from "@/content/tabIcons";
import { useEffect, useId, useRef, useState, type ReactNode, type CSSProperties } from "react";
import { MAX_WAIT_MS } from "@/lib/readyNavigation";
import { nextTabBar, SHOWN, type TabBarScroll } from "@/lib/tabBarScroll";
import { Link, useLocation, useSearch } from "wouter";

/**
 * One of the bar's icons, filled while it is the current tab — the one
 * drawing the app draws too (`content/tabIcons.ts`). Most take the tab's ink;
 * Deals keeps its own red, and is drawn a little larger, on the owner's word.
 */
function TabIcon({ name, filled }: { name: TabIconName; filled: boolean }) {
  const drawing = TAB_ICONS[name];
  const paths = drawing[filled ? "filled" : "outline"];
  const size = drawing.size ?? TAB_ICON_SIZE;
  const stroke = drawing.stroke ?? TAB_ICON_STROKE;
  const maskId = useId();
  const inkOf = (path: (typeof paths)[number]) =>
    drawing.color ? (path.deep ? drawing.color.deep : drawing.color.ink) : "currentColor";
  const drawn = (path: (typeof paths)[number], index: number, ink: string) => (
    <path
      key={index}
      d={path.d}
      fill={path.mode === "stroke" ? "none" : ink}
      stroke={path.mode === "fill" ? "none" : ink}
      strokeWidth={stroke}
    />
  );
  /* A knockout is cut out of what is drawn by a mask, so the bar shows
     through it (the percent on the chosen Deals bag). */
  const cut = paths.filter(path => path.knockout);
  return (
    <svg
      viewBox="0 0 24 24"
      aria-hidden
      width={size}
      height={size}
      className="block"
      strokeLinejoin="round"
      strokeLinecap="round"
    >
      {cut.length ? (
        <mask id={maskId} maskUnits="userSpaceOnUse" x="0" y="0" width="24" height="24">
          <rect width="24" height="24" fill="white" />
          {cut.map((path, index) => drawn(path, index, "black"))}
        </mask>
      ) : null}
      <g mask={cut.length ? `url(#${maskId})` : undefined}>
        {paths.filter(path => !path.knockout).map((path, index) => drawn(path, index, inkOf(path)))}
      </g>
    </svg>
  );
}

/**
 * Watches the page's scroll and says on `<html>` whether the bar is out of the
 * way (`data-tab-bar="away"`). Started again on every page, so each new page
 * opens with the bar showing and counts its own scroll from where it opened.
 */
function useTuckOnScroll(location: string) {
  useEffect(() => {
    const root = document.documentElement;
    let state: TabBarScroll = { ...SHOWN, y: window.scrollY };
    const onScroll = () => {
      const next = nextTabBar(state, window.scrollY, { viewport: window.innerHeight, height: root.scrollHeight });
      if (next.away !== state.away) {
        if (next.away) root.setAttribute("data-tab-bar", "away");
        else root.removeAttribute("data-tab-bar");
      }
      state = next;
    };
    window.addEventListener("scroll", onScroll, { passive: true });
    return () => {
      window.removeEventListener("scroll", onScroll);
      root.removeAttribute("data-tab-bar");
    };
  }, [location]);
}

type Tab = {
  key: string;
  label: string;
  icon: (active: boolean) => ReactNode;
  active: boolean;
  badge?: number;
  href: string;
};

export function MobileTabBar() {
  const { t } = useTranslation();
  const [location] = useLocation();
  const search = useSearch();
  /* The deals are the whole shop narrowed to what is on offer — Deals' page,
     not Categories', though the address is a department page's. */
  const onDeals = location === "/category/all" && new URLSearchParams(search).get("offer") === "1";
  const { itemCount } = useCart();
  /* The tab pressed whose page has not arrived yet. */
  const [pressed, setPressed] = useState<string | null>(null);
  /* The same counts the header's account menu reads, so the two agree. */
  const signals = useAccountSignals();
  useTuckOnScroll(location);

  /* The address has moved: the page decides from here. A move that never
     happens (Back while it waited) gives the pill back after the wait. */
  useEffect(() => setPressed(null), [location]);
  useEffect(() => {
    if (!pressed) return;
    const timer = window.setTimeout(() => setPressed(null), MAX_WAIT_MS + 500);
    return () => window.clearTimeout(timer);
  }, [pressed]);

  const tabs: Tab[] = [
    {
      key: "home",
      label: t("nav.home"),
      icon: active => <TabIcon name="home" filled={active} />,
      active: location === "/",
      href: "/",
    },
    {
      key: "categories",
      label: t("nav.categories"),
      icon: active => <TabIcon name="categories" filled={active} />,
      /* The page of departments, and every department page it leads to. */
      active: !onDeals && (location === "/categories" || location.startsWith("/category/") || inRefurbished(location)),
      href: "/categories",
    },
    {
      key: "deals",
      label: t("nav.deals"),
      icon: active => <TabIcon name="deals" filled={active} />,
      active: onDeals,
      href: "/category/all?offer=1",
    },
    {
      key: "profile",
      label: t("nav.profile"),
      icon: active => <TabIcon name="profile" filled={active} />,
      active: location === "/account" || location.startsWith("/account/"),
      /* Unread replies, from sellers and from NetLet: on a phone this tab is
         the only account control there is. */
      badge: signals.unreadSupport + signals.unreadNotices,
      href: "/account",
    },
    {
      key: "cart",
      label: t("nav.cart"),
      icon: active => <TabIcon name="cart" filled={active} />,
      active: location === "/cart",
      badge: itemCount,
      /* The page, not the drawer: on a phone a drawer is the whole screen
         anyway, and the page has an address Back returns from. */
      href: "/cart",
    },
  ];

  /* Where the pill is: a press on its way, then the page. */
  const shownKey = pressed ?? tabs.find(tab => tab.active)?.key ?? null;
  const shown = shownKey ? tabs.findIndex(tab => tab.key === shownKey) : -1;
  /* It slides only from a tab it was on; from nowhere it fades in. */
  const previous = useRef(-1);
  const resting = useRef(Math.max(shown, 0));
  const slides = previous.current >= 0 && shown >= 0;
  const at = shown >= 0 ? shown : resting.current;
  useEffect(() => {
    previous.current = shown;
    if (shown >= 0) resting.current = shown;
  }, [shown]);

  return (
    <nav
      aria-label={t("nav.mobile")}
      className="tab-bar fixed inset-x-3 mx-auto max-w-[30rem] bottom-[max(0.75rem,env(safe-area-inset-bottom))] z-30 grid grid-cols-5 rounded-full border border-black/[.12] p-[5px] shadow-[0_8px_28px_rgba(10,40,90,.12),0_1px_3px_rgba(10,40,90,.06)] lg:hidden"
    >
      {/* The header's glass, behind the tabs and inside the bar's corners. */}
      <span aria-hidden className="glass-bar-surface glass-bar-round">
        <span className="glass-bar-bend" />
        <span className="glass-bar-face" />
      </span>
      <span
        aria-hidden
        className="tab-pill"
        data-slide={slides ? "" : undefined}
        data-hidden={shown < 0 ? "" : undefined}
        style={{ "--tab": at } as CSSProperties}
      />
      {tabs.map((tab, index) => {
        const lit = index === shown;
        const className = `relative flex h-[52px] min-w-0 items-center justify-center rounded-full transition-colors duration-300 ${
          lit ? "text-[#0a285a]" : "text-[#16181d]"
        }`;
        /* The word is the tab's name, read and never drawn: the owner's
           picture is icons alone. */
        const face = (
          <>
            <span className="relative">
              {tab.icon(lit)}
              <CountBadge value={tab.badge ?? 0} className="absolute -end-3 -top-2" />
            </span>
            <span className="sr-only">{tab.label}</span>
          </>
        );
        /* Every tab is a link to its page, so a finger landing on it starts
           fetching the page before it lifts. Pressing the tab you are
           on takes you to the top of it, as a phone's own tab bars do. */
        return (
          <Link
            key={tab.key}
            href={tab.href}
            onClick={event => {
              if (location !== tab.href) {
                /* A modified press opens a new tab and moves nothing here. */
                if (!(event.metaKey || event.ctrlKey || event.shiftKey || event.altKey)) setPressed(tab.key);
                return;
              }
              event.preventDefault();
              window.scrollTo({ top: 0, behavior: "smooth" });
            }}
            aria-current={tab.active ? "page" : undefined}
            className={className}
          >
            {face}
          </Link>
        );
      })}
    </nav>
  );
}
