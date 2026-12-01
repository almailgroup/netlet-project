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
import { useState } from "react";
import { toast } from "sonner";
import { AdminShell } from "@/components/admin/AdminShell";
import { Pager } from "@/components/ui/Pager";
import { QueryGate } from "@/components/ui/QueryGate";
import { EmptyState, PageHeader, Pill, SkeletonRows, smallButtonClass } from "@/components/admin/ui";
import { useDateFormat } from "@/hooks/useDateFormat";
import { usePageMeta } from "@/hooks/usePageMeta";
import { useMoney, useTranslation } from "@/hooks/useTranslation";
import { formatCount } from "@/lib/format";
import { trpc } from "@/lib/trpc";
import { sendOnce } from "@/lib/pressGate";
import { MAX_AFFILIATE_PERCENT } from "@shared/commerce/affiliate";
import type { MessageKey } from "@shared/i18n/dictionary";
import { privatePageMeta } from "@shared/seo";
import type { AppRouter } from "../../../../../Backend/src/routes";
import type { inferRouterOutputs } from "@trpc/server";

type Row = inferRouterOutputs<AppRouter>["affiliates"]["list"]["rows"][number];

const STATUS: Record<string, { label: MessageKey; tone: "warning" | "good" | "danger" }> = {
  pending: { label: "affiliate.statusPending", tone: "warning" },
  active: { label: "affiliate.statusActive", tone: "good" },
  suspended: { label: "affiliate.statusSuspended", tone: "danger" },
};

export default function AdminAffiliates() {
  usePageMeta(privatePageMeta("Affiliates"));
  return <AdminShell need="affiliate.manage">{() => <Affiliates />}</AdminShell>;
}

function Affiliates() {
  const { t } = useTranslation();
  const [page, setPage] = useState(1);
  const list = trpc.affiliates.list.useQuery({ page }, { placeholderData: previous => previous });
  return (
    <>
      <PageHeader title={t("admin.affiliates")} description={t("admin.affiliatesNote", { ceiling: String(MAX_AFFILIATE_PERCENT) })} />
      {list.isLoading ? (
        <SkeletonRows label={t("admin.loading")} />
      ) : (
        <QueryGate queries={[list]}>
          {() => {
            const result = list.data;
            const rows = result?.rows ?? [];
            if (rows.length === 0) return <EmptyState title={t("admin.affiliatesNone")} />;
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
            {row.name ? <><bdi>{row.name}</bdi> · </> : null}<bdi dir="ltr">{row.email}</bdi> · {formatDate(row.createdAt)}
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
