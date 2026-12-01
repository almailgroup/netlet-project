import { readFileSync } from "node:fs";
import path from "node:path";
import { describe, expect, it } from "vitest";

/* A press that adds to the bag is made one at a time. Buy again on an opened
   order's bar puts the chosen items in one after another, a round trip each,
   with nothing on screen until the last: pressed again in that second or two
   it started a second run and every item went in twice. The website's bar
   held the second press (`buying`); the app's started a task per press. */
const IOS = path.resolve(import.meta.dirname, "..");

describe("the app's Buy again", () => {
  const source = readFileSync(path.join(IOS, "NetLet/Views/Account/OrdersView.swift"), "utf8");

  it("holds a second press while the first is still adding", () => {
    const start = source.indexOf("case .buyAgain:");
    expect(start).toBeGreaterThan(-1);
    const body = source.slice(start, source.indexOf("case .help:", start));
    const guard = body.indexOf("guard !rebuying else { return }");
    expect(guard).toBeGreaterThan(-1);
    expect(guard).toBeLessThan(body.indexOf("Task {"));
    expect(body).toContain("rebuying = false");
  });
});
