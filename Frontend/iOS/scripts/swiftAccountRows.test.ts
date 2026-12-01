import { readFileSync } from "node:fs";
import path from "node:path";
import { describe, expect, it } from "vitest";

/* The Profile tab draws "Price requests" and "Subscribe & Save" only for
   somebody who has one (`AccountHome`'s holdings), from a copy kept for half
   a minute. Asking for a price, withdrawing the ask and starting a standing
   order each read only the product's own panel again, so the row was missing
   for that half minute after the first one — the website's fault too
   (`priceRequestList.test.ts`). Each marks the tab stale now. */
const IOS = path.resolve(import.meta.dirname, "..");
const source = readFileSync(path.join(IOS, "NetLet/Views/Product/ProductPanels.swift"), "utf8");

/** From a call to where its handler ends. */
function after(call: string, end: string): string {
  const start = source.indexOf(call);
  expect(start, `${call} is not here`).toBeGreaterThan(-1);
  return source.slice(start, source.indexOf(end, start));
}

describe("the product's panels and the Profile tab", () => {
  it("mark the tab stale after asking for a price", () => {
    expect(after("API.askForPrice", "\n    }\n}")).toContain("app.accountHome.markStale()");
  });

  it("mark it stale after withdrawing the ask", () => {
    expect(after("API.withdrawPriceRequest", "\n")).toContain("app.accountHome.markStale()");
  });

  it("mark it stale after starting Subscribe & Save", () => {
    expect(after("API.subscribe,", "\n    }\n}")).toContain("app.accountHome.markStale()");
  });
});
