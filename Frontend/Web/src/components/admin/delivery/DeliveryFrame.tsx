/**
 * NetLet Delivery's frame, on delivery.netlet.net (on the owner's word: "a
 * delivery page for the delivery person's. Called delivery.netlet.net").
 *
 * Drawn by the portal's own `AdminLayout` once it has settled who is signed in
 * and that they belong here — the sign-in, the device rules and the move to
 * the right portal are the portal's, never a second copy — so this is only
 * what a driver sees round each page: the bar, the pages a driver has, and
 * the way out.
 *
 * **It is a phone's page first**: a driver reads it in a van, in the sun, with
 * a parcel in the other hand. So the bar is the deep navy the portal's menu
 * wears (the driver always knows which NetLet this is), the content is one
 * column, and the pages are a bar at the foot of a phone's screen — a thumb's
 * reach — and a row in the bar from `md`, where there is room. One of the two
 * is drawn at a time (`display: none` on the other), so a screen reader meets
 * one menu.
 */
import { Suspense, useState, type ReactNode } from "react";
import { Link, useLocation } from "wouter";
import { toast } from "sonner";
import { LogOut, ScanLine, ShieldAlert, Star, Truck, type LucideIcon } from "lucide-react";
import { ConfirmDialog } from "@/components/ui/ConfirmDialog";
import { SkeletonCards } from "@/components/admin/ui";
import { usePageEntrance } from "@/hooks/usePageEntrance";
import { useTranslation } from "@/hooks/useTranslation";
import { footerLogoImage } from "@/lib/brandAssets";
import { trpc } from "@/lib/trpc";
import type { MessageKey } from "@shared/i18n/dictionary";

/* Each page's icon, drawn large on a phone's bar (28px) and in the wide bar (22px). */
const PAGES: { href: string; label: MessageKey; icon: LucideIcon; exact?: boolean }[] = [
  { href: "/admin", label: "driver.navToday", icon: Truck, exact: true },
  { href: "/admin/dispatch/scan", label: "driver.navScan", icon: ScanLine },
  { href: "/admin/claims", label: "driver.navClaims", icon: ShieldAlert },
  { href: "/admin/ratings", label: "driver.navRatings", icon: Star },
];

const isHere = (location: string, page: (typeof PAGES)[number]) =>
  page.exact ? location === page.href || location === "/admin/dispatch" : location === page.href || location.startsWith(`${page.href}/`);

/** The first letter of a name or an address, for the bar's circle. */
function initialOf(who: string): string {
  const first = [...who.trim()][0];
  return first ? first.toLocaleUpperCase() : "·";
}

export function DeliveryFrame({ who, onSignOut, children }: {
  /** The signed-in driver's name or address, for the bar. */
  who: string;
  onSignOut: () => Promise<void>;
  children: ReactNode;
}) {
  const { t, isArabic } = useTranslation();
  const [location] = useLocation();
  const enter = usePageEntrance(location);
  const me = trpc.dispatch.me.useQuery(undefined, { staleTime: 60_000 });
  const company = me.data && me.data.kind === "courier" ? (isArabic && me.data.nameAr ? me.data.nameAr : me.data.name) : null;
  const [signOutOpen, setSignOutOpen] = useState(false);
  const [signingOut, setSigningOut] = useState(false);

  return (
    <div className="portal min-h-screen bg-[#f4f6fb] text-[#0a285a]">
      <a
        href="#admin-main"
        className="glass glass-navy sr-only rounded-full px-4 py-2 text-xs font-extrabold focus:not-sr-only focus:fixed focus:start-4 focus:top-3 focus:z-[60]"
      >
        {t("nav.skipToContent")}
      </a>
      <header className="sticky top-0 z-30 bg-[#0a1f45] text-white">
        <div className="mx-auto flex h-16 max-w-5xl items-center gap-3 px-4 md:px-6">
          <Link href="/admin" aria-label={t("driver.title")} className="flex min-w-0 items-center gap-2.5 rounded-lg">
            <img src={footerLogoImage} alt="" loading="eager" decoding="async" width={96} height={24} className="h-6 w-auto shrink-0 object-contain" />
            <span aria-hidden className="h-5 w-px bg-white/25" />
            <span className="text-[16px] font-bold tracking-tight text-[#ffab85]">{t("driver.word")}</span>
          </Link>
          <nav aria-label={t("driver.pages")} className="ms-4 hidden flex-1 items-center gap-1 md:flex">
            {PAGES.map(page => {
              const here = isHere(location, page);
              const Icon = page.icon;
              return (
                <Link
                  key={page.href}
                  href={page.href}
                  aria-current={here ? "page" : undefined}
                  className={`inline-flex h-11 items-center gap-2 rounded-xl px-3.5 text-[15px] font-semibold ${here ? "bg-white/15 text-white" : "text-white/80 hover:bg-white/[.12] hover:text-white"}`}
                >
                  <Icon className="size-[22px]" aria-hidden />
                  {t(page.label)}
                </Link>
              );
            })}
          </nav>
          <div className="ms-auto flex min-w-0 items-center gap-2.5 md:ms-0">
            <span className="hidden min-w-0 text-end leading-tight sm:block">
              <span className="block max-w-[11rem] truncate text-[13px] font-semibold">{who ? <bdi>{who}</bdi> : t("shell.account")}</span>
              {company ? <span className="block max-w-[11rem] truncate text-[12px] text-white/75"><bdi>{company}</bdi></span> : null}
            </span>
            {/* The driver's initial: who is signed in, at a glance, on a phone
                whose bar has no room for the name (the day's band says it). */}
            <span aria-hidden className="grid size-10 shrink-0 place-items-center rounded-full bg-[#ffab85] text-[16px] font-extrabold text-[#0a1f45]">
              {initialOf(who)}
            </span>
            <button
              type="button"
              onClick={() => setSignOutOpen(true)}
              aria-label={t("header.signOut")}
              title={t("header.signOut")}
              className="grid size-11 shrink-0 place-items-center rounded-xl text-white/85 hover:bg-white/[.12] hover:text-white"
            >
              <LogOut className="size-5 rtl:-scale-x-100" aria-hidden />
            </button>
          </div>
        </div>
      </header>

      <ConfirmDialog
        open={signOutOpen}
        tone="danger"
        icon={<LogOut className="size-5" />}
        title={t("account.signOutTitle")}
        body={t("account.signOutBody")}
        confirmLabel={t("header.signOut")}
        pending={signingOut}
        onClose={() => setSignOutOpen(false)}
        onConfirm={async () => {
          setSigningOut(true);
          try {
            await onSignOut();
            toast.success(t("header.signedOut"));
            setSignOutOpen(false);
          } finally {
            setSigningOut(false);
          }
        }}
      />

      {/* Room at the foot for the phone's bar, which floats over the page. */}
      <main id="admin-main" tabIndex={-1} className="mx-auto w-full max-w-5xl min-w-0 px-4 pb-[calc(7rem+env(safe-area-inset-bottom))] pt-5 outline-none [overflow-wrap:anywhere] md:px-6 md:pb-12">
        <Suspense fallback={<SkeletonCards count={2} label={t("admin.loading")} />}>
          <div key={location} className={enter}>{children}</div>
        </Suspense>
      </main>

      {/* A phone's pages, under the thumb: big icons, the current one white
          on a navy pill so it reads in sunlight. */}
      <nav
        aria-label={t("driver.pages")}
        className="fixed inset-x-0 bottom-0 z-30 border-t border-[#dfe5ee] bg-white pb-[env(safe-area-inset-bottom)] shadow-[0_-4px_16px_rgba(10,40,90,0.06)] md:hidden"
      >
        <ul className="mx-auto grid max-w-md grid-cols-4">
          {PAGES.map(page => {
            const here = isHere(location, page);
            const Icon = page.icon;
            return (
              <li key={page.href}>
                <Link
                  href={page.href}
                  aria-current={here ? "page" : undefined}
                  className={`flex h-[4.75rem] flex-col items-center justify-center gap-1 text-[12px] font-bold ${here ? "text-[#0a285a]" : "text-[#536b8c]"}`}
                >
                  <span className={`grid h-10 w-16 place-items-center rounded-full transition-colors ${here ? "bg-[#0a285a] text-white" : ""}`}>
                    <Icon className="size-7" strokeWidth={here ? 2.25 : 2} aria-hidden />
                  </span>
                  {t(page.label)}
                </Link>
              </li>
            );
          })}
        </ul>
      </nav>
    </div>
  );
}
