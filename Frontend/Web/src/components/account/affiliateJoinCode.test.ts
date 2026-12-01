/**
 * Joining the affiliate programme reads the member's code again.
 *
 * Every Share of a product carries the member's code, and "Share and earn
 * points" is drawn only for a member, both read from `affiliates.code`, which
 * is kept for five minutes. Joining read only the programme's own page again,
 * so for the next five minutes a new member — who has usually joined to share
 * something — shared plain links that earned nothing, and the product page
 * offered no "Share and earn points" (`.scratch/affiliate-join.mjs`).
 */
import { readFileSync } from "node:fs";
import { resolve } from "node:path";
import { describe, expect, it } from "vitest";

describe("joining the affiliate programme", () => {
  it("reads the member's code again, so the next share carries it", () => {
    const source = readFileSync(resolve(__dirname, "AccountAffiliate.tsx"), "utf8");
    const start = source.indexOf("trpc.affiliates.join.useMutation");
    expect(start).toBeGreaterThan(-1);
    const handler = source.slice(source.indexOf("onSuccess", start), source.indexOf("onError", start));
    expect(handler).toContain("utils.affiliates.code.invalidate()");
  });
});
