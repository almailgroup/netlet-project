/**
 * The products table fits a tablet.
 *
 * At 768 and 1024 its eight columns came to 741px in a box of 702 to 718
 * that clips (`overflow-hidden`, for its rounded corners), so the delete
 * button at each row's end was cut off, and 22 of 24 product names were cut
 * to a word ("Laptop…") while the department column had room to spare.
 * Measured with the portal signed in as NetLet at 768, 1024, 1280 and 1440.
 * The department is its own column only from `xl`, and joins the line under
 * the name below that; and the box scrolls rather than clips.
 */
import { readFileSync } from "node:fs";
import { describe, expect, it } from "vitest";

const source = readFileSync(new URL("./Products.tsx", import.meta.url), "utf8");

describe("the portal's products table", () => {
  it("draws the department as a column only from xl", () => {
    expect(source).toMatch(/<th[^>]*className="[^"]*hidden[^"]*xl:table-cell[^"]*"[^>]*>\{t\("admin\.columnCategory"\)\}/);
    expect(source).toMatch(/<td className="[^"]*hidden[^"]*xl:table-cell[^"]*">\{departmentName\(row\.categoryName\)\}<\/td>/);
  });

  it("says the department under the name below xl", () => {
    expect(source).toMatch(/className="xl:hidden"[^>]*>[^<]*·[^<]*\{departmentName\(row\.categoryName\)\}/);
  });

  it("is in a box that scrolls rather than clips", () => {
    const box = /<div className=\{`(?:relative )?hidden ([^`]*)md:block/.exec(source)?.[1] ?? "";
    expect(box).toContain("overflow-x-auto");
    expect(box).not.toMatch(/(^|\s)overflow-hidden(\s|$)/);
  });

  it("keeps a SKU on one line", () => {
    /* At 1024 in Arabic "LAPTOP-STA-0" broke at a hyphen and read
       "-LAPTOP" over "STA-0". */
    expect(source).toMatch(/<bdi className="whitespace-nowrap">\{row\.variants\[0\]\.sku\}<\/bdi>/);
  });
});
