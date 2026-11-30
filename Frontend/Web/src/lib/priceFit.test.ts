import { readFileSync } from "node:fs";
import { join } from "node:path";
import { describe, expect, it } from "vitest";
import { priceStep } from "./priceFit";

/* A total of seven figures — or an ordinary one read in riyals — ran past the
   product page's card on a 320px phone and the page scrolled sideways. */
describe("a headline price", () => {
  it("is full size while it fits a phone's line", () => {
    expect(priceStep("KWD 39.900")).toBe(0);
    expect(priceStep("KWD 98,765.432")).toBe(0);
    // A direction mark takes no room: the Arabic dinar's own.
    expect(priceStep("‏39.900 د.ك.‏")).toBe(0);
  });

  it("steps down as it grows, so it still fits", () => {
    expect(priceStep("≈ SAR 14,733.60")).toBe(1);
    expect(priceStep("KWD 9,777,777.768")).toBe(2);
    expect(priceStep("≈ SAR 119,654,321.00")).toBe(3);
  });

  it("is what the product page's total follows, at a fixed line height", () => {
    const block = readFileSync(join(__dirname, "..", "components", "product", "QuantityPrice.tsx"), "utf8");
    expect(block).toContain("priceStep(");
    // Every size is a literal class, or the stylesheet would not carry it.
    for (const size of ["text-[32px]", "text-[28px]", "text-[24px]", "text-[20px]"]) expect(block).toContain(size);
    // The line holds its height whatever the size, so the stepper under it never moves.
    expect(block).toContain("leading-[40px]");
    // And the last net: the total may shrink to its row and break there.
    expect(block).toMatch(/min-w-0 \$\{/);
  });
});
