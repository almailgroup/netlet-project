import { describe, expect, it, vi } from "vitest";
import { createElement } from "react";
import { renderToStaticMarkup } from "react-dom/server";

let wide = false;
vi.mock("@/hooks/useMediaQuery", () => ({
  useMediaQuery: (query: string) => wide && query.includes("min-width"),
}));
vi.mock("@/hooks/useTranslation", () => ({
  useTranslation: () => ({ t: (key: string) => key, locale: "en", direction: "ltr", isArabic: false }),
}));

const { HomeHero, placeInRow } = await import("./HomeHero");
const { heroSlides } = await import("@/lib/brandAssets");

const draw = (asWide: boolean) => {
  wide = asWide;
  return renderToStaticMarkup(createElement(HomeHero));
};

describe("where a picture stands in the wide screen's row", () => {
  it("is 0 showing, 1 next and -1 before, as near the middle as the loop allows", () => {
    expect([0, 1, 2, 3, 4].map(slide => placeInRow(slide, 0, 5))).toEqual([0, 1, 2, -2, -1]);
    expect([0, 1, 2, 3, 4].map(slide => placeInRow(slide, 4, 5))).toEqual([1, 2, -2, -1, 0]);
  });

  it("puts two pictures as the one showing and the next, and one alone in the middle", () => {
    expect([0, 1].map(slide => placeInRow(slide, 0, 2))).toEqual([0, 1]);
    expect([0, 1].map(slide => placeInRow(slide, 1, 2))).toEqual([1, 0]);
    expect(placeInRow(0, 0, 1)).toBe(0);
  });
});

describe("the home page's banner", () => {
  /* On the owner's word ("make the banner better, find a way to showcase
     it"): on a wide screen it was a 3:1 frame on a navy band, which cut the
     street to a strip without the towers or the van's wheels and ended on a
     dark fade. It is a row of 2:1 pictures on the page's own ground now, the
     one showing in the middle and the ones either side peeking in. */
  it("is a row of pictures on a wide screen, with no band and no fade", () => {
    const html = draw(true);
    const places = [...html.matchAll(/data-place="(-?\d+)"/g)].map(match => Number(match[1]));
    expect(places.length).toBe(Math.min(heroSlides.length, 5));
    expect(places).toContain(0);
    if (heroSlides.length > 1) expect(places).toContain(1);
    expect(html).toContain("aspect-[2/1]");
    expect(html).toContain("lg:bg-transparent");
    expect(html).not.toContain("hero-foot");
  });

  /* A 2:1 frame onto the 4:3 street is two thirds of its height: placed on
     its subject, it runs from the tips of the towers to the road. */
  it("frames the street on its towers and its van", () => {
    const street = heroSlides.find(slide => slide.focus);
    expect(street?.focus).toBe("50% 36%");
    expect(draw(true)).toContain("object-position:50% 36%");
  });

  it("keeps a phone's and a tablet's band as it was, fading into the page", () => {
    const html = draw(false);
    expect(html).not.toContain("hero-card");
    expect(html).toContain("hero-foot");
    expect(html).toContain("h-[240px] sm:h-[340px]");
  });
});
