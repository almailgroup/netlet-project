/**
 * The shopper's own account: a home, and one page per section.
 *
 * It was one page carrying fifteen sections — orders, messages, help, reviews,
 * wishlists, price requests, points, the affiliate programme, selling, the
 * profile, addresses, preferences, activity and signing out — 7,000px tall on
 * a laptop and 8,300px on a phone, where there was no menu at all. Somebody
 * who came to change a password scrolled past every parcel they had ever
 * ordered to find it.
 *
 * Now `/account` is a short page (`AccountHome`): who is signed in, the last
 * things ordered and saved, the points, and every section as a row, with what
 * is waiting said on it ("1 on the way", "2 unread"). A row opens
 * `/account/<section>`, which is that section alone under a round way back and
 * its name. The sections themselves are the components they always were; only
 * the page around them changed.
 *
 * **Every width draws the same column, centred, on the owner's word.** A wide
 * screen had the home at the page's start and each section beside a menu of
 * all of them — navy pills under group headings, the account's old look —
 * around cards in its new one. The column is the home's width (`COLUMN`) and
 * sits in the middle of the page, where every other page starts at the logo's
 * line: an account is read as one card, not browsed as a shelf. The home alone
 * widens from `lg`, also on the owner's word: its tiles one row and its
 * settings beside its sections (`AccountHome`).
 *
 * It wears the shop's own tab bar and footer, and its header on a wide screen;
 * a phone draws it with no header, on the owner's word (`StorefrontShell`).
 *
 * The old in-page addresses still land: `/account#orders` is answered with
 * `/account/orders`, so a link in an old email or a bookmark is not a dead end.
 */
import { AccountAffiliate } from "@/components/account/AccountAffiliate";
import { useAuth } from "@/hooks/useAuth";
import { ConfirmDialog } from "@/components/ui/ConfirmDialog";
import { ProfileManager } from "@/components/account/ProfileManager";
import { AccountHome } from "@/components/account/AccountHome";
import { AccountHistory } from "@/components/account/AccountHistory";
import { AccountPreferences } from "@/components/account/AccountPreferences";
import { AddressBook } from "@/components/account/AddressBook";
import { AccountSubscriptions } from "@/components/account/AccountSubscriptions";
import { AccountAutoPurchase } from "@/components/autoPurchase/AccountAutoPurchase";
import { AccountSupport } from "@/components/account/AccountSupport";
import { AccountOffers } from "@/components/account/AccountOffers";
import { AccountWallet } from "@/components/account/AccountWallet";
import { SavedCards } from "@/components/account/SavedCards";
import { SellerMode } from "@/components/account/SellerMode";
import { AccountOrders } from "@/components/account/AccountOrders";
import { AccountFrequent } from "@/components/account/AccountFrequent";
import { AccountNotifications } from "@/components/account/AccountNotifications";
import { usePageMeta } from "@/hooks/usePageMeta";
import { privatePageMeta } from "@shared/seo";
import { AuthScreen } from "@/components/auth/AuthScreen";
import type { AuthMode } from "@/components/auth/AuthForm";
import { DEMO_MODE } from "@/lib/demoMode";
import { BUTTON_PRIMARY, EmptyState, PageBody, TITLE } from "@/components/layout/Page";
import { usePageChrome } from "@/components/layout/StorefrontShell";
import { useEffect, useState } from "react";
import { useTranslation } from "@/hooks/useTranslation";
import { useFeature } from "@/hooks/useFeature";
import { useAccountSignals } from "@/hooks/useAccountSignals";
import { trpc } from "@/lib/trpc";
import type { MessageKey } from "@shared/i18n/dictionary";
import { ArrowLeft, LogOut, UserRound } from "lucide-react";
import { toast } from "sonner";
import { Link, useLocation, useRoute } from "wouter";
import { cameFrom, goBack } from "@/lib/inAppBack";

type Entry = {
  id: string;
  label: MessageKey;
  hint: MessageKey;
  /** Somewhere else on the site rather than a section here. */
  href?: string;
};

/**
 * Every section. One list, so the home and a section's address cannot
 * disagree about what exists.
 */
const ENTRIES: Entry[] = [
  { id: "orders", label: "account.sectionOrders", hint: "account.hint.orders" },
  { id: "frequent", label: "frequent.section", hint: "account.hint.frequent" },
  { id: "subscriptions", label: "subscriptions.section", hint: "account.hint.subscriptions" },
  { id: "auto-purchase", label: "auto.section", hint: "account.hint.auto" },
  { id: "saved", label: "saved.andWishlists", hint: "account.hint.saved", href: "/saved" },
  { id: "offers", label: "offers.mine", hint: "account.hint.offers" },
  { id: "notifications", label: "notices.title", hint: "notices.tile" },
  { id: "help", label: "support.section", hint: "account.hint.help" },
  { id: "wallet", label: "account.wallet", hint: "account.hint.wallet" },
  { id: "affiliate", label: "affiliate.section", hint: "account.hint.affiliate" },
  { id: "details", label: "account.sectionProfile", hint: "account.hint.details" },
  { id: "addresses", label: "address.book", hint: "account.hint.addresses" },
  { id: "payments", label: "account.paymentMethods", hint: "account.hint.payments" },
  { id: "preferences", label: "account.sectionPreferences", hint: "account.hint.preferences" },
  { id: "history", label: "history.title", hint: "account.hint.history" },
  { id: "selling", label: "account.sectionSelling", hint: "account.hint.selling" },
];

/**
 * Sections that became part of another, by their old address: Account
 * security is "Your profile" now, Returns and Reviews are tabs of Orders, and
 * NetLet points are the Wallet — each on the owner's word
 * — and a notice, an email or a bookmark sent before still links to the old one.
 */
/* A value that starts with "/" left the account altogether: the wishlists are a tab of Saved items now. */
const MOVED: Record<string, string> = {
  security: "details",
  returns: "orders?view=returns",
  reviews: "orders?view=reviews",
  wishlists: "/saved?tab=wishlists",
  rewards: "wallet",
};
const movedTo = (to: string) => (to.startsWith("/") ? to : `/account/${to}`);

/** The account's one column: the home's width, in the middle of the page. */
const COLUMN = "mx-auto max-w-2xl";

/** What each section draws. The profile needs the user, so it takes it. */
function SectionBody({ id, user }: { id: string; user: NonNullable<ReturnType<typeof useAuth>["user"]> }) {
  switch (id) {
    case "orders": return <AccountOrders />;
    case "frequent": return <AccountFrequent />;
    case "subscriptions": return <AccountSubscriptions />;
    case "auto-purchase": return <AccountAutoPurchase />;
    case "offers": return <AccountOffers />;
    case "notifications": return <AccountNotifications />;
    case "help": return <AccountSupport />;
    case "wallet": return <AccountWallet />;
    case "affiliate": return <AccountAffiliate />;
    case "details": return <ProfileManager user={user} />;
    case "addresses": return <AddressBook />;
    case "payments": return <SavedCards />;
    case "preferences": return <AccountPreferences />;
    case "history": return <AccountHistory />;
    case "selling": return <SellerMode />;
    default: return null;
  }
}

export default function Account() {
  const [guestMode, setGuestMode] = useState<AuthMode>("signin");
  const [signOutOpen, setSignOutOpen] = useState(false);
  const [signingOut, setSigningOut] = useState(false);
  const { t } = useTranslation();
  usePageMeta(privatePageMeta(t("account.yourWay")));
  const { user, loading, isAuthenticated, unknown, logout, refresh } = useAuth();
  const [, navigate] = useLocation();
  const [onSection, params] = useRoute("/account/:section");
  const signals = useAccountSignals();
  /* Signed out, the page is the sign-in sheet, white to the phone's foot. */
  /* The account's home searches itself (`PageSearch.tsx`), its sections and signed-out form do not. */
  usePageChrome({ sheet: !loading && !isAuthenticated, pageSearch: isAuthenticated && !onSection ? { placeholder: "search.inAccount" } : null });
  /* The round arrow says where it goes: the account home when that is the
     page behind (or there is none in this visit), "Back" otherwise. */
  const from = cameFrom();
  const backLabel = !from || from.split("?")[0] === "/account" ? t("account.backToAccount") : t("nav.back");

  /*
   * Whether this account also sells (3.4.17). Asked of the server rather than
   * inferred from anything the client holds, cached hard because it only
   * changes when an administrator adds somebody to a store, and `retry: false`
   * because a shopper's 403 here is the ordinary answer, not a failure. Gated
   * on being signed in: this page is reachable signed out, and a refused
   * request on every guest visit is how a real failure gets lost among ones
   * that were expected.
   */
  const me = trpc.inventory.me.useQuery(undefined, { enabled: isAuthenticated, staleTime: 10 * 60 * 1000, retry: false });
  const isSeller = Boolean(me.data && me.data.kind !== "customer");
  /*
   * Subscribe & Save and the affiliate programme are switched off until there
   * is something behind them. Off, the section is offered only to somebody who
   * already has a standing order or an affiliate account — a switch closes the
   * door, it does not hide what a shopper already holds.
   */
  const subscriptionsOn = useFeature("subscriptions");
  const affiliatesOn = useFeature("affiliates");
  const mySubscriptions = trpc.subscriptions.mine.useQuery(undefined, { enabled: isAuthenticated });
  const myAffiliate = trpc.affiliates.mine.useQuery(undefined, { enabled: isAuthenticated && !affiliatesOn });
  const hidden = new Set<string>();
  if (!isSeller) hidden.add("selling");
  if (!subscriptionsOn && !(mySubscriptions.data?.length)) hidden.add("subscriptions");
  /* Auto purchase: offered while it is on, and to anybody who already has a
     plan whatever the switch says — a switch closes the door. */
  const autoOn = useFeature("autoPurchase");
  const myAuto = trpc.autoPurchase.mine.useQuery(undefined, { enabled: isAuthenticated && !autoOn, retry: false });
  if (!autoOn && !(myAuto.data?.plans.length)) hidden.add("auto-purchase");
  if (!affiliatesOn && !myAffiliate.data) hidden.add("affiliate");
  const entries = ENTRIES.filter(entry => !hidden.has(entry.id));
  /*
   * The home draws a row only where there is something behind it, on the
   * owner's word: Price requests and Subscribe & Save open an empty page for
   * anybody who has none, so they are rows only for somebody who has one.
   * Their pages stay open to an address, since a notice may link there.
   */
  const myOffers = trpc.offers.list.useQuery(undefined, { enabled: isAuthenticated, staleTime: 60_000 });
  const onHome = (id: string) =>
    entries.some(entry => entry.id === id)
    && (id !== "offers" || Boolean(myOffers.data?.length))
    && (id !== "subscriptions" || Boolean(mySubscriptions.data?.length));

  /* What is waiting, said on the home's rows. */
  const badge = (id: string): string | null => {
    if (id === "orders" && signals.onTheWay) return t("header.onTheWay", { count: signals.onTheWay });
    if (id === "notifications" && signals.unreadNotices) return t("header.unreadCount", { count: signals.unreadNotices });
    if (id === "help" && signals.unreadSupport) return t("header.unreadCount", { count: signals.unreadSupport });
    return null;
  };

  /* An old in-page address — a footer link, an email, a bookmark — opens its section. */
  useEffect(() => {
    if (onSection) return;
    const hash = decodeURIComponent(window.location.hash.slice(1));
    if (hash && MOVED[hash]) navigate(movedTo(MOVED[hash]), { replace: true });
    else if (hash && ENTRIES.some(entry => entry.id === hash && !entry.href)) navigate(`/account/${hash}`, { replace: true });
  }, [onSection, navigate]);

  /* An old address of a section that moved opens where it went. */
  const moved = onSection && params?.section ? MOVED[params.section] : undefined;
  useEffect(() => {
    if (moved) navigate(movedTo(moved), { replace: true });
  }, [moved, navigate]);

  const section = onSection ? entries.find(entry => entry.id === (moved?.split("?")[0] ?? params?.section) && !entry.href) ?? null : null;
  /* A section this account does not have — typed in, or from somebody else's link — is the home. */
  const settled = !loading && !me.isLoading;
  useEffect(() => {
    if (onSection && settled && isAuthenticated && !section && !moved) navigate("/account", { replace: true });
  }, [onSection, settled, isAuthenticated, section, moved, navigate]);


  return (
    <PageBody>
      {/* Signing out costs a password to undo, so it asks — the same
          treatment anything with a real cost gets. */}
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
            await logout();
            toast.success(t("header.signedOut"));
            setSignOutOpen(false);
            navigate("/account");
          } finally {
            setSigningOut(false);
          }
        }}
      />

        {loading ? (
          <div className={`${COLUMN} space-y-3`} aria-hidden>
            <div className="h-9 w-56 animate-pulse rounded-xl bg-[#e7edf5]" />
            <div className="h-28 animate-pulse rounded-2xl bg-[#e7edf5]" />
          </div>
        ) : unknown ? (
          /* The session could not be read: never the sign-in form, which
             would tell a signed-in shopper they had been signed out. */
          <div className={COLUMN}>
            <h1 className="sr-only">{t("account.yourWay")}</h1>
            <EmptyState heading="h2" icon={<UserRound className="size-6" />} title={t("account.loadFailed")} note={t("common.loadFailedNote")}>
              <button type="button" onClick={() => void refresh()} className={BUTTON_PRIMARY}>{t("home.refreshCatalog")}</button>
            </EmptyState>
          </div>
        ) : !isAuthenticated || !user ? (
          /* Signed out, the account page is the form itself rather than a
             panel with two buttons opening it — one press fewer, and the
             "Create account" button that opened on signing in has gone with it. */
          <>
            <h1 className="sr-only">{t("account.yourWay")}</h1>
            {DEMO_MODE ? (
              <p role="note" className="mx-auto mb-6 max-w-[1080px] rounded-xl border border-[#e3e1d9] bg-white px-4 py-3 text-[14px] text-[#3d5170]">
                <strong className="text-[#0a285a]">{t("header.signInDisabled")}</strong> {t("header.signInDisabledNote")}
              </p>
            ) : null}
            <AuthScreen mode={guestMode} onModeChange={setGuestMode} heading="h2" />
          </>
        ) : section ? (
          <div className={COLUMN}>
            {/* The page is the account and this is one part of it, which is
                also what keeps the cards' own h3s one level below a heading. */}
            <h1 className="sr-only">{t("account.backToAccount")}</h1>
            {/* My orders draws its own bar, the owner's reference: the way
                back, "Your orders" in the middle and a search (`OrdersTop`). */}
            {section.id === "orders" ? <SectionBody id={section.id} user={user} /> : <>
            <div className="flex items-center gap-3">
              {/* Back to the page the section was opened from — the bell,
                  the heart, the account home — on the owner's word, rather
                  than forward to the account home, which put the section
                  behind it and made the phone's Back return to it. Opened
                  from nowhere in this visit, it opens the account home. */}
              <Link
                href="/account"
                onClick={goBack}
                aria-label={backLabel}
                title={backLabel}
                className="grid size-11 shrink-0 place-items-center rounded-full bg-white text-[#0a285a] shadow-[0_1px_3px_rgba(10,40,90,.12)] hover:bg-[#f0f2f5]"
              >
                <ArrowLeft className="size-5 rtl:-scale-x-100" aria-hidden />
              </Link>
              <h2 className={`${TITLE} min-w-0`}>{t(section.label)}</h2>
            </div>
            <p className="mt-2 text-[15px] leading-6 ink-muted">{t(section.hint)}</p>
            <div className="mt-6">
              <SectionBody id={section.id} user={user} />
            </div>
            </>}
          </div>
        ) : (
          <AccountHome user={user} has={onHome} badge={badge} onSignOut={() => setSignOutOpen(true)} />
        )}
    </PageBody>
  );
}
