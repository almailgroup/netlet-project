/**
 * Asking for a price, or withdrawing the ask, reads the account's list again.
 *
 * The account's home draws its "Price requests" row only for somebody who has
 * one (`offers.list`, kept a minute), and the requests page reads the same
 * list. The panel read only its own answer again, so a first request was not
 * on the account for up to a minute, and a withdrawn one stayed listed.
 */
import { readFileSync } from "node:fs";
import { resolve } from "node:path";
import { describe, expect, it } from "vitest";

describe("a price request", () => {
  it("is read back onto the account's list after asking and withdrawing", () => {
    const source = readFileSync(resolve(__dirname, "PriceOfferPanel.tsx"), "utf8");
    const start = source.indexOf("const refresh = () => {");
    expect(start).toBeGreaterThan(-1);
    const refresh = source.slice(start, source.indexOf("\n  };", start));
    expect(refresh).toContain("utils.offers.list.invalidate()");
    /* Both acts go through it. */
    expect(source.slice(source.indexOf("trpc.offers.request.useMutation"), source.indexOf("onError", source.indexOf("trpc.offers.request.useMutation")))).toContain("refresh()");
    expect(source.slice(source.indexOf("trpc.offers.withdraw.useMutation"), source.indexOf("onError", source.indexOf("trpc.offers.withdraw.useMutation")))).toContain("refresh");
  });
});
