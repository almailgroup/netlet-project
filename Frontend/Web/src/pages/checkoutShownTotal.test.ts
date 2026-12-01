import { readFileSync } from "node:fs";
import { fileURLToPath } from "node:url";
import { describe, expect, it } from "vitest";

/**
 * The total checkout sends back with an order (`expectTotal`) is the server's
 * own last figure for the bag, word for word. The total drawn on the page is
 * not that when lines are left out of checkout: it is worked out again from
 * the lines (`withChoice`), which agrees with the server's and is still a
 * second sum — and a second sum that ever disagreed would refuse every order.
 */
describe("the total checkout holds an order to", () => {
  const read = (path: string) => readFileSync(fileURLToPath(new URL(path, import.meta.url)), "utf8");

  it("is the server's last answer, not the bag drawn", () => {
    const checkout = read("./Checkout.tsx");
    expect(checkout).toContain("expectTotal: quotedTotal ?? undefined");
    expect(checkout).not.toMatch(/expectTotal:\s*cart\./);
    const context = read("../contexts/CartContext.tsx");
    expect(context).toContain("const quotedTotal = serverCart?.total.amount ?? null;");
  });
});
