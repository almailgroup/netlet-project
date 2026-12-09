/**
 * The catalogue open on a product's page: how wide a page is drawn, and the
 * page drawn left to right on the Arabic page — a canvas's text takes its
 * element's direction, and pdf.js places each letter itself, so an English
 * brochure on the Arabic page came out with its letters spread apart (seen
 * in the walk at 390, "No es o fagawood").
 */
import { describe, expect, it, vi } from "vitest";
import { createElement } from "react";
import { renderToStaticMarkup } from "react-dom/server";

vi.mock("@/hooks/useTranslation", () => ({
  useTranslation: () => ({ t: (key: string) => key, locale: "ar" }),
}));

const { CatalogueViewer, pageWidth } = await import("./CatalogueViewer");

describe("a catalogue page's width", () => {
  it("is the column's on a phone", () => {
    expect(pageWidth(356, Math.SQRT2, 844)).toBe(356);
  });

  it("keeps an A4 page under most of the window's height on a wide screen", () => {
    // 78% of 860 is 670.8, over A4's ratio: 474 wide, 671 tall.
    expect(pageWidth(1000, Math.SQRT2, 860)).toBe(474);
  });

  it("never draws a landscape page wider than a wide screen's limit", () => {
    expect(pageWidth(1200, 595 / 842, 1000)).toBe(820);
  });

  it("never draws one narrower than a phone could read", () => {
    expect(pageWidth(100, Math.SQRT2, 200)).toBe(160);
  });
});

describe("the page picture", () => {
  const html = renderToStaticMarkup(createElement(CatalogueViewer, { card: { id: 1, sizeBytes: 1000 }, name: "Brochure" }));

  it("is drawn left to right on the Arabic page", () => {
    expect(html).toMatch(/<canvas[^>]*\[direction:ltr\]/);
  });

  it("says it is opening, and names no page, before the file has come", () => {
    expect(html).toContain("catalogue.opening");
    expect(html).not.toContain("catalogue.pagePicture");
  });
});
