/**
 * The returns desk (3.2.8): what a store has to collect, receive and pay back.
 *
 * Most requests arrive already decided (3.5.2) — the desk is mostly the
 * operations after the decision, which is where returns go wrong in practice:
 * a parcel nobody collected, an item received and never refunded. Open work
 * sorts first, then refunds still owed in cash, then history.
 *
 * The rest — "other", which no rule can read, and an approval a seller
 * disputes — are read by a model, answered by the seller and confirmed by
 * NetLet, and only then told to the shopper.
 *
 * Each button comes from `returnActions`, the same function the server
 * refuses with, so the desk cannot offer a step the API would reject. Deciding
 * and receiving are a manager's (`returns.handle`); an administrator sees every
 * store's and may overrule an approval, because a refusal a seller can be
 * argued out of needs somebody above both parties.
 */
import { Sparkles, Undo2 } from "lucide-react";
import { usePortalTitle } from "@/hooks/usePortalTitle";
import { useEffect, useState } from "react";
import { toast } from "sonner";
import { AdminShell } from "@/components/admin/AdminShell";
import { QueryGate } from "@/components/ui/QueryGate";
import { EmptyState, fieldClass, isolate, Notice, PageHeader, Pill, ProblemLine, SearchBox, Segmented, SkeletonRows, smallButtonClass } from "@/components/admin/ui";
import { ConfirmDialog } from "@/components/ui/ConfirmDialog";
import { useDateFormat } from "@/hooks/useDateFormat";
import { useFormProblems } from "@/hooks/useFormProblems";
import { usePausedSearch } from "@/hooks/usePausedSearch";
import { useLinkedSearch } from "@/hooks/useLinkedSearch";
import { useMoney, useTranslation } from "@/hooks/useTranslation";
import { trpc } from "@/lib/trpc";
import { sendOnce } from "@/lib/pressGate";
import type { Actor } from "@shared/inventory/permissions";
import { isMessageKey, type MessageKey } from "@shared/i18n/dictionary";
import { doorLine } from "@shared/commerce/orderReceipt";
import { RETURN_DESK_PAGE } from "@shared/commerce/returnRequests";
import type { AppRouter } from "../../../../../Backend/src/routes";
import { refundSaid } from "@/lib/refundWords";
import { addMoney, toFils } from "@shared/money";
import type { inferRouterOutputs } from "@trpc/server";

type Row = inferRouterOutputs<AppRouter>["returns"]["list"][number];

const REASON_LABEL: Record<string, MessageKey> = {
  damaged: "returns.reasonDamaged",
  defective: "returns.reasonDefective",
  wrongItem: "returns.reasonWrongItem",
  notAsDescribed: "returns.reasonNotAsDescribed",
  tooSmall: "returns.reasonTooSmall",
  tooLarge: "returns.reasonTooLarge",
  changedMind: "returns.reasonChangedMind",
  other: "returns.reasonOther",
};

const STATUS_LABEL: Record<string, MessageKey> = {
  requested: "returns.statusRequested",
  review: "returns.statusReview",
  approved: "returns.statusApproved",
  declined: "returns.statusDeclined",
  collected: "returns.statusCollected",
  refunded: "returns.statusRefunded",
  exchanged: "returns.statusExchanged",
  cancelled: "returns.statusCancelled",
};

const SUGGESTION_LABEL: Record<string, MessageKey> = {
  approve: "returns.suggestApprove",
  decline: "returns.suggestDecline",
  exchange: "returns.suggestExchange",
};

const STATUS_TONE: Record<string, "warning" | "navy" | "good" | "neutral" | "danger"> = {
  requested: "warning",
  review: "warning",
  approved: "navy",
  collected: "navy",
  refunded: "good",
  exchanged: "good",
  declined: "danger",
  cancelled: "neutral",
};

export default function AdminReturns() {
  usePortalTitle("admin.returns");
  return <AdminShell need="returns.handle">{actor => <Returns actor={actor} />}</AdminShell>;
}

function Returns({ actor }: { actor: Actor }) {
  const { t } = useTranslation();
  /* Searched on the server, so an older request is found by the order's
     number, the item, the shopper's name or the store — what somebody calls
     about — rather than scrolled for past the hundred the desk reads. A link
     from the portal's search brings the order's number, and opens on every
     request, a finished one included, since that is what it found. */
  const [search, setSearch, linked] = useLinkedSearch();
  const [openOnly, setOpenOnly] = useState<"open" | "all">(linked ? "all" : "open");
  useEffect(() => {
    if (linked) setOpenOnly("all");
  }, [linked]);
  const term = usePausedSearch(search);
  const list = trpc.returns.list.useQuery(
    { open: openOnly === "open", query: term || undefined },
    { placeholderData: previous => previous },
  );

  return (
    <>
      <PageHeader title={t("admin.returns")} description={t("admin.returnsNote")} />
      <div className="mb-4 flex flex-col gap-3 lg:flex-row lg:items-start">
        <Segmented
          label={t("admin.returns")}
          className="w-fit"
          value={openOnly}
          onChange={setOpenOnly}
          options={[{ value: "open", label: t("admin.returnsTabOpen") }, { value: "all", label: t("admin.returnsTabAll") }]}
        />
        <SearchBox
          className="flex-1"
          value={search}
          onChange={setSearch}
          label={t("admin.returnsSearch")}
          hint={t(actor.kind === "admin" ? "admin.returnsSearchHintNetLet" : "admin.returnsSearchHint")}
        />
      </div>

      {list.isLoading ? (
        <SkeletonRows rows={3} label={t("admin.loading")} />
      ) : (
        <QueryGate queries={[list]}>
          {() => {
            const rows = list.data ?? [];
            if (rows.length === 0) return <EmptyState title={t(term ? "admin.returnsNoMatch" : "admin.returnsNone")} />;
            return (
              <>
                {/* The desk reads at most this many at once; it says so, and
                    the search finds the rest. */}
                {rows.length >= RETURN_DESK_PAGE ? <Notice className="mb-3">{t("admin.returnsCapped", { count: RETURN_DESK_PAGE })}</Notice> : null}
                <ul className="space-y-3">{rows.map(row => <ReturnCard key={row.id} row={row} actor={actor} />)}</ul>
              </>
            );
          }}
        </QueryGate>
      )}
    </>
  );
}

function ReturnCard({ row, actor }: { row: Row; actor: Actor }) {
  const { t, tError } = useTranslation();
  const money = useMoney();
  const formatDate = useDateFormat();
  const utils = trpc.useUtils();
  const [declining, setDeclining] = useState(false);
  /* Confirming a seller's decline starts from the words they wrote for the shopper. */
  const [reason, setReason] = useState(row.status === "review" ? row.declineReason ?? "" : "");
  const declineId = `decline-${row.id}`;
  const declineCheck = useFormProblems({ reason: reason.trim() ? null : "admin.returnsNeedReason" }, { reason: declineId });
  const reasonProblem = declineCheck.shown("reason");
  const [sendingRefund, setSendingRefund] = useState(false);
  const [receiving, setReceiving] = useState(false);
  const [restock, setRestock] = useState(true);

  const refresh = () => {
    void utils.returns.list.invalidate();
    void utils.returns.waiting.invalidate();
  };
  const done = (key: MessageKey) => () => { toast.success(t(key)); refresh(); };
  const fail = (error: { message: string }) => toast.error(tError(error.message));
  const seller = actor.kind !== "admin";
  /* A seller's answer goes to NetLet to confirm (3.5.2); an administrator's is final. */
  const decide = trpc.returns.decide.useMutation({
    onSuccess: () => { setDeclining(false); done(seller ? "admin.returnsSentToNetlet" : "admin.returnsSaved")(); },
    onError: fail,
  });
  const readOn = trpc.returns.readAvailable.useQuery(undefined, { staleTime: 300_000, enabled: row.reason === "other" && !row.aiSummary });
  const read = trpc.returns.read.useMutation({
    onSuccess: reading => { if (reading) refresh(); else toast.error(t("admin.returnsReadFailed")); },
    onError: fail,
  });
  const proposal = row.status === "review" ? (row.declineReason ? "decline" : "approve") : null;
  const collect = trpc.returns.collect.useMutation({ onSuccess: done("admin.returnsSaved"), onError: fail });
  const receive = trpc.returns.receive.useMutation({
    onSuccess: reply => {
      setReceiving(false);
      toast.success(reply.outcome === "exchanged"
        ? t("admin.returnsExchanged", { reference: reply.replacementReference ?? "" })
        : t("admin.returnsRefunded", { amount: money(addMoney(reply.refundAmount ?? "0", reply.storedBack ?? "0"), "KWD") }));
      refresh();
    },
    onError: fail,
  });
  const paid = trpc.returns.refundPaid.useMutation({ onSuccess: done("admin.returnsSaved"), onError: fail });

  const refund = refundSaid(row);
  /* What receiving it gives back: the item's share of what the shopper really paid, as the server works it out. */
  const refunds = row.kind === "refund" ? row.willRefund : null;
  const splitNote = !refunds ? null : [
    toFils(addMoney(refunds.cash, refunds.stored)) < toFils(row.lineTotal) ? t("admin.returnsLessCode", { price: money(row.lineTotal, "KWD") }) : null,
    toFils(refunds.stored) === 0n ? null : toFils(refunds.cash) === 0n ? t("admin.returnsAllStored") : t("admin.returnsSplit", { cash: money(refunds.cash, "KWD"), stored: money(refunds.stored, "KWD") }),
  ].filter(Boolean).join(" ");

  const where = row.destination?.addressLine ?? row.addressLine;
  const pending = decide.isPending || collect.isPending || receive.isPending || paid.isPending;

  return (
    <li className="overflow-hidden rounded-2xl border border-[#e3e8f0] bg-white shadow-[0_1px_2px_rgba(10,40,90,0.05)]">
      <div className="p-4 sm:p-5">
        <div className="flex flex-wrap items-start justify-between gap-x-4 gap-y-2">
          <div className="min-w-0">
            <p dir="auto" className="text-[15px] font-bold text-[#0a285a]">
              {row.productTitle}
              {row.quantity > 1 ? <span className="text-[13px] font-semibold text-[#536b8c]"> ×{row.quantity}</span> : null}
            </p>
            <p className="mt-0.5 text-[13px] ink-muted">
              <bdi dir="ltr" className="font-semibold text-[#3d5376]">{row.reference}</bdi>
              {actor.kind === "admin" && row.vendorName ? <> · <bdi>{row.vendorName}</bdi></> : null}
              {" · "}{formatDate(row.createdAt)}
            </p>
          </div>
          <Pill tone={STATUS_TONE[row.status] ?? "neutral"}>{t(STATUS_LABEL[row.status] ?? "returns.statusRequested")}</Pill>
        </div>
        <p className="mt-2 flex flex-wrap items-center gap-2 text-[13px] text-[#3d5376]">
          <Pill tone="navy">{t(row.kind === "exchange" ? "returns.kindExchange" : "returns.kindRefund")}</Pill>
          <span>{t(REASON_LABEL[row.reason] ?? "returns.reasonOther")}</span>
          {row.decidedBy === "auto" ? <span className="ink-muted">· {t("returns.decidedAutomatically")}</span> : null}
        </p>
        {row.note ? <p dir="auto" className="mt-3 rounded-xl bg-[#f4f6f9] px-3.5 py-2.5 text-[14px] leading-6 text-[#3d5376]">{row.note}</p> : null}

        {/* What a model read in the note (3.5.2): a suggestion, labelled as one. */}
        {row.aiSummary ? (
          <div className="mt-2 rounded-xl border border-[#d5dfeb] px-3.5 py-2.5 text-[13px] leading-5 text-[#3d5376]">
            <p className="flex flex-wrap items-center gap-x-2 font-semibold text-[#0a285a]">
              <Sparkles className="size-3.5" aria-hidden />{t("admin.returnsAiRead")}
              {row.aiSuggestion && SUGGESTION_LABEL[row.aiSuggestion] ? <Pill tone="navy">{t(SUGGESTION_LABEL[row.aiSuggestion])}</Pill> : null}
            </p>
            <p dir="auto" className="mt-1">{row.aiSummary}</p>
            <p className="mt-1 text-[12px] ink-muted">{t("admin.returnsAiNote")}</p>
          </div>
        ) : row.reason === "other" && (row.status === "requested" || row.status === "review") && readOn.data ? (
          <button type="button" disabled={read.isPending} onClick={() => sendOnce(read, { requestId: row.id })} className={`${smallButtonClass.secondary} mt-2`}>
            <Sparkles className="size-3.5" aria-hidden />{t(read.isPending ? "admin.returnsReading" : "admin.returnsReadNote")}
          </button>
        ) : null}

        {/* The seller's answer, while NetLet confirms it or after. */}
        {row.vendorResponse || proposal ? (
          <div className="mt-2 text-[13px] leading-5 text-[#3d5376]">
            {proposal ? <p className="font-semibold text-[#0a285a]">{t(proposal === "approve" ? "admin.returnsSellerProposesApprove" : "admin.returnsSellerProposesDecline")}</p> : null}
            {row.vendorResponse ? <p>{t("admin.returnsSellerSaid", { words: isolate(row.vendorResponse) })}</p> : null}
            {row.status === "review" && seller ? <p className="mt-0.5 ink-muted">{t("admin.returnsWaitingNetlet")}</p> : null}
          </div>
        ) : null}
        {row.declineReason && row.status !== "review" ? <p dir="auto" className="mt-2 text-[13px] text-[#8c2f22]">{isMessageKey(row.declineReason) ? t(row.declineReason) : row.declineReason}</p> : null}

        {/* Where to collect it, while there is something to collect. */}
        {row.status === "approved" ? (
          <p className="mt-3 text-[13px] leading-5 text-[#3d5376]">
            <span className="font-semibold text-[#0a285a]">{t("admin.returnsCollectFrom")}</span>{" "}
            {doorLine({ name: row.contactName, phone: row.contactPhone, address: where }, "contact")}
          </p>
        ) : null}
        {row.status === "refunded" ? (
          <p className={`mt-3 text-[14px] font-bold ${row.refundPaidAt ? "text-[#2f5d33]" : row.refundUnderWay ? "text-[#0a285a]" : "text-[#8c2f22]"}`}>
            {!refund.cash ? null : row.refundPaidAt
              ? t("returns.refundPaid", { amount: money(refund.cash, "KWD") })
              /* Paid online: it goes back the way it came, and the payment company takes its time. */
              : t(row.refundUnderWay ? "admin.returnsRefundOnWay" : "admin.returnsRefundOwed", { amount: money(refund.cash, "KWD") })}
            {refund.stored ? <> {t("returns.storedBack", { amount: money(refund.stored, "KWD") })}</> : null}
          </p>
        ) : null}
        {row.status === "exchanged" && row.replacementReference ? (
          <p className="mt-3 text-[13px] text-[#3d5376]">{t("returns.replacementSent")} <bdi dir="ltr" className="font-semibold">{row.replacementReference}</bdi></p>
        ) : null}
      </div>

      {row.actions.length > 0 ? (
        <div className="border-t border-[#eef1f5] bg-[#fafbfd] px-4 py-3 sm:px-5">
          <div className="flex flex-wrap items-center justify-end gap-2">
            {row.actions.includes("receive") ? (
              /* The one question only the person holding the item can answer,
                 asked before the press rather than inside the dialog. */
              <label className="me-auto flex items-center gap-2 text-[13px] font-semibold text-[#0a285a]">
                <input type="checkbox" checked={restock} onChange={event => setRestock(event.target.checked)} className="size-4 accent-[#0a285a]" />
                {t("admin.returnsRestock")}
              </label>
            ) : null}
            {row.actions.includes("decline") || row.actions.includes("dispute") ? (
              <button type="button" disabled={pending} aria-expanded={declining} onClick={() => setDeclining(!declining)} className={smallButtonClass.quietDanger}>
                {t(row.actions.includes("dispute") ? "admin.returnsDispute" : seller ? "admin.returnsProposeDecline" : "admin.returnsDecline")}
              </button>
            ) : null}
            {row.actions.includes("approve") ? (
              <button type="button" disabled={pending} onClick={() => sendOnce(decide, { requestId: row.id, approve: true })} className={smallButtonClass.primary}>
                {t(seller ? "admin.returnsProposeApprove" : "admin.returnsApprove")}
              </button>
            ) : null}
            {row.actions.includes("collect") ? (
              <button type="button" disabled={pending} onClick={() => sendOnce(collect, { requestId: row.id })} className={smallButtonClass.primary}>
                {t("admin.returnsCollected")}
              </button>
            ) : null}
            {row.actions.includes("receive") ? (
              <button type="button" disabled={pending} onClick={() => setReceiving(true)} className={smallButtonClass.primary}>
                {t(row.kind === "exchange" ? "admin.returnsReceiveExchange" : "admin.returnsReceiveRefund")}
              </button>
            ) : null}
            {row.actions.includes("markRefundPaid") ? (
              /* Cash is recorded once handed back; an online order's refund is sent by this press, so it asks first. */
              <button type="button" disabled={pending} onClick={() => row.paidOnline ? setSendingRefund(true) : sendOnce(paid, { requestId: row.id })} className={smallButtonClass.primary}>
                {t(row.paidOnline ? "admin.returnsSendRefund" : "admin.returnsMarkPaid")}
              </button>
            ) : null}
          </div>

          {declining ? (
            <form
              className="mt-3 flex flex-wrap items-end gap-2"
              noValidate
              onSubmit={event => { event.preventDefault(); if (declineCheck.passes()) decide.mutate({ requestId: row.id, approve: false, reason }); }}
            >
              <div className="min-w-[220px] flex-1">
                <label htmlFor={declineId} className="block text-[13px] font-semibold text-[#0a285a]">{t(row.actions.includes("dispute") ? "admin.returnsDisputeWhy" : "admin.returnsDeclineWhy")}</label>
                <input
                  id={declineId}
                  value={reason}
                  onChange={event => setReason(event.target.value)}
                  maxLength={400}
                  dir="auto"
                  aria-invalid={reasonProblem ? true : undefined}
                  aria-describedby={reasonProblem ? `${declineId}-problem` : undefined}
                  className={`${fieldClass} mt-1.5`}
                />
              </div>
              <button type="submit" disabled={pending} className={`${smallButtonClass.danger} h-11`}>
                {t(row.actions.includes("dispute") ? "admin.returnsDispute" : seller ? "admin.returnsProposeDecline" : "admin.returnsDecline")}
              </button>
              {reasonProblem ? <ProblemLine id={`${declineId}-problem`} className="basis-full">{t(reasonProblem)}</ProblemLine> : null}
            </form>
          ) : null}
        </div>
      ) : null}

      <ConfirmDialog
        open={sendingRefund}
        title={t("admin.returnsSendRefundTitle", { amount: money(row.refundAmount ?? "0", "KWD") })}
        body={t("admin.returnsSendRefundBody")}
        confirmLabel={t("admin.returnsSendRefund")}
        icon={<Undo2 className="size-5" aria-hidden />}
        pending={paid.isPending}
        onConfirm={() => paid.mutate({ requestId: row.id }, { onSettled: () => setSendingRefund(false) })}
        onClose={() => setSendingRefund(false)}
      />

      {/* Receiving is the refund or the exchange, so it asks first. */}
      <ConfirmDialog
        open={receiving}
        title={t(row.kind === "exchange" ? "admin.returnsConfirmExchange" : "admin.returnsConfirmRefund", { amount: money(refunds ? addMoney(refunds.cash, refunds.stored) : row.lineTotal, "KWD") })}
        body={`${splitNote ? `${splitNote} ` : ""}${t("admin.returnsConfirmBody")} ${t(restock ? "admin.returnsWillRestock" : "admin.returnsWillNotRestock")}`}
        confirmLabel={t(row.kind === "exchange" ? "admin.returnsReceiveExchange" : "admin.returnsReceiveRefund")}
        pending={receive.isPending}
        onClose={() => setReceiving(false)}
        onConfirm={() => receive.mutate({ requestId: row.id, restock })}
      />
    </li>
  );
}
