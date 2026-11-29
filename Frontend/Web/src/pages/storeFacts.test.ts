/**
 * A store's facts never end a line on a separator.
 *
 * Its rating, products, governorate and "On NetLet since" were one row joined
 * by "·" that wraps, and on a phone the date went to a second line leaving
 * "16 products ·" on the first. On a phone they stand one under another with
 * no separators now; from `sm` up the row and its dots are as they were.
 */
import { readFileSync } from "node:fs";
import { describe, expect, it } from "vitest";

describe("a store's facts", () => {
  const source = readFileSync(new URL("./Store.tsx", import.meta.url), "utf8");
  const start = source.indexOf('<p className="mt-1.5 flex flex-wrap items-center');
  const row = source.slice(start, source.indexOf("</p>", start));

  it("stack on a phone", () => {
    expect(row).toMatch(/max-sm:flex-col/);
  });

  it("draw no separator on a phone", () => {
    const dots = row.match(/<span aria-hidden[^>]*>·<\/span>/g) ?? [];
    expect(dots.length).toBe(3);
    for (const dot of dots) expect(dot).toContain("max-sm:hidden");
  });
});
