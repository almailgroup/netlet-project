/**
 * An invoice says its amounts in full.
 *
 * The shop writes a whole price clean ("KWD 75"), which is right on a shelf
 * and wrong on an invoice: the document's own footnote says "Amounts in
 * Kuwaiti dinar, to three decimal places", and it is handed to an accountant
 * as often as it is read by the shopper. Every amount on the invoice, a credit
 * note and the page that checks one is the exact figure.
 */
import { readFileSync } from "node:fs";
import { resolve } from "node:path";
import { describe, expect, it } from "vitest";

const read = (file: string) => readFileSync(resolve(__dirname, file), "utf8");

describe("an invoice's amounts", () => {
  for (const file of ["Invoice.tsx", "InvoiceVerify.tsx"]) {
    it(`are written in full on ${file}`, () => {
      const calls = read(file).match(/formatMoney\([^;\n]*/g) ?? [];
      expect(calls.length).toBeGreaterThan(0);
      for (const call of calls) expect(call, call).toContain("exact: true");
    });
  }
});

/**
 * And its names sit on the page's side.
 *
 * A seller's or an item's name is whatever the merchant typed, so it is an
 * isolate; drawn as a block, an isolate takes its own direction, and with it
 * its own side: on the Arabic invoice "Acme Home" stood at the far left edge,
 * away from the "البائع" it belongs under. A block-level isolate here carries
 * `align-parent`, which keeps the name's own direction and the page's side —
 * the rule the second-language lines beside them already follow.
 */
describe("a merchant's name on an invoice", () => {
  it("is aligned with the page, whatever it is written in", () => {
    const blocks = read("Invoice.tsx").match(/<bdi[^>]*className="[^"]*\bblock\b[^"]*"/g) ?? [];
    expect(blocks.length).toBeGreaterThanOrEqual(3);
    for (const block of blocks) expect(block, block).toContain("align-parent");
  });
});
