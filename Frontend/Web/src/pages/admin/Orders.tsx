/**
 * The orders a seller has to act on.
 *
 * Requirement 3.2.8, and the half of 3.2.2 that had nothing behind it:
 * `listOrdersFor`, `getOrderFor`, `setLineFulfilment` and `recordCashCollected`
 * were all written the day the tables landed and **nothing could call them**.
 * That is the same gap `listOrdersForUser` had before the shopper's router
 * existed, with a sharper cost — without this page nobody can mark a parcel
 * shipped or a driver's cash collected, so `delivered_at` is never set, a
 * review never opens, a payout never starts and a referral never pays.
 *
 * **Fulfilment is per line and the page is built that way.** An order from
 * three sellers can be fully paid while two have shipped nothing, and partial
 * shipment within one seller is ordinary — so there is a control on each line
 * and none on the order. What the order carries is the payment, which is the
 * other lifecycle and genuinely whole-order: cash is collected once, for the
 * basket, by one driver.
 *
 * Scope is the server's. A vendor sees the orders holding their lines and only
 * those lines; an admin sees every order whole.
 */
import { useFeature } from "@/hooks/useFeature";
import { usePortalTitle } from "@/hooks/usePortalTitle";
import { AdminShell, FRAME_FRESH_MS } from "@/components/admin/AdminShell";
import { Pager } from "@/components/ui/Pager";
import { QueryGate } from "@/components/ui/QueryGate";
import { buttonClass, EmptyState, fieldClass, isolate, Notice, PageHeader, Pill, ProblemLine, Segmented, SkeletonRows, smallButtonClass, textareaClass, SearchBox } from "@/components/admin/ui";
import { ConfirmDialog } from "@/components/ui/ConfirmDialog";
import { useDateFormat } from "@/hooks/useDateFormat";
import { useFormProblems } from "@/hooks/useFormProblems";
import { useMoney, useTranslation } from "@/hooks/useTranslation";
import { trpc } from "@/lib/trpc";
import { canRecordCollection } from "@shared/commerce/payment";
import type { Flag as FraudFlag, RiskLevel } from "@shared/commerce/fraudSignals";
import { can, type Actor } from "@shared/inventory/permissions";
import { FULFILMENT_STATES, nextStates, type FulfilmentState } from "@shared/commerce/fulfilment";
import { mayMoveLine } from "@shared/commerce/netletFulfilment";
import { isDefaultVariantTitle } from "@shared/commerce/fromInventory";
import { isMessageKey, type MessageKey } from "@shared/i18n/dictionary";
import { Banknote, CalendarDays, ChevronDown, Download, Mail, Package, PackageCheck, Phone, Printer, ShieldAlert, Warehouse, X } from "lucide-react";
import { Thumb } from "@/components/product/Thumb";
import { PackingSlip, slipLines, usePrintSlip } from "@/components/admin/PackingSlip";
import { deskCsv, deskCsvName } from "@/lib/deskCsv";
import { sendOnce } from "@/lib/pressGate";
import { SEARCH_PAUSE_MS } from "@/hooks/usePausedSearch";
import { isStoreMethod, storeMethodKey } from "@shared/commerce/storePayments";
import { displayNumber } from "@shared/commerce/contact";
import { phoneLink, supportNumber } from "@shared/commerce/support";
import { DESK_MOVES, DESK_STAGES, deskTotal, isDeskView, MAX_DESK_SEARCH, type DeskMove, type DeskStage, type DeskView } from "@shared/commerce/sellerDesk";
import { isCalendarDay } from "@shared/commerce/orderFilters";
import { kuwaitDay } from "@shared/kuwaitDay";
import { useLocation, useSearch } from "wouter";
import { useSlotWords } from "@/hooks/useSlotWords";
import { CLAIM_WINDOW_DAYS, claimCeiling, MAX_CLAIM_DESCRIPTION } from "@shared/commerce/damageClaims";
import { useEffect, useState } from "react";
import { rowIdFromAddress } from "@shared/rowId";
import { toast } from "sonner";
import { PinLink } from "@/components/map/PinLink";
import { useAlertsRead } from "@/hooks/useAlertsRead";

const FULFILMENT_LABEL: Record<FulfilmentState, MessageKey> = {
  pending: "admin.fulfilPending",
  preparing: "admin.fulfilPreparing",
  shipped: "admin.fulfilShipped",
  delivered: "admin.fulfilDelivered",
  cancelled: "admin.fulfilCancelled",
  returned: "admin.fulfilReturned",
};

/* What pressing does, not where the line ends up: a button reading
   "Cancelled" beside a pill reading "Pending" asked a seller to work out which
   one was the state. */
const MOVE_LABEL: Record<FulfilmentState, MessageKey> = {
  pending: "admin.moveToPending",
  preparing: "admin.moveToPreparing",
  shipped: "admin.moveToShipped",
  delivered: "admin.moveToDelivered",
  cancelled: "admin.moveToCancelled",
  returned: "admin.fulfilReturned",
};

const FULFILMENT_TONE: Record<FulfilmentState, "neutral" | "navy" | "good" | "danger" | "warning"> = {
  pending: "warning",
  preparing: "navy",
  shipped: "navy",
  delivered: "good",
  cancelled: "neutral",
  returned: "danger",
};

const PAYMENT_LABEL: Record<string, MessageKey> = {
  pending_payment: "admin.orderPendingPayment",
  paid: "admin.orderPaid",
  cancelled: "admin.orderCancelled",
  refunded: "admin.orderRefunded",
};

export default function AdminOrders() {
  usePortalTitle("admin.orders");
  return <AdminShell need="orders.view">{actor => <Orders actor={actor} />}</AdminShell>;
}

/* What each stage is called on the desk's filter. */
const DESK_LABEL: Record<DeskView, MessageKey> = {
  all: "admin.deskAll",
  toDo: "admin.deskToDo",
  onTheWay: "admin.deskOnTheWay",
  toCollect: "admin.deskToCollect",
  done: "admin.deskDone",
  cancelled: "admin.deskCancelled",
};

/** A number stored as a Kuwaiti order keeps it (eight digits), as one a phone can dial. */
function callable(phone: string | null | undefined): string | null {
  if (!phone) return null;
  const digits = phone.replace(/\D/g, "");
  return supportNumber(digits.length === 8 ? `965${digits}` : digits);
}


function Orders({ actor }: { actor: Actor }) {
  const { t, tError } = useTranslation();
  const [page, setPage] = useState(1);
  const [open, setOpen] = useState<number | null>(null);
  /* Orders chosen to move along together, and the step asked about. */
  const [chosen, setChosen] = useState<Set<number>>(new Set());
  const [moving, setMoving] = useState<DeskMove | null>(null);
  const [refused, setRefused] = useState<{ reference: string; reason: string }[]>([]);
  const mayMove = can(actor, "orders.manage", actor.kind === "vendor" ? actor.vendorId : undefined);

  /*
   * Where orders stand, and what was searched, in the address: an overview
   * tile opens the desk on "To pack", and a narrowed desk is one a link can
   * keep. Replaced rather than pushed, so Back leaves the desk rather than
   * stepping back through each letter typed.
   */
  const address = useSearch();
  const [, navigate] = useLocation();
  const params = new URLSearchParams(address);
  const asked = params.get("view");
  const view: DeskView = isDeskView(asked) ? asked : "all";
  const term = (params.get("q") ?? "").trim().slice(0, MAX_DESK_SEARCH);
  /* The Kuwaiti days an order was placed between, for a month's accounts; a
     day that is not one is no day. */
  const from = isCalendarDay(params.get("from")) ? params.get("from")! : "";
  const to = isCalendarDay(params.get("to")) ? params.get("to")! : "";
  /* The order the portal's search pressed (`?open=`), opened where it is listed. */
  const openAsked = rowIdFromAddress(params.get("open"));
  const write = (next: { view?: DeskView; q?: string; from?: string; to?: string }) => {
    const query = new URLSearchParams();
    const nextView = next.view ?? view;
    const nextTerm = (next.q ?? term).trim();
    const nextFrom = next.from ?? from;
    const nextTo = next.to ?? to;
    if (nextView !== "all") query.set("view", nextView);
    if (nextTerm) query.set("q", nextTerm);
    if (isCalendarDay(nextFrom)) query.set("from", nextFrom);
    if (isCalendarDay(nextTo)) query.set("to", nextTo);
    const tail = query.toString();
    setPage(1);
    setOpen(null);
    navigate(`/admin/orders${tail ? `?${tail}` : ""}`, { replace: true });
  };

  /* The box keeps what is typed; the address follows once typing pauses, and
     never writes back over the box from its own search coming in. */
  const [typed, setTyped] = useState(term);
  useEffect(() => {
    if (typed.trim() === term) return;
    const timer = setTimeout(() => write({ q: typed }), SEARCH_PAUSE_MS);
    return () => clearTimeout(timer);
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [typed]);
  useEffect(() => {
    if (term !== typed.trim()) setTyped(term);
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [term]);

  const list = trpc.orders.forSeller.useQuery(
    { page, view: view === "all" ? undefined : view, q: term || undefined, from: from || undefined, to: to || undefined },
    { placeholderData: previous => previous },
  );
  /* Opened once it is on the page, and brought into view: the search's press
     lands on the order itself rather than on a list to find it in. */
  const listedOpen = openAsked !== null && (list.data?.rows ?? []).some(row => row.id === openAsked) && !list.isPlaceholderData;
  useEffect(() => {
    if (!listedOpen || openAsked === null) return;
    setOpen(openAsked);
    requestAnimationFrame(() => document.getElementById(`desk-order-${openAsked}`)?.scrollIntoView({ block: "start", behavior: "instant" as ScrollBehavior }));
  }, [listedOpen, openAsked]);
  const counts = list.data?.counts;
  /* What is chosen is what is on screen: a new page, stage or search starts again. */
  useEffect(() => setChosen(new Set()), [page, view, term, from, to]);
  /* Only an order with something still to go along can be chosen: one whose
     every item has arrived, or that was cancelled, has nowhere to move. */
  const movable = (list.data?.rows ?? []).filter(row => row.stage === "toDo" || row.stage === "onTheWay").map(row => row.id);
  const utils = trpc.useUtils();
  const moveMany = trpc.orders.moveMany.useMutation({
    onSuccess: answer => {
      setMoving(null);
      setChosen(new Set());
      setRefused(answer.refused);
      if (answer.lines > 0) toast.success(t("admin.deskMoved", { count: answer.lines }));
      else if (answer.refused.length === 0) toast(t("admin.deskMoveNone"));
      void utils.orders.forSeller.invalidate();
      void utils.orders.forSellerDetail.invalidate();
      void utils.orders.deskCounts.invalidate();
    },
    onError: error => { setMoving(null); toast.error(tError(error.message)); },
  });
  const toggle = (id: number) => setChosen(previous => {
    const next = new Set(previous);
    if (next.has(id)) next.delete(id); else next.add(id);
    return next;
  });

  /*
   * How much attention each order wants (3.6.5), over the page already on
   * screen. Admin-only: the signals name other accounts' behaviour, so the
   * server refuses a vendor and the question is not asked on their behalf.
   */
  const ids = (list.data?.rows ?? []).map(row => row.id);
  const risk = trpc.orders.risk.useQuery({ ids }, { enabled: ids.length > 0 && can(actor, "fraud.view") });
  /* A high-risk order is a notice to the administrators as it is placed, and
     this page is where it is looked at, so opening it reads those. */
  useAlertsRead("orders", can(actor, "fraud.view"));
  const riskFor = (id: number) => risk.data?.find(entry => entry.orderId === id);

  return (
    <>
      <PageHeader
        title={t("admin.orders")}
        description={t("admin.ordersNote")}
        actions={<DeskDownload actor={actor} view={view} term={term} from={from} to={to} />}
      />

      {/* The search has a line of its own, so its hint is read whole, and the
          stages follow it — drawn from the start, their counts filling in, so
          the list does not move down when they arrive. */}
      <div className="mb-4 flex flex-col gap-3">
        {/* What it finds is a line under the box: as the placeholder it was
            cut on a phone, NetLet's even at 390. */}
        {/* On a wide screen the days sit on the search's line: under it they
            were a second row of boxes before the first order. */}
        <div className="flex flex-col gap-3 lg:flex-row lg:items-start lg:gap-4">
          <SearchBox
            className="lg:flex-1"
            value={typed}
            maxLength={MAX_DESK_SEARCH}
            onChange={setTyped}
            onEnter={() => write({ q: typed })}
            label={t("admin.deskSearch")}
            hint={t(actor.kind === "admin" ? "admin.deskSearchHintNetlet" : "admin.deskSearchHint")}
          />
          <DeskDates from={from} to={to} onChange={(nextFrom, nextTo) => write({ from: nextFrom, to: nextTo })} />
        </div>
        <Segmented
          label={t("admin.deskStages")}
          value={view}
          onChange={next => write({ view: next })}
          options={(["all", ...DESK_STAGES] as DeskView[]).map(option => ({
            value: option,
            label: t(DESK_LABEL[option]),
            count: counts ? counts[option] : null,
          }))}
        />
      </div>

      {/* Several orders moved along at once: a day's parcels marked shipped
          in one press rather than an order opened for each. */}
      {mayMove && chosen.size > 0 ? (
        <div role="region" aria-label={t("admin.deskWithSelected")} className="sticky top-2 z-20 mb-3 flex flex-wrap items-center gap-2 rounded-2xl border border-[#cfd9e6] bg-white p-3 shadow-sm">
          <p className="me-auto text-[14px] font-bold text-[#0a285a]">{t("admin.selectedCount", { count: chosen.size })}</p>
          {DESK_MOVES.map(step => (
            <button key={step} type="button" onClick={() => setMoving(step)} className={buttonClass.secondary}>{t(MOVE_LABEL[step])}</button>
          ))}
          <button type="button" onClick={() => setChosen(new Set())} aria-label={t("admin.bulkClear")} title={t("admin.bulkClear")} className="grid size-10 place-items-center rounded-lg text-[#536b8c] hover:bg-[#f0f2f5]"><X className="size-4" aria-hidden /></button>
        </div>
      ) : null}

      {refused.length ? (
        <Notice tone="warning" className="mb-3" action={<button type="button" onClick={() => setRefused([])} aria-label={t("admin.bulkClear")} className="grid size-8 place-items-center rounded-lg hover:bg-[#0a285a]/[.06]"><X className="size-4" aria-hidden /></button>}>
          <p className="font-bold">{t("admin.bulkRefusedTitle", { count: refused.length })}</p>
          <ul className="mt-1 space-y-0.5">
            {refused.map((entry, index) => <li key={`${entry.reference}-${index}`}><bdi dir="ltr" className="font-semibold">{entry.reference}</bdi>: {tError(entry.reason)}</li>)}
          </ul>
        </Notice>
      ) : null}

      {list.isLoading ? (
        <SkeletonRows label={t("admin.loading")} />
      ) : (
        <QueryGate queries={[list]}>
          {() => {
            const rows = list.data?.rows ?? [];
            if (rows.length === 0) {
              if (!term && view === "all" && !from && !to) return <EmptyState title={t("admin.ordersEmpty")} />;
              return (
                <EmptyState
                  title={term ? t("admin.deskNoMatch", { term: isolate(term) }) : t("admin.deskNoneHere")}
                  action={
                    <button type="button" onClick={() => { setTyped(""); write({ view: "all", q: "", from: "", to: "" }); }} className={buttonClass.secondary}>
                      {t("admin.deskShowAll")}
                    </button>
                  }
                />
              );
            }
            const allChosen = movable.length > 0 && movable.every(id => chosen.has(id));
            return (
              <>
                {mayMove && movable.length > 0 ? (
                  <label className="mb-2 inline-flex min-h-10 cursor-pointer items-center gap-2.5 rounded-lg px-1 text-[13px] font-semibold text-[#0a285a]">
                    <input
                      type="checkbox"
                      checked={allChosen}
                      ref={box => { if (box) box.indeterminate = !allChosen && movable.some(id => chosen.has(id)); }}
                      onChange={() => setChosen(allChosen ? new Set() : new Set(movable))}
                      className="size-[18px] cursor-pointer accent-[#0a285a]"
                    />
                    {t("admin.deskSelectPage")}
                  </label>
                ) : null}
                <ul className="space-y-2">
                  {rows.map(row => (
                    <li key={row.id} id={`desk-order-${row.id}`} className="scroll-mt-24">
                      <OrderRow
                        row={row}
                        risk={riskFor(row.id)}
                        open={open === row.id}
                        onToggle={() => setOpen(open === row.id ? null : row.id)}
                        choice={mayMove ? { movable: movable.includes(row.id), chosen: chosen.has(row.id), toggle: () => toggle(row.id) } : undefined}
                      />
                    </li>
                  ))}
                </ul>
                {list.data ? <Pager page={list.data} onPage={setPage} /> : null}
              </>
            );
          }}
        </QueryGate>
      )}

      <ConfirmDialog
        open={moving !== null}
        title={t("admin.deskMoveTitle")}
        body={t(actor.kind === "admin" ? "admin.deskMoveBodyNetlet" : "admin.deskMoveBody", { step: moving ? t(FULFILMENT_LABEL[moving]) : "" })}
        confirmLabel={moving ? t(MOVE_LABEL[moving]) : ""}
        pending={moveMany.isPending}
        onConfirm={() => moving && moveMany.mutate({ orderIds: [...chosen], to: moving })}
        onClose={() => setMoving(null)}
      />
    </>
  );
}

/*
 * The vendor's own figure, not the shopper's basket total. `listOrdersFor`
 * decides which it is — an admin sees the order, a seller sees their own
 * lines — because a shared basket's grand total covers a rival's goods.
 */
type Row = {
  id: number;
  reference: string;
  status: string;
  paymentMethod: string | null;
  placedAt: Date;
  orderTotal: string;
  vendorCount: number;
  stage: DeskStage;
  toPack: number;
  /** Optional: a demo build's rows carry none, and read as nothing struck. */
  placedTotal?: string;
  /** What is in it for the reader: its first items, how many more, who it goes to. */
  preview?: { title: string; quantity: number; photoUrl: string | null }[];
  moreItems?: number;
  deliverTo?: string | null;
};

const SIGNAL_LABEL: Record<string, MessageKey> = {
  newAccountHighValue: "admin.riskNewAccount",
  addressManyAccounts: "admin.riskAddress",
  rapidOrders: "admin.riskRapid",
  refundHistory: "admin.riskRefunds",
  highValueCash: "admin.riskCash",
  firstOrderLargeQuantity: "admin.riskQuantity",
};

type OrderRisk = { orderId: number; risk: RiskLevel; flags: FraudFlag[] };

/**
 * A signal's evidence, with its money formatted.
 *
 * The signals are pure and carry figures as decimal strings, which is right —
 * `Shared/` has no currency formatter and should not — but a bare "481.500" on
 * a page where every other figure reads "KWD 481.500" looks like a different
 * kind of number.
 */
function moneyDetail(
  detail: Record<string, number | string>,
  money: (value: { amount: string; currencyCode: string }) => string,
): Record<string, string | number> {
  return Object.fromEntries(
    Object.entries(detail).map(([key, value]) =>
      key === "total" ? [key, money({ amount: String(value), currencyCode: "KWD" })] : [key, value],
    ),
  );
}

function OrderRow({ row, risk, open, onToggle, choice }: {
  row: Row;
  risk?: OrderRisk;
  open: boolean;
  onToggle: () => void;
  /* The tick box for moving it along with others; absent for somebody who may not move orders. */
  choice?: { movable: boolean; chosen: boolean; toggle: () => void };
}) {
  const { t } = useTranslation();
  const money = useMoney();
  const formatDate = useDateFormat();
  const shown = deskTotal(row.orderTotal, row.placedTotal ?? row.orderTotal);
  const preview = row.preview ?? [];
  /* Lines the row does not name, and lines besides the one pictured. */
  const more = row.moreItems ?? 0;
  const others = Math.max(0, preview.length - 1) + more;

  return (
    <div className={`overflow-hidden rounded-2xl border bg-white ${open ? "border-[#0a285a]/30" : "border-[#e1e7ef]"}`}>
      {/*
        A disclosure rather than a second page. An order is read in order to do
        something to one of its lines, and a round trip through a detail route
        for a two-line order is three clicks to press one button.
      */}
      <div className="flex items-stretch">
      {/* Outside the row's own button, since a box inside a button is not
          HTML. A row with nothing left to move keeps the box's room, so the
          references stay in one column. */}
      {choice ? (
        choice.movable ? (
          <label className="flex shrink-0 cursor-pointer items-center ps-2 sm:ps-3" onClick={event => event.stopPropagation()}>
            <span className="grid size-10 place-items-center">
              <input type="checkbox" checked={choice.chosen} onChange={choice.toggle} aria-label={t("admin.selectProduct", { title: row.reference })} className="size-[18px] cursor-pointer accent-[#0a285a]" />
            </span>
          </label>
        ) : <span aria-hidden className="w-12 shrink-0 sm:w-[3.25rem]" />
      ) : null}
      <button
        type="button"
        onClick={onToggle}
        aria-expanded={open}
        className={`flex min-w-0 flex-1 flex-wrap items-center gap-x-4 gap-y-2 py-3.5 text-start transition hover:bg-[#0a285a]/[.06] sm:pe-5 ${choice ? "pe-4 ps-1" : "px-4 sm:px-5"}`}
      >
        {/* What is in it, first: whoever packs knows an order by its goods,
            not by its number. The first item's photo — today's, for the eye —
            with how many more lines there are on its corner. */}
        {preview.length > 0 ? (
          <span aria-hidden className="relative shrink-0">
            <span className="block size-12 overflow-hidden rounded-xl border border-[#e3e8f0] bg-white">
              <Thumb src={preview[0].photoUrl} alt="" className="size-full object-contain" icon={<Package className="size-5" aria-hidden />} />
            </span>
            {others > 0 ? (
              <span className="absolute -end-1.5 -bottom-1.5 grid h-5 min-w-5 place-items-center rounded-full bg-[#0a285a] px-1 text-[11px] font-bold leading-none text-white ring-2 ring-white">
                <bdi dir="ltr">+{others}</bdi>
              </span>
            ) : null}
          </span>
        ) : null}
        {/* A reference is one unbreakable word; the pills and the total wrap
            under it on a phone rather than squeezing it a letter to a line. */}
        <div className="min-w-[12rem] flex-1">
          <p className="text-[15px] font-bold whitespace-nowrap text-[#0a285a]"><bdi dir="ltr">{row.reference}</bdi></p>
          {/* Its items as the order froze their names, each in its own
              direction; one line, cut where the row ends. */}
          {preview.length > 0 ? (
            <p data-testid="desk-items" className="mt-0.5 truncate text-[13px] font-medium text-[#33415c]">
              {preview.map((item, index) => (
                <span key={index}>
                  {index > 0 ? " · " : null}
                  <bdi>{item.title}</bdi>
                  {item.quantity > 1 ? <> <bdi dir="ltr">×{item.quantity}</bdi></> : null}
                </span>
              ))}
              {more > 0 ? <> · {t("admin.deskMoreItems", { count: more })}</> : null}
            </p>
          ) : null}
          <p className="mt-0.5 text-[13px] ink-muted">
            {formatDate(row.placedAt)}
            {row.deliverTo ? <> · {t("admin.deskGoesTo", { name: isolate(row.deliverTo) })}</> : null}
            {row.vendorCount > 1 ? <> · {t("admin.orderSellers", { count: row.vendorCount })}</> : null}
          </p>
        </div>
        <span className="flex flex-wrap items-center gap-2">
          {/* What the order wants next, then how it is paid. A cancelled one
              says only that, and one whose cash waits to be recorded says only
              that: "Awaiting payment" beside "Cash to record" is one fact twice. */}
          {row.stage === "toDo" ? <Pill tone="warning">{t("admin.deskToPack", { count: row.toPack })}</Pill> : null}
          {row.stage === "onTheWay" ? <Pill tone="navy">{t("admin.deskOnTheWay")}</Pill> : null}
          {row.stage === "toCollect" ? <Pill tone="warning">{t("admin.deskToCollect")}</Pill> : null}
          {row.stage === "cancelled" ? <Pill tone="neutral">{t("admin.deskCancelled")}</Pill> : null}
          {row.stage !== "cancelled" && row.stage !== "toCollect" ? (
            <Pill tone={row.status === "paid" ? "good" : "neutral"}>
              {t(PAYMENT_LABEL[row.status] ?? "admin.orderPendingPayment")}
            </Pill>
          ) : null}
          {/* A badge only when there is something to say: "low" on every row is
              an alert that never stops firing, which teaches people to stop
              reading the one that matters. */}
          {risk && risk.risk !== "low" ? (
            <Pill tone={risk.risk === "high" ? "danger" : "warning"}>{t(risk.risk === "high" ? "admin.riskHigh" : "admin.riskWatch")}</Pill>
          ) : null}
        </span>
        <span className="flex shrink-0 items-center gap-2 text-[15px] font-bold text-[#0a285a]">
          {/* A cancelled or sent-back order says what it was for, struck
              through, rather than "KWD 0" beside "Cancelled". */}
          {shown.struck
            ? <span className="font-semibold ink-muted line-through decoration-1">{money({ amount: shown.amount, currencyCode: "KWD" })}</span>
            : money({ amount: shown.amount, currencyCode: "KWD" })}
          <ChevronDown className={`size-4 text-[#536b8c] transition-transform ${open ? "rotate-180" : ""}`} aria-hidden />
        </span>
      </button>
      </div>

      {/* The evidence, not the verdict: "four accounts have used this address"
          is something an administrator can disagree with, and "risk: high" is
          not. Nothing here has held the order — it is a reason to look. */}
      {open && risk && risk.flags.length > 0 ? (
        <ul className="space-y-1 border-t border-[#eef1f5] bg-[#fffaf0] px-4 py-3 sm:px-5">
          {risk.flags.map(flag => (
            <li key={flag.signal} className={`text-[13px] leading-5 ${flag.serious ? "font-semibold text-[#8c2f22]" : "text-[#5c3f0c]"}`}>
              · {t(SIGNAL_LABEL[flag.signal] ?? "admin.riskWatch", moneyDetail(flag.detail, money))}
            </li>
          ))}
        </ul>
      ) : null}

      {open ? <OrderDetail orderId={row.id} reference={row.reference} /> : null}
    </div>
  );
}

function OrderDetail({ orderId, reference }: { orderId: number; reference: string }) {
  const { t, tError } = useTranslation();
  const money = useMoney();
  const formatDate = useDateFormat();
  const slotWords = useSlotWords();
  const detail = trpc.orders.forSellerDetail.useQuery({ orderId });
  /* Already in the cache: the shell asked it before drawing the page. */
  const me = trpc.inventory.me.useQuery(undefined, { staleTime: FRAME_FRESH_MS });
  const utils = trpc.useUtils();
  const [cancelling, setCancelling] = useState<{ lineId: number; title: string } | null>(null);
  const [collecting, setCollecting] = useState(false);
  const slip = usePrintSlip();

  const refresh = () => {
    void utils.orders.forSellerDetail.invalidate({ orderId });
    void utils.orders.forSeller.invalidate();
    void utils.orders.deskCounts.invalidate();
  };
  /* The server's refusals are message keys ("the cash is in, refund it
     instead"); they were shown raw, as `orders.alreadySettled`. */
  const setFulfilment = trpc.orders.setFulfilment.useMutation({
    onSuccess: () => { setCancelling(null); toast.success(t("admin.fulfilmentSaved")); refresh(); },
    onError: error => { setCancelling(null); toast.error(tError(error.message)); },
  });
  const markCollected = trpc.orders.markCollected.useMutation({
    /* `recorded: false` is a real answer — somebody else pressed it first, or
       the order was never a cash one — so it is reported rather than shown as
       a success the page cannot back up. */
    onSuccess: reply => {
      setCollecting(false);
      if (reply.recorded) toast.success(t("admin.collectedSaved"));
      else toast.error(t("admin.collectedAlready"));
      refresh();
    },
    onError: error => { setCollecting(false); toast.error(tError(error.message)); },
  });
  const movingLine = setFulfilment.isPending ? setFulfilment.variables?.lineId : undefined;

  return (
    <div className="border-t border-[#eef1f5] px-4 py-4 sm:px-5">
      <QueryGate queries={[detail]}>
        {() => {
          const found = detail.data;
          if (!found) return <p className="text-[14px] text-[#536b8c]">{t("admin.orderGone")}</p>;
          const { order, lines } = found;
          /* An administrator sees every line, so knows when this one is the
             last still coming and the order will close; a seller sees only
             their own, and is told the general rule. */
          const closesOrder = found.scope === "admin" && lines.filter(line => line.fulfilment !== "cancelled").length === 1;

          return (
            <>
              <div className="flex flex-wrap items-start justify-between gap-4">
                <div className="min-w-0">
                  {order.subscriptionId ? <div className="mb-2"><Pill tone="navy">{t("subscriptions.repeatOrder")}</Pill></div> : null}
                  <p className="text-[13px] font-semibold text-[#536b8c]">{t("admin.orderDeliverTo")}</p>
                  <p className="mt-1 text-[14px] leading-6 text-[#0a285a]">
                    <span dir="auto" className="font-semibold">{order.contactName ?? t("admin.orderNoName")}</span>
                    <br />
                    {/* The number the shopper gave the driver: NetLet's, and a
                        store's that carries its own parcels, the server says. */}
                    {callable(order.contactPhone) ? (
                      <>
                        <a href={phoneLink(callable(order.contactPhone)!)} className="inline-flex items-center gap-1.5 font-semibold underline decoration-[#0a285a]/30 underline-offset-4">
                          <Phone className="size-3.5" aria-hidden /><bdi dir="ltr">{displayNumber(callable(order.contactPhone)!)}</bdi>
                        </a>
                        <br />
                      </>
                    ) : null}
                    {/* The address the receipt went to, for NetLet's people
                        answering a shopper; a store is not given it. */}
                    {found.scope === "admin" && found.order.email ? (
                      <>
                        <a href={`mailto:${found.order.email}`} className="inline-flex items-center gap-1.5 underline decoration-[#0a285a]/30 underline-offset-4">
                          <Mail className="size-3.5" aria-hidden /><bdi dir="ltr">{found.order.email}</bdi>
                        </a>
                        <br />
                      </>
                    ) : null}
                    <span dir="auto">{order.addressLine ?? t("admin.orderNoAddress")}</span>
                    {order.addressNotes ? <><br /><span dir="auto" className="ink-muted">{order.addressNotes}</span></> : null}
                  </p>
                  <p className="mt-1"><PinLink pin={order.deliveryPin} /></p>
                  {/* The day and time the shopper asked for (0085): a store sees its own. */}
                  {/* What to pack and where it goes, on paper, with no price:
                      a slip goes in the box, and the box may be a present. */}
                  {slipLines(lines).length > 0 ? (
                    <p className="mt-3">
                      <button type="button" onClick={slip.print} className={smallButtonClass.secondary}>
                        <Printer className="size-4" aria-hidden />{t("admin.printSlip")}
                      </button>
                    </p>
                  ) : null}
                  {slip.printing ? (
                    <PackingSlip
                      order={{ reference: order.reference, placedAt: order.placedAt, contactName: order.contactName, phone: callable(order.contactPhone), addressLine: order.addressLine, addressNotes: order.addressNotes }}
                      lines={lines}
                      slots={found.deliverySlots}
                    />
                  ) : null}
                  {found.deliverySlots.map(slot => (
                    <p key={`${slot.vendorId ?? "store"}-${slot.date}`} className="mt-2 flex items-start gap-1.5 text-[13px] font-semibold text-[#0a285a]">
                      <CalendarDays className="mt-0.5 size-4 shrink-0" aria-hidden />
                      <span>
                        {found.scope === "admin" ? <><bdi>{lines.find(line => line.vendorId === slot.vendorId)?.vendorName ?? ""}</bdi> · </> : null}
                        {t("storeDelivery.preferred", { slot: slotWords.slot(slot) })}
                      </span>
                    </p>
                  ))}
                </div>

                {/* Cash is collected once, for the basket — the one thing on
                    this page that is genuinely about the order rather than a
                    line. Absent unless it applies, rather than disabled. It
                    asks first: it settles the order, issues the invoice and
                    ends cancelling. */}
                {canRecordCollection(order) ? (
                  <button type="button" disabled={markCollected.isPending} onClick={() => setCollecting(true)} className={buttonClass.primary}>
                    <Banknote className="size-4" aria-hidden /> {t("admin.markCollected")}
                  </button>
                ) : null}
              </div>

              <h2 className="mt-5 text-[14px] font-bold text-[#0a285a]">{t("admin.orderLines")}</h2>
              <ul className="mt-2 divide-y divide-[#eef1f5] rounded-xl border border-[#e1e7ef]">
                {lines.map(line => {
                  const state = line.fulfilment as FulfilmentState;
                  const netletPacks = me.data && me.data.kind !== "customer" && !mayMoveLine(line.centreId ?? null, me.data.kind);
                  return (
                    <li key={line.id} className="p-3.5">
                      <div className="flex flex-wrap items-start justify-between gap-x-4 gap-y-1">
                        <p className="min-w-0 text-[14px] font-semibold text-[#0a285a]">
                          <span dir="auto">{line.productTitle}</span>
                          {line.variantTitle && !isDefaultVariantTitle(line.variantTitle) ? <span dir="auto" className="font-normal ink-muted"> · {line.variantTitle}</span> : null}
                        </p>
                        <p className="text-[14px] font-bold text-[#0a285a]">
                          <bdi dir="ltr">{line.quantity} ×</bdi> {money({ amount: line.unitPrice, currencyCode: "KWD" })}
                        </p>
                      </div>
                      {/* What was bought with it (3.1.2). The seller is who turns
                          up to fit the thing, so this is not decoration. */}
                      {line.addons.length > 0 ? (
                        <ul className="mt-1 space-y-0.5">
                          {line.addons.map(addon => (
                            <li key={addon.id} dir="auto" className="text-[13px] ink-accent">
                              + {addon.label} · {money({ amount: addon.price, currencyCode: "KWD" })}
                            </li>
                          ))}
                        </ul>
                      ) : null}
                      {/* Where this one went (3.2.6), when it did not go where
                          the rest of the order went. The seller packs the
                          parcels, so two lines for two doors are two parcels —
                          and a desk that does not say so sends both to one. */}
                      {line.destination ? (
                        <p className="mt-1 text-[13px] font-semibold ink-accent" dir="auto">
                          {t("address.lineWent", { label: line.destination.label })}
                          {line.destination.addressLine ? <span className="font-normal ink-muted"> · {line.destination.addressLine}</span> : null}
                        </p>
                      ) : null}
                      {line.destination?.pin ? <p className="mt-1"><PinLink pin={line.destination.pin} /></p> : null}

                      <div className="mt-2.5 flex flex-wrap items-center gap-2">
                        <Pill tone={FULFILMENT_TONE[state] ?? "neutral"}>{t(FULFILMENT_LABEL[state])}</Pill>
                        {line.deliveredAt ? (
                          <span className="inline-flex items-center gap-1 text-[12px] ink-muted">
                            <PackageCheck className="size-3.5" aria-hidden />
                            {t("admin.deliveredOn", { date: formatDate(line.deliveredAt) })}
                          </span>
                        ) : null}
                        <span className="flex-1" />
                        {/* Off NetLet's shelf (4.2): NetLet picks and packs it,
                            so the seller is told rather than offered buttons the
                            server would refuse. */}
                        {netletPacks ? (
                          <span className="inline-flex items-center gap-1.5 text-[12px] font-semibold ink-muted">
                            <Warehouse className="size-3.5" aria-hidden />{t("fulfilment.netletPacks")}
                          </span>
                        ) : nextStates(state).filter(next => !(order.status === "cancelled" && state === "cancelled")).map(next => (
                          /* The states it may move to, each its own button: a
                             select needs a second press to commit and a seller
                             marking twenty parcels shipped presses forty times.
                             Cancelling asks first: it hands units back and
                             changes what the driver collects. */
                          <button
                            key={next}
                            type="button"
                            disabled={movingLine === line.id}
                            onClick={() => next === "cancelled"
                              ? setCancelling({ lineId: line.id, title: line.productTitle })
                              : setFulfilment.mutate({ lineId: line.id, fulfilment: next })}
                            className={next === "cancelled" ? smallButtonClass.quietDanger : smallButtonClass.secondary}
                          >
                            {t(next === "pending" && state === "cancelled" ? "admin.moveToRestore" : MOVE_LABEL[next])}
                          </button>
                        ))}
                      </div>
                    </li>
                  );
                })}
              </ul>

              {/* Damage in transit (3.4.2). Here rather than on the claims page
                  because the lines are here, and a seller who hears a box broke
                  is looking at the order, not at a list of claims. */}
              {me.data && can(me.data, "delivery.fileClaim") ? (
                <TransitDamage
                  orderId={orderId}
                  lines={lines.filter(line => line.fulfilment === "shipped" || line.fulfilment === "delivered" || (line.fulfilment === "returned" && line.deliveredAt))}
                />
              ) : null}

              <ConfirmDialog
                open={cancelling !== null}
                title={t("admin.cancelLineTitle", { product: isolate(cancelling?.title ?? "") })}
                body={t(closesOrder ? "admin.cancelLastLineBody" : "admin.cancelLineBody")}
                confirmLabel={t("admin.moveToCancelled")}
                cancelLabel={t("admin.keepLine")}
                tone="danger"
                pending={setFulfilment.isPending}
                onConfirm={() => cancelling && setFulfilment.mutate({ lineId: cancelling.lineId, fulfilment: "cancelled" })}
                onClose={() => setCancelling(null)}
              />
              <ConfirmDialog
                open={collecting}
                title={t("admin.collectedTitle", { reference })}
                body={t("admin.collectedBody")}
                confirmLabel={t("admin.markCollected")}
                icon={<Banknote className="size-5" aria-hidden />}
                pending={markCollected.isPending}
                onConfirm={() => markCollected.mutate({ orderId })}
                onClose={() => setCollecting(false)}
              />
            </>
          );
        }}
      </QueryGate>
    </div>
  );
}

/**
 * Report a parcel damaged in transit, as the seller or as NetLet.
 *
 * Only lines that left the shelf are offered — a box still on the seller's
 * own shelf is not a delivery company's to pay for. Everything else (which
 * parcel, which company, how much is the most it can be, whether the window is
 * still open) is the server's, and a refusal names what to fix.
 */
function TransitDamage({ orderId, lines }: { orderId: number; lines: { id: number; productTitle: string; lineTotal: string }[] }) {
  const { t, tError } = useTranslation();
  const money = useMoney();
  const utils = trpc.useUtils();
  const [open, setOpen] = useState(false);
  const [chosen, setChosen] = useState<number[]>([]);
  const [amount, setAmount] = useState("");
  const [description, setDescription] = useState("");
  const [evidenceUrl, setEvidenceUrl] = useState("");
  const ceiling = claimCeiling(lines.filter(line => chosen.includes(line.id)));
  const claimsOn = useFeature("damageClaims");
  /* Each problem the server would refuse, said under its box with the press —
     the shop's own form's rule (`ParcelCare`): the browser said two in its own
     words and the button greyed out over the third. */
  const formId = `claim-${orderId}`;
  const check = useFormProblems({
    lines: chosen.length === 0 ? "claims.noLines" : null,
    evidence: evidenceUrl.trim() && !/^https:\/\//i.test(evidenceUrl.trim()) ? "claims.badEvidence" : null,
    description: description.trim() ? null : "claims.needsDescription",
  }, { lines: `${formId}-lines`, evidence: `claim-evidence-${orderId}`, description: `claim-description-${orderId}` });
  const shown = check.shown;
  const close = () => { setOpen(false); check.reset(); };

  const file = trpc.dispatch.claims.file.useMutation({
    onSuccess: () => {
      toast.success(t("claims.filed"));
      close(); setChosen([]); setAmount(""); setDescription(""); setEvidenceUrl("");
      void utils.dispatch.claims.list.invalidate();
    },
    onError: error => toast.error(isMessageKey(error.message) ? t(error.message, { days: String(CLAIM_WINDOW_DAYS) }) : tError(error.message)),
  });

  /* Switched off (2.3): no new claims; open ones are answered on /admin/claims. */
  if (lines.length === 0 || !claimsOn) return null;
  if (!open) {
    return (
      <button type="button" onClick={() => setOpen(true)} className={`${smallButtonClass.quietDanger} mt-4`}>
        <ShieldAlert className="size-4" aria-hidden />{t("claims.reportHeading")}
      </button>
    );
  }

  return (
    <form
      className="mt-4 rounded-xl border border-[#efc6bd] bg-white p-4"
      noValidate
      onSubmit={event => {
        event.preventDefault();
        if (!check.passes()) return;
        file.mutate({ orderId, lineIds: chosen, amount: amount.trim() || ceiling, description, evidenceUrl: evidenceUrl.trim() || null });
      }}
    >
      <h2 className="text-[14px] font-bold text-[#0a285a]">{t("claims.reportHeading")}</h2>
      <p className="mt-1 text-[13px] leading-5 text-[#536b8c]">{t("claims.reportNote")}</p>
      <fieldset id={`${formId}-lines`} className="mt-3" aria-describedby={shown("lines") ? `${formId}-lines-problem` : undefined}>
        <legend className="text-[13px] font-semibold text-[#0a285a]">{t("claims.whichItems")}</legend>
        {lines.map(line => (
          <label key={line.id} className="mt-1.5 flex items-center gap-2 text-[14px] text-[#0a285a]">
            <input
              type="checkbox"
              checked={chosen.includes(line.id)}
              onChange={event => setChosen(event.target.checked ? [...chosen, line.id] : chosen.filter(id => id !== line.id))}
              className="size-4 accent-[#0a285a]"
            />
            <span dir="auto" className="min-w-0 flex-1 truncate">{line.productTitle}</span>
            <span className="text-[13px] text-[#536b8c]">{money({ amount: line.lineTotal, currencyCode: "KWD" })}</span>
          </label>
        ))}
        {shown("lines") ? <ProblemLine id={`${formId}-lines-problem`} className="mt-1.5">{t(shown("lines")!)}</ProblemLine> : null}
      </fieldset>
      <div className="mt-3 grid gap-3 sm:grid-cols-[12rem_minmax(0,1fr)]">
        <div>
          <label htmlFor={`claim-amount-${orderId}`} className="block text-[13px] font-semibold text-[#0a285a]">{t("claims.amountLabel")}</label>
          <input id={`claim-amount-${orderId}`} aria-describedby={`claim-amount-${orderId}-hint`} value={amount} onChange={event => setAmount(event.target.value)} inputMode="decimal" dir="ltr" placeholder={ceiling} className={`${fieldClass} mt-1.5`} />
          <p id={`claim-amount-${orderId}-hint`} className="mt-1 text-[12px] ink-muted">{t("claims.amountHint", { amount: money({ amount: ceiling, currencyCode: "KWD" }) })}</p>
        </div>
        <div>
          <label htmlFor={`claim-evidence-${orderId}`} className="block text-[13px] font-semibold text-[#0a285a]">{t("claims.evidenceLabel")}</label>
          <input
            id={`claim-evidence-${orderId}`}
            value={evidenceUrl}
            onChange={event => setEvidenceUrl(event.target.value)}
            type="url"
            dir="ltr"
            placeholder="https://"
            aria-invalid={shown("evidence") ? true : undefined}
            aria-describedby={shown("evidence") ? `${formId}-evidence-problem` : undefined}
            className={`${fieldClass} mt-1.5`}
          />
          {shown("evidence") ? <ProblemLine id={`${formId}-evidence-problem`} className="mt-1.5">{t(shown("evidence")!)}</ProblemLine> : null}
        </div>
      </div>
      <label htmlFor={`claim-description-${orderId}`} className="mt-3 block text-[13px] font-semibold text-[#0a285a]">{t("claims.descriptionLabel")}</label>
      <textarea
        id={`claim-description-${orderId}`}
        value={description}
        onChange={event => setDescription(event.target.value)}
        maxLength={MAX_CLAIM_DESCRIPTION}
        rows={3}
        dir="auto"
        aria-invalid={shown("description") ? true : undefined}
        aria-describedby={shown("description") ? `${formId}-description-problem` : undefined}
        className={`${textareaClass} mt-1.5`}
      />
      {shown("description") ? <ProblemLine id={`${formId}-description-problem`} className="mt-1.5">{t(shown("description")!)}</ProblemLine> : null}
      <div className="mt-4 flex flex-wrap justify-end gap-2">
        <button type="button" onClick={close} className={smallButtonClass.secondary}>{t("claims.cancel")}</button>
        <button type="submit" disabled={file.isPending} className={smallButtonClass.primary}>{t("claims.submit")}</button>
      </div>
    </form>
  );
}

export { FULFILMENT_STATES };

/**
 * The days an order was placed between, Kuwait's days, either open: a month
 * of orders for the accounts is "From the 1st, To the 30th", and the list, its
 * counts and the download all follow. The browser's own date boxes, which
 * speak `yyyy-mm-dd`; nothing later than today in Kuwait is offered.
 */
function DeskDates({ from, to, onChange }: { from: string; to: string; onChange: (from: string, to: string) => void }) {
  const { t } = useTranslation();
  const today = kuwaitDay(new Date());
  return (
    /* From `lg` one line beside the search: the group's name is read, not
       drawn (the two labels say it), and each label sits before its box. */
    <fieldset className="relative flex flex-wrap items-end gap-3 lg:shrink-0 lg:flex-nowrap lg:items-center">
      <legend className="mb-1.5 text-[13px] font-semibold text-[#0a285a] lg:sr-only">{t("admin.deskDates")}</legend>
      <label className="grid gap-1 text-[13px] ink-muted lg:flex lg:shrink-0 lg:items-center lg:gap-2 lg:whitespace-nowrap">
        {t("admin.deskFrom")}
        <input type="date" value={from} max={to || today} onChange={event => onChange(event.target.value, to)} className={`${fieldClass} max-w-44 lg:min-w-40`} />
      </label>
      <label className="grid gap-1 text-[13px] ink-muted lg:flex lg:shrink-0 lg:items-center lg:gap-2 lg:whitespace-nowrap">
        {t("admin.deskTo")}
        <input type="date" value={to} min={from || undefined} max={today} onChange={event => onChange(from, event.target.value)} className={`${fieldClass} max-w-44 lg:min-w-40`} />
      </label>
      {from || to ? (
        <button type="button" onClick={() => onChange("", "")} className={buttonClass.secondary}>{t("admin.deskAnyDate")}</button>
      ) : null}
    </fieldset>
  );
}

/**
 * The orders the desk lists, as a CSV file for the accounts: the stage and
 * the search as they stand, one row per item, newest first, never the
 * shopper's name, address, phone or email (`orders.deskExport`). Built in
 * the page's language, since it is the reader's own spreadsheet.
 */
function DeskDownload({ actor, view, term, from, to }: { actor: Actor; view: DeskView; term: string; from: string; to: string }) {
  const { t, tError } = useTranslation();
  const exported = trpc.orders.deskExport.useMutation({
    onSuccess: answer => {
      if (answer.orders.length === 0) {
        toast(t("admin.deskExportNone"));
        return;
      }
      const withStore = actor.kind === "admin";
      const file = deskCsv(answer.orders, {
        headers: [
          t("admin.csvOrder"), t("admin.csvPlaced"), t("admin.csvStage"), t("admin.csvPayment"),
          t("admin.csvItem"), t("admin.csvOption"), t("admin.csvSku"), t("admin.csvQuantity"),
          t("admin.csvItemTotal"), t("admin.csvItemStatus"),
          ...(withStore ? [t("admin.csvStore")] : []),
        ],
        stage: stage => (isDeskView(stage) ? t(DESK_LABEL[stage]) : stage),
        payment: order => {
          const method = order.paymentMethod && isStoreMethod(order.paymentMethod) ? t(storeMethodKey(order.paymentMethod)) : order.paymentMethod ?? "";
          const state = PAYMENT_LABEL[order.status] ? t(PAYMENT_LABEL[order.status]) : order.status;
          return method ? `${method} · ${state}` : state;
        },
        fulfilment: state => ((FULFILMENT_STATES as readonly string[]).includes(state) ? t(FULFILMENT_LABEL[state as FulfilmentState]) : state),
        withStore,
      });
      const link = document.createElement("a");
      const url = URL.createObjectURL(new Blob([file], { type: "text/csv;charset=utf-8" }));
      link.href = url;
      link.download = deskCsvName();
      document.body.append(link);
      link.click();
      link.remove();
      setTimeout(() => URL.revokeObjectURL(url), 1000);
      toast.success(answer.capped
        ? t("admin.deskExportCapped", { count: answer.orders.length })
        : t("admin.deskExported", { count: answer.orders.length }));
    },
    onError: error => toast.error(tError(error.message)),
  });
  return (
    <button
      type="button"
      /* Once a press, so a double-click downloads one file. */
      onClick={() => sendOnce(exported, { view: view === "all" ? undefined : view, q: term || undefined, from: from || undefined, to: to || undefined })}
      aria-busy={exported.isPending}
      className={buttonClass.secondary}
    >
      <Download className="size-4" aria-hidden />
      {exported.isPending ? t("admin.deskExporting") : t("admin.deskExport")}
    </button>
  );
}
