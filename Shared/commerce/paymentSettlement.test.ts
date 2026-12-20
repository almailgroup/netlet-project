import { describe, expect, it } from "vitest";
import {
  MAX_PAYMENT_FAILURES_PER_HOUR,
  MAX_PAYMENT_STARTS_PER_ADDRESS,
  MAX_PAYMENT_STARTS_PER_HOUR,
  mayStartPayment,
  settlementProblem,
  type GatewayConfirmation,
  type StartedAttempt,
} from "./paymentSettlement.js";

const started: StartedAttempt = { provider: "tahseel", providerRef: "pay_123", orderReference: "NL-20261220-QRTVW", amount: "12.500", currency: "KWD" };
const read: GatewayConfirmation = { provider: "tahseel", providerRef: "pay_123", orderReference: "NL-20261220-QRTVW", amount: "12.500", currency: "KWD", status: "paid" };

describe("what settles a payment", () => {
  it("settles exactly what was started, whatever way the amount is written", () => {
    expect(settlementProblem(started, read)).toBeNull();
    expect(settlementProblem(started, { ...read, amount: "12.5" })).toBeNull();
    expect(settlementProblem(started, { ...read, currency: "kwd" })).toBeNull();
  });

  it("names the first thing that does not match", () => {
    expect(settlementProblem(started, { ...read, provider: "other" })).toBe("provider");
    expect(settlementProblem(started, { ...read, providerRef: "pay_999" })).toBe("reference");
    expect(settlementProblem({ ...started, providerRef: null }, read)).toBe("reference");
    expect(settlementProblem(started, { ...read, orderReference: "NL-20261220-AAAAA" })).toBe("order");
    expect(settlementProblem(started, { ...read, currency: "USD" })).toBe("currency");
    expect(settlementProblem(started, { ...read, amount: "1.250" })).toBe("amount");
    expect(settlementProblem(started, { ...read, amount: "12.501" })).toBe("amount");
    expect(settlementProblem(started, { ...read, amount: "twelve" })).toBe("amount");
    expect(settlementProblem(started, { ...read, status: "pending" })).toBe("notPaid");
    expect(settlementProblem(started, { ...read, status: "failed" })).toBe("notPaid");
  });
});

describe("how many payments may be tried", () => {
  const none = { startsByAccount: 0, startsByAddress: 0, failuresByAccount: 0 };
  it("stops at each ceiling", () => {
    expect(mayStartPayment(none)).toBe(true);
    expect(mayStartPayment({ ...none, startsByAccount: MAX_PAYMENT_STARTS_PER_HOUR - 1 })).toBe(true);
    expect(mayStartPayment({ ...none, startsByAccount: MAX_PAYMENT_STARTS_PER_HOUR })).toBe(false);
    expect(mayStartPayment({ ...none, startsByAddress: MAX_PAYMENT_STARTS_PER_ADDRESS })).toBe(false);
    expect(mayStartPayment({ ...none, failuresByAccount: MAX_PAYMENT_FAILURES_PER_HOUR })).toBe(false);
  });
});
