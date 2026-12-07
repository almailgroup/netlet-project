/**
 * What is running out, and what has moved.
 *
 * Two halves of one question. The list answers "what do I need to reorder";
 * the log answers "why is this number what it is" — which only has an answer
 * because stock moves by a delta with a reason rather than by typing a new
 * total.
 *
 * **Every row shows its product's photo, on the owner's word** ("the product
 * images must be shown"), the first still picture fitted on white as the
 * shop's own small pictures are, so a row is recognised before it is read —
 * a seller's titles are long and alike ("Tweezers - Color# Red", "… White").
 * It is a link for the pointer alone, the title being the one a keyboard and
 * a screen reader meet.
 *
 * Both are tables on a wide screen and cards on a phone: the columns are what
 * somebody compares down the page (how many left against the reorder point),
 * and a list of sentences made them read across instead.
 *
 * Scoped by the server: a vendor sees their own shelves, an admin sees every
 * vendor's.
 *
 * **It keeps itself current**: the shelf's counts, the list and the log are
 * asked again every thirty seconds while the page is open, and it says when
 * it last heard. Each low shelf says its state (`stockState`, the dashboard's
 * rule), how long it lasts at the last four weeks' pace, and — for a rank
 * that moves stock — takes a reorder point and a delivery where it stands.
 */
import { AdminShell } from "@/components/admin/AdminShell";
import { usePortalTitle } from "@/hooks/usePortalTitle";
import { useAddressPage } from "@/hooks/useAddressPage";
import { Pager } from "@/components/ui/Pager";
import { QueryGate } from "@/components/ui/QueryGate";
import { buttonClass, compactFieldClass, EmptyState, PageHeader, Pill, SearchBox, SectionHeading, Segmented, SkeletonRows, smallButtonClass, surfaceClass, tableClass } from "@/components/admin/ui";
import { usePausedSearch } from "@/hooks/usePausedSearch";
import { SHOP_TIME_ZONE, useDateTimeFormat } from "@/hooks/useDateFormat";
import { useTranslation } from "@/hooks/useTranslation";
import { trpc } from "@/lib/trpc";
import { reorderFor } from "@shared/ai/copilot";
import { ATTENTION_STATES, daysOfCover, stockState, type AttentionState, type StockHealth, type StockState } from "@shared/commerce/dashboard";
import { isDefaultVariantTitle } from "@shared/commerce/fromInventory";
import type { MessageKey } from "@shared/i18n/dictionary";
import { can, type Actor } from "@shared/inventory/permissions";
import { AlertTriangle, CheckCircle2, Clock, Loader2, PackagePlus, RefreshCw, XCircle } from "lucide-react";
import { useEffect, useId, useState, type ReactNode } from "react";
import { toast } from "sonner";
import { Link, useLocation, useSearch } from "wouter";
import { failedToLoad } from "@/lib/queryState";
import { Thumb } from "@/components/product/Thumb";
import { Package } from "lucide-react";

export default function AdminStock() {
  usePortalTitle("admin.stock");
  return <AdminShell need="product.view">{actor => <Stock actor={actor} />}</AdminShell>;
}

/** How often the page asks again while it is open. */
const LIVE_MS = 30_000;

const STATE_LOOK: Record<StockState, { label: MessageKey; tone: "good" | "warning" | "danger" | "neutral"; icon: ReactNode; ink: string; plate: string }> = {
  healthy: { label: "dashboard.stockHealthy", tone: "good", icon: <CheckCircle2 className="size-3.5" aria-hidden />, ink: "text-[#0a7a0a]", plate: "bg-[#e9f7e9]" },
  low: { label: "dashboard.stockLow", tone: "warning", icon: <AlertTriangle className="size-3.5" aria-hidden />, ink: "text-[#8a5a00]", plate: "bg-[#fff4dc]" },
  out: { label: "dashboard.stockOut", tone: "danger", icon: <XCircle className="size-3.5" aria-hidden />, ink: "text-[#b42318]", plate: "bg-[#fdecea]" },
  preorder: { label: "dashboard.stockPreorder", tone: "neutral", icon: <Clock className="size-3.5" aria-hidden />, ink: "text-[#475569]", plate: "bg-[#eef1f5]" },
};

function Stock({ actor }: { actor: Actor }) {
  const { t, isArabic } = useTranslation();
  const when = useDateTimeFormat();
  /* In the address, so Back from a product returns to the same page. */
  const [page, setPage] = useAddressPage();
  /*
   * Which state the list shows and the words it is narrowed by, in the
   * address beside the page: a store with forty things sold out could not
   * find the three running low, nor one product by its name. A change starts
   * at the first page, or a narrowed list would open on one that is gone.
   */
  const [location, navigate] = useLocation();
  const address = useSearch();
  const listParams = new URLSearchParams(address);
  const askedState = listParams.get("state") ?? "";
  const state: AttentionState | "all" = (ATTENTION_STATES as readonly string[]).includes(askedState) ? askedState as AttentionState : "all";
  const writeList = (patch: { state?: AttentionState | "all"; q?: string }) => {
    const next = new URLSearchParams(address);
    next.delete("page");
    if (patch.state !== undefined) {
      if (patch.state === "all") next.delete("state");
      else next.set("state", patch.state);
    }
    if (patch.q !== undefined) {
      if (patch.q) next.set("q", patch.q);
      else next.delete("q");
    }
    const tail = next.toString();
    navigate(`${location}${tail ? `?${tail}` : ""}`, { replace: true });
  };
  const [search, setSearch] = useState(listParams.get("q") ?? "");
  /* Asked once typing pauses, not on every letter. */
  const term = usePausedSearch(search).trim();
  useEffect(() => {
    if (term !== (listParams.get("q") ?? "")) writeList({ q: term });
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [term]);
  const narrowed = state !== "all" || term !== "";
  const health = trpc.inventory.stockHealth.useQuery(undefined, { refetchInterval: LIVE_MS });
  const low = trpc.inventory.lowStock.useQuery(
    { page, state: state === "all" ? undefined : state, query: term || undefined },
    { placeholderData: previous => previous, refetchInterval: LIVE_MS },
  );
  const counts = low.data?.counts;
  const history = trpc.inventory.stockHistory.useQuery({ limit: 30 }, { refetchInterval: LIVE_MS });
  const lowRows = low.data?.rows ?? [];
  const moves = history.data ?? [];
  const mayMove = can(actor, "stock.adjust", actor.kind === "vendor" ? actor.vendorId : undefined);
  const heard = low.dataUpdatedAt
    ? new Date(low.dataUpdatedAt).toLocaleTimeString(isArabic ? "ar-KW-u-nu-latn" : "en-GB", { hour: "2-digit", minute: "2-digit", timeZone: SHOP_TIME_ZONE })
    : null;
  const refreshing = low.isFetching || health.isFetching || history.isFetching;
  /* Refresh is greyed out only while its own press is being answered: the
     page asks again by itself every 30 seconds, and a button that faded out
     and back on each of those read as the page blinking. */
  const [asked, setAsked] = useState(false);

  const status = (row: (typeof lowRows)[number]) => {
    const look = STATE_LOOK[stockState(row)];
    return <Pill tone={look.tone}>{look.icon}{t(look.label)}</Pill>;
  };
  const pace = (row: (typeof lowRows)[number]) => {
    const days = daysOfCover(row.stock, row.soldLately);
    return days === null ? <span className="ink-muted">{t("stock.noPace")}</span> : <span className={days < 7 ? "font-semibold text-[#8a5a00]" : "text-[#0a285a]"}>{t("stock.daysLeft", { count: Math.max(1, days) })}</span>;
  };
  /* A signed number is bidi-fragile: "+12" renders as "12+" when the
     surrounding paragraph is RTL, so it is isolated. */
  const change = (delta: number) => (
    <bdi dir="ltr" className={`font-bold tabular-nums ${delta < 0 ? "text-[#8c2f22]" : "text-[#2f5d33]"}`}>
      {delta > 0 ? `+${delta}` : delta}
    </bdi>
  );
  const by = (row: (typeof moves)[number]) =>
    row.actorEmail ? t("admin.movedBy", { name: row.actorName || row.actorEmail }) : t("admin.movedBySystem");

  return (
    <>
      <PageHeader
        title={t("admin.stockTitle")}
        description={t("admin.stockIntro")}
        actions={(
          <>
            {heard ? <span role="status" className="text-[12px] ink-muted">{t("stock.updated", { time: heard })}</span> : null}
            <button
              type="button"
              disabled={asked}
              onClick={() => {
                setAsked(true);
                void Promise.all([low.refetch(), health.refetch(), history.refetch()]).finally(() => setAsked(false));
              }}
              className={buttonClass.secondary}
            >
              <RefreshCw className={`size-4 ${refreshing ? "animate-spin" : ""}`} aria-hidden />{t("stock.refresh")}
            </button>
          </>
        )}
      />

      {/* Drawn before the counts arrive, so the list under them stays put. */}
      {health.data || health.isLoading ? <StatusTiles health={health.data} /> : null}

      <section aria-labelledby="low-stock" className="mt-8">
        <SectionHeading description={t("admin.lowStockNote")}><span id="low-stock">{t("admin.lowStockTitle")}</span></SectionHeading>
        {/* Drawn from the start, so the list under them does not move when the counts come. */}
        <div className="mb-4 flex flex-col gap-3 lg:flex-row lg:items-start">
          <SearchBox
            value={search}
            onChange={setSearch}
            label={t("stock.searchLabel")}
            hint={actor.kind === "admin" ? t("stock.searchHintNetlet") : t("stock.searchHint")}
            maxLength={160}
            dir="auto"
            className="lg:w-80 lg:shrink-0"
          />
          <Segmented
            label={t("stock.filterLabel")}
            value={state}
            onChange={option => writeList({ state: option })}
            options={[
              { value: "all" as const, label: t("stock.filterAll"), count: counts ? counts.out + counts.preorder + counts.low : null },
              ...ATTENTION_STATES.map(option => ({ value: option, label: t(STATE_LOOK[option].label), count: counts ? counts[option] : null })),
            ]}
          />
        </div>
        {low.isLoading ? (
          <SkeletonRows label={t("admin.loading")} />
        ) : low.isError && !low.data ? (
          <QueryGate queries={[low]}>{() => null}</QueryGate>
        ) : lowRows.length === 0 ? (
          narrowed ? (
            <EmptyState
              title={t("stock.nothingMatches")}
              action={(
                <button type="button" className={buttonClass.secondary} onClick={() => { setSearch(""); writeList({ state: "all", q: "" }); }}>
                  {t("stock.showAll")}
                </button>
              )}
            />
          ) : <EmptyState title={t("admin.nothingLow")} />
        ) : (
          <>
            <ul className="space-y-2 md:hidden">
              {lowRows.map(row => (
                <li key={row.variantId} className={`p-3.5 ${surfaceClass}`}>
                  <div className="flex items-start gap-3">
                    <ProductPhoto src={row.photoUrl} productId={row.productId} />
                    <Link href={`/admin/products/${row.productId}`} dir="auto" className="min-w-0 flex-1 font-bold text-[#0a285a] hover:underline">
                      {row.productTitle}
                    </Link>
                    {status(row)}
                  </div>
                  <p className="mt-1 text-[13px] leading-5 ink-muted">
                    {/* Each name isolated, so a Latin store name on the Arabic
                        page cannot pull the separator and the count across it. */}
                    {!isDefaultVariantTitle(row.variantTitle) ? <><bdi>{row.variantTitle}</bdi> · </> : null}
                    {t("admin.remaining", { count: Math.max(0, row.stock) })}
                    {row.vendorName ? <> · <bdi>{row.vendorName}</bdi></> : null}
                  </p>
                  <p className="mt-1 text-[13px]">{pace(row)}</p>
                  {/* Demand the seller could not see before (3.1.1): how many
                      shoppers asked to hear when it is back. A count, never who. */}
                  {row.waiting > 0 ? <p className="mt-1 text-[13px] font-semibold text-[#0a285a]">{t("admin.waitingForRestock", { count: row.waiting })}</p> : null}
                  {mayMove ? (
                    <div className="mt-3 flex flex-wrap items-start gap-x-5 gap-y-3 border-t border-[#eef1f6] pt-3">
                      <ReorderEditor row={row} />
                      <ReceiveEditor row={row} />
                    </div>
                  ) : (
                    <p className="mt-1 text-[13px] ink-muted">{row.lowStockAt === null ? t("admin.noThreshold") : t("admin.reorderAt", { count: row.lowStockAt })}</p>
                  )}
                </li>
              ))}
            </ul>
            <div className={`hidden md:block ${tableClass.wrap}`}>
              <table className={tableClass.table}>
                <thead className={tableClass.head}>
                  <tr>
                    <th scope="col" className={tableClass.th}>{t("admin.columnProduct")}</th>
                    <th scope="col" className={tableClass.th}>{t("stock.columnStatus")}</th>
                    <th scope="col" className={tableClass.thEnd}>{t("admin.columnLeft")}</th>
                    <th scope="col" className={tableClass.th}>{t("stock.columnPace")}</th>
                    <th scope="col" className={tableClass.th}>{t("admin.columnWaiting")}</th>
                    <th scope="col" className={tableClass.th}>{mayMove ? t("stock.actions") : t("admin.columnReorder")}</th>
                  </tr>
                </thead>
                <tbody>
                  {lowRows.map(row => (
                    <tr key={row.variantId} className={`${tableClass.row} hover:bg-[#0a285a]/[.06]`}>
                      <td className={tableClass.td}>
                        <div className="flex items-start gap-3">
                          <ProductPhoto src={row.photoUrl} productId={row.productId} />
                          <div className="min-w-0">
                            <Link href={`/admin/products/${row.productId}`} dir="auto" className="font-bold text-[#0a285a] hover:underline">{row.productTitle}</Link>
                            {!isDefaultVariantTitle(row.variantTitle) ? <p dir="auto" className="mt-0.5 text-[13px] ink-muted">{row.variantTitle}</p> : null}
                            {row.vendorName ? <p dir="auto" className="mt-0.5 text-[12px] ink-muted">{row.vendorName}</p> : null}
                          </div>
                        </div>
                      </td>
                      <td className={tableClass.td}>{status(row)}</td>
                      <td className={`${tableClass.td} text-end`}>
                        <span className="text-[15px] font-bold tabular-nums text-[#0a285a]"><bdi dir="ltr">{Math.max(0, row.stock)}</bdi></span>
                        {row.lowStockAt !== null ? <LevelBar stock={row.stock} reorderAt={row.lowStockAt} /> : null}
                      </td>
                      <td className={`${tableClass.td} text-[13px]`}>{pace(row)}</td>
                      <td className={`${tableClass.td} tabular-nums ${row.waiting > 0 ? "font-semibold text-[#0a285a]" : "text-[#536b8c]"}`}>{row.waiting}</td>
                      <td className={tableClass.td}>
                        {mayMove ? (
                          <div className="flex flex-wrap items-start gap-x-4 gap-y-3">
                            <ReorderEditor row={row} />
                            <ReceiveEditor row={row} />
                          </div>
                        ) : (
                          <span className="tabular-nums text-[#536b8c]">{row.lowStockAt ?? "—"}</span>
                        )}
                      </td>
                    </tr>
                  ))}
                </tbody>
              </table>
            </div>
            {low.data ? <Pager page={low.data} onPage={setPage} /> : null}
          </>
        )}
      </section>

      {/* Drawn once the low list has answered: drawn under its outline, it was
          pushed off the screen when a long list came (0.11 at 1024). */}
      {low.isLoading ? null : (
        <section aria-labelledby="movements" className="mt-10">
          <SectionHeading><span id="movements">{t("admin.recentMovements")}</span></SectionHeading>
          {history.isLoading ? (
            <SkeletonRows rows={4} label={t("admin.loading")} />
          ) : failedToLoad(history) ? (
            <QueryGate queries={[history]}>{() => null}</QueryGate>
          ) : moves.length === 0 ? (
            <EmptyState title={t("admin.noMovements")} />
          ) : (
            <>
              <ol className="space-y-2 md:hidden">
                {moves.map(row => (
                  <li key={row.id} className="rounded-2xl border border-[#e3e8f0] bg-white shadow-[0_1px_2px_rgba(10,40,90,0.05)] p-3.5">
                    <div className="flex items-start gap-3">
                      <ProductPhoto src={row.photoUrl} productId={row.productId} small />
                      <Link href={`/admin/products/${row.productId}`} dir="auto" className="min-w-0 flex-1 font-semibold text-[#0a285a] hover:underline">{row.productTitle}</Link>
                      {change(row.delta)}
                    </div>
                    <p className="mt-1 text-[13px] leading-5 ink-muted">
                      {t(`reason.${row.reason}` as MessageKey)} · {by(row)} · {when(row.createdAt)}
                    </p>
                  </li>
                ))}
              </ol>
              <div className={`hidden md:block ${tableClass.wrap}`}>
                <table className={tableClass.table}>
                  <thead className={tableClass.head}>
                    <tr>
                      <th scope="col" className={tableClass.th}>{t("admin.columnWhen")}</th>
                      <th scope="col" className={tableClass.th}>{t("admin.columnProduct")}</th>
                      <th scope="col" className={tableClass.th}>{t("admin.reason")}</th>
                      <th scope="col" className={tableClass.thEnd}>{t("admin.columnChange")}</th>
                      <th scope="col" className={tableClass.thEnd}>{t("admin.columnAfter")}</th>
                      <th scope="col" className={tableClass.th}>{t("admin.columnBy")}</th>
                    </tr>
                  </thead>
                  <tbody>
                    {moves.map(row => (
                      <tr key={row.id} className={tableClass.row}>
                        <td className={`${tableClass.td} whitespace-nowrap text-[#536b8c]`}>{when(row.createdAt)}</td>
                        <td className={tableClass.td}>
                          <div className="flex items-center gap-3">
                            <ProductPhoto src={row.photoUrl} productId={row.productId} small />
                            <div className="min-w-0">
                              <Link href={`/admin/products/${row.productId}`} dir="auto" className="font-semibold text-[#0a285a] hover:underline">{row.productTitle}</Link>
                              {!isDefaultVariantTitle(row.variantTitle) ? <p dir="auto" className="mt-0.5 text-[13px] ink-muted">{row.variantTitle}</p> : null}
                            </div>
                          </div>
                        </td>
                        <td className={`${tableClass.td} text-[#536b8c]`}>{t(`reason.${row.reason}` as MessageKey)}</td>
                        <td className={`${tableClass.td} text-end`}>{change(row.delta)}</td>
                        <td className={`${tableClass.td} text-end tabular-nums text-[#0a285a]`}>{row.resulting}</td>
                        <td className={`${tableClass.td} text-[#536b8c]`}>{row.actorEmail ? <bdi>{row.actorName || row.actorEmail}</bdi> : t("admin.movedBySystem")}</td>
                      </tr>
                    ))}
                  </tbody>
                </table>
              </div>
            </>
          )}
        </section>
      )}
    </>
  );
}

/** The shelf's four states, counted, each with its icon and word. */
/**
 * The shelf in four counts. Drawn while they are read, each number a quiet
 * block of its size: drawn only once they had arrived, they pushed the list
 * of low shelves under them 102px down on every visit.
 */
export function StatusTiles({ health }: { health: StockHealth | undefined }) {
  const { t } = useTranslation();
  return (
    <ul className="grid grid-cols-2 gap-3 lg:grid-cols-4">
      {(Object.keys(STATE_LOOK) as StockState[]).map(state => {
        const look = STATE_LOOK[state];
        return (
          <li key={state} className={`flex flex-col items-start gap-2 p-3.5 sm:flex-row sm:items-center sm:gap-3 sm:p-4 ${surfaceClass}`}>
            <span aria-hidden className={`grid size-10 shrink-0 place-items-center rounded-xl ${look.plate} ${look.ink} [&_svg]:size-5`}>{look.icon}</span>
            <span className="min-w-0">
              {health
                ? <span className="block text-[22px] leading-7 font-extrabold tabular-nums text-[#0a285a]"><bdi dir="ltr" className="whitespace-nowrap">{health[state]}</bdi></span>
                : <span aria-hidden className="block h-7 py-1"><span className="block h-5 w-10 animate-pulse rounded-md bg-[#e9edf4]" /></span>}
              <span className="block text-[13px] leading-4 font-semibold ink-muted">{t(look.label)}</span>
            </span>
          </li>
        );
      })}
    </ul>
  );
}

/** The stock page's two boxes are narrower than a form's, so both sit side by side on a phone's card. */
const narrowField = compactFieldClass.replace("w-20", "w-16");

/** How much of the reorder point is left: full at twice the point, empty at none. */
function LevelBar({ stock, reorderAt }: { stock: number; reorderAt: number }) {
  const share = Math.max(0, Math.min(1, stock / Math.max(1, reorderAt * 2)));
  const color = stock <= 0 ? "#d03b3b" : stock <= reorderAt ? "#fab219" : "#0ca30c";
  return (
    <span aria-hidden className="ms-auto mt-1.5 block h-1.5 w-20 overflow-hidden rounded-full bg-[#eef1f6]">
      <span className="chart-segment block h-full rounded-full" style={{ width: `${Math.max(4, share * 100)}%`, background: color }} />
    </span>
  );
}

type LowRow = { variantId: number; productTitle: string; variantTitle: string; lowStockAt: number | null; soldLately: number };

function nameOf(row: LowRow): string {
  return isDefaultVariantTitle(row.variantTitle) ? row.productTitle : `${row.productTitle} — ${row.variantTitle}`;
}

/** The level a shelf counts as low at, set where the shelf is listed. */
function ReorderEditor({ row }: { row: LowRow }) {
  const { t, tError } = useTranslation();
  const utils = trpc.useUtils();
  const [value, setValue] = useState(row.lowStockAt === null ? "" : String(row.lowStockAt));
  const save = trpc.inventory.variants.setReorderPoint.useMutation();
  /* The phone's list and the wide table both draw this, one hidden: ids of its own. */
  const id = useId();
  const suggested = reorderFor(row.soldLately);
  const parsed = value.trim() === "" ? null : Number(value);
  const valid = parsed === null || (Number.isInteger(parsed) && parsed >= 0 && parsed <= 100_000);
  const changed = parsed !== row.lowStockAt;
  return (
    <form
      onSubmit={async event => {
        event.preventDefault();
        if (!valid || !changed) return;
        try {
          await save.mutateAsync({ variantId: row.variantId, lowStockAt: parsed });
          toast.success(parsed === null ? t("stock.reorderCleared") : t("stock.reorderSaved"));
          void utils.inventory.lowStock.invalidate();
          void utils.inventory.stockHealth.invalidate();
          void utils.inventory.overview.invalidate();
        } catch (error) {
          toast.error(error instanceof Error ? tError(error.message) : t("admin.badReorderPoint"));
        }
      }}
      className="w-[8.5rem]"
    >
      <label className="block text-[12px] font-semibold text-[#0a285a]" htmlFor={id}>{t("stock.reorderPoint")}</label>
      <div className="mt-1 flex gap-2">
        <input
          id={id}
          inputMode="numeric"
          aria-label={t("stock.reorderFor", { name: nameOf(row) })}
          aria-invalid={valid ? undefined : true}
          aria-describedby={`${id}-hint`}
          value={value}
          onChange={event => setValue(event.target.value.replace(/[^\d٠-٩]/g, "").replace(/[٠-٩]/g, digit => String("٠١٢٣٤٥٦٧٨٩".indexOf(digit))))}
          className={narrowField}
        />
        <button type="submit" disabled={!valid || !changed || save.isPending} className={smallButtonClass.secondary}>
          {save.isPending ? <Loader2 className="size-3.5 animate-spin" aria-hidden /> : null}{t("stock.setReorder")}
        </button>
      </div>
      <p id={`${id}-hint`} className={`mt-1 text-[11px] leading-4 ${valid ? "ink-muted" : "font-semibold text-[#8c2f22]"}`}>
        {!valid ? t("admin.badReorderPoint") : suggested !== null && suggested !== row.lowStockAt ? (
          <button type="button" onClick={() => setValue(String(suggested))} className="text-start font-semibold text-[#3730a3] underline-offset-2 hover:underline">
            {t("stock.suggested", { count: suggested })}
          </button>
        ) : t("stock.reorderHint")}
      </p>
    </form>
  );
}

/** A delivery counted in where the shelf is listed: a received movement, with its reason. */
function ReceiveEditor({ row }: { row: LowRow }) {
  const { t, tError } = useTranslation();
  const utils = trpc.useUtils();
  const [value, setValue] = useState("");
  /* Receive pressed over an empty box or a count that is not one: said
     under it, where the button greyed out with nothing beside it. */
  const [tried, setTried] = useState(false);
  const receive = trpc.inventory.variants.adjustStock.useMutation();
  const id = useId();
  const amount = Number(value);
  const countable = Number.isInteger(amount) && amount > 0 && amount <= 1_000_000;
  const shown = tried && !countable;
  return (
    <form
      noValidate
      onSubmit={async event => {
        event.preventDefault();
        setTried(true);
        if (!countable) { document.getElementById(id)?.focus(); return; }
        try {
          const now = await receive.mutateAsync({ variantId: row.variantId, delta: amount, reason: "received" });
          toast.success(t("stock.receivedNow", { count: now }));
          setValue("");
          setTried(false);
          void utils.inventory.lowStock.invalidate();
          void utils.inventory.stockHealth.invalidate();
          void utils.inventory.stockHistory.invalidate();
          void utils.inventory.overview.invalidate();
        } catch (error) {
          toast.error(error instanceof Error ? tError(error.message) : t("error.serverProblem"));
        }
      }}
    >
      <label htmlFor={id} className="block text-[12px] font-semibold text-[#0a285a]">{t("stock.arrived")}</label>
      <div className="mt-1 flex gap-2">
      <input
        id={id}
        inputMode="numeric"
        aria-label={t("stock.receiveFor", { name: nameOf(row) })}
        placeholder="0"
        value={value}
        aria-invalid={shown ? true : undefined}
        aria-describedby={shown ? `${id}-problem` : undefined}
        onChange={event => setValue(event.target.value.replace(/[^\d٠-٩]/g, "").replace(/[٠-٩]/g, digit => String("٠١٢٣٤٥٦٧٨٩".indexOf(digit))))}
        className={narrowField}
      />
      <button type="submit" disabled={receive.isPending} className={smallButtonClass.primary}>
        {receive.isPending ? <Loader2 className="size-3.5 animate-spin" aria-hidden /> : <PackagePlus className="size-3.5" aria-hidden />}{t("stock.receive")}
      </button>
      </div>
      {shown ? <p id={`${id}-problem`} className="mt-1 text-[11px] leading-4 font-semibold text-[#8c2f22]">{t("stock.receiveNeedCount")}</p> : null}
    </form>
  );
}

/**
 * A row's product photo: the first still picture, fitted whole on white in a
 * square, or a parcel where the product has none. The same place as the
 * title beside it, so it is for the eye and the pointer alone.
 */
function ProductPhoto({ src, productId, small = false }: { src: string | null; productId: number; small?: boolean }) {
  return (
    <Link
      href={`/admin/products/${productId}`}
      tabIndex={-1}
      aria-hidden
      className={`block shrink-0 overflow-hidden rounded-xl border border-[#e3e8f0] bg-white ${small ? "size-10" : "size-14"}`}
    >
      <Thumb src={src} alt="" className="size-full object-contain" icon={<Package className={small ? "size-4" : "size-5"} aria-hidden />} />
    </Link>
  );
}
