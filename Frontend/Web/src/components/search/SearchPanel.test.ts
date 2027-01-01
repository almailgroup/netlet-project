/**
 * What the search opens. A name cut at one line, a saving nobody could see and
 * a phone's first screen of departments with the quick links under it are what
 * it replaced; these hold the new panel's shape in both languages.
 */
import { readFileSync } from "node:fs";
import { createElement } from "react";
import { renderToStaticMarkup } from "react-dom/server";
import { Router } from "wouter";
import { describe, expect, it, vi } from "vitest";
import { ar, en } from "@shared/i18n/everyMessage";
import { translate, type Locale, type MessageKey } from "@shared/i18n/dictionary";
import { DEPARTMENTS, SHOP_DEPARTMENTS } from "@shared/commerce/departments";
import type { Money, Product } from "@shared/commerce/types";

let locale: Locale = "en";
vi.mock("@/hooks/useTranslation", () => ({
  useTranslation: () => ({ locale, isArabic: locale === "ar", t: (key: MessageKey, params?: Record<string, string | number>) => translate(locale, key, params) }),
  useMoney: () => (money: Money) => `${money.currencyCode} ${money.amount}`,
}));

const { SearchFound, SearchStart } = await import("./SearchPanel");

const kwd = (amount: string) => ({ amount, currencyCode: "KWD" }) as Money;
const product = (title: string, price: string, was: string | null, sells = true) => ({
  id: title, handle: title, title, productType: "Electronics", images: [],
  priceRange: { min: kwd(price), max: kwd(price) },
  variants: [{ price: kwd(price), compareAtPrice: was ? kwd(was) : null, availableForSale: sells }],
}) as unknown as Product;
const electronics = DEPARTMENTS.find(entry => entry.slug === "electronics")!;

const found = (wide: boolean) => renderToStaticMarkup(createElement(Router, { ssrPath: "/" }, createElement(SearchFound, {
  wide, typed: "watch", highlight: "watch", busy: false, listboxId: "list", optionId: (index: number) => `o${index}`, activeIndex: 1,
  onHighlight: () => {}, onChoose: () => {},
  entries: [
    { kind: "store", key: "s", store: { id: 1, slug: "hub", name: "Gadget Hub", logoUrl: null, matching: 5 } as never },
    { kind: "within", key: "w", department: electronics, count: 4 },
    { kind: "product", key: "a", product: product("Smart watch", "39.900", "49.900") },
    { kind: "product", key: "b", product: product("Old watch", "9.000", null, false) },
  ],
})));

describe("what a search found", () => {
  it.each([true, false])("is one list, the stores first, the words inside a department after them (wide %s)", wide => {
    locale = "en";
    const html = found(wide);
    expect(html.match(/role="listbox"/g)).toHaveLength(1);
    expect(html.match(/role="option"/g)).toHaveLength(4);
    const at = (text: string) => { const index = html.indexOf(text); expect(index, text).toBeGreaterThan(-1); return index; };
    expect(at("Gadget Hub")).toBeLessThan(at("in Electronics"));
    expect(at("in Electronics")).toBeLessThan(at("<span>Smart</span>"));
    expect(html).toContain('id="o1" type="button" role="option" aria-selected="true"');
  });

  it("says what a product costs, what it was and that it is sold out, on two lines of its name", () => {
    locale = "en";
    const html = found(false);
    expect(html).toContain("−20%");
    expect(html).toContain("line-through");
    expect(html).toContain(en["product.soldOut"]);
    expect(html).toMatch(/line-clamp-2[^>]*><span>Smart<\/span><span> <\/span><strong/);
  });

  it("names the department in the page's language", () => {
    locale = "ar";
    expect(found(true)).toContain(translate("ar", "search.inDepartment", { department: ar["category.electronics"] }));
  });
});

describe("before anything is typed", () => {
  const start = (wide: boolean, trending: Product[]) => renderToStaticMarkup(createElement(Router, { ssrPath: "/" }, createElement(SearchStart, {
    wide, recent: ["lamp"], listboxId: "list", optionId: (index: number) => `o${index}`, activeIndex: -1,
    onHighlight: () => {}, onRecent: () => {}, onClearRecent: () => {}, onFollow: () => {},
    shortcuts: [{ key: "stores", href: "/stores", label: "stores.title" as MessageKey, icon: () => null }],
    trending, departments: SHOP_DEPARTMENTS,
  })));

  it("starts with the quick links and draws every department once", () => {
    locale = "en";
    const html = start(false, [product("Lamp", "3.000", null)]);
    expect(html.indexOf('href="/stores"')).toBeLessThan(html.indexOf(en["header.recentSearches"]));
    expect(html.indexOf(en["rail.trending.title"])).toBeLessThan(html.indexOf(en["header.shopByDepartment"]));
    for (const department of SHOP_DEPARTMENTS) expect(html.split(`href="/category/${department.slug}"`), department.slug).toHaveLength(2);
  });

  it("has no Trending heading over nothing", () => {
    locale = "en";
    expect(start(true, [])).not.toContain(en["rail.trending.title"]);
  });
});

/* Both bars held a search field, one of them hidden, and every letter was
   ranked, asked about and drawn twice. */
it("puts one search field on the page", () => {
  const header = readFileSync("Frontend/Web/src/components/layout/StoreHeader.tsx", "utf8");
  expect(header.match(/\{field\}/g)).toBeNull();
  expect(header).toContain("{wide ? null : field}");
  expect(header).toContain("{wide ? field : null}");
});
