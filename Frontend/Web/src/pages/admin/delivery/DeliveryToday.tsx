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
  Navigation,
  Package,
  PackageCheck,
  Phone,
  ScanLine,
  Store,
  Truck,
  Warehouse,
  Zap,
} from "lucide-react";
import { AdminShell } from "@/components/admin/AdminShell";
import { AttemptDialog } from "@/components/admin/delivery/AttemptDialog";
import { ShareLocation } from "@/components/admin/ShareLocation";
import { Pill, SkeletonRows } from "@/components/admin/ui";
import { QueryGate } from "@/components/ui/QueryGate";
import { METHOD_NAME } from "@/components/account/OrderHandover";
import { usePortalTitle } from "@/hooks/usePortalTitle";
import { SHOP_TIME_ZONE, useDateTimeFormat } from "@/hooks/useDateFormat";
import { useAuth } from "@/hooks/useAuth";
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

/**
 * Each list's look: its icon, and the tint its icon sits on. The colours say
 * which list a tile is before its word does — amber for what is waiting at a
 * store, navy for what is in the van, green for what is handed over.
 */
const TAB_LOOK: Record<Tab, { icon: typeof Store; tint: string; ink: string }> = {
  collect: { icon: Store, tint: "bg-[#fff1e0]", ink: "text-[#9a4b0a]" },
  way: { icon: Truck, tint: "bg-[#e6ecf6]", ink: "text-[#0a285a]" },
  done: { icon: PackageCheck, tint: "bg-[#e6f4ea]", ink: "text-[#1f6a35]" },
};

function Today() {
  const { t, tError, locale, isArabic } = useTranslation();
  const money = useMoney();
  const { user } = useAuth();
  const [tab, setTab] = useState<Tab>("way");
  const [attemptFor, setAttemptFor] = useState<{ orderId: number; key: string; reference: string } | null>(null);
  const live = { refetchInterval: REFRESH_MS, refetchOnWindowFocus: true } as const;
  const waiting = trpc.dispatch.board.useQuery({ state: "waiting" }, live);
  const transit = trpc.dispatch.board.useQuery({ state: "transit" }, live);
  const done = trpc.dispatch.board.useQuery({ state: "done" }, live);
  const me = trpc.dispatch.me.useQuery(undefined, { staleTime: 60_000 });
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

  /* The driver's first name as typed, the account menu's rule; an address is
     no greeting, so a login with no name is greeted without one. */
  const firstName = user?.name?.trim().split(/\s+/)[0] ?? "";
  const company = me.data && me.data.kind === "courier" ? (isArabic && me.data.nameAr ? me.data.nameAr : me.data.name) : null;
  const today = new Date().toLocaleDateString(isArabic ? "ar-KW-u-nu-latn" : "en-GB", { weekday: "long", day: "numeric", month: "long", timeZone: SHOP_TIME_ZONE });

  return (
    <>
      {/* The day at a glance, on the bar's navy: who, which company, today,
          and the three lists as big tiles. A phone's band runs edge to edge;
          a wide screen's hangs from the bar with rounded corners. */}
      <section aria-labelledby="driver-day" className="-mx-4 -mt-5 mb-5 bg-[#0a1f45] px-4 pb-5 pt-4 text-white md:mx-0 md:rounded-b-[28px] md:px-6 md:pb-6">
        <div className="lg:flex lg:items-end lg:justify-between lg:gap-8">
          <div className="min-w-0">
            <h1 id="driver-day" className="text-[24px] font-extrabold leading-8">
              {firstName ? t("driver.hello", { name: firstName }) : t("driver.todayTitle")}
            </h1>
            <p className="mt-0.5 text-[14px] leading-5 text-white/75">
              {company ? <><bdi>{company}</bdi> · </> : null}{today}
            </p>
          </div>
          {/* The three lists, each with how many it holds: buttons in a named
              group (it narrows a list), one press each. */}
          <div role="group" aria-label={t("driver.todayTitle")} className="mt-4 grid grid-cols-3 gap-2 lg:mt-0 lg:w-[33rem] lg:shrink-0">
            {tabs.map(entry => {
              const look = TAB_LOOK[entry.id];
              const Icon = look.icon;
              const chosen = tab === entry.id;
              return (
                <button
                  key={entry.id}
                  type="button"
                  aria-pressed={chosen}
                  onClick={() => setTab(entry.id)}
                  className={`flex min-h-[8.5rem] flex-col items-center justify-start gap-1.5 rounded-2xl px-1.5 pb-3 pt-3.5 text-center transition-colors sm:flex-row sm:items-center sm:justify-start sm:gap-3 sm:px-3.5 sm:py-3 sm:text-start lg:min-h-0 ${chosen ? "bg-white text-[#0a285a] shadow-[0_6px_18px_rgba(0,0,0,0.18)]" : "bg-white/[.07] text-white hover:bg-white/[.12]"}`}
                >
                  <span aria-hidden className={`grid size-12 shrink-0 place-items-center rounded-2xl ${chosen ? `${look.tint} ${look.ink}` : "bg-white/[.12] text-white"}`}>
                    <Icon className="size-7" />
                  </span>
                  <span className="min-w-0">
                    <span className="block text-[26px] font-extrabold leading-8 tabular-nums">{entry.count ?? "–"}</span>
                    <span className="block text-[13px] font-bold leading-4">{entry.label}</span>
                  </span>
                </button>
              );
            })}
          </div>
        </div>
      </section>

      <ShareLocation variant="driver" />

      {/* What is in hand at the doors still to visit: one figure per order. */}
      {tab === "way" && cash.orders > 0 ? (
        <div className="mt-4 flex items-center gap-3.5 rounded-3xl bg-[#fff4e5] px-4 py-3.5 text-[#5c3410]">
          <span aria-hidden className="grid size-12 shrink-0 place-items-center rounded-2xl bg-white/70"><Banknote className="size-7" /></span>
          <p className="min-w-0 text-[14px] leading-5">
            <span className="block text-[17px] font-extrabold leading-6">{t("driver.cashTotal", { amount: money({ amount: cash.amount, currencyCode: "KWD" }) })}</span>
            {t("driver.cashOrders", { count: cash.orders })}
          </p>
        </div>
      ) : null}

      <div className="mt-5">
        {shown.isLoading ? (
          <SkeletonRows rows={3} label={t("admin.loading")} />
        ) : (
          <QueryGate queries={[shown]}>
            {() => (
              list.length === 0 ? (
                <Empty tab={tab}>
                  {tab === "way" && toCollect.length > 0 ? (
                    <button type="button" onClick={() => setTab("collect")} className="mt-5 inline-flex h-12 items-center gap-2 rounded-2xl bg-[#0a285a] px-5 text-[15px] font-bold text-white hover:bg-[#0d3372]">
                      <Store className="size-5" aria-hidden />{t("driver.goCollect", { count: toCollect.length })}
                    </button>
                  ) : tab === "way" ? (
                    <Link href="/admin/dispatch/scan" className="mt-5 inline-flex h-12 items-center gap-2 rounded-2xl border border-[#cfd9e6] bg-white px-5 text-[15px] font-bold text-[#0a285a] hover:bg-[#f0f2f5]">
                      <ScanLine className="size-5" aria-hidden />{t("driver.scanCode")}
                    </Link>
                  ) : null}
                </Empty>
              ) : (
                <ul className="grid gap-4 lg:grid-cols-2 lg:items-start">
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
      </div>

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

/** A list with nothing in it: its own big icon, what it means, and the next step. */
function Empty({ tab, children }: { tab: Tab; children?: ReactNode }) {
  const { t } = useTranslation();
  const look = TAB_LOOK[tab];
  const Icon = look.icon;
  return (
    <div className="rounded-3xl border border-dashed border-[#c3cfdd] bg-white px-6 py-10 text-center">
      <span aria-hidden className={`mx-auto grid size-20 place-items-center rounded-full ${look.tint} ${look.ink}`}>
        <Icon className="size-10" />
      </span>
      <p className="mt-4 text-[17px] font-bold">{t(tab === "collect" ? "driver.noneToCollect" : tab === "way" ? "driver.noneOnWay" : "driver.noneDone")}</p>
      <p className="mx-auto mt-1 max-w-sm text-[14px] leading-6 ink-muted">{t(tab === "collect" ? "driver.emptyCollectHint" : tab === "way" ? "driver.emptyWayHint" : "driver.emptyDoneHint")}</p>
      {children}
    </div>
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
  const look = TAB_LOOK[tab];
  const Icon = look.icon;

  return (
    <li className="overflow-hidden rounded-3xl border border-[#e3e8f0] bg-white shadow-[0_1px_2px_rgba(10,40,90,0.05)]">
      <div className="p-4 sm:p-5">
        <div className="flex items-start gap-3">
          <span aria-hidden className={`grid size-12 shrink-0 place-items-center rounded-2xl ${look.tint} ${look.ink}`}><Icon className="size-7" /></span>
          <div className="min-w-0 flex-1">
            <p className="text-[17px] font-extrabold leading-6">{storeName ? <bdi>{storeName}</bdi> : t("track.parcel")}</p>
            <p className="text-[13px] ink-muted"><bdi dir="ltr">{parcel.reference}</bdi> · {parcel.items === 1 ? t("dispatch.itemsOne") : t("dispatch.items", { count: parcel.items })}</p>
            {(parcel.fast || parcel.member) && parcel.state !== "delivered" ? (
              <div className="mt-1.5 flex flex-wrap items-center gap-1.5">
                {parcel.fast ? <Pill tone="warning"><Zap className="size-3.5" aria-hidden />{t("dispatch.fastParcel")}</Pill> : null}
                {parcel.member ? <Pill tone="navy"><BadgeCheck className="size-3.5" aria-hidden />{t("membership.priority")}</Pill> : null}
              </div>
            ) : null}
          </div>
        </div>

        {/* The payment, loudest: what the driver collects at the door. */}
        {parcel.state !== "delivered" ? <PaymentLine parcel={parcel} money={money} /> : null}

        {/* Where to collect it, while it is still to collect. */}
        {tab === "collect" ? (
          <Place icon={parcel.collectFrom ? <Warehouse className="size-5" aria-hidden /> : <Store className="size-5" aria-hidden />} title={t("driver.collectFrom")}>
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
          </Place>
        ) : null}
        {tab === "collect" && (storeCall || parcel.pickup?.addressLine) ? (
          <div className="mt-3 grid grid-cols-2 gap-2">
            {storeCall ? <ActionLink href={storeCall} icon={<Phone className="size-5" aria-hidden />}>{t("driver.callStore")}</ActionLink> : null}
            {parcel.pickup?.addressLine ? <ActionLink href={addressMapsLink(`${parcel.pickup.addressLine}, Kuwait`)} external icon={<Navigation className="size-5" aria-hidden />}>{t("driver.directions")}</ActionLink> : null}
          </div>
        ) : null}

        {/* Where it goes. */}
        <Place icon={<MapPin className="size-5" aria-hidden />} title={tab === "done" ? t("driver.deliveredTo") : t("driver.deliverTo")}>
          {door.label ? <span className="block font-semibold"><bdi>{door.label}</bdi></span> : null}
          {door.line ? <span className="block" dir="auto">{door.line}</span> : <span className="block ink-muted">{t("driver.noAddress")}</span>}
          {area ? <span className="block ink-muted">{area}</span> : null}
          {door.name ? <span className="block"><bdi>{door.name}</bdi></span> : null}
          {door.notes ? <span className="mt-1.5 block rounded-xl bg-[#f4f6fb] px-3 py-2 text-[14px]" dir="auto">{door.notes}</span> : null}
        </Place>
        {tab !== "done" && (shopperCall || door.pin) ? (
          <div className="mt-3 grid grid-cols-2 gap-2">
            {shopperCall ? <ActionLink href={shopperCall} icon={<Phone className="size-5" aria-hidden />}>{t("driver.callShopper")}</ActionLink> : null}
            {door.pin ? <ActionLink href={mapsLinkOfPin(door.pin)} external icon={<Navigation className="size-5" aria-hidden />}>{t("pin.openInMaps")}</ActionLink> : null}
          </div>
        ) : null}

        {parcel.preferredSlot && tab !== "done" ? (
          <p className="mt-3 flex items-start gap-2.5 rounded-xl bg-[#f4f6fb] px-3 py-2.5 text-[14px] font-semibold">
            <CalendarDays className="mt-0.5 size-5 shrink-0" aria-hidden />
            <span>{t("storeDelivery.preferred", { slot: slotWords.slot(parcel.preferredSlot) })}</span>
          </p>
        ) : null}

        {tab === "done" && parcel.deliveredAt ? (
          <p className="mt-3 flex items-center gap-2.5 rounded-xl bg-[#e9f5ec] px-3 py-2.5 text-[14px] font-bold text-[#1f6a35]">
            <PackageCheck className="size-5 shrink-0" aria-hidden />{t("driver.deliveredAt", { when: when(parcel.deliveredAt) })}
          </p>
        ) : null}

        {/* The attempts already made on it: when, why, by whom. */}
        {parcel.attempts.length > 0 && tab !== "done" ? (
          <ul className="mt-3 space-y-1.5">
            {parcel.attempts.map((attempt, index) => (
              <li key={index} className="flex items-start gap-2.5 rounded-xl bg-[#fff8ef] px-3 py-2.5 text-[13px] leading-5 text-[#5c3410]">
                <DoorClosed className="mt-0.5 size-5 shrink-0" aria-hidden />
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
        <details className="group mt-3 rounded-2xl border border-[#e3e8f0]">
          <summary className="flex min-h-12 cursor-pointer list-none items-center justify-between gap-2 px-4 text-[14px] font-semibold [&::-webkit-details-marker]:hidden">
            <span className="flex items-center gap-2"><Package className="size-5 text-[#536b8c]" aria-hidden />{t("driver.whatsInside")}</span>
            <ChevronDown className="size-5 transition group-open:rotate-180" aria-hidden />
          </summary>
          <ul className="divide-y divide-[#f0f2f6] border-t border-[#eef1f5]">
            {parcel.lines.map(line => (
              <li key={line.lineId} className="flex gap-2 px-4 py-2.5 text-[14px]">
                <bdi dir="ltr" className="shrink-0 font-semibold tabular-nums">{line.quantity} ×</bdi>
                <span dir="auto" className="min-w-0">{line.productTitle}{line.variantTitle && line.variantTitle !== "Default" ? <span className="ink-muted"> · {line.variantTitle}</span> : null}</span>
              </li>
            ))}
          </ul>
        </details>
      </div>

      {tab === "collect" ? (
        <div className="border-t border-[#eef1f5] bg-[#fafbfd] p-3">
          <button type="button" disabled={busy} onClick={onCollect} className="flex h-14 w-full items-center justify-center gap-2.5 rounded-2xl bg-[#0a285a] text-[16px] font-bold text-white hover:bg-[#0d3372] disabled:opacity-60">
            <PackageCheck className="size-6" aria-hidden />{t("driver.collectedButton")}
          </button>
        </div>
      ) : tab === "way" ? (
        <div className="grid gap-2 border-t border-[#eef1f5] bg-[#fafbfd] p-3">
          <Link href={`/admin/dispatch/scan?order=${parcel.orderId}`} className="flex h-14 w-full items-center justify-center gap-2.5 rounded-2xl bg-[#0a285a] text-[16px] font-bold text-white hover:bg-[#0d3372]">
            <ScanLine className="size-6" aria-hidden />{t("dispatch.scanAtDoor")}
          </Link>
          <div className={`grid gap-2 ${attemptsOpen ? "grid-cols-2" : ""}`}>
            <button type="button" disabled={busy} onClick={onDelivered} className="flex h-14 items-center justify-center gap-2 rounded-2xl border border-[#cfd9e6] bg-white px-2 text-[15px] font-bold hover:bg-[#f0f2f5] disabled:opacity-60">
              <PackageCheck className="size-5 shrink-0" aria-hidden />{t("driver.deliveredButton")}
            </button>
            {/* Drawn only once 0096 is pasted, so it never answers "not open yet". */}
            {attemptsOpen ? (
              <button type="button" onClick={onAttempt} className="flex h-14 items-center justify-center gap-2 rounded-2xl border border-[#efc6bd] bg-white px-2 text-[15px] font-bold text-[#8c2f22] hover:bg-[#fdeceb]">
                <DoorClosed className="size-5 shrink-0" aria-hidden />{t("driver.couldNot")}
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
      <p className="mt-4 flex items-center gap-3 rounded-2xl bg-[#e9f5ec] px-3.5 py-3 text-[15px] font-bold leading-5 text-[#1f6a35]">
        <span aria-hidden className="grid size-11 shrink-0 place-items-center rounded-xl bg-white/70"><BadgeCheck className="size-6" /></span>
        {t("driver.paidOnline", { method: t(METHOD_NAME[parcel.paidOnline.method]) })}
      </p>
    );
  }
  if (collectsCash(parcel)) {
    return (
      <div className="mt-4 flex items-center gap-3 rounded-2xl bg-[#fff4e5] px-3.5 py-3 text-[#5c3410]">
        <span aria-hidden className="grid size-11 shrink-0 place-items-center rounded-xl bg-white/70"><Banknote className="size-6" /></span>
        <p className="min-w-0 leading-tight">
          <span className="block text-[12px] font-bold">{t("driver.collectCash")}</span>
          <span className="block text-[24px] font-extrabold tabular-nums">{money({ amount: parcel.orderTotal, currencyCode: "KWD" })}</span>
          <span className="block text-[12px]">{t("driver.wholeOrder")}</span>
        </p>
      </div>
    );
  }
  if (parcel.paymentMethod === "cod") {
    return <p className="mt-4 rounded-2xl bg-[#e9f5ec] px-3.5 py-3 text-[15px] font-bold text-[#1f6a35]">{t("dispatch.cashPaid")}</p>;
  }
  return null;
}

function Place({ icon, title, children }: { icon: ReactNode; title: string; children: ReactNode }) {
  return (
    <div className="mt-4 flex gap-3">
      <span aria-hidden className="grid size-10 shrink-0 place-items-center rounded-xl bg-[#eef2f9] text-[#0a285a]">{icon}</span>
      <div className="min-w-0 text-[15px] leading-6">
        <p className="text-[12px] font-bold leading-5 ink-muted">{title}</p>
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
      className="flex min-h-12 items-center justify-center gap-2 rounded-2xl border border-[#cfd9e6] bg-white px-3 py-2 text-center text-[14px] font-bold leading-5 text-[#0a285a] hover:bg-[#f0f2f5]"
    >
      {icon}{children}
    </a>
  );
}

const mapsLinkOfPin = (pin: { lat: number; lng: number }): string => mapsLink(pin);
