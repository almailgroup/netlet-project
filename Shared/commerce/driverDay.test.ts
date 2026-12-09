import { describe, expect, it } from "vitest";
import { cashToCollect, collectsCash, deliveredToday, dialLink, mine, type DayParcel } from "./driverDay";

const parcel = (over: Partial<DayParcel>): DayParcel => ({
  orderId: 1, carriedByMe: true, paymentMethod: "cod", paymentCollectedAt: null, orderTotal: "12.500", paidOnline: null, deliveredAt: null, ...over,
});

describe("a driver's day", () => {
  it("keeps the driver's own parcels", () => {
    expect(mine([parcel({ orderId: 1 }), parcel({ orderId: 2, carriedByMe: false })]).map(one => one.orderId)).toEqual([1]);
  });

  it("collects cash only on cash orders not yet paid, and not paid online", () => {
    expect(collectsCash(parcel({}))).toBe(true);
    expect(collectsCash(parcel({ paidOnline: { method: "knet" } }))).toBe(false);
    expect(collectsCash(parcel({ paymentCollectedAt: new Date() }))).toBe(false);
    expect(collectsCash(parcel({ paymentMethod: "card" }))).toBe(false);
    expect(collectsCash(parcel({ orderTotal: "0.000" }))).toBe(false);
  });

  /* One order's figure once, however many of its parcels the driver carries. */
  it("adds each order's cash once", () => {
    const total = cashToCollect([
      parcel({ orderId: 1, orderTotal: "12.500" }),
      parcel({ orderId: 1, orderTotal: "12.500" }),
      parcel({ orderId: 2, orderTotal: "3.250" }),
      parcel({ orderId: 3, orderTotal: "9.000", paidOnline: { method: "card" } }),
    ]);
    expect(total).toEqual({ amount: "15.750", orders: 2 });
    expect(cashToCollect([])).toEqual({ amount: "0.000", orders: 0 });
  });

  it("counts what was delivered on today's Kuwaiti day, newest first", () => {
    const now = new Date("2026-12-09T20:30:00Z"); // 23:30 in Kuwait
    const list = deliveredToday([
      parcel({ orderId: 1, deliveredAt: "2026-12-09T06:00:00Z" }),
      parcel({ orderId: 2, deliveredAt: "2026-12-08T20:00:00Z" }), // 23:00 the day before in Kuwait
      parcel({ orderId: 3, deliveredAt: "2026-12-09T18:00:00Z" }),
      parcel({ orderId: 4, deliveredAt: null }),
    ], now);
    expect(list.map(one => one.orderId)).toEqual([3, 1]);
  });

  it("dials a Kuwaiti number however it was written, and nothing else", () => {
    expect(dialLink("5000 1234")).toBe("tel:+96550001234");
    expect(dialLink("+965 5000 1234")).toBe("tel:+96550001234");
    expect(dialLink("٥٠٠٠١٢٣٤")).toBe("tel:+96550001234");
    expect(dialLink("0096550001234")).toBe("tel:+96550001234");
    expect(dialLink("12")).toBeNull();
    expect(dialLink(null)).toBeNull();
  });
});
