/**
 * People asking to open a store.
 *
 * Requirement 3.3.1's reviewing half. **Approving creates the store and makes
 * the applicant its owner — there is no second step**, because a vendor left
 * `pending` after an approval is a state somebody has to clear later, and that
 * is the arrangement where a seller is told they are open and is not.
 *
 * The page shows what the applicant wrote, what is still missing, and the
 * documents they uploaded, each to be accepted or turned down with a reason
 * before the application can be — a store approved on a file nobody opened
 * was not approved on it. Links an older application gave are still shown.
 *
 * Rejecting takes a reason and the reason is not optional: a rejection nobody
 * can act on is an application that comes back unchanged.
 */
import { AdminShell } from "@/components/admin/AdminShell";
import { usePortalTitle } from "@/hooks/usePortalTitle";
import { Pager } from "@/components/ui/Pager";
import { QueryGate } from "@/components/ui/QueryGate";
import { buttonClass, EmptyState, fieldClass, Notice, PageHeader, Pill, ProblemLine, SearchBox, Segmented, SkeletonCards, smallButtonClass } from "@/components/admin/ui";
import { useAddressPage } from "@/hooks/useAddressPage";
import { usePausedSearch } from "@/hooks/usePausedSearch";
import { useDateFormat } from "@/hooks/useDateFormat";
import { useFormProblems } from "@/hooks/useFormProblems";
import { useMoney, useTranslation } from "@/hooks/useTranslation";
import { listText } from "@/lib/listText";
import { trpc } from "@/lib/trpc";
import { sendOnce } from "@/lib/pressGate";
import { DEFAULT_COMMISSION_PERCENT } from "@shared/inventory/commission";
import { zoneLabel } from "@shared/customer";
import {
  AGREEMENT_VERSION,
  APPLICATION_DESK_VIEWS,
  missingFromApplication,
  type ApplicationDeskView,
  type MissingField,
} from "@shared/inventory/sellerApplication";
import type { MessageKey } from "@shared/i18n/dictionary";
import { Check, ExternalLink, FilePlus2, LoaderCircle, Paperclip, Upload, X } from "lucide-react";
import { KIND_LABEL, STATUS_LABEL as DOCUMENT_STATUS_LABEL, STATUS_TONE, documentHref, useFileSize } from "@/components/account/DocumentUploads";
import { DOCUMENT_KINDS, DOCUMENT_NOTE_MAX, DOCUMENT_TYPES, MAX_DOCUMENT_BYTES, currentByKind } from "@shared/inventory/applicationDocuments";
import { useEffect, useRef, useState } from "react";
import { Link, useLocation, useSearch } from "wouter";
import { toast } from "sonner";

const MISSING_LABEL: Record<MissingField, MessageKey> = {
  contactEmail: "sell.fieldEmail",
  contactPhone: "sell.fieldPhone",
  governorate: "sell.fieldGovernorate",
  addressLine: "sell.fieldAddress",
  payoutIban: "sell.fieldIban",
  licenceNumber: "sell.fieldLicence",
  agreement: "sell.fieldAgreement",
};

const STATUS_LABEL: Record<string, MessageKey> = {
  draft: "admin.applicationStatusDraft",
  submitted: "admin.applicationStatusSubmitted",
  approved: "admin.applicationStatusApproved",
  rejected: "admin.applicationStatusRejected",
  more_needed: "admin.applicationStatusMoreNeeded",
};

const STATUS_TONE_OF: Record<string, "warning" | "navy" | "good" | "danger" | "neutral"> = {
  submitted: "warning",
  more_needed: "navy",
  approved: "good",
  rejected: "danger",
  draft: "neutral",
};

export default function AdminApplications() {
  usePortalTitle("admin.applications");
  return <AdminShell need="stores.manage">{() => <Applications />}</AdminShell>;
}

function Applications() {
  const { t, tError, locale } = useTranslation();
  const money = useMoney();
  const formatDate = useDateFormat();
  /*
   * Which of the desk's views and the words it is narrowed by, in the address
   * beside the page: it listed what was waiting and nothing else, so an
   * applicant who rang about an application NetLet had sent back or turned
   * down was nowhere to be found. A change starts at the first page.
   */
  const [page, setPage] = useAddressPage();
  const [location, navigate] = useLocation();
  const address = useSearch();
  const params = new URLSearchParams(address);
  const askedView = params.get("view") ?? "";
  const view: ApplicationDeskView = (APPLICATION_DESK_VIEWS as readonly string[]).includes(askedView) ? askedView as ApplicationDeskView : "submitted";
  const writeDesk = (patch: { view?: ApplicationDeskView; q?: string }) => {
    const next = new URLSearchParams(address);
    next.delete("page");
    if (patch.view !== undefined) {
      if (patch.view === "submitted") next.delete("view");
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
  const [reasons, setReasons] = useState<Record<number, string>>({});
  /* The row whose Reject or Ask for more was pressed over an empty reason:
     said under the box and the box focused, where both greyed out. */
  const [unsaid, setUnsaid] = useState<number | null>(null);
  /* The rate each store will be charged, per row: the standard one until the
     administrator changes it (3.3.2). */
  const [rates, setRates] = useState<Record<number, string>>({});
  const [fixedRates, setFixedRates] = useState<Record<number, string>>({});

  /* The queue asks the server for what is waiting rather than filtering a page
     of everything: with paging the second reports an empty queue the moment it
     grows past one page — the mistake the product review queue already fixed. */
  const list = trpc.inventory.applications.list.useQuery(
    { status: view, query: term || undefined, page },
    { placeholderData: previous => previous },
  );
  const counts = list.data?.counts;
  const utils = trpc.useUtils();
  const refresh = () => {
    void utils.inventory.applications.list.invalidate();
    void utils.inventory.applications.waiting.invalidate();
    void utils.inventory.vendors.list.invalidate();
  };

  const approve = trpc.inventory.applications.approve.useMutation({
    onSuccess: () => { toast.success(t("admin.applicationApproved")); refresh(); },
    onError: error => toast.error(tError(error.message)),
  });
  const reject = trpc.inventory.applications.reject.useMutation({
    onSuccess: () => { toast.success(t("admin.applicationRejected")); refresh(); },
    onError: error => toast.error(tError(error.message)),
  });
  /* NetLet's other answer (3.3.1): the application goes back to the applicant
     with the note, rather than being refused. */
  const askMore = trpc.inventory.applications.requestMore.useMutation({
    onSuccess: () => { toast.success(t("admin.applicationAskedMore")); refresh(); },
    onError: error => toast.error(tError(error.message)),
  });

  /* Only a web address becomes a link. The server refuses anything else now,
     but an application saved before that may still carry one, and the person
     opening it is an administrator. */
  const webAddress = (value: string | null) => (value && /^https?:\/\/\S+$/i.test(value) ? value : null);
  const deciding = approve.isPending ? approve.variables?.id : reject.isPending ? reject.variables?.id : askMore.isPending ? askMore.variables?.id : undefined;

  return (
    <>
      <PageHeader title={t("admin.applications")} description={t("admin.applicationsNote")} />

      {/* Drawn from the start, so the list under them does not move when the counts come. */}
      <div className="mb-5 flex flex-col gap-3 lg:flex-row lg:items-start">
        <SearchBox
          value={search}
          onChange={setSearch}
          label={t("admin.applicationsSearch")}
          hint={t("admin.applicationsSearchHint")}
          maxLength={160}
          dir="auto"
          className="lg:w-80 lg:shrink-0"
        />
        <Segmented
          label={t("admin.applicationsView")}
          value={view}
          onChange={option => writeDesk({ view: option })}
          options={APPLICATION_DESK_VIEWS.map(option => ({ value: option, label: t(STATUS_LABEL[option]), count: counts ? counts[option] : null }))}
        />
      </div>

      {list.isLoading ? (
        <SkeletonCards count={2} label={t("admin.loading")} />
      ) : (
        <QueryGate queries={[list]}>
          {() => {
            const rows = list.data?.rows ?? [];
            if (rows.length === 0) {
              return <EmptyState title={t(term ? "admin.applicationsNoMatch" : view === "submitted" ? "admin.applicationsEmpty" : "admin.applicationsNoneHere")} />;
            }
            return (
              <>
                <ul className="space-y-4">
                  {rows.map(row => {
                    const missing = missingFromApplication(row);
                    const licenceDoc = webAddress(row.licenceDocUrl);
                    const identityDoc = webAddress(row.identityDocUrl);
                    const reasonId = `reject-${row.id}`;
                    const rateId = `rate-${row.id}`;
                    return (
                      <li key={row.id} className="overflow-hidden rounded-2xl border border-[#e3e8f0] bg-white shadow-[0_1px_2px_rgba(10,40,90,0.05)]">
                        <div className="p-4 sm:p-5">
                          <div className="flex flex-wrap items-start justify-between gap-3">
                            <div className="min-w-0">
                              <p dir="auto" className="text-[16px] font-bold text-[#0a285a]">{row.storeName}</p>
                              <p className="mt-0.5 text-[13px] ink-muted">
                                <bdi dir="ltr">{row.applicantEmail}</bdi> · {formatDate(row.createdAt)}
                              </p>
                            </div>
                            <Pill tone={STATUS_TONE_OF[row.status] ?? "warning"}>{t(STATUS_LABEL[row.status] ?? "admin.applicationStatusSubmitted")}</Pill>
                          </div>

                          <dl className="mt-4 grid gap-x-6 gap-y-2 text-[14px] sm:grid-cols-2">
                            <Row label={t("sell.fieldEmail")} value={row.contactEmail} ltr />
                            <Row label={t("sell.fieldPhone")} value={row.contactPhone} ltr />
                            <Row label={t("sell.fieldGovernorate")} value={zoneLabel(row.governorate, locale === "ar")} />
                            <Row label={t("sell.fieldAddress")} value={row.addressLine} />
                            <Row
                              label={t("sell.fieldLicence")}
                              value={row.underPlatformLicence ? t("admin.underPlatformLicence") : row.licenceNumber}
                              ltr={!row.underPlatformLicence}
                            />
                            <Row label={t("sell.fieldIban")} value={row.payoutIban} ltr />
                          </dl>

                          {/* Links, because that is what an applicant could give. They
                              open in a new tab: losing the queue to read a PDF means
                              finding your place in it again. */}
                          {licenceDoc || identityDoc ? (
                            <p className="mt-4 flex flex-wrap items-center gap-2 text-[13px]">
                              <span className="font-semibold text-[#536b8c]">{t("admin.applicationDocs")}</span>
                              {licenceDoc ? (
                                <a href={licenceDoc} target="_blank" rel="noreferrer noopener" className={smallButtonClass.secondary}>
                                  {t("admin.applicationLicenceDoc")} <ExternalLink className="size-3.5" aria-hidden />
                                </a>
                              ) : null}
                              {identityDoc ? (
                                <a href={identityDoc} target="_blank" rel="noreferrer noopener" className={smallButtonClass.secondary}>
                                  {t("admin.applicationIdentityDoc")} <ExternalLink className="size-3.5" aria-hidden />
                                </a>
                              ) : null}
                            </p>
                          ) : null}

                          {row.status === "submitted" ? <DocumentReview applicationId={row.id} /> : null}

                          {row.agreementVersion ? (
                            <p className="mt-3 text-[13px] ink-muted">
                              {t("admin.applicationAgreed", { version: formatDate(`${row.agreementVersion}T12:00:00+03:00`) })}
                              {row.agreementVersion !== AGREEMENT_VERSION ? " ⚠" : ""}
                            </p>
                          ) : null}

                          {row.status !== "submitted" ? (
                            /* What became of it, and NetLet's last word to the
                               applicant: the note rides in `rejection_reason`
                               whichever answer it was. */
                            <div className="mt-4 rounded-xl border border-[#e1e7ef] bg-[#fafbfd] p-3.5 text-[13px]">
                              {row.reviewedAt ? <p className="ink-muted">{t("admin.applicationReviewedOn", { date: formatDate(row.reviewedAt) })}</p> : null}
                              {row.rejectionReason ? (
                                <>
                                  <p className="mt-1 font-semibold text-[#0a285a]">{t("admin.applicationNoteSent")}</p>
                                  <p dir="auto" className="mt-0.5 leading-5 text-[#0a285a]">“{row.rejectionReason}”</p>
                                </>
                              ) : null}
                              {row.status === "approved" && row.vendorId ? (
                                <Link href={`/admin/vendors/${row.vendorId}`} className={`${smallButtonClass.secondary} mt-3`}>{t("admin.applicationOpenStore")}</Link>
                              ) : null}
                            </div>
                          ) : (
                          <>
                          {/* The rate is NetLet's decision, taken here, with the
                              applicant's proposal and reason beside it — and the
                              standard rate unless somebody changes it, so approving
                              never quietly applies what was asked for. */}
                          <div className="mt-4 rounded-xl border border-[#e1e7ef] bg-[#fafbfd] p-3.5">
                            <p className="text-[13px] text-[#0a285a]">
                              {row.proposedCommissionPercent
                                ? t("admin.applicationProposed", { rate: String(Number(row.proposedCommissionPercent)), standard: String(Number(DEFAULT_COMMISSION_PERCENT)) })
                                : row.proposedCommissionFixed
                                  ? t("admin.applicationProposedFixed", { amount: money({ amount: row.proposedCommissionFixed, currencyCode: "KWD" }), standard: String(Number(DEFAULT_COMMISSION_PERCENT)) })
                                  : t("admin.applicationNoProposal", { standard: String(Number(DEFAULT_COMMISSION_PERCENT)) })}
                            </p>
                            {row.commissionNote ? <p dir="auto" className="mt-1 text-[13px] leading-5 ink-muted">“{row.commissionNote}”</p> : null}
                            <div className="mt-3 flex flex-wrap items-end gap-2">
                              <div>
                                <label htmlFor={rateId} className="block text-[13px] font-semibold text-[#0a285a]">{t("admin.applicationRate")}</label>
                                <input
                                  id={rateId}
                                  dir="ltr"
                                  inputMode="decimal"
                                  value={rates[row.id] ?? String(Number(DEFAULT_COMMISSION_PERCENT))}
                                  onChange={event => setRates({ ...rates, [row.id]: event.target.value })}
                                  className={`${fieldClass} mt-1.5 h-9 max-w-24`}
                                />
                              </div>
                              {/* A fixed amount per sale (3.3.2), beside the rate or instead of it. */}
                              <div>
                                <label htmlFor={`${rateId}-fixed`} className="block text-[13px] font-semibold text-[#0a285a]">{t("admin.applicationFixed")}</label>
                                <input
                                  id={`${rateId}-fixed`}
                                  dir="ltr"
                                  inputMode="decimal"
                                  placeholder="0.000"
                                  value={fixedRates[row.id] ?? ""}
                                  onChange={event => setFixedRates({ ...fixedRates, [row.id]: event.target.value })}
                                  className={`${fieldClass} mt-1.5 h-9 max-w-28`}
                                />
                              </div>
                              {row.proposedCommissionPercent || row.proposedCommissionFixed ? (
                                <button
                                  type="button"
                                  onClick={() => {
                                    if (row.proposedCommissionPercent) setRates({ ...rates, [row.id]: String(Number(row.proposedCommissionPercent)) });
                                    else {
                                      setRates({ ...rates, [row.id]: "0" });
                                      setFixedRates({ ...fixedRates, [row.id]: row.proposedCommissionFixed ?? "" });
                                    }
                                  }}
                                  className={smallButtonClass.secondary}
                                >
                                  {t("admin.applicationUseProposed")}
                                </button>
                              ) : null}
                            </div>
                          </div>

                          {/* Approving is guarded by the same function the server
                              runs, so the button cannot offer what the API refuses. */}
                          {missing.length > 0 ? (
                            <Notice tone="danger" className="mt-4">
                              {t("admin.applicationMissing", { fields: listText(missing.map(item => t(MISSING_LABEL[item])), locale) })}
                            </Notice>
                          ) : null}
                          {row.documentsWaiting > 0 ? (
                            <Notice tone="warning" className="mt-4">{t("admin.applicationDocsWaiting", { count: row.documentsWaiting })}</Notice>
                          ) : null}
                          </>
                          )}
                        </div>

                        {row.status === "submitted" ? (
                        <div className="border-t border-[#eef1f5] bg-[#fafbfd] px-4 py-4 sm:px-5">
                          <label htmlFor={reasonId} className="block text-[13px] font-semibold text-[#0a285a]">{t("admin.applicationReason")}</label>
                          <input
                            id={reasonId}
                            dir="auto"
                            value={reasons[row.id] ?? ""}
                            onChange={event => setReasons({ ...reasons, [row.id]: event.target.value })}
                            aria-invalid={unsaid === row.id && !(reasons[row.id] ?? "").trim() ? true : undefined}
                            aria-describedby={unsaid === row.id && !(reasons[row.id] ?? "").trim() ? `${reasonId}-problem` : undefined}
                            className={`${fieldClass} mt-1.5`}
                          />
                          {unsaid === row.id && !(reasons[row.id] ?? "").trim()
                            ? <ProblemLine id={`${reasonId}-problem`} className="mt-1.5">{t("admin.applicationNeedReason")}</ProblemLine>
                            : null}
                          <div className="mt-3 flex flex-wrap justify-end gap-2">
                            <button
                              type="button"
                              onClick={() => {
                                if (!(reasons[row.id] ?? "").trim()) { setUnsaid(row.id); document.getElementById(reasonId)?.focus(); return; }
                                askMore.mutate({ id: row.id, note: reasons[row.id] ?? "" });
                              }}
                              disabled={deciding !== undefined}
                              className={buttonClass.secondary}
                            >
                              {deciding === row.id && askMore.isPending ? <LoaderCircle className="size-4 animate-spin" aria-hidden /> : <FilePlus2 className="size-4" aria-hidden />}
                              {t("admin.applicationAskMore")}
                            </button>
                            <button
                              type="button"
                              onClick={() => {
                                if (!(reasons[row.id] ?? "").trim()) { setUnsaid(row.id); document.getElementById(reasonId)?.focus(); return; }
                                reject.mutate({ id: row.id, reason: reasons[row.id] ?? "" });
                              }}
                              disabled={deciding !== undefined}
                              className={buttonClass.quietDanger}
                            >
                              {deciding === row.id && reject.isPending ? <LoaderCircle className="size-4 animate-spin" aria-hidden /> : <X className="size-4" aria-hidden />}
                              {t("admin.applicationReject")}
                            </button>
                            <button
                              type="button"
                              onClick={() => sendOnce(approve, { id: row.id, commissionPercent: (rates[row.id] ?? "").trim() || null, commissionFixed: (fixedRates[row.id] ?? "").trim() || null })}
                              disabled={missing.length > 0 || row.documentsWaiting > 0 || deciding !== undefined}
                              className={buttonClass.primary}
                            >
                              {deciding === row.id && approve.isPending ? <LoaderCircle className="size-4 animate-spin" aria-hidden /> : <Check className="size-4" aria-hidden />}
                              {t("admin.applicationApprove")}
                            </button>
                          </div>
                        </div>
                        ) : null}
                      </li>
                    );
                  })}
                </ul>
                {list.data ? <Pager page={list.data} onPage={setPage} /> : null}
              </>
            );
          }}
        </QueryGate>
      )}
    </>
  );
}

/**
 * One application's uploaded documents, each kind's newest file with its
 * decision. A file waiting is accepted, or turned down with a reason the
 * applicant reads. Opening one downloads it: a civil ID never renders as a
 * page on NetLet's origin.
 */
function DocumentReview({ applicationId }: { applicationId: number }) {
  const { t, tError } = useTranslation();
  const size = useFileSize();
  const utils = trpc.useUtils();
  const documents = trpc.inventory.applications.documents.useQuery({ applicationId });
  const [rejecting, setRejecting] = useState<number | null>(null);
  const [note, setNote] = useState("");
  const review = trpc.inventory.applications.reviewDocument.useMutation({
    onSuccess: status => {
      toast.success(t(status === "accepted" ? "documents.accepted" : "documents.rejected"));
      setRejecting(null);
      setNote("");
      noteCheck.reset();
      void utils.inventory.applications.documents.invalidate({ applicationId });
      void utils.inventory.applications.list.invalidate();
    },
    onError: error => toast.error(tError(error.message)),
  });
  /* Turning a paper down needs the reason the applicant reads; it greyed the
     button out over an empty box with no sentence. One paper at a time. */
  const noteCheck = useFormProblems({ note: note.trim() ? null : "documents.needReason" }, { note: `document-note-${rejecting ?? 0}` });
  const current = currentByKind(documents.data ?? []);
  const contractInput = useRef<HTMLInputElement | null>(null);
  const [attaching, setAttaching] = useState(false);
  /* NetLet's final contract (3.3.1), sent to the applicant to sign and upload. */
  const attach = async (file: File | undefined) => {
    if (!file) return;
    setAttaching(true);
    try {
      if (file.size > MAX_DOCUMENT_BYTES) throw new Error("documents.tooLarge");
      const response = await fetch("/api/applications/documents", {
        method: "POST",
        headers: { "Content-Type": file.type, "X-NetLet-Document-Kind": "contract", "X-NetLet-Application-Id": String(applicationId), "X-NetLet-File-Name": encodeURIComponent(file.name) },
        body: file,
        credentials: "same-origin",
      });
      const body = (await response.json().catch(() => ({}))) as { error?: string };
      if (!response.ok) throw new Error(body.error ?? "documents.failed");
      toast.success(t("documents.contractAttached"));
      void utils.inventory.applications.documents.invalidate({ applicationId });
    } catch (error) {
      toast.error(tError(error instanceof Error ? error.message : "documents.failed"));
    } finally {
      setAttaching(false);
      if (contractInput.current) contractInput.current.value = "";
    }
  };
  if (documents.isLoading) return null;
  return (
    <section className="mt-4" aria-label={t("documents.title")}>
      <div className="flex flex-wrap items-center justify-between gap-2">
        <p className="text-[13px] font-semibold text-[#536b8c]">{t("documents.title")}</p>
        <input ref={contractInput} type="file" accept={DOCUMENT_TYPES.join(",")} className="sr-only" tabIndex={-1} aria-hidden onChange={event => void attach(event.target.files?.[0])} />
        <button type="button" onClick={() => contractInput.current?.click()} disabled={attaching} className={smallButtonClass.secondary}>
          {attaching ? <LoaderCircle className="size-4 animate-spin" aria-hidden /> : <Upload className="size-4" aria-hidden />}
          {t(current.has("contract") ? "documents.replaceContract" : "documents.attachContract")}
        </button>
      </div>
      {current.size === 0 ? (
        <p className="mt-1 text-[13px] ink-muted">{t("documents.noneUploaded")}</p>
      ) : (
        <ul className="mt-2 divide-y divide-[#eef1f5] rounded-xl border border-[#e1e7ef]">
          {DOCUMENT_KINDS.filter(kind => current.has(kind)).map(kind => {
            const { latest, replacing } = current.get(kind)!;
            const noteId = `document-note-${latest.id}`;
            return (
              <li key={kind} className="p-3 text-[13px] text-[#0a285a]">
                <div className="flex flex-wrap items-start justify-between gap-2">
                  <p className="font-bold">{t(KIND_LABEL[kind])}</p>
                  <span className={`inline-flex shrink-0 items-center rounded-full px-2.5 py-1 text-[12px] leading-none font-semibold ${STATUS_TONE[latest.status]}`}>{t(DOCUMENT_STATUS_LABEL[latest.status])}</span>
                </div>
                <a href={documentHref(latest.id)} download className="mt-1 inline-flex max-w-full items-center gap-1.5 font-semibold hover:underline">
                  <Paperclip className="size-3.5 shrink-0" aria-hidden /><bdi className="truncate">{latest.fileName}</bdi>
                </a>
                <span className="ink-muted"> · {size(latest.byteSize)}</span>
                {latest.reviewNote ? <p dir="auto" className="mt-1 ink-muted">{t("documents.reviewerNote", { note: latest.reviewNote })}</p> : null}
                {replacing ? (
                  <p className="mt-1 ink-muted">
                    {t("documents.replacingAdmin")}{" "}
                    <a href={documentHref(replacing.id)} download className="font-semibold hover:underline"><bdi>{replacing.fileName}</bdi></a>
                  </p>
                ) : null}
                {latest.status === "pending" && kind !== "contract" ? (
                  rejecting === latest.id ? (
                    <div className="mt-2">
                      <label htmlFor={noteId} className="block text-[13px] font-semibold">{t("documents.rejectReason")}</label>
                      <input
                        id={noteId}
                        dir="auto"
                        value={note}
                        maxLength={DOCUMENT_NOTE_MAX}
                        onChange={event => setNote(event.target.value)}
                        aria-invalid={noteCheck.shown("note") ? true : undefined}
                        aria-describedby={noteCheck.shown("note") ? `${noteId}-problem` : undefined}
                        className={`${fieldClass} mt-1.5`}
                      />
                      {noteCheck.shown("note") ? <ProblemLine id={`${noteId}-problem`} className="mt-1.5">{t(noteCheck.shown("note")!)}</ProblemLine> : null}
                      <div className="mt-2 flex flex-wrap gap-2">
                        <button type="button" onClick={() => { if (noteCheck.passes()) review.mutate({ id: latest.id, decision: "reject", note }); }} disabled={review.isPending} className={smallButtonClass.quietDanger}>
                          {t("documents.reject")}
                        </button>
                        <button type="button" onClick={() => { setRejecting(null); setNote(""); noteCheck.reset(); }} className={smallButtonClass.secondary}>{t("documents.keep")}</button>
                      </div>
                    </div>
                  ) : (
                    <div className="mt-2 flex flex-wrap gap-2">
                      <button type="button" onClick={() => sendOnce(review, { id: latest.id, decision: "accept" })} disabled={review.isPending} aria-label={`${t("documents.accept")}: ${t(KIND_LABEL[kind])}`} className={smallButtonClass.primary}>
                        <Check className="size-4" aria-hidden />{t("documents.accept")}
                      </button>
                      <button type="button" onClick={() => { setRejecting(latest.id); setNote(""); noteCheck.reset(); }} disabled={review.isPending} aria-label={`${t("documents.reject")}: ${t(KIND_LABEL[kind])}`} className={smallButtonClass.quietDanger}>
                        <X className="size-4" aria-hidden />{t("documents.reject")}
                      </button>
                    </div>
                  )
                ) : null}
              </li>
            );
          })}
        </ul>
      )}
    </section>
  );
}

function Row({ label, value, ltr }: { label: string; value: string | null; ltr?: boolean }) {
  if (!value) return null;
  return (
    <div className="flex min-w-0 gap-2">
      <dt className="shrink-0 font-semibold text-[#536b8c]">{label}</dt>
      {/* A value that is always Latin gets `bdi`, never `dir` on the block:
          the characters read left to right, the line belongs on its own side. */}
      {/* Broken where it must rather than cut: an IBAN read with its end
          missing cannot be checked against the bank's letter. */}
      <dd className="min-w-0 text-[#0a285a] [overflow-wrap:anywhere]">
        {ltr ? <bdi dir="ltr">{value}</bdi> : <span dir="auto">{value}</span>}
      </dd>
    </div>
  );
}
