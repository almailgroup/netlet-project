/**
 * The gift finder's field is wide enough for what it asks.
 *
 * Its label was `flex-1` beside the Find button in a wrapping row: a basis of
 * nothing never wraps, so on a phone the field was squeezed to 155px and its
 * example, "5012 3456 أو نورة", was cut to "…ورة 5012 3456" — the one line
 * saying it takes a name too. A basis lets the button drop under the field
 * when the row is short. Found on Saved's Wishlists tab at 390 in Arabic.
 */
import { readFileSync } from "node:fs";
import { describe, expect, it } from "vitest";

const source = readFileSync(new URL("./GiftList.tsx", import.meta.url), "utf8");
const finder = source.slice(source.indexOf("export function GiftFinder("));

describe("the gift finder's field", () => {
  it("wraps the button under it rather than being squeezed", () => {
    expect(finder).toMatch(/<label className="min-w-0 flex-1 basis-56" htmlFor=\{fieldId\}>/);
  });
});
