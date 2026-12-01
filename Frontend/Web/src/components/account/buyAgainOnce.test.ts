import { readFileSync } from "node:fs";
import { fileURLToPath } from "node:url";
import { describe, expect, it } from "vitest";

/**
 * Buy again from an answer's card puts an order's items back in the bag, and
 * pressed twice before the first press has answered it put them in twice.
 * The press is sent only while none is on its way — by the press gate, since
 * `isPending` arrives a moment after the click and a double-click got through
 * it (`pressGate.test.ts`).
 */
describe("Buy again from the order's help", () => {
  const source = readFileSync(fileURLToPath(new URL("./OrderActions.tsx", import.meta.url)), "utf8");

  it("is sent one press at a time", () => {
    const sends = source.split("\n").filter(line => line.includes("again.mutate("));
    expect(sends.length).toBeGreaterThan(0);
    for (const line of sends) expect(line).toContain("gate(again.isPending)");
  });
});
