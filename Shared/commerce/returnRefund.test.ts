import { describe, expect, it } from "vitest";
import { returnSplit, type ReturnedMoney } from "./returnRefund.js";

const order = (over: Partial<ReturnedMoney>): ReturnedMoney => ({
  value: "10.000", came: "10.000", returned: "0.000",
  paid: { cash: "10.000", stored: "0.000", delivery: "0.000" },
  given: { cash: "0.000", stored: "0.000" },
  ...over,
});

describe("what a returned item gives back", () => {
  it("is its full price when nothing else paid for it, and never the delivery", () => {
    expect(returnSplit(order({}))).toEqual({ cash: "10.000", stored: "0.000" });
    expect(returnSplit(order({ paid: { cash: "12.000", stored: "0.000", delivery: "2.000" } }))).toEqual({ cash: "10.000", stored: "0.000" });
  });

  it("is what was paid after the order's code, by each item's price", () => {
    /* KWD 10 with a KWD 2 code. */
    expect(returnSplit(order({ paid: { cash: "8.000", stored: "0.000", delivery: "0.000" } }))).toEqual({ cash: "8.000", stored: "0.000" });
    /* 30 and 10 with 4 off: the first item's part of the code is 3. */
    expect(returnSplit(order({ value: "30.000", came: "40.000", paid: { cash: "36.000", stored: "0.000", delivery: "0.000" } }))).toEqual({ cash: "27.000", stored: "0.000" });
  });

  it("goes back to a gift card or points for the part they paid", () => {
    expect(returnSplit(order({ paid: { cash: "4.000", stored: "6.000", delivery: "0.000" } }))).toEqual({ cash: "4.000", stored: "6.000" });
    expect(returnSplit(order({ paid: { cash: "0.000", stored: "10.000", delivery: "0.000" } }))).toEqual({ cash: "0.000", stored: "10.000" });
  });

  it("never comes to more than was paid, whatever earlier returns gave", () => {
    /* An earlier return under the old rule gave the item's full price in money. */
    const second = order({ came: "20.000", returned: "10.000", paid: { cash: "10.000", stored: "10.000", delivery: "0.000" }, given: { cash: "10.000", stored: "0.000" } });
    expect(returnSplit(second)).toEqual({ cash: "0.000", stored: "10.000" });
    expect(returnSplit({ ...second, given: { cash: "15.000", stored: "10.000" } })).toEqual({ cash: "0.000", stored: "0.000" });
  });

  it("adds up to the fil over three returns that do not divide", () => {
    const paid = { cash: "13.337", stored: "5.001", delivery: "1.500" };
    const values = ["3.335", "12.500", "4.165"];
    const given = { cash: 0, stored: 0 };
    let returned = 0;
    for (const value of values) {
      const back = returnSplit({ value, came: "20.000", returned: returned.toFixed(3), paid, given: { cash: given.cash.toFixed(3), stored: given.stored.toFixed(3) } });
      returned += Number(value); given.cash += Number(back.cash); given.stored += Number(back.stored);
      expect(given.cash).toBeLessThanOrEqual(13.337);
      expect(given.stored).toBeLessThanOrEqual(5.001);
    }
    /* Everything but the delivery. */
    expect((given.cash + given.stored).toFixed(3)).toBe("16.838");
  });

  it("is nothing for an item that cost nothing: a replacement, or one the code covered whole", () => {
    expect(returnSplit(order({ value: "0.000", came: "0.000", paid: { cash: "0.000", stored: "0.000", delivery: "0.000" } }))).toEqual({ cash: "0.000", stored: "0.000" });
    expect(returnSplit(order({ paid: { cash: "0.000", stored: "0.000", delivery: "0.000" } }))).toEqual({ cash: "0.000", stored: "0.000" });
  });
});
