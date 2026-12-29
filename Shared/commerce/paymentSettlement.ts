/**
 * What has to be true before an order is marked paid online, and how many
 * tries one account or one address may make — gateway-neutral, so the
 * gateway NetLet connects (Tahseel, on the owner's word) plugs into rules
 * already tested. Pure; `Backend/src/services/onlinePayments.ts` asks it.
 *
 * **An order is paid on what NetLet's server read from the gateway itself,
 * never on what a shopper's browser says.** The browser comes back from the
 * gateway's page with a reference in its address, which anybody can type, so
 * the server asks the gateway about that reference with NetLet's own key and
 * hands the answer here: it must be the same provider and reference the
 * payment was started with, for the same order, in Kuwaiti dinars, for
 * exactly the amount the payment was started at, and paid. Anything else is
 * refused by name and the payment stays unpaid.
 *
 * **Tries are limited because a card form is a way to test stolen cards**
 * (card testing): a script starts payment after payment, each a small charge
 * on a card it wants to know works. Starting a payment is counted per
 * account and per address, and a payment that fails or is backed out counts
 * again, so a run of failures stops further starts for the hour.
 */
import { compareMoney } from "../money.js";

/** Payments one account may start in an hour. */
export const MAX_PAYMENT_STARTS_PER_HOUR = 10;
/** Payments one address may start in an hour, across its accounts. */
export const MAX_PAYMENT_STARTS_PER_ADDRESS = 30;
/** Failed or backed-out payments after which an account may start no more this hour. */
export const MAX_PAYMENT_FAILURES_PER_HOUR = 5;
/**
 * How often an hour an account may have NetLet ask the gateway what became of
 * a payment. A shopper who is waiting asks a handful of times; a loop asking
 * would spend NetLet's own allowance with the gateway.
 */
export const MAX_PAYMENT_CHECKS_PER_HOUR = 60;
export const PAYMENT_TRY_WINDOW_MS = 60 * 60 * 1000;

/** The one currency NetLet charges in. */
export const PAYMENT_CURRENCY = "KWD";

/** What NetLet's server read back from the gateway about one payment. */
export type GatewayConfirmation = {
  provider: string;
  /** The gateway's own id for the payment, the one NetLet started it with. */
  providerRef: string;
  /** NetLet's order reference, as the gateway was told it. */
  orderReference: string;
  amount: string;
  currency: string;
  /** The gateway's word for the payment, reduced to these three. */
  status: "paid" | "failed" | "pending";
};

/** The payment as NetLet started it. */
export type StartedAttempt = {
  provider: string;
  providerRef: string | null;
  orderReference: string;
  amount: string;
  currency: string;
};

export type SettlementProblem =
  | "provider"
  | "reference"
  | "order"
  | "currency"
  | "amount"
  | "notPaid";

/**
 * Null when the gateway's answer settles the payment; otherwise the first
 * thing that does not match, in the order a person would check them.
 */
export function settlementProblem(started: StartedAttempt, read: GatewayConfirmation): SettlementProblem | null {
  if (read.provider !== started.provider) return "provider";
  if (!started.providerRef || read.providerRef !== started.providerRef) return "reference";
  if (read.orderReference !== started.orderReference) return "order";
  if (read.currency.toUpperCase() !== PAYMENT_CURRENCY || started.currency.toUpperCase() !== PAYMENT_CURRENCY) return "currency";
  if (!isAmount(read.amount) || compareMoney(read.amount, started.amount) !== 0) return "amount";
  if (read.status !== "paid") return "notPaid";
  return null;
}

/** Whether another payment may be started, given this hour's counts. */
export function mayStartPayment(counts: { startsByAccount: number; startsByAddress: number; failuresByAccount: number }): boolean {
  return (
    counts.startsByAccount < MAX_PAYMENT_STARTS_PER_HOUR &&
    counts.startsByAddress < MAX_PAYMENT_STARTS_PER_ADDRESS &&
    counts.failuresByAccount < MAX_PAYMENT_FAILURES_PER_HOUR
  );
}

function isAmount(value: string): boolean {
  return /^\d{1,9}(\.\d{1,3})?$/.test(value.trim());
}
