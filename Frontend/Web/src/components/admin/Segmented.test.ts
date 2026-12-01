/**
 * A portal choice wraps rather than scrolling sideways.
 *
 * `Segmented` was a scroll inside its track, so at 390 Sponsored products'
 * filter (To do, Open, On the home page, Finished) ended at the track's edge
 * as "Finis…" — 466px of choices in 356 — which reads as broken rather than
 * as more to see. The app's `PortalSegmented` cut the NetLet team page's
 * "Make a new account" the same way. Both wrap onto a second line now.
 */
import { createElement } from "react";
import { renderToStaticMarkup } from "react-dom/server";
import { describe, expect, it } from "vitest";
import { Segmented } from "./ui";

describe("Segmented", () => {
  it("wraps its choices and never scrolls them", () => {
    const html = renderToStaticMarkup(createElement(Segmented<"a" | "b">, {
      label: "Show requests",
      options: [{ value: "a", label: "To do" }, { value: "b", label: "Finished" }],
      value: "a",
      onChange: () => {},
    }));
    const group = /<div role="group"[^>]*class="([^"]*)"/.exec(html)?.[1] ?? "";
    expect(group).toContain("flex-wrap");
    expect(group).not.toContain("overflow-x-auto");
  });
});
