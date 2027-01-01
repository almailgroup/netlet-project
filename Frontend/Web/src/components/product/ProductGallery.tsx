import { useEffect, useRef, useState, type MouseEvent, type PointerEvent } from "react";
import { ChevronLeft, ChevronRight, Heart, Loader2, PackageOpen, Play, ScanSearch, Share2, ZoomIn } from "lucide-react";
import type { Product } from "@shared/commerce/types";
import { galleryOf } from "@shared/commerce/gallery";
import { Thumb } from "@/components/product/Thumb";
import { useTranslation } from "@/hooks/useTranslation";
import { useAskUnheart } from "@/components/ui/ConfirmRemoval";
import type { OpeningClick } from "@/hooks/useSecondClick";

/**
 * How many thumbnails the rail shows before collapsing into "View all".
 *
 * Fewer on a phone: the rail is horizontal there, and six 62px tiles overflow a
 * 358px strip, which pushed the View-all tile off the right edge where nobody
 * would find it. Five tiles fit.
 */
const RAIL_LIMIT = 5;
const RAIL_LIMIT_NARROW = 4;
/** Magnification applied by the hover lens, as a multiple of displayed size. */
const LENS_ZOOM = 2.5;
/**
 * The zoom pane's width in px.
 *
 * A constant rather than only a Tailwind class, because the lens geometry has
 * to know it: the lens rectangle is *derived* from what the pane can show, and
 * a number in the stylesheet that the arithmetic guesses at is how the two
 * stopped agreeing in the first place.
 */
const LENS_PANE_WIDTH = 520;

/** Horizontal travel, in px, that counts as a swipe rather than a tap. */
export const SWIPE_THRESHOLD = 45;

/**
 * Which image a horizontal drag asks for.
 *
 * A swipe means "pull the next one into view", and in Arabic the rail runs the
 * other way — dragging left there is asking for the previous image, not the
 * next one.
 */
export function swipeDirection(travelled: number, direction: "ltr" | "rtl"): "previous" | "next" {
  const forward = direction === "rtl" ? travelled > 0 : travelled < 0;
  return forward ? "next" : "previous";
}

/**
 * Which slide a sideways scroll position shows: the nearest, by one slide's
 * width and the gap after it (`pitch`). An Arabic page scrolls the other way
 * and reads its position below zero, so it is the distance that counts; and
 * a position past the last slide still names the last.
 */
export function slideIndexAt(scrollLeft: number, pitch: number, count: number): number {
  if (count < 1 || !(pitch > 0)) return 0;
  return Math.min(count - 1, Math.max(0, Math.round(Math.abs(scrollLeft) / pitch)));
}

/** One slide's width and the gap after it, as the track is laid out now. */
function pitchOf(track: HTMLElement): number {
  const slide = track.querySelector<HTMLElement>("[data-slide]");
  if (!slide) return 0;
  return slide.getBoundingClientRect().width + (parseFloat(getComputedStyle(track).columnGap) || 0);
}

/**
 * Where a click on the product page's photo landed, as a fraction of the
 * picture drawn — not of its box, which letterboxes it — and when, for the
 * viewer it opens to zoom into if a second click follows. Nothing for a press
 * with no point of its own (the keyboard's, whose `detail` is 0) or one off
 * the picture.
 */
function clickOnPhoto(event: MouseEvent<HTMLElement>): OpeningClick | undefined {
  if (event.detail < 1) return undefined;
  const picture = event.currentTarget.querySelector("img")?.getBoundingClientRect();
  if (!picture || picture.width < 1 || picture.height < 1) return undefined;
  const x = (event.clientX - picture.left) / picture.width;
  const y = (event.clientY - picture.top) / picture.height;
  if (x < 0 || x > 1 || y < 0 || y > 1) return undefined;
  return { x, y, at: performance.now() };
}

/**
 * On a phone a slide is the track less this much, so the next photo shows at
 * the edge — what tells a shopper there is more to swipe to — and the spacer
 * after the last slide is this less the gap, so the last photo can snap to the
 * start like the others and the buttons over the photo always sit over the
 * one showing. From `sm` a slide is the whole width: one photo at a time.
 */
const PEEKING = "w-[calc(100%-2.75rem)] sm:w-full";

/**
 * The product page's photo, beside (or, on a phone, over) a rail of
 * thumbnails, with the inspection tools over its corner and a magnifier that
 * opens beside it on hover.
 *
 * **Every photo is a slide in the browser's own sideways scroll, snapping to
 * each, on the owner's word** — after a shop whose product photos follow the
 * finger. It was one picture changed in place when a swipe ended, which on a
 * phone read as a tap that took a moment rather than a photo being moved. Now a
 * finger or a trackpad moves the photos themselves, the next one peeks in at a
 * phone's edge, and the rail, the arrows, the counter, the arrow keys and a
 * colour chosen all scroll the track to the photo they name. The scroll says
 * which photo is showing as it passes half-way (`slideIndexAt`), and a scroll
 * the page asked for is steered to its end without reporting the photos it
 * passes, or a thumbnail pressed four along would walk the selection back
 * through the three between. `overscroll-x-contain`, because a trackpad's
 * swipe past the last photo on a Mac is otherwise the browser's Back.
 *
 * Desktop keeps the rail down the left with the view large beside it. Below
 * `sm` the rail moves under the photo and the photo takes the full width.
 * Order is swapped with CSS rather than by rendering twice, so there is one
 * rail with one selected state.
 *
 * The lens is pointer-driven and mouse-only. It is keyed off a
 * `(hover: hover) and (pointer: fine)` query rather than a width breakpoint,
 * because a touch device cannot hover — a panel that appears on tap and then
 * cannot be dismissed is worse than no panel — and a small laptop can.
 */
export function ProductGallery({ product, selectedImageIndex, onSelectImage, onChangeImage, onZoom, onShare, onToggleSaved, isSaved, onFindSimilar, findingSimilar }: {
  product: Product;
  selectedImageIndex: number;
  onSelectImage: (index: number) => void;
  onChangeImage: (direction: "previous" | "next") => void;
  /** Opens the photos; a click on the photo says where on it it landed, so a second click can zoom there. */
  onZoom: (at?: OpeningClick) => void;
  onShare: () => void;
  onToggleSaved: () => void;
  isSaved: boolean;
  onFindSimilar: () => void;
  findingSimilar: boolean;
}) {
  /* A filled heart asks before it takes something away, on the owner's word. */
  const askUnheart = useAskUnheart();
  const { direction, t } = useTranslation();
  /*
   * `media`, not `images`: the video sits in the shopper's sequence between
   * the photographs, which is what "alongside photos" asks for. Cards and
   * rails keep reading `images`, so none of them can render a video frame.
   */
  const media = galleryOf(product);
  const image = media[selectedImageIndex] ?? media[0];
  const isVideo = image?.kind === "video";
  const hasMultipleImages = media.length > 1;
  const slideWidth = hasMultipleImages ? PEEKING : "w-full";
  /*
   * Resolved geometry, not a pointer fraction.
   *
   * The lens rectangle and the zoom pane have to describe the same region, and
   * the only way to guarantee that is to compute one from the other rather than
   * to derive each from the pointer independently.
   */
  const [lens, setLens] = useState<{
    left: number; top: number; width: number; height: number;
    bgX: number; bgY: number; bgWidth: number; bgHeight: number; paneHeight: number;
  } | null>(null);
  const [canHover, setCanHover] = useState(false);
  const [narrowRail, setNarrowRail] = useState(false);
  const swipeStart = useRef<{ x: number; y: number } | null>(null);

  useEffect(() => {
    const queries: [MediaQueryList, (matches: boolean) => void][] = [
      [window.matchMedia("(hover: hover) and (pointer: fine)"), setCanHover],
      // Matches Tailwind's `sm`, the same point the rail turns horizontal.
      [window.matchMedia("(max-width: 639px)"), setNarrowRail],
    ];
    const listeners = queries.map(([query, set]) => {
      const apply = () => set(query.matches);
      apply();
      query.addEventListener("change", apply);
      return () => query.removeEventListener("change", apply);
    });
    return () => listeners.forEach(off => off());
  }, []);

  /*
   * The slides drawn: the one showing and its neighbours, and every one the
   * shopper has been near since. A photo off to the side of a scroller is one
   * lazy loading may never think is near, so a slide's photo is fetched
   * eagerly once it is drawn; and the photos a jump from the rail passes over
   * are drawn as it starts, so it never glides past white boxes.
   */
  const [seen, setSeen] = useState<ReadonlySet<number>>(() => new Set([selectedImageIndex - 1, selectedImageIndex, selectedImageIndex + 1]));
  const reveal = (from: number, to: number) => setSeen(current => {
    const fresh: number[] = [];
    for (let index = Math.min(from, to) - 1; index <= Math.max(from, to) + 1; index++) if (!current.has(index)) fresh.push(index);
    return fresh.length ? new Set([...current, ...fresh]) : current;
  });
  const drawn = (index: number) => seen.has(index) || Math.abs(index - selectedImageIndex) <= 1;

  /*
   * The track and the page agree about which photo is showing. `shown` is the
   * photo the track shows or is headed to; `steering` is set while a scroll the
   * page asked for is under way, and the photos it passes are not reported.
   * A finger, a wheel or a press on the track takes over from a steered scroll.
   */
  const trackRef = useRef<HTMLDivElement>(null);
  const shown = useRef(0);
  const steering = useRef<number | null>(null);
  const steerTimer = useRef(0);
  const frame = useRef(0);
  const settled = useRef(false);

  const steerTo = (index: number, instant: boolean) => {
    const track = trackRef.current;
    if (!track) return;
    const pitch = pitchOf(track);
    if (!pitch) return;
    const backwards = getComputedStyle(track).direction === "rtl" ? -1 : 1;
    const left = backwards * index * pitch;
    if (Math.abs(track.scrollLeft - left) < 1) { steering.current = null; return; }
    const still = instant || window.matchMedia("(prefers-reduced-motion: reduce)").matches;
    steering.current = index;
    window.clearTimeout(steerTimer.current);
    // A smooth scroll the browser cut short must not hold the track for good.
    steerTimer.current = window.setTimeout(() => { steering.current = null; }, still ? 0 : 1000);
    track.scrollTo({ left, behavior: still ? "instant" : "smooth" });
  };
  const letGo = () => { steering.current = null; };

  useEffect(() => {
    const from = shown.current;
    reveal(from, selectedImageIndex);
    if (from === selectedImageIndex) return;
    shown.current = selectedImageIndex;
    // Arriving on a photo other than the first is a cut, not a glide past them.
    steerTo(selectedImageIndex, !settled.current);
  }, [selectedImageIndex]); // eslint-disable-line react-hooks/exhaustive-deps
  useEffect(() => {
    settled.current = true;
    return () => { window.clearTimeout(steerTimer.current); cancelAnimationFrame(frame.current); };
  }, []);

  /* A clip scrolled away stops playing: the next photo is what is showing. */
  useEffect(() => {
    trackRef.current?.querySelectorAll<HTMLVideoElement>("[data-slide] video").forEach(video => {
      const slide = video.closest<HTMLElement>("[data-slide]");
      if (slide && Number(slide.dataset.slide) !== selectedImageIndex && !video.paused) video.pause();
    });
  }, [selectedImageIndex]);

  const onScroll = () => {
    cancelAnimationFrame(frame.current);
    frame.current = requestAnimationFrame(() => {
      const track = trackRef.current;
      if (!track) return;
      const pitch = pitchOf(track);
      const index = slideIndexAt(track.scrollLeft, pitch, media.length);
      if (steering.current !== null) {
        if (index === steering.current && Math.abs(Math.abs(track.scrollLeft) - index * pitch) < 2) steering.current = null;
        return;
      }
      if (index === shown.current) return;
      shown.current = index;
      onSelectImage(index);
    });
  };

  /*
   * Keep the selected thumbnail in view as the photo changes, however it
   * changed — the rail scrolls in both axes depending on the breakpoint. The
   * rail alone: `scrollIntoView` scrolls every ancestor too, and with the photo
   * now reporting as it is swiped, a rail half off the screen would have moved
   * the page under the finger.
   */
  const railRef = useRef<HTMLDivElement>(null);
  useEffect(() => {
    const rail = railRef.current;
    const selected = rail?.querySelector<HTMLElement>('[aria-current="true"]');
    if (!rail || !selected) return;
    const box = rail.getBoundingClientRect();
    const tile = selected.getBoundingClientRect();
    if (tile.left < box.left) rail.scrollLeft -= box.left - tile.left;
    else if (tile.right > box.right) rail.scrollLeft += tile.right - box.right;
    if (tile.top < box.top) rail.scrollTop -= box.top - tile.top;
    else if (tile.bottom > box.bottom) rail.scrollTop += tile.bottom - box.bottom;
  }, [selectedImageIndex]);

  // One limit drives both the slice and the count, or the tile advertises a
  // number that does not match the thumbnails beside it.
  const railLimit = narrowRail ? RAIL_LIMIT_NARROW : RAIL_LIMIT;
  const overflow = media.length - railLimit;
  const railImages = overflow > 0 ? media.slice(0, railLimit) : media;

  /**
   * Point the magnifier at what the cursor is actually over.
   *
   * Two things were wrong here and they compounded, which is why the pane
   * showed a different part of the product from the one under the lens:
   *
   * 1. **The pointer was measured against the container, not the picture.**
   *    The box is padded and the image is `object-contain`, so a tall-ish
   *    photo in a wide box is letterboxed — and the fraction was taken across
   *    the whole box including that empty margin. At the centre it looked
   *    nearly right; at the edges it was off by the width of the letterbox,
   *    which is exactly what a shopper notices.
   * 2. **`background-size: 250% 250%` is a percentage of the *pane*, not of
   *    the image**, and applied to each axis independently — so the zoomed
   *    copy was stretched to the pane's aspect ratio as well as being at the
   *    wrong scale. The 130px lens square then had no relationship at all to
   *    the region the pane displayed.
   *
   * So: measure the rendered `<img>`, work in pixels, and derive the lens
   * rectangle from the pane rather than choosing it separately. The pane shows
   * `paneWidth / zoom` by `paneHeight / zoom` of displayed image, and that is
   * precisely the rectangle drawn on the photo — the two cannot disagree
   * because there is one calculation.
   */
  const trackLens = (event: PointerEvent<HTMLDivElement>) => {
    if (!canHover || !image || event.pointerType === "touch") return setLens(null);

    /* The element, not a ref on `Thumb`: a broken image renders a `<span>`
       fallback instead, and there is nothing to magnify about that. */
    const picture = event.currentTarget.querySelector("img");
    if (!picture) return setLens(null);

    const box = event.currentTarget.getBoundingClientRect();
    const rect = picture.getBoundingClientRect();
    if (rect.width < 1 || rect.height < 1) return setLens(null);

    /* `getBoundingClientRect` measures the border box, but an absolutely
       positioned child is placed against the padding box — so the slide's 1px
       border offsets the lens by exactly that much unless it is taken off.
       Small, and precisely the kind of small that reads as "not quite on the
       pointer". `clientLeft`/`clientTop` are the border widths. */
    const borderX = event.currentTarget.clientLeft;
    const borderY = event.currentTarget.clientTop;

    // Over the padding rather than the product: nothing to show.
    const outside =
      event.clientX < rect.left || event.clientX > rect.right ||
      event.clientY < rect.top || event.clientY > rect.bottom;
    if (outside) return setLens(null);

    const paneWidth = LENS_PANE_WIDTH;
    const paneHeight = box.height;
    const bgWidth = rect.width * LENS_ZOOM;
    const bgHeight = rect.height * LENS_ZOOM;

    const fractionX = (event.clientX - rect.left) / rect.width;
    const fractionY = (event.clientY - rect.top) / rect.height;

    /* Centre the pane on the pointer, then hold it inside the picture, so the
       edges show image rather than empty pane. `Math.min(0, …)` keeps the
       range valid when the zoomed image is smaller than the pane. */
    const clamp = (value: number, min: number) => Math.min(0, Math.max(min, value));
    const bgX = clamp(paneWidth / 2 - fractionX * bgWidth, Math.min(0, paneWidth - bgWidth));
    const bgY = clamp(paneHeight / 2 - fractionY * bgHeight, Math.min(0, paneHeight - bgHeight));

    setLens({
      // The same region, divided back down out of zoomed pixels.
      left: (rect.left - box.left - borderX) + -bgX / LENS_ZOOM,
      top: (rect.top - box.top - borderY) + -bgY / LENS_ZOOM,
      width: Math.min(paneWidth / LENS_ZOOM, rect.width),
      height: Math.min(paneHeight / LENS_ZOOM, rect.height),
      bgX, bgY, bgWidth, bgHeight, paneHeight,
    });
  };

  /*
   * A mouse drags the photos too, as it did before they scrolled: a native
   * scroll moves under a finger and a trackpad but not under a mouse button.
   * A finger's swipe is the scroll's own, so only a mouse is followed here.
   */
  const swiped = useRef(false);
  const endSwipe = (event: PointerEvent<HTMLDivElement>) => {
    const start = swipeStart.current;
    swipeStart.current = null;
    swiped.current = false;
    if (!start || !hasMultipleImages) return;
    const travelled = event.clientX - start.x;
    // Ignore a mostly-vertical drag.
    if (Math.abs(travelled) < SWIPE_THRESHOLD || Math.abs(travelled) < Math.abs(event.clientY - start.y)) return;
    swiped.current = true;
    onChangeImage(swipeDirection(travelled, direction));
  };
  /*
   * A press on the photo opens the photos, on the owner's word — on a phone,
   * the list of every one, each a press from full screen. On the click, never
   * the finger lifting: a phone sends its click after the lift, so opening on
   * the lift put the list under the finger first and the click opened
   * whichever photo landed there. Not after a mouse's drag, and not on a
   * video, whose own controls take the press. A press on the photo peeking in
   * at a phone's edge brings it into view instead.
   */
  const pressSlide = (event: MouseEvent<HTMLDivElement>, index: number) => {
    if (swiped.current) { swiped.current = false; return; }
    if (index !== selectedImageIndex) { onSelectImage(index); return; }
    if (media[index]?.kind === "video" || (event.target as HTMLElement).closest("video")) return;
    onZoom(clickOnPhoto(event));
  };

  const arrow = "pressable pointer-events-auto absolute top-1/2 grid size-10 -translate-y-1/2 place-items-center rounded-full bg-white text-[#0a285a] shadow-[0_2px_12px_rgba(10,40,90,.18)] sm:size-11";

  return (
    <div className="min-w-0">
      <div className="flex min-w-0 flex-col gap-3 sm:flex-row md:flex-col xl:flex-row">
        {hasMultipleImages ? (
          <div
            ref={railRef}
            className="hide-scrollbar order-2 flex w-full min-w-0 shrink-0 gap-2.5 overflow-auto sm:order-1 sm:max-h-[460px] sm:w-[72px] sm:flex-col md:order-2 md:max-h-none md:w-full md:flex-row xl:order-1 xl:max-h-[460px] xl:w-[72px] xl:flex-col"
            role="group"
            aria-label={t("product.productImages")}
          >
            {railImages.map((item, index) => (
              <button
                key={`${item.url}-${index}`}
                type="button"
                onClick={() => onSelectImage(index)}
                onMouseEnter={() => { if (canHover) onSelectImage(index); }}
                aria-label={t(item.kind === "video" ? "product.showVideo" : "product.showImage", { index: index + 1, total: media.length })}
                aria-current={selectedImageIndex === index}
                className={`pressable grid size-[62px] shrink-0 place-items-center overflow-hidden rounded-xl border-2 bg-white p-1 transition-colors sm:size-[68px] ${selectedImageIndex === index ? "border-[#0a285a]" : "border-[#e2e5eb] hover:border-[#aac0da]"}`}
              >
                {item.kind === "video" ? (
                  <span className="relative grid size-full place-items-center">
                    <Thumb src={item.posterUrl ?? undefined} alt="" className="size-full object-contain" icon={<Play className="size-5 text-[#536b8c]" />} />
                    {/* The marker, not a label: the tab's accessible name
                        already says this one is a video. */}
                    <span aria-hidden className="absolute grid size-6 place-items-center rounded-full bg-[#0a285a]/85 text-white">
                      <Play className="size-3 fill-current" />
                    </span>
                  </span>
                ) : (
                  <Thumb src={item.url} alt="" className="size-full object-contain" />
                )}
              </button>
            ))}
            {overflow > 0 ? (
              <button onClick={() => onZoom()} aria-label={t("product.viewAllImages", { count: media.length })} className="pressable grid size-[62px] shrink-0 place-items-center rounded-xl border-2 border-[#e2e5eb] bg-[#0a285a] text-white hover:border-[#aac0da] sm:size-[68px]">
                <span className="text-base font-extrabold leading-none">+{overflow}</span>
                <span className="text-[9px] font-bold leading-none">{t("home.viewAll")}</span>
              </button>
            ) : null}
          </div>
        ) : null}

        <div className="relative order-1 min-w-0 flex-1 sm:order-2 md:order-1 md:flex-none xl:order-2 xl:flex-1">
          {/* A region with a name the keyboard can reach: the arrow keys move
              through the photos from here, as from anywhere on the page. */}
          <div
            ref={trackRef}
            data-gallery-track=""
            role="region"
            aria-label={t("product.productImages")}
            tabIndex={0}
            onScroll={onScroll}
            onWheel={letGo}
            onTouchStart={letGo}
            onPointerDown={(event) => {
              letGo();
              swipeStart.current = event.pointerType === "mouse" ? { x: event.clientX, y: event.clientY } : null;
            }}
            onPointerUp={endSwipe}
            onPointerCancel={() => { swipeStart.current = null; }}
            className="hide-scrollbar flex select-none snap-x snap-mandatory gap-2 overflow-x-auto overflow-y-hidden overscroll-x-contain rounded-[1.25rem]"
          >
            {media.map((item, index) => {
              const current = index === selectedImageIndex;
              const show = drawn(index);
              const video = item.kind === "video";
              return (
                <div
                  key={`${item.url}-${index}`}
                  data-slide={index}
                  data-drawn={show}
                  onPointerMove={current ? trackLens : undefined}
                  onPointerLeave={() => { setLens(null); swipeStart.current = null; }}
                  onClick={(event) => pressSlide(event, index)}
                  className={`relative flex h-[340px] shrink-0 snap-start snap-always items-center justify-center overflow-hidden rounded-[1.25rem] border border-[#e2e5eb] bg-white p-4 sm:h-[460px] sm:p-6 md:h-[400px] lg:h-[460px] ${slideWidth} ${video ? "" : "cursor-zoom-in"}`}
                >
                  {!show ? null : video ? (
                    /* `controls` rather than a bespoke player: the browser's
                       own is keyboard-operable, captioned-capable and
                       familiar, and a hand-rolled one would have to earn all
                       three back. No autoplay — sound starting by itself on a
                       product page is the reason people mute tabs.
                       `preload="metadata"` fetches the duration and not the
                       clip, since most shoppers never press play. */
                    <video
                      src={item.url}
                      poster={item.posterUrl ?? undefined}
                      controls
                      playsInline
                      preload="metadata"
                      aria-label={item.altText ?? product.title}
                      className="max-h-full max-w-full rounded-lg object-contain"
                    />
                  ) : (
                    <Thumb
                      src={item.url}
                      alt={item.altText ?? product.title}
                      priority={index === 0}
                      eager={index !== 0}
                      draggable={false}
                      className="max-h-full max-w-full object-contain"
                      icon={<PackageOpen className="size-24 text-[#e2e5f1]" />}
                    />
                  )}
                  {current && lens && !video ? (
                    /* Physical `left`/`top`, deliberately: these are measured
                       from `getBoundingClientRect`, which is physical in both
                       directions, so a logical property here would mirror a
                       number that has already accounted for the mirroring. */
                    <span
                      aria-hidden
                      className="pointer-events-none absolute rounded-sg border-2 border-[#0a285a]/35 bg-[#0a285a]/8"
                      style={{ left: lens.left, top: lens.top, width: lens.width, height: lens.height }}
                    />
                  ) : null}
                </div>
              );
            })}
            {hasMultipleImages ? <span aria-hidden data-gallery-spacer="" className="w-[calc(2.75rem-0.5rem)] shrink-0 sm:hidden" /> : null}
          </div>

          {/* The tools over the photo showing, held still while the photos
              move under them: the width of a slide, at the start, where a
              slide snaps. Pointer events pass through to the photos. */}
          <div data-gallery-frame="" className={`pointer-events-none absolute inset-y-0 start-0 ${slideWidth}`}>
            {hasMultipleImages ? (
              <span className="absolute bottom-3 start-3 rounded-full bg-[#0a285a]/85 px-2.5 py-1 text-[12px] font-bold text-white" aria-live="polite">
                <span dir="ltr">{selectedImageIndex + 1} / {media.length}</span>
              </span>
            ) : null}

            <div className="pointer-events-auto absolute end-3 top-3 flex flex-col gap-2">
              <button onClick={onShare} aria-label={t("product.share", { name: product.title })} className="pressable grid size-10 place-items-center rounded-full bg-white text-[#0a285a] hover:bg-[#f0f2f5] shadow-[0_2px_10px_rgba(10,40,90,.14)] hover:text-[#a44a2b]"><Share2 className="size-[18px]" /></button>
              <button onClick={event => { event.currentTarget.dataset.pop = ""; if (isSaved) void askUnheart(product.id, product.title).then(sure => { if (sure) onToggleSaved(); }); else onToggleSaved(); }} aria-pressed={isSaved} aria-label={t(isSaved ? "product.removeSaved" : "product.save", { name: product.title })} className="pressable grid size-10 place-items-center rounded-full bg-white shadow-[0_2px_10px_rgba(10,40,90,.14)] hover:bg-[#f0f2f5] hover:text-[#e61c38]"><Heart className={`size-[18px] ${isSaved ? "fill-[#e61c38] text-[#e61c38]" : "text-[#0a285a]"}`} /></button>
              <button onClick={() => onZoom()} aria-label={t("product.openViewer")} className="pressable grid size-10 place-items-center rounded-full bg-white text-[#0a285a] hover:bg-[#f0f2f5] shadow-[0_2px_10px_rgba(10,40,90,.14)] hover:text-[#a44a2b]"><ZoomIn className="size-[18px]" /></button>
            </div>

            {/* "Find similar" (3.1.6: visual search "also from any product
                page"): words on it, not a bare icon, because nobody guesses
                what a magnifier on a photo of the thing they are already
                looking at would do. Not over a video, whose controls are there. */}
            {isVideo ? null : (
              <button
                type="button"
                onClick={onFindSimilar}
                disabled={findingSimilar}
                aria-busy={findingSimilar}
                className="pressable pointer-events-auto absolute bottom-3 end-3 inline-flex h-10 items-center gap-1.5 rounded-full bg-white px-3.5 text-[#0a285a] shadow-[0_2px_10px_rgba(10,40,90,.14)] hover:bg-[#f0f2f5] disabled:opacity-80"
              >
                {findingSimilar ? <Loader2 className="size-4 animate-spin" aria-hidden /> : <ScanSearch className="size-4" aria-hidden />}
                {t("product.findSimilar")}
              </button>
            )}

            {hasMultipleImages ? <>
              {/* Both directions on touch. The rail is the only other way back,
                  and on a phone it is a scrolled strip rather than a full list. */}
              <button onClick={() => onChangeImage("previous")} aria-label={t("product.prevImage")} className={`${arrow} start-3 sm:hidden`}><ChevronLeft className="size-6 rtl:-scale-x-100" strokeWidth={2.3} /></button>
              <button onClick={() => onChangeImage("next")} aria-label={t("product.nextImage")} className={`${arrow} end-3`}><ChevronRight className="size-6 rtl:-scale-x-100" strokeWidth={2.3} /></button>
            </> : null}
          </div>

          {lens && image ? (
            <div
              aria-hidden
              className="pointer-events-none absolute start-[calc(100%+1rem)] top-0 z-30 hidden overflow-hidden rounded-[1.25rem] border border-[#e2e5eb] bg-white bg-no-repeat shadow-[0_18px_50px_rgba(10,40,90,.18)] lg:block"
              style={{
                width: LENS_PANE_WIDTH,
                height: lens.paneHeight,
                backgroundImage: `url("${image.url}")`,
                /* Pixels off the picture's own size, so the zoomed copy keeps
                   its aspect ratio. As a percentage this resolved against the
                   pane and stretched each axis to fit it. */
                backgroundSize: `${lens.bgWidth}px ${lens.bgHeight}px`,
                backgroundPosition: `${lens.bgX}px ${lens.bgY}px`,
              }}
            />
          ) : null}
        </div>
      </div>

      {hasMultipleImages ? <p className="mt-3 text-[12px] font-semibold ink-muted">{t(canHover ? "product.galleryHintHover" : "product.galleryHintTouch")}</p> : null}
    </div>
  );
}
