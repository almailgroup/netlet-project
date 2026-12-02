import { describe, expect, it } from "vitest";
import { deskStage, deskTotal, isBehind, referenceKey, toPackCount } from "./sellerDesk.js";

describe("a desk row's total", () => {
  it("is what is still the reader's while it is something", () => {
    expect(deskTotal("12.500", "20.000")).toEqual({ amount: "12.500", struck: false });
  });

  it("is what an order was placed at, struck through, once it came to nothing", () => {
    expect(deskTotal("0.000", "17.500")).toEqual({ amount: "17.500", struck: true });
    expect(deskTotal("0", "17.5")).toEqual({ amount: "17.5", struck: true });
  });

  it("says nothing of an order placed at nothing, an exchange's replacement", () => {
    expect(deskTotal("0.000", "0.000")).toEqual({ amount: "0.000", struck: false });
  });
});

describe("the desk's other rules", () => {
  it("reads a stage off the reader's lines", () => {
    expect(deskStage({ status: "pending_payment", paymentMethod: "cod" }, [{ fulfilment: "pending" }])).toBe("toDo");
    expect(deskStage({ status: "pending_payment", paymentMethod: "cod" }, [{ fulfilment: "cancelled" }])).toBe("cancelled");
    expect(deskStage({ status: "pending_payment", paymentMethod: "cod" }, [{ fulfilment: "delivered" }])).toBe("toCollect");
    expect(toPackCount([{ fulfilment: "pending" }, { fulfilment: "preparing" }, { fulfilment: "shipped" }])).toBe(2);
  });

  it("reads a reference however it is typed, and a move only forward", () => {
    expect(referenceKey(" nl 2026-1201 aaaaa ")).toBe("NL20261201AAAAA");
    expect(isBehind("pending", "shipped")).toBe(true);
    expect(isBehind("delivered", "shipped")).toBe(false);
    expect(isBehind("cancelled", "shipped")).toBe(false);
  });
});
