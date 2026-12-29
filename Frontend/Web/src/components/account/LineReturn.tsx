/**
 * Returning or exchanging one line, from the shopper's order (3.2.8).
 *
 * It replaces an email address. The window was always computed; what could be
 * done inside it was "reply to your confirmation", which a shopper had to find,
 * write and then wait on. Now the request is a row, and most requests are
 * decided the moment they are made (3.5.2): the reply says "approved" while the
 * shopper is still looking at the order.
 *
 * Nothing here decides. Whether the line is returnable comes from the server's
 * clock, the automatic decision comes back in the reply, and a refusal names
 * its reason — "perishable groceries can't be returned for a change of mind" is
 * an answer, and a missing button is not.
 */
import { useId, useState } from "react";
import { toast } from "sonner";
import { formatMoney } from "@/lib/format";
import { trpc } from "@/lib/trpc";
import { sendOnce } from "@/lib/pressGate";
import { useTranslation } from "@/hooks/useTranslation";
import { usePressGate } from "@/hooks/usePressGate";
import { useDateFormat } from "@/hooks/useDateFormat";
import { isMessageKey, type MessageKey } from "@shared/i18n/dictionary";
import { blocksNewReturn, MAX_RETURN_NOTE, RETURN_REASONS, type ReturnKind, type ReturnReason } from "@shared/commerce/returnRequests";
import type { AppRouter } from "../../../../../Backend/src/routes";
import type { inferRouterOutputs } from "@trpc/server";
import { refundSaid } from "@/lib/refundWords";
import { Select } from "@/components/ui/Select";

export type Detail = NonNullable<inferRouterOutputs<AppRouter>["orders"]["get"]>;
type Line = Detail["lines"][number];
type Request = Detail["returns"][number];

export const REASON_LABEL: Record<ReturnReason, MessageKey> = {
  damaged: "returns.reasonDamaged",
  defective: "returns.reasonDefective",
  wrongItem: "returns.reasonWrongItem",
  notAsDescribed: "returns.reasonNotAsDescribed",
  tooSmall: "returns.reasonTooSmall",
  tooLarge: "returns.reasonTooLarge",
  changedMind: "returns.reasonChangedMind",
  other: "returns.reasonOther",
};

export const STATUS_LABEL: Record<string, MessageKey> = {
  requested: "returns.statusRequested",
  review: "returns.statusReview",
  approved: "returns.statusApproved",
  declined: "returns.statusDeclined",
  collected: "returns.statusCollected",
  refunded: "returns.statusRefunded",
  exchanged: "returns.statusExchanged",
  cancelled: "returns.statusCancelled",
};

/**
 * Whether a line may be sent back now: the window is open, nothing is in
 * motion on it, and it has not already been refunded or swapped — the rule
 * the server holds too. The order's "Request a refund" asks the same.
 */
export function mayRequestReturn(line: Pick<Line, "id" | "returnState">, requests: Request[]): boolean {
  return line.returnState.returnable && !requests.some(request => request.orderItemId === line.id && blocksNewReturn(request.status));
}

/**
 * Where one line's latest request stands, under the line: its kind and state,
 * what happens next, and Withdraw while it can be. Withdrawn ones say nothing.
 * The request itself is started from the line's ⋯ (`LineReturnForm`).
 */
export function LineReturnStatus({ reference, currency, line, requests }: { reference: string; currency: string; line: Line; requests: Request[] }) {
  const { t, tError, locale } = useTranslation();
  const formatDate = useDateFormat();
  const utils = trpc.useUtils();
  const latest = requests.find(request => request.orderItemId === line.id) ?? null;
  const cancel = trpc.orders.cancelReturn.useMutation({
    onSuccess: () => {
      toast.success(t("returns.toastCancelled"));
      void utils.orders.get.invalidate({ reference });
      void utils.orders.myReturns.invalidate();
    },
    onError: error => toast.error(tError(error.message)),
  });
  const money = (amount: string) => formatMoney(amount, { currencyCode: currency, locale });
  if (!latest || latest.status === "cancelled") return null;
  const refund = refundSaid(latest);
  return (
    <div className="mt-2 rounded-xl border border-[#e6e9ef] bg-[#fbfcfe] px-3 py-2">
      <p className="text-[12px] font-extrabold text-[#0a285a]">
        {t(latest.kind === "exchange" ? "returns.kindExchange" : "returns.kindRefund")} · {t(STATUS_LABEL[latest.status] ?? "returns.statusRequested")}
        {latest.decidedBy === "auto" && latest.status !== "requested" ? <span className="font-semibold ink-muted"> · {t("returns.decidedAutomatically")}</span> : null}
      </p>
      <p className="mt-0.5 text-[12px] leading-5 ink-muted">
        {latest.status === "approved" ? t("returns.nextApproved") : null}
        {latest.status === "requested" ? t("returns.nextRequested") : null}
        {latest.status === "review" ? t("returns.nextReview") : null}
        {latest.status === "collected" ? t("returns.nextCollected") : null}
        {latest.status === "refunded" && refund.cash ? t(latest.refundPaidAt ? "returns.refundPaid" : "returns.refundDue", { amount: money(refund.cash) }) : null}
        {latest.status === "refunded" && refund.stored ? <> {t("returns.storedBack", { amount: money(refund.stored) })}</> : null}
        {latest.status === "exchanged" && latest.replacementReference ? <>{t("returns.replacementSent")} <bdi dir="ltr">{latest.replacementReference}</bdi></> : null}
        {latest.declineReason ? <span dir="auto"> {isMessageKey(latest.declineReason) ? t(latest.declineReason) : latest.declineReason}</span> : null}
        {" "}<span>{formatDate(latest.createdAt)}</span>
      </p>
      {latest.status === "requested" || latest.status === "approved" ? (
        <button
          type="button"
          disabled={cancel.isPending}
          onClick={() => sendOnce(cancel, { requestId: latest.id })}
          className="pressable mt-1 inline-flex min-h-11 items-center text-[12px] font-extrabold text-[#8c2f22] underline disabled:opacity-60 pointer-fine:min-h-0"
        >
          {t("returns.withdraw")}
        </button>
      ) : null}
    </div>
  );
}

/** Return or exchange one line: refund or a swap, why, and a note. */
export function LineReturnForm({ reference, line, onDone, onCancel }: { reference: string; line: Line; onDone: () => void; onCancel: () => void }) {
  const { t, tError } = useTranslation();
  const utils = trpc.useUtils();
  const [kind, setKind] = useState<ReturnKind>("refund");
  const [reason, setReason] = useState<ReturnReason>("damaged");
  const [note, setNote] = useState("");
  /* "Another reason" needs the words, the server's rule, said under the box. */
  const [noteMissing, setNoteMissing] = useState(false);
  const noteId = useId();
  /* One request per press: a double-click's "already in progress" was said
     beside the first's "Approved". */
  const gate = usePressGate();
  const ask = trpc.orders.requestReturn.useMutation({
    onSuccess: reply => {
      toast.success(t(reply.status === "approved" ? "returns.toastApproved" : reply.status === "declined" ? "returns.toastDeclined" : "returns.toastRequested"));
      void utils.orders.get.invalidate({ reference });
      void utils.orders.list.invalidate();
      void utils.orders.myReturns.invalidate();
      onDone();
    },
    onError: error => toast.error(tError(error.message)),
  });

  return (
    <form
      className="mt-3 rounded-2xl border border-[#d5dfeb] bg-white p-4"
      aria-label={t("returns.start")}
      noValidate
      onSubmit={event => {
        event.preventDefault();
        if (reason === "other" && !note.trim()) {
          setNoteMissing(true);
          document.getElementById(noteId)?.focus();
          return;
        }
        if (!gate(ask.isPending)) return;
        ask.mutate({ reference, orderItemId: line.id, kind, reason, note: note.trim() || null });
      }}
    >
      <h4 className="text-[14px] font-extrabold text-[#0a285a]">{t("returns.start")}</h4>
      <fieldset className="mt-3">
        <legend className="text-[12px] font-extrabold ink-muted">{t("returns.whatInstead")}</legend>
        <div className="mt-1 flex flex-wrap gap-x-4">
          {(["refund", "exchange"] as const).map(option => (
            <label key={option} className="flex min-h-11 items-center gap-2 text-[14px] text-[#0a285a]">
              <input type="radio" name={`kind-${line.id}`} checked={kind === option} onChange={() => setKind(option)} className="size-4 accent-[#0a285a]" />
              {t(option === "refund" ? "returns.kindRefund" : "returns.kindExchange")}
            </label>
          ))}
        </div>
      </fieldset>
      <label className="mt-2 block">
        <span className="block text-[12px] font-extrabold ink-muted">{t("returns.why")}</span>
        <Select
          value={reason}
          onChange={event => { setReason(event.target.value as ReturnReason); setNoteMissing(false); }}
          className="mt-1 h-11 w-full rounded-xl border border-[#d5dfeb] bg-white px-3 text-[13px] text-[#0a285a]"
        >
          {RETURN_REASONS.map(option => <option key={option} value={option}>{t(REASON_LABEL[option])}</option>)}
        </Select>
      </label>
      <label className="mt-3 block">
        <span className="block text-[12px] font-extrabold ink-muted">{t(reason === "other" ? "returns.noteRequired" : "returns.noteOptional")}</span>
        <textarea
          id={noteId}
          value={note}
          onChange={event => { setNote(event.target.value); setNoteMissing(false); }}
          maxLength={MAX_RETURN_NOTE}
          rows={2}
          dir="auto"
          aria-invalid={noteMissing ? true : undefined}
          aria-describedby={noteMissing ? `${noteId}-problem` : undefined}
          className="glass-field mt-1 w-full rounded-2xl px-3 py-2 text-sm"
        />
      </label>
      {noteMissing ? <p id={`${noteId}-problem`} className="mt-1 text-[12px] font-semibold text-[#8c2f22]">{t("returns.needsReason")}</p> : null}
      <p className="mt-2 text-[12px] leading-5 ink-muted">{t("returns.howItWorks")}</p>
      <div className="mt-3 flex flex-wrap gap-2">
        <button type="submit" disabled={ask.isPending} className="glass-navy type-control pressable min-h-11 rounded-full px-4 py-2 disabled:opacity-60 pointer-fine:min-h-9">
          {t("returns.submit")}
        </button>
        <button type="button" onClick={onCancel} className="glass type-control pressable min-h-11 rounded-full px-4 py-2 pointer-fine:min-h-9">
          {t("claims.cancel")}
        </button>
      </div>
    </form>
  );
}
