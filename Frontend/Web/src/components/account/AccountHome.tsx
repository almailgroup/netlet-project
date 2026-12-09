/**
 * `/account`'s home, drawn the way the delivery apps people here use draw
 * theirs, on the owner's word (a picture of one): who is signed in with a
 * pencil to change it, four tiles — the last things ordered, saved and
 * bought often, and the points — then the quick settings, the sections as
 * rows in white cards (an icon, a name and a chevron, dashed lines between
 * them), the seller's and the affiliate programme's cards, and last of all
 * signing out in red, still asking first.
 *
 * **Four tiles above the quick settings, and the seller's and the affiliate
 * cards at the foot, on the owner's word** ("make frequently bought and
 * NetLet points … like the my orders and saved items, so all should be in 4
 * boxes, and move them on top of the quick settings; move the sell on NetLet
 * and affiliate marketing to the bottom"). Frequently bought was a row and
 * the points a row of their own; they are tiles beside Orders and Saved now,
 * Frequently bought showing what is on the list, the points the coin and the
 * balance. **Account security is not a row any more**: the password and
 * deleting the account are on "Your profile", under the pencil.
 *
 * **The points tile is the Wallet, on the owner's word** ("instead of NetLet
 * points … rename it to wallet, and store everything there"): it opens
 * `/account/wallet`, which holds the points and the saved cards, so Payment
 * methods is no longer a row of its own.
 *
 * **Every row is a section the account has** (`entries`, the page's own list
 * with the hidden ones taken out), so a switched-off programme or a seller's
 * row never appears for somebody who cannot open it. What is waiting is said
 * on the row ("2 unread"), from `useAccountSignals`, the header's own reader.
 *
 * **Help is the help centre's row, and the affiliate programme is its card,
 * on the owner's word** — each was on the page twice. "Help from NetLet"
 * went: the help centre's "Message NetLet" opens the same conversation, and
 * an answer from NetLet is a notice under the bell, which opens it too. The
 * affiliate row went: the card offers joining to somebody not in and opens
 * the programme for a member.
 *
 * **Only the rows somebody needs, on the owner's word** ("I only want the
 * options that are 100 percent needed"). Returns and Payment methods joined
 * the first card; Price requests and Subscribe & Save are rows only for
 * somebody who has one, since for everybody else they open an empty page.
 *
 * **Account information leads, on the owner's word** ("organize the
 * customer's personal information and clearly display name, email and
 * phone"): the first card names the shopper, the email and the phone (or
 * offers to add one), with the pencil to change them. `QuickSettings`
 * ("country, currency and language clearly visible and directly accessible")
 * follows the tiles, each of its three rows changed where it is drawn, and
 * Preferences keeps the delivery area and the notices.
 *
 * The tiles' pictures are what was ordered (`orders.list`'s own photos, the
 * newest orders first), what was saved (`useProductsByIds`, the hearts in the
 * order given) and what is on Frequently bought (`frequent.list`, the page's
 * own query), at most four each; nothing yet is said in words rather than
 * drawn as empty boxes.
 */
import { shownPhone } from "@shared/auth/phone";
import { ProfileAvatar } from "@/components/account/ProfileAvatar";
import { PANEL } from "@/components/account/profileParts";
import { MembershipCard } from "@/components/account/MembershipCard";
import { Thumb } from "@/components/product/Thumb";
import { PointsCoin } from "@/components/ui/PointsCoin";
import { CountBadge } from "@/components/ui/CountBadge";
import { QuickSettings } from "@/components/account/QuickSettings";
import { formatPhone } from "@shared/commerce/wishlist";
import { useFeature } from "@/hooks/useFeature";
import { formatCount } from "@/lib/format";
import { useCustomer } from "@/contexts/CustomerContext";
import { useAccountSignals } from "@/hooks/useAccountSignals";
import { useProductsByIds } from "@/hooks/useCatalog";
import { useTranslation } from "@/hooks/useTranslation";
import { listText } from "@/lib/listText";
import { canBuzz, pressHaptic } from "@/lib/haptics";
import { PageSearchField, PageSearchMissed, useHeaderDrawn, usePageTerm } from "@/components/layout/PageSearch";
import { accountPlacesMatching, type AccountPlace } from "@shared/commerce/accountSearch";
import { trpc } from "@/lib/trpc";
import { failedToLoad } from "@/lib/queryState";
import { usePortalDoor } from "@/hooks/usePortalDoor";
import { portalSideFor } from "@shared/portal";
import { adminHeldBack } from "@shared/inventory/permissions";
import type { MessageKey } from "@shared/i18n/dictionary";
import {
  Bell,
  Cake,
  Camera,
  CalendarClock,
  ChevronRight,
  Coins,
  CreditCard,
  Gift,
  HardDrive,
  Heart,
  History,
  KeyRound,
  LifeBuoy,
  LogOut,
  Mail,
  MapPin,
  Megaphone,
  PackageSearch,
  Pencil,
  Phone,
  Repeat,
  SlidersHorizontal,
  Store,
  Tag,
  Trash2,
  Undo2,
  UserRound,
  Vibrate,
  Wallet,
} from "lucide-react";
import type { ComponentType, ReactNode } from "react";
import { Link } from "wouter";

type User = { name: string | null; email: string | null; phone?: string | null };

/** A row's look: what it opens, its icon and its name. */
type Row = {
  id: string;
  label: MessageKey;
  icon: ComponentType<{ className?: string; strokeWidth?: number }>;
  /** Where the row goes when it is not a section of the account. */
  href?: string;
};

/*
 * The cards, top to bottom: where an order goes and how it is paid, together
 * — Payment methods under the addresses, on the owner's word ("let them two
 * be connected together"); price requests and Subscribe & Save, rows only
 * while the shopper has one (`has`); then Preferences with Browsing history,
 * also together on the owner's word, and the help centre. Signing out is a
 * card of its own at the page's foot. Frequently bought is a tile, and the
 * password and deleting the account are "Your profile"'s, under the pencil.
 * A card left with no row is not drawn.
 */
const CARDS: Row[][] = [
  [
    { id: "addresses", label: "address.book", icon: MapPin },
    { id: "payments", label: "account.paymentMethods", icon: CreditCard },
  ],
  [
    { id: "offers", label: "offers.mine", icon: Tag },
    { id: "subscriptions", label: "subscriptions.section", icon: Repeat },
    { id: "auto-purchase", label: "auto.section", icon: CalendarClock },
  ],
  [
    { id: "preferences", label: "account.sectionPreferences", icon: SlidersHorizontal },
    /* Less prominent than the home's own shelf, on the owner's word. */
    { id: "history", label: "history.title", icon: History },
    { id: "helpCentre", label: "footer.helpCentre", icon: LifeBuoy, href: "/help" },
  ],
];

const ICON = "size-[22px] shrink-0 text-[#5d6b82]";
const CHEVRON = "size-5 shrink-0 text-[#1f2a44] rtl:-scale-x-100";

export function AccountHome({ user, has, badge, onSignOut }: {
  user: User;
  /** Whether the account has this section — the page's own list, hidden ones taken out. */
  has: (id: string) => boolean;
  badge: (id: string) => string | null;
  onSignOut: () => void;
}) {
  const { t, locale } = useTranslation();
  const signals = useAccountSignals();
  const details = trpc.customer.details.get.useQuery(undefined, { staleTime: 60_000 });
  const { heartedIds, savedUnread, wishedUnread, wishedReading } = useCustomer();
  const savedShown = savedTile({ heartedIds, savedUnread, wishedUnread, wishedReading });
  const orders = trpc.orders.list.useQuery({ pageSize: 4 }, { staleTime: 60_000 });
  const saved = useProductsByIds(savedShown.ids);
  const rewards = trpc.rewards.mine.useQuery(undefined, { staleTime: 60_000 });
  /* The Frequently bought page's own query, so opening the tile finds it answered. */
  const frequent = trpc.frequent.list.useQuery({ locale }, { staleTime: 30_000, enabled: has("frequent") });
  const affiliatesOn = useFeature("affiliates");
  const member = trpc.affiliates.code.useQuery(undefined, { enabled: affiliatesOn, staleTime: 5 * 60_000 });

  // Join for somebody the server says is not in; open for a member, or for
  // somebody whose account the page keeps while the switch is off.
  const affiliate: "join" | "open" | null = !has("affiliate")
    ? null
    : !affiliatesOn || member.data?.joined
      ? "open"
      : member.isSuccess
        ? "join"
        : null;

  /* The page's own search (`PageSearch.tsx`): the header's field on a wide
     screen, a field of the page's own under its title on a phone. */
  const term = usePageTerm();
  const headerDrawn = useHeaderDrawn();

  const orderPhotos = [...new Set((orders.data?.rows ?? []).flatMap(row => row.summary?.photos ?? []))].slice(0, 4);
  const savedPhotos = saved.products.map(product => product.images[0]?.url ?? null).slice(0, 4);
  const frequentPhotos = [...new Set((frequent.data?.items ?? []).map(item => item.product?.images[0]?.url ?? null).filter(Boolean))].slice(0, 4);

  return (
    <div className="mx-auto max-w-2xl space-y-3 lg:max-w-6xl lg:space-y-4">
      {/* The page's name and the notifications in its end corner, on the
          owner's word — the bell replaced the Notifications row, so what is
          unread is in sight before the first card. */}
      <div className="flex items-center justify-between gap-3 pb-1">
        <h1 className="text-[22px] font-extrabold tracking-[-.01em] text-[#0a285a] sm:text-[26px]">{t("account.yourWay")}</h1>
        <Link
          href="/account/notifications"
          onClick={() => pressHaptic()}
          aria-label={signals.unreadNotices ? `${t("notices.menu")}, ${t("header.unreadCount", { count: signals.unreadNotices })}` : t("notices.menu")}
          title={t("notices.menu")}
          className="relative grid size-11 shrink-0 place-items-center rounded-full border border-[#e6e9ef] bg-white text-[#0a285a] hover:bg-[#f0f2f5]"
        >
          <Bell className="size-[20px]" aria-hidden />
          <CountBadge value={signals.unreadNotices} className="absolute -end-1 -top-1" />
        </Link>
      </div>

      {headerDrawn ? null : <PageSearchField setup={{ placeholder: "search.inAccount" }} />}

      {term ? <AccountSearchResults term={term} has={has} onSignOut={onSignOut} /> : <>
      <ProfileCard user={user} phone={details.data?.phone ?? null} phoneRead={details.isSuccess} />

      {/* Four tiles, two by two, on the owner's word: what was ordered, saved
          and bought often, and the points. Each row of the grid is as tall as
          its taller tile, so two tiles side by side always line up. On a wide
          screen they are one row, on the owner's word ("improve the account
          page on desktop"): two by two, in a column 670px wide, left most of
          a laptop's screen empty and made each empty tile a big grey box. */}
      <div className={`grid auto-rows-fr grid-cols-2 gap-3 lg:gap-4 ${has("frequent") ? "lg:grid-cols-4" : "lg:grid-cols-3"}`}>
        <PreviewTile
          href="/account/orders"
          title={t("account.myOrders")}
          photos={orderPhotos}
          loading={orders.isPending}
          failed={failedToLoad(orders) ? t("account.tileFailed") : null}
          empty={t("orders.emptyTitle")}
          emptyIcon={PackageSearch}
          waiting={signals.onTheWay ? t("header.onTheWay", { count: signals.onTheWay }) : null}
        />
        <PreviewTile
          href="/saved"
          title={t("saved.andWishlists")}
          photos={savedPhotos}
          loading={saved.waiting || savedShown.reading}
          failed={savedShown.unread || (savedShown.ids.length > 0 && failedToLoad(saved.query)) ? t("account.tileFailed") : null}
          empty={t("saved.emptyTitle")}
          emptyIcon={Heart}
          waiting={null}
        />
        {has("frequent") ? (
          <PreviewTile
            href="/account/frequent"
            title={t("frequent.section")}
            photos={frequentPhotos}
            loading={frequent.isPending}
            failed={failedToLoad(frequent) ? t("account.tileFailed") : null}
            empty={t("frequent.emptyTitle")}
            emptyIcon={Repeat}
            waiting={null}
          />
        ) : null}
        <PreviewTile
          href="/account/wallet"
          title={t("account.wallet")}
          photos={[]}
          loading={false}
          empty=""
          waiting={null}
          label={listText([
            t("account.wallet"),
            ...(rewards.data ? [t("rewards.balance", { points: formatCount(rewards.data.balance, locale) })] : []),
          ], locale)}
          body={
            /* The points alone, the coin on pale orange beside the balance:
               the saved cards left the Wallet, on the owner's word ("remove
               the payment methods from Wallet, keep this option at the bottom
               only") — they are the Payment methods row under Addresses. The
               words are the tile's name to a screen reader. */
            <span aria-hidden className="mt-3 flex min-w-0 items-center gap-2.5 rounded-xl bg-[#fff6ef] px-3 py-2.5">
              <PointsCoin size={28} />
              <span className="min-w-0">
                <span className="block whitespace-nowrap text-[clamp(15px,4.6vw,20px)] font-extrabold leading-tight tabular-nums text-[#0a285a]">
                  {rewards.data ? formatCount(rewards.data.balance, locale) : "—"}
                </span>
                <span className="block text-[12px] leading-4 ink-muted">{t("account.points")}</span>
              </span>
            </span>
          }
        />
      </div>

      {/* On a wide screen the settings stand beside the sections rather than
          over them, in the order a phone draws them — the settings and the
          membership first, then the sections, the two offers and signing
          out — so the keyboard and a screen reader meet the page as it is
          drawn at every width. */}
      <div className="space-y-3 lg:grid lg:grid-cols-2 lg:items-start lg:gap-4 lg:space-y-0">
      <div className="space-y-3 lg:space-y-4">
      <QuickSettings />

      {/* Only for a member (4.1): nobody can buy one yet. */}
      <MembershipCard />
      </div>

      <div className="space-y-3 lg:space-y-4">
      <nav aria-label={t("account.menu")} className="space-y-3 lg:space-y-4">
        {CARDS.map((rows, index) => {
          const shown = rows.filter(row => row.href || has(row.id));
          if (!shown.length) return null;
          return (
            <ul key={index} className={`${PANEL} divide-y divide-dashed divide-[#e3e6ec] px-5`}>
              {shown.map(row => (
                <li key={row.id}>
                  <RowLink row={row} waiting={badge(row.id)} />
                </li>
              ))}
            </ul>
          );
        })}
      </nav>

      {/* The seller portal's door and the affiliate programme, at the foot
          of the page, on the owner's word. */}
      <SellerEntry />

      {/* Affiliate marketing is this card and no row, on the owner's word:
          joining for somebody not in, the programme for a member — or for
          somebody who holds an account while the switch is off, since a
          switch closes the door and never locks anybody in. Drawn once the
          server has answered, so it never says Join to a member. */}
      {affiliate ? (
        <Link href="/account/affiliate" className="@container block overflow-hidden rounded-[1.35rem] bg-[#0a285a] p-4 text-white hover:bg-[#0d3372] sm:p-5">
          <span className={OFFER_LAYOUT}>
            <span className="flex min-w-0 flex-1 items-center gap-4">
              <span aria-hidden className="grid size-12 shrink-0 place-items-center rounded-full bg-white/10">
                <Megaphone className="size-6 text-[#ffab85]" />
              </span>
              <span className="min-w-0 flex-1">
                <span className="block text-[16px] font-bold">{t("affiliate.section")}</span>
                <span className="mt-0.5 block text-[13px] leading-5 text-[#d6deea]">{t(affiliate === "join" ? "affiliate.promoBody" : "affiliate.promoMemberBody")}</span>
              </span>
            </span>
            <span className={`${OFFER_BUTTON} bg-white text-[#0a285a]`}>{t(affiliate === "join" ? "affiliate.promoJoin" : "affiliate.promoOpen")}</span>
          </span>
        </Link>
      ) : null}

      {/* Signing out is the page's last thing, on the owner's word ("the sign
          out option should be at the last, bottom"), under the seller's and
          the affiliate cards — a card of its own, still asking first. */}
      <SignOutCard onSignOut={onSignOut} />
      </div>
      </div>
      </>}
    </div>
  );
}

/** Signing out, a card of its own: one red row, asking first. */
function SignOutCard({ onSignOut }: { onSignOut: () => void }) {
  const { t } = useTranslation();
  return (
    <div className={`${PANEL} px-5`}>
      <button type="button" onClick={onSignOut} className="-mx-5 flex min-h-[64px] w-[calc(100%+2.5rem)] items-center gap-3.5 rounded-[inherit] px-5 text-start hover:bg-[#fdf5f3]">
        <LogOut className="size-[22px] shrink-0 text-[#c2362a]" strokeWidth={1.75} aria-hidden />
        <span className="min-w-0 flex-1 text-[16px] font-medium text-[#1f2a44]">{t("header.signOut")}</span>
        <ChevronRight className={CHEVRON} aria-hidden />
      </button>
    </div>
  );
}

/** Where each place on the account opens, and its icon (`ACCOUNT_PLACES`). */
const PLACE_OPENS: Record<string, { href: string; icon: ComponentType<{ className?: string; strokeWidth?: number }> }> = {
  orders: { href: "/account/orders", icon: PackageSearch },
  returns: { href: "/account/orders?view=returns", icon: Undo2 },
  saved: { href: "/saved", icon: Heart },
  wishlists: { href: "/saved?tab=wishlists", icon: Gift },
  frequent: { href: "/account/frequent", icon: Repeat },
  wallet: { href: "/account/wallet", icon: Wallet },
  points: { href: "/account/wallet", icon: Coins },
  cards: { href: "/account/payments", icon: CreditCard },
  notifications: { href: "/account/notifications", icon: Bell },
  profile: { href: "/account/details", icon: UserRound },
  name: { href: "/account/details", icon: UserRound },
  email: { href: "/account/details", icon: Mail },
  phone: { href: "/account/details", icon: Phone },
  password: { href: "/account/details", icon: KeyRound },
  about: { href: "/account/details", icon: Cake },
  photo: { href: "/account/details", icon: Camera },
  deleteAccount: { href: "/account/details", icon: Trash2 },
  addresses: { href: "/account/addresses", icon: MapPin },
  offers: { href: "/account/offers", icon: Tag },
  subscriptions: { href: "/account/subscriptions", icon: Repeat },
  "auto-purchase": { href: "/account/auto-purchase", icon: CalendarClock },
  preferences: { href: "/account/preferences", icon: SlidersHorizontal },
  noticeSettings: { href: "/account/preferences", icon: Bell },
  storage: { href: "/account/preferences", icon: HardDrive },
  haptics: { href: "/account/preferences", icon: Vibrate },
  history: { href: "/account/history", icon: History },
  help: { href: "/help", icon: LifeBuoy },
  affiliate: { href: "/account/affiliate", icon: Megaphone },
};
/* Drawn as the page draws them rather than as rows: the quick settings change where they are. */
const QUICK_PLACES = new Set(["country", "currency", "language"]);

/**
 * The account searched, on the owner's word: every place answering the words
 * (`accountPlacesMatching`, the app's list too), each a row opening it and
 * saying what page it is on; the quick settings, the seller's door and
 * signing out drawn as the page draws them, since each does its work in place.
 */
function AccountSearchResults({ term, has, onSignOut }: { term: string; has: (id: string) => boolean; onSignOut: () => void }) {
  const { t } = useTranslation();
  const places = accountPlacesMatching(term, part => (part === "haptics" ? canBuzz() : has(part)));
  const rows = places.filter((place): place is AccountPlace => Boolean(PLACE_OPENS[place.id]));
  const quick = places.some(place => QUICK_PLACES.has(place.id));
  const selling = places.some(place => place.id === "selling");
  const signOut = places.some(place => place.id === "signOut");
  if (!places.length) return <PageSearchMissed term={term} shopWide={false} />;
  return (
    <div className="space-y-3">
      {rows.length ? (
        <section aria-label={t("account.searchFound")} className={PANEL}>
          <ul className="divide-y divide-dashed divide-[#e3e6ec] px-5">
            {rows.map(place => {
              const { href, icon: Icon } = PLACE_OPENS[place.id];
              return (
                <li key={place.id}>
                  <Link href={href} className="-mx-5 flex min-h-[64px] items-center gap-3.5 px-5 py-2.5 hover:bg-[#f0f2f5]">
                    <Icon className={ICON} strokeWidth={1.75} aria-hidden />
                    <span className="min-w-0 flex-1">
                      <span className="block text-[16px] font-medium text-[#1f2a44]">{t(place.label)}</span>
                      {place.within ? <span className="block text-[13px] leading-5 ink-muted">{t("search.within", { place: t(place.within) })}</span> : null}
                    </span>
                    <ChevronRight className={CHEVRON} aria-hidden />
                  </Link>
                </li>
              );
            })}
          </ul>
        </section>
      ) : null}
      {quick ? <QuickSettings /> : null}
      {selling ? <SellerEntry /> : null}
      {signOut ? <SignOutCard onSignOut={onSignOut} /> : null}
    </div>
  );
}

/**
 * The seller portal's door, in plain sight (on the owner's word: "a clearly
 * visible entry … easy switching between the shopping and seller
 * experiences; users who are not sellers go to Become a Seller"). Somebody
 * who runs a store is named it and taken to the portal, which has its own way
 * back to the shop; anybody else is offered `/sell`. The server decides which
 * (`inventory.me`), so nobody is shown a door that refuses them.
 */
/*
 * The two offers at the foot of the page — the seller's door and the affiliate
 * card — put their button beside the words where the card has room, and under
 * them, the card's width, where it has not: beside them on a 320 phone the
 * words were a column one word wide ("Switch / to / the / seller / portal").
 * A container query, so it answers the card's width, not the window's.
 */
const OFFER_LAYOUT = "flex flex-col gap-3 @md:flex-row @md:items-center @md:gap-4";
const OFFER_BUTTON = "block rounded-full px-3.5 py-2 text-center text-[13px] font-bold @md:shrink-0";

function SellerEntry() {
  const { t } = useTranslation();
  const me = trpc.inventory.me.useQuery(undefined, { staleTime: 10 * 60 * 1000, retry: false });
  /* An administrator on a device not yet authorised is still taken to the
     admin portal, which is where the device is authorised. */
  const seller = Boolean(me.data && (me.data.kind !== "customer" || adminHeldBack(me.data)));
  const store = trpc.inventory.myStore.useQuery(undefined, { enabled: me.data?.kind === "vendor", staleTime: 10 * 60 * 1000, retry: false });
  /* The portal is on its own address, not the shop's (`usePortalDoor`). */
  const door = usePortalDoor();
  const side = portalSideFor(me.data) ?? "vendor";
  /* A delivery company's driver is offered NetLet Delivery (delivery.netlet.net). */
  const driver = me.data?.kind === "courier";
  if (me.isPending) return null;
  const className = `${PANEL} @container block p-4 hover:bg-[#f0f2f5] sm:p-5`;
  const inside = (
    <span className={OFFER_LAYOUT}>
      <span className="flex min-w-0 flex-1 items-center gap-4">
        <span aria-hidden className="grid size-12 shrink-0 place-items-center rounded-full bg-[#eef2f8] text-[#0a285a]">
          <Store className="size-6" />
        </span>
        <span className="min-w-0 flex-1">
          <span className="block text-[16px] font-bold text-[#0a285a]">{t(driver ? "header.menuDelivery" : seller ? "seller.cardTitle" : "seller.becomeTitle")}</span>
          <span className="mt-0.5 block text-[13px] leading-5 ink-muted">
            {driver
              ? t("account.deliveryCardBody")
              : seller
                ? t("seller.cardBody", { store: store.data?.name ? `\u2068${store.data.name}\u2069` : t("account.sellerPlatform") })
                : t("seller.becomeBody")}
          </span>
        </span>
      </span>
      <span className={`${OFFER_BUTTON} bg-[#0a285a] text-white`}>{t(driver ? "account.deliveryOpen" : seller ? "seller.open" : "seller.become")}</span>
    </span>
  );
  return seller
    ? <a href={door.href(side)} onClick={event => door.open(event, side)} className={className}>{inside}</a>
    : <Link href="/sell" className={className}>{inside}</Link>;
}

/** One section: its icon, its name, what is waiting there or what it is set to, and the way in. */
function RowLink({ row, waiting, value = null }: { row: Row; waiting: string | null; value?: string | null }) {
  const { t } = useTranslation();
  const Icon = row.icon;
  return (
    <Link href={row.href ?? `/account/${row.id}`} className="-mx-5 flex min-h-[64px] items-center gap-3.5 px-5 hover:bg-[#f0f2f5]">
      <Icon className={ICON} strokeWidth={1.75} aria-hidden />
      <span className="min-w-0 flex-1 text-[16px] font-medium text-[#1f2a44]">{t(row.label)}</span>
      {waiting ? <span className="shrink-0 rounded-full bg-[#f2683a] px-2 py-0.5 text-[12px] font-bold text-[#0a285a]">{waiting}</span> : null}
      {value ? <span className="shrink-0 text-[14px] ink-muted">{value}</span> : null}
      <ChevronRight className={CHEVRON} aria-hidden />
    </Link>
  );
}

/**
 * Who is signed in, and the whole card one link to "Your profile", on the
 * owner's word ("when I tap anywhere on this, it should open the your
 * profile page"): the photo, the name, the email, the phone and the pencil.
 * The pencil and "Add a phone number" were two links to the same page inside
 * a card that did nothing between them; a link inside a link is not HTML, so
 * those two are words in the one link now. Its name is what it says, then
 * "Edit your details" (the pencil's name before), so a voice that reads the
 * name aloud starts with the words on the card.
 */
/**
 * What the "Saved items and wishlists" tile shows: the hearts, Saved first and
 * then the wishlists (`heartedIds`). It read Saved alone, so a shopper whose
 * hearts all went to a list was told "Nothing saved yet" under the tile's own
 * name. While the lists are first read the tile is its outline, and a list
 * that could not be read is said, never "nothing saved".
 */
export function savedTile({ heartedIds, savedUnread, wishedUnread, wishedReading }: {
  heartedIds: string[];
  savedUnread: boolean;
  wishedUnread: boolean;
  wishedReading: boolean;
}) {
  return { ids: heartedIds.slice(0, 4), reading: wishedReading, unread: savedUnread || wishedUnread };
}

export function ProfileCard({ user, phone, phoneRead }: {
  user: User;
  /** The phone the driver calls, from the profile's own details. */
  phone: string | null;
  /** Whether those details have been read: until they are, "Add a phone
   *  number" is not said over a number the account may hold. */
  phoneRead: boolean;
}) {
  const { t } = useTranslation();
  return (
    <section aria-label={t("account.yourWay")}>
      <Link
        href="/account/details"
        onClick={() => pressHaptic()}
        data-testid="profile-card"
        className={`${PANEL} flex items-center gap-4 p-4 hover:bg-[#f0f2f5] sm:p-5`}
      >
        {/* The photo the shopper chose, or the default avatar (`ProfileAvatar`). */}
        <ProfileAvatar size="size-16" />
        <span className="min-w-0 flex-1">
          {/* Wraps rather than truncating: cut on an Arabic page, a Latin
              name lost its first letters, and it is what somebody reads to be
              sure the account is theirs. */}
          <span className="block text-[18px] font-bold leading-snug text-[#0a285a] [overflow-wrap:anywhere]">
            <bdi>{user.name?.trim() || t("account.noName")}</bdi>
          </span>
          {/* The email, or for an account made with a phone, the number. */}
          <span className="mt-0.5 block truncate text-[14px] ink-muted"><bdi dir="ltr">{user.email ?? (user.phone ? shownPhone(user.phone) : "")}</bdi></span>
          {/* The phone the driver calls, or a line saying to add one, which
              the card's own press does. */}
          {phone ? (
            <span className="mt-0.5 block truncate text-[14px] ink-muted"><bdi dir="ltr">{formatPhone(phone).startsWith("+") ? formatPhone(phone) : `+965 ${formatPhone(phone)}`}</bdi></span>
          ) : phoneRead ? (
            <span className="mt-0.5 inline-block text-[14px] font-semibold text-[#0a285a] underline underline-offset-2">{t("account.addPhone")}</span>
          ) : (
            /* The line's room while the details are read: it arrived with them
               and pushed everything under the card down. */
            <span aria-hidden="true" className="mt-0.5 block text-[14px] invisible">&nbsp;</span>
          )}
        </span>
        {/* The pencil says what a press does; the card is the link. */}
        <span aria-hidden className="grid size-12 shrink-0 place-items-center rounded-full border-2 border-[#0a285a]/70 text-[#0a285a]">
          <Pencil className="size-5" />
        </span>
        <span className="sr-only">{t("account.editDetails")}</span>
      </Link>
    </section>
  );
}

/**
 * A tile with a title and the last few pictures of what is in it — orders,
 * saved or frequently bought things — or a line saying there is nothing yet;
 * or a body of its own (the points' coin and balance) in the same place.
 */
export function PreviewTile({ href, title, photos, loading, failed = null, empty, emptyIcon: EmptyIcon, waiting, body: own, label }: {
  href: string;
  title: string;
  photos: (string | null)[];
  loading: boolean;
  /** Its read did not come back: said as that, never as the empty line. */
  failed?: string | null;
  empty: string;
  /** Drawn over the empty line where the tile has the room, a wide screen's
   *  row of four: the line alone read as a blank grey box there. */
  emptyIcon?: ComponentType<{ className?: string; strokeWidth?: number }>;
  waiting: string | null;
  body?: ReactNode;
  /** The link's name when its body is drawn for the eye alone. */
  label?: string;
}) {
  let body: ReactNode;
  if (own) {
    body = own;
  } else if (photos.length) {
    body = (
      <div aria-hidden className="mt-3 flex">
        {photos.map((photo, index) => (
          <Thumb
            key={`${photo}-${index}`}
            src={photo}
            alt=""
            className="-me-[5.3%] aspect-[3/4] w-[29%] min-w-0 rounded-xl border-2 border-white bg-[#f4f6f9] object-contain last:me-0"
            icon={<PackageSearch className="size-4" />}
          />
        ))}
      </div>
    );
  } else if (loading) {
    /* Every body is the pictures' height (each 29% of the tile at 3:4, so
       29/75 of it): a shorter outline grew the tile, and the page under it,
       as the pictures came. */
    body = <div aria-hidden className="mt-3 aspect-[75/29] animate-pulse rounded-xl bg-[#f1f2f6]" />;
  } else if (failed) {
    body = <p className="mt-3 flex aspect-[75/29] items-center rounded-xl bg-[#f4f6f9] px-3 text-[13px] leading-snug ink-muted">{failed}</p>;
  } else {
    body = (
      <p className="mt-3 flex aspect-[75/29] items-center rounded-xl bg-[#f4f6f9] px-3 text-[13px] leading-snug ink-muted lg:flex-col lg:justify-center lg:gap-1.5 lg:text-center">
        {EmptyIcon ? <span aria-hidden className="hidden lg:block"><EmptyIcon className="size-5 text-[#8a97ab]" strokeWidth={1.75} /></span> : null}
        <span>{empty}</span>
      </p>
    );
  }
  return (
    // Four tiles in two rows, every one the height of the tallest: a title
    // that wraps on a narrow phone ("Frequently bought" at 320) makes its row
    // no taller than the other, and the pictures sit on one line at the foot.
    <Link href={href} aria-label={label} className={`${PANEL} flex flex-col p-3.5 hover:bg-[#f0f2f5] sm:p-4`}>
      <span className="flex flex-wrap items-center gap-x-2 gap-y-1">
        <span className="text-[15px] font-bold leading-snug text-[#0a285a] min-[360px]:text-[16px] sm:text-[17px]">{title}</span>
        {waiting ? <span className="rounded-full bg-[#f2683a] px-2 py-0.5 text-[12px] font-bold text-[#0a285a]">{waiting}</span> : null}
      </span>
      <div className="mt-auto">{body}</div>
    </Link>
  );
}
