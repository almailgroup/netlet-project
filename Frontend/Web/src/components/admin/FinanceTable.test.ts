/**
 * A money table's cells never break a figure.
 *
 * The finance and payouts tables are drawn to scroll sideways on a phone, but
 * their cells wrapped instead: on the Arabic finance page at 390 an amount
 * broke inside its own currency ("9.900 د." over ".ك"), a week's date at its
 * hyphen and an order's reference in two. A cell stays on one line and the box
 * scrolls, as it was built to.
 */
import { describe, expect, it } from "vitest";
import { cell, head } from "./FinanceTable";

describe("a money table's cell", () => {
  it("keeps its figure on one line", () => {
    expect(cell.split(" ")).toContain("whitespace-nowrap");
    expect(head.split(" ")).toContain("whitespace-nowrap");
  });
});
