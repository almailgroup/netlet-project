/**
 * The audit trail.
 *
 * Reads rather than acts — there is deliberately nothing on this page that
 * changes anything, because a log you can edit is not evidence.
 *
 * Each row answers the three questions an audit is for: what happened, to
 * what, and who did it. The before/after pair is shown inline where there is
 * one, since "commission changed" without the numbers is a timestamp wearing a
 * label.
 */
import { AdminShell } from "@/components/admin/AdminShell";
import { shownAuditValue } from "@/components/admin/auditValues";
import { QueryGate } from "@/components/ui/QueryGate";
import { Pager } from "@/components/ui/Pager";
import { Select } from "@/components/ui/Select";
import { EmptyState, fieldClass, isolate, PageHeader, Pill, SearchBox, Segmented, SkeletonRows, smallButtonClass } from "@/components/admin/ui";
import { useDateTimeFormat } from "@/hooks/useDateFormat";
import { usePausedSearch } from "@/hooks/usePausedSearch";
import { trpc } from "@/lib/trpc";
import { sendOnce } from "@/lib/pressGate";
import { useTranslation } from "@/hooks/useTranslation";
import { usePageMeta } from "@/hooks/usePageMeta";
import { privatePageMeta } from "@shared/seo";
import { isMessageKey, type MessageKey } from "@shared/i18n/dictionary";
import { AUDIT_AREAS, isAuditArea, type AuditArea } from "@shared/inventory/auditAreas";
import { rowIdFromAddress } from "@shared/rowId";
import { can, type Actor } from "@shared/inventory/permissions";
import { formatMoney } from "@/lib/format";
import { useState } from "react";
import { useLocation, useSearch } from "wouter";
import { toast } from "sonner";
import { failedToLoad } from "@/lib/queryState";

/** The rank names the portal already uses, so one word is not spelled twice. */
const ROLE_LABEL: Record<string, MessageKey> = {
  admin: "admin.roleAdmin",
  owner: "admin.roleOwner",
  manager: "admin.roleManager",
  staff: "admin.roleStaff",
};
const roleLabel = (role: string): MessageKey => ROLE_LABEL[role] ?? "admin.roleStaff";

export default function AdminAudit() {
  usePageMeta(privatePageMeta("Audit trail"));
  return <AdminShell need={"audit.view"}>{actor => <Trail actor={actor} />}</AdminShell>;
}

/** The fields worth showing inline, in the order they read best. */
const SUMMARY_KEYS = ["status", "role", "price", "commissionPercent", "commissionFixed"] as const;

function summarise(before: unknown, after: unknown): { field: string; from: unknown; to: unknown } | null {
  const b = (before ?? {}) as Record<string, unknown>;
  const a = (after ?? {}) as Record<string, unknown>;
  for (const key of SUMMARY_KEYS) {
    if (key in a || key in b) {
      const from = b[key];
      const to = a[key];
      if (String(from ?? "—") === String(to ?? "—")) continue;
      return { field: key, from, to };
    }
  }
  return null;
}

/** What one entry is, whichever read it came from. */
type Entry = {
  id: number;
  action: string;
  subjectType: string;
  subjectLabel: string | null;
  actorEmail: string | null;
  actorRole: string | null;
  authorisedByEmail: string | null;
  before: unknown;
  after: unknown;
  createdAt: string | Date;
};

function Trail({ actor }: { actor: Actor }) {
  const { t, tError, locale } = useTranslation();
  const when = useDateTimeFormat();
  const utils = trpc.useUtils();
  const [, navigate] = useLocation();
  /*
   * Two views of one table, not two pages. "Everything" is the trail;
   * "Seller changes" is requirement 3.3.8's question — what the vendors did —
   * and it is narrowed on the server, because a filter applied to the hundred
   * rows already fetched reports a quiet week for a shop that has been busy.
   */
  const [view, setView] = useState<"all" | "sellers">("all");
  /*
   * The trail a page at a time, counted, and narrowed on the server: it was
   * the newest hundred and said nothing, which on a busy shop is the last
   * afternoon. Which store is in the address, so a store's page can link to
   * its own history; the kind of act and the words are the page's.
   */
  const address = useSearch();
  const storeFilter = new URLSearchParams(address).get("vendor") ?? "";
  const storeId = rowIdFromAddress(storeFilter) ?? undefined;
  const [area, setArea] = useState<AuditArea | "">("");
  const [search, setSearch] = useState("");
  const term = usePausedSearch(search);
  const [page, setPage] = useState(1);
  /* A role that reads the trail and not the stores (Settings alone) has no
     store to choose, and is not asked for a list it may not read. */
  const seesStores = can(actor, "stores.view");
  const stores = trpc.inventory.vendors.list.useQuery({ pageSize: 200 }, { enabled: seesStores });
  const entries = trpc.inventory.auditPage.useQuery(
    { page, area: area || undefined, vendorId: storeId, query: term || undefined },
    { enabled: view === "all", placeholderData: previous => previous },
  );
  const seller = trpc.inventory.sellerChanges.useQuery({ limit: 100 }, { enabled: view === "sellers" });
  const unread = trpc.inventory.sellerChanges.useQuery({ limit: 1 });

  const markSeen = trpc.inventory.markAuditSeen.useMutation({
    onSuccess: () => { void utils.inventory.sellerChanges.invalidate(); },
    onError: error => toast.error(tError(error.message)),
  });

  const chooseStore = (value: string) => {
    setPage(1);
    navigate(value ? `/admin/audit?vendor=${value}` : "/admin/audit", { replace: true });
  };

  const active = view === "all" ? entries : seller;
  const rows: Entry[] = view === "all" ? entries.data?.rows ?? [] : seller.data?.rows ?? [];
  const unseen = unread.data?.unseen ?? 0;
  const narrowed = Boolean(area || storeId || term);
  const money = (amount: string) => formatMoney(amount, { locale, exact: true });

  return (
    <>
      <PageHeader title={t("admin.audit")} description={t("admin.auditNote")} />

      <div className="mb-4 flex flex-wrap items-center justify-between gap-3">
        <Segmented
          label={t("admin.audit")}
          value={view}
          onChange={setView}
          options={[
            { value: "all", label: t("admin.auditEverything") },
            { value: "sellers", label: t("admin.sellerChanges"), count: unseen > 0 ? unseen : null },
          ]}
        />
        {/* The count is what makes the log visible rather than merely
            available, and pressing the button is what clears it — never the
            tile rendering somewhere else, which would hide work by drawing. */}
        {unread.data ? (
          unseen > 0 ? (
            <div className="flex flex-wrap items-center gap-2">
              <span className="text-[13px] font-semibold ink-accent">{t("admin.auditUnseen", { count: unseen })}</span>
              <button type="button" onClick={() => sendOnce(markSeen, undefined)} disabled={markSeen.isPending} className={smallButtonClass.secondary}>
                {t("admin.auditMarkSeen")}
              </button>
            </div>
          ) : (
            <span className="text-[13px] ink-muted">{t("admin.auditAllRead")}</span>
          )
        ) : null}
      </div>

      {view === "all" ? (
        <div className="mb-4 flex flex-col gap-3 lg:flex-row lg:items-start">
          <SearchBox
            className="flex-1"
            value={search}
            onChange={value => { setSearch(value); setPage(1); }}
            label={t("admin.auditSearch")}
            hint={t("admin.auditSearchHint")}
          />
          <Select
            value={area}
            onChange={event => { setArea(isAuditArea(event.target.value) ? event.target.value : ""); setPage(1); }}
            aria-label={t("admin.auditAreaLabel")}
            className={`${fieldClass} lg:w-60`}
          >
            <option value="">{t("admin.auditAreaAll")}</option>
            {AUDIT_AREAS.map(option => <option key={option} value={option}>{t(`admin.auditArea.${option}`)}</option>)}
          </Select>
          {/* Drawn while the stores are read, so it never arrives and pushes
              the list down; a store the address names stays chosen. */}
          {seesStores ? <Select
            value={storeId ? String(storeId) : ""}
            onChange={event => chooseStore(event.target.value)}
            aria-label={t("admin.filterStore")}
            disabled={stores.isLoading}
            className={`${fieldClass} lg:w-56`}
          >
            <option value="">{t("admin.statusAllStores")}</option>
            {(stores.data?.rows ?? []).map(store => <option key={store.id} value={store.id}>{store.name}</option>)}
          </Select> : null}
        </div>
      ) : null}

      {active.isLoading ? (
        <SkeletonRows label={t("admin.loading")} />
      ) : failedToLoad(active) ? (
        <QueryGate queries={[active]}>{() => null}</QueryGate>
      ) : rows.length === 0 ? (
        <EmptyState title={narrowed && view === "all" ? t("admin.auditNoMatch") : t("admin.noAudit")} />
      ) : (
        <>
          <ol className="divide-y divide-[#eef1f5] overflow-hidden rounded-2xl border border-[#e3e8f0] bg-white shadow-[0_1px_2px_rgba(10,40,90,0.05)]">
            {rows.map(entry => {
              const change = summarise(entry.before, entry.after);
              const label = `action.${entry.action}`;
              const automatic = (entry.after as Record<string, unknown> | null)?.automatic === true;
              const shown = (value: unknown) => change ? shownAuditValue(change.field, value, entry, { t, money }) : "";
              return (
                <li key={entry.id} className="px-4 py-3.5 sm:px-5">
                  <div className="flex flex-wrap items-baseline justify-between gap-x-4 gap-y-1">
                    <p className="text-[14px] font-bold text-[#0a285a]">
                      {isMessageKey(label) ? t(label as MessageKey) : entry.action}
                      {entry.subjectLabel ? <span className="ms-2 font-semibold text-[#3d5376]"><bdi>{entry.subjectLabel}</bdi></span> : null}
                    </p>
                    <time dateTime={new Date(entry.createdAt).toISOString()} className="text-[12px] ink-muted">{when(entry.createdAt)}</time>
                  </div>

                  <p className="mt-1 flex flex-wrap items-center gap-x-3 gap-y-1 text-[13px] text-[#536b8c]">
                    {change ? (
                      /* The two values in the page's words — a status by its
                         name, a price in full — each isolated, so a figure
                         keeps its order inside an Arabic line; the arrow
                         points the way the page reads. */
                      <span className="inline-flex items-center gap-1.5 rounded-md bg-[#f2f5f9] px-1.5 py-0.5 text-[12px] text-[#0a285a]">
                        <bdi>{shown(change.from)}</bdi>
                        <span aria-hidden className="rtl:-scale-x-100 inline-block">→</span>
                        <span className="sr-only">{t("admin.auditChangedTo")}</span>
                        <bdi>{shown(change.to)}</bdi>
                      </span>
                    ) : null}
                    <span>
                      {automatic || !entry.actorEmail
                        ? t("admin.auditAutomatic")
                        : t("admin.auditBy", { name: isolate(entry.actorEmail) })}
                    </span>
                    {/* The rank they held at the time, frozen on the row — not
                        the one they hold today, which is a different fact. */}
                    {entry.actorRole ? <Pill>{t(roleLabel(entry.actorRole))}</Pill> : null}
                    {/* "And who authorised them" — the half of requirement 3.3.9
                        the trail could not answer. Shown only where it was
                        resolved: absent means the actor is this installation's
                        first administrator, and a row reading "authorised by
                        nobody" would be an accusation rather than a fact. */}
                    {entry.authorisedByEmail ? (
                      <span className="ink-muted">{t("admin.auditAuthorisedBy", { name: isolate(entry.authorisedByEmail) })}</span>
                    ) : null}
                  </p>
                </li>
              );
            })}
          </ol>
          {view === "all" && entries.data ? <Pager page={entries.data} onPage={next => { setPage(next); window.scrollTo({ top: 0 }); }} /> : null}
        </>
      )}
    </>
  );
}
