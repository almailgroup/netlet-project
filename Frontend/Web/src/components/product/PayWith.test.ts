/**
 * A way to pay is never broken across two lines. "Visa / Mastercard" broke at
 * its slash on a phone's store page, leaving "Visa /" at a line's end; the
 * spaces round the slash are non-breaking now.
 */
import { readFileSync } from "node:fs";
import { describe, expect, it } from "vitest";

describe("the pay-with line", () => {
  it("keeps each way on one line", () => {
    const source = readFileSync(new URL("./PayWith.tsx", import.meta.url), "utf8");
    expect(source).toMatch(/\.replace\(\/ \\\/ \/g, "\\u00a0\/\\u00a0"\)/);
  });
});
