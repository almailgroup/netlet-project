import { describe, expect, it } from "vitest";
import { holdLapsed, minutesLeft, onlineOrderStage, payBy, refundDue, refundForReturn } from "./onlineOrder.js";
import { shopperCancelState } from "./orderCancel.js";
import { addressChangeState, shopperChangeState } from "./orderChanges.js";
import { countsReturned, stillOwed } from "./collection.js";

const placed = new Date("2026-12-27T10:00:00Z");
const at = (minutes: number) => new Date(placed.getTime() + minutes * 60_000);

describe("the fifteen minutes an order is held while it is paid", () => {
  it("runs from the moment it was placed", () => {
    expect(payBy(placed)).toEqual(at(15));
    expect(holdLapsed(placed, at(14.9))).toBe(false);
    expect(holdLapsed(placed, at(15))).toBe(true);
    expect(minutesLeft(placed, at(0))).toBe(15);
    expect(minutesLeft(placed, at(14.5))).toBe(1);
    expect(minutesLeft(placed, at(40))).toBe(0);
  });

  it("says where the order stands", () => {
    const awaiting = { status: "awaiting_payment", placedAt: placed };
    const quiet = { everyLineCancelled: false, attemptOpen: false, attemptPaid: false };
    expect(onlineOrderStage(awaiting, quiet, at(3))).toBe("waiting");
    expect(onlineOrderStage(awaiting, quiet, at(16))).toBe("dropped");
    /* A payment still open is asked about, whatever the clock says. */
    expect(onlineOrderStage(awaiting, { ...quiet, attemptOpen: true }, at(16))).toBe("checking");
    expect(onlineOrderStage(awaiting, { ...quiet, everyLineCancelled: true }, at(3))).toBe("dropped");
    expect(onlineOrderStage({ status: "paid", placedAt: placed }, quiet, at(3))).toBe("paid");
    /* A cash order somebody tried to pay online instead: paid only if it was. */
    const cash = { status: "pending_payment", placedAt: placed };
    expect(onlineOrderStage(cash, quiet, at(90))).toBe("cash");
    expect(onlineOrderStage(cash, { ...quiet, attemptOpen: true }, at(90))).toBe("checking");
    expect(onlineOrderStage(cash, { ...quiet, attemptPaid: true }, at(90))).toBe("paid");
  });
});

describe("what goes back", () => {
  it("is what was paid, less what went back, less what the order still comes to", () => {
    expect(refundDue({ paid: "39.900", refunded: "0.000", owed: "39.900" })).toBe("0.000");
    expect(refundDue({ paid: "39.900", refunded: "0.000", owed: "14.900" })).toBe("25.000");
    expect(refundDue({ paid: "39.900", refunded: "25.000", owed: "14.900" })).toBe("0.000");
    expect(refundDue({ paid: "39.900", refunded: "0.000", owed: "0.000" })).toBe("39.900");
    expect(refundDue({ paid: "10.000", refunded: "0.000", owed: "12.000" })).toBe("0.000");
  });

  it("never gives a return more than is left of the payment", () => {
    expect(refundForReturn({ asked: "20.000", paid: "39.900", refunded: "0.000" })).toBe("20.000");
    expect(refundForReturn({ asked: "20.000", paid: "39.900", refunded: "30.000" })).toBe("9.900");
    expect(refundForReturn({ asked: "20.000", paid: "39.900", refunded: "39.900" })).toBe("0.000");
  });

  it("counts a returned item as still in the order, or it would go back twice", () => {
    const order = { grandTotal: "30.000", deliveryBreakdown: null };
    const lines = [
      { vendorId: 1, destinationLabel: null, lineTotal: "20.000", fulfilment: "returned" },
      { vendorId: 1, destinationLabel: null, lineTotal: "10.000", fulfilment: "delivered" },
    ];
    expect(stillOwed(order, lines).owed).toBe("10.000");
    expect(stillOwed(order, lines, countsReturned).owed).toBe("30.000");
  });
});

describe("an order paid through a gateway", () => {
  const packing = [{ fulfilment: "preparing" as const }];
  const cash = { status: "paid", paymentMethod: "cod" };
  const online = { status: "paid", paymentMethod: "knet", paidThroughGateway: true };

  it("can be cancelled until a driver has it, where one paid in cash cannot", () => {
    expect(shopperCancelState(online, packing)).toEqual({ cancellable: true });
    expect(shopperCancelState(cash, packing)).toEqual({ cancellable: false, reason: "orders.cancelPaid" });
    expect(shopperCancelState(online, [{ fulfilment: "shipped" }])).toEqual({ cancellable: false, reason: "orders.cancelStarted" });
  });

  it("keeps its items and lets its address move", () => {
    expect(shopperChangeState(online, packing)).toEqual({ changeable: false, reason: "orders.changePaidOnline" });
    expect(addressChangeState(online, packing)).toEqual({ changeable: true });
    expect(addressChangeState(cash, packing)).toEqual({ changeable: false, reason: "orders.changePaid" });
  });
});
