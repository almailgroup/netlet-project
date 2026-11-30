/**
 * What a press on Confirm order that failed means for the order itself.
 *
 * Two very different things arrive as "an error". A **refusal** is the
 * server's own answer (a 4xx): sold out, a code that stopped, a session that
 * ended. The order was not placed. Anything else is **no answer at all** — the
 * connection dropped, the request passed the client's deadline, the function
 * fell over — and the order may have been placed before the answer was lost:
 * the server commits first and answers second.
 *
 * The page said "That order could not be placed" for both, and after the bag
 * was read again showed a plain empty cart. Over an order that exists, that
 * is an invitation to add everything again and order twice. So an unanswered
 * press says the order could not be confirmed and to check My orders, and a
 * checkout that is empty after a press that failed says the order may have
 * gone through and leads there.
 */
import type { MessageKey } from "@shared/i18n/dictionary";

export type PlaceFailure = "refused" | "unanswered";

export function placeFailure(error: { message: string; data?: { httpStatus?: number } | null }): PlaceFailure {
  const status = error.data?.httpStatus;
  return typeof status === "number" && status >= 400 && status < 500 ? "refused" : "unanswered";
}

/**
 * The sentence under "Your cart is empty" on checkout: after a press that
 * failed, the cart having changed under it when that is what the server said,
 * else that the order may have gone through; null when no press failed.
 */
export function emptiedNoteKey(lastMessage: string | null, failed: boolean): MessageKey | null {
  if (lastMessage === "order.cartChanged") return "order.cartChanged";
  return failed ? "checkout.maybePlaced" : null;
}
