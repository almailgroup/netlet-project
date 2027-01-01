import { describe, expect, it } from "vitest";
import { departmentsFound } from "./searchDepartments";

const row = (department: string | null, ...tags: string[]) => ({ department, tags });

describe("which departments a search found things in", () => {
  it("names the fullest first, and the shop's own order between equals", () => {
    const rows = [row("Beauty"), row("Electronics"), row("Electronics"), row("Style"), row("Beauty"), row("Electronics")];
    expect(departmentsFound(rows)).toEqual([{ slug: "electronics", count: 3 }, { slug: "beauty", count: 2 }, { slug: "style", count: 1 }]);
  });

  it("offers at most three", () => {
    expect(departmentsFound([row("Beauty"), row("Electronics"), row("Style"), row("Baby")])).toHaveLength(3);
  });

  /* Pressing it would open the same products. */
  it("offers none when one department holds every match", () => {
    expect(departmentsFound([row("Electronics"), row("Electronics")])).toEqual([]);
    expect(departmentsFound([])).toEqual([]);
    /* Something outside it makes it a real narrowing. */
    expect(departmentsFound([row("Electronics"), row(null)])).toEqual([{ slug: "electronics", count: 1 }]);
  });

  it("counts a product tagged for a department, as that department's page does", () => {
    expect(departmentsFound([row("Electronics", "Style"), row("Electronics")])).toEqual([{ slug: "electronics", count: 2 }, { slug: "style", count: 1 }]);
  });

  it("never names Grocery, which the shop does not show", () => {
    expect(departmentsFound([row("Grocery"), row("Electronics")])).toEqual([{ slug: "electronics", count: 1 }]);
  });
});
