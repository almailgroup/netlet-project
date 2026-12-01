import { describe, expect, it, vi } from "vitest";
import { createElement } from "react";
import { renderToStaticMarkup } from "react-dom/server";
import type { Product } from "@shared/commerce/types";

vi.mock("@/hooks/useTranslation", () => ({
  useTranslation: () => ({ t: (key: string) => key, locale: "en", direction: "ltr", isArabic: false }),
}));
vi.mock("@/components/ui/ConfirmRemoval", () => ({ useAskUnheart: () => async () => true }));

const { ProductGallery, slideIndexAt } = await import("./ProductGallery");

function productWith(photos: number): Product {
  const images = Array.from({ length: photos }, (_, index) => ({ url: `/media/photo-${index}.webp`, altText: `Photo ${index + 1}` }));
  return {
    id: "1", handle: "lamp", title: "Brass lamp", media: [], images,
  } as unknown as Product;
}

function draw(photos: number, selected = 0) {
  return renderToStaticMarkup(createElement(ProductGallery, {
    product: productWith(photos),
    selectedImageIndex: selected,
    onSelectImage: () => {},
    onChangeImage: () => {},
    onZoom: () => {},
    onShare: () => {},
    onToggleSaved: () => {},
    isSaved: false,
    onFindSimilar: () => {},
    findingSimilar: false,
  }));
}

/** The opening tag of the element carrying an attribute, or "". */
function tagWith(html: string, attribute: string): string {
  return html.match(new RegExp(`<[a-z]+[^>]*\\s${attribute}[^>]*>`))?.[0] ?? "";
}

describe("the product page's photo", () => {
  /* On the owner's word, after a shop whose product photos scroll sideways
     under the finger: it was one picture that changed in place when a swipe
     ended. Now every photo is a slide in the browser's own sideways scroll,
     snapping to each, so a swipe follows the finger. */
  it("is a sideways scroll that snaps to each photo, every photo a slide", () => {
    const html = draw(3);
    const track = tagWith(html, "data-gallery-track");
    expect(track).not.toBe("");
    for (const shape of ["snap-x", "snap-mandatory", "overflow-x-auto", "overflow-y-hidden", "overscroll-x-contain"]) {
      expect(track).toContain(shape);
    }
    const slides = html.match(/\sdata-slide="\d+"/g) ?? [];
    expect(slides).toHaveLength(3);
    expect(tagWith(html, 'data-slide="0"')).toContain("snap-start");
  });

  /* On a phone the next photo shows at the edge, which is what says there is
     more to swipe to; and a spacer lets the last photo snap to the start like
     the rest, so the buttons over the photo always sit over the one showing. */
  it("lets the next photo peek in on a phone, and every photo snap to the start", () => {
    const html = draw(3);
    const slide = tagWith(html, 'data-slide="1"');
    expect(slide).toContain("w-[calc(100%-2.75rem)]");
    expect(slide).toContain("sm:w-full");
    expect(html).toContain("data-gallery-spacer");
    const frame = tagWith(html, "data-gallery-frame");
    expect(frame).toContain("w-[calc(100%-2.75rem)]");
    expect(frame).toContain("sm:w-full");
  });

  it("is one photo the whole width when there is one", () => {
    const html = draw(1);
    expect(html.match(/\sdata-slide="\d+"/g) ?? []).toHaveLength(1);
    expect(tagWith(html, 'data-slide="0"')).not.toContain("2.75rem");
    expect(html).not.toContain("data-gallery-spacer");
    expect(html).not.toContain("product.nextImage");
  });

  /* A photo off to the side of a scroller is one lazy loading may never
     think is near, so the slides are drawn as they come near instead: the
     one showing and the next, and more as the shopper goes. */
  it("draws the photo showing and its neighbours, not every photo at once", () => {
    const html = draw(6, 2);
    expect(tagWith(html, 'data-slide="1"')).toContain('data-drawn="true"');
    expect(tagWith(html, 'data-slide="2"')).toContain('data-drawn="true"');
    expect(tagWith(html, 'data-slide="3"')).toContain('data-drawn="true"');
    expect(tagWith(html, 'data-slide="5"')).toContain('data-drawn="false"');
  });

  /* A keyboard reaches it and a screen reader hears what it is. */
  it("is a named region the keyboard can reach", () => {
    const track = tagWith(draw(3), "data-gallery-track");
    expect(track).toContain('role="region"');
    expect(track).toContain('aria-label="product.productImages"');
    expect(track).toContain('tabindex="0"');
  });
});

describe("which photo a scroll position shows", () => {
  it("is the nearest slide, by the slide's width and the gap", () => {
    expect(slideIndexAt(0, 322, 5)).toBe(0);
    expect(slideIndexAt(150, 322, 5)).toBe(0);
    expect(slideIndexAt(170, 322, 5)).toBe(1);
    expect(slideIndexAt(644, 322, 5)).toBe(2);
  });

  /* An Arabic page scrolls the other way, and its position reads below zero. */
  it("reads an Arabic page's position the same way", () => {
    expect(slideIndexAt(-644, 322, 5)).toBe(2);
  });

  it("never names a slide that is not there", () => {
    expect(slideIndexAt(5000, 322, 5)).toBe(4);
    expect(slideIndexAt(300, 0, 5)).toBe(0);
    expect(slideIndexAt(300, 322, 0)).toBe(0);
  });
});
