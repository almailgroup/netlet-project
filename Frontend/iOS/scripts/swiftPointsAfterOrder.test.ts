import { readFileSync } from "node:fs";
import path from "node:path";
import { describe, expect, it } from "vitest";

/* An act on an order reads the Profile tab again. A cancel or a change gives
   back the points the order had spent, and the Profile tab draws its tiles
   from a copy kept for half a minute (`AccountHome.freshFor`), so the Wallet
   tile went on saying the balance from before — the website's fault too
   (`pointsAfterOrder.test.ts`). Placing an order already marked it stale;
   the order page's acts did not. */
const IOS = path.resolve(import.meta.dirname, "..");

describe("the app's opened order", () => {
  const source = readFileSync(path.join(IOS, "NetLet/Views/Account/OrdersView.swift"), "utf8");

  it("marks the Profile tab stale after anything it does", () => {
    const call = source.indexOf("OrderActionsBar(reference: reference, detail: detail, reload:");
    expect(call).toBeGreaterThan(-1);
    const reload = source.slice(call, source.indexOf(", sheet:", call));
    expect(reload).toContain("reloadAfterAct");
    const start = source.indexOf("private func reloadAfterAct(");
    expect(start).toBeGreaterThan(-1);
    const body = source.slice(start, source.indexOf("\n    }", start));
    expect(body).toContain("app.accountHome.markStale()");
    expect(body).toContain("await model.load()");
  });
});
