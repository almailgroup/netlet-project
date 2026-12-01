import { describe, expect, it, vi } from "vitest";
import { createElement } from "react";
import { renderToStaticMarkup } from "react-dom/server";
import { readFileSync } from "node:fs";
import { Router } from "wouter";

const read = { counts: { electronics: 24, "home-and-kitchen": 12, beauty: 3 } as Record<string, number> | undefined };
vi.mock("@/lib/trpc", () => ({
  trpc: {
    useUtils: () => ({}),
    commerce: {
      departmentCounts: { useQuery: () => ({ data: read.counts }) },
      subcategoryCounts: { useQuery: () => ({ data: { electronics: { phones: 8 } } }) },
    },
    subcategoryPictures: { list: { useQuery: () => ({ data: {} }) } },
  },
}));
vi.mock("@/hooks/useTranslation", () => ({
  useTranslation: () => ({ t: (key: string) => key, locale: "en", isArabic: false }),
}));

const { default: CategoryMenuPanel, menuStartsOn } = await import("./CategoryMenuPanel");
const { CategoryMenu } = await import("./CategoryMenu");
const { SHOP_DEPARTMENTS } = await import("@shared/commerce/departments");
const { subcategoriesOf } = await import("@shared/commerce/subcategories");

const drawPanel = (current: string | null = null) =>
  renderToStaticMarkup(createElement(Router, { ssrPath: "/" }, createElement(CategoryMenuPanel, { id: "m", current, focusAsk: 0, onChosen: () => {} })));

describe("the header's Categories button", () => {
  /* On the owner's word ("add a category option that lets the user choose
     what category they want"): a button at the start of the department row. */
  it("is a closed disclosure named Categories until it is opened", () => {
    const html = renderToStaticMarkup(createElement(Router, { ssrPath: "/" }, createElement(CategoryMenu, { current: null })));
    expect(html).toMatch(/<button[^>]*aria-expanded="false"/);
    expect(html).toContain("nav.categories");
    expect(html).not.toContain("<a");
  });

  /* On the owner's word ("remove electronics, kitchen and beauty. Instead
     add offers, with a red colour offer badge"): the row is the Categories
     button and a red Offers badge, and no department links. */
  it("leads the row, then a red Offers badge, and no department links", () => {
    const source = readFileSync(new URL("./StoreHeader.tsx", import.meta.url), "utf8");
    const menu = source.indexOf("<CategoryMenu ");
    const offers = source.indexOf('href="/category/all?offer=1"');
    expect(menu).toBeGreaterThan(0);
    expect(offers).toBeGreaterThan(menu);
    expect(source.slice(offers, offers + 400)).toContain("bg-[#d6201f]");
    expect(source).toContain('t("header.offers")');
    expect(source).not.toContain("categoryRail");
    expect(source).not.toContain("<DepartmentIcon");
  });
});

describe("the menu", () => {
  it("lists All departments and then every department of the shop, each a link to its page", () => {
    const html = drawPanel();
    const links = [...html.matchAll(/<a\b[^>]*data-dept="([^"]+)"/g)].map(match => match[1]);
    expect(links).toEqual(["all", ...SHOP_DEPARTMENTS.map(department => department.slug)]);
    expect(html).toContain('href="/category/all"');
    expect(html).toContain('href="/category/electronics"');
  });

  it("is one stop for the keyboard: only the department shown can be tabbed to", () => {
    const html = drawPanel();
    const stops = [...html.matchAll(/<a\b[^>]*data-dept="([^"]+)"[^>]*tabindex="0"|<a\b[^>]*tabindex="0"[^>]*data-dept="([^"]+)"/g)];
    expect(stops).toHaveLength(1);
    expect(html).toContain("categoryMenu.keys");
  });

  it("shows the department's subcategories, each a link to its products, and View all", () => {
    const html = drawPanel("Electronics");
    for (const entry of subcategoriesOf("electronics")) expect(html).toContain(`href="/category/electronics?sub=${entry.slug}"`);
    expect(html).toContain("categories.seeAllIn");
    expect(html).toContain("browse.countMany");
  });

  it("marks the page's own department as the current page", () => {
    const html = drawPanel("Electronics");
    expect(html).toMatch(/<a\b[^>]*data-dept="electronics"[^>]*aria-current="page"|<a\b[^>]*aria-current="page"[^>]*data-dept="electronics"/);
  });
});

describe("where the menu opens", () => {
  it("opens on the department the page is in", () => {
    expect(menuStartsOn("Beauty", { electronics: 4 })).toBe("beauty");
  });

  it("else on the first department with something on sale", () => {
    expect(menuStartsOn("All", { electronics: 0, "home-and-kitchen": 5 })).toBe("home-and-kitchen");
  });

  it("else on the first department, before the counts arrive or when nothing is on sale", () => {
    expect(menuStartsOn(null, undefined)).toBe(SHOP_DEPARTMENTS[0].slug);
    expect(menuStartsOn(null, {})).toBe(SHOP_DEPARTMENTS[0].slug);
  });
});
