import { describe, expect, it, vi } from "vitest";
import { createElement } from "react";
import { renderToStaticMarkup } from "react-dom/server";
import { Router } from "wouter";
import type { Slide } from "@/lib/brandAssets";

vi.mock("@/hooks/useMediaQuery", () => ({ useMediaQuery: () => false }));
vi.mock("@/hooks/useTranslation", () => ({
  useTranslation: () => ({ t: (key: string) => key, locale: "en", direction: "ltr", isArabic: false }),
}));

const { HomeHero, heroLayout, TILE_FILES } = await import("./HomeHero");
const { heroSlides } = await import("@/lib/brandAssets");

const slide = (name: string): Slide => ({ src: `/${name}.webp`, phone: null, wide: null, name });
const draw = (banners?: Parameters<typeof HomeHero>[0]["banners"]) =>
  renderToStaticMarkup(createElement(Router, { ssrPath: "/" }, createElement(HomeHero, { banners })));

describe("the home page's grid of pictures", () => {
  /* On the owner's word ("redesign it", choosing a grid of pictures): one
     large tile showing the shop's story and two small ones, each a way into
     the shop, so every picture is on screen at once. */
  it("is a large tile and two small ones, each a link to a part of the shop", () => {
    const html = draw();
    const links = [...html.matchAll(/<a\b[^>]*href="([^"]+)"[^>]*class="hero-tile/g)].map(match => match[1]);
    expect(links).toEqual(["/categories", "/category/all?sort=newest", "/category/all?offer=1"]);
    for (const name of ["category.all", "footer.newArrivals", "nav.deals"]) expect(html).toContain(name);
  });

  it("puts the small tiles beside the large one on a wide screen and under it below", () => {
    const html = draw();
    expect(html).toMatch(/class="hero-grid grid[^"]*grid-cols-2 lg:grid-cols-3 lg:grid-rows-2/);
    expect(html).toMatch(/class="hero-tile[^"]*lg:aspect-\[19\/10\][^"]*col-span-2 lg:row-span-2/);
  });

  /* The band had no words, on the owner's word; a tile with no name is a
     picture nobody knows to press, so each says where it goes, and the
     pictures stay decorative. */
  it("names each small tile in words and keeps its pictures for the eye", () => {
    const html = draw();
    expect(html).toContain("hero-tile-name");
    expect(html.match(/<img\b[^>]*alt=""/g)?.length).toBeGreaterThanOrEqual(3);
    expect(html).not.toContain("hero-foot");
  });

  it("shows the street first, framed on its towers and its van, as the page's largest paint", () => {
    const html = draw();
    const first = html.match(/<img\b[^>]*>/)?.[0] ?? "";
    expect(first).toContain('fetchPriority="high"');
    expect(first).toContain("object-position:50% 34%");
  });
});

/* On the owner's word ("remove the All departments text from the banner …
   let the admin upload images"): the large tile carries no words, and shows
   the pictures the administrator uploaded, each opening its own page. */
describe("the large tile", () => {
  const large = (html: string) => html.match(/<a\b[^>]*data-testid="hero-large-tile"[^>]*>[\s\S]*?<\/a>/)?.[0] ?? "";

  it("says nothing in words, and is named All departments to a screen reader when nothing is uploaded", () => {
    const tile = large(draw());
    expect(tile).toContain('aria-label="category.all"');
    expect(tile).toContain('href="/categories"');
    expect(tile).not.toContain("hero-tile-name");
  });

  it("shows the uploaded pictures, named by their own names, opening their own pages", () => {
    const tile = large(draw([
      { picture: "/media/abc", link: "/category/electronics", nameEn: "Phones this week", nameAr: null },
      { picture: "/media/def", link: null, nameEn: null, nameAr: null },
    ]));
    expect(tile).toContain('aria-label="Phones this week"');
    expect(tile).toContain('href="/category/electronics"');
    expect(tile).toContain('src="/media/abc"');
    expect(tile).not.toContain("hero-tile-name");
  });

  it("keeps the small tiles' names whatever the large tile shows", () => {
    const html = draw([{ picture: "/media/abc", link: null, nameEn: null, nameAr: null }]);
    expect(html.match(/hero-tile-name/g)?.length).toBe(2);
  });
});

describe("which picture stands in which tile", () => {
  it("takes the pictures named for the small tiles and leaves the rest to the story, in order", () => {
    const slides = [slide("welcome"), slide("02-on-the-road"), slide(TILE_FILES.newArrivals), slide(TILE_FILES.deals), slide("05-delivery")];
    const { story, tiles } = heroLayout(slides);
    expect(tiles.map(tile => [tile.key, tile.slide.name])).toEqual([["newArrivals", TILE_FILES.newArrivals], ["deals", TILE_FILES.deals]]);
    expect(story.map(each => each.name)).toEqual(["welcome", "02-on-the-road", "05-delivery"]);
  });

  it("falls back to the last pictures when a named one is missing, never the street", () => {
    const { story, tiles } = heroLayout([slide("welcome"), slide("a"), slide("b"), slide("c")]);
    expect(tiles.map(tile => tile.slide.name)).toEqual(["c", "b"]);
    expect(story.map(each => each.name)).toEqual(["welcome", "a"]);
  });

  it("has no small tiles with fewer than three pictures", () => {
    expect(heroLayout([slide("welcome"), slide("a")]).tiles).toEqual([]);
  });

  it("finds the shop's own files", () => {
    const names = heroSlides.map(each => each.name);
    expect(names).toContain(TILE_FILES.newArrivals);
    expect(names).toContain(TILE_FILES.deals);
  });
});
