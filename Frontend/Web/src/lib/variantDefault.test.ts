/**
 * A lone "Default" names no choice anybody made, so a shopper's page never
 * draws it as a product's option.
 *
 * The bag, the receipt, the invoice, the returns and the subscriptions each
 * left it out; the opened order's item rows drew it under every product with
 * one option — in English on the Arabic page, since it is the variant's stored
 * name. Found walking an order through checkout in Arabic.
 */
import { readFileSync, readdirSync, statSync } from "node:fs";
import path from "node:path";
import { describe, expect, it } from "vitest";

const root = path.resolve(import.meta.dirname, "..");
function files(dir: string): string[] {
  return readdirSync(dir).flatMap(name => {
    const full = path.join(dir, name);
    if (statSync(full).isDirectory()) return name === "admin" ? [] : files(full);
    return full.endsWith(".tsx") && !full.endsWith(".test.tsx") ? [full] : [];
  });
}

describe("a shopper's page and a variant called Default", () => {
  const read = [...files(path.join(root, "components")), ...files(path.join(root, "pages"))];
  const drawn = read.flatMap(file => readFileSync(file, "utf8").split("\n").map((line, index) => ({ file, line, index })))
    .filter(({ line }) => /\.variantTitle (\?|&&)/.test(line) && /<|`/.test(line));

  it("reads every place a variant's name is drawn on a condition", () => {
    expect(drawn.length).toBeGreaterThanOrEqual(5);
  });

  it("never draws it", () => {
    const unguarded = drawn
      .filter(({ line }) => !/isDefaultVariantTitle|!== "Default"/.test(line))
      .map(({ file, index }) => `${path.relative(root, file)}:${index + 1}`);
    expect(unguarded).toEqual([]);
  });
});
