/**
 * Paying for one order online (`/pay/:reference`): where checkout sends a
 * shopper who chose KNET, a card or Apple Pay, and where the payment company
 * sends them back.
 *
 * **It takes no card details.** Pay opens the payment company's own page
 * (Tahseel, or NetLet's test page while that is on); nothing here is a card
 * form, so no card number ever reaches NetLet.
 *
 * **Nothing the browser says marks an order paid.** Back from the payment
 * company the page only asks NetLet, which asks the company itself; while the
 * answer has not come it says so and asks again by itself.
 *
 * What it draws is the order's own stage (`Shared/commerce/onlineOrder.ts`):
 * waiting, with the minutes its goods are still held; being checked; let go,
 * with one press to put the goods back in the cart; paid; or a cash order
 * that is still one. The order-placed moment is drawn once, for an order this
 * tab saw waiting — an order that was already placed and has now been paid is
 * told so on a card instead.
 *
 * Outside the shop's frame, as checkout is.
 */
import { useEffect, useRef, useState, type ReactNode } from "react";
import { Banknote, CircleCheck, CircleX, Clock, FlaskConical, LoaderCircle, Lock, PackageX, WifiOff } from "lucide-react";
import { Link, Redirect, useLocation, useRoute } from "wouter";
import { toast } from "sonner";
import { BareHeader } from "@/components/layout/BareHeader";
import { BUTTON_PLAIN, BUTTON_PRIMARY, CARD, PAGE_SPACE } from "@/components/layout/Page";
import { METHOD_NAME } from "@/components/account/OrderHandover";
import { OrderPlaced } from "@/components/checkout/OrderPlaced";
import { paymentFace, RoundFace, RoundLabel } from "@/components/checkout/RoundChoice";
import { ConfirmDialog } from "@/components/ui/ConfirmDialog";
import { useCart } from "@/contexts/CartContext";
import { useAuth } from "@/hooks/useAuth";
import { usePageMeta } from "@/hooks/usePageMeta";
import { usePressGate } from "@/hooks/usePressGate";
import { useTranslation } from "@/hooks/useTranslation";
import { readSession, removeSession, writeSession } from "@/lib/browserStore";
import { formatMoney } from "@/lib/format";
import { pressHaptic, successHaptic } from "@/lib/haptics";
import { listText } from "@/lib/listText";
import { playOrderChime } from "@/lib/orderChime";
import { goToPayment, minutesUntil } from "@/lib/payChoice";
import { failedToLoad } from "@/lib/queryState";
import { trpc } from "@/lib/trpc";
import type { AppRouter } from "../../../../Backend/src/routes";
import type { inferRouterOutputs } from "@trpc/server";
import { isOnlineMethod, type OnlineMethod } from "@shared/commerce/onlinePayment";
import { orderFromAddress } from "@shared/commerce/orderFilters";
import { privatePageMeta } from "@shared/seo";

type View = NonNullable<inferRouterOutputs<AppRouter>["orders"]["onlinePayment"]>;

const MARK = { knet: "knet", card: "card", apple_pay: "apple" } as const;
/** The order this tab is paying for, so its order-placed moment is drawn once. */
const PAYING_KEY = "netlet:paying";
/** How long between asking what became of a payment: quickly at first, then patiently. */
const CHECK_AGAIN_MS = [0, 2_000, 3_000, 3_000, 5_000, 8_000];
const CHECK_SLOW_MS = 15_000;

const orderPath = (reference: string) => `/account/orders?order=${encodeURIComponent(reference)}`;

export default function PayOrder() {
  const { t } = useTranslation();
  usePageMeta(privatePageMeta(t("pay.pageTitle")));
  const { isAuthenticated, loading, unknown } = useAuth();
  const [, params] = useRoute("/pay/:reference");
  const reference = orderFromAddress(params?.reference ?? null);

  if (!loading && !unknown && !isAuthenticated) {
    return <Redirect to={`/signin?next=${encodeURIComponent(`/pay/${params?.reference ?? ""}`)}`} replace />;
  }
  return (
    <div className="type-body flex min-h-screen flex-col bg-background text-[#0a285a]">
      <BareHeader note={<><Lock className="size-4 ink-accent" aria-hidden /> {t("pay.secure")}</>} />
      <main id="main" tabIndex={-1} className={`container flex-1 outline-none ${PAGE_SPACE}`}>
        <div className="mx-auto w-full max-w-md">
          <h1 className="text-[24px] font-extrabold leading-8 sm:text-[30px] sm:leading-9">{t("pay.pageTitle")}</h1>
          {reference ? <p className="mt-1 text-[13px] ink-muted">{t("pay.forOrder")} <bdi dir="ltr">{reference}</bdi></p> : null}
          {reference ? <Payment reference={reference} ready={isAuthenticated} /> : <Missing />}
        </div>
      </main>
    </div>
  );
}

function Missing() {
  const { t } = useTranslation();
  return (
    <div className={`${CARD} mt-5 p-5`}>
      <p className="text-[14px] leading-6 text-[#3d5376]">{t("pay.orderMissing")}</p>
      <Link href="/account/orders" className={`${BUTTON_PLAIN} mt-4`}>{t("pay.toOrders")}</Link>
    </div>
  );
}

/** The method checkout chose, read once from the address and taken out of it, so a reload never pays again. */
function useStartAtOnce(): OnlineMethod | null {
  const [asked] = useState(() => new URLSearchParams(window.location.search).get("go"));
  useEffect(() => {
    if (!window.location.search) return;
    window.history.replaceState(window.history.state, "", window.location.pathname);
  }, []);
  return isOnlineMethod(asked) ? asked : null;
}

function Payment({ reference, ready }: { reference: string; ready: boolean }) {
  const { t, tError, locale } = useTranslation();
  const [, navigate] = useLocation();
  const utils = trpc.useUtils();
  const { cartId, adoptCart } = useCart();
  const read = trpc.orders.onlinePayment.useQuery({ reference }, { enabled: ready, refetchOnWindowFocus: true });
  const view = read.data;
  const put = (next: View | null) => utils.orders.onlinePayment.setData({ reference }, next);

  /* ---- paying ---- */
  const startWith = useStartAtOnce();
  const [picked, setPicked] = useState<OnlineMethod | null>(startWith);
  const [opening, setOpening] = useState(false);
  const gate = usePressGate();
  const start = trpc.orders.payOnline.useMutation({
    onSuccess: started => goToPayment(started.url, navigate),
    /* Said on the page for as long as it is true (`start.error`, below): a
       toast over a payment that never opened is gone before it is read. */
    onError: () => {
      setOpening(false);
      void utils.orders.onlinePayment.invalidate({ reference });
    },
  });
  const method = view?.offer
    ? [picked, view.method].find((way): way is OnlineMethod => way !== null && view.offer!.methods.includes(way)) ?? view.offer.methods[0] ?? null
    : null;
  const pay = (way: OnlineMethod, amount: string) => {
    setOpening(true);
    writeSession(PAYING_KEY, reference);
    start.mutate({ reference, method: way, expectOwed: amount, locale });
  };
  /* Straight on from checkout: Confirm and pay was the press. Once only. */
  const started = useRef(false);
  useEffect(() => {
    if (!startWith || started.current || !view) return;
    started.current = true;
    if (view.stage === "waiting" && view.offer?.methods.includes(startWith)) pay(startWith, view.amount);
  });
  /* The browser's Back from the payment company draws this page as it was
     left, mid-press: ask again rather than turning a spinner for ever. */
  useEffect(() => {
    const back = (event: PageTransitionEvent) => {
      if (!event.persisted) return;
      setOpening(false);
      void utils.orders.onlinePayment.invalidate({ reference });
    };
    window.addEventListener("pageshow", back);
    return () => window.removeEventListener("pageshow", back);
  }, [reference, utils]);

  /* ---- asking what became of it ---- */
  const [asks, setAsks] = useState(0);
  const check = trpc.orders.onlinePaymentCheck.useMutation({
    /* Nobody pressed anything: a check that failed is asked again by the
       next one, and the page goes on saying it is checking. */
    onError: () => undefined,
    onSuccess: next => put(next),
    onSettled: () => setAsks(count => count + 1),
  });
  const { mutate: ask } = check;
  const checking = view?.stage === "checking";
  useEffect(() => {
    if (!checking || opening) return;
    const timer = window.setTimeout(() => ask({ reference }), CHECK_AGAIN_MS[asks] ?? CHECK_SLOW_MS);
    return () => window.clearTimeout(timer);
  }, [checking, opening, asks, ask, reference]);

  /* ---- the minutes left ---- */
  const [now, setNow] = useState(() => Date.now());
  const payBy = view?.payBy ?? null;
  useEffect(() => {
    if (!payBy) return;
    const timer = window.setInterval(() => setNow(Date.now()), 10_000);
    return () => window.clearInterval(timer);
  }, [payBy]);
  const minutes = payBy ? minutesUntil(payBy, now) : 0;
  const lapsed = Boolean(payBy) && minutes === 0;
  useEffect(() => { if (lapsed) void utils.orders.onlinePayment.invalidate({ reference }); }, [lapsed, reference, utils]);

  /* ---- letting it go, and putting the goods back ---- */
  const [asking, setAsking] = useState(false);
  const again = trpc.orders.buyAgain.useMutation({
    onSuccess: async answer => {
      if (answer.cartId) await adoptCart(answer.cartId);
      if (answer.skipped.length) toast(t("orders.buyAgainSkipped", { items: listText(answer.skipped.map(skip => skip.title), locale) }));
      navigate("/cart");
    },
    onError: error => toast.error(tError(error.message)),
  });
  const letGo = trpc.orders.cancelUnpaid.useMutation({
    onSuccess: () => {
      setAsking(false);
      removeSession(PAYING_KEY);
      void utils.orders.awaitingPayment.invalidate();
      void utils.rewards.mine.invalidate();
      again.mutate({ reference, cartId });
    },
    onError: error => {
      setAsking(false);
      toast.error(tError(error.message));
      void utils.orders.onlinePayment.invalidate({ reference });
    },
  });

  /* ---- paid ---- */
  const paid = view?.stage === "paid";
  /* The order this tab saw waiting: its order-placed moment, once. */
  const [celebrate, setCelebrate] = useState(false);
  const waiting = view?.stage === "waiting";
  useEffect(() => { if (waiting) writeSession(PAYING_KEY, reference); }, [waiting, reference]);
  useEffect(() => {
    if (!paid) return;
    void utils.orders.awaitingPayment.invalidate();
    void utils.orders.list.invalidate();
    void utils.orders.get.invalidate({ reference });
    if (readSession(PAYING_KEY) !== reference) return;
    removeSession(PAYING_KEY);
    setCelebrate(true);
    successHaptic();
    void playOrderChime();
  }, [paid, reference, utils]);

  if (failedToLoad(read)) {
    return (
      <div className={`${CARD} mt-5 p-5`}>
        <Head icon={<WifiOff className="size-5" />} title={t("pay.loadFailed")} />
        <button type="button" onClick={() => void read.refetch()} className={`${BUTTON_PLAIN} mt-4`}>{t("admin.retry")}</button>
      </div>
    );
  }
  if (view === undefined) return <div className={`${CARD} mt-5 h-[320px] animate-pulse bg-[#f4f6fa]`} aria-busy="true" aria-label={t("admin.loading")} />;
  if (view === null) return <Missing />;

  const amount = formatMoney(view.amount, { currencyCode: view.currency, locale });

  if (view.stage === "paid") {
    const said = view.method ? t("pay.donePaidWith", { amount, method: t(METHOD_NAME[view.method]) }) : t("pay.donePaidOnly", { amount });
    return (
      <>
        <div className={`${CARD} mt-5 p-5`}>
          <Head icon={<CircleCheck className="size-5" />} title={t("pay.donePaid", { amount })} tone="good" />
          <p className="mt-2 text-[14px] leading-6 text-[#3d5376]">{said}</p>
          <Link href={orderPath(reference)} className={`${BUTTON_PRIMARY} mt-4 w-full`}>{t("checkout.doneView")}</Link>
        </div>
        {celebrate ? (
          <OrderPlaced
            reference={reference}
            total={amount}
            paid={said}
            onView={() => navigate(orderPath(reference))}
            onShop={() => navigate("/")}
          />
        ) : null}
      </>
    );
  }

  if (view.stage === "cash") {
    return (
      <div className={`${CARD} mt-5 p-5`}>
        <Head icon={<Banknote className="size-5" />} title={t("pay.cashTitle")} />
        <p className="mt-2 text-[14px] leading-6 text-[#3d5376]">{t("pay.cashBody")}</p>
        <Link href={orderPath(reference)} className={`${BUTTON_PRIMARY} mt-4 w-full`}>{t("pay.backToOrder")}</Link>
      </div>
    );
  }

  if (view.stage === "dropped") {
    return (
      <div className={`${CARD} mt-5 p-5`}>
        <Head icon={<PackageX className="size-5" />} title={t("pay.droppedTitle")} />
        <p className="mt-2 text-[14px] leading-6 text-[#3d5376]">{t("pay.droppedBody")}</p>
        <div className="mt-4 flex flex-col gap-2">
          <button
            type="button"
            disabled={again.isPending}
            onClick={() => { if (gate(again.isPending)) again.mutate({ reference, cartId }); }}
            className={`${BUTTON_PRIMARY} h-12 w-full disabled:opacity-60`}
          >
            {again.isPending ? <LoaderCircle className="size-4 animate-spin" aria-hidden /> : null}
            {t("pay.putBack")}
          </button>
          <Link href="/" className={`${BUTTON_PLAIN} h-12 w-full`}>{t("header.continueShopping")}</Link>
        </div>
      </div>
    );
  }

  /* Waiting for a payment, or for the answer to one. */
  /* An order placed to be paid in cash is only being paid another way: its
     goods are not held by the clock, and it is cancelled from the order. */
  const held = payBy !== null;
  const busy = opening || start.isPending || letGo.isPending || again.isPending;
  return (
    <>
      {checking ? (
        <div role="status" className={`${CARD} mt-5 p-5`}>
          <Head icon={<LoaderCircle className="size-5 animate-spin motion-reduce:animate-none" />} title={t("pay.checkingTitle")} />
          <p className="mt-2 text-[14px] leading-6 text-[#3d5376]">{t("pay.checkingBody")}</p>
          {view.testPaymentId !== null ? (
            <Link href={`/pay/test/${view.testPaymentId}`} className={`${BUTTON_PLAIN} mt-4 h-12 w-full`}>{t("pay.toTest")}</Link>
          ) : null}
        </div>
      ) : null}
      <div className={`${CARD} mt-5 overflow-hidden`}>
        {start.error || (view.lastFailed && !checking) ? (
          <p role="alert" className="flex items-start gap-2 border-b border-[#f0d3c6] bg-[#fdf3ee] px-5 py-3 text-[13px] leading-5 text-[#8c2f22]">
            <CircleX className="mt-0.5 size-4 shrink-0" aria-hidden />
            <span>{start.error ? tError(start.error.message) : t("pay.failedNote")}</span>
          </p>
        ) : null}
        <div className="p-5">
          <p className="text-[13px] font-semibold ink-muted">{t("pay.amount")}</p>
          <p className="text-[32px] font-extrabold leading-10 tabular-nums">{amount}</p>
          {payBy ? (
            <p className="mt-2 flex items-start gap-1.5 text-[13px] font-semibold leading-5 text-[#6b4a12]">
              <Clock className="mt-0.5 size-4 shrink-0" aria-hidden />
              <span>{t("pay.held", { minutes: Math.max(1, minutes) })}</span>
            </p>
          ) : null}

          {view.offer && method ? (
            <>
              <fieldset className="mt-5">
                <legend className="text-[15px] font-extrabold">{t("checkout.paymentMethod")}</legend>
                <div className="mt-3 flex flex-wrap gap-2 sm:gap-3">
                  {view.offer.methods.map(way => {
                    const on = way === method;
                    const face = paymentFace(MARK[way], on);
                    return (
                      <label key={way} className="flex w-[4.75rem] cursor-pointer flex-col items-center rounded-2xl px-0.5 pb-1 pt-1.5">
                        <input type="radio" name="pay-method" value={way} checked={on} disabled={busy} onChange={() => { pressHaptic(); setPicked(way); }} className="peer sr-only" />
                        <span className="rounded-full peer-focus-visible:outline peer-focus-visible:outline-2 peer-focus-visible:outline-offset-4 peer-focus-visible:outline-[#0a285a]">
                          <RoundFace fill={face.fill} ring={on} badge={on ? "done" : null}>{face.mark}</RoundFace>
                        </span>
                        <RoundLabel title={t(way === "card" ? "checkout.payCardShort" : METHOD_NAME[way])} note={on ? t("checkout.payChosen") : undefined} tone={on ? "good" : "muted"} />
                      </label>
                    );
                  })}
                </div>
              </fieldset>
              {view.offer.test ? (
                <p id="pay-where" className="mt-4 flex items-start gap-2 rounded-xl border border-dashed border-[#e4b363] bg-[#fff8eb] px-3 py-2 text-[12px] leading-5 text-[#6b4a12]">
                  <FlaskConical className="mt-0.5 size-4 shrink-0" aria-hidden />
                  <span>{t("orders.payTestNote")}</span>
                </p>
              ) : (
                <p id="pay-where" className="mt-4 text-[12px] leading-5 ink-muted">{t("pay.leaveNote")}</p>
              )}
              <button
                type="button"
                disabled={busy}
                aria-describedby="pay-where"
                onClick={() => { if (gate(busy)) pay(method, view.amount); }}
                className={`${checking ? BUTTON_PLAIN : BUTTON_PRIMARY} mt-4 h-12 w-full disabled:opacity-60`}
              >
                {opening ? <LoaderCircle className="size-4 animate-spin" aria-hidden /> : <Lock className="size-4" aria-hidden />}
                {t(opening ? "orders.payOpening" : "pay.pay", { amount })}
              </button>
            </>
          ) : held ? (
            <p className="mt-4 rounded-xl border border-[#f0d3c6] bg-[#fdf3ee] p-3 text-[13px] leading-5 text-[#8c2f22]">{t("pay.closedNote")}</p>
          ) : null}
          {held ? (
            <button type="button" disabled={busy} onClick={() => setAsking(true)} className={`${BUTTON_PLAIN} mt-2 h-12 w-full disabled:opacity-60`}>
              {t("pay.letGo")}
            </button>
          ) : (
            <Link href={orderPath(reference)} className={`${BUTTON_PLAIN} mt-2 h-12 w-full`}>{t("pay.backToOrder")}</Link>
          )}
        </div>
      </div>
      <ConfirmDialog
        open={asking}
        title={t("pay.letGoTitle")}
        body={t("pay.letGoBody")}
        confirmLabel={t("pay.letGo")}
        cancelLabel={t("pay.keepPaying")}
        tone="danger"
        pending={letGo.isPending}
        onConfirm={() => letGo.mutate({ reference })}
        onClose={() => setAsking(false)}
      />
    </>
  );
}

function Head({ icon, title, tone = "plain" }: { icon: ReactNode; title: string; tone?: "plain" | "good" }) {
  return (
    <h2 className={`flex items-center gap-2.5 text-[17px] font-extrabold leading-6 ${tone === "good" ? "text-[#2f5d33]" : "text-[#0a285a]"}`}>
      <span aria-hidden className={`grid size-10 shrink-0 place-items-center rounded-xl ${tone === "good" ? "bg-[#e7f3ea]" : "bg-[#eef3fa]"}`}>{icon}</span>
      <span className="min-w-0">{title}</span>
    </h2>
  );
}
