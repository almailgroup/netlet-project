/**
 * Sort and Filter are at the top of a department's and a search's page, on
 * the owner's word ("move the sort and filter option to the top, not here at
 * the bottom"): the navy pill sits in the title's line, over the filter chips
 * and the grid, and nothing floats over the tab bar any more — it covered the
 * grid's foot and folded "Need help?" to its mark.
 */
import { readFileSync } from "node:fs";
import { describe, expect, it } from "vitest";

const source = readFileSync(new URL("./Category.tsx", import.meta.url), "utf8");

describe("a browse page's Sort and Filter", () => {
  it("is in the title's line, above the chips and the grid", () => {
    const heading = source.indexOf("<PageHeading");
    const pill = source.indexOf('data-testid="sort-filter"');
    expect(heading).toBeGreaterThan(-1);
    expect(pill).toBeGreaterThan(heading);
    expect(pill).toBeLessThan(source.indexOf("<StoresSellingRow"));
    expect(pill).toBeLessThan(source.indexOf('aria-label={t("browse.filterBy")}'));
  });

  it("does not float at the foot of the screen", () => {
    expect(source).not.toMatch(/rides-tab-bar/);
    expect(source).not.toMatch(/fixed[^"]*bottom-\[calc/);
    expect(source).not.toMatch(/useAssistantMark/);
  });
});
