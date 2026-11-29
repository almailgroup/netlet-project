/**
 * A portal table keeps its words whole and scrolls.
 *
 * The portal's `<main>` lets any word break anywhere, so a long typed email
 * cannot push a phone's page sideways. A table inherited that too, and since
 * every column could then shrink to a letter, the commission table squeezed
 * into the phone instead of scrolling in its box: its Save button read one
 * letter a line ("ح ف ظ") and "Gadget Hub" broke as "Gadg / et / Hub".
 * Found on /admin/commission at 390 in Arabic.
 */
import { readFileSync } from "node:fs";
import { describe, expect, it } from "vitest";

describe("a portal table", () => {
  it("does not inherit the page's break-anywhere", () => {
    const css = readFileSync(new URL("../../index.css", import.meta.url), "utf8");
    expect(css).toMatch(/#admin-main table\s*\{[^}]*overflow-wrap:\s*normal/);
  });

  it("is inside the main that breaks anywhere", () => {
    const shell = readFileSync(new URL("./AdminShell.tsx", import.meta.url), "utf8");
    expect(shell).toMatch(/<main id="admin-main"[^>]*\[overflow-wrap:anywhere\]/);
  });
});
