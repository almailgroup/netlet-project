import { describe, expect, it } from "vitest";
import { chooseLines, chooseOnly, choiceOf, chosenLineIds, isChosen, pruneSkip, skipAfterMerge, skippedLineIds } from "./cartChoice";

/* A bag of four: two plain lines, and a set of two (bundle 9). The Swift app's
   `CartChoiceTests` runs these same cases. */
const bag = [
  { lineId: "1" },
  { lineId: "2", bundleId: null },
  { lineId: "3", bundleId: "9" },
  { lineId: "4", bundleId: "9" },
];

describe("cart choice", () => {
  it("chooses everything until something is left out", () => {
    expect(chosenLineIds(bag, [])).toEqual(["1", "2", "3", "4"]);
    expect(choiceOf(bag, [])).toBe("all");
  });

  it("leaves a line out, and a set whole", () => {
    expect(chosenLineIds(bag, ["2"])).toEqual(["1", "3", "4"]);
    expect([...skippedLineIds(bag, ["3"])].sort()).toEqual(["3", "4"]);
    expect(isChosen(bag, ["3"], "4")).toBe(false);
  });

  it("toggles a line, a set by either member, and puts them back", () => {
    const off = chooseLines(bag, [], ["1"], false);
    expect(off).toEqual(["1"]);
    const setOff = chooseLines(bag, off, ["4"], false);
    expect(setOff).toEqual(["1", "3", "4"]);
    expect(chooseLines(bag, setOff, ["3"], true)).toEqual(["1"]);
    expect(chooseLines(bag, setOff, ["1", "2", "3", "4"], true)).toEqual([]);
  });

  it("says all, none or some for a group and for the bag", () => {
    expect(choiceOf(bag, ["1"], ["1", "2"])).toBe("some");
    expect(choiceOf(bag, ["1", "2"], ["1", "2"])).toBe("none");
    expect(choiceOf(bag, ["1"])).toBe("some");
    expect(choiceOf(bag, ["1", "2", "3"])).toBe("none");
    expect(choiceOf([], [])).toBe("none");
  });

  it("chooses one line alone for Buy now, and a line not yet in the bag by leaving everything out", () => {
    expect(chooseOnly(bag, ["2"])).toEqual(["1", "3", "4"]);
    expect(chooseOnly(bag, [])).toEqual(["1", "2", "3", "4"]);
    // A set member asked for alone brings its set with it.
    expect(chooseOnly(bag, ["3"])).toEqual(["1", "2"]);
  });

  it("forgets ids the bag no longer has, and keeps a set whole", () => {
    expect(pruneSkip(bag, ["1", "77"])).toEqual(["1"]);
    expect(pruneSkip(bag, ["4"])).toEqual(["3", "4"]);
    expect(pruneSkip([], ["1"])).toEqual([]);
  });

  /* Unticking leaves a line in the bag, left out of this checkout — never
     moved to Saved for later, on the owner's word. The rule only ever
     writes the skip list: the lines themselves are the bag's. */
  it("unticks every line with All, leaving each in the bag and none chosen", () => {
    const bag = [{ lineId: "1" }, { lineId: "2" }, { lineId: "3", bundleId: "9" }, { lineId: "4", bundleId: "9" }];
    const skip = chooseLines(bag, [], bag.map(line => line.lineId), false);
    expect(skip).toEqual(["1", "2", "3", "4"]);
    expect(chosenLineIds(bag, skip)).toEqual([]);
    expect(choiceOf(bag, skip)).toBe("none");
    expect(chosenLineIds(bag, chooseLines(bag, skip, ["2"], true))).toEqual(["2"]);
  });
});

/* A guest's bag joining the account's at sign-in. The account had lines 10
   and 11; the guest's 1 was added into 10 and its 2 moved whole. The Swift
   app's `CartChoiceTests` runs these same cases. */
describe("the choice after a guest's bag joins the account's", () => {
  const merged = { lines: [{ from: "1", to: "10" }, { from: "2", to: "2" }], all: ["2", "10", "11"] };

  it("chooses everything when nothing was being checked out", () => {
    expect(skipAfterMerge(merged, [], false)).toEqual([]);
  });

  it("keeps the account's own lines out of a checkout in progress", () => {
    expect(skipAfterMerge(merged, [], true)).toEqual(["11"]);
  });

  it("keeps the guest's choice, a line left out staying out with the account's own", () => {
    /* Buy now chose 1 alone: 2 stays out, and so does the account's 11. */
    expect(skipAfterMerge(merged, ["2"], false)).toEqual(["2", "11"]);
    /* A guest line added into the account's chosen keeps that line chosen. */
    expect(skipAfterMerge(merged, ["2"], true)).toEqual(["2", "11"]);
    expect(skipAfterMerge(merged, ["1"], false)).toEqual(["10", "11"]);
  });

  it("asks nothing of an empty account bag", () => {
    expect(skipAfterMerge({ lines: [{ from: "5", to: "5" }], all: ["5"] }, [], true)).toEqual([]);
  });
});
