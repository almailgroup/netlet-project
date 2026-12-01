/**
 * Asking for a return, or withdrawing one, reads the Returns list again.
 *
 * The list (`orders.myReturns`, under My orders' "Returns and refunds") keeps
 * its copy for half a minute, and the acts that change it read only the order
 * afresh. Asked for from the opened order and then looked for in the list, a
 * request was in the database and the list said "No returns yet"
 * (`.scratch/returns-stale.mjs`); withdrawn, it stayed listed as waiting.
 */
import { readFileSync } from "node:fs";
import { resolve } from "node:path";
import { describe, expect, it } from "vitest";

const read = (file: string) => readFileSync(resolve(__dirname, file), "utf8");

/** The `onSuccess` of a mutation's options. */
function onSuccess(source: string, mutation: string): string {
  const start = source.indexOf(mutation);
  expect(start, `${mutation} is not sent here`).toBeGreaterThan(-1);
  const options = source.slice(start, source.indexOf("onError", start));
  const at = options.indexOf("onSuccess");
  expect(at, `${mutation} has no onSuccess`).toBeGreaterThan(-1);
  return options.slice(at);
}

describe("the Returns list after a return is asked for or withdrawn", () => {
  it("is read again after a line's own request", () => {
    expect(onSuccess(read("LineReturn.tsx"), "trpc.orders.requestReturn.useMutation")).toContain("utils.orders.myReturns.invalidate()");
  });

  it("is read again after a request is withdrawn", () => {
    expect(onSuccess(read("LineReturn.tsx"), "trpc.orders.cancelReturn.useMutation")).toContain("utils.orders.myReturns.invalidate()");
  });

  it("is read again after anything the opened order does, the refund across several included", () => {
    const source = read("OrderActions.tsx");
    const start = source.indexOf("const refresh = () => {");
    expect(start).toBeGreaterThan(-1);
    expect(source.slice(start, source.indexOf("\n  };", start))).toContain("utils.orders.myReturns.invalidate()");
  });
});
