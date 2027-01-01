/**
 * The front door: NetLet's pictures as a grid of three tiles, each a way into
 * the shop — on the owner's word ("redesign it", choosing a grid of pictures
 * from four designs drawn for them).
 *
 * **One large tile and two small ones.** The large one opens All departments
 * and shows the shop's story — the street, the van on the road, a parcel at
 * the door — changing by itself every `SLIDE_MS`; the two small ones are New
 * arrivals (a box of goods) and Deals (a room of opened parcels), each with its
 * own picture. So every picture NetLet has is on screen at once, which the
 * band never did: it showed one at a time, cut to a strip on a wide screen. On
 * a wide screen the small tiles stand beside the large one, at the page's end
 * side; below a laptop's width they are a row of two under it.
 *
 * **The small tiles name where they go**, a white pill at each one's foot;
 * **the large tile carries no words, on the owner's word** ("remove the All
 * departments text from the banner … instead let the admin upload images"):
 * it shows the pictures an administrator uploaded on the portal's Home
 * banner page (`homeBanner.list`), each opening its own page, or with none
 * NetLet's own story, opening All departments — named to a screen reader by
 * the picture showing. The page's `h1` is still here, the shop's name, for a
 * screen reader's outline and nobody's eye.
 *
 * **Which picture is which tile is decided by its file's name**
 * (`TILE_FILES`), so the slideshow's own order (`heroSlides`: the street,
 * then `Frontend/Web/src/assets/hero/` in name order) is untouched and the
 * app, which reads the same files, is not. With either file missing, the last
 * picture not yet used stands in; with fewer than three pictures there are no
 * small tiles and the large one is the whole width.
 *
 * **The large tile's pictures change by themselves**, three seconds each (the
 * owner's figure), with no controls, also on the owner's word. It waits while
 * the grid is off screen or the tab hidden, and while the keyboard is in it
 * (`:focus-visible`, so a click on a link does not stop it), which is what
 * remains of WCAG 2.2.2's way to stop moving content. Nobody who asked for
 * less motion is shown it moving at all.
 *
 * **The next picture fades in over the last**, which stays whole underneath
 * until it is covered: fading one out while the other fades in let the navy
 * through at the midpoint. And it is not shown until it has loaded and
 * decoded, or on a slow phone it popped in at the end of its own fade.
 */
import { useEffect, useRef, useState } from "react";
import { ChevronRight } from "lucide-react";
import { Link } from "wouter";
import { useMediaQuery } from "@/hooks/useMediaQuery";
import { useTranslation } from "@/hooks/useTranslation";
import { appPath } from "@/lib/basePath";
import { heroSlides, type Slide } from "@/lib/brandAssets";
import { HOME_BANNER_DEFAULT_LINK, bannerHref, bannerName, type HomeBanner } from "@shared/commerce/homeBanner";
import type { MessageKey } from "@shared/i18n/dictionary";

/** How long each picture stays before the next fades in. */
export const SLIDE_MS = 3000;

/** The pictures that stand in the small tiles, by file name. */
export const TILE_FILES = { newArrivals: "03-one-cart", deals: "04-unboxing" } as const;

/** Where each tile goes and what it is called. */
const TILE_LINKS = {
  departments: { href: "/categories", label: "category.all" },
  newArrivals: { href: "/category/all?sort=newest", label: "footer.newArrivals" },
  deals: { href: "/category/all?offer=1", label: "nav.deals" },
} as const satisfies Record<string, { href: string; label: MessageKey }>;

export type HeroTile = { key: "newArrivals" | "deals"; slide: Slide };

/**
 * The grid's pictures: the large tile's story, and the two small tiles'. A
 * small tile takes the picture its file is named for, or the last one not
 * yet used; the story keeps the rest in the slideshow's order, at least one.
 */
export function heroLayout(slides: Slide[]): { story: Slide[]; tiles: HeroTile[] } {
  if (slides.length < 3) return { story: slides, tiles: [] };
  const used = new Set<Slide>();
  const pick = (name: string): Slide => {
    const named = slides.find(slide => slide.name === name && !used.has(slide));
    const chosen = named ?? [...slides].reverse().find(slide => !used.has(slide) && slide !== slides[0])!;
    used.add(chosen);
    return chosen;
  };
  const tiles: HeroTile[] = [
    { key: "newArrivals", slide: pick(TILE_FILES.newArrivals) },
    { key: "deals", slide: pick(TILE_FILES.deals) },
  ];
  return { story: slides.filter(slide => !used.has(slide)), tiles };
}

const LAYOUT = heroLayout(heroSlides);

/** What the large tile plays: each picture with where it opens and what it is called. */
type StorySlide = { slide: Slide; href: string; name: string };

/* `banners` are the pictures an administrator uploaded for the large tile
   (the portal's Home banner), which the home page asks for and hands in; with
   none, NetLet's own story, opening All departments. */
export function HomeHero({ banners }: { banners?: readonly HomeBanner[] | null } = {}) {
  const { t, locale } = useTranslation();
  const { story: ownStory, tiles } = LAYOUT;
  const uploaded = banners?.length ? banners : null;
  const story: StorySlide[] = uploaded
    ? uploaded.map((banner, at) => ({
        slide: { src: appPath(banner.picture), phone: null, wide: null, name: `banner-${at}` },
        href: bannerHref(banner),
        name: bannerName(banner, locale) ?? (bannerHref(banner) === HOME_BANNER_DEFAULT_LINK ? t("category.all") : t("home.bannerFallback")),
      }))
    : ownStory.map(slide => ({ slide, href: TILE_LINKS.departments.href, name: t(TILE_LINKS.departments.label) }));
  const [held, setHeld] = useState(false);
  const [onScreen, setOnScreen] = useState(true);
  const stillWanted = useMediaQuery("(prefers-reduced-motion: reduce)");
  const gridRef = useRef<HTMLElement>(null);

  /* Off screen or in a hidden tab, nobody is watching it change. */
  useEffect(() => {
    const grid = gridRef.current;
    if (!grid) return;
    let visible = true;
    let tabShown = document.visibilityState === "visible";
    const apply = () => setOnScreen(visible && tabShown);
    const observer = typeof IntersectionObserver === "undefined" ? null : new IntersectionObserver(([entry]) => { visible = entry.isIntersecting; apply(); });
    observer?.observe(grid);
    const onTab = () => { tabShown = document.visibilityState === "visible"; apply(); };
    document.addEventListener("visibilitychange", onTab);
    return () => { observer?.disconnect(); document.removeEventListener("visibilitychange", onTab); };
  }, []);

  return (
    <section
      ref={gridRef}
      aria-labelledby="home-hero-title"
      className="container pb-3 pt-3 sm:pb-4 sm:pt-5 lg:pb-5 lg:pt-6"
      onFocus={event => { if ((event.target as Element).matches(":focus-visible")) setHeld(true); }}
      onBlur={event => { if (!event.currentTarget.contains(event.relatedTarget as Node | null)) setHeld(false); }}
    >
      {/* The page's heading, for a screen reader's outline: the grid shows
          pictures and the small tiles' names. */}
      <h1 id="home-hero-title" className="sr-only">{t("home.heading")}</h1>
      {story.length ? (
        <div className={`hero-grid grid gap-2.5 sm:gap-3 lg:gap-4 ${tiles.length ? "grid-cols-2 lg:grid-cols-3 lg:grid-rows-2" : ""}`}>
          {/* The large tile, changing by itself; a new set of pictures starts afresh. */}
          <StoryTile
            key={uploaded ? "uploaded" : "own"}
            story={story}
            running={!held && onScreen && !stillWanted}
            wide={tiles.length === 0}
          />

          {tiles.map(({ key, slide }) => (
            <Link
              key={key}
              href={TILE_LINKS[key].href}
              className="hero-tile relative isolate block aspect-[16/10] overflow-hidden rounded-[14px] bg-[#0a285a] sm:rounded-[18px] lg:aspect-auto lg:rounded-[22px]"
            >
              <span aria-hidden className="absolute inset-0">
                <HeroPicture slide={slide} first={false} className="hero-picture absolute inset-0 size-full object-cover" />
              </span>
              <TileName label={t(TILE_LINKS[key].label)} />
            </Link>
          ))}
        </div>
      ) : null}
    </section>
  );
}

/**
 * The large tile: its pictures and nothing written on them, on the owner's
 * word ("remove the All departments text from the banner"). The tile is one
 * link, opening where the picture showing opens and named by it, so a screen
 * reader hears what a press does.
 */
function StoryTile({ story, running: allowed, wide }: { story: StorySlide[]; running: boolean; wide: boolean }) {
  const many = story.length > 1;
  const [index, setIndex] = useState(0);
  /* The picture being covered, which stays whole under the one fading in. */
  const [previous, setPrevious] = useState<number | null>(null);
  /* A picture is fetched once it is about to be shown, never all at once. */
  const [fetched, setFetched] = useState(() => new Set([0, 1]));
  /* Loaded and decoded, so its fade has a picture to fade. */
  const [ready, setReady] = useState<ReadonlySet<number>>(() => new Set());
  /* The current picture has had its time; the next waits only on loading. */
  const [due, setDue] = useState(false);

  const show = (next: number) => {
    const wrapped = (next + story.length) % story.length;
    setPrevious(index);
    setIndex(wrapped);
    setDue(false);
    setFetched(before => new Set([...before, wrapped, (wrapped + 1) % story.length]));
  };
  const markReady = (slide: number) => setReady(before => before.has(slide) ? before : new Set(before).add(slide));
  const onLoaded = (slide: number, image: HTMLImageElement) => {
    /* Decoded off the main thread before it is faded in, so the fade does
       not stall on the first frame that draws it. */
    void image.decode().catch(() => undefined).finally(() => markReady(slide));
  };

  const running = many && allowed;
  const upcoming = (index + 1) % Math.max(story.length, 1);
  useEffect(() => {
    if (!running) { setDue(false); return; }
    const timer = window.setTimeout(() => setDue(true), SLIDE_MS);
    return () => window.clearTimeout(timer);
  }, [running, index]);
  useEffect(() => {
    if (running && due && ready.has(upcoming)) show(upcoming);
    /* `show` reads the index, which `upcoming` already follows. */
  }, [running, due, ready, upcoming]);

  const current = story[Math.min(index, story.length - 1)];
  return (
    <Link
      href={current.href}
      aria-label={current.name}
      data-testid="hero-large-tile"
      className={`hero-tile relative isolate block overflow-hidden rounded-[18px] bg-[#0a285a] aspect-[16/10] sm:aspect-[2/1] sm:rounded-[22px] max-lg:landscape:aspect-[3/1] lg:aspect-[19/10] lg:rounded-[28px] ${
        wide ? "" : "col-span-2 lg:row-span-2"
      }`}
    >
      <span aria-hidden className="absolute inset-0">
        {story.map(({ slide }, at) => fetched.has(at) ? (
          <HeroPicture
            key={slide.src}
            slide={slide}
            first={at === 0}
            onReady={image => image ? onLoaded(at, image) : markReady(at)}
            /* The first picture is simply there — fading in the page's
               largest picture would hold back its largest paint. */
            className={`hero-picture absolute inset-0 size-full object-cover ${
              at === index ? `z-[2] opacity-100${previous === null ? "" : " hero-slide-in"}`
              : at === previous ? "z-[1] opacity-100"
              : "opacity-0"
            }`}
          />
        ) : null)}
      </span>
    </Link>
  );
}

/**
 * A tile's name, a white pill at its foot on the page's start side, the
 * chevron after it saying it opens. Navy on white, so it reads over any
 * picture, the dark street and the bright room alike.
 */
function TileName({ label, large = false }: { label: string; large?: boolean }) {
  return (
    <span
      className={`hero-tile-name absolute bottom-2 start-2 z-[3] inline-flex max-w-[calc(100%-1rem)] items-center gap-1 rounded-full bg-white/95 font-semibold text-[#0a285a] shadow-[0_6px_18px_-8px_rgba(10,40,90,.55)] sm:bottom-3 sm:start-3 ${
        large ? "px-3.5 py-2 text-[14px] sm:text-[15px] lg:bottom-5 lg:start-5 lg:px-4 lg:py-2.5 lg:text-[16px]" : "px-2.5 py-1.5 text-[12px] sm:px-3 sm:py-2 sm:text-[13px] lg:bottom-4 lg:start-4 lg:text-[15px]"
      }`}
    >
      <span className="truncate">{label}</span>
      <ChevronRight aria-hidden className={`${large ? "size-4" : "size-3.5"} shrink-0 rtl:-scale-x-100`} strokeWidth={2.25} />
    </span>
  );
}

/** One picture: a phone's copy where there is one, a large copy for a wide screen. */
function HeroPicture({ slide, first, className, onReady }: {
  slide: Slide;
  first: boolean;
  className: string;
  onReady?: (image: HTMLImageElement | null) => void;
}) {
  return (
    <picture>
      {/* A phone draws a tile at most about 600px wide; its copy is half the bytes. */}
      {slide.phone ? <source media="(max-width: 640px)" srcSet={slide.phone} /> : null}
      {/* A wide screen's large tile is up to 1080px across; a large copy keeps
          it sharp on a Retina screen. */}
      {slide.wide ? <source media="(min-width: 1024px)" srcSet={slide.wide} /> : null}
      <img
        src={slide.src}
        alt=""
        loading="eager"
        fetchPriority={first ? "high" : "low"}
        decoding="async"
        ref={image => { if (onReady && image?.complete && image.naturalWidth) onReady(null); }}
        onLoad={onReady ? event => onReady(event.currentTarget) : undefined}
        className={className}
        style={slide.focus ? { objectPosition: slide.focus } : undefined}
      />
    </picture>
  );
}
