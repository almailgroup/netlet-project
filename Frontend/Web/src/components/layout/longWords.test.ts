import { describe, expect, it, vi } from "vitest";
import { createElement } from "react";
import { renderToStaticMarkup } from "react-dom/server";
import { Router } from "wouter";

vi.mock("@/hooks/useTranslation", () => ({
  useTranslation: () => ({ t: (key: string, values?: Record<string, string>) => `${key} ${values?.term ?? ""}`, locale: "en", isArabic: false }),
  isolate: (text: string) => text,
}));

const { EmptyState, PageHeading } = await import("./Page");
const { PageSearchMissed } = await import("./PageSearch");

/* A link pasted into a search box is one word of a hundred characters or
   more. As the results page's heading, and in "Nothing here matches …", it
   could not break, so a phone's page scrolled sideways by twice its width —
   on a search, a department, Categories, Deals, Refurbished and the account.
   What draws a shopper's own words lets a long word break. */
const LINK = "https://www.example.com/dp/B0CXXXXXXX/ref=sr_1_1_sspa?crid=2ABCDEFGHIJKL&keywords=lamp";
const BREAKS = "[overflow-wrap:anywhere]";

/** The class of the nearest element round `text` that carries any class at all, walking outwards. */
function classesRound(html: string, text: string): string {
  const at = html.indexOf(text);
  expect(at).toBeGreaterThan(-1);
  return [...html.slice(0, at).matchAll(/class="([^"]*)"/g)].map(found => found[1]).join(" | ");
}

describe("a long unbroken word", () => {
  it("breaks in a page's heading and the line under it", () => {
    const html = renderToStaticMarkup(createElement(PageHeading, { title: `Results for “${LINK}”`, note: `Deals matching “${LINK}”: 0` }));
    expect(classesRound(html, "Results for")).toContain(BREAKS);
    // The heading and its note share the one box that breaks them.
    expect(html.indexOf(BREAKS)).toBeLessThan(html.indexOf("<h1"));
  });

  it("breaks in an empty state", () => {
    const html = renderToStaticMarkup(createElement(EmptyState, { icon: null, title: `No results for ${LINK}`, note: LINK }));
    expect(classesRound(html, "No results for")).toContain(BREAKS);
  });

  it("breaks where a page's own search found nothing, and in its way to the whole shop", () => {
    const html = renderToStaticMarkup(createElement(Router, { ssrPath: "/categories" }, createElement(PageSearchMissed, { term: LINK })));
    expect(classesRound(html, "search.pageNoMatch")).toContain(BREAKS);
    // The link is as wide as its card at most, its words free to wrap inside it.
    const link = /<a [^>]*class="([^"]*)"/.exec(html)?.[1] ?? "";
    expect(link).toContain("max-w-full");
    expect(link).not.toContain("rounded-full");
  });
});
