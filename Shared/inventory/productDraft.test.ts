import { describe, expect, it } from "vitest";
import { MAX_PHOTOS, draftProblems, galleryProblems, handleBase, openingSpecs, photoUrlProblem, type ProductDraft } from "./productDraft.js";
import { valueOf } from "../commerce/attributeSchema.js";
import { merchantWarranty } from "../commerce/productDetail.js";

const draft = (patch: Partial<ProductDraft> = {}): ProductDraft => ({
  title: "Walnut tray", titleAr: "صينية جوز", price: "9.750", compareAtPrice: "", sku: "", stock: "", description: "", ...patch,
});

describe("the add-a-product form's rules", () => {
  it("passes a product named in both languages and priced, and nothing else is required", () => {
    expect(draftProblems(draft())).toEqual({});
  });

  it("asks for a name and a price, and says which", () => {
    expect(draftProblems(draft({ title: "  ", price: "" }))).toEqual({ title: "admin.newTitleRequired", price: "admin.newPriceRequired" });
  });

  it("needs the Arabic name, which the Arabic shop shows", () => {
    expect(draftProblems(draft({ titleAr: " " })).titleAr).toBe("admin.newTitleArRequired");
  });

  it("needs a warranty stated for electronics, in the seller's own words", () => {
    expect(draftProblems(draft(), { departmentSlug: "electronics" }).warranty).toBe("admin.newWarrantyRequired");
    expect(draftProblems(draft({ warranty: "No warranty" }), { departmentSlug: "electronics" }).warranty).toBeUndefined();
    expect(draftProblems(draft(), { departmentSlug: "home-and-kitchen" }).warranty).toBeUndefined();
  });

  it("holds the price to the router's shape: three decimals, no sign, more than zero", () => {
    expect(draftProblems(draft({ price: "9.7505" })).price).toBe("admin.newPriceShape");
    expect(draftProblems(draft({ price: "-1" })).price).toBe("admin.newPriceShape");
    expect(draftProblems(draft({ price: "1,5" })).price).toBe("admin.newPriceShape");
    /* Buyable for nothing the moment it is live — which publishing refuses. */
    expect(draftProblems(draft({ price: "0.000" })).price).toBe("admin.newPricePositive");
  });

  it("refuses a was-price that is not a saving, but not a blank one", () => {
    expect(draftProblems(draft({ compareAtPrice: "9.750" })).compareAtPrice).toBe("admin.newWasHigher");
    expect(draftProblems(draft({ compareAtPrice: "5" })).compareAtPrice).toBe("admin.newWasHigher");
    expect(draftProblems(draft({ compareAtPrice: "12.000" })).compareAtPrice).toBeUndefined();
    expect(draftProblems(draft({ compareAtPrice: "" })).compareAtPrice).toBeUndefined();
  });

  it("takes a whole number of items for stock, or nothing", () => {
    expect(draftProblems(draft({ stock: "2.5" })).stock).toBe("admin.newStockShape");
    expect(draftProblems(draft({ stock: "1000001" })).stock).toBe("admin.newStockShape");
    expect(draftProblems(draft({ stock: "12" })).stock).toBeUndefined();
  });

  it("accepts a pasted photo only where the gallery would", () => {
    expect(photoUrlProblem("https://example.test/a.jpg")).toBeNull();
    expect(photoUrlProblem("/media/abcdefghijklmnop.webp")).toBeNull();
    expect(photoUrlProblem("javascript:alert(1)")).toBe("admin.newPhotoUrl");
    expect(photoUrlProblem("ftp://example.test/a.jpg")).toBe("admin.newPhotoUrl");
  });

  /* The editor's photo Save answered a 13th photo, or an address the
     gallery cannot take, with "not in the shape we expected" and no word on
     which row. */
  it("says which of the editor's rows the gallery would refuse, and when there are too many", () => {
    const rows = [
      { url: "https://example.test/a.jpg", kind: "image" as const },
      { url: "ftp://example.test/b.jpg", kind: "image" as const },
      { url: "  ", kind: "image" as const },
      { url: "/media/abcdefghijklmnop.webp", kind: "video" as const, posterUrl: "javascript:alert(1)" },
    ];
    const found = galleryProblems(rows);
    expect(found.url).toEqual([null, "admin.newPhotoUrl", null, null]);
    expect(found.poster).toEqual([null, null, null, "admin.newPhotoUrl"]);
    expect(found.count).toBeNull();
    const many = Array.from({ length: MAX_PHOTOS + 1 }, (_, i) => ({ url: `https://example.test/${i}.jpg`, kind: "image" as const }));
    expect(galleryProblems(many).count).toBe("admin.galleryTooMany");
    /* A blank row is left out by the save, so it does not count. */
    expect(galleryProblems([...many.slice(0, MAX_PHOTOS), { url: "", kind: "image" }]).count).toBeNull();
  });

  it("previews the address the server makes", () => {
    expect(handleBase("Brass Lamp — 40 cm!")).toBe("brass-lamp-40-cm");
    /* An Arabic name has no ASCII to make an address from. */
    expect(handleBase("مصباح نحاسي")).toBe("product");
  });
});

describe("the rows a new product starts with", () => {
  it("writes the department's rows as the editor does, so it opens on them", () => {
    const rows = openingSpecs("electronics", [{ key: "brand", value: " Samsung " }, { key: "storage", value: "256" }], "12 months");
    expect(rows).toEqual([
      { namespace: "spec", key: "brand", label: "Brand", value: "Samsung" },
      { namespace: "spec", key: "storage", label: "Storage", value: "256" },
      { namespace: "spec", key: "warranty", label: "Warranty", value: "12 months" },
    ]);
    expect(valueOf(rows, "warranty")).toBe("12 months");
    expect(merchantWarranty(rows)).toBe("12 months");
  });

  it("drops a key the department does not ask for, a blank, and a second copy", () => {
    expect(openingSpecs("beauty", [{ key: "ram", value: "8" }, { key: "brand", value: " " }, { key: "volume", value: "50" }, { key: "volume", value: "75" }]))
      .toEqual([{ namespace: "spec", key: "volume", label: "Volume", value: "50" }]);
    expect(openingSpecs(null, [{ key: "brand", value: "Acme" }])).toEqual([]);
  });

  it("lets the warranty box win, and keeps it where the schema has no warranty", () => {
    expect(valueOf(openingSpecs("electronics", [{ key: "warranty", value: "6 months" }], "2 years"), "warranty")).toBe("2 years");
    expect(valueOf(openingSpecs("electronics", [{ key: "warranty", value: "6 months" }]), "warranty")).toBe("6 months");
    expect(openingSpecs("style", [], "No warranty")).toEqual([{ namespace: "spec", key: "warranty", label: "Warranty", value: "No warranty" }]);
    expect(openingSpecs(null, [], "  ")).toEqual([]);
  });
});
