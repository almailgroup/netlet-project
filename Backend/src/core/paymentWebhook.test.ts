/**
 * A payment gateway's notice is read only once its signature is the body's
 * own, recent where a timestamp is signed, compared in constant time.
 */
import { createHmac } from "node:crypto";
import { describe, expect, it } from "vitest";
import { gatewaySignatureValid, WEBHOOK_TOLERANCE_SECONDS } from "./paymentWebhook.js";

const secret = "whsec_test_0123456789abcdef";
const body = '{"paymentId":"pay_1","status":"paid","amount":"12.500"}';
const hex = (text: string) => createHmac("sha256", secret).update(text).digest("hex");
const b64 = (text: string) => createHmac("sha256", secret).update(text).digest("base64");

describe("a gateway's signed notice", () => {
  it("passes when the body is signed with the secret, in hex or base64", () => {
    expect(gatewaySignatureValid({ secret, rawBody: body, signature: hex(body) })).toBe(true);
    expect(gatewaySignatureValid({ secret, rawBody: body, signature: `sha256=${hex(body)}` })).toBe(true);
    expect(gatewaySignatureValid({ secret, rawBody: body, signature: b64(body) })).toBe(true);
  });

  it("fails on a body changed by a single character, re-serialised, or with no signature", () => {
    expect(gatewaySignatureValid({ secret, rawBody: body.replace("12.500", "1.250"), signature: hex(body) })).toBe(false);
    expect(gatewaySignatureValid({ secret, rawBody: JSON.stringify(JSON.parse(body), null, 1), signature: hex(body) })).toBe(false);
    expect(gatewaySignatureValid({ secret, rawBody: body, signature: null })).toBe(false);
    expect(gatewaySignatureValid({ secret, rawBody: body, signature: "" })).toBe(false);
    expect(gatewaySignatureValid({ secret, rawBody: body, signature: "not-a-signature" })).toBe(false);
  });

  it("fails with another secret, or with no secret configured", () => {
    const other = createHmac("sha256", "another").update(body).digest("hex");
    expect(gatewaySignatureValid({ secret, rawBody: body, signature: other })).toBe(false);
    expect(gatewaySignatureValid({ secret: "", rawBody: body, signature: hex(body) })).toBe(false);
  });

  it("holds a signed timestamp to five minutes either way", () => {
    const now = 1_800_000_000;
    const at = String(now - 60);
    expect(gatewaySignatureValid({ secret, rawBody: body, timestamp: at, signature: hex(`${at}.${body}`), nowSeconds: now })).toBe(true);
    const old = String(now - WEBHOOK_TOLERANCE_SECONDS - 1);
    expect(gatewaySignatureValid({ secret, rawBody: body, timestamp: old, signature: hex(`${old}.${body}`), nowSeconds: now })).toBe(false);
    const ahead = String(now + WEBHOOK_TOLERANCE_SECONDS + 1);
    expect(gatewaySignatureValid({ secret, rawBody: body, timestamp: ahead, signature: hex(`${ahead}.${body}`), nowSeconds: now })).toBe(false);
    // The body signed without the timestamp is not the same notice.
    expect(gatewaySignatureValid({ secret, rawBody: body, timestamp: at, signature: hex(body), nowSeconds: now })).toBe(false);
    expect(gatewaySignatureValid({ secret, rawBody: body, timestamp: "", signature: hex(`.${body}`), nowSeconds: now })).toBe(false);
  });
});
