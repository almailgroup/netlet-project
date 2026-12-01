/**
 * "Notify me" says what it did once, however fast it was pressed.
 *
 * A double-click on "Notify me" sent "on" twice (the second read the page
 * before the first's answer), and each answer raised its own toast, so the
 * same sentence was said twice, stacked (`.scratch/notify-double.mjs`). The
 * toasts carry the product's id, so a later one replaces the earlier: twice
 * on is said once, and on then off ends on "off".
 */
import { readFileSync } from "node:fs";
import { resolve } from "node:path";
import { describe, expect, it } from "vitest";

describe("the stock reminder's toasts", () => {
  it("carry one id per product, so a repeat replaces rather than stacks", () => {
    const source = readFileSync(resolve(__dirname, "useStockReminder.ts"), "utf8");
    const start = source.indexOf("trpc.customer.follows.set.useMutation");
    const handler = source.slice(source.indexOf("onSuccess", start), source.indexOf("onError", start));
    const toasts = handler.match(/toast(\.success)?\(/g) ?? [];
    expect(toasts.length).toBe(2);
    expect(handler.match(/\{ id: `remind:\$\{productId\}` \}/g)?.length).toBe(2);
  });
});
