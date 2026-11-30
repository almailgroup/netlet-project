import { describe, expect, it } from "vitest";
import { holdsNumber, latinTyped } from "./typedDigits";

describe("a number box typed on an Arabic keyboard", () => {
  it("reads Arabic-Indic digits and the Arabic decimal mark as Latin", () => {
    expect(latinTyped("١٢٫٥٠٠")).toBe("12.500");
    expect(latinTyped("۴۵")).toBe("45");
    expect(latinTyped("12.5")).toBe("12.5");
  });

  it("folds only in a box that says it holds a number", () => {
    expect(holdsNumber("decimal")).toBe(true);
    expect(holdsNumber("numeric")).toBe(true);
    expect(holdsNumber("tel")).toBe(true);
    expect(holdsNumber("")).toBe(false);
    expect(holdsNumber("text")).toBe(false);
  });
});
