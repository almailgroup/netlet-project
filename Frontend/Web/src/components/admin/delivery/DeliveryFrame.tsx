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
import { LogOut, ScanLine, ShieldAlert, Star, Truck } from "lucide-react";
import { ConfirmDialog } from "@/components/ui/ConfirmDialog";
import { SkeletonCards } from "@/components/admin/ui";
import { usePageEntrance } from "@/hooks/usePageEntrance";
import { useTranslation } from "@/hooks/useTranslation";
import { footerLogoImage } from "@/lib/brandAssets";
import { trpc } from "@/lib/trpc";
import type { MessageKey } from "@shared/i18n/dictionary";

const PAGES: { href: string; label: MessageKey; icon: ReactNode; exact?: boolean }[] = [
  { href: "/admin", label: "driver.navToday", icon: <Truck className="size-5" aria-hidden />, exact: true },
  { href: "/admin/dispatch/scan", label: "driver.navScan", icon: <ScanLine className="size-5" aria-hidden /> },
  { href: "/admin/claims", label: "driver.navClaims", icon: <ShieldAlert className="size-5" aria-hidden /> },
  { href: "/admin/ratings", label: "driver.navRatings", icon: <Star className="size-5" aria-hidden /> },
];

const isHere = (location: string, page: (typeof PAGES)[number]) =>
  page.exact ? location === page.href || location === "/admin/dispatch" : location === page.href || location.startsWith(`${page.href}/`);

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
        <div className="mx-auto flex h-16 max-w-3xl items-center gap-3 px-4">
          <Link href="/admin" aria-label={t("driver.title")} className="flex min-w-0 items-center gap-2.5 rounded-lg">
            <img src={footerLogoImage} alt="" loading="eager" decoding="async" width={88} height={22} className="h-[22px] w-auto shrink-0 object-contain" />
            <span aria-hidden className="h-5 w-px bg-white/25" />
            <span className="text-[15px] font-bold tracking-tight text-[#ffab85]">{t("driver.word")}</span>
          </Link>
          <nav aria-label={t("driver.pages")} className="ms-4 hidden flex-1 items-center gap-1 md:flex">
            {PAGES.map(page => {
              const here = isHere(location, page);
              return (
                <Link
                  key={page.href}
                  href={page.href}
                  aria-current={here ? "page" : undefined}
                  className={`inline-flex h-10 items-center gap-2 rounded-xl px-3 text-[14px] font-semibold ${here ? "bg-white/15 text-white" : "text-white/80 hover:bg-white/[.12] hover:text-white"}`}
                >
                  {page.icon}
                  {t(page.label)}
                </Link>
              );
            })}
          </nav>
          <div className="ms-auto flex min-w-0 items-center gap-2 md:ms-0">
            <span className="min-w-0 text-end leading-tight">
              <span className="block max-w-[11rem] truncate text-[13px] font-semibold">{who ? <bdi>{who}</bdi> : t("shell.account")}</span>
              {company ? <span className="block max-w-[11rem] truncate text-[12px] text-white/75"><bdi>{company}</bdi></span> : null}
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
      <main id="admin-main" tabIndex={-1} className="mx-auto w-full max-w-3xl min-w-0 px-4 pb-[calc(6.5rem+env(safe-area-inset-bottom))] pt-5 outline-none [overflow-wrap:anywhere] md:pb-12">
        <Suspense fallback={<SkeletonCards count={2} label={t("admin.loading")} />}>
          <div key={location} className={enter}>{children}</div>
        </Suspense>
      </main>

      <nav
        aria-label={t("driver.pages")}
        className="fixed inset-x-0 bottom-0 z-30 border-t border-[#dfe5ee] bg-white pb-[env(safe-area-inset-bottom)] md:hidden"
      >
        <ul className="mx-auto grid max-w-md grid-cols-4">
          {PAGES.map(page => {
            const here = isHere(location, page);
            return (
              <li key={page.href}>
                <Link
                  href={page.href}
                  aria-current={here ? "page" : undefined}
                  className={`flex h-16 flex-col items-center justify-center gap-1 text-[12px] font-semibold ${here ? "text-[#0a285a]" : "text-[#536b8c]"}`}
                >
                  <span className={`grid h-7 w-12 place-items-center rounded-full ${here ? "bg-[#e6ecf6]" : ""}`}>{page.icon}</span>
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
