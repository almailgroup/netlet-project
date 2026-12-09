/**
 * "Couldn't deliver" — what a driver records at a door that did not open
 * (migration 0096, on the owner's word: "record it, tell the shopper").
 *
 * The reasons are big rows a thumb can hit, a real radio group (the arrow keys
 * move between them), and the note is asked for only where NetLet cannot act
 * without one ("Something else"). What is wrong is said under its box with the
 * press and focused (`attemptProblem`, the server's own rule); the button is
 * never greyed out over an empty choice. The parcel stays with the driver,
 * and the page says the shopper is told.
 */
import { useEffect, useId, useRef, useState } from "react";
import { createPortal } from "react-dom";
import { DoorClosed } from "lucide-react";
import { toast } from "sonner";
import { useOverlay } from "@/hooks/useOverlay";
import { usePressGate } from "@/hooks/usePressGate";
import { useTranslation } from "@/hooks/useTranslation";
import { trpc } from "@/lib/trpc";
import { buttonClass, isolate, textareaClass } from "@/components/admin/ui";
import { ATTEMPT_NOTE_MAX, ATTEMPT_REASON_KEY, ATTEMPT_REASONS, attemptProblem, type AttemptReason } from "@shared/commerce/deliveryAttempts";

export function AttemptDialog({ parcel, onClose, onRecorded }: {
  /** The parcel the driver is at the door with, or null while closed. */
  parcel: { orderId: number; key: string; reference: string } | null;
  onClose: () => void;
  onRecorded: () => void;
}) {
  const open = parcel !== null;
  const { t, tError } = useTranslation();
  const titleId = useId();
  const noteId = useId();
  const problemId = useId();
  const firstRef = useRef<HTMLInputElement>(null);
  const noteRef = useRef<HTMLTextAreaElement>(null);
  const [reason, setReason] = useState<AttemptReason | null>(null);
  const [note, setNote] = useState("");
  const [tried, setTried] = useState(false);
  const gate = usePressGate(open);
  const record = trpc.dispatch.attempt.useMutation({
    onSuccess: () => {
      toast.success(t("driver.attemptRecorded"));
      onRecorded();
    },
    onError: error => toast.error(tError(error.message)),
  });

  useOverlay(open, () => { if (!record.isPending) onClose(); });
  useEffect(() => {
    if (!open) return;
    setReason(null);
    setNote("");
    setTried(false);
    window.setTimeout(() => firstRef.current?.focus(), 40);
  }, [open, parcel?.orderId, parcel?.key]);

  if (!parcel) return null;
  const problem = tried ? attemptProblem({ reason, note }) : null;
  const noteProblem = problem === "attempt.noteNeeded" || problem === "attempt.noteLong";

  const submit = () => {
    setTried(true);
    const found = attemptProblem({ reason, note });
    if (found) {
      if (found === "attempt.reasonMissing") firstRef.current?.focus();
      else noteRef.current?.focus();
      return;
    }
    if (!gate()) return;
    record.mutate({ orderId: parcel.orderId, key: parcel.key, reason: reason!, note: note.trim() || null });
  };

  return createPortal(
    <div className="overlay-scrim fixed inset-0 z-[90] flex items-end justify-center bg-[#061b3b]/50 sm:items-center sm:p-4" onClick={() => { if (!record.isPending) onClose(); }}>
      <div
        role="dialog"
        aria-modal="true"
        aria-labelledby={titleId}
        onClick={event => event.stopPropagation()}
        className="overlay-sheet max-h-[92svh] w-full overflow-y-auto rounded-t-3xl bg-white p-5 pb-[calc(1.25rem+env(safe-area-inset-bottom))] text-[#0a285a] shadow-[0_-8px_32px_rgba(6,27,59,0.18)] sm:max-w-md sm:rounded-3xl sm:pb-5"
      >
        <div className="flex items-start gap-3">
          <span aria-hidden className="grid size-10 shrink-0 place-items-center rounded-full bg-[#fff1e3] text-[#8a4b12]"><DoorClosed className="size-5" /></span>
          <div className="min-w-0">
            <h2 id={titleId} className="text-[18px] font-extrabold leading-6">{t("driver.attemptTitle")}</h2>
            <p className="mt-0.5 text-[13px] ink-muted">{t("driver.attemptFor", { reference: isolate(parcel.reference) })}</p>
          </div>
        </div>

        <fieldset className="mt-4" aria-describedby={problem === "attempt.reasonMissing" ? problemId : undefined}>
          <legend className="text-[14px] font-bold">{t("driver.attemptWhy")}</legend>
          <div className="mt-2 grid gap-2">
            {ATTEMPT_REASONS.map((value, index) => (
              <label
                key={value}
                className={`flex min-h-12 cursor-pointer items-center gap-3 rounded-xl border px-3.5 text-[15px] font-semibold ${reason === value ? "border-[#0a285a] bg-[#eef2f9]" : "border-[#dfe5ee] bg-white"}`}
              >
                <input
                  ref={index === 0 ? firstRef : undefined}
                  type="radio"
                  name="attempt-reason"
                  value={value}
                  checked={reason === value}
                  onChange={() => setReason(value)}
                  className="size-5 accent-[#0a285a]"
                />
                {t(ATTEMPT_REASON_KEY[value])}
              </label>
            ))}
          </div>
          {problem === "attempt.reasonMissing" ? <p id={problemId} role="alert" className="mt-2 text-[13px] font-bold text-[#8c2f22]">{t(problem)}</p> : null}
        </fieldset>

        <div className="mt-4">
          <label htmlFor={noteId} className="text-[14px] font-bold">
            {reason === "other" ? t("driver.attemptNoteNeeded") : t("driver.attemptNote")}
          </label>
          <p className="text-[12px] ink-muted">{t("driver.attemptNoteHint")}</p>
          <textarea
            id={noteId}
            ref={noteRef}
            value={note}
            onChange={event => setNote(event.target.value)}
            rows={3}
            dir="auto"
            maxLength={ATTEMPT_NOTE_MAX}
            aria-invalid={noteProblem || undefined}
            aria-describedby={noteProblem ? problemId : undefined}
            className={`${textareaClass} mt-2`}
          />
          {noteProblem ? <p id={problemId} role="alert" className="mt-1.5 text-[13px] font-bold text-[#8c2f22]">{t(problem!)}</p> : null}
        </div>

        <p className="mt-4 rounded-xl bg-[#f1f5fb] px-3.5 py-2.5 text-[13px] leading-5 text-[#3d5376]">{t("driver.attemptKeeps")}</p>

        <div className="mt-4 grid gap-2 sm:grid-cols-2">
          <button type="button" onClick={submit} disabled={record.isPending} className={`${buttonClass.primary} h-12 w-full sm:order-2`}>
            {t("driver.attemptSave")}
          </button>
          <button type="button" onClick={onClose} disabled={record.isPending} className={`${buttonClass.secondary} h-12 w-full sm:order-1`}>
            {t("common.cancel")}
          </button>
        </div>
      </div>
    </div>,
    document.body,
  );
}
