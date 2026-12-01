/**
 * An order that spends points, or gives them back, reads the points again.
 *
 * Placing an order with points takes them off the account, and cancelling it
 * or changing it puts them back; each wrote only the orders afresh. The
 * account's Wallet tile, the Wallet and checkout's points box went on showing
 * the balance from before until a reload — 5,000 points on a tile over an
 * account holding none, found by placing an order with points and opening the
 * account (`.scratch/points-stale.mjs`). And checkout's points box, read again
 * within its half minute, offered points already spent, so the next order's
 * summary took off what the server would not.
 */
import { readFileSync } from "node:fs";
import { resolve } from "node:path";
import { describe, expect, it } from "vitest";

const read = (file: string) => readFileSync(resolve(__dirname, file), "utf8");

/** The text of a handler, from its name to the end of the options it is in. */
function handler(source: string, from: string, name: string): string {
  const start = source.indexOf(from);
  expect(start, `${from} is not here`).toBeGreaterThan(-1);
  const options = source.slice(start, source.indexOf("\n  });", start));
  const at = options.indexOf(name);
  expect(at, `${from} has no ${name}`).toBeGreaterThan(-1);
  return options.slice(at);
}

/** A function's body, from its line to the next line that closes at its depth. */
function body(source: string, from: string, closing = "\n  };"): string {
  const start = source.indexOf(from);
  expect(start, `${from} is not here`).toBeGreaterThan(-1);
  return source.slice(start, source.indexOf(closing, start));
}

describe("the points after an order", () => {
  it("are read again when an order is placed", () => {
    const placed = handler(read("../../pages/Checkout.tsx"), "trpc.orders.place.useMutation", "onSuccess");
    expect(placed).toContain("utils.rewards.mine.invalidate()");
  });

  it("are read again after a cancel or a change from the opened order", () => {
    expect(body(read("OrderActions.tsx"), "const refresh = () => {")).toContain("utils.rewards.mine.invalidate()");
  });

  it("are read again after a cancel or a change from the help centre", () => {
    expect(body(read("../help/SelfHelp.tsx"), "function useOrderRefresh(", "\n  };\n}")).toContain("utils.rewards.mine.invalidate()");
  });
});
