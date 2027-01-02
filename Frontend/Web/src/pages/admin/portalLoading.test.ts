/**
 * Portal pages hold still while they load (the portal's browser sweep at 1440).
 *
 * The stock page's four counts are drawn before they arrive.
 *
 * They were drawn only once `stockHealth` answered, so the list of low
 * shelves under them was pushed 102px down when it did: a layout shift of
 * 0.38 to 0.45 at 1440 on every visit (the portal's browser sweep).
 */
import { describe, expect, it, vi } from "vitest";
import { createElement } from "react";
import { renderToStaticMarkup } from "react-dom/server";
import { readFileSync } from "node:fs";

vi.mock("@/hooks/useTranslation", () => ({
  useTranslation: () => ({ t: (key: string) => key, locale: "en", isArabic: false }),
}));

const { StatusTiles } = await import("./Stock");

describe("the stock page's counts", () => {
  it("draws the four tiles while the counts are read, with no number yet", () => {
    const html = renderToStaticMarkup(createElement(StatusTiles, { health: undefined }));
    expect(html.match(/<li\b/g)).toHaveLength(4);
    expect(html).toContain("animate-pulse");
  });

  it("draws the numbers once they are in", () => {
    const html = renderToStaticMarkup(createElement(StatusTiles, { health: { out: 3, preorder: 0, low: 2, healthy: 40 } }));
    expect(html.match(/<li\b/g)).toHaveLength(4);
    expect(html).not.toContain("animate-pulse");
    expect(html).toContain(">40<");
  });

  it("is drawn by the page before the counts arrive", () => {
    const source = readFileSync(new URL("./Stock.tsx", import.meta.url), "utf8");
    expect(source).not.toMatch(/health\.data \? <StatusTiles/);
  });
});

describe("the features page's summary", () => {
  /* The "N of M on" line arrived with the switches and pushed the page's
     description down 26px: part of a 0.31 layout shift at 1440. */
  it("keeps its line while the switches are read", () => {
    const source = readFileSync(new URL("./Features.tsx", import.meta.url), "utf8");
    expect(source).toMatch(/list\.isLoading \? <span aria-hidden className="invisible">&nbsp;<\/span>/);
  });
});

describe("the products page's filters", () => {
  /* The store filter arrived with the stores and pushed the status row onto
     a second line: a 0.29 layout shift at 1440. */
  it("draws the store filter while the stores are read", () => {
    const source = readFileSync(new URL("./Products.tsx", import.meta.url), "utf8");
    expect(source).toMatch(/actor\.kind === "admin" && \(stores\.isLoading \|\| \(stores\.data\?\.rows\.length \?\? 0\) > 1\)/);
  });

  it("the features page's outline reaches past the screen", () => {
    const source = readFileSync(new URL("./Features.tsx", import.meta.url), "utf8");
    expect(source).toMatch(/list\.isLoading \? \(\s*(\/\*[\s\S]*?\*\/\s*)?<SkeletonCards count=\{8\}/);
  });
});

describe("people and product views", () => {
  it("keep the people count's line while the list is read", () => {
    const source = readFileSync(new URL("./People.tsx", import.meta.url), "utf8");
    expect(source).toMatch(/people\.isLoading \? <span aria-hidden className="invisible">&nbsp;<\/span>/);
  });

  it("draw the views page's store filter while the stores are read", () => {
    const source = readFileSync(new URL("./Views.tsx", import.meta.url), "utf8");
    expect(source).toMatch(/admin && \(stores\.isLoading \|\| \(stores\.data\?\.rows\.length \?\? 0\) > 1\)/);
  });
});

describe("the people page's form", () => {
  it("is drawn while the stores are read", () => {
    const source = readFileSync(new URL("./People.tsx", import.meta.url), "utf8");
    expect(source).toMatch(/if \(!vendors\.length && !loading\) return null;/);
    expect(source).toMatch(/loading=\{vendors\.isLoading\}/);
  });
});

describe("the sponsored products page", () => {
  it("holds the rate line's room and draws the store's form while the list is read", () => {
    const source = readFileSync(new URL("./Sponsored.tsx", import.meta.url), "utf8");
    expect(source).toMatch(/\) : list\.isLoading \? \(\s*<p aria-hidden="true" className="invisible/);
    expect(source).toMatch(/store && \(data\?\.ready \|\| list\.isLoading\) \? <RequestForm \/>/);
  });
});

describe("the fulfilment page", () => {
  it("waits for its sections' first reads together, so it settles in one step", () => {
    const source = readFileSync(new URL("./Fulfilment.tsx", import.meta.url), "utf8");
    expect(source).toMatch(/function useFirstReads\(operator: boolean\)/);
    expect(source.match(/const \{ (open, )?reading \} = useFirstReads\((true|false)\);/g)?.length).toBe(2);
    expect(source.match(/\{reading \? \(\s*<div className="mt-5"><SkeletonCards/g)?.length).toBe(2);
  });
});

describe("pages whose lower sections waited under a growing list", () => {
  it("stock draws recent movements once the low list has answered", () => {
    const source = readFileSync(new URL("./Stock.tsx", import.meta.url), "utf8");
    expect(source).toMatch(/\{low\.isLoading \? null : \(\s*<section aria-labelledby="movements"/);
  });

  /* Drawn under the board's outline, the delivery ratings were pushed off the
     screen when the parcels came (0.12 at 1440). */
  it("dispatch draws the delivery ratings once the board has answered", () => {
    const source = readFileSync(new URL("./Dispatch.tsx", import.meta.url), "utf8");
    expect(source).toMatch(/\{board\.isLoading \? null : <DeliveryScores \/>\}/);
  });

  it("finance draws the cash-outs once the report has answered", () => {
    const source = readFileSync(new URL("./Finance.tsx", import.meta.url), "utf8");
    expect(source).toMatch(/\{report\.isLoading \|\| online\.isLoading \? null : \(\s*<div className="mt-10 space-y-10">\s*<OnlinePayments [^>]*\/>\s*<CashOuts \/>/);
  });

  it("payouts waits for its sections' first reads together", () => {
    const source = readFileSync(new URL("./Payouts.tsx", import.meta.url), "utf8");
    expect(source).toMatch(/const reading = \[batches, history, prepared, files, due\]\.some\(query => query\.isLoading\);/);
    expect(source).toMatch(/\{reading \? <SkeletonCards count=\{3\}/);
  });
});

describe("the overview's sections under the dashboard", () => {
  /* The store's warnings drew under the dashboard's outline, which is shorter
     than the figures, and were pushed off the screen when the dashboard landed
     after them: a 0.12 layout shift at 1440, one load in four. */
  it("wait for the dashboard before they are drawn", () => {
    const source = readFileSync(new URL("./Overview.tsx", import.meta.url), "utf8");
    expect(source).toMatch(/const dashboardSettled = !launch\.isLoading && \(!mayMoney \|\| Boolean\(board\.data\) \|\| failedToLoad\(board\)\);/);
    // What to do first stands above the figures, so they wait for it too.
    expect(source).toMatch(/\{launch\.isLoading \? <DashboardSkeleton/);
    const gate = source.indexOf("{dashboardSettled ? (");
    expect(gate).toBeGreaterThan(-1);
    for (const section of ["<HealthPanel", "<StoreWarnings", 'id="at-a-glance"']) {
      expect(source.indexOf(section, gate), section).toBeGreaterThan(gate);
      expect(source.lastIndexOf(section), section).toBeGreaterThan(gate);
    }
  });
});
