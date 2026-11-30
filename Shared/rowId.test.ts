import { describe, expect, it } from "vitest";
import { MAX_ROW_ID, rowIdFromAddress } from "./rowId";

describe("the row an address names", () => {
  it("is the id as written", () => {
    expect(rowIdFromAddress("12")).toBe(12);
    expect(rowIdFromAddress(" 7 ")).toBe(7);
    expect(rowIdFromAddress(String(MAX_ROW_ID))).toBe(MAX_ROW_ID);
  });

  it("is none for anything a serial column could not have issued", () => {
    // One past the largest id: positive, a whole number, and no row's.
    expect(rowIdFromAddress(String(MAX_ROW_ID + 1))).toBeNull();
    expect(rowIdFromAddress("9".repeat(40))).toBeNull();
    for (const text of ["", " ", "0", "-1", "abc", "1.5", "1e3", "012", "12abc", "0x10", "١٢", "new"]) {
      expect(rowIdFromAddress(text), text).toBeNull();
    }
    expect(rowIdFromAddress(null)).toBeNull();
    expect(rowIdFromAddress(undefined)).toBeNull();
  });
});
