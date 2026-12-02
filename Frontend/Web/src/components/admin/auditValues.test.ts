/**
 * The audit trail says what changed in the page's words.
 *
 * It printed the values as the code stored them, so the Arabic trail read
 * "draft → published" in English, an administrator taken back read "admin →
 * user", and a price was as many decimals as somebody typed.
 */
import { describe, expect, it } from "vitest";
import { en, ar } from "@shared/i18n/everyMessage";
import { shownAuditValue } from "./auditValues";
import type { MessageKey } from "@shared/i18n/dictionary";

const words = (table: Record<string, string>) => ({
  t: (key: MessageKey) => table[key] ?? key,
  money: (amount: string) => `KWD ${Number(amount).toFixed(3)}`,
});

describe("a value on the audit trail", () => {
  it("is a product's status by its name, in either language", () => {
    expect(shownAuditValue("status", "published", { action: "product.setStatus", subjectType: "product" }, words(en))).toBe(en["status.published"]);
    expect(shownAuditValue("status", "pending_review", { action: "product.setStatus", subjectType: "product" }, words(ar))).toBe(ar["status.pending_review"]);
  });

  it("is a store's status by the store's own word", () => {
    expect(shownAuditValue("status", "suspended", { action: "vendor.setStatus", subjectType: "vendor" }, words(ar))).toBe(ar["vendorStatus.suspended"]);
    expect(shownAuditValue("status", "approved", { action: "vendor.setStatus", subjectType: "vendor" }, words(en))).toBe(en["vendorStatus.approved"]);
  });

  it("is a catalogue's, a sponsorship's or an occasion's status by its own desk's word", () => {
    /* Found on the walk: a catalogue added read "— → live" on the Arabic trail. */
    expect(shownAuditValue("status", "live", { action: "product.catalogue.add", subjectType: "product" }, words(ar))).toBe(ar["catalogue.statusLive"]);
    expect(shownAuditValue("status", "payment", { action: "sponsor.approve", subjectType: "placement" }, words(en))).toBe(en["sponsor.statePayment"]);
    expect(shownAuditValue("status", "hidden", { action: "occasion.setStatus", subjectType: "occasion" }, words(ar))).toBe(ar["occasions.status.hidden"]);
    expect(shownAuditValue("status", "accepted", { action: "commission.decide", subjectType: "proposal" }, words(en))).toBe(en["commission.statusAccepted"]);
    /* A banner's approval takes the approval words. */
    expect(shownAuditValue("status", "approved", { action: "ads.bannerApprove", subjectType: "placement" }, words(en))).toBe(en["vendorStatus.approved"]);
  });

  it("is a rank by its name, a shopper included", () => {
    expect(shownAuditValue("role", "admin", { action: "user.setAdmin", subjectType: "user" }, words(en))).toBe(en["admin.roleAdmin"]);
    expect(shownAuditValue("role", "user", { action: "user.setAdmin", subjectType: "user" }, words(ar))).toBe(ar["admin.auditRoleShopper"]);
  });

  it("is money in full and a rate with its percent sign", () => {
    const product = { action: "product.priceChange", subjectType: "product" };
    const store = { action: "vendor.setCommission", subjectType: "vendor" };
    expect(shownAuditValue("price", "12.5", product, words(en))).toBe("KWD 12.500");
    expect(shownAuditValue("commissionFixed", "0.250", store, words(en))).toBe("KWD 0.250");
    expect(shownAuditValue("commissionPercent", "12.50", store, words(en))).toBe("12.5%");
  });

  it("says nothing as a dash, and a value with no word of its own as it is", () => {
    const about = { action: "product.setStatus", subjectType: "product" };
    expect(shownAuditValue("status", null, about, words(en))).toBe("—");
    expect(shownAuditValue("price", "", about, words(en))).toBe("—");
    expect(shownAuditValue("status", "mystery", about, words(en))).toBe("mystery");
  });
});
