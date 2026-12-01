/**
 * A portal choice wraps rather than scrolling sideways.
 *
 * `Segmented` was a scroll inside its track, so at 390 Sponsored products'
 * filter (To do, Open, On the home page, Finished) ended at the track's edge
 * as "Finis…" — 466px of choices in 356 — which reads as broken rather than
 * as more to see. The app's `PortalSegmented` cut the NetLet team page's
 * "Make a new account" the same way. Both wrap onto a second line now.
 */
import { readdirSync, readFileSync } from "node:fs";
import path from "node:path";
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

  it("is the one portal filter: no page draws its own scrolling copy", () => {
    const root = path.resolve(import.meta.dirname, "../../pages/admin");
    const pages = readdirSync(root).filter((name) => name.endsWith(".tsx"));
    expect(pages.length).toBeGreaterThan(30);
    const copies = pages.filter((name) => /role="group"[^>]*overflow-x-auto/.test(readFileSync(path.join(root, name), "utf8")));
    expect(copies).toEqual([]);
  });
});
