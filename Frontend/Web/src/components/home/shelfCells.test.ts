/**
 * A shelf's cards are as tall as its tallest.
 *
 * A home shelf's row is as tall as its tallest card — one with Notify me or
 * Buy now under its price is 66px taller — and the card's `h-full` sat in a
 * block cell with no height to fill, so every shorter card left a blank band
 * under it (seen at 320 in Arabic between Deals and Trending). The cell is a
 * flex box now, as the grids and the app's rows draw every card the row's
 * height; the ranked shelf's figure keeps its place at the foot.
 */
import { readFileSync } from "node:fs";
import { describe, expect, it } from "vitest";

describe("a home shelf's cell", () => {
  const source = readFileSync(new URL("./ProductShelf.tsx", import.meta.url), "utf8");

  it("is a flex box, so the card stretches to the row", () => {
    expect(source).toMatch(/className=\{`flex shrink-0 snap-start \$\{ranked \?/);
  });

  it("keeps the ranked figure at the foot", () => {
    expect(source).toMatch(/className="rank-figure self-end"/);
  });
});
