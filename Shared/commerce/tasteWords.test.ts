/**
 * "Picked for you" says what it learned from in the page's language.
 *
 * Its line read "بناءً على اهتمامك بـ أكمي للمنزل، home & kitchen، baby، back
 * to school" on the Arabic page: the profile keeps a department and a tag as
 * a lower-case key, and the rail drew the key. A department or an occasion
 * is said by its own name now; a seller's own tag stays as they typed it.
 * Found by reading every Arabic page for English words.
 */
import { describe, expect, it } from "vitest";
import { shownReason, shownTerm } from "./tasteWords.js";

describe("a taste term on the rail", () => {
  it("names a department by its own name, whatever its case", () => {
    expect(shownTerm("home & kitchen")).toEqual({ key: "category.homeKitchen" });
    expect(shownTerm("Electronics")).toEqual({ key: "category.electronics" });
  });

  it("names an occasion a tag means", () => {
    expect(shownTerm("back to school")).toEqual({ key: "occasion.backToSchool" });
    expect(shownTerm("العودة إلى المدارس")).toEqual({ key: "occasion.backToSchool" });
  });

  it("keeps a word two occasions share, and a seller's own tag, as typed", () => {
    expect(shownTerm("eid")).toEqual({ text: "eid" });
    expect(shownTerm("handmade")).toEqual({ text: "handmade" });
    expect(shownTerm("أكمي للمنزل")).toEqual({ text: "أكمي للمنزل" });
  });
});

/* The heading's line was named and each card's own was not: the Arabic page
   read "Tools & Home Improvement" under every product it was picked for. */
describe("why a card was picked", () => {
  it("names a department or an occasion by its own name", () => {
    expect(shownReason({ key: "taste.becauseType", value: "Tools & Home Improvement" })).toEqual({ key: "category.tools" });
    expect(shownReason({ key: "taste.becauseTag", value: "back to school" })).toEqual({ key: "occasion.backToSchool" });
  });

  it("leaves a store's name and a price alone", () => {
    expect(shownReason({ key: "taste.becauseVendor", value: "Baby" })).toEqual({ text: "Baby" });
    expect(shownReason({ key: "taste.becausePrice" })).toBeNull();
  });
});
