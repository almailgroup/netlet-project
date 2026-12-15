import { describe, expect, it, vi } from "vitest";
import { createElement } from "react";
import { renderToStaticMarkup } from "react-dom/server";
import { Router } from "wouter";

/* What each read answers in this test, by its procedure's path. */
const reads: Record<string, unknown> = {};

vi.mock("@/lib/trpc", () => {
  const mutation = { mutate: () => {}, isPending: false };
  const node = (path: string[]): unknown =>
    new Proxy(() => {}, {
      get(_target, key: string) {
        if (key === "useMutation") return () => mutation;
        if (key === "useQuery") return () => reads[path.join(".")];
        if (key === "useUtils") return () => node([]);
        if (key === "then") return undefined;
        return node([...path, key]);
      },
      apply() { return node(path); },
    });
  return { trpc: node([]) };
});
vi.mock("@/hooks/useTranslation", () => ({
  useTranslation: () => ({ t: (key: string) => key, locale: "en", isArabic: false }),
}));
vi.mock("@/hooks/useFeature", () => ({ useFeature: () => true }));
const lamp = {
  id: "11", handle: "lamp", title: "Brass lamp",
  images: [{ url: "/media/lamp.webp", altText: null }],
  priceRange: { min: { amount: "12.500", currencyCode: "KWD" }, max: { amount: "12.500", currencyCode: "KWD" } },
};
vi.mock("@/hooks/useCatalog", () => ({
  useProductsByIds: () => ({
    query: { isError: false, data: [lamp], isPlaceholderData: false, refetch: () => {} },
    products: [lamp],
    byId: new Map([["11", lamp]]),
    settled: true,
    missing: 0,
    waiting: false,
  }),
}));

const { ListDetail, WishlistManager } = await import("./WishlistManager");

const ok = (data: unknown) => ({ data, isLoading: false, isPending: false, isError: false, error: null, refetch: () => {} });
/* The finder for somebody else's list, under the tiles, asks nothing until Find. */
reads["wishlists.findByPhone"] = ok(undefined);
reads["wishlists.findByName"] = ok(undefined);

function detail(visibility: "private" | "public") {
  reads["wishlists.get"] = ok({
    list: { id: 7, title: "Birthday", visibility, ownerName: null },
    items: [{ id: 1, productId: "11", note: "Size M please", giftFrom: null }],
  });
  reads["customer.saved.list"] = ok([]);
  return renderToStaticMarkup(
    createElement(Router, { ssrPath: "/saved" }, createElement(ListDetail, { listId: 7, onBack: () => {} })),
  );
}

describe("an opened wishlist", () => {
  /* On the owner's word: "For private wishlist remove the shown to visitors
     … and remove the note to whoever buys it". Nobody visits a private list. */
  it("asks a private list for no visitor name and no note for a buyer", () => {
    const html = detail("private");
    expect(html).toContain("Brass lamp");
    expect(html).not.toContain("wish.shownAs");
    expect(html).not.toContain("wish.noteLabel");
    expect(html).not.toContain("Size M please");
  });

  it("keeps both on a public list", () => {
    const html = detail("public");
    expect(html).toContain("wish.shownAs");
    expect(html).toContain("wish.noteLabel");
  });
});

describe("the wishlists' cards", () => {
  /* On the owner's word: "show the images of the products added to the
     wishlist", and the icons made better. */
  it("show the photos of what is on a list, and the presses as pictures with their words", () => {
    reads["wishlists.mine"] = ok([{ id: 7, title: "Birthday", visibility: "public", itemCount: 6, phone: null, updatedAt: "", previewIds: ["11", "12", "13", "14"] }]);
    reads["wishlists.phone"] = ok(null);
    /* No link yet: the page builds it from window, which a static render has none of. */
    reads["wishlists.shareLink"] = ok(undefined);
    const html = renderToStaticMarkup(createElement(Router, { ssrPath: "/saved" }, createElement(WishlistManager)));
    /* The tiles start closed; a closed panel still holds its cards (Unfold
       keeps them in the page, inert). */
    expect(html).toContain("/media/lamp.webp");
    /* Six on the list, four squares: the fourth counts the three not shown. */
    expect(html).toContain("+3");
    for (const key of ["wish.open", "wish.copyLink", "wish.unpublish", "wish.deleteList"]) expect(html).toContain(key);
  });

  it("say an empty list is empty rather than drawing blank squares", () => {
    reads["wishlists.mine"] = ok([{ id: 8, title: "New", visibility: "private", itemCount: 0, phone: null, updatedAt: "", previewIds: [] }]);
    reads["wishlists.phone"] = ok(null);
    reads["wishlists.shareLink"] = ok(undefined);
    const html = renderToStaticMarkup(createElement(Router, { ssrPath: "/saved" }, createElement(WishlistManager)));
    expect(html).toContain("wish.cardEmpty");
  });
});
