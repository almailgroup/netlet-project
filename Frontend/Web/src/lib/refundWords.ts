/**
 * What a refunded return says: the money, and what went back to the gift card
 * and points by itself — each only when there is some (`returnRefund.ts` on
 * the server decides the two). A return that gave neither says nothing was
 * owed rather than nothing at all.
 */
import { toFils } from "@shared/money";

export function refundSaid(row: { refundAmount: string | null; storedBack?: string | null }): { cash: string | null; stored: string | null } {
  const stored = toFils(row.storedBack ?? "0") > 0n ? row.storedBack! : null;
  const cash = toFils(row.refundAmount ?? "0") > 0n || !stored ? row.refundAmount ?? "0" : null;
  return { cash, stored };
}
