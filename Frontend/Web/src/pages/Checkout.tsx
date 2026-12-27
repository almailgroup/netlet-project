/**
 * Checkout: what is coming, a code, how it is paid, then place it.
 *
 * **It confirms; it does not ask.** On the owner's word ("in the checkout page
 * you should only confirm your details — your location and your preferred
 * payment method — and then you can place order") the long form went: the
 * governorate, area, block, street, house, name, number and map were typed
 * here on every order. **And where it goes is the cart's alone**, on the
 * owner's word ("remove the Deliver to and Deliver this elsewhere options from
 * the checkout page entirely"): the address in use is chosen on the cart's
 * first card and each line's own on its delivery button (`LineDestination`),
 * so this page draws neither. An order with nowhere to go — Buy now comes
 * here without passing the cart — says so under Place order, and the press
 * opens the address book. What is left is one column of cards: what is coming
 * from each store and when, a code (open, right before paying), how it is
 * paid, and the total with Place order — on a phone the total and Place order
 * also float at the foot while the summary's own button is below the screen.
 *
 * **Cash on delivery is the one method that pays, and the others are drawn as
 * coming**, on the owner's word ("for now add multiple payment methods as a
 * mockup design"). KNET, a card and Apple Pay are choices that cannot be
 * chosen yet, each saying so beside its name, so the page shows what paying
 * will look like without a press on one leading anywhere: a payment button
 * that does nothing is the dead-control rule on the page where it costs most.
 * When a card service is integrated (3.2.1) they become real choices here.
 *
 * Each store's parcel says when it comes — the seller's own band
 * (`deliverySpeed` on the line, `arrivalFor`), and nothing when the seller
 * stated none, since NetLet does not promise for a seller.
 *
 * **Place order asks before it places, and the shopper stays here**, on the
 * owner's word ("it should ask you for confirmation … you should either
 * confirm your purchase or back out. But it should stay in the checkout
 * page"): it opens "Confirm your order" (`ConfirmOrderDialog`) over the page,
 * and only its Confirm order places anything. The order placed is then said
 * over the page too (`OrderPlaced`), with an animation and a sound, and the
 * shopper leaves by their own press — it used to jump straight to the order.
 */
import { lineTitle, storeName } from "@/lib/lineTitle";
import type { StoreMethod } from "@shared/commerce/storePayments";
import { useCart } from "@/contexts/CartContext";
import { Thumb } from "@/components/product/Thumb";
import { usePageMeta } from "@/hooks/usePageMeta";
import { privatePageMeta } from "@shared/seo";
import { useCustomer } from "@/contexts/CustomerContext";
import { BareHeader } from "@/components/layout/BareHeader";
import { BUTTON_PLAIN, BUTTON_PRIMARY, CARD, EmptyState, PAGE_SPACE, PageHeading } from "@/components/layout/Page";
import { emptiedNoteKey, placeFailure } from "@/lib/placeOutcome";
import { chosenWay, payWays, type PayWay } from "@/lib/payChoice";
import { METHOD_NAME } from "@/components/account/OrderHandover";
import { isOnlineMethod } from "@shared/commerce/onlinePayment";
import { PAYMENT_HOLD_MINUTES } from "@shared/commerce/onlineOrder";
import { PhoneActionBar } from "@/components/layout/PhoneActionBar";
import { DeliveryZoneDialog, useDeliveryAddress } from "@/components/cart/DeliveryAddressCard";
import { useBeyondScreen } from "@/hooks/useBeyondScreen";
import { useEverOpened } from "@/hooks/usePresence";
import { SHOP_TIME_ZONE } from "@/hooks/useDateFormat";
import { useMoney, useTranslation } from "@/hooks/useTranslation";
import { isMessageKey, type MessageKey } from "@shared/i18n/dictionary";
import { formatPhone, normalisePhone } from "@shared/commerce/wishlist";
import { useAuth } from "@/hooks/useAuth";
import { sharerIdFromCode } from "@shared/commerce/affiliate";
import { trpc } from "@/lib/trpc";
import { Suspense, useEffect, useRef, useState, type ReactNode } from "react";
import { useDisplayCurrency } from "@/hooks/useDisplayCurrency";
import { formatMoney } from "@/lib/format";
import { convertFromDinars } from "@shared/commerce/currency";
import AuthDialog from "@/components/auth/AuthDialog";
import { addressToUse, readLastAddressId, rememberAddress } from "@/lib/lastAddress";
import { ConfirmOrderDialog } from "@/components/checkout/ConfirmOrder";
import { usePressGate } from "@/hooks/usePressGate";
import { OrderPlaced } from "@/components/checkout/OrderPlaced";
import { playOrderChime, primeOrderChime } from "@/lib/orderChime";
import { heldClaims } from "@/lib/giftClaims";
import { productLinks } from "@/lib/referral";
import { BagSavings, useSavingsBill } from "@/components/cart/BagSavings";
import { BagUnread } from "@/components/cart/BagUnread";
import { LineCode } from "@/components/checkout/LineCode";
import { subtractMoney } from "@shared/money";
import { rateLabel } from "@shared/commerce/tax";
import { pressHaptic, refusedHaptic, successHaptic } from "@/lib/haptics";
import { bagGroups, type BagGroup } from "@/lib/bagGroups";
import { storeDeliveryOf } from "@/components/cart/StoreDelivery";
import { useSlotWords } from "@/hooks/useSlotWords";
import { Link, useLocation } from "wouter";
import { toast } from "sonner";
import { Info, LoaderCircle, PackageCheck, RotateCcw, ShoppingBag, Store, Truck, Wallet } from "lucide-react";
import { paymentFace, RoundFace, RoundLabel, type PaymentMark } from "@/components/checkout/RoundChoice";
import { useReturnWindow } from "@/hooks/useReturnWindow";
import { cleanParts, hasParts, missingParts, partsProblems } from "@shared/commerce/kuwaitAddress";
import { addressLineIn, addressLineOf } from "@shared/commerce/addresses";
import { arrivalFor, isDeliverySpeed, slowestSpeed, type DeliverySpeed } from "@shared/commerce/deliverySpeed";
import type { CartItem } from "@shared/commerce/types";
import { isDefaultVariantTitle } from "@shared/commerce/fromInventory";
import { shortLines } from "@shared/commerce/typedQuantity";

const fieldClass = "h-11 w-full rounded-xl border border-[#d5dfeb] bg-white px-3 text-[15px] outline-none transition-shadow focus:border-[#0a285a] focus:shadow-[0_0_0_3px_rgba(10,40,90,.12)]";

export default function Checkout() {
  const { cart, refreshCart, settling, unread, syncing, skip, forgetChoice, quotedTotal } = useCart();
  const { t, locale, isArabic } = useTranslation();
  usePageMeta(privatePageMeta(t("checkout.heading")));
  const returnDays = useReturnWindow();
  const money = useMoney();
  const reading = useDisplayCurrency();
  /* The lines ticked in the cart (`cartChoice.ts`): what this order is of.
     The rest wait in the bag. */
  const items = (cart?.items ?? []).filter(item => item.chosen !== false);
  const chosenCount = cart ? cart.chosenCount ?? cart.itemCount : 0;
  const subtotal = cart?.subtotal ?? { amount: "0", currencyCode: "KWD" };
  const { isAuthenticated, user, loading: sessionLoading } = useAuth();
  const { setDeliveryZoneId } = useCustomer();
  const [, navigate] = useLocation();
  const [authOpen, setAuthOpen] = useState(false);
  const [addressOpen, setAddressOpen] = useState(false);
  const addressUsed = useEverOpened(addressOpen);

  /* The address in use — the cart's, the header's — and the number on "Your
     profile" for a saved address that carries none. */
  const delivery = useDeliveryAddress();
  const address = delivery.address;
  const details = trpc.customer.details.get.useQuery(undefined, { enabled: isAuthenticated, staleTime: 60_000 });
  const accountPhone = details.data?.phone ? formatPhone(details.data.phone) : "";

  /* How it is paid (`lib/payChoice.ts`): the shopper's press, else the
     account's default, else the first way this basket can use now. */
  const defaults = trpc.customer.defaults.get.useQuery(undefined, { enabled: isAuthenticated, staleTime: 60_000, retry: false });
  const [pickedWay, setPickedWay] = useState<StoreMethod | null>(null);
  const ways = payWays({ codAvailable: cart?.cod.available !== false, shared: cart?.payments?.shared, online: cart?.payments?.online });
  const way = chosenWay(ways, pickedWay, defaults.data?.payment);
  const onlineWay = isOnlineMethod(way) ? way : null;

  /*
   * A book with no address in the area in use — the area chosen as a guest,
   * say — starts from the address used last here, else the first, as the
   * old checkout did, and the area follows it: an order needs a door, and
   * this is the one the shopper picked most recently.
   */
  const adopted = useRef(false);
  useEffect(() => {
    if (adopted.current || !delivery.loaded || address || !delivery.book.length) return;
    adopted.current = true;
    const choice = addressToUse(delivery.book, readLastAddressId());
    if (choice?.governorate) {
      setDeliveryZoneId(choice.governorate);
      rememberAddress(choice.id);
    }
  }, [address, delivery.book, delivery.loaded, setDeliveryZoneId]);

  /* The driver's number: the address's, else the account's, else typed here. */
  const [typedPhone, setTypedPhone] = useState("");
  const savedPhone = address?.contactPhone?.trim() || accountPhone;
  const askPhone = Boolean(isAuthenticated && address && !savedPhone);
  const phone = savedPhone || typedPhone.trim();
  const contactName = address?.contactName?.trim() || user?.name?.trim() || "";
  const parts = address?.parts ?? {};

  /*
   * The first thing in NetLet that creates a real order. It is possible only
   * because cash needs no provider: nothing is authorised or captured, so the
   * order is written `pending_payment` and stays there until a seller records
   * that the driver collected.
   */
  const utils = trpc.useUtils();
  /* "Confirm your order" is open, holding the total it showed; then the
     order placed, said over the page until the shopper leaves it. */
  const [confirming, setConfirming] = useState<{ total: string } | null>(null);
  const [placed, setPlaced] = useState<{ reference: string; total: string } | null>(null);
  /* An order to be paid online exists and the page is on its way to pay for
     it: the emptied bag behind it is not an empty checkout. */
  const [leaving, setLeaving] = useState(false);
  const placeGate = usePressGate();
  const place = trpc.orders.place.useMutation({
    onSuccess: reply => {
      if (reply.awaitsPayment) {
        /* Not placed until it is paid: no tick and no sound yet. */
        setLeaving(true);
        navigate(`/pay/${encodeURIComponent(reply.reference)}?go=${onlineWay ?? "1"}`);
      } else {
        setPlaced({ reference: reply.reference, total: confirming?.total ?? totalText ?? "" });
        successHaptic();
        void playOrderChime();
      }
      setConfirming(null);
      /* The basket has become the order, so the drawer's copy of it is stale —
         and the drawer's copy is the context's own, which an invalidated query
         does not reach. */
      void utils.commerce.cart.get.invalidate();
      void utils.orders.list.invalidate();
      /* Points spent on it are gone from the Wallet and the next checkout. */
      void utils.rewards.mine.invalidate();
      /* What was left in the bag is chosen again, for the next order. */
      forgetChoice();
      void refreshCart();
    },
    onError: error => {
      /* Back to the page, whose own line says what stands in the way now. */
      setConfirming(null);
      refusedHaptic();
      /* The server's own refusal says the order was not placed. No answer at
         all — a dropped connection, the client's deadline, a fault — may be
         an order placed and its answer lost, so it is never said as "could
         not be placed" (`lib/placeOutcome.ts`). */
      toast.error(isMessageKey(error.message)
        ? t(error.message)
        : t(placeFailure(error) === "refused" ? "checkout.placeFailed" : "checkout.unconfirmed"));
      /* A refusal is nearly always the bag having moved under the page — sold
         out, a code that stopped, the same bag ordered in another tab
         (`order.cartChanged`) — so the bag is read again, and the orders with
         it, since the sentence may be sending the shopper to them. */
      void refreshCart();
      void utils.orders.list.invalidate();
    },
  });

  /*
   * Why Place order cannot be pressed yet, first reason first, said under the
   * button — a greyed button with no sentence beside it leaves somebody
   * looking for what it wants — and a press on the sentence goes to the fix.
   */
  const blocker: MessageKey | null = !isAuthenticated
    ? null /* said by the sign-in card */
    /* Said rather than a greyed Place order with no sentence beside it. */
    : delivery.failed ? "delivery.loadFailed"
    : settling || !delivery.loaded ? null
    : !items.length ? (cart?.items.length ? "order.nothingChosen" : "checkout.needItems")
    : shortLines(items).size ? "checkout.needFewer"
    : items.some(item => item.codeProblem) ? "checkout.codeProblem"
    /* A day chosen in the cart that is no longer offered (0085): said, never moved. */
    : cart?.slotsReady && cart.stores?.some(store => store.slotState === "gone" && items.some(item => item.vendor?.id === store.vendorId)) ? "checkout.slotGone"
    : !way ? (cart?.cod.available === false && !cart.payments?.online ? "checkout.needCod" : "checkout.needWay")
    : !address ? "checkout.needAddressChoice"
    : !addressLineOf(address) ? "checkout.needAddress"
    : hasParts(parts) && missingParts(parts).length ? "address.needsParts"
    : hasParts(parts) && partsProblems(parts).length ? partsProblems(parts)[0]
    : !phone ? "checkout.needPhone"
    : !normalisePhone(phone) ? "checkout.badPhone"
    : null;
  const canPlace = Boolean(isAuthenticated && !settling && !syncing && !blocker && cart?.id && items.length && way && address);
  const fixBlocker = () => {
    if (!blocker) return;
    if ((blocker === "checkout.needPhone" || blocker === "checkout.badPhone") && askPhone) {
      const field = document.getElementById("checkout-phone");
      field?.scrollIntoView({ block: "center", behavior: window.matchMedia("(prefers-reduced-motion: reduce)").matches ? "instant" : "smooth" });
      field?.focus({ preventScroll: true });
      return;
    }
    if (blocker === "checkout.needCod" || blocker === "checkout.needWay" || blocker === "checkout.needItems") return;
    if (blocker === "delivery.loadFailed") {
      delivery.retry();
      return;
    }
    /* A product's code that no longer applies is removed on its own line. */
    if (blocker === "checkout.codeProblem") {
      const line = items.find(item => item.codeProblem);
      const row = line ? document.getElementById(`line-code-${line.lineId}`) : null;
      row?.scrollIntoView({ block: "center", behavior: window.matchMedia("(prefers-reduced-motion: reduce)").matches ? "instant" : "smooth" });
      row?.querySelector<HTMLButtonElement>("button")?.focus({ preventScroll: true });
      return;
    }
    /* The quantity is changed where the stepper is, and the choice where the circles are. */
    if (blocker === "checkout.needFewer" || blocker === "order.nothingChosen" || blocker === "checkout.slotGone") {
      navigate("/cart");
      return;
    }
    setAddressOpen(true);
  };
  const fixable = Boolean(blocker && blocker !== "checkout.needCod" && blocker !== "checkout.needWay" && blocker !== "checkout.needItems");

  /*
   * A discount code, a gift card and points (3.2.3, 3.1.15), each its own
   * row (`BagSavings`) — here and not in the cart, on the owner's word. **Right
   * before the ways to pay, each folded until pressed.** `useSavingsBill` is the arithmetic, the
   * order writer's own `settle`.
   */
  const bill = useSavingsBill();
  /* Whose links the bag's products came through (3.7), said before paying:
     paid promotion is disclosed to the shopper it reaches. Only a member
     whose link earns on it is named, and never this shopper's own. */
  const [links] = useState(() => productLinks());
  const linkCodes = [...new Set(links
    .filter(link => items.some(line => line.productId === link.productId))
    .map(link => link.code))]
    .filter(code => !user || sharerIdFromCode(code) !== user.id);
  const via = trpc.affiliates.sharers.useQuery({ codes: linkCodes }, { enabled: linkCodes.length > 0, retry: false, staleTime: 5 * 60_000 });
  const sharerNames = (via.data ?? []).map(sharer => sharer.displayName);
  const payable = { amount: bill.payable, currencyCode: "KWD" };

  /* Place order asks first; nothing is placed until Confirm order. */
  const placeNow = () => {
    if (!canPlace || !totalText) return;
    pressHaptic();
    setConfirming({ total: totalText });
  };
  const confirmPlace = () => {
    /* `isPending` arrives a moment after the press: a double-click sent the
       order twice, and the second press's refusal was said over the first's
       order placed. */
    if (!cart || !address || !way || !placeGate(place.isPending)) return;
    pressHaptic();
    /* In the press itself: a phone plays the sound only from inside one. */
    if (way === "cod") primeOrderChime();
    place.mutate({
      cartId: cart.id,
      /* The lines left out stay in the bag; the order is of the rest. */
      skip,
      /* The bag's total as the server last gave it to this page: an order
         whose total has moved since — a seller's new price, most often — is
         refused for the shopper to see the new one first, rather than placed
         at a figure nobody saw. The server's own words (`quotedTotal`), never
         the total drawn here, which is worked out again when lines are left
         out; and the page can be pressed only once the bag has settled. */
      expectTotal: quotedTotal ?? undefined,
      paymentMethod: way,
      contactName: contactName || null,
      contactPhone: phone || null,
      deliveryZoneId: address.governorate ?? null,
      addressLine: hasParts(parts) ? undefined : (address.addressLine ?? "").trim(),
      addressNotes: address.addressNotes?.trim() || null,
      pin: address.pin ?? null,
      addressParts: cleanParts(parts),
      usePoints: bill.usePoints,
      voucherCode: bill.voucherCode,
      giftCardCode: bill.giftCardCode,
      giftClaims: heldClaims(),
      /* Product links this browser arrived through (3.1.14, 3.7); the server
         keeps only those for products in this order, from members, and never
         the buyer's own. */
      productReferrals: links,
    });
  };

  const [placeRef, placeBelow] = useBeyondScreen("bottom");
  /* Not while somebody is typing: with the keyboard up, a bar at the foot of
     what is left of the screen sits over the field being filled in. */
  const [typing, setTyping] = useState(false);
  useEffect(() => {
    const check = () => {
      const field = document.activeElement;
      setTyping(field instanceof HTMLTextAreaElement || (field instanceof HTMLInputElement && !["checkbox", "radio", "button", "submit"].includes(field.type)));
    };
    const later = () => setTimeout(check, 0);
    document.addEventListener("focusin", check);
    document.addEventListener("focusout", later);
    return () => { document.removeEventListener("focusin", check); document.removeEventListener("focusout", later); };
  }, []);

  /* Nothing to check out: said as the cart says it, not as a form with a
     total of nothing. Not once an order is placed — the bag empties under the
     confirmation, and the page it sits over stays as it was. */
  /* The bag could not be read: not empty, and nothing to check out until it is. */
  const unreadBag = unread && !items.length && !placed && !leaving;
  const empty = !settling && !unreadBag && !items.length && !placed && !leaving && !place.isPending;
  /* After a press that failed, an emptied checkout says why it is empty: the
     cart changed under the press, or the order may have gone through and its
     answer been lost. Either way the orders are where to look. */
  const emptiedKey = emptiedNoteKey(place.error?.message ?? null, place.isError);
  const refusedNote = emptiedKey ? t(emptiedKey) : null;
  const orderedElsewhere = emptiedKey !== null;
  const placeLabel = t(place.isPending ? "checkout.placing" : "checkout.placeOrder");
  const totalText = settling ? null : money(payable);

  return (
    <div className="type-body flex min-h-screen flex-col bg-background text-[#0a285a]">
      <AuthDialog open={authOpen} onClose={() => setAuthOpen(false)} />
      <BareHeader note={<><Wallet className="size-4 ink-accent" aria-hidden /> {t(cart?.payments?.online ? "checkout.payWays" : "home.payOnDelivery")}</>} />

      <main id="main" tabIndex={-1} className={`container flex-1 outline-none ${PAGE_SPACE}`}>
        <div className="mx-auto w-full max-w-2xl lg:max-w-5xl">
          <PageHeading title={t("checkout.heading")} note={empty ? undefined : t("checkout.confirmNote")} />
          {unreadBag ? (
            <BagUnread heading="h2" />
          ) : empty ? (
            /* A press that failed and left the page empty — the same bag
               ordered in another tab a moment ago (`order.cartChanged`), or
               an order placed whose answer was lost — is said here as well
               as in its toast, which is gone in a few seconds; the sentence
               sends the shopper to their orders, so the way there leads. */
            <EmptyState icon={<ShoppingBag className="size-6" />} title={t("cart.empty")} note={refusedNote ?? t("checkout.emptyNote")}>
              {orderedElsewhere ? <Link href="/account/orders" className={BUTTON_PRIMARY}>{t("account.myOrders")}</Link> : null}
              <Link href="/" className={orderedElsewhere ? BUTTON_PLAIN : BUTTON_PRIMARY}>{t("header.continueShopping")}</Link>
            </EmptyState>
          ) : (
          <div className="grid items-start gap-3 lg:grid-cols-[minmax(0,1fr)_360px] lg:gap-5">
            <div className="min-w-0 space-y-3">
              {/* Where it goes was chosen in the cart, line by line, on the
                  owner's word, so there is no "Deliver to" here; a guest is
                  asked to sign in, and an order with nowhere to go says so
                  under Place order, whose press opens the address book. */}
              {isAuthenticated || sessionLoading ? null : <SignInCard onSignIn={() => setAuthOpen(true)} />}
              {addressUsed ? <Suspense fallback={null}><DeliveryZoneDialog open={addressOpen} onClose={() => setAddressOpen(false)} /></Suspense> : null}
              {/* A saved address with no number, on an account with none: the
                  driver has to be able to ring the door. */}
              {askPhone ? (
                <div className={`${CARD} p-4 sm:p-5`}>
                  <label htmlFor="checkout-phone" className="text-[13px] font-bold text-[#0a285a]">{t("checkout.driverPhone")}</label>
                  <input id="checkout-phone" type="tel" value={typedPhone} onChange={event => setTypedPhone(event.target.value)} placeholder="+965" dir="ltr" inputMode="tel" autoComplete="tel" enterKeyHint="done" className={`${fieldClass} mt-2`} />
                  <p className="mt-1.5 text-[12px] leading-5 ink-muted">{t("checkout.driverPhoneNote")}</p>
                </div>
              ) : null}
              <OrderItems />
              {/* A code, a gift card and points — right before the ways to
                  pay, each a round icon that opens its own box. */}
              <div className={`${CARD} p-4 sm:p-5`}>
                <BagSavings />
              </div>
              <PaymentMethods ways={ways} chosen={way} onChoose={setPickedWay} preferred={defaults.data?.payment ?? null} />
            </div>

            <aside aria-label={t("checkout.orderSummary")} aria-busy={settling || syncing} className={`${CARD} @container p-4 sm:p-5 lg:sticky lg:top-6`}>
              <h2 className="text-[17px] font-extrabold">{t("checkout.orderSummary")}</h2>
              <dl className="mt-3 space-y-2 text-[14px]">
                <Row label={<>{t("cart.subtotal")} <span className="ink-muted">({t("cart.itemCount", { count: chosenCount })})</span></>} value={settling ? null : money(subtotal)} />
                <Row label={t("cart.delivery")} value={settling ? null : cart ? (Number(cart.delivery.total.amount) > 0 ? money(cart.delivery.total) : t("cart.deliveryFree")) : null} faint={syncing} good={Boolean(cart && Number(cart.delivery.total.amount) === 0)} />
                {/* Each product's own code (0074), named, before anything paid. */}
                {items.filter(item => item.code).map(item => (
                  <Row
                    key={`code-${item.lineId}`}
                    label={<span className="flex min-w-0 flex-col"><span>{t("checkout.lineCodeRow")} <bdi dir="ltr">{item.code!.code}</bdi></span><span dir="auto" className="truncate text-[12px] ink-muted">{lineTitle(item, isArabic)}</span></span>}
                    value={`−${money(item.code!.amount)}`}
                    good
                    faint={syncing}
                  />
                ))}
                {/* Tax (0087): on the goods, after each product's own code. */}
                {/* Always a line, on the owner's word: nothing while NetLet charges none. */}
                <Row label={cart?.tax ? t("summary.tax", { rate: rateLabel(cart.tax.ratePercent) }) : t("summary.taxNone")} value={settling ? null : money(cart?.tax?.amount ?? { amount: "0", currencyCode: "KWD" })} faint={syncing} />
                {Number(bill.discountOff) > 0 ? <Row label={t("checkout.discountRow")} value={`−${money({ amount: bill.discountOff, currencyCode: "KWD" })}`} good /> : null}
                {Number(bill.pointsOff) > 0 ? <Row label={t("checkout.pointsRow")} value={`−${money({ amount: bill.pointsOff, currencyCode: "KWD" })}`} good /> : null}
                {Number(bill.giftOff) > 0 ? <Row label={t("checkout.giftCardRow")} value={`−${money({ amount: bill.giftOff, currencyCode: "KWD" })}`} good /> : null}
              </dl>
              {/* A member's free delivery (4.1), said with what it saved. */}
              {cart?.delivery.memberWaived ? <p className="mt-2 text-[12px] font-bold text-[#2f5d33]">{t("membership.deliveryWaived", { amount: money(cart.delivery.memberWaived) })}</p> : null}
              <div className="mt-3 flex items-baseline justify-between gap-3 border-t border-[#e6e9ef] pt-3">
                <span className="text-[15px] font-bold">{t("cart.total")}</span>
                <span className={`text-[20px] font-extrabold transition-opacity ${syncing ? "opacity-50" : ""}`}>{totalText ?? <span aria-hidden className="inline-block h-5 w-24 animate-pulse rounded bg-[#e7edf5] align-middle" />}</span>
              </div>
              {/* Read in another currency: the total in it, marked as the
                  estimate it is — the dinars above are what is collected. */}
              {reading.code !== "KWD" && !settling ? (
                <p className="mt-1 text-end text-[13px] font-semibold ink-muted">
                  ≈ {formatMoney(convertFromDinars(Number(payable.amount), reading.code, reading.rates), { currencyCode: reading.code, locale })}
                  <span className="block text-[12px] font-normal">{t("currency.chargedNote")}</span>
                </p>
              ) : null}
              {sharerNames.length ? <p className="mt-3 text-[12px] leading-5 ink-muted">{t("affiliate.viaDisclosure", { name: new Intl.ListFormat(locale, { type: "conjunction" }).format(sharerNames) })}</p> : null}
              {isAuthenticated || sessionLoading ? (
                <button
                  ref={placeRef}
                  type="button"
                  onClick={placeNow}
                  disabled={!canPlace || place.isPending}
                  aria-describedby={blocker ? "place-blocker" : undefined}
                  className="glass-accent mt-4 flex h-14 w-full items-center justify-center gap-2.5 rounded-2xl px-5 text-[16px] font-bold transition-colors disabled:cursor-not-allowed disabled:opacity-55"
                >
                  {place.isPending ? <LoaderCircle className="size-5 animate-spin" aria-hidden /> : <PackageCheck className="size-5" aria-hidden />}
                  <span className="whitespace-nowrap">{placeLabel}</span>
                  {/* The total is said just above; on a card too narrow for
                      both (a 320 phone) the button keeps its words on one line. */}
                  {canPlace && !place.isPending && totalText ? <span className="hidden whitespace-nowrap font-semibold @[18rem]:inline">· {totalText}</span> : null}
                </button>
              ) : (
                <button ref={placeRef} type="button" onClick={() => setAuthOpen(true)} className="glass glass-navy mt-4 flex h-14 w-full items-center justify-center rounded-2xl px-5 text-[16px] font-bold">
                  {t("checkout.signInShort")}
                </button>
              )}
              {blocker ? (
                <button id="place-blocker" type="button" onClick={fixBlocker} disabled={!fixable} className="mt-2.5 flex w-full items-start gap-1.5 rounded-lg px-1 py-1 text-start text-[13px] font-bold leading-5 ink-accent disabled:cursor-default">
                  <Info className="mt-0.5 size-4 shrink-0" aria-hidden />{t(blocker)}
                </button>
              ) : null}
              <ul className="mt-4 space-y-1.5 border-t border-[#e6e9ef] pt-3 text-[12px] ink-muted">
                <li className="flex items-center gap-2"><RotateCcw className="size-3.5 shrink-0" aria-hidden />{t("home.returnsWithin", { days: returnDays })}</li>
                <li className="flex items-center gap-2"><Truck className="size-3.5 shrink-0 rtl:-scale-x-100" aria-hidden />{t("checkout.parcelsNote")}</li>
              </ul>
            </aside>
          </div>
          )}
        </div>
      </main>
      {!empty && (items.length || settling) ? (
        <PhoneActionBar shown={placeBelow && !typing} label={t("checkout.placeBar")} overTabBar={false}>
          {blocker ? (
            <button type="button" onClick={fixBlocker} disabled={!fixable} className="mb-1.5 flex w-full items-start gap-1.5 rounded-lg px-1.5 py-1 text-start text-[13px] font-bold leading-5 ink-accent disabled:cursor-default">
              <Info className="mt-0.5 size-4 shrink-0" aria-hidden />{t(blocker)}
            </button>
          ) : null}
          <div className="flex items-center gap-2">
            <div className="min-w-0 flex-1 px-1.5 min-[360px]:px-2">
              <p className="text-[12px] font-semibold leading-4 ink-muted">{t("cart.total")}</p>
              {/* Never cut (the product page's bar's rule): short of room it
                  breaks between the figure and the currency. */}
              <p className={`text-[16px] font-extrabold leading-tight text-[#0a285a] transition-opacity ${syncing ? "opacity-50" : ""}`}>{totalText?.replace(/[\u00a0\u202f]/g, " ") ?? <span className="inline-block h-4 w-20 animate-pulse rounded bg-[#e7edf5] align-middle" aria-hidden />}</p>
            </div>
            {!isAuthenticated && !sessionLoading ? (
              <button type="button" onClick={() => setAuthOpen(true)} className="glass glass-navy flex h-11 shrink-0 items-center justify-center rounded-xl px-4 text-[14px] font-bold">{t("checkout.signInShort")}</button>
            ) : (
              <button type="button" onClick={placeNow} disabled={!canPlace || place.isPending} className="glass-accent flex h-11 shrink-0 items-center justify-center gap-1.5 rounded-xl px-4 text-[14px] font-bold disabled:cursor-not-allowed disabled:opacity-55 min-[360px]:px-5">
                {place.isPending ? <LoaderCircle className="size-4 animate-spin" aria-hidden /> : <PackageCheck className="size-4" aria-hidden />}
                {placeLabel}
              </button>
            )}
          </div>
        </PhoneActionBar>
      ) : null}
      {confirming && cart && address ? (
        <ConfirmOrderDialog
          items={items}
          itemCount={chosenCount}
          storeCount={bagGroups({ ...cart, items })?.length ?? 1}
          addressLabel={address.label}
          addressLine={addressLineIn(address, isArabic)}
          contact={[contactName, normalisePhone(phone) ? formatPhone(normalisePhone(phone)!) : phone].filter(Boolean).join(" · ")}
          total={confirming.total}
          online={onlineWay ? { name: t(METHOD_NAME[onlineWay]), minutes: PAYMENT_HOLD_MINUTES } : null}
          pending={place.isPending}
          onConfirm={confirmPlace}
          onClose={() => setConfirming(null)}
        />
      ) : null}
      {placed ? (
        <OrderPlaced
          reference={placed.reference}
          total={placed.total}
          /* To the order just placed, open — not the account's front page,
             where the shopper had to find what they had just bought. */
          onView={() => navigate(`/account/orders?order=${encodeURIComponent(placed.reference)}`)}
          onShop={() => navigate("/")}
        />
      ) : null}
    </div>
  );
}

function Row({ label, value, faint = false, good = false }: { label: ReactNode; value: ReactNode | null; faint?: boolean; good?: boolean }) {
  return (
    <div className="flex items-baseline justify-between gap-3">
      <dt className="text-[#404553]">{label}</dt>
      <dd className={`shrink-0 font-bold transition-opacity ${good ? "text-[#2f5d33]" : ""} ${faint ? "opacity-50" : ""}`}>
        {value ?? <span aria-hidden className="inline-block h-3.5 w-16 animate-pulse rounded bg-[#e7edf5] align-middle" />}
      </dd>
    </div>
  );
}

/** Signed out there is no address book and no order: sign in here, keeping the bag. */
function SignInCard({ onSignIn }: { onSignIn: () => void }) {
  const { t } = useTranslation();
  return (
    <section className={`${CARD} p-4 sm:p-5`}>
      <h2 className="text-[15px] font-extrabold">{t("checkout.signInTitle")}</h2>
      <p className="mt-1 text-[13px] leading-5 ink-muted">{t("checkout.signInToOrder")}</p>
      <button type="button" onClick={onSignIn} className="glass glass-navy mt-3 inline-flex h-11 items-center justify-center rounded-full px-5 text-[14px] font-bold">
        {t("checkout.signInHere")}
      </button>
    </section>
  );
}

/**
 * What is coming, from each store: its lines, what its delivery costs and
 * when it comes. Read-only — the bag is where the quantities change, and
 * "Edit" goes back to it.
 */
function OrderItems() {
  const { cart, settling } = useCart();
  const { t, isArabic } = useTranslation();
  if (settling && !cart?.items.length) {
    return (
      <div aria-hidden className={`${CARD} space-y-3 p-4`}>
        {[0, 1].map(row => (
          <div key={row} className="flex gap-3">
            <div className="size-14 shrink-0 animate-pulse rounded-xl bg-[#e7edf5]" />
            <div className="flex-1 space-y-2 pt-1"><div className="h-3.5 w-3/4 animate-pulse rounded bg-[#e7edf5]" /><div className="h-3 w-1/3 animate-pulse rounded bg-[#e7edf5]" /></div>
          </div>
        ))}
      </div>
    );
  }
  if (!cart?.items.length) return null;
  /* What this order is of: the lines ticked in the cart. */
  const chosen = cart.items.filter(item => item.chosen !== false);
  const leftOut = chosen.length < cart.items.length;
  const groups = bagGroups({ ...cart, items: chosen });
  return (
    <section aria-labelledby="checkout-items-title" className="space-y-3">
      <div className="flex items-center justify-between gap-3 px-1 pt-1">
        <h2 id="checkout-items-title" className="text-[15px] font-extrabold">{t("checkout.itemsTitle", { count: cart.chosenCount ?? cart.itemCount })}</h2>
        <Link href="/cart" className="inline-flex min-h-11 items-center rounded-full px-2 text-[13px] font-bold ink-accent hover:underline">{t("checkout.editCart")}</Link>
      </div>
      {leftOut ? <p className="px-1 text-[13px] leading-5 ink-muted">{t("checkout.leftInCart")}</p> : null}
      {groups ? groups.map(group => (
        <StoreParcel key={group.key} group={group} name={storeName({ vendorName: group.store.name, vendorNameAr: group.store.nameAr }, isArabic)} />
      )) : chosen.length ? (
        <div className={`${CARD} divide-y divide-[#eef1f5] px-4`}>{chosen.map(item => <ItemRow key={item.lineId} item={item} />)}</div>
      ) : null}
    </section>
  );
}

function StoreParcel({ group, name }: { group: BagGroup; name: string }) {
  const { t, isArabic } = useTranslation();
  const money = useMoney();
  const { syncing, cart } = useCart();
  const shortDay = (value: Date) => value.toLocaleDateString(isArabic ? "ar-KW-u-nu-latn" : "en-GB", { weekday: "short", day: "numeric", month: "short", timeZone: SHOP_TIME_ZONE });
  const arrival = (speed: DeliverySpeed | null) => {
    if (!speed) return null;
    const when = arrivalFor(speed);
    if (!when.from || !when.to) return t(`speed.${speed}` as MessageKey);
    return when.from.getTime() === when.to.getTime()
      ? t("checkout.arrivesOne", { date: shortDay(when.to) })
      : t("checkout.arrives", { from: shortDay(when.from), to: shortDay(when.to) });
  };
  /* The day and time chosen for this store in the cart (0085). */
  const words = useSlotWords();
  const store = storeDeliveryOf(cart, group);
  const chosenDay = cart?.slotsReady && store?.slot && store.slotState === "kept" ? t("storeDelivery.preferred", { slot: words.slot(store.slot) }) : null;
  const speedOf = (items: CartItem[], fast: boolean) => slowestSpeed(items.map(item => {
    const band = fast ? item.fastDelivery?.speed : item.deliverySpeed;
    return isDeliverySpeed(band) ? band : null;
  }));
  return (
    <div role="group" aria-label={t("browse.soldBy", { name })} className={`${CARD} overflow-hidden`}>
      <p className="flex items-center gap-2 border-b border-[#eef1f5] px-4 py-3 text-[14px] font-extrabold">
        <Store className="size-4 shrink-0" aria-hidden />
        <span dir="auto" className="truncate">{t("browse.soldBy", { name })}</span>
      </p>
      <div className="divide-y divide-[#eef1f5] px-4">{group.items.map(item => <ItemRow key={item.lineId} item={item} />)}</div>
      <div className={`space-y-1 border-t border-[#eef1f5] bg-[#fafbfc] px-4 py-3 transition-opacity ${syncing ? "opacity-50" : ""}`}>
        {group.delivery.map(row => {
          const fast = row.choice === "fast";
          /* A day the shopper chose says when; the band says when otherwise. */
          const when = chosenDay ?? arrival(speedOf(group.items.filter(item => (item.deliveryChoice === "fast") === fast), fast));
          return (
            <div key={`${row.destinationLabel ?? ""}|${row.choice ?? ""}`} className="flex flex-wrap items-baseline justify-between gap-x-3 gap-y-0.5 text-[13px]">
              <span className="flex items-center gap-1.5 font-semibold text-[#404553]">
                <Truck className="size-4 shrink-0 rtl:-scale-x-100" aria-hidden />
                <span dir="auto">
                  {row.destinationLabel ? `${t("address.sendingTo", { label: row.destinationLabel })} · ` : ""}
                  {fast ? t("delivery.fastTag") : t("cart.delivery")}: {row.free ? <span className="text-[#2f5d33]">{t("cart.deliveryFree")}</span> : money(row.fee)}
                </span>
              </span>
              {when ? <span className="font-bold text-[#2f5d33]">{when}</span> : null}
            </div>
          );
        })}
        {cart?.slotsReady && store?.slotState === "gone" ? (
          <Link href="/cart" className="block text-[12px] font-bold leading-5 text-[#c2362a] underline-offset-2 hover:underline">{t("storeDelivery.slotGone")}</Link>
        ) : null}
      </div>
    </div>
  );
}

function ItemRow({ item }: { item: CartItem }) {
  const { t, isArabic } = useTranslation();
  const money = useMoney();
  const title = lineTitle(item, isArabic);
  const variant = isDefaultVariantTitle(item.variantTitle) ? null : item.variantTitle;
  /* What the shopper pays for this line: less its own code (0074). */
  const final = item.code
    ? { amount: subtractMoney(item.lineTotal.amount, item.code.amount.amount), currencyCode: item.lineTotal.currencyCode }
    : item.lineTotal;
  return (
    <div id={`line-code-${item.lineId}`} className="scroll-mt-24 py-3">
      <div className="flex gap-3">
        <div className="size-14 shrink-0 overflow-hidden rounded-xl border border-[#eef1f5] bg-[#f4f6f9]">
          <Thumb src={item.image?.url} alt={item.image?.altText ?? title} className="size-full bg-white object-contain" icon={<ShoppingBag className="size-4" />} />
        </div>
        <div className="min-w-0 flex-1">
          <p dir="auto" className="line-clamp-2 text-[14px] font-bold leading-5">{title}</p>
          {variant ? <p dir="auto" className="mt-0.5 text-[12px] ink-muted">{variant}</p> : null}
          <p className="mt-0.5 text-[12px] ink-muted">{t("cart.quantityShort", { count: item.quantity })}</p>
        </div>
        {/* At most part of the row, so "Before the code" wraps rather than
            squeezing the product's name to nothing on a narrow phone. */}
        <div className="max-w-[42%] shrink-0 text-end">
          <p className="text-[14px] font-extrabold">{money(final)}</p>
          {item.code ? <p className="mt-0.5 text-[12px] leading-4 ink-muted">{t("checkout.lineBefore", { amount: money(item.lineTotal) })}</p> : null}
        </div>
      </div>
      {/* The product's own discount code (0074), the width of the line under
          it: beside the price a box had no room to type in. */}
      <div className="sm:ps-[68px]">
        <LineCode item={item} title={title} />
      </div>
    </div>
  );
}

/**
 * How it is paid, as round icons, on the owner's word ("for the payment method
 * make it icons, round shaped icons"): cash on delivery, KNET, Visa and
 * Mastercard, and Apple Pay, side by side (`RoundChoice`). Which are drawn and
 * which can be pressed is `payWays`: until a gateway is connected the online
 * ones each say they are coming and none can be chosen — a payment that cannot
 * happen must not be one a press can pick. Under the row, what the chosen one
 * means; a refusal of cash says why in its place, and beside an online way
 * that can still be used.
 */
const MARK: Record<StoreMethod, PaymentMark> = { cod: "cod", knet: "knet", card: "card", apple_pay: "apple" };
const SHORT_NAME: Record<StoreMethod, MessageKey> = { cod: "checkout.payCodShort", knet: "checkout.payKnet", card: "checkout.payCardShort", apple_pay: "checkout.payApple" };

function PaymentMethods({ ways, chosen, onChoose, preferred }: {
  ways: PayWay[];
  chosen: StoreMethod | null;
  onChoose: (method: StoreMethod) => void;
  /** The account's own default, once read. */
  preferred: string | null;
}) {
  const { cart } = useCart();
  const { t, isArabic } = useTranslation();
  const money = useMoney();
  const { isAuthenticated } = useAuth();
  const codRefused = cart?.cod.available === false ? cart.cod.because : null;
  const differs = cart?.payments?.differs ?? null;
  const soonShown = ways.some(way => way.state === "soon");
  const online = isOnlineMethod(chosen) ? chosen : null;
  return (
    <section aria-labelledby="pay-heading" className={`${CARD} p-4 sm:p-5`}>
      <h2 id="pay-heading" className="text-[15px] font-extrabold">{t("checkout.paymentMethod")}</h2>
      <fieldset className="mt-3">
        <legend className="sr-only">{t("checkout.paymentMethod")}</legend>
        <div className="grid grid-cols-4 gap-1 sm:flex sm:flex-wrap sm:gap-3">
          {ways.map(({ method, state }) => {
            const on = method === chosen;
            const face = paymentFace(MARK[method], on);
            return (
              <label key={method} className={`group flex min-w-0 flex-col items-center rounded-2xl px-0.5 pb-1 pt-1.5 sm:w-24 ${state === "ready" ? "cursor-pointer" : "cursor-not-allowed"}`}>
                <input
                  type="radio"
                  name="payment-method"
                  value={method}
                  checked={on}
                  disabled={state !== "ready"}
                  onChange={() => { pressHaptic(); onChoose(method); }}
                  aria-describedby={state === "soon" ? "pay-soon-note" : on ? "pay-chosen-note" : undefined}
                  className="peer sr-only"
                />
                <span className="rounded-full peer-focus-visible:outline peer-focus-visible:outline-2 peer-focus-visible:outline-offset-4 peer-focus-visible:outline-[#0a285a]">
                  <RoundFace fill={face.fill} ring={on} badge={on ? "done" : null}>{face.mark}</RoundFace>
                </span>
                <RoundLabel title={t(SHORT_NAME[method])} note={state === "soon" ? t("checkout.paySoon") : on ? t("checkout.payChosen") : undefined} tone={on ? "good" : "muted"} />
              </label>
            );
          })}
        </div>
      </fieldset>
      {differs ? (
        <p role="note" className="mt-3 rounded-xl border border-[#f0d3c6] bg-[#fdf3ee] p-3 text-[13px] leading-5 text-[#8c2f22]">
          {t("storePay.differs", { name: storeName(differs, isArabic) })}
        </p>
      ) : codRefused ? (
        <p className="mt-3 rounded-xl border border-[#f0d3c6] bg-[#fdf3ee] p-3 text-[13px] leading-5 text-[#8c2f22]">
          {codRefused.kind === "shop" ? t("checkout.codUnavailableShop")
            : codRefused.kind === "seller" ? t("checkout.codUnavailableSeller", { name: codRefused.vendorName })
            : t("checkout.codUnavailableCeiling", { name: codRefused.vendorName, amount: money({ amount: codRefused.ceiling, currencyCode: "KWD" }) })}
        </p>
      ) : null}
      {chosen ? (
        <div id="pay-chosen-note" aria-live="polite" className="mt-3 rounded-xl bg-[#f6f8fb] px-3.5 py-3">
          <p className="flex flex-wrap items-center gap-x-2 gap-y-0.5">
            <span className="text-[14px] font-bold text-[#0a285a]">{t(online ? METHOD_NAME[online] : "checkout.payCod")}</span>
            {isAuthenticated && (preferred ?? "cod") === chosen ? (
              <span className="rounded-full bg-[#0a285a] px-2 py-0.5 text-[11px] font-bold text-white">{t("checkout.payYourDefault")}</span>
            ) : null}
            {online && cart?.payments?.online?.test ? (
              <span className="rounded-full bg-[#fff1d6] px-2 py-0.5 text-[11px] font-bold text-[#6b4a12]">{t("orders.payTest")}</span>
            ) : null}
          </p>
          <p className="mt-0.5 text-[12px] leading-5 ink-muted">{t(online ? "checkout.payOnlineNote" : "checkout.payCodNote")}</p>
          {online && cart?.payments?.online?.test ? <p className="mt-0.5 text-[12px] font-semibold leading-5 text-[#6b4a12]">{t("orders.payTestNote")}</p> : null}
        </div>
      ) : null}
      {soonShown ? <p id="pay-soon-note" className="mt-2 text-[12px] leading-5 ink-muted">{t("checkout.paySoonNote")}</p> : null}
    </section>
  );
}
