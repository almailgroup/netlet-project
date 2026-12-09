/**
 * A driver's day on NetLet Delivery (delivery.netlet.net, on the owner's
 * word). The same board the dispatch desk reads (`dispatch.board`, scoped by
 * the server to the driver's company), drawn for somebody at a door:
 *
 * - **To collect** — every parcel the company was given and the store has
 *   ready. First come, on the owner's choice: "Collected" makes it this
 *   driver's (`carried_by`).
 * - **On my way** — the parcels this driver collected: where they go, how to
 *   call, what to collect at the door, and the three things to do there —
 *   scan the shopper's code, mark it delivered, or say it could not be.
 * - **Delivered** — what this driver handed over today.
 *
 * **The payment is the loudest line on a card**, because it is the one a
 * driver gets wrong at a cost: cash to collect in amber with the amount
 * large, paid online in green with "collect nothing". Cash is the order's
 * figure, once, however many of its parcels the driver carries.
 *
 * The board is asked again every 20 seconds while the page is open, so a
 * shopper paying online while the van is on its way changes the card.
 */
import { useMemo, useState, type ReactNode } from "react";
import { Link } from "wouter";
import { toast } from "sonner";
import {
  Banknote,
  BadgeCheck,
  CalendarDays,
  ChevronDown,
  DoorClosed,
  MapPin,
  PackageCheck,
  Phone,
  ScanLine,
  Store,
  Warehouse,
  Zap,
} from "lucide-react";
import { AdminShell } from "@/components/admin/AdminShell";
import { AttemptDialog } from "@/components/admin/delivery/AttemptDialog";
import { ShareLocation } from "@/components/admin/ShareLocation";
import { EmptyState, Pill, SkeletonRows } from "@/components/admin/ui";
import { QueryGate } from "@/components/ui/QueryGate";
import { METHOD_NAME } from "@/components/account/OrderHandover";
import { usePortalTitle } from "@/hooks/usePortalTitle";
import { useDateTimeFormat } from "@/hooks/useDateFormat";
import { useSlotWords } from "@/hooks/useSlotWords";
import { useMoney, useTranslation } from "@/hooks/useTranslation";
import { sendOnce } from "@/lib/pressGate";
import { trpc } from "@/lib/trpc";
import { ORDER_CEILING_NOTE } from "@/lib/dispatchCeiling";
import { zoneLabel } from "@shared/customer";
import { mapsLink } from "@shared/commerce/geo";
import { mapsLink as addressMapsLink } from "@shared/commerce/contact";
import { ATTEMPT_REASON_KEY } from "@shared/commerce/deliveryAttempts";
import { cashToCollect, collectsCash, deliveredToday, dialLink, mine } from "@shared/commerce/driverDay";
import type { inferRouterOutputs } from "@trpc/server";
import type { AppRouter } from "../../../../../../Backend/src/routes/index";

type Parcel = inferRouterOutputs<AppRouter>["dispatch"]["board"]["parcels"][number];
type Tab = "collect" | "way" | "done";

/** How often the board is asked again while the page is open. */
const REFRESH_MS = 20_000;

export default function DeliveryToday() {
  usePortalTitle("driver.navToday");
  return <AdminShell need="delivery.view">{() => <Today />}</AdminShell>;
}

function Today() {
  const { t, tError, locale } = useTranslation();
  const money = useMoney();
  const [tab, setTab] = useState<Tab>("way");
  const [attemptFor, setAttemptFor] = useState<{ orderId: number; key: string; reference: string } | null>(null);
  const live = { refetchInterval: REFRESH_MS, refetchOnWindowFocus: true } as const;
  const waiting = trpc.dispatch.board.useQuery({ state: "waiting" }, live);
  const transit = trpc.dispatch.board.useQuery({ state: "transit" }, live);
  const done = trpc.dispatch.board.useQuery({ state: "done" }, live);
  const utils = trpc.useUtils();

  const refresh = () => void utils.dispatch.board.invalidate();
  const move = trpc.dispatch.move.useMutation({
    onSuccess: (_answer, variables) => {
      toast.success(t(variables.to === "shipped" ? "driver.collected" : "driver.delivered"));
      refresh();
    },
    onError: error => toast.error(tError(error.message)),
  });

  const toCollect = waiting.data?.parcels ?? [];
  const mineOnWay = useMemo(() => mine(transit.data?.parcels ?? []), [transit.data]);
  const othersOnWay = (transit.data?.parcels.length ?? 0) - mineOnWay.length;
  const doneToday = useMemo(() => deliveredToday(mine(done.data?.parcels ?? [])), [done.data]);
  const cash = cashToCollect(mineOnWay);
  const attemptsOpen = Boolean(transit.data?.attemptsOpen);
  const moving = move.isPending ? `${move.variables?.orderId}-${move.variables?.key}` : null;

  const tabs: { id: Tab; label: string; count: number | null }[] = [
    { id: "collect", label: t("driver.tabCollect"), count: waiting.data ? toCollect.length : null },
    { id: "way", label: t("driver.tabOnWay"), count: transit.data ? mineOnWay.length : null },
    { id: "done", label: t("driver.tabDone"), count: done.data ? doneToday.length : null },
  ];
  const shown = tab === "collect" ? waiting : tab === "way" ? transit : done;
  const list: Parcel[] = tab === "collect" ? toCollect : tab === "way" ? mineOnWay : doneToday;

  return (
    <>
      <h1 className="text-[22px] font-extrabold leading-7">{t("driver.todayTitle")}</h1>
      <p className="mt-1 text-[14px] leading-5 ink-muted">{t("driver.todayNote")}</p>

      <div className="mt-4">
        <ShareLocation />
      </div>

      {/* The three lists, each with how many it holds. A tab row is one stop
          for the keyboard, buttons in a named group (it narrows a list). */}
      <div role="group" aria-label={t("driver.todayTitle")} className="sticky top-16 z-20 -mx-4 bg-[#f4f6fb] px-4 pb-3 pt-1">
        <div className="grid grid-cols-3 gap-1 rounded-2xl border border-[#e3e8f0] bg-white p-1">
          {tabs.map(entry => (
            <button
              key={entry.id}
              type="button"
              aria-pressed={tab === entry.id}
              onClick={() => setTab(entry.id)}
              className={`flex min-h-12 flex-col items-center justify-center rounded-xl px-1 text-[13px] font-bold leading-4 ${tab === entry.id ? "bg-[#0a285a] text-white" : "text-[#3d5376] hover:bg-[#0a285a]/[.06]"}`}
            >
              <span className="text-[18px] leading-6 tabular-nums">{entry.count ?? "–"}</span>
              <span>{entry.label}</span>
            </button>
          ))}
        </div>
      </div>

      {/* What is in hand at the doors still to visit: one figure per order. */}
      {tab === "way" && cash.orders > 0 ? (
        <div className="mb-3 flex items-center gap-3 rounded-2xl bg-[#fff4e5] px-4 py-3 text-[#5c3410]">
          <Banknote className="size-6 shrink-0" aria-hidden />
          <p className="min-w-0 text-[14px] leading-5">
            <span className="block font-extrabold">{t("driver.cashTotal", { amount: money({ amount: cash.amount, currencyCode: "KWD" }) })}</span>
            {t("driver.cashOrders", { count: cash.orders })}
          </p>
        </div>
      ) : null}

      {shown.isLoading ? (
        <SkeletonRows rows={3} label={t("admin.loading")} />
      ) : (
        <QueryGate queries={[shown]}>
          {() => (
            list.length === 0 ? (
              <EmptyState title={t(tab === "collect" ? "driver.noneToCollect" : tab === "way" ? "driver.noneOnWay" : "driver.noneDone")}>
                {tab === "way" && toCollect.length > 0 ? (
                  <button type="button" onClick={() => setTab("collect")} className="mt-3 text-[14px] font-bold text-[#0a285a] underline underline-offset-2">
                    {t("driver.goCollect", { count: toCollect.length })}
                  </button>
                ) : null}
              </EmptyState>
            ) : (
              <ul className="space-y-3">
                {list.map(parcel => {
                  const id = `${parcel.orderId}-${parcel.key}`;
                  return (
                    <ParcelCard
                      key={id}
                      parcel={parcel}
                      tab={tab}
                      locale={locale}
                      busy={moving === id}
                      attemptsOpen={attemptsOpen}
                      onCollect={() => sendOnce(move, { orderId: parcel.orderId, key: parcel.key, to: "shipped" })}
                      onDelivered={() => sendOnce(move, { orderId: parcel.orderId, key: parcel.key, to: "delivered" })}
                      onAttempt={() => setAttemptFor({ orderId: parcel.orderId, key: parcel.key, reference: parcel.reference })}
                    />
                  );
                })}
              </ul>
            )
          )}
        </QueryGate>
      )}

      {tab === "way" && othersOnWay > 0 ? (
        <p className="mt-4 text-[13px] ink-muted">{t("driver.others", { count: othersOnWay })}</p>
      ) : null}
      {shown.data?.truncated ? <p className="mt-4 text-[13px] ink-muted">{t("dispatch.truncated", { count: ORDER_CEILING_NOTE })}</p> : null}

      <AttemptDialog
        parcel={attemptFor}
        onClose={() => setAttemptFor(null)}
        onRecorded={() => { setAttemptFor(null); refresh(); }}
      />
    </>
  );
}

function ParcelCard({ parcel, tab, locale, busy, attemptsOpen, onCollect, onDelivered, onAttempt }: {
  parcel: Parcel;
  tab: Tab;
  locale: "en" | "ar";
  busy: boolean;
  attemptsOpen: boolean;
  onCollect: () => void;
  onDelivered: () => void;
  onAttempt: () => void;
}) {
  const { t } = useTranslation();
  const money = useMoney();
  const when = useDateTimeFormat();
  const slotWords = useSlotWords();
  const arabic = locale === "ar";
  /* The parcel's own door when it has one, the order's otherwise — never a guess at which. */
  const door = parcel.destination
    ? { label: parcel.destination.label, line: parcel.destination.addressLine, name: parcel.destination.contactName, phone: parcel.destination.contactPhone, pin: parcel.destination.pin, notes: null as string | null, governorate: null as string | null }
    : { label: null, line: parcel.orderAddress.addressLine, name: parcel.orderAddress.contactName, phone: parcel.orderAddress.contactPhone, pin: parcel.orderAddress.pin, notes: parcel.orderAddress.addressNotes, governorate: parcel.orderAddress.governorate };
  const storeName = parcel.pickup ? (arabic && parcel.pickup.nameAr ? parcel.pickup.nameAr : parcel.pickup.name) : parcel.vendorName;
  const shopperCall = dialLink(door.phone);
  const storeCall = dialLink(parcel.pickup?.phone);
  const area = zoneLabel(door.governorate, arabic);

  return (
    <li className="overflow-hidden rounded-2xl border border-[#e3e8f0] bg-white shadow-[0_1px_2px_rgba(10,40,90,0.05)]">
      <div className="p-4">
        <div className="flex flex-wrap items-start justify-between gap-2">
          <div className="min-w-0">
            <p className="text-[16px] font-extrabold leading-6">{storeName ? <bdi>{storeName}</bdi> : t("track.parcel")}</p>
            <p className="text-[13px] ink-muted"><bdi dir="ltr">{parcel.reference}</bdi> · {parcel.items === 1 ? t("dispatch.itemsOne") : t("dispatch.items", { count: parcel.items })}</p>
          </div>
          <div className="flex flex-wrap items-center gap-1.5">
            {parcel.fast && parcel.state !== "delivered" ? <Pill tone="warning"><Zap className="size-3.5" aria-hidden />{t("dispatch.fastParcel")}</Pill> : null}
            {parcel.member && parcel.state !== "delivered" ? <Pill tone="navy"><BadgeCheck className="size-3.5" aria-hidden />{t("membership.priority")}</Pill> : null}
          </div>
        </div>

        {/* The payment, loudest: what the driver collects at the door. */}
        {parcel.state !== "delivered" ? <PaymentLine parcel={parcel} money={money} /> : null}

        {/* Where to collect it, while it is still to collect. */}
        {tab === "collect" ? (
          <Place icon={parcel.collectFrom ? <Warehouse className="size-4" aria-hidden /> : <Store className="size-4" aria-hidden />} title={t("driver.collectFrom")}>
            {parcel.collectFrom ? (
              <>
                <span className="block font-semibold"><bdi>{parcel.collectFrom.name}</bdi></span>
                <span className="block"><bdi>{parcel.collectFrom.addressLine}</bdi></span>
              </>
            ) : parcel.pickup ? (
              <>
                <span className="block font-semibold"><bdi>{storeName}</bdi></span>
                {parcel.pickup.addressLine ? <span className="block" dir="auto">{parcel.pickup.addressLine}</span> : <span className="block ink-muted">{t("driver.noStoreAddress")}</span>}
                {parcel.pickup.governorate ? <span className="block ink-muted">{zoneLabel(parcel.pickup.governorate, arabic)}</span> : null}
              </>
            ) : <span className="block ink-muted">{t("driver.noStoreAddress")}</span>}
            {storeCall || parcel.pickup?.addressLine ? (
              <span className="mt-2 flex flex-wrap gap-2">
                {storeCall ? <ActionLink href={storeCall} icon={<Phone className="size-4" aria-hidden />}>{t("driver.callStore")}</ActionLink> : null}
                {parcel.pickup?.addressLine ? <ActionLink href={addressMapsLink(`${parcel.pickup.addressLine}, Kuwait`)} external icon={<MapPin className="size-4" aria-hidden />}>{t("driver.directions")}</ActionLink> : null}
              </span>
            ) : null}
          </Place>
        ) : null}

        {/* Where it goes. */}
        <Place icon={<MapPin className="size-4" aria-hidden />} title={tab === "done" ? t("driver.deliveredTo") : t("driver.deliverTo")}>
          {door.label ? <span className="block font-semibold"><bdi>{door.label}</bdi></span> : null}
          {door.line ? <span className="block" dir="auto">{door.line}</span> : <span className="block ink-muted">{t("driver.noAddress")}</span>}
          {area ? <span className="block ink-muted">{area}</span> : null}
          {door.name ? <span className="block"><bdi>{door.name}</bdi></span> : null}
          {door.notes ? <span className="mt-1 block rounded-lg bg-[#f4f6fb] px-2.5 py-1.5 text-[13px]" dir="auto">{door.notes}</span> : null}
          {tab !== "done" && (shopperCall || door.pin) ? (
            <span className="mt-2 flex flex-wrap gap-2">
              {shopperCall ? <ActionLink href={shopperCall} icon={<Phone className="size-4" aria-hidden />}>{t("driver.callShopper")}</ActionLink> : null}
              {door.pin ? <ActionLink href={mapsLinkOfPin(door.pin)} external icon={<MapPin className="size-4" aria-hidden />}>{t("pin.openInMaps")}</ActionLink> : null}
            </span>
          ) : null}
        </Place>

        {parcel.preferredSlot && tab !== "done" ? (
          <p className="mt-3 flex items-start gap-2 text-[14px] font-semibold">
            <CalendarDays className="mt-0.5 size-4 shrink-0" aria-hidden />
            <span>{t("storeDelivery.preferred", { slot: slotWords.slot(parcel.preferredSlot) })}</span>
          </p>
        ) : null}

        {tab === "done" && parcel.deliveredAt ? (
          <p className="mt-3 flex items-center gap-2 text-[14px] font-semibold text-[#1f6a35]">
            <PackageCheck className="size-4" aria-hidden />{t("driver.deliveredAt", { when: when(parcel.deliveredAt) })}
          </p>
        ) : null}

        {/* The attempts already made on it: when, why, by whom. */}
        {parcel.attempts.length > 0 && tab !== "done" ? (
          <ul className="mt-3 space-y-1.5">
            {parcel.attempts.map((attempt, index) => (
              <li key={index} className="flex items-start gap-2 rounded-xl bg-[#fff8ef] px-3 py-2 text-[13px] leading-5 text-[#5c3410]">
                <DoorClosed className="mt-0.5 size-4 shrink-0" aria-hidden />
                <span className="min-w-0">
                  <span className="font-bold">{t("driver.triedAt", { when: when(attempt.at) })}</span>{" "}
                  {t(ATTEMPT_REASON_KEY[attempt.reason])}
                  {attempt.note ? <span className="block" dir="auto">{attempt.note}</span> : null}
                </span>
              </li>
            ))}
          </ul>
        ) : null}

        {/* What is in it, folded: a driver checks it once, at the store. */}
        <details className="group mt-3 rounded-xl border border-[#e3e8f0]">
          <summary className="flex min-h-11 cursor-pointer list-none items-center justify-between gap-2 px-3.5 text-[14px] font-semibold [&::-webkit-details-marker]:hidden">
            {t("driver.whatsInside")}
            <ChevronDown className="size-4 transition group-open:rotate-180" aria-hidden />
          </summary>
          <ul className="divide-y divide-[#f0f2f6] border-t border-[#eef1f5]">
            {parcel.lines.map(line => (
              <li key={line.lineId} className="flex gap-2 px-3.5 py-2 text-[14px]">
                <bdi dir="ltr" className="shrink-0 font-semibold tabular-nums">{line.quantity} ×</bdi>
                <span dir="auto" className="min-w-0">{line.productTitle}{line.variantTitle && line.variantTitle !== "Default" ? <span className="ink-muted"> · {line.variantTitle}</span> : null}</span>
              </li>
            ))}
          </ul>
        </details>
      </div>

      {tab === "collect" ? (
        <div className="border-t border-[#eef1f5] bg-[#fafbfd] p-3">
          <button type="button" disabled={busy} onClick={onCollect} className="flex h-12 w-full items-center justify-center gap-2 rounded-xl bg-[#0a285a] text-[15px] font-bold text-white hover:bg-[#0d3372] disabled:opacity-60">
            <PackageCheck className="size-5" aria-hidden />{t("driver.collectedButton")}
          </button>
        </div>
      ) : tab === "way" ? (
        <div className="grid gap-2 border-t border-[#eef1f5] bg-[#fafbfd] p-3">
          <Link href={`/admin/dispatch/scan?order=${parcel.orderId}`} className="flex h-12 w-full items-center justify-center gap-2 rounded-xl bg-[#0a285a] text-[15px] font-bold text-white hover:bg-[#0d3372]">
            <ScanLine className="size-5" aria-hidden />{t("dispatch.scanAtDoor")}
          </Link>
          <div className={`grid gap-2 ${attemptsOpen ? "grid-cols-2" : ""}`}>
            <button type="button" disabled={busy} onClick={onDelivered} className="flex h-12 items-center justify-center gap-2 rounded-xl border border-[#cfd9e6] bg-white px-2 text-[14px] font-bold hover:bg-[#f0f2f5] disabled:opacity-60">
              <PackageCheck className="size-4" aria-hidden />{t("driver.deliveredButton")}
            </button>
            {/* Drawn only once 0096 is pasted, so it never answers "not open yet". */}
            {attemptsOpen ? (
              <button type="button" onClick={onAttempt} className="flex h-12 items-center justify-center gap-2 rounded-xl border border-[#efc6bd] bg-white px-2 text-[14px] font-bold text-[#8c2f22] hover:bg-[#fdeceb]">
                <DoorClosed className="size-4" aria-hidden />{t("driver.couldNot")}
              </button>
            ) : null}
          </div>
        </div>
      ) : null}
    </li>
  );
}

/** The payment at the door, in the words and colours that cannot be misread. */
function PaymentLine({ parcel, money }: { parcel: Parcel; money: ReturnType<typeof useMoney> }) {
  const { t } = useTranslation();
  if (parcel.paidOnline) {
    return (
      <p className="mt-3 flex items-center gap-2 rounded-xl bg-[#e9f5ec] px-3.5 py-2.5 text-[14px] font-bold text-[#1f6a35]">
        <BadgeCheck className="size-5 shrink-0" aria-hidden />
        {t("driver.paidOnline", { method: t(METHOD_NAME[parcel.paidOnline.method]) })}
      </p>
    );
  }
  if (collectsCash(parcel)) {
    return (
      <div className="mt-3 flex items-center gap-3 rounded-xl bg-[#fff4e5] px-3.5 py-2.5 text-[#5c3410]">
        <Banknote className="size-6 shrink-0" aria-hidden />
        <p className="min-w-0 leading-tight">
          <span className="block text-[12px] font-bold">{t("driver.collectCash")}</span>
          <span className="block text-[22px] font-extrabold tabular-nums">{money({ amount: parcel.orderTotal, currencyCode: "KWD" })}</span>
          <span className="block text-[12px]">{t("driver.wholeOrder")}</span>
        </p>
      </div>
    );
  }
  if (parcel.paymentMethod === "cod") {
    return <p className="mt-3 rounded-xl bg-[#e9f5ec] px-3.5 py-2.5 text-[14px] font-bold text-[#1f6a35]">{t("dispatch.cashPaid")}</p>;
  }
  return null;
}

function Place({ icon, title, children }: { icon: ReactNode; title: string; children: ReactNode }) {
  return (
    <div className="mt-3 flex gap-2.5">
      <span aria-hidden className="mt-0.5 grid size-7 shrink-0 place-items-center rounded-full bg-[#eef2f9] text-[#0a285a]">{icon}</span>
      <div className="min-w-0 text-[14px] leading-5">
        <p className="text-[12px] font-bold ink-muted">{title}</p>
        {children}
      </div>
    </div>
  );
}

function ActionLink({ href, external, icon, children }: { href: string; external?: boolean; icon: ReactNode; children: ReactNode }) {
  return (
    <a
      href={href}
      {...(external ? { target: "_blank", rel: "noopener noreferrer" } : {})}
      className="inline-flex h-10 items-center gap-1.5 rounded-xl border border-[#cfd9e6] bg-white px-3 text-[13px] font-bold text-[#0a285a] hover:bg-[#f0f2f5]"
    >
      {icon}{children}
    </a>
  );
}

const mapsLinkOfPin = (pin: { lat: number; lng: number }): string => mapsLink(pin);
