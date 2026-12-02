/**
 * Every act the trail records has words on the audit page.
 *
 * The page falls back to the raw action name when a label is missing, which
 * keeps it from breaking and is also why three of them went unnoticed for so
 * long: "vendor.update" in a list of sentences looks like a typo, not a bug.
 */
import { describe, expect, it } from "vitest";
import { en, ar } from "../../../Shared/i18n/everyMessage.js";
import { AUDIT_ACTIONS } from "./audit.js";
import { AUDIT_AREAS, auditAreaOf, isAuditArea, prefixesOf } from "../../../Shared/inventory/auditAreas.js";

describe("the audit trail's areas", () => {
  it("puts every act the trail records in an area of its own", () => {
    expect(AUDIT_ACTIONS.filter(action => auditAreaOf(action) === null)).toEqual([]);
  });

  it("names every area in both languages", () => {
    const missing = AUDIT_AREAS.filter(area => !(`admin.auditArea.${area}` in en) || !(`admin.auditArea.${area}` in ar));
    expect(missing).toEqual([]);
  });

  it("makes each area of its own prefixes and no other's", () => {
    for (const area of AUDIT_AREAS) {
      for (const prefix of prefixesOf(area)) expect(auditAreaOf(`${prefix}.anything`)).toBe(area);
    }
    expect(isAuditArea("money")).toBe(true);
    expect(isAuditArea("everything")).toBe(false);
  });
});

describe("the audit trail's words", () => {
  it("names every action in both languages", () => {
    const missing = AUDIT_ACTIONS.filter(action => !(`action.${action}` in en) || !(`action.${action}` in ar));
    expect(missing).toEqual([]);
  });
});
