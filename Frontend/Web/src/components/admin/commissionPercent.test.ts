import { readFileSync } from "node:fs";
import { describe, expect, it } from "vitest";
import { commissionPercentProblem } from "./commissionPercent";

describe("a product's own commission", () => {
  it("takes a percentage from 0 to 100, or nothing", () => {
    for (const ok of ["", "  ", "0", "5", "5.00", "12.5", "100", "99.99"]) expect(commissionPercentProblem(ok)).toBeNull();
  });

  it("refuses what the server would refuse", () => {
    for (const bad of ["100.01", "500", "1000", "12.345", "-5", "5%", "abc", "1,5"]) {
      expect(commissionPercentProblem(bad)).toBe("admin.commissionPercentInvalid");
    }
  });

  /* On the owner's word ("keep only percentage"): the card has one box, and
     a save sends no fixed amount, so an old one goes. */
  it("is a percentage alone in the product editor", () => {
    const source = readFileSync(new URL("../../pages/admin/ProductEditor.tsx", import.meta.url), "utf8");
    const panel = source.slice(source.indexOf("function CommissionPanel("), source.indexOf("function ProposeCommission("));
    expect(panel).not.toContain('t("admin.commissionFixed")');
    expect(panel).toContain("fixed: null");
  });
});
