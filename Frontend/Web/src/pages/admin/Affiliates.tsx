/**
 * Affiliate marketing (3.7), for an administrator: who has joined, what their
 * links have brought, and suspending one.
 *
 * Joining is instant, so there is nothing to approve but an application left
 * from when there was a review (shown first, with a button to let it in). A
 * member earns NetLet points — the programme's share of NetLet's commission,
 * set on Features, and each store's own rate on what it offers — so there is
 * no per-member rate here. Every change is on the audit trail with the chain,
 * because it is who NetLet pays.
 */
import { useEffect, useState } from "react";
import { useLocation, useSearch } from "wouter";
import { usePortalTitle } from "@/hooks/usePortalTitle";
import { toast } from "sonner";
import { AdminShell } from "@/components/admin/AdminShell";
import { Pager } from "@/components/ui/Pager";
import { QueryGate } from "@/components/ui/QueryGate";
import { EmptyState, PageHeader, Pill, SearchBox, Segmented, SkeletonRows, smallButtonClass } from "@/components/admin/ui";
import { useAddressPage } from "@/hooks/useAddressPage";
import { usePausedSearch } from "@/hooks/usePausedSearch";
import { useDateFormat } from "@/hooks/useDateFormat";
import { useMoney, useTranslation } from "@/hooks/useTranslation";
import { formatCount } from "@/lib/format";
import { trpc } from "@/lib/trpc";
import { sendOnce } from "@/lib/pressGate";
import { MAX_AFFILIATE_PERCENT } from "@shared/commerce/affiliate";
import type { MessageKey } from "@shared/i18n/dictionary";
import type { AppRouter } from "../../../../../Backend/src/routes";
import type { inferRouterOutputs } from "@trpc/server";
import { contactLine } from "@/components/admin/account";

type Row = inferRouterOutputs<AppRouter>["affiliates"]["list"]["rows"][number];

const STATUS: Record<string, { label: MessageKey; tone: "warning" | "good" | "danger" }> = {
  pending: { label: "affiliate.statusPending", tone: "warning" },
  active: { label: "affiliate.statusActive", tone: "good" },
  suspended: { label: "affiliate.statusSuspended", tone: "danger" },
};

export default function AdminAffiliates() {
  usePortalTitle("admin.affiliates");
  return <AdminShell need="affiliate.manage">{() => <Affiliates />}</AdminShell>;
}

type View = "all" | "active" | "suspended" | "pending";

function Affiliates() {
  const { t } = useTranslation();
  /*
   * Which members and the words they are narrowed by, in the address beside
   * the page: a member a store asked about by their code, or a shopper by
   * their name, meant paging until they turned up.
   */
  const [page, setPage] = useAddressPage();
  const [location, navigate] = useLocation();
  const address = useSearch();
  const params = new URLSearchParams(address);
  const askedView = params.get("view") ?? "";
  const view: View = askedView === "active" || askedView === "suspended" || askedView === "pending" ? askedView : "all";
  const writeDesk = (patch: { view?: View; q?: string }) => {
    const next = new URLSearchParams(address);
    next.delete("page");
    if (patch.view !== undefined) {
      if (patch.view === "all") next.delete("view");
      else next.set("view", patch.view);
    }
    if (patch.q !== undefined) {
      if (patch.q) next.set("q", patch.q);
      else next.delete("q");
    }
    const tail = next.toString();
    navigate(`${location}${tail ? `?${tail}` : ""}`, { replace: true });
  };
  const [search, setSearch] = useState(params.get("q") ?? "");
  /* Asked once typing pauses, not on every letter. */
  const term = usePausedSearch(search).trim();
  useEffect(() => {
    if (term !== (params.get("q") ?? "")) writeDesk({ q: term });
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [term]);
  const list = trpc.affiliates.list.useQuery(
    { page, status: view === "all" ? undefined : view, query: term || undefined },
    { placeholderData: previous => previous },
  );
  const counts = list.data?.counts;
  /* Waiting is the old review's, offered only while somebody is still in it. */
  const views: View[] = counts?.pending || view === "pending" ? ["all", "active", "suspended", "pending"] : ["all", "active", "suspended"];
  return (
    <>
      <PageHeader title={t("admin.affiliates")} description={t("admin.affiliatesNote", { ceiling: String(MAX_AFFILIATE_PERCENT) })} />
      {/* Drawn from the start, so the list under them does not move when the counts come. */}
      <div className="mb-5 flex flex-col gap-3 lg:flex-row lg:items-start">
        <SearchBox
          value={search}
          onChange={setSearch}
          label={t("admin.affiliatesSearch")}
          hint={t("admin.affiliatesSearchHint")}
          maxLength={160}
          dir="auto"
          className="lg:w-80 lg:shrink-0"
        />
        <Segmented
          label={t("admin.affiliatesView")}
          value={view}
          onChange={option => writeDesk({ view: option })}
          options={views.map(option => ({
            value: option,
            label: option === "all" ? t("admin.statusAll") : t(STATUS[option].label),
            count: counts ? (option === "all" ? counts.pending + counts.active + counts.suspended : counts[option]) : null,
          }))}
        />
      </div>
      {list.isLoading ? (
        <SkeletonRows label={t("admin.loading")} />
      ) : (
        <QueryGate queries={[list]}>
          {() => {
            const result = list.data;
            const rows = result?.rows ?? [];
            if (rows.length === 0) return <EmptyState title={t(term || view !== "all" ? "admin.affiliatesNoMatch" : "admin.affiliatesNone")} />;
            return (
              <>
                <ul className="space-y-3">
                  {rows.map(row => <AffiliateCard key={row.id} row={row} />)}
                </ul>
                {result ? <Pager page={result} onPage={setPage} /> : null}
              </>
            );
          }}
        </QueryGate>
      )}
    </>
  );
}

function AffiliateCard({ row }: { row: Row }) {
  const { t, tError, locale } = useTranslation();
  const money = useMoney();
  const formatDate = useDateFormat();
  const utils = trpc.useUtils();
  const update = trpc.affiliates.update.useMutation({
    onSuccess: () => { toast.success(t("admin.affiliateSaved")); void utils.affiliates.list.invalidate(); },
    onError: error => toast.error(tError(error.message)),
  });
  const status = STATUS[row.status] ?? STATUS.pending;

  return (
    <li className="rounded-2xl border border-[#e3e8f0] bg-white shadow-[0_1px_2px_rgba(10,40,90,0.05)] p-4 sm:p-5">
      <div className="flex flex-wrap items-start justify-between gap-x-4 gap-y-2">
        <div className="min-w-0">
          <p className="text-[15px] font-bold text-[#0a285a]">
            <bdi>{row.displayName}</bdi>
            <span className="ms-2 rounded-md bg-[#eef1f5] px-1.5 py-0.5 text-[12px] font-semibold text-[#3d5376]"><bdi dir="ltr">{row.code}</bdi></span>
          </p>
          <p className="mt-1 text-[13px] leading-5 ink-muted">
            {row.name ? <><bdi>{row.name}</bdi> · </> : null}{contactLine(row) ? <><bdi dir="ltr">{contactLine(row)}</bdi> · </> : null}{formatDate(row.createdAt)}
          </p>
        </div>
        <Pill tone={status.tone}>{t(status.label)}</Pill>
      </div>
      {row.channel ? (
        <p className="mt-2 text-[13px] leading-5 text-[#3d5376]">
          <span className="font-semibold">{t("affiliate.channel")}:</span> <bdi dir="ltr" className="break-all">{row.channel}</bdi>
        </p>
      ) : null}
      <p className="mt-1 text-[13px] leading-5 text-[#3d5376]">{t("admin.affiliateStats", { orders: formatCount(row.paidOrders, locale), points: formatCount(row.points, locale) })}</p>
      {Number(row.earned) !== 0 ? <p className="mt-0.5 text-[13px] leading-5 text-[#3d5376]">{t("admin.affiliateEarlier", { earned: money({ amount: row.earned, currencyCode: "KWD" }) })}</p> : null}

      <div className="mt-4 flex flex-wrap items-end gap-2 border-t border-[#eef1f5] pt-4">
        <span className="flex-1" />
        {row.status !== "active" ? (
          <button type="button" disabled={update.isPending} onClick={() => sendOnce(update, { affiliateId: row.id, status: "active" })} className={smallButtonClass.primary}>
            {t(row.status === "pending" ? "admin.affiliateApprove" : "admin.affiliateReinstate")}
          </button>
        ) : (
          <button type="button" disabled={update.isPending} onClick={() => sendOnce(update, { affiliateId: row.id, status: "suspended" })} className={smallButtonClass.quietDanger}>
            {t("admin.affiliateSuspend")}
          </button>
        )}
      </div>
    </li>
  );
}
