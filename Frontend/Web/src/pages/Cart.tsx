/**
 * `/cart`: the bag as a page.
 *
 * The bag was only ever a drawer, so `/cart` answered 404 — nothing could link
 * to it, and on a phone Back from the drawer left the shop rather than closing
 * it. The page draws the drawer's own parts (`BagLines`, `BagSummary`), so the
 * two cannot disagree about a bag: the lines on one side, by store, and on a
 * wide screen the summary beside them where it stays in view down a long bag.
 * The phone's Cart tab opens this; the wide header's cart button keeps the
 * drawer, which is quicker over a page somebody is in the middle of.
 *
 * **It asks where the order is going, on the owner's word** — checkout only
 * confirms it. The first card is the address (`DeliveryAddressCard`): the one
 * in use with Change, or the question, and Checkout pressed without one opens
 * the address book first and goes on once one is chosen. The heart to Saved
 * items is at the end of the title's line. Under Checkout, what was saved
 * for later (`SavedForLater`), each with a way back in; every line has a menu
 * (`LineMenu`) that puts it there.
 *
 * On a phone the summary comes after the lines, so with three things in the
 * bag Checkout started below the screen, under the tab bar. While it is still
 * below, the total and Checkout float over the tab bar (`PhoneActionBar`), and
 * they leave as the page's own button comes up to meet them.
 *
 * **Every width draws the phone's page, in the middle of the screen, on the
 * owner's word** — the account's rule (`COLUMN`). A wide screen spread the
 * bag from the logo's line to the edge with its title alone over it, and
 * nothing saying where it was going: the old page beside the phone's new one.
 * It is the same title, address and store cards now, centred; from `lg` the summary
 * stands beside the lines rather than under them, so Checkout stays on the
 * screen down a long bag, and the two together are as wide as the account's
 * column plus the summary.
 *
 * **Its search searches the bag, on the owner's word** ("the search bar should
 * only search for what's in the specific page … cart"): the header's field
 * reads "Search your cart" on a wide screen, and a phone, which has no header
 * here, draws the same field under the title (`PageSearch.tsx`). Typing leaves
 * the lines whose name, option or store answer every word (`textsMatch`) and
 * says how many; the summary is still the whole bag's, since what is chosen
 * for checkout does not change because somebody looked for one line.
 */
import { BagLines, BagSettling, BagSummary } from "@/components/cart/BagDrawer";
import { BagUnread } from "@/components/cart/BagUnread";
import { DeliveryAddressCard, useDeliveryAddress } from "@/components/cart/DeliveryAddressCard";
import { SavedForLater } from "@/components/cart/SavedForLater";
import { RecentlyViewedRail } from "@/components/home/RecentlyViewedRail";
import { toastHeart } from "@/lib/heartToast";
import { lazyPage } from "@/lib/lazyPage";
import { AwaitingPayment } from "@/components/cart/AwaitingPayment";
import { BUTTON_PRIMARY, CARD, EmptyState, PageBody, PageHeading } from "@/components/layout/Page";
import { PhoneActionBar, TAB_BAR_REACH } from "@/components/layout/PhoneActionBar";
import { PageSearchField, PageSearchMissed, useHeaderDrawn, usePageTerm } from "@/components/layout/PageSearch";
import { usePageChrome } from "@/components/layout/StorefrontShell";
import { textsMatch } from "@shared/commerce/search";
import { isolate } from "@/lib/isolate";
import type { CartItem, Product } from "@shared/commerce/types";
import { CountBadge } from "@/components/ui/CountBadge";
import { useCart } from "@/contexts/CartContext";
import { useCustomer } from "@/contexts/CustomerContext";
import { useAuth } from "@/hooks/useAuth";
import { useBeyondScreen } from "@/hooks/useBeyondScreen";
import { useMediaQuery } from "@/hooks/useMediaQuery";
import { usePageMeta } from "@/hooks/usePageMeta";
import { useMoney, useTranslation } from "@/hooks/useTranslation";
import { trpc } from "@/lib/trpc";
import { formatPhone } from "@shared/commerce/wishlist";
import { privatePageMeta } from "@shared/seo";
import { ArrowRight, Heart, ShoppingBag } from "lucide-react";
import { Suspense, useEffect, useRef, useState } from "react";
import { Link } from "wouter";

const QuickView = lazyPage(async () => ({ default: (await import("@/components/product/QuickView")).QuickView }));

/* The phone's column, centred: the account's width until there is room for the
   summary beside the lines. */
const COLUMN = "mx-auto w-full max-w-2xl lg:max-w-5xl";

export default function Cart() {
  const { t } = useTranslation();
  const money = useMoney();
  const { cart, settling, unread, proceedToCheckout, forgetChoice } = useCart();
  const { user, isAuthenticated } = useAuth();
  usePageMeta(privatePageMeta(t("cart.title")));
  const items = cart?.items.length ?? 0;
  /* The bag searches itself while there is something in it. */
  usePageChrome({ pageSearch: items ? { placeholder: "search.inCart" } : null });
  const term = usePageTerm();
  const headerDrawn = useHeaderDrawn();
  const matches = term
    ? (item: CartItem) => textsMatch([item.productTitle, item.productTitleAr, item.variantTitle, item.bundleName, item.vendor?.name, item.vendor?.nameAr], term)
    : undefined;
  const found = matches && cart ? cart.items.filter(matches).length : null;
  /* No circles to choose lines, on the owner's word: the cart checks out all
     of it, so a line Buy now left out comes back as the page opens. */
  useEffect(() => { forgetChoice(); }, [forgetChoice]);
  const chosenCount = cart ? cart.chosenCount ?? cart.itemCount : 0;
  const [checkoutRef, checkoutBelow] = useBeyondScreen("bottom", TAB_BAR_REACH);
  /* The floating bar is a phone's alone (`lg:hidden`), and so is standing in for it. */
  const wide = useMediaQuery("(min-width: 1024px)");
  const delivery = useDeliveryAddress();
  const details = trpc.customer.details.get.useQuery(undefined, { enabled: isAuthenticated, staleTime: 60_000 });

  /*
   * Checkout asks where first. A signed-in shopper with no address in use is
   * shown the address book on the press, and goes on to checkout as soon as
   * one is chosen — waiting a moment for the book to answer, since a new
   * address is saved and then read back. Closing the book without choosing
   * stays on the cart.
   */
  const [addressOpen, setAddressOpen] = useState(false);
  const [continuing, setContinuing] = useState(false);
  const giveUp = useRef<number | null>(null);
  const goToCheckout = () => {
    if (delivery.isAuthenticated && delivery.loaded && !delivery.address) {
      setContinuing(true);
      setAddressOpen(true);
      return;
    }
    proceedToCheckout();
  };
  const closeAddress = () => {
    setAddressOpen(false);
    if (giveUp.current) window.clearTimeout(giveUp.current);
    giveUp.current = window.setTimeout(() => setContinuing(false), 3000);
  };
  useEffect(() => {
    if (!continuing || addressOpen || !delivery.address) return;
    setContinuing(false);
    proceedToCheckout();
  }, [continuing, addressOpen, delivery.address, proceedToCheckout]);
  useEffect(() => () => { if (giveUp.current) window.clearTimeout(giveUp.current); }, []);

  return (
    <PageBody>
      <div data-cart-column className={COLUMN}>
        <PageHeading
          title={t("cart.title")}
          note={items && cart ? t("cart.itemCount", { count: cart.itemCount }) : undefined}
          actions={<SavedLink />}
        />
        {items && !headerDrawn ? <PageSearchField setup={{ placeholder: "search.inCart" }} className="mb-3" /> : null}
        {!items && settling ? (
          <BagSettling />
        ) : !items && unread ? (
          <BagUnread heading="h2" />
        ) : !items ? (
          <>
            <AwaitingPayment className="mb-4" />
            <EmptyState icon={<ShoppingBag className="size-6" />} title={t("cart.empty")} note={t("cart.emptyNote")}>
              <Link href="/" className={BUTTON_PRIMARY}>{t("cart.keepBrowsing")}</Link>
            </EmptyState>
            <SavedForLater className="mt-6" />
            <ViewedOnEmptyBag />
          </>
        ) : (
          <div className="grid items-start gap-3 lg:grid-cols-[minmax(0,1fr)_340px] lg:gap-5">
            <div className="min-w-0 space-y-3">
              <AwaitingPayment />
              <DeliveryAddressCard
                open={addressOpen}
                onOpen={() => setAddressOpen(true)}
                onClose={closeAddress}
                accountName={user?.name}
                accountPhone={details.data?.phone ? formatPhone(details.data.phone) : null}
              />
              {found !== null ? (
                <p role="status" className="px-1 text-[14px] font-semibold text-[#0a285a] [overflow-wrap:anywhere]">{t("cart.searchShown", { term: isolate(term), count: found })}</p>
              ) : null}
              {found === 0 ? <PageSearchMissed term={term} shopWide={false} /> : <BagLines layout="page" matches={matches} />}
            </div>
            <aside aria-label={t("checkout.orderSummary")} className={`${CARD} p-4 sm:p-6 lg:sticky lg:top-[92px]`}><BagSummary checkoutRef={checkoutRef} heading onCheckout={goToCheckout} standIn={checkoutBelow && !wide} /></aside>
            {/* Under Checkout, on the owner's word — on a phone after the
                summary, on a wide screen under both columns — so the bag and
                what it costs come first. It sat directly under the lines. */}
            {term ? null : <SavedForLater className="min-w-0 pt-3 lg:col-span-2" />}
          </div>
        )}
      </div>
      {items && cart ? (
        <PhoneActionBar shown={checkoutBelow} label={t("cart.bar")}>
          {/* What the bag comes to, and Checkout counting it. */}
          <div className="flex items-center gap-1 min-[360px]:gap-2">
            <div className="min-w-0 flex-1 px-2.5 text-start">
              <p className="text-[12px] font-semibold leading-4 ink-muted">{t("cart.total")}</p>
              {/* Never cut (the product page's bar's rule): short of room it
                  breaks between the figure and the currency. */}
              <p className="text-[16px] font-extrabold leading-tight text-[#0a285a]">{money(cart.total).replace(/[\u00a0\u202f]/g, " ")}</p>
            </div>
            <button type="button" onClick={chosenCount ? goToCheckout : undefined} aria-disabled={!chosenCount || undefined} className={`glass glass-accent flex h-11 shrink-0 items-center justify-center gap-1.5 rounded-xl px-3 text-[14px] font-bold min-[360px]:px-4 ${chosenCount ? "" : "opacity-50"}`}>
              {t("cart.checkoutCount", { count: chosenCount })} <ArrowRight className="size-4 rtl:-scale-x-100" aria-hidden />
            </button>
          </div>
        </PhoneActionBar>
      ) : null}
    </PageBody>
  );
}

/**
 * What this device looked at lately, under an empty bag: the home page's own
 * Previously viewed, as the apps' empty bags offer it, so the page has more on
 * it than a way back to the front door. Nothing at all with no history.
 */
function ViewedOnEmptyBag() {
  const { t } = useTranslation();
  const { heartedIds, toggleSaved } = useCustomer();
  const [quick, setQuick] = useState<Product | null>(null);
  const [used, setUsed] = useState(false);
  if (quick && !used) setUsed(true);
  return (
    <>
      <RecentlyViewedRail inset saved={heartedIds} onSave={(id, title) => toastHeart(toggleSaved(id), title, t)} onQuickView={setQuick} />
      {used ? <Suspense fallback={null}><QuickView product={quick} onClose={() => setQuick(null)} /></Suspense> : null}
    </>
  );
}

/**
 * Saved items, at the end of the title's line, counted: the hearts, where
 * somebody keeps what they decided not to buy yet — the header's heart, on the
 * owner's word. The wishlists are a row of the account page.
 */
function SavedLink() {
  const { t } = useTranslation();
  const { savedIds } = useCustomer();
  const name = t("header.savedItems", { count: savedIds.length });
  return (
    <Link
      href="/saved"
      aria-label={name}
      title={name}
      className="pressable relative grid size-11 shrink-0 place-items-center rounded-full bg-white text-[#0a285a] shadow-[0_1px_4px_rgba(10,40,90,.12)] hover:bg-[#f0f2f5]"
    >
      <Heart className="size-5" aria-hidden />
      <CountBadge value={savedIds.length} className="absolute -end-1.5 -top-1.5" />
    </Link>
  );
}
