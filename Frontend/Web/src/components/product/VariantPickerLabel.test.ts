/**
 * An option's name and the value chosen are two isolated parts.
 *
 * A merchant's "Colour" and "Black" on the Arabic page formed one
 * left-to-right run, and the margin meant to part them fell on the run's outer
 * edge: the legend read "ColourBlack". Each is a `<bdi>` now, the name with
 * its colon. Found on a product page at 390 in Arabic.
 */
import { readFileSync } from "node:fs";
import { describe, expect, it } from "vitest";

describe("an option's legend", () => {
  it("isolates the name and the value", () => {
    const source = readFileSync(new URL("./VariantPicker.tsx", import.meta.url), "utf8");
    expect(source).toMatch(/<bdi>\{option\.name\}:<\/bdi>/);
    expect(source).toMatch(/<span className="ms-1\.5 font-semibold ink-muted"><bdi>\{current\}<\/bdi><\/span>/);
  });
});
