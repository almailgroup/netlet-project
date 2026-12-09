/**
 * A delivery a driver could not make (migration 0096, on the owner's word:
 * "record it, tell the shopper"). The driver picks why, the parcel stays with
 * them for another try, the shopper is told, and NetLet reads every attempt on
 * the dispatch board.
 *
 * Pure, so the delivery portal says what is wrong under the box before the
 * press and the server refuses the same thing after it.
 *
 * **The note is for NetLet and the driver's company, never the shopper.** The
 * shopper is told the reason in NetLet's words (`ATTEMPT_SHOPPER_KEY`); what a
 * driver typed at a door — "gate locked, guard said come back after 6" — is a
 * working note, and passing it on word for word would put a driver's
 * shorthand in a shopper's inbox.
 */
import type { MessageKey } from "../i18n/dictionary.js";

export const ATTEMPT_REASONS = ["no_answer", "wrong_address", "refused", "later", "no_cash", "other"] as const;
export type AttemptReason = (typeof ATTEMPT_REASONS)[number];

/** The note's ceiling, the column's. */
export const ATTEMPT_NOTE_MAX = 300;

/**
 * How long after one attempt on a parcel a second is the same knock: a double
 * press, or a driver unsure the first one took. The shopper is told once.
 */
export const ATTEMPT_GAP_MS = 10 * 60 * 1000;

export const isAttemptReason = (value: unknown): value is AttemptReason =>
  typeof value === "string" && (ATTEMPT_REASONS as readonly string[]).includes(value);

/** What the driver picks from, in their words. */
export const ATTEMPT_REASON_KEY: Record<AttemptReason, MessageKey> = {
  no_answer: "attempt.reason.no_answer",
  wrong_address: "attempt.reason.wrong_address",
  refused: "attempt.reason.refused",
  later: "attempt.reason.later",
  no_cash: "attempt.reason.no_cash",
  other: "attempt.reason.other",
};

/**
 * What the shopper's notice and order page say happened, as a sentence about
 * their parcel: NetLet's words, never the driver's note.
 */
export const ATTEMPT_SHOPPER_KEY: Record<AttemptReason, MessageKey> = {
  no_answer: "attempt.shopper.no_answer",
  wrong_address: "attempt.shopper.wrong_address",
  refused: "attempt.shopper.refused",
  later: "attempt.shopper.later",
  no_cash: "attempt.shopper.no_cash",
  other: "attempt.shopper.other",
};

/** The note as it is kept: trimmed, its runs of space one space, nothing for blank. */
export function cleanAttemptNote(note: string | null | undefined): string | null {
  const clean = (note ?? "").replace(/\s+/g, " ").trim();
  return clean ? clean : null;
}

/**
 * What is wrong with an attempt as the driver filled it in, or null: a reason
 * picked, a note when the reason is "something else" (NetLet cannot act on
 * "other" alone), and no note past the column.
 */
export function attemptProblem(input: { reason: unknown; note?: string | null }): MessageKey | null {
  if (!isAttemptReason(input.reason)) return "attempt.reasonMissing";
  const note = cleanAttemptNote(input.note);
  if (input.reason === "other" && !note) return "attempt.noteNeeded";
  if (note && [...note].length > ATTEMPT_NOTE_MAX) return "attempt.noteLong";
  return null;
}
