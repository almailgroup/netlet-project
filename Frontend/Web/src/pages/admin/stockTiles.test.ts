/**
 * The stock page's four counts at 320. Two to a row, each tile left its
 * figure about fifty pixels beside its icon, so a store's "1226 In stock"
 * broke into "122" over "6". A figure never breaks, and below `sm` the icon
 * stands over it so the figure has the tile's width.
 */
import { readFileSync } from "node:fs";
import path from "node:path";
import { describe, expect, it } from "vitest";

const source = readFileSync(path.join(import.meta.dirname, "Stock.tsx"), "utf8");
const tiles = source.slice(source.indexOf("export function StatusTiles"), source.indexOf("/** The stock page's two boxes"));

describe("the stock page's counts", () => {
  it("never breaks a figure", () => {
    expect(tiles).toMatch(/<bdi dir="ltr" className="[^"]*whitespace-nowrap[^"]*">\{health\[state\]\}/);
  });

  it("stands the icon over the figure on a phone", () => {
    expect(tiles).toMatch(/<li key=\{state\} className=\{`flex flex-col items-start gap-2[^`]*sm:flex-row sm:items-center sm:gap-3/);
  });
});
