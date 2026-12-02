/*
 * A part of a whole that holds something and rounds to nothing says "<1%".
 * The overview's stock panel read "Running low 2 · 0%" for two variants out of
 * 1,232, as though nothing was running low.
 */
import { createElement } from "react";
import { renderToStaticMarkup } from "react-dom/server";
import { describe, expect, it } from "vitest";
import { SegmentedBar, shareLabel } from "./charts";

describe("a part's share", () => {
  it("is its whole percentage, or under one for a part that holds something", () => {
    expect(shareLabel(37)).toBe("37%");
    expect(shareLabel(0, true)).toBe("<1%");
    expect(shareLabel(0, false)).toBe("0%");
    expect(shareLabel(0)).toBe("0%");
  });

  it("is what the bar's list prints", () => {
    const html = renderToStaticMarkup(createElement(SegmentedBar, {
      label: "Stock",
      segments: [
        { key: "healthy", label: "In stock", value: "1226", percent: 100, color: "#16a34a", some: true },
        { key: "low", label: "Running low", value: "2", percent: 0, color: "#d97706", some: true },
        { key: "preorder", label: "Pre-order only", value: "0", percent: 0, color: "#64748b", some: false },
      ],
    }));
    expect(html).toContain("&lt;1%");
    expect(html).toContain("0%");
  });
});
