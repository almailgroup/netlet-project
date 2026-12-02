/**
 * The packing slip (`PackingSlip.tsx`): what is on it and what never is.
 */
import { describe, expect, it } from "vitest";
import { readFileSync } from "node:fs";
import { slipLines } from "./PackingSlip";

const source = readFileSync(new URL("./PackingSlip.tsx", import.meta.url), "utf8");
/* The code without its comments, which say "price" to explain why there is none. */
const code = source.replace(/\/\*[\s\S]*?\*\//g, "").replace(/^\s*\/\/.*$/gm, "");

describe("the packing slip", () => {
  it("lists what is packed or still to pack, never a cancelled or returned item", () => {
    const lines = ["pending", "preparing", "shipped", "delivered", "cancelled", "returned"].map((fulfilment, id) => ({ id, fulfilment }));
    expect(slipLines(lines).map(line => line.fulfilment)).toEqual(["pending", "preparing", "shipped", "delivered"]);
  });

  /* A slip goes in the box, and the box may be a present. */
  it("names no price", () => {
    expect(code).not.toMatch(/useMoney|unitPrice|lineTotal|formatMoney|\bprice\b/);
  });

  it("prints alone, beside the app rather than inside it", () => {
    expect(source).toMatch(/createPortal\(/);
    expect(source).toMatch(/className="packing-slip /);
    const css = readFileSync(new URL("../../index.css", import.meta.url), "utf8");
    expect(css).toMatch(/body\.printing-slip > :not\(\.packing-slip\)/);
  });
});
