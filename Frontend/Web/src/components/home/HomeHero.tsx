/**
 * The front door: NetLet's pictures the width of the screen, fading into the
 * page.
 *
 * **It carries no words, on the owner's word** ("remove the Kuwait's stores,
 * one cart text with the text below it"): it had that line, the shop's name
 * before it for a screen reader, and a sentence under it; the line and the
 * sentence went, and the band is the pictures alone — on a wide screen the
 * whole width, no longer a half beside the words. The page's `h1` is still
 * here, the shop's name, for a screen reader's outline and nobody's eye.
 *
 * The home page opened on a slogan once ("Small upgrades. A brighter
 * everyday.") over blurred colour blobs, and it went because it was words where
 * a shopper looks for something to tap. This is the opposite arrangement: the
 * line is short, and what is tapped is directly under it — the departments.
 * **It carries no buttons, on the owner's word**: it had two ("See what's new"
 * or "Today's deals", and "All departments"), which said again what the rows
 * under the band already offer. The three facts every order carries (every
 * governorate, cash at the door, the return window) sat under the line as a
 * list for a while; the owner asked for them gone, and they are still said at
 * checkout and on the sign-in page.
 *
 * **The pictures are a slideshow, on the owner's word** (`heroSlides`: the
 * street, then `Frontend/Web/src/assets/hero/` in name order). A picture stays `SLIDE_MS` — three seconds, the owner's figure
 * — and the band carries no controls, also on the owner's word: it had dots
 * and a Pause button, and they asked for it to change by itself and nothing
 * else. It still waits while the band is off screen or the tab hidden, and
 * while the keyboard is in it (`:focus-visible`, so a click on a link does
 * not stop it), which is what remains of WCAG 2.2.2's way to stop moving
 * content; a resting mouse no longer holds it, since a pointer left on a big
 * band read as a slideshow that had broken. Nobody who asked for less motion
 * is shown it moving at all. One picture is a still.
 *
 * **The next picture fades in over the last**, which stays whole underneath
 * until it is covered: fading one out while the other fades in let the navy
 * through at the midpoint, a dip in every change. And it is not shown until it
 * has loaded and decoded — a slide that fades in while it is still arriving
 * pops in at the end of the fade, which on a phone on a slow connection was
 * the whole transition.
 *
 * **The band fades into the page** rather than ending on a line: its foot runs
 * from the navy into the page's own background, so the departments below
 * read as the same surface continuing. **On a wide screen the fade is under
 * the pictures, not on them, and the pictures are a rounded frame on the
 * page's column** — both on the owner's word: the band was the whole window
 * wide and 460px tall, so a 1600px picture was stretched and cut to a strip. It is eased (`.hero-foot` in `index.css`), on the owner's word: a straight
 * gradient starts at a visible line and lingers in a slate grey halfway, and
 * an eased one leaves the navy and arrives at the page without either.
 *
 * **On a wide screen it is a row of pictures that slides, on the owner's
 * word** ("make the banner better, find a way to showcase it"): the 3:1
 * frame on a navy band cut the street to a strip, without the towers or the
 * van's wheels, stretched a 1120px picture to 1616 and ended on a dark fade.
 * From `lg` the picture showing is 2:1 in the middle of the page's own
 * ground, at most 1080px wide, and the one before and the one after peek in
 * at its sides, smaller and paler (`.hero-card` in `index.css`); every three
 * seconds the row slides one along, the next coming from the page's end
 * side, the left on the Arabic page. A picture names where its subject sits
 * for that frame (`Slide.focus`). No navy and no fade there: the pictures are
 * the band. A phone and a tablet keep the band as it was.
 */
import { Fragment, useEffect, useRef, useState, type CSSProperties } from "react";
import { useMediaQuery } from "@/hooks/useMediaQuery";
import { useTranslation } from "@/hooks/useTranslation";
import { heroSlides, type Slide } from "@/lib/brandAssets";

/** How long each picture stays before the next fades in. */
export const SLIDE_MS = 3000;

/**
 * Where a picture stands in the wide screen's row: 0 showing, 1 next, -1 the
 * one before, as near the middle as the loop allows. Two pictures are the
 * one showing and the next.
 */
export function placeInRow(slide: number, index: number, count: number): number {
  if (count < 2) return 0;
  const ahead = (((slide - index) % count) + count) % count;
  return ahead > count / 2 ? ahead - count : ahead;
}

/** The pictures a wide screen draws around the one showing: it and two either side. */
const ROW_REACH = 2;

export function HomeHero() {
  const { t, direction } = useTranslation();
  const slides = heroSlides;
  const many = slides.length > 1;
  const wide = useMediaQuery("(min-width: 1024px)");
  const [index, setIndex] = useState(0);
  /* The picture being covered, which stays whole under the one fading in. */
  const [previous, setPrevious] = useState<number | null>(null);
  /* A picture is fetched once it is about to be shown, never all at once —
     and on a wide screen once it is about to peek in. */
  const [fetched, setFetched] = useState(() => new Set(nearby(0, slides.length, wide)));
  /* Loaded and decoded, so its fade has a picture to fade. */
  const [ready, setReady] = useState<ReadonlySet<number>>(() => new Set());
  /* The current picture has had its time; the next waits only on loading. */
  const [due, setDue] = useState(false);
  const [held, setHeld] = useState(false);
  const [onScreen, setOnScreen] = useState(true);
  const stillWanted = useMediaQuery("(prefers-reduced-motion: reduce)");
  const bandRef = useRef<HTMLElement>(null);

  const show = (next: number) => {
    const wrapped = (next + slides.length) % slides.length;
    setPrevious(index);
    setIndex(wrapped);
    setDue(false);
    setFetched(before => new Set([...before, ...nearby(wrapped, slides.length, wide)]));
  };
  /* Widening the window brings the peeks in, which want their pictures; and
     once the first picture is in, a wide screen fetches the rest, so a peek
     sliding in is never an empty card. */
  const firstIn = ready.has(0);
  useEffect(() => {
    if (wide) setFetched(before => new Set([...before, ...(firstIn ? slides.map((_, at) => at) : nearby(index, slides.length, true))]));
  }, [wide, firstIn]);
  const markReady = (slide: number) => setReady(before => before.has(slide) ? before : new Set(before).add(slide));
  const onLoaded = (slide: number, image: HTMLImageElement) => {
    /* Decoded off the main thread before it is faded in, so the fade does
       not stall on the first frame that draws it. */
    void image.decode().catch(() => undefined).finally(() => markReady(slide));
  };

  /* Off screen or in a hidden tab, nobody is watching it change. */
  useEffect(() => {
    const band = bandRef.current;
    if (!many || !band) return;
    let visible = true;
    let tabShown = document.visibilityState === "visible";
    const apply = () => setOnScreen(visible && tabShown);
    const observer = typeof IntersectionObserver === "undefined" ? null : new IntersectionObserver(([entry]) => { visible = entry.isIntersecting; apply(); });
    observer?.observe(band);
    const onTab = () => { tabShown = document.visibilityState === "visible"; apply(); };
    document.addEventListener("visibilitychange", onTab);
    return () => { observer?.disconnect(); document.removeEventListener("visibilitychange", onTab); };
  }, [many]);

  const running = many && !held && onScreen && !stillWanted;
  const upcoming = (index + 1) % slides.length;
  useEffect(() => {
    if (!running) { setDue(false); return; }
    const timer = window.setTimeout(() => setDue(true), SLIDE_MS);
    return () => window.clearTimeout(timer);
  }, [running, index]);
  useEffect(() => {
    if (running && due && ready.has(upcoming)) show(upcoming);
    /* `show` reads the index, which `upcoming` already follows. */
  }, [running, due, ready, upcoming]);

  /* Where each picture stood at the last change: one that moves more than a
     place round the loop is put there at once rather than slid across. */
  const lastPlaces = useRef<number[]>([]);
  const places = slides.map((_, slide) => placeInRow(slide, index, slides.length));
  useEffect(() => { lastPlaces.current = places; });

  const picture = (slide: Slide, at: number, className: string, style?: CSSProperties) => (
    <picture>
      {/* A phone's band is 390px wide; its copy is half the bytes. */}
      {slide.phone ? <source media="(max-width: 640px)" srcSet={slide.phone} /> : null}
      {/* A wide screen's frame is up to 1080px across; a large copy keeps it
          sharp on a Retina screen. */}
      {slide.wide ? <source media="(min-width: 1024px)" srcSet={slide.wide} /> : null}
      <img
        src={slide.src}
        alt=""
        loading="eager"
        fetchPriority={at === 0 ? "high" : "low"}
        decoding="async"
        ref={image => { if (image?.complete && image.naturalWidth) markReady(slides.indexOf(slide)); }}
        onLoad={event => onLoaded(slides.indexOf(slide), event.currentTarget)}
        className={className}
        style={style}
      />
    </picture>
  );

  return (
    <section
      ref={bandRef}
      aria-labelledby="home-hero-title"
      className="relative isolate overflow-hidden bg-[#0a285a] text-white lg:bg-transparent"
      onFocus={event => { if ((event.target as Element).matches(":focus-visible")) setHeld(true); }}
      onBlur={event => { if (!event.currentTarget.contains(event.relatedTarget as Node | null)) setHeld(false); }}
    >
      {/* The page's heading, for a screen reader's outline: the band shows
          pictures and no words. */}
      <h1 id="home-hero-title" className="sr-only">{t("home.heading")}</h1>
      {!slides.length ? null : wide ? (
        /* The row: the picture showing in the middle of the page's column,
           2:1 and at most 1080px wide, the ones either side peeking in. Each
           card is placed by `--at` (its place times the page's direction), so
           the next comes from the end side in either language. Decorative:
           the shop's name is the heading above. */
        <div aria-hidden className="mx-auto max-w-[1680px] px-8 pb-3 pt-6">
          <div className="relative mx-auto aspect-[2/1] w-[min(76%,1080px)]">
            {slides.map((slide, at) => {
              const place = places[at];
              if (Math.abs(place) > ROW_REACH) return null;
              const before = lastPlaces.current[at];
              const jumped = before !== undefined && Math.abs(place - before) > 1;
              return (
                <div
                  key={slide.src}
                  data-place={place}
                  data-jump={jumped ? "" : undefined}
                  className="hero-card absolute inset-0 overflow-hidden rounded-[28px] bg-[#e7edf5]"
                  style={{ "--at": place * (direction === "rtl" ? -1 : 1) } as CSSProperties}
                >
                  {fetched.has(at)
                    /* A peek's picture fades in once it is decoded rather
                       than painting in bands; the first one showing is
                       simply there, being the page's largest paint. */
                    ? picture(slide, place, `size-full object-cover transition-opacity duration-300 ${
                        ready.has(at) || (place === 0 && previous === null) ? "opacity-100" : "opacity-0"
                      }`, { objectPosition: slide.focus ?? "50% 60%" })
                    : null}
                </div>
              );
            })}
          </div>
        </div>
      ) : (
        <div className="relative h-[240px] sm:h-[340px]">
          {/* Decorative: the shop's name is the heading above. */}
          <div aria-hidden className="absolute inset-0">
            {slides.map((slide, at) => fetched.has(at) ? (
              <Fragment key={slide.src}>
                {picture(
                  slide,
                  at === index ? 0 : 1,
                  /* The first picture is simply there — fading in the page's
                     largest picture would hold back its largest paint. */
                  `absolute inset-0 size-full object-cover object-[center_60%] ${
                    at === index ? `z-[2] opacity-100${previous === null ? "" : " hero-slide-in"}`
                    : at === previous ? "z-[1] opacity-100"
                    : "opacity-0"
                  }`,
                )}
              </Fragment>
            ) : null)}
          </div>
        </div>
      )}

      {/* The foot, on a phone and a tablet: the band into the page's own
          background, so it ends without an edge, its first fifth all but
          clear over the pictures' foot. A wide screen has no band to end. */}
      {wide ? null : <span aria-hidden className="hero-foot pointer-events-none absolute inset-x-0 bottom-0 z-[5] h-24 sm:h-28" />}
    </section>
  );
}

/** The pictures to fetch around the one showing: the next always, and on a wide screen the row's peeks. */
function nearby(index: number, count: number, wide: boolean): number[] {
  if (!count) return [];
  const around = wide ? [-1, 0, 1, 2] : [0, 1];
  return [...new Set(around.map(step => (((index + step) % count) + count) % count))];
}
