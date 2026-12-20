/**
 * How long a store's payouts wait after its payout account changes
 * (migration 0098, `payout_account_changes`).
 *
 * A changed IBAN is the one edit that sends a store's money somewhere else,
 * so it is the edit a stolen account makes first. Every owner of the store is
 * told at once, by email whatever their switches, and nothing is paid out
 * for `PAYOUT_HOLD_HOURS` (on the owner's word, 72): long enough for a real
 * owner to notice a mail they did not expect and call NetLet. A run prepared
 * before the change keeps the account it froze.
 */
export const PAYOUT_HOLD_HOURS = 72;
export const PAYOUT_HOLD_MS = PAYOUT_HOLD_HOURS * 60 * 60 * 1000;

/** Until when a change made at this moment holds the store's payouts. */
export function heldUntil(changedAt: Date): Date {
  return new Date(changedAt.getTime() + PAYOUT_HOLD_MS);
}

/** Whether a store whose account last changed then is still held now. */
export function stillHeld(changedAt: Date | null | undefined, now: Date): boolean {
  return Boolean(changedAt && heldUntil(changedAt).getTime() > now.getTime());
}

/** The last four characters of an account, which is all a notice or the history shows of it. */
export function lastFour(iban: string | null | undefined): string | null {
  const plain = (iban ?? "").replace(/\s+/g, "").toUpperCase();
  return plain.length >= 4 ? plain.slice(-4) : null;
}
