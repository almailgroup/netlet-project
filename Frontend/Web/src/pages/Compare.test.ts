import { createElement } from "react";
import { renderToStaticMarkup } from "react-dom/server";
import { describe, expect, it, vi } from "vitest";
import { Router } from "wouter";
import { translate, type MessageKey, type Values } from "@shared/i18n/dictionary";
import "@shared/i18n/laterMessages";
import type { Product } from "@shared/commerce/types";

vi.mock("@/hooks/useTranslation", () => ({
  useTranslation: () => ({ t: (key: MessageKey, values?: Values) => translate("en", key, values), locale: "en", isArabic: false }),
  useMoney: () => (money: { amount: string; currencyCode: string }) => `${money.currencyCode} ${Number(money.amount)}`,
}));
vi.mock("@/contexts/CartContext", () => ({ useCart: () => ({ addItem: vi.fn() }) }));
vi.mock("@/components/product/StockReminder", () => ({ StockReminder: () => createElement("button", null, "Notify me") }));
vi.mock("@/lib/trpc", () => ({ trpc: {} }));
vi.mock("@/hooks/useMediaQuery", () => ({ useMediaQuery: () => wide }));
let wide = true;

const { CompareTable } = await import("./Compare");

const product = (id: string, price: string, value: string | null, over: Partial<Product> = {}) => ({
  id, handle: `p-${id}`, title: `Phone ${id}`, description: "", descriptionHtml: "", productType: "Electronics", vendor: "Acme", vendorSlug: "acme", vendorBadges: [], tags: [],
  attributes: value === null ? [] : [{ namespace: "spec", key: "ram", label: "RAM", value }], images: [], media: [], options: [],
  variants: [{ id: `v${id}`, title: "Default", sku: null, price: { amount: price, currencyCode: "KWD" }, compareAtPrice: null, availableForSale: true, preorder: null, maxQuantity: 5, measure: { unit: "each", stepAmount: 1 }, selectedOptions: [] }],
  priceRange: { min: { amount: price, currencyCode: "KWD" }, max: { amount: price, currencyCode: "KWD" } },
  ...over,
} as unknown as Product);

const draw = (products: Product[]) => renderToStaticMarkup(createElement(Router, { ssrPath: "/compare" }, createElement(CompareTable, { products, arabic: false, onRemove: () => {} })));

describe("the comparison table", () => {
  it("puts each answer in its product's column, and says when a seller gave none", () => {
    const html = draw([product("1", "30.000", "12"), product("2", "20.000", null)]);
    expect(html).toContain("Memory");
    expect(html).toContain("12 GB");
    expect(html).toContain("Not stated by the seller");
  });

  it("marks the lowest price once, and never when they cost the same", () => {
    expect(draw([product("1", "30.000", "12"), product("2", "20.000", "8")]).match(/Lowest price/g)).toHaveLength(1);
    expect(draw([product("1", "20.000", "12"), product("2", "20.000", "8")])).not.toContain("Lowest price");
  });

  it("offers the switch only while some row is the same for all of them", () => {
    expect(draw([product("1", "1.000", "12"), product("2", "2.000", "12")])).toContain("Only show what differs");
  });

  it("names a row over its cells on a phone, one structure at a time", () => {
    wide = false;
    const html = draw([product("1", "1.000", "12"), product("2", "2.000", "8")]);
    wide = true;
    expect(html).toContain('scope="rowgroup"');
    expect(html).not.toContain('scope="row"');
  });

  it("asks for a size rather than adding one it chose", () => {
    const sized = product("3", "5.000", "12");
    const html = draw([{ ...sized, variants: [...sized.variants, { ...sized.variants[0], id: "v4", title: "L" }] }, product("2", "2.000", "8")]);
    expect(html).toContain("Choose an option");
  });
});
