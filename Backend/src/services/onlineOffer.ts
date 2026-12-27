/**
 * Whether an order can be paid online now, and how: the connected gateway's
 * ways, or NetLet's own test page while its switch is on. Its own file so the
 * bag and the order page can ask without reaching for the order writer.
 */
import type { OnlineMethod } from "../../../Shared/commerce/onlinePayment.js";
import { connectedGateway, gatewayForNow } from "../core/paymentGateways.js";
import { getDb } from "./db.js";
import { featureOn } from "./features.js";
import { foundationReady } from "./paymentStatus.js";

export type OnlineOffer = { methods: OnlineMethod[]; test: boolean };

/** Null when nothing can be: no gateway and no test page, or 0099 not pasted. */
export async function onlineOffer(): Promise<OnlineOffer | null> {
  const gateway = gatewayForNow(connectedGateway() === null && await featureOn("testPayments"));
  if (!gateway) return null;
  const db = await getDb();
  if (!db || !(await foundationReady(db))) return null;
  return { methods: [...gateway.methods], test: gateway.test };
}

/**
 * Whether KNET, a card or Apple Pay takes real money today. The test page is
 * not that: a store is told "coming soon", and a shopper on a product page
 * too, until a payment company is connected.
 */
export async function onlinePaymentsLive(): Promise<boolean> {
  return connectedGateway() !== null && await onlineOffer() !== null;
}
