/**
 * Standing orders, from NetLet's side (3.1.19).
 *
 * Counts and one button. The scheduler is what normally runs due orders —
 * Vercel Cron, daily, with `CRON_SECRET` — and this page says whether one is
 * configured at all, because a shop whose standing orders silently never run
 * looks exactly like one where nobody subscribed. "Run due now" is for a
 * deployment with no scheduler, or for checking one; pressing it twice is
 * harmless, since each run is claimed before it is placed.
 */
import { toast } from "sonner";
import { usePortalTitle } from "@/hooks/usePortalTitle";
import { AdminShell } from "@/components/admin/AdminShell";
import { QueryGate } from "@/components/ui/QueryGate";
import { buttonClass, Notice, PageHeader, SectionHeading, Stat, StatGrid } from "@/components/admin/ui";
import { useDateTimeFormat } from "@/hooks/useDateFormat";
import { useTranslation } from "@/hooks/useTranslation";
import { trpc } from "@/lib/trpc";
import { sendOnce } from "@/lib/pressGate";

export default function AdminSubscriptions() {
  usePortalTitle("subscriptions.adminTitle");
  return <AdminShell need="platform.configure">{() => <Overview />}</AdminShell>;
}

function Overview() {
  const { t, tError } = useTranslation();
  const overview = trpc.subscriptions.overview.useQuery();
  const utils = trpc.useUtils();
  const run = trpc.subscriptions.runDue.useMutation({
    onSuccess: summary => {
      toast.success(t("subscriptions.ran", { placed: String(summary.placed), outOfStock: String(summary.outOfStock), paused: String(summary.paused) }));
      void utils.subscriptions.overview.invalidate();
    },
    onError: error => toast.error(tError(error.message)),
  });

  return (
    <>
      <PageHeader
        title={t("subscriptions.adminTitle")}
        description={t("subscriptions.adminNote")}
        actions={
          <button type="button" onClick={() => sendOnce(run, undefined)} disabled={run.isPending || !overview.data} className={buttonClass.primary}>
            {t("subscriptions.runNow")}
          </button>
        }
      />
      <QueryGate queries={[overview]}>
        {() => {
          const data = overview.data!;
          return (
            <div className="max-w-3xl space-y-5">
              <Notice tone={data.scheduled ? "success" : "warning"}>
                {t(data.scheduled ? "subscriptions.scheduled" : "subscriptions.notScheduled")}
              </Notice>
              <StatGrid className="sm:grid-cols-3 lg:grid-cols-3">
                <Stat label={t("subscriptions.countActive")} value={<bdi dir="ltr">{data.active}</bdi>} />
                <Stat label={t("subscriptions.countPaused")} value={<bdi dir="ltr">{data.paused}</bdi>} />
                <Stat label={t("subscriptions.countDue")} value={<bdi dir="ltr">{data.due}</bdi>} tone={data.due > 0 ? "warning" : "normal"} />
              </StatGrid>
            </div>
          );
        }}
      </QueryGate>
      <AutoPurchaseOverview />
    </>
  );
}

/**
 * Auto purchase (0095) beside the standing orders: whether the hourly
 * scheduler is calling — the AI gateway's Worker, a few minutes past every
 * hour — and what is on, paused and due, with the same "run now".
 */
function AutoPurchaseOverview() {
  const { t, tError } = useTranslation();
  const when = useDateTimeFormat();
  const overview = trpc.autoPurchase.overview.useQuery();
  const utils = trpc.useUtils();
  const run = trpc.autoPurchase.runDue.useMutation({
    onSuccess: summary => {
      toast.success(t("auto.adminRan", { due: String(summary.due), placed: String(summary.placed), partial: String(summary.partial), skipped: String(summary.skipped), paused: String(summary.paused) }));
      void utils.autoPurchase.overview.invalidate();
    },
    onError: error => toast.error(tError(error.message)),
  });
  return (
    <section className="mt-8 max-w-3xl space-y-5">
      <SectionHeading
        description={t("auto.adminNote")}
        actions={
          <button type="button" onClick={() => sendOnce(run, undefined)} disabled={run.isPending || !overview.data?.ready} className={buttonClass.secondary}>
            {t("auto.adminRunNow")}
          </button>
        }
      >
        {t("auto.adminTitle")}
      </SectionHeading>
      <QueryGate queries={[overview]}>
        {() => {
          const data = overview.data!;
          if (!data.ready) return <Notice tone="warning">{t("auto.adminNotOpen")}</Notice>;
          const hourly = data.lastTick && Date.now() - new Date(data.lastTick).getTime() <= 2 * 60 * 60 * 1000;
          return (
            <>
              <Notice tone={hourly ? "success" : "warning"}>
                {hourly ? t("auto.adminHourly", { when: when(data.lastTick!) }) : t("auto.adminDaily")}
              </Notice>
              <StatGrid className="sm:grid-cols-3 lg:grid-cols-3">
                <Stat label={t("auto.countActive")} value={<bdi dir="ltr">{data.active}</bdi>} />
                <Stat label={t("auto.countPaused")} value={<bdi dir="ltr">{data.paused}</bdi>} />
                <Stat label={t("auto.countDue")} value={<bdi dir="ltr">{data.due}</bdi>} tone={data.due > 0 ? "warning" : "normal"} />
              </StatGrid>
            </>
          );
        }}
      </QueryGate>
    </section>
  );
}
