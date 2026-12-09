import { describe, expect, it } from "vitest";
import { ar } from "./everyMessage.js";
import { PLURAL_FORMS } from "./plurals.js";

/**
 * A range of Latin numbers inside an Arabic sentence is drawn left to right, as the size chart's
 * own cells are (`<bdi dir="ltr">` on the web, isolated in the app). Left to the sentence's
 * direction, the dash between two numbers takes the sentence's right-to-left order, so the
 * size guide's chart read "92–97" and the verdict under it "97–92" in one panel. Each range is
 * wrapped in a left-to-right isolate (U+2066 … U+2069) in the dictionary itself, which reaches
 * the website, the iPhone and Android at once.
 */
const RANGE = /(\{\w+\}|[0-9]+)(\s?–\s?)(\{\w+\}|[0-9]+)/g;

function bareRanges(text: string): string[] {
  const bare: string[] = [];
  for (const match of text.matchAll(RANGE)) {
    const start = match.index ?? 0;
    const end = start + match[0].length;
    if (text[start - 1] !== "⁦" || text[end] !== "⁩") bare.push(match[0]);
  }
  return bare;
}

describe("a range of Latin numbers in an Arabic sentence", () => {
  const sentences: Array<[string, string]> = Object.entries(ar);
  for (const [key, forms] of Object.entries(PLURAL_FORMS)) {
    for (const [band, text] of Object.entries((forms as { ar?: Record<string, string> }).ar ?? {})) {
      sentences.push([`${key} (${band})`, text]);
    }
  }

  it("reads the size guide's ranges, so it is reading the dictionary", () => {
    const ranged = sentences.filter(([, text]) => text.match(RANGE));
    expect(ranged.map(([key]) => key)).toEqual(expect.arrayContaining(["sizeGuide.verdictWithin", "admin.showingRange"]));
  });

  it("is drawn left to right, inside an isolate", () => {
    const bare = sentences.flatMap(([key, text]) => bareRanges(text).map(range => `${key}: ${range}`));
    expect(bare).toEqual([]);
  });

  it("knows a bare range from an isolated one", () => {
    expect(bareRanges("ضمن {low}–{high}")).toEqual(["{low}–{high}"]);
    expect(bareRanges("ضمن ⁦{low}–{high}⁩")).toEqual([]);
    expect(bareRanges("يُشحن خلال ٢–٤ أيام")).toEqual([]);
  });
});
