import { describe, expect, it } from "vitest";
import { refundSaid } from "./refundWords";

describe("what a refunded return says", () => {
  it("names the money, the gift card and points, or both", () => {
    expect(refundSaid({ refundAmount: "8.000", storedBack: "0.000" })).toEqual({ cash: "8.000", stored: null });
    expect(refundSaid({ refundAmount: "0.000", storedBack: "8.000" })).toEqual({ cash: null, stored: "8.000" });
    expect(refundSaid({ refundAmount: "3.000", storedBack: "5.000" })).toEqual({ cash: "3.000", stored: "5.000" });
  });

  it("reads a return from before the split as all money", () => {
    expect(refundSaid({ refundAmount: "10.000" })).toEqual({ cash: "10.000", stored: null });
    expect(refundSaid({ refundAmount: "0.000", storedBack: null })).toEqual({ cash: "0.000", stored: null });
  });
});
