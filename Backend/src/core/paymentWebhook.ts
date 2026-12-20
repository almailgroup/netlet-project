/**
 * The signature check a payment gateway's notice must pass before NetLet
 * reads a word of it — gateway-neutral, so the gateway NetLet connects
 * (Tahseel, on the owner's word) names only its header and its secret.
 *
 * A gateway tells NetLet a payment changed by calling an address on the
 * internet, which anybody can call, so the notice proves itself: an
 * HMAC-SHA256 of the body exactly as it arrived, keyed by a secret only the
 * gateway and NetLet hold, compared in constant time. Most gateways also sign
 * a timestamp, which is held to five minutes, so a notice recorded once
 * cannot be sent again next week. Even a notice that passes is only a reason
 * to ask: the order is marked paid on what NetLet's server reads back from
 * the gateway (`Shared/commerce/paymentSettlement.ts`), never on the notice.
 *
 * **The body is the raw bytes.** A body parsed and written again is not the
 * text that was signed — a space or a key's order is enough to fail — so the
 * route that receives a notice keeps its raw body for this.
 */
import { createHmac, timingSafeEqual } from "node:crypto";

export const WEBHOOK_TOLERANCE_SECONDS = 5 * 60;

export type WebhookSignature = {
  secret: string;
  /** The body exactly as it arrived. */
  rawBody: string;
  /** The gateway's signature, hex or base64, with or without a `sha256=` prefix. */
  signature: string | null | undefined;
  /** When the gateway signs a timestamp too: seconds, signed as `<timestamp>.<body>`. */
  timestamp?: string | null;
  nowSeconds?: number;
};

/** Whether the notice was signed with the secret (and recently, where a timestamp is signed). */
export function gatewaySignatureValid(input: WebhookSignature): boolean {
  const { secret, rawBody, signature, timestamp } = input;
  if (!secret || !signature) return false;
  let signed = rawBody;
  if (timestamp !== undefined) {
    if (!timestamp || !/^\d{1,12}$/.test(timestamp)) return false;
    const now = input.nowSeconds ?? Math.floor(Date.now() / 1000);
    if (Math.abs(now - Number(timestamp)) > WEBHOOK_TOLERANCE_SECONDS) return false;
    signed = `${timestamp}.${rawBody}`;
  }
  const expected = createHmac("sha256", secret).update(signed, "utf8").digest();
  const given = decodeSignature(signature.trim().replace(/^sha256=/i, ""));
  if (!given || given.length !== expected.length) return false;
  return timingSafeEqual(given, expected);
}

/* A signature in hex (64 characters) or base64, else nothing. */
function decodeSignature(text: string): Buffer | null {
  if (/^[0-9a-f]{64}$/i.test(text)) return Buffer.from(text, "hex");
  if (/^[A-Za-z0-9+/_-]{43}=?$/.test(text)) {
    const bytes = Buffer.from(text.replace(/-/g, "+").replace(/_/g, "/"), "base64");
    return bytes.length === 32 ? bytes : null;
  }
  return null;
}
