/**
 * The gateways NetLet can take a payment through, behind one shape.
 *
 * **Tahseel is the one NetLet is connecting, on the owner's word**, and its
 * place is `tahseel()` below. Everything round it — starting a payment,
 * settling it, giving money back, the fifteen-minute hold — is written against
 * this shape and is finished; connecting Tahseel is answering these four
 * questions from its own documents:
 *
 * 1. `start`: ask it for a payment page for this order at this figure, and
 *    answer its id for the payment and the address to send the shopper to. The
 *    card or KNET details are typed there, on Tahseel's page, never here.
 * 2. `read`: ask it what became of a payment, by its id, with NetLet's own key.
 *    **The only word that settles anything** — never the shopper's browser,
 *    and never a notice on its own.
 * 3. `refund`: give some or all of a payment back. `refundKey` is NetLet's own
 *    and unique; a gateway that takes an idempotency key is given it.
 * 4. `notice`: check a message it sent NetLet (`gatewaySignatureValid`, over
 *    the raw body) and answer which payment it is about. Null when it does not
 *    prove itself.
 *
 * Its keys are read from the environment there and nowhere else, never logged
 * and never answered, and test keys and live keys are different values of the
 * same names, so nothing in the code says which money is real.
 *
 * Until it is connected NetLet's own test page stands in while the
 * `testPayments` switch is on: it takes no money and says so.
 */
import type { IncomingHttpHeaders } from "node:http";
import { randomBytes } from "node:crypto";
import { ONLINE_METHODS, type OnlineMethod, type PaymentProvider } from "../../../Shared/commerce/onlinePayment.js";
import type { GatewayConfirmation } from "../../../Shared/commerce/paymentSettlement.js";

export type GatewayStart = {
  /** NetLet's own number for this payment. */
  paymentId: number;
  orderReference: string;
  /** Dinars, three decimals, exactly what the order owes. */
  amount: string;
  method: OnlineMethod;
  /** The page's language, for the gateway's own page. */
  locale: "en" | "ar";
  /** Where the shopper comes back to, however it went. */
  returnUrl: string;
  /** Where the gateway tells NetLet's server about it. */
  noticeUrl: string;
};

export type GatewayRefund = {
  providerRef: string;
  refundKey: string;
  amount: string;
};

/** `sent`: the gateway has it and has not finished. A thrown error or no answer is left `sent` too. */
export type GatewayRefundAnswer = { state: "done" | "sent" | "failed"; providerRef?: string | null; problem?: string | null };

export type PaymentGateway = {
  readonly provider: PaymentProvider;
  /** NetLet's test page: no money moves. */
  readonly test: boolean;
  readonly methods: readonly OnlineMethod[];
  start(input: GatewayStart): Promise<{ providerRef: string; url: string } | null>;
  read(providerRef: string): Promise<GatewayConfirmation | null>;
  refund(input: GatewayRefund): Promise<GatewayRefundAnswer>;
  notice?(input: { rawBody: string; headers: IncomingHttpHeaders }): { eventKey: string; providerRef: string } | null;
};

/** NetLet's own page: `finishTestPayment` answers it, so there is nobody to ask. */
const testPage: PaymentGateway = {
  provider: "test",
  test: true,
  methods: ONLINE_METHODS,
  start: async input => ({ providerRef: `test_${randomBytes(12).toString("base64url")}`, url: `/pay/test/${input.paymentId}` }),
  read: async () => null,
  refund: async () => ({ state: "done" }),
};

/**
 * Tahseel. Null until it is connected: NetLet does not have its developer
 * documents or test keys yet, and an address or a field name guessed here
 * would be one nobody could tell from a real one.
 */
function tahseel(): PaymentGateway | null {
  return null;
}

/* A stand-in a test connects; never set by the app itself. */
let standIn: PaymentGateway | null = null;

/** For tests: a gateway to answer as Tahseel would, or null to take it away. */
export function connectGateway(gateway: PaymentGateway | null): void {
  standIn = gateway;
}

/** The gateway real money goes through, or null while none is connected. */
export function connectedGateway(): PaymentGateway | null {
  return standIn ?? tahseel();
}

/** The gateway that took a payment, for reading it back and refunding it later. */
export function gatewayNamed(provider: string): PaymentGateway | null {
  if (provider === "test") return testPage;
  const connected = connectedGateway();
  return connected?.provider === provider ? connected : null;
}

/** Who takes a payment started now: the connected gateway, else the test page while its switch is on. */
export function gatewayForNow(testPagesOn: boolean): PaymentGateway | null {
  return connectedGateway() ?? (testPagesOn ? testPage : null);
}

/** How long a gateway is waited for before the shopper is told it did not answer. */
export const GATEWAY_DEADLINE_MS = 12_000;

/** An answer in time or null, whatever the gateway did: slow, down or refusing. */
export async function within<T>(asked: Promise<T>, what: string, ms = GATEWAY_DEADLINE_MS): Promise<T | null> {
  let timer: NodeJS.Timeout | undefined;
  try {
    return await Promise.race([
      asked,
      new Promise<null>(resolve => { timer = setTimeout(() => resolve(null), ms); }),
    ]);
  } catch (error) {
    /* The kind of failure and never the gateway's own text, which may carry a reference to somebody's card. */
    console.error(`[payments] ${what} failed: ${error instanceof Error ? error.name : "unknown"}`);
    return null;
  } finally {
    if (timer) clearTimeout(timer);
  }
}
