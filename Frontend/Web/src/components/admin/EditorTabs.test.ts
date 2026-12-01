import { readFileSync, readdirSync } from "node:fs";
import { describe, expect, it } from "vitest";
import { EDITOR_TABS, tabOf } from "./EditorTabs";

const editor = readFileSync(new URL("../../pages/admin/ProductEditor.tsx", import.meta.url), "utf8");
/* The cards the editor draws come from several files; their ids are what a tab holds. */
const adminFiles = readdirSync(new URL(".", import.meta.url)).filter(name => name.endsWith(".tsx"));
const sources = [editor, ...adminFiles.map(name => readFileSync(new URL(`./${name}`, import.meta.url), "utf8"))].join("\n");

describe("the product editor's tabs", () => {
  /* On the owner's word ("put these options at the top not the side"): the
     sections are tabs across the top, not a list of anchors down the side. */
  it("draws the tabs across the top, and no list of anchors down the side", () => {
    expect(editor).toContain("<EditorTabBar");
    expect(editor).not.toContain('aria-label={t("admin.onThisPage")}');
  });

  it("gives every section a tab, and every tab a panel", () => {
    for (const tab of EDITOR_TABS) {
      expect(editor).toContain(`<EditorTabPanel id="${tab.id}"`);
      for (const section of tab.sections) expect(sources).toMatch(new RegExp(`id="${section}"|id=\\{"${section}"\\}`));
    }
    const all = EDITOR_TABS.flatMap(tab => tab.sections);
    expect(new Set(all).size).toBe(all.length);
  });

  it("opens the tab a fragment names, by the tab or by a section in it", () => {
    expect(tabOf("#pricing")).toBe("pricing");
    expect(tabOf("#catalogues")).toBe("media");
    expect(tabOf("commission")).toBe("money");
    expect(tabOf("#delete")).toBe("manage");
    expect(tabOf("")).toBeNull();
    expect(tabOf("#nothing")).toBeNull();
  });
});
