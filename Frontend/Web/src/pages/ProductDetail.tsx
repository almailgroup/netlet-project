import { BUTTON_PRIMARY, Breadcrumbs, PageBody, PageHeading } from "@/components/layout/Page";
import { PhoneActionBar } from "@/components/layout/PhoneActionBar";
import { useBeyondScreen } from "@/hooks/useBeyondScreen";
import { useMediaQuery } from "@/hooks/useMediaQuery";
import { useStickyFoot } from "@/hooks/useStickyFoot";
import { usePageChrome } from "@/components/layout/StorefrontShell";
import { briefFor } from "@shared/commerce/assistant";
import { useCart } from "@/contexts/CartContext";
import { useCatalog, useProductByHandle } from "@/hooks/useCatalog";
import { SizeGuide } from "@/components/product/SizeGuide";
import { TryOn } from "@/components/product/TryOn";
import { SubscribePanel } from "@/components/product/SubscribePanel";
import { PriceOfferPanel } from "@/components/product/PriceOfferPanel";
import { ProductInfo } from "@/components/product/ProductInfo";
import { ProductCatalogues } from "@/components/product/ProductCatalogues";
import { DeliverySpeedLine } from "@/components/product/DeliverySpeedLine";
import { UnitPrice } from "@/components/product/UnitPrice";
import { QuantityPriceBlock } from "@/components/product/QuantityPrice";
import { PayWith } from "@/components/product/PayWith";
import { AvailabilityLine, buyLabelFor } from "@/components/product/Availability";
import { AddonPicker } from "@/components/product/AddonPicker";
import { BundleOffer } from "@/components/product/BundleOffer";
import { useCustomer } from "@/contexts/CustomerContext";
import { Thumb } from "@/components/product/Thumb";
import { QuantityStepper } from "@/components/cart/QuantityStepper";
import { PREVIEW_TONE } from "@/lib/purchaseStyle";
import { useOverlay } from "@/hooks/useOverlay";
import { useSecondClick, type OpeningClick } from "@/hooks/useSecondClick";
import { clampPan, MAX_ZOOM, panAbout, panToPoint, TAP_ZOOM, wheelZoom, type Point, type ZoomStart } from "@/lib/zoomMath";
import { SITE_URL, usePageMeta } from "@/hooks/usePageMeta";
import { breadcrumbJsonLd, privatePageMeta, productJsonLd, productMeta } from "@shared/seo";
import { trpc } from "@/lib/trpc";
import { sendOnce } from "@/lib/pressGate";
import { canUseGalleryKeyboard, galleryIndex, galleryOf } from "@shared/commerce/gallery";
import {
  isExpressEligible,
  productStars,
  savingsPercent,
  merchantWarranty,
  specifications,
} from "@shared/commerce/productDetail";
import { useReturnWindow } from "@/hooks/useReturnWindow";
import { relatedProducts } from "@shared/commerce/related";
import { descriptionBlocks } from "@shared/commerce/productDetail";
import { EMPTY_FILTERS, categorySlug, searchPath, searchWithTerm } from "@shared/commerce/browse";
import { categoryMessageKey } from "@/content/homeLayout";
import { MAX_LINE_QUANTITY, type Product } from "@shared/commerce/types";
import { lineCeiling, roomFor } from "@shared/commerce/typedQuantity";
import { priceForQuantity } from "@shared/commerce/quantityPrice";
import { visibleBadges } from "@shared/inventory/vendorHealth";
import { StarRow } from "@/components/ui/StarRow";
import { ArrowLeft, BadgeCheck, ChevronLeft, ChevronRight, Heart, ListTree, Loader2, PackageOpen, Play, Recycle, RotateCcw, RotateCw, ScanSearch, Share2, ShieldCheck, ShoppingBag, Tag, Truck, Wallet, Wrench, X, Zap, ZoomIn, ZoomOut } from "lucide-react";
import { isRefurbished } from "@shared/commerce/condition";
import { REFURBISHED_PATH } from "@/lib/refurbished";
import { Suspense, useEffect, useMemo, useRef, useState, type CSSProperties, type ReactNode } from "react";
import { rememberViewed } from "@/lib/recentlyViewed";
import { useCountView } from "@/hooks/useCountView";
import { lazyPage } from "@/lib/lazyPage";
import { whenIdle } from "@/lib/idle";
import { Later } from "@/components/layout/Later";

/*
 * What a shopper reaches after deciding — the photos full screen, the preview
 * of another product, the assistant, what goes with it and the reviews — is
 * fetched apart from the page, so the first download is the buy box and
 * nothing it does not draw. Each is drawn the frame after the page (`Later`),
 * or when it is opened.
 */
const ZoomViewer = lazyPage(async () => ({ default: (await import("@/components/product/ZoomViewer")).ZoomViewer }));
const ProductReviews = lazyPage(async () => ({ default: (await import("@/components/product/ProductReviews")).ProductReviews }));
const BoughtTogether = lazyPage(async () => ({ default: (await import("@/components/product/BoughtTogether")).BoughtTogether }));
const ProductAssistant = lazyPage(async () => ({ default: (await import("@/components/product/ProductAssistant")).ProductAssistant }));
const QuickView = lazyPage(async () => ({ default: (await import("@/components/product/QuickView")).QuickView }));
/* Asked for beside the page rather than when each is first drawn, so the
   sections that follow the buy box are already here when it has painted. */
const AFTER_THE_BUY_BOX = [ZoomViewer, ProductReviews, BoughtTogether, ProductAssistant, QuickView];
import { Link, useLocation, useRoute } from "wouter";
import { toast } from "sonner";
import { useMoney, useTranslation, type Translate } from "@/hooks/useTranslation";
import { ProductCard, shareProduct } from "@/components/product/ProductCard";
import { rememberProductLink } from "@/lib/referral";
import { failedToLoad } from "@/lib/queryState";
import { useMemberCode } from "@/hooks/useMemberCode";
import { ShareAndEarn } from "@/components/product/ShareAndEarn";
import { FrequentButton } from "@/components/product/FrequentButton";
import { VariantPicker, imageIndexForVariant } from "@/components/product/VariantPicker";
import { FollowProduct } from "@/components/product/FollowProduct";
import { StockReminder } from "@/components/product/StockReminder";
import type { MessageKey } from "@shared/i18n/dictionary";
import { useFeature } from "@/hooks/useFeature";
import { useMembership } from "@/hooks/useMembership";
import { useAskRemoveFromCart, useAskUnheart } from "@/components/ui/ConfirmRemoval";

/**
 * NetLet's delivery terms, not per-product data — the same six rows the
 * storefront promises on every item. The Express row only appears for products
 * the merchant has actually tagged for it.
 */
type PolicyRow = { icon: typeof Truck; title: MessageKey; body: MessageKey };

/*
 * Three panels, not one.
 *
 * Returns and buyer protection used to sit at the bottom of the shipping list,
 * which is where a shopper looking for "what if it breaks" never thinks to
 * look — shipping answers "when does it arrive". They are separate questions
 * and they get separate tabs.
 */
const SHIPPING_POLICY = [
  { icon: Truck, title: "shipping.standard.title", body: "shipping.standard.body" },
  { icon: Tag, title: "shipping.charges.title", body: "shipping.charges.body" },
  { icon: Wallet, title: "shipping.payment.title", body: "shipping.payment.body" },
] as const satisfies readonly PolicyRow[];

const WARRANTY_POLICY = [
  { icon: ShieldCheck, title: "shipping.protection.title", body: "shipping.protection.body" },
  { icon: Wrench, title: "warranty.claim.title", body: "warranty.claim.body" },
] as const satisfies readonly PolicyRow[];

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

/** How far one arrow press moves a zoomed picture, in px. */
const PAN_STEP = 60;

type ViewerProps = {
  product: Product;
  selectedImageIndex: number;
  onClose: () => void;
  onSelectImage: (index: number) => void;
  onChangeImage: (direction: "previous" | "next") => void;
  /** The click that opened the photos, when one did: a second click soon after zooms into that spot. */
  zoomFrom?: OpeningClick | null;
};

/**
 * The product's photos, opened from the product page: a press on the photo,
 * the magnifier, or "+N" on the rail.
 *
 * Two shapes, one at a time (`useMediaQuery`, never both with one hidden). A
 * wide screen keeps the grid beside a large stage with step zoom. Below `lg`
 * it is `PhotoSheet` — every photo large, one under another, and a press on
 * one opens it full screen to pinch and pan (`ZoomViewer`), on the owner's
 * word: a phone's stage with two small zoom buttons was a desk's viewer
 * squeezed onto a screen a thumb works.
 */
function ImageLightbox(props: ViewerProps) {
  const wide = useMediaQuery("(min-width: 1024px)");
  return wide ? <WideImageViewer {...props} /> : <PhotoSheet {...props} />;
}

/**
 * A phone's "Images": every photo of the product, the width of the screen and
 * square, one under another, opening at the one the shopper was looking at.
 * Square frames, so a photo further up that has not loaded yet cannot push
 * the one on screen down when it does. A video plays where it is; a photo is
 * a button that opens it full screen, and closing that comes back here with
 * the same photo in view and focus on it.
 */
function PhotoSheet({ product, selectedImageIndex, onClose, onSelectImage, zoomFrom }: ViewerProps) {
  const { t } = useTranslation();
  useOverlay(true, onClose);
  const closeButton = useRef<HTMLButtonElement>(null);
  const list = useRef<HTMLUListElement>(null);
  const [full, setFull] = useState(false);
  /* Double-clicked on the product page (a mouse in a narrow window): the
     second click lands on this list, and opens the photo full screen already
     zoomed into the spot the first one pressed, rather than picking whichever
     photo of the list was under the pointer. */
  const [zoomStart, setZoomStart] = useState<ZoomStart | null>(null);
  useSecondClick(zoomFrom, (event, from) => {
    if (galleryOf(product)[selectedImageIndex]?.kind === "video") return;
    setZoomStart({ x: from.x, y: from.y, client: { x: event.clientX, y: event.clientY } });
    setFull(true);
  });
  const media = galleryOf(product);
  useEffect(() => {
    closeButton.current?.focus();
    list.current?.children[selectedImageIndex]?.scrollIntoView({ block: "start", behavior: "instant" });
    /* Once, on opening: the list does not follow the main photo afterwards. */
  }, []);
  /* Back from full screen, the photo last looked at is the one in view and
     the one with focus — it may not be the one pressed, if the shopper swiped
     along. Said here rather than left to the viewer's own return of focus,
     because a phone does not focus a button it taps, so what the viewer saw
     focused when it opened was not the photo. */
  const wasFull = useRef(false);
  useEffect(() => {
    if (full) { wasFull.current = true; return; }
    if (!wasFull.current) return;
    const row = list.current?.children[selectedImageIndex];
    row?.scrollIntoView({ block: "nearest", behavior: "instant" });
    row?.querySelector<HTMLElement>("button, video")?.focus({ preventScroll: true });
  }, [full]);

  return (
    <div className="fixed inset-0 z-[90] flex flex-col bg-[#f7f7f5]" role="dialog" aria-modal="true" aria-label={t("product.allImages", { name: product.title })}>
      <div className="flex items-center justify-between gap-3 border-b border-[#e6e9ef] bg-white px-4 pt-[max(0.75rem,env(safe-area-inset-top))] pb-3">
        <div className="min-w-0">
          <h2 className="text-lg font-extrabold text-[#0a285a]">{t("product.images")}</h2>
          <p dir="auto" className="truncate text-[13px] ink-muted">{product.title}</p>
        </div>
        <button ref={closeButton} type="button" onClick={onClose} aria-label={t("product.closeViewer")} className="grid size-11 shrink-0 place-items-center rounded-full text-[#404553] hover:bg-[#0a285a]/[.06]">
          <X className="size-6" aria-hidden />
        </button>
      </div>
      <div className="min-h-0 flex-1 overflow-y-auto overscroll-contain px-4 pt-3 pb-[max(1rem,env(safe-area-inset-bottom))]">
        <p className="mb-3 text-[13px] font-semibold ink-muted">{t("product.photosHint")}</p>
        <ul ref={list} className="space-y-3">
          {media.map((item, index) => (
            <li key={`${item.url}-${index}`} className="scroll-mt-3">
              {item.kind === "video" ? (
                <div className="overflow-hidden rounded-2xl border border-[#e2e5eb] bg-white">
                  <video src={item.url} poster={item.posterUrl ?? undefined} controls playsInline preload="metadata" aria-label={item.altText ?? product.title} className="aspect-square w-full bg-black object-contain" />
                </div>
              ) : (
                <button
                  type="button"
                  onClick={() => { onSelectImage(index); setFull(true); }}
                  aria-label={t("product.openPhoto", { index: index + 1, total: media.length })}
                  className="relative block aspect-square w-full cursor-zoom-in overflow-hidden rounded-2xl border border-[#e2e5eb] bg-white p-4"
                >
                  <Thumb src={item.url} alt={item.altText ?? product.title} eager={index === selectedImageIndex} draggable={false} className="size-full object-contain" />
                  <span aria-hidden className="absolute bottom-2.5 end-2.5 flex items-center gap-1.5 rounded-full bg-[#0a285a]/85 px-2.5 py-1 text-[12px] font-bold text-white">
                    <ZoomIn className="size-3.5" />
                    <bdi dir="ltr">{index + 1} / {media.length}</bdi>
                  </span>
                </button>
              )}
            </li>
          ))}
        </ul>
      </div>
      {full ? (
        <Suspense fallback={null}>
          <ZoomViewer items={media} index={selectedImageIndex} title={product.title} start={zoomStart} onIndex={onSelectImage} onClose={() => { setFull(false); setZoomStart(null); }} />
        </Suspense>
      ) : null}
    </div>
  );
}

/**
 * Full-screen viewer: every image as a grid on the left, the selected one large
 * on the right, with step zoom. This is the "inspect it properly" surface — the
 * hover lens is for a glance, this is for deciding.
 */
function WideImageViewer({ product, selectedImageIndex, onClose, onSelectImage, onChangeImage, zoomFrom }: ViewerProps) {
  const { direction, t } = useTranslation();
  const closeButton = useRef<HTMLButtonElement | null>(null);
  /*
   * The full-screen viewer is a modal, so it owes what every other one here
   * does. It had re-derived exactly one of the three: Escape closed it, the
   * page behind went on scrolling, and closing dropped the keyboard on
   * `<body>` — the shopper tabbing back through the whole header to reach the
   * product they were looking at, which is the failure `useOverlay`'s own
   * comment describes.
   *
   * The order of these two matters and is why focus is moved here rather than
   * with `autoFocus`. Effects in one component run in the order they are
   * declared, so `useOverlay` reads `document.activeElement` — still the button
   * that opened this — before anything moves it. React applies `autoFocus`
   * during the commit, which is earlier than either, so the opener it recorded
   * was this dialog's own close button and there was nothing to go back to.
   */
  useOverlay(true, onClose);
  useEffect(() => closeButton.current?.focus(), []);
  /* The same list the gallery indexes into, or "image 4" would mean two
     different things on the two surfaces the moment a video is in the set. */
  const media = galleryOf(product);
  const image = media[selectedImageIndex] ?? media[0];
  const isVideo = image?.kind === "video";
  const hasMultipleImages = media.length > 1;
  const swipeStart = useRef<{ x: number; y: number } | null>(null);
  /* A mouse is told what it can do (double-click, the wheel); a finger is
     not, since neither is a finger's. */
  const mouse = useMediaQuery("(hover: hover) and (pointer: fine)");

  /*
   * Zooming and panning a picture.
   *
   * `scale()` does not change an element's layout size, so the stage had
   * nothing to scroll and the magnified image simply hung off the edges with
   * no way to reach them: you could enlarge a rug and never see its corner.
   * The offset is carried in the same transform as the scale, and **clamped to
   * the overflow** (`clampPan`) — a picture can be moved exactly as far as it
   * hangs over the stage and not one pixel further, so a drag never ends with
   * an empty white square and nothing to drag back.
   *
   * **A double click or the wheel zooms about the pointer**, on the owner's
   * word ("double clicking will zoom on the image, and then you can control
   * the zoom by the mouse scroll wheel"): the point of the picture under the
   * pointer stays under it (`panAbout`), as the phone's pinch does, where the
   * buttons zoom about the middle. The view is read from a ref as well as
   * drawn from state, because a trackpad's wheel sends its next turn before
   * React has drawn the last, and a turn read off a scale one frame old jumps.
   */
  const stageRef = useRef<HTMLDivElement>(null);
  const frameRef = useRef<HTMLDivElement>(null);
  const [view, setView] = useState<{ scale: number; pan: Point }>({ scale: 1, pan: { x: 0, y: 0 } });
  const live = useRef(view);
  /* How the next change moves: a button or a double click glides, the wheel
     follows the turn closely, and a drag is not eased at all. */
  const [motion, setMotion] = useState<"glide" | "wheel">("glide");
  const show = (next: { scale: number; pan: Point }, how: "glide" | "wheel" = "glide") => {
    live.current = next;
    setView(next);
    setMotion(how);
  };
  const { scale, pan } = view;
  const [dragging, setDragging] = useState(false);
  const dragFrom = useRef<{ x: number; y: number; pan: Point } | null>(null);
  /** Whether there is anything to move: a video is played, not panned. */
  const zoomable = scale > 1 && !isVideo;
  const [zoomedOnce, setZoomedOnce] = useState(false);
  useEffect(() => { if (scale > 1) setZoomedOnce(true); }, [scale]);

  const sizes = () => ({
    stage: { width: stageRef.current?.clientWidth ?? 0, height: stageRef.current?.clientHeight ?? 0 },
    photo: { width: frameRef.current?.offsetWidth ?? 0, height: frameRef.current?.offsetHeight ?? 0 },
  });
  /** A point on the screen, measured from the stage's centre. */
  const fromCentre = (x: number, y: number): Point => {
    const box = stageRef.current?.getBoundingClientRect();
    if (!box) return { x: 0, y: 0 };
    return { x: x - (box.left + box.width / 2), y: y - (box.top + box.height / 2) };
  };
  /*
   * Every zoom re-clamps, because the limits shrink with the scale: an image
   * pushed into its corner at 3x and then zoomed back to 1.5x would otherwise
   * stay off-centre with a band of white beside it.
   */
  const settle = (nextScale: number, nextPan: Point, how: "glide" | "wheel" = "glide") => {
    const bounded = Math.min(MAX_ZOOM, Math.max(1, nextScale));
    const { stage, photo } = sizes();
    show({ scale: bounded, pan: bounded === 1 ? { x: 0, y: 0 } : clampPan(nextPan, bounded, photo, stage) }, how);
  };
  const zoomAt = (to: number, at: Point = { x: 0, y: 0 }, how: "glide" | "wheel" = "glide") => {
    const now = live.current;
    const bounded = Math.min(MAX_ZOOM, Math.max(1, to));
    settle(bounded, panAbout(at, now.pan, now.scale, bounded), how);
  };

  // A new image at 3x, or held in the corner the last one was dragged to,
  // would drop the shopper somewhere they did not ask to be.
  useEffect(() => { show({ scale: 1, pan: { x: 0, y: 0 } }); }, [selectedImageIndex]);

  /*
   * The wheel, on a listener of the stage's own: React's is passive, so it
   * cannot keep the turn from scrolling whatever is behind. Not over a video,
   * which is played rather than looked into.
   */
  const onWheel = useRef<(event: WheelEvent) => void>(() => {});
  onWheel.current = (event: WheelEvent) => {
    if (isVideo || (event.target as HTMLElement).closest("button, video")) return;
    event.preventDefault();
    const to = wheelZoom(live.current.scale, event, stageRef.current?.clientHeight ?? 800);
    if (to === live.current.scale) return;
    zoomAt(to, fromCentre(event.clientX, event.clientY), "wheel");
  };
  useEffect(() => {
    const stage = stageRef.current;
    if (!stage) return;
    const wheel = (event: WheelEvent) => onWheel.current(event);
    stage.addEventListener("wheel", wheel, { passive: false });
    return () => stage.removeEventListener("wheel", wheel);
  }, []);

  /* A double click goes to `TAP_ZOOM` at the spot, and from any zoom back to
     the whole picture, as a double tap does on a phone. */
  const zoomByDoubleClick = (event: React.MouseEvent<HTMLDivElement>) => {
    if (isVideo || (event.target as HTMLElement).closest("button, a, input, video")) return;
    if (live.current.scale > 1) settle(1, { x: 0, y: 0 });
    else zoomAt(TAP_ZOOM, fromCentre(event.clientX, event.clientY));
  };

  /*
   * Double-clicked on the product page: the first click opened this, and the
   * second lands here. The spot clicked there, as a fraction of the photo, is
   * put under the pointer here, or in the middle when the pointer is off the
   * stage (over the grid of photos), and the picture is zoomed to `TAP_ZOOM`.
   * Once the picture has a size — it is the photo the page already drew, so
   * that is at once or a frame or two later.
   */
  useSecondClick(zoomFrom, (event, from) => {
    if (isVideo) return;
    let tries = 0;
    const zoomIn = () => {
      const { photo } = sizes();
      if (!photo.width || !photo.height) {
        if (tries++ < 30) requestAnimationFrame(zoomIn);
        return;
      }
      const box = stageRef.current?.getBoundingClientRect();
      const inside = box && event.clientX >= box.left && event.clientX <= box.right && event.clientY >= box.top && event.clientY <= box.bottom;
      const at = inside ? fromCentre(event.clientX, event.clientY) : { x: 0, y: 0 };
      settle(TAP_ZOOM, panToPoint(from, photo, TAP_ZOOM, at));
    };
    zoomIn();
  });

  const startDrag = (event: React.PointerEvent<HTMLDivElement>) => {
    /*
     * Not on a control. The zoom, the arrows and the player all sit inside the
     * stage, and capturing the pointer on their press retargets the click to
     * the stage — so zooming back out stopped working the moment you had
     * zoomed in, which is the only time anybody wants it. Found by pressing the
     * button, not by reading the handler.
     */
    if ((event.target as HTMLElement).closest("button, a, input, video")) return;
    swipeStart.current = { x: event.clientX, y: event.clientY };
    // A secondary button is a context menu, not a drag.
    if (event.button !== 0 && event.pointerType === "mouse") return;
    if (live.current.scale <= 1 || isVideo) return;
    dragFrom.current = { x: event.clientX, y: event.clientY, pan: live.current.pan };
    setDragging(true);
    /* Captured, so a drag that runs off the window still ends here rather than
       leaving the picture stuck to the cursor. */
    event.currentTarget.setPointerCapture(event.pointerId);
  };

  const moveDrag = (event: React.PointerEvent<HTMLDivElement>) => {
    const from = dragFrom.current;
    if (!from) return;
    const { stage, photo } = sizes();
    const at = live.current.scale;
    show({ scale: at, pan: clampPan({ x: from.pan.x + (event.clientX - from.x), y: from.pan.y + (event.clientY - from.y) }, at, photo, stage) });
  };

  const endDrag = (event: React.PointerEvent<HTMLDivElement>) => {
    if (dragFrom.current) {
      dragFrom.current = null;
      setDragging(false);
      if (event.currentTarget.hasPointerCapture(event.pointerId)) {
        event.currentTarget.releasePointerCapture(event.pointerId);
      }
    }
    endSwipe(event);
  };

  const endSwipe = (event: React.PointerEvent<HTMLDivElement>) => {
    const start = swipeStart.current;
    swipeStart.current = null;
    // Only while un-zoomed: past 1x a drag pans the picture instead.
    if (!start || !hasMultipleImages || live.current.scale > 1) return;
    const travelled = event.clientX - start.x;
    if (Math.abs(travelled) < SWIPE_THRESHOLD || Math.abs(travelled) < Math.abs(event.clientY - start.y)) return;
    onChangeImage(swipeDirection(travelled, direction));
  };

  /*
   * The same zoom and pan from a keyboard.
   *
   * A region a mouse can drag and a keyboard cannot reach has no way to see
   * the far side of the picture without a pointer — the argument the finance
   * panel's scrolling tables already make. The press is stopped from
   * propagating so the page's own arrow handler does not also change the
   * image underneath the shopper.
   */
  const panByKey = (event: React.KeyboardEvent<HTMLDivElement>) => {
    if (!isVideo && (event.key === "+" || event.key === "=")) { event.preventDefault(); zoomAt(live.current.scale + 0.5); return; }
    if (!isVideo && event.key === "-") { event.preventDefault(); zoomAt(live.current.scale - 0.5); return; }
    const now = live.current;
    if (now.scale <= 1) return;
    const step = { ArrowLeft: [PAN_STEP, 0], ArrowRight: [-PAN_STEP, 0], ArrowUp: [0, PAN_STEP], ArrowDown: [0, -PAN_STEP] }[event.key];
    if (!step) return;
    event.preventDefault();
    event.stopPropagation();
    const { stage, photo } = sizes();
    show({ scale: now.scale, pan: clampPan({ x: now.pan.x + step[0], y: now.pan.y + step[1] }, now.scale, photo, stage) });
  };

  return (
    <div className="fixed inset-0 z-[90] flex flex-col bg-white" role="dialog" aria-modal="true" aria-label={t("product.allImages", { name: product.title })}>
      <div className="flex items-start justify-between px-6 pt-5">
        <div>
          <h2 className="border-b-2 border-[#0a285a] pb-2 text-lg font-extrabold text-[#0a285a]">{t("product.images")}</h2>
        </div>
        <button ref={closeButton} onClick={onClose} aria-label={t("product.closeViewer")} className="pressable grid size-10 place-items-center rounded-full text-[#404553] hover:bg-[#0a285a]/[.06]"><X className="size-6" /></button>
      </div>

      {/* On a phone the grid used to sit above the image, so opening the viewer
          showed nine thumbnails and the photo 460px down the scroll. The image
          comes first there; the desktop keeps the grid on the left. */}
      <div className="flex min-h-0 flex-1 flex-col gap-5 overflow-y-auto px-4 pb-6 pt-4 sm:px-6 lg:flex-row lg:gap-6 lg:overflow-hidden">
        <div className="order-2 grid h-fit shrink-0 grid-cols-4 gap-2.5 sm:grid-cols-5 lg:order-1 lg:w-[400px] lg:grid-cols-3 lg:gap-3">
          {media.map((item, index) => (
            <button
              key={`${item.url}-${index}`}
              onClick={() => onSelectImage(index)}
              aria-label={t(item.kind === "video" ? "product.showVideo" : "product.showImage", { index: index + 1, total: media.length })}
              aria-current={selectedImageIndex === index}
              className={`pressable relative aspect-square overflow-hidden rounded-xl border-2 bg-white p-1 ${selectedImageIndex === index ? "border-[#0a285a]" : "border-[#e2e5eb] hover:border-[#aac0da]"}`}
            >
              <Thumb src={item.kind === "video" ? (item.posterUrl ?? undefined) : item.url} alt="" className="size-full object-contain" icon={item.kind === "video" ? <Play className="size-5 text-[#536b8c]" /> : undefined} />
              {item.kind === "video" ? (
                <span aria-hidden className="absolute inset-0 m-auto grid size-7 place-items-center rounded-full bg-[#0a285a]/85 text-white">
                  <Play className="size-3.5 fill-current" />
                </span>
              ) : null}
            </button>
          ))}
        </div>

        <div
          ref={stageRef}
          /* Focusable and named, so the pan is reachable without a pointer. */
          tabIndex={0}
          role="group"
          aria-label={t("product.imageStage")}
          onPointerDown={startDrag}
          onPointerMove={moveDrag}
          onPointerUp={endDrag}
          onPointerCancel={(event) => { swipeStart.current = null; endDrag(event); }}
          onKeyDown={panByKey}
          onDoubleClick={zoomByDoubleClick}
          /* `touch-none` only once there is something to pan: at 1x the browser
             still owns the vertical scroll and the swipe between images.
             `select-none`, or a double click selects the words over the
             picture as well as zooming it. */
          className={`relative order-1 flex min-h-[46vh] flex-1 select-none items-center justify-center overflow-hidden outline-none lg:order-2 lg:min-h-[320px] ${
            zoomable ? (dragging ? "cursor-grabbing touch-none" : "cursor-grab touch-none") : isVideo ? "touch-pan-y" : "cursor-zoom-in touch-pan-y"
          }`}
        >
          {/* The frame carries the transform and is measured for the clamp:
              its layout size is the picture's own, which `scale()` leaves
              alone. */}
          <div
            ref={frameRef}
            className="flex max-h-full max-w-full"
            style={{
              transform: `translate(${pan.x}px, ${pan.y}px) scale(${scale})`,
              /* No easing while a finger or a cursor is on it: a 200ms
                 transition on every pointer move is a picture that lags
                 behind the hand moving it. The wheel is eased a little, so a
                 mouse's notches read as one zoom rather than steps, and
                 little enough that a trackpad's stream keeps up. */
              transition: dragging ? "none" : motion === "wheel" ? "transform 90ms ease-out" : "transform 200ms ease-out",
            }}
          >
            {isVideo ? (
              /* The browser's own player, as on the product page — the viewer
                 used to hand a video URL to an `<img>`, so opening one full
                 screen showed the broken-picture fallback. */
              <video
                src={image?.url}
                poster={image?.posterUrl ?? undefined}
                controls
                playsInline
                preload="metadata"
                className="max-h-full max-w-full object-contain"
              />
            ) : (
              /* Not natively draggable: the browser's own image drag would
                 take the gesture and leave a ghost trailing off the stage. */
              <Thumb src={image?.url} alt={image?.altText ?? product.title} priority draggable={false} className="max-h-full max-w-full object-contain" />
            )}
          </div>
          <div className="absolute end-2 top-2 flex flex-col gap-2">
            <button onClick={() => zoomAt(scale <= 1 ? TAP_ZOOM : scale + 0.5)} disabled={scale >= MAX_ZOOM || isVideo} aria-label={t("product.zoomIn")} className="pressable grid size-10 place-items-center rounded-full bg-white text-[#0a285a] hover:bg-[#f0f2f5] shadow-[0_2px_10px_rgba(10,40,90,.16)] disabled:opacity-35"><ZoomIn className="size-5" /></button>
            <button onClick={() => zoomAt(scale - 0.5)} disabled={scale <= 1 || isVideo} aria-label={t("product.zoomOut")} className="pressable grid size-10 place-items-center rounded-full bg-white text-[#0a285a] hover:bg-[#f0f2f5] shadow-[0_2px_10px_rgba(10,40,90,.16)] disabled:opacity-35"><ZoomOut className="size-5" /></button>
          </div>
          {/* Said only while it applies: a hint that is always on screen is
              one nobody reads by the third product. A mouse is told about the
              double click and the wheel until it has zoomed once, and how to
              move and come back out while zoomed; a finger, how to move. */}
          {zoomable ? (
            <p className="pointer-events-none absolute start-2 top-2 rounded-full bg-[#0a285a]/85 px-3 py-1 text-[12px] font-bold text-white">
              {t(mouse ? "product.zoomDragMouse" : "product.dragToPan")}
            </p>
          ) : mouse && !isVideo && !zoomedOnce ? (
            <p className="pointer-events-none absolute start-2 top-2 rounded-full bg-[#0a285a]/85 px-3 py-1 text-[12px] font-bold text-white">
              {t("product.zoomHintMouse")}
            </p>
          ) : null}
          {hasMultipleImages ? <>
            <button onClick={() => onChangeImage("previous")} aria-label={t("product.prevImage")} className="pressable absolute start-2 top-1/2 grid size-11 -translate-y-1/2 place-items-center rounded-full bg-white text-[#0a285a] shadow-[0_2px_10px_rgba(10,40,90,.16)] hover:bg-[#f0f2f5]"><ChevronLeft className="size-6 rtl:-scale-x-100" /></button>
            <button onClick={() => onChangeImage("next")} aria-label={t("product.nextImage")} className="pressable absolute end-2 top-1/2 grid size-11 -translate-y-1/2 place-items-center rounded-full bg-white text-[#0a285a] shadow-[0_2px_10px_rgba(10,40,90,.16)] hover:bg-[#f0f2f5]"><ChevronRight className="size-6 rtl:-scale-x-100" /></button>
            <span className="pointer-events-none absolute bottom-2 left-1/2 -translate-x-1/2 rounded-full bg-[#0a285a]/85 px-3 py-1 text-[12px] font-bold text-white" aria-live="polite"><span dir="ltr">{selectedImageIndex + 1} / {media.length}</span></span>
          </> : null}
        </div>
      </div>
    </div>
  );
}

/**
 * Gallery: a thumbnail rail down the left, the current view large beside it,
 * the inspection tools stacked over its top-right corner, and a magnifier that
 * opens beside the panel on hover.
 *
 * The lens is pointer-driven and mouse-only. It is keyed off a
 * `(hover: hover) and (pointer: fine)` query rather than a width breakpoint,
 * because a touch device cannot hover — a panel that appears on tap and then
 * cannot be dismissed is worse than no panel — and a small laptop can.
 */
/** Horizontal travel, in px, that counts as a swipe rather than a tap. */
const SWIPE_THRESHOLD = 45;

/**
 * Where a click on the product page's photo landed, as a fraction of the
 * picture drawn — not of its box, which letterboxes it — and when, for the
 * viewer it opens to zoom into if a second click follows. Nothing for a press
 * with no point of its own (the keyboard's, whose `detail` is 0) or one off
 * the picture.
 */
function clickOnPhoto(event: React.MouseEvent<HTMLElement>): OpeningClick | undefined {
  if (event.detail < 1) return undefined;
  const picture = event.currentTarget.querySelector("img")?.getBoundingClientRect();
  if (!picture || picture.width < 1 || picture.height < 1) return undefined;
  const x = (event.clientX - picture.left) / picture.width;
  const y = (event.clientY - picture.top) / picture.height;
  if (x < 0 || x > 1 || y < 0 || y > 1) return undefined;
  return { x, y, at: performance.now() };
}

/**
 * Which image a horizontal drag asks for.
 *
 * A swipe means "pull the next one into view", and in Arabic the rail runs the
 * other way — dragging left there is asking for the previous image, not the
 * next one.
 */
function swipeDirection(travelled: number, direction: "ltr" | "rtl"): "previous" | "next" {
  const forward = direction === "rtl" ? travelled > 0 : travelled < 0;
  return forward ? "next" : "previous";
}

/**
 * Gallery.
 *
 * Desktop keeps the rail down the left with the view large beside it. Below
 * `sm` that arrangement does not survive: a 72px rail out of a 390px screen
 * left the product 274px wide, so the rail moves under the image and the stage
 * takes the full width. Order is swapped with CSS rather than by rendering
 * twice, so there is one rail with one selected state.
 *
 * Touch gets what touch expects — a swipe, both arrows, and a counter, since
 * a vertical rail scrolled out of view is the only other clue that image four
 * of nine is showing. The hover magnifier stays mouse-only.
 */
/** How far under the top of the screen the photo column sticks while it fits: the header's height. */
const GALLERY_STICK_TOP = 150;

/**
 * The photo column on a wide screen: sticky beside the buy box, with the
 * assistant under the photo. It was the photo alone, stuck at the header's
 * foot; with the assistant in it the column can be taller than the screen, and
 * stuck there its box would be off the bottom for as long as the buy box
 * scrolled. `useStickyFoot` sticks it at the header's foot while it fits and
 * otherwise with its foot just above the bottom of the screen.
 */
function GalleryColumn({ children }: { children: ReactNode }) {
  const ref = useRef<HTMLDivElement>(null);
  const top = useStickyFoot(ref, GALLERY_STICK_TOP);
  return (
    <div ref={ref} style={{ "--gallery-top": `${top}px` } as CSSProperties} className="min-w-0 lg:sticky lg:top-[var(--gallery-top)] lg:z-20 lg:self-start">
      {children}
    </div>
  );
}

function ProductGallery({ product, selectedImageIndex, onSelectImage, onChangeImage, onZoom, onShare, onToggleSaved, isSaved, onFindSimilar, findingSimilar }: {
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

  // Keep the selected thumbnail in view as the image changes, however it
  // changed — the rail scrolls in both axes depending on the breakpoint.
  const railRef = useRef<HTMLDivElement>(null);
  useEffect(() => {
    const selected = railRef.current?.querySelector('[aria-current="true"]');
    selected?.scrollIntoView({ block: "nearest", inline: "nearest" });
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
   *    The box is `p-6` and the image is `object-contain`, so a tall-ish photo
   *    in a wide box is letterboxed — and the fraction was taken across the
   *    whole box including that empty margin. At the centre it looked nearly
   *    right; at the edges it was off by the width of the letterbox, which is
   *    exactly what a shopper notices.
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
  const trackLens = (event: React.PointerEvent<HTMLDivElement>) => {
    if (!canHover || !image) return setLens(null);

    /* The element, not a ref on `Thumb`: a broken image renders a `<span>`
       fallback instead, and there is nothing to magnify about that. */
    const picture = event.currentTarget.querySelector("img");
    if (!picture) return setLens(null);

    const box = event.currentTarget.getBoundingClientRect();
    const rect = picture.getBoundingClientRect();
    if (rect.width < 1 || rect.height < 1) return setLens(null);

    /* `getBoundingClientRect` measures the border box, but an absolutely
       positioned child is placed against the padding box — so the stage's 1px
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

  const swiped = useRef(false);
  const endSwipe = (event: React.PointerEvent<HTMLDivElement>) => {
    const start = swipeStart.current;
    swipeStart.current = null;
    swiped.current = false;
    if (!start || !hasMultipleImages) return;
    const travelled = event.clientX - start.x;
    // Ignore a mostly-vertical drag: that is the page being scrolled.
    if (Math.abs(travelled) < SWIPE_THRESHOLD || Math.abs(travelled) < Math.abs(event.clientY - start.y)) return;
    swiped.current = true;
    onChangeImage(swipeDirection(travelled, direction));
  };
  /*
   * A press on the photo opens the photos, on the owner's word — on a phone,
   * the list of every one, each a press from full screen. On the click, never
   * the finger lifting: a phone sends its click after the lift, so opening on
   * the lift put the list under the finger first and the click opened
   * whichever photo landed there. Not after a swipe, and not on a video,
   * whose own controls take the press.
   */
  const openFromPress = (event: React.MouseEvent<HTMLDivElement>) => {
    if (swiped.current) { swiped.current = false; return; }
    if (isVideo || (event.target as HTMLElement).closest("video")) return;
    onZoom(clickOnPhoto(event));
  };

  const arrow = "pressable absolute top-1/2 grid size-10 -translate-y-1/2 place-items-center rounded-full bg-white text-[#0a285a] shadow-[0_2px_12px_rgba(10,40,90,.18)] sm:size-11";

  return (
    <div className="min-w-0">
      <div className="flex min-w-0 flex-col gap-3 sm:flex-row">
        {hasMultipleImages ? (
          <div
            ref={railRef}
            className="hide-scrollbar order-2 flex w-full min-w-0 shrink-0 gap-2.5 overflow-auto sm:order-1 sm:max-h-[460px] sm:w-[72px] sm:flex-col"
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

        <div className="relative order-1 min-w-0 flex-1 sm:order-2">
          <div
            onPointerMove={trackLens}
            onPointerLeave={() => { setLens(null); swipeStart.current = null; }}
            onPointerDown={(event) => { swipeStart.current = { x: event.clientX, y: event.clientY }; }}
            onPointerUp={endSwipe}
            onPointerCancel={() => { swipeStart.current = null; }}
            onClick={openFromPress}
            className={`relative flex h-[340px] touch-pan-y items-center justify-center overflow-hidden rounded-[1.25rem] border border-[#e2e5eb] bg-white p-5 sm:h-[460px] sm:p-6 ${isVideo ? "" : "cursor-zoom-in"}`}
          >
            {isVideo ? (
              /* `controls` rather than a bespoke player: the browser's own is
                 keyboard-operable, captioned-capable and familiar, and a
                 hand-rolled one would have to earn all three back. No autoplay
                 — sound starting by itself on a product page is the reason
                 people mute tabs. `preload="metadata"` fetches the duration
                 and not the clip, since most shoppers never press play. */
              <video
                key={image.url}
                src={image.url}
                poster={image.posterUrl ?? undefined}
                controls
                playsInline
                preload="metadata"
                aria-label={image.altText ?? product.title}
                className="max-h-full max-w-full rounded-lg object-contain"
              />
            ) : (
              <Thumb
                src={image?.url}
                alt={image?.altText ?? product.title}
                priority
                draggable={false}
                className="max-h-full max-w-full object-contain"
                icon={<PackageOpen className="size-24 text-[#e2e5f1]" />}
              />
            )}
            {lens && image && !isVideo ? (
              /* Physical `left`/`top`, deliberately: these are measured from
                 `getBoundingClientRect`, which is physical in both directions,
                 so a logical property here would mirror a number that has
                 already accounted for the mirroring. */
              <span
                aria-hidden
                className="pointer-events-none absolute rounded-sg border-2 border-[#0a285a]/35 bg-[#0a285a]/8"
                style={{ left: lens.left, top: lens.top, width: lens.width, height: lens.height }}
              />
            ) : null}
            {hasMultipleImages ? (
              <span className="pointer-events-none absolute bottom-3 start-3 rounded-full bg-[#0a285a]/85 px-2.5 py-1 text-[12px] font-bold text-white" aria-live="polite">
                <span dir="ltr">{selectedImageIndex + 1} / {media.length}</span>
              </span>
            ) : null}
          </div>

          <div className="absolute end-3 top-3 flex flex-col gap-2">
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
              className="pressable absolute bottom-3 end-3 inline-flex h-10 items-center gap-1.5 rounded-full bg-white px-3.5 text-[#0a285a] shadow-[0_2px_10px_rgba(10,40,90,.14)] hover:bg-[#f0f2f5] disabled:opacity-80"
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

/**
 * The seller's trust badges, beside their name.
 *
 * `visibleBadges` filters rather than trusting the payload: an unknown badge
 * would otherwise render as a raw key, and a shopper reading "topSeller" in a
 * pill learns nothing and sees a bug.
 */
function VendorBadges({ badges }: { badges: string[] }) {
  const { t } = useTranslation();
  const shown = visibleBadges(badges);
  if (!shown.length) return null;
  return (
    <span className="flex flex-wrap items-center gap-1.5">
      {shown.map(badge => (
        <span
          key={badge}
          className="rounded-full bg-[#eaf1fb] px-2 py-0.5 text-[11px] font-extrabold text-[#0a285a]"
        >
          {t(`badge.${badge}` as MessageKey)}
        </span>
      ))}
    </span>
  );
}

function StarRating({ value, scaleMax, count }: { value: number; scaleMax: number; count: number | null }) {
  const { t } = useTranslation();
  const label = count === null
    ? t("product.ratingAria", { value, max: scaleMax })
    : t("product.ratingAriaCount", { value, max: scaleMax, count });
  return (
    <div role="img" className="mt-3 flex items-center gap-2 text-sm" aria-label={label}>
      <StarRow value={value} scaleMax={scaleMax} size={16} />
      <strong aria-hidden className="font-extrabold text-[#1f2229]">{value.toFixed(1)}</strong>
      {count === null ? null : <span aria-hidden className="ink-muted">({count === 1 ? t("product.reviewOne") : t("product.reviews", { count })})</span>}
    </div>
  );
}

/** A seller's description, with their dashed lines drawn as a list (`descriptionBlocks`). */
function DescriptionText({ text }: { text: string }) {
  return (
    <div dir="auto" className="space-y-3 text-sm leading-7 text-[#404553]">
      {descriptionBlocks(text).map((block, index) =>
        block.kind === "paragraph" ? (
          <p key={index} className="whitespace-pre-line">{block.text}</p>
        ) : (
          <ul key={index} className="list-disc space-y-1 ps-5 marker:text-[#0a285a]/40">
            {block.items.map((item, itemIndex) => (
              <li key={itemIndex}>
                {item.label ? <strong className="font-semibold text-[#1f2229]">{item.label}: </strong> : null}
                {item.text}
              </li>
            ))}
          </ul>
        ),
      )}
    </div>
  );
}

function SpecificationsPanel({ product, t, arabic }: { product: Product; t: Translate; arabic: boolean }) {
  const { rows, text } = specifications(product, { arabic });
  if (!rows.length && !text) return <p className="text-sm leading-7 ink-muted">{t("product.noSpecs")}</p>;
  return (
    <div className="space-y-3">
      {rows.length ? (
        <dl className="space-y-2.5">
          {rows.map((row) => (
            <div key={row.label} dir="auto" className="text-sm leading-6">
              <dt className="inline font-bold text-[#1f2229]">{row.label}: </dt>
              <dd className="inline text-[#404553]">{row.value}</dd>
            </div>
          ))}
        </dl>
      ) : null}
      {text ? <DescriptionText text={text} /> : null}
    </div>
  );
}

/**
 * One row of a policy list. The three panels differ in content, not in shape.
 */
function PolicyRows({ rows, t }: { rows: readonly PolicyRow[]; t: Translate }) {
  return (
    <div className="flex flex-col gap-4">
      {rows.map((row) => (
        <div key={row.title} className="flex items-start gap-3.5">
          <span className="grid size-[34px] shrink-0 place-items-center rounded-[10px] border border-[#0a285a]/12 bg-[#0a285a]/8 text-[#0a285a]"><row.icon className="size-4" /></span>
          <div>
            <strong className="block text-sm font-bold text-[#1f2229]">{t(row.title)}</strong>
            <span className="text-[13px] leading-[1.55] text-[#404553]">{t(row.body)}</span>
          </div>
        </div>
      ))}
    </div>
  );
}

/**
 * What the seller promised, and what NetLet covers regardless.
 *
 * The merchant's own term leads when there is one, shown as they typed it and
 * attributed to them — "12 months" from a seller and NetLet's buyer protection
 * are different promises from different parties, and merging them into one
 * sentence would leave a shopper unable to tell who they are owed by. When the
 * seller recorded nothing the panel says exactly that rather than inventing a
 * default, which is the same rule the store-details page follows: report what
 * is absent instead of guessing at it.
 */
function WarrantyPanel({ product, t }: { product: Product; t: Translate }) {
  const stated = merchantWarranty(product.attributes);
  return (
    <div className="flex flex-col gap-4">
      <div className="flex items-start gap-3.5">
        <span className="grid size-[34px] shrink-0 place-items-center rounded-[10px] border border-[#0a285a]/12 bg-[#0a285a]/8 text-[#0a285a]"><ShieldCheck className="size-4" /></span>
        <div>
          <strong className="block text-sm font-bold text-[#1f2229]">{t("warranty.seller.title")}</strong>
          {stated
            ? <span dir="auto" className="block text-[13px] leading-[1.55] text-[#404553]">{t("warranty.seller.stated", { value: stated })}</span>
            : <span className="block text-[13px] leading-[1.55] text-[#404553]">{t("warranty.seller.none")}</span>}
        </div>
      </div>
      <PolicyRows rows={WARRANTY_POLICY} t={t} />
    </div>
  );
}

/**
 * The refund window, taken from the constant the server enforces.
 *
 * `RETURN_WINDOW_DAYS` is the same number `Shared/commerce/returns.ts` uses to
 * decide whether a return is actually open, so the page cannot promise a
 * fortnight while the API refuses on day eight. The old copy spelled "14 days"
 * into both dictionaries, which meant the policy lived in three places and two
 * of them were prose.
 */
function ReturnsPanel({ t }: { t: Translate }) {
  const days = useReturnWindow();
  return (
    <div className="flex flex-col gap-4">
      <div className="flex items-start gap-3.5">
        <span className="grid size-[34px] shrink-0 place-items-center rounded-[10px] border border-[#0a285a]/12 bg-[#0a285a]/8 text-[#0a285a]"><RotateCcw className="size-4" /></span>
        <div>
          <strong className="block text-sm font-bold text-[#1f2229]">{t("shipping.returns.title")}</strong>
          <span className="text-[13px] leading-[1.55] text-[#404553]">{t("returns.window.body", { days })}</span>
        </div>
      </div>
      <PolicyRows rows={RETURNS_POLICY} t={t} />
    </div>
  );
}

const RETURNS_POLICY = [
  { icon: PackageOpen, title: "returns.condition.title", body: "returns.condition.body" },
  { icon: Wallet, title: "returns.refund.title", body: "returns.refund.body" },
] as const satisfies readonly PolicyRow[];

function ShippingPolicyPanel({ express, t }: { express: boolean; t: Translate }) {
  const rows = express
    ? [{ icon: Zap, title: "product.expressTitle", body: "shipping.express.body" } as const, ...SHIPPING_POLICY]
    : SHIPPING_POLICY;
  return <PolicyRows rows={rows} t={t} />;
}

/** The values a product's variants carry on one option axis. */
function sizesOn(product: Product, axis: string): string[] {
  return [...new Set(product.variants.flatMap(variant => variant.selectedOptions.filter(option => option.name === axis).map(option => option.value)))];
}

/**
 * The variant to pick for a size: the one matching the current choice on
 * every other axis — the same colour in the new size — and in stock if one is.
 */
function variantForSize(product: Product, axis: string, size: string, current: Product["variants"][number] | undefined) {
  const others = (current?.selectedOptions ?? []).filter(option => option.name !== axis);
  const matches = product.variants.filter(variant =>
    variant.selectedOptions.some(option => option.name === axis && option.value.toLowerCase() === size.toLowerCase()));
  const sameOthers = matches.filter(variant => others.every(other => variant.selectedOptions.some(option => option.name === other.name && option.value === other.value)));
  const pool = sameOthers.length ? sameOthers : matches;
  return pool.find(variant => variant.availableForSale) ?? pool[0];
}

export default function ProductDetail() {
  const [, params] = useRoute("/products/:handle");
  const [, navigate] = useLocation();
  const handle = params?.handle ?? "";
  const productQuery = useProductByHandle(handle);
  const { data: product, isLoading } = productQuery;
  /* Nothing to show and the read failed — never a refresh that failed behind
     a product already on screen (`failedToLoad`). */
  const loadFailed = failedToLoad(productQuery);
  /* Opened, so the home page's "Previously viewed" and the picks can count it — on this device alone. */
  useEffect(() => {
    if (product?.id) rememberViewed(product.id);
  }, [product?.id]);
  /* And counted for its store: a view, the channel and where it was opened from — never who. */
  useCountView(product?.id);
  const { data: catalog = [] } = useCatalog(24);
  /* A refurbished product's related shelf is the refurbished section's, never the new shop's. */
  const { data: refurbishedShelf = [] } = useCatalog(24, { refurbished: true, enabled: Boolean(product && isRefurbished(product)) });
  const { addItem, cart, openCart, updateQuantity, removeItem, chooseOnly } = useCart();
  const askRemove = useAskRemoveFromCart();
  const { heartedIds, toggleSaved, deliveryZone } = useCustomer();
  /* A member of the affiliate programme shares this page with their code on it (3.1.14, 3.7). */
  const memberCode = useMemberCode();
  const { direction, t, tError, locale, isArabic: isArabicPage } = useTranslation();
  /* "Find similar": the server reads this product's photo and title and
     names the kind of thing, and the page searches its department for it —
     or opens the department alone when no model could read them. */
  const similar = trpc.search.similar.useMutation({
    onSuccess: reply => {
      if (reply.kind === "query") {
        navigate(reply.department ? `/category/${reply.department}${searchWithTerm(EMPTY_FILTERS, reply.query)}` : searchPath(reply.query));
      } else {
        navigate(`/category/${reply.department ?? "all"}`);
      }
    },
    onError: error => toast.error(tError(error.message)),
  });
  const deliveryArea = deliveryZone ? (isArabicPage ? deliveryZone.labelAr : deliveryZone.label) : null;
  /* Both are switchable (2.3); the server refuses either way, this only stops offering it. */
  const offersOn = useFeature("priceOffers");
  const money = useMoney();
  const [selectedVariantId, setSelectedVariantId] = useState("");
  const [selectedImageIndex, setSelectedImageIndex] = useState(0);
  const [zoomOpen, setZoomOpen] = useState(false);
  /* Where the click that opened the photos landed, so its double click zooms there. */
  const [zoomFrom, setZoomFrom] = useState<OpeningClick | null>(null);
  const [quantity, setQuantity] = useState(1);
  /* Nothing ticked by default (3.1.2): a pre-ticked warranty is how somebody
     pays for what they did not ask for and did not notice. */
  const [chosenAddons, setChosenAddons] = useState<string[]>([]);
  /* The phone's buy bar appears once the page's own buttons have scrolled away
     above the screen — never while they are in view, never before reaching
     them (`useBeyondScreen`, the rule the cart and checkout bars share). */
  const [buyRef, buyPassed] = useBeyondScreen("top");
  /* Where the product assistant goes: under the photo from `lg`, after the
     buy buttons below it. */
  const wide = useMediaQuery("(min-width: 1024px)");
  /* The department row marks the product's own department, and the shop
     assistant answers about this product — its public listing, nothing else. */
  const assistantProduct = useMemo(() => (product ? { key: product.id, brief: briefFor(product), image: product.images[0]?.url ?? null } : null), [product]);
  usePageChrome({ activeDepartment: product?.productType ?? null, assistantProduct });
  useEffect(() => whenIdle(() => { for (const part of AFTER_THE_BUY_BOX) void part.preload(); }), []);

  // Built before the loading and error returns below, because a hook cannot be
  // called conditionally. While the product is in flight the page describes
  // itself as loading rather than inheriting the last product's title.
  usePageMeta(
    product ? productMeta(product, SITE_URL) : privatePageMeta(t("admin.loading")),
    product ? [productJsonLd(product, SITE_URL), breadcrumbJsonLd(product, SITE_URL)] : undefined,
  );

  /* Arrived through somebody's product link: remember it against this product
     until checkout, which sends it so the line can earn them (3.1.14). */
  useEffect(() => {
    if (product?.id) rememberProductLink(product.id, window.location.search);
  }, [product?.id]);

  useEffect(() => {
    setSelectedVariantId(product?.variants[0]?.id ?? "");
    setSelectedImageIndex(0);
    setZoomOpen(false);
    setQuantity(1);
  }, [product?.id]);

  useEffect(() => {
    /* The gallery, not the photographs: with a video in the set these two
       differ by one, and the arrows would wrap short of the clip. */
    const imageCount = product ? galleryOf(product).length : 0;
    if (imageCount <= 1) return;
    const handleKeyDown = (event: KeyboardEvent) => {
      if (event.altKey || event.ctrlKey || event.metaKey || !canUseGalleryKeyboard(event.target)) return;
      if (event.key !== "ArrowLeft" && event.key !== "ArrowRight") return;
      event.preventDefault();
      // The arrow that means "onward" is the one pointing the way the page
      // reads, so in Arabic the left arrow advances.
      const onward = direction === "rtl" ? "ArrowLeft" : "ArrowRight";
      setSelectedImageIndex(current => galleryIndex(current, imageCount, event.key === onward ? "next" : "previous"));
    };
    window.addEventListener("keydown", handleKeyDown);
    return () => window.removeEventListener("keydown", handleKeyDown);
  }, [direction, product?.id, product?.media.length, product?.images.length]);

  const selectedVariant = product?.variants.find(variant => variant.id === selectedVariantId) ?? product?.variants[0];
  /* What the bag already holds of this option, in every line of it, and so
     what is left to add: the stepper stops there, and a quantity chosen for
     another option is held to it. It offered ninety-nine whatever the shelf
     held, and checkout then refused what the page had suggested. */
  const inBag = selectedVariant ? (cart?.items ?? []).filter(item => item.variantId === selectedVariant.id).reduce((total, item) => total + item.quantity, 0) : 0;
  const room = roomFor(selectedVariant?.maxQuantity ?? MAX_LINE_QUANTITY, inBag);
  useEffect(() => { setQuantity(current => Math.min(current, room)); }, [room]);
  /*
   * Once this option is in the bag as a plain line (no extras, no set), the
   * stepper *is* that line, on the owner's word ("you cannot remove that
   * product when you tap on the − icon"): it showed "how many more", stuck at
   * one, so a product added from a card could not be taken out from its own
   * page. A press changes the bag at once, the minus is the bin at one (the
   * bag's rule), Add to cart becomes View cart and Buy now goes straight to
   * checkout with the line — the card's own rule (`CardAction`). Ticking an
   * extra makes a different line, so the stepper goes back to "how many".
   */
  const plainLine = selectedVariant && chosenAddons.length === 0
    ? cart?.items.find(item => item.variantId === selectedVariant.id && !item.addons?.length && !item.bundleName) ?? null
    : null;
  const lineMax = plainLine ? lineCeiling(plainLine, cart?.items ?? [plainLine]) : 0;
  const changeLine = (next: number) => {
    if (!plainLine) return;
    const failed = () => toast.error(t("cart.updateFailed"));
    /* The bin at one and a typed zero ask first, on the owner's word. */
    if (next <= 0) void askRemove(product?.title ?? plainLine.productTitle).then(sure => (sure ? removeItem(plainLine.lineId) : undefined)).catch(failed);
    else if (next !== plainLine.quantity) void updateQuantity(plainLine.lineId, next).catch(failed);
  };
  const related = useMemo(() => product ? relatedProducts(product, isRefurbished(product) ? refurbishedShelf : catalog) : [], [catalog, refurbishedShelf, product]);
  const isSaved = product ? heartedIds.includes(product.id) : false;
  const [quickProduct, setQuickProduct] = useState<Product | null>(null);
  /* Kept mounted once used, so the preview can play its way out (`usePresence`). */
  const [quickUsed, setQuickUsed] = useState(false);
  if (quickProduct && !quickUsed) setQuickUsed(true);
  /* Before any early return, like every hook. */
  const { member } = useMembership();
  const galleryImageCount = product ? galleryOf(product).length : 0;

  const changeImage = (direction: "previous" | "next") => setSelectedImageIndex(current => galleryIndex(current, galleryImageCount, direction));

  /**
   * Choosing a variant shows it. A colour control that does not change the
   * picture is asking the shopper to take the colour on trust, which is the
   * one thing the picture is there for.
   */
  const chooseVariant = (variant: { id: string }) => {
    setSelectedVariantId(variant.id);
    const next = imageIndexForVariant(product!, product!.variants.find(entry => entry.id === variant.id));
    if (next !== null) setSelectedImageIndex(next);
  };
  /* The bag drawer opening is the confirmation, and the header's count hops:
     the "added to your cart" toast that said it a third time is gone, on the
     owner's word. A failure still says so. */
  const addToCart = async () => {
    if (!product || !selectedVariant?.availableForSale) return;
    /* The drawer opens on the line drawn ahead; only a refusal waits to be said. */
    try {
      await addItem(selectedVariant.id, quantity, { addonIds: chosenAddons, product });
    } catch {
      toast.error(t("cart.addFailed"));
    }
  };
  /*
   * Buy now (3.2.9): the same choice as Add to cart sent to the other
   * destination — the bag is skipped, not the basket. The bag drawer is not
   * revealed on the way past, and the move is in-app rather than a reload, so
   * the press lands on checkout with the item already in it.
   */
  const buyNow = async () => {
    /* In the bag already: checkout with the line as it is, adding nothing —
       and that line alone, not the rest of the bag (`cartChoice.ts`). */
    if (plainLine) {
      chooseOnly([plainLine.lineId]);
      navigate("/checkout");
      return;
    }
    if (!product || !selectedVariant?.availableForSale) return;
    /* A line with extras is a new line, chosen by being new; a plain one may
       be added onto the variant's line already in the bag. */
    chooseOnly([], chosenAddons.length ? undefined : selectedVariant.id);
    const added = addItem(selectedVariant.id, quantity, { reveal: false, addonIds: chosenAddons, product });
    navigate("/checkout");
    try {
      await added;
    } catch {
      toast.error(t("cart.buyFailed"));
    }
  };
  const buyCount = plainLine ? plainLine.quantity : quantity;
  const addLabel = plainLine ? t("product.viewCart") : t(buyLabelFor(selectedVariant));
  const buyLabel = t(buyCount > 1 ? "product.buyNowCount" : "product.buyNow", { count: String(buyCount) });
  // The cart drawer lives on the home route, and `isOpen` is held in the cart
  // context above the router — so opening it before navigating carries across.

  /* Under the shop's own header, which stays: only the page waits. Rarely
     seen — a card's shelf already holds the product (`useProductByHandle`). */
  if (isLoading) return (
    <PageBody>
      <div className="animate-pulse" aria-hidden>
        <div className="h-4 w-48 rounded bg-[#e9edf3]" />
        <div className="mt-5 grid gap-6 lg:grid-cols-2 lg:gap-8">
          <div className="aspect-square rounded-2xl bg-[#e9edf3]" />
          <div className="space-y-4 pt-4">
            <div className="h-4 w-28 rounded-2xl bg-[#e9edf3]" />
            <div className="h-9 w-4/5 rounded-2xl bg-[#e9edf3]" />
            <div className="h-7 w-32 rounded-2xl bg-[#e9edf3]" />
            <div className="h-12 rounded-2xl bg-[#e9edf3]" />
            <div className="h-12 rounded-2xl bg-[#e9edf3]" />
          </div>
        </div>
      </div>
    </PageBody>
  );

  /* The read failed: say that, with another try — never "not found", which is
     a claim about the shop when the fault is the connection. */
  if (!product && loadFailed) return (
    <PageBody>
      <PageHeading title={t("product.loadFailed")} note={t("common.loadFailedNote")} />
      <button type="button" onClick={() => void productQuery.refetch()} className={BUTTON_PRIMARY}>
        <RotateCw className="size-4" aria-hidden />{t("home.refreshCatalog")}
      </button>
    </PageBody>
  );

  if (!product) return (
    <PageBody>
      <PageHeading title={t("product.notFound")} note={t("product.notFoundNote")} />
      <Link href="/" className={BUTTON_PRIMARY}><ArrowLeft className="size-4 rtl:-scale-x-100" aria-hidden />{t("product.backToNetlet")}</Link>
    </PageBody>
  );

  const rating = productStars(product);
  const express = isExpressEligible(product);
  const price = selectedVariant?.price ?? product.priceRange.min;
  const compareAtPrice = selectedVariant?.compareAtPrice ?? null;
  const savings = savingsPercent(price, compareAtPrice);
  /* The total for what the stepper says — the bag's line once it is one —
     with the extras ticked, each priced per unit as the bag charges them. */
  const extras = (product.addons ?? []).filter(addon => chosenAddons.includes(addon.id)).map(addon => addon.price);
  const quote = priceForQuantity({ price, compareAt: compareAtPrice, quantity: buyCount, extras, measure: selectedVariant?.measure });
  const memberQuote = member && selectedVariant?.memberPrice
    ? priceForQuantity({ price: selectedVariant.memberPrice, quantity: buyCount, extras })
    : null;
  const inStock = Boolean(selectedVariant?.availableForSale);
  /* Nothing of it can be bought: the page's one action is the reminder. */
  const soldOut = !product.variants.some(variant => variant.availableForSale) && !plainLine;


  return (
    <>
      <PageBody>
        <Breadcrumbs
          trail={[
            ...(product.productType ? [{
              label: categoryMessageKey(product.productType) ? t(categoryMessageKey(product.productType)!) : product.productType,
              href: `/category/${categorySlug(product.productType)}`,
            }] : []),
            { label: product.title },
          ]}
        />

        <section className="mt-2 grid gap-6 lg:grid-cols-2 lg:gap-8">
          <GalleryColumn>
            <ProductGallery product={product} selectedImageIndex={selectedImageIndex} onSelectImage={setSelectedImageIndex} onChangeImage={changeImage} onZoom={(at) => { setZoomFrom(at ?? null); setZoomOpen(true); }} onShare={() => void shareProduct(product, t, memberCode)} onToggleSaved={() => toggleSaved(product.id)} isSaved={isSaved} onFindSimilar={() => sendOnce(similar, { productId: product.id, locale })} findingSimilar={similar.isPending} />
            {/* Under the photo, where somebody looking at the thing wonders
                about it — on a wide screen. A phone draws it after the buy
                buttons instead (below), so it never pushes the price and Add
                to cart off the first screen. One place at a time. */}
            {wide ? (
              <Later reserve={0}>
                <Suspense fallback={null}><ProductAssistant product={product} className="mt-5" /></Suspense>
              </Later>
            ) : null}
          </GalleryColumn>

          {/* `min-w-0`, because a grid item's minimum is its content's: the
              tab strip below, when it scrolled sideways inside itself on a
              phone, still propped this column open by its full width, and
              every product page scrolled sideways — 120px in Arabic, 176px
              in English. A phone draws sections there now; the rule stays
              for whatever is next to be wider than its column. */}
          <div className="min-w-0 rounded-[1.5rem] border border-[#d5dfeb] bg-white p-6 shadow-[0_8px_32px_rgba(10,40,90,.05)] sm:p-7">
            {product.vendor ? (
              <div className="flex flex-wrap items-center gap-2">
                {/* The store's own page, where its other products, its delivery
                    terms and its reviews are. */}
                {product.vendorSlug ? (
                  <Link href={`/stores/${encodeURIComponent(product.vendorSlug)}`} className="min-w-0 text-xs font-bold ink-accent hover:underline">
                    <bdi>{t("browse.soldBy", { name: product.vendor })}</bdi>
                  </Link>
                ) : (
                  <p dir="auto" className="min-w-0 text-xs font-bold ink-muted">{product.vendor}</p>
                )}
                <VendorBadges badges={product.vendorBadges} />
              </div>
            ) : null}
            {selectedVariant?.sku ? <p className="mt-3 text-sm font-medium ink-muted">{t("product.sku")}: <span dir="ltr" className="ink-muted">{selectedVariant.sku}</span></p> : null}
            {product.productType ? <p className="mt-2 text-sm font-medium ink-muted">{t("product.category")}: <span className="ink-muted">{categoryMessageKey(product.productType) ? t(categoryMessageKey(product.productType)!) : product.productType}</span></p> : null}

            <h1 dir="auto" className="mt-2 text-[26px] leading-[1.3] font-extrabold tracking-[-.02em] text-[#1f2229]">{product.title}</h1>

            {rating ? <StarRating value={rating.value} scaleMax={rating.scaleMax} count={rating.count} /> : null}

            {/* Sold refurbished: said where the product is named, with what it
                means and the way to the rest of the section. The seller's own
                description says this one's condition. */}
            {isRefurbished(product) ? (
              <div className="mt-4 rounded-2xl border border-[#d7e7df] bg-[#f1f8f4] px-4 py-3 text-[#1f4d36]">
                <p className="inline-flex items-center gap-1.5 text-[13px] font-extrabold">
                  <Recycle className="size-4" aria-hidden />{t("refurbished.badge")}
                </p>
                <p className="mt-1 text-[14px] leading-6">{t("refurbished.productNote")}</p>
                <Link href={REFURBISHED_PATH} className="mt-1 inline-block text-[13px] font-bold underline underline-offset-4">{t("refurbished.seeAll")}</Link>
              </div>
            ) : null}

            {express ? <p className="mt-4 inline-flex items-center gap-1.5 rounded-full bg-[#f2683a] px-3 py-1 text-xs font-bold text-[#0a285a]"><Zap className="size-3.5 fill-current" />{t("product.expressTitle")}</p> : null}

            {/* The total for the quantity chosen, extras ticked included, and
                the price of one under it, on the owner's word. */}
            <QuantityPriceBlock quote={quote} savings={savings} tone="page" className="mt-5" />

            {/* A member's price (4.1), shown only to a member: a price somebody
                is told about and cannot have is not one to show them. The bag
                and checkout charge it through the same rule. */}
            {member && selectedVariant?.memberPrice ? (
              <p className="mt-2 inline-flex items-center gap-2 rounded-full bg-[#e7edf5] px-3 py-1 text-[13px] font-extrabold text-[#0a285a]">
                <BadgeCheck className="size-4" aria-hidden />
                {memberQuote && memberQuote.quantity > 1
                  ? t("membership.yourPriceFor", { total: money(memberQuote.total), price: money(memberQuote.unit) })
                  : t("membership.yourPrice", { price: money(memberQuote?.total ?? selectedVariant.memberPrice) })}
              </p>
            ) : null}

            {/* The per-kilo figure, when there is one. Nothing for a counted
                product — "per each" is the price printed twice. */}
            {selectedVariant ? <UnitPrice variant={selectedVariant} className="mt-1 text-sm" /> : null}

            {/* How the store lets its shoppers pay, on the owner's word
                (`Shared/commerce/storePayments.ts`). */}
            <PayWith methods={product.payments} className="mt-2" />

            <hr className="my-6 border-[#0a285a]/8" />

            <div className="flex flex-wrap items-center justify-between gap-3">
              {/* One component for all three answers, shared with the card and
                  Quick View so they cannot disagree about the same variant.
                  This also retired the last `#28a745` in the storefront: 3.13:1
                  on pearl, where everything else had already taken the
                  darkening to #2f5d33. */}
              <AvailabilityLine variant={selectedVariant} />
              {/* Beside availability, because "is it in stock" and "when does
                  it get here" are one question a shopper asks twice. Absent on
                  a pre-order, where the release date is the promise. */}
              {selectedVariant?.preorder
                ? null
                : <DeliverySpeedLine speed={product.deliverySpeed} provider={product.deliveryProvider} area={deliveryArea} className="mt-1.5 text-[13px]" />}
            </div>

            <VariantPicker product={product} selected={selectedVariant} onSelect={chooseVariant} />
            {/* Beside the picker it answers (3.1.20): which size is a question
                asked while choosing one. */}
            {/* The fitting and the try-on (3.1.8) side by side: two ways of
                asking "will this suit me" while choosing. Each draws itself
                only where it applies. */}
            <div className="flex flex-wrap gap-x-5">
              {product.sizeChart ? (
                <SizeGuide
                  productId={product.id}
                  chart={product.sizeChart}
                  availableSizes={sizesOn(product, product.sizeChart.axis)}
                  onChooseSize={size => {
                    const variant = variantForSize(product, product.sizeChart!.axis, size, selectedVariant);
                    if (variant) chooseVariant(variant);
                  }}
                />
              ) : null}
              <TryOn productId={product.id} title={product.title} />
            </div>

            {/* With the quantity and the buy button, because they are one
                decision about one purchase — by the time somebody has scrolled
                past the button they have bought it without the fitting. */}
            <AddonPicker addons={product.addons ?? []} chosen={chosenAddons} onChange={setChosenAddons} />

            {/* A bundle is offered where the decision is made — the page for
                one of its members — rather than on an index nobody browses. */}
            <BundleOffer variantId={selectedVariant?.id} />

            {/* The row wraps: on a 320px phone the stepper leaves 26px beside
                it, and "In your cart" stood there one word a line. The link
                asks for 88px (`basis-[5.5rem]`), so it stays beside the
                stepper where that much is left and takes the next line whole
                where it is not. */}
            <div className={`mt-6 flex-wrap items-center gap-x-3 gap-y-1 ${soldOut ? "hidden" : "flex"}`}>
              <span className="text-sm font-semibold ink-muted">{t("product.quantity")}:</span>
              {/* The shared control: the card grew the same thing, and two
                  copies is how one clamps at 1 and the other at 0. */}
              {plainLine ? (
                <QuantityStepper
                  value={plainLine.quantity}
                  onChange={next => changeLine(typeof next === "function" ? next(plainLine.quantity) : next)}
                  max={lineMax}
                  onRemove={() => changeLine(0)}
                  removeLabel={t("cart.remove", { name: product.title })}
                />
              ) : (
                <QuantityStepper value={quantity} onChange={setQuantity} max={room} />
              )}
              {/* What the bag already holds of this option, in every line of it
                  (plain, with extras, in a set): the stepper is "how many more",
                  and showing 1 beside a bag of 5 read as the bag being wrong.
                  Once the stepper is the bag's own line, it says so. */}
              {plainLine ? (
                <span className="min-w-0 flex-1 basis-[5.5rem]">
                  <button type="button" onClick={openCart} className="text-start text-[13px] font-semibold text-[#0a285a] underline underline-offset-4">
                    {t("product.inYourCartNow")}
                  </button>
                </span>
              ) : inBag > 0 ? (
                <span className="min-w-0 flex-1 basis-[5.5rem]">
                  <button type="button" onClick={openCart} className="text-start text-[13px] font-semibold text-[#0a285a] underline underline-offset-4">
                    {t(inBag === 1 ? "product.inYourCartOne" : "product.inYourCartMany", { count: inBag })}
                  </button>
                </span>
              ) : null}
            </div>

            {/* Add to cart and Buy now side by side, the preview's pair
                (`PREVIEW_TONE`) on the owner's word ("make the web product
                page match" the app): one row of 48px capsules, where two
                white buttons and a heart were stacked. The heart is on the
                photo's corner, as on the card. */}
            {soldOut ? (
              /* Sold out, the pair would be two greyed buttons saying nothing
                 can be done; the reminder is the thing that can. */
              <div ref={buyRef} className="mt-6">
                <StockReminder tone="page" productId={product.id} title={product.title} />
              </div>
            ) : (
            <div ref={buyRef} className="mt-6 flex gap-2.5">
              <button onClick={plainLine ? openCart : () => void addToCart()} disabled={!plainLine && !inStock} className={`${PREVIEW_TONE.add} flex h-12 min-w-0 flex-1 items-center justify-center gap-2 rounded-full px-3 text-[14px] font-bold disabled:cursor-not-allowed disabled:opacity-50 min-[380px]:text-[15px]`}><ShoppingBag className="hidden size-[18px] shrink-0 min-[360px]:block" aria-hidden /><span className="truncate">{addLabel}</span></button>
              <button onClick={() => void buyNow()} disabled={!plainLine && !inStock} className={`${PREVIEW_TONE.buy} flex h-12 min-w-0 flex-1 items-center justify-center gap-2 rounded-full px-3 text-[14px] font-bold disabled:cursor-not-allowed disabled:opacity-50 min-[380px]:text-[15px]`}><Zap className="hidden size-[17px] shrink-0 fill-current min-[360px]:block" aria-hidden /><span className="truncate">{buyLabel}</span></button>
            </div>
            )}

            {selectedVariant?.preorder
              ? <p className="mt-3 text-[13px] leading-5 ink-muted">{t("product.preorderNote")}</p>
              : null}

            {/* Standing orders (3.1.19), under the one-off buy: buying once is
                the ordinary act, and a schedule is the considered one. */}
            <SubscribePanel product={product} variant={selectedVariant} quantity={quantity} />

            <div className="mt-3"><FollowProduct product={product} compact /></div>

            {/* What the shopper buys again and again: this option, this many (migration 0073). */}
            <FrequentButton product={product} variant={selectedVariant} quantity={quantity} />

            {/* Below the buy buttons, not above them: the ordinary way to buy
                this is at the price on the page, and a shop that leads with
                "or haggle" has made its own price look provisional. */}
            {selectedVariant && offersOn
              ? <PriceOfferPanel variantId={selectedVariant.id} listPrice={selectedVariant.price.amount} />
              : null}

            {/* A member of the affiliate programme shares from here and earns
                on the sale (3.7); nobody else is shown it. */}
            {memberCode ? <ShareAndEarn onShare={() => void shareProduct(product, t, memberCode)} /> : null}

            {express ? <p className="mt-4 flex items-center justify-center gap-1.5 text-[12px] font-semibold ink-muted"><BadgeCheck className="size-3.5" />{t("product.expressNote")}</p> : null}

            {/* A phone's place for the assistant: after everything that buys,
                before the four policy sections it used to sit under. */}
            {wide ? null : (
              <Later reserve={0}>
                <Suspense fallback={null}><ProductAssistant product={product} className="mt-6" /></Suspense>
              </Later>
            )}

            {/* The details come after the decision, not before it. The tabs and
                the assistant sat between the price and the buttons, which put
                Quantity, Add to cart and Buy now below the fold on a laptop. */}
            <hr className="my-6 border-[#0a285a]/8" />
            <ProductInfo
              label={t("product.information")}
              resetKey={product.id}
              sections={[
                { id: "specifications", icon: ListTree, label: t("product.specifications"), panel: <SpecificationsPanel product={product} t={t} arabic={isArabicPage} /> },
                { id: "shipping", icon: Truck, label: t("product.shippingPolicy"), panel: <ShippingPolicyPanel express={express} t={t} /> },
                { id: "warranty", icon: ShieldCheck, label: t("product.warrantyPolicy"), panel: <WarrantyPanel product={product} t={t} /> },
                { id: "returns", icon: RotateCcw, label: t("product.returnsPolicy"), panel: <ReturnsPanel t={t} /> },
              ]}
            />

          </div>
        </section>

        {/* The product's catalogues, directly under the product: the maker's
            brochure, spec sheet or manual, to view or keep. Nothing when it
            has none. */}
        <ProductCatalogues productId={product.id} />

        {/*
          Complements before reviews, reviews before "keep discovering".
          Somebody on this page has largely decided: the case that goes with
          the phone is the most useful next thing, what other buyers said is
          the second, and four more products to consider instead is the least.
        */}
        <Later>
          <Suspense fallback={null}>
            <BoughtTogether
              productId={product.id}
              saved={heartedIds}
              onSave={id => toggleSaved(id)}
              onQuickView={setQuickProduct}
            />

            <div className="mt-14">
              <ProductReviews productId={product.id} productTitle={product.title} />
            </div>
          </Suspense>
        </Later>

        {/* The same card every shelf uses, and nothing at all when there is
            nothing related: a placeholder promising products "as more arrive"
            is the shop describing itself rather than selling anything. */}
        {related.length ? (
          <section aria-labelledby="related-title" className="mt-14 border-t border-[#e6e9ef] pt-10">
            <h2 id="related-title" className="text-xl font-extrabold text-[#0a285a] sm:text-2xl">{t("product.relatedTitle")}</h2>
            <ul className="mt-4 grid grid-cols-2 gap-3 sm:grid-cols-3 lg:grid-cols-4">
              {related.map(item => (
                <li key={item.id} className="min-w-0">
                  <ProductCard compact product={item} saved={heartedIds.includes(item.id)} onSave={() => toggleSaved(item.id)} onQuickView={() => setQuickProduct(item)} />
                </li>
              ))}
            </ul>
          </section>
        ) : null}
      </PageBody>
      {quickUsed ? <Suspense fallback={null}><QuickView product={quickProduct} onClose={() => setQuickProduct(null)} /></Suspense> : null}
      {zoomOpen ? <ImageLightbox product={product} selectedImageIndex={selectedImageIndex} zoomFrom={zoomFrom} onClose={() => setZoomOpen(false)} onSelectImage={setSelectedImageIndex} onChangeImage={changeImage} /> : null}
      <StickyBuyBar
        shown={buyPassed}
        name={t("product.buyBar", { name: product.title })}
        price={money(quote.total)}
        addLabel={addLabel}
        buyLabel={buyLabel}
        disabled={!plainLine && !inStock}
        onAdd={plainLine ? openCart : () => void addToCart()}
        onBuy={() => void buyNow()}
        reminder={soldOut ? <StockReminder tone="bar" productId={product.id} title={product.title} /> : null}
      />
    </>
  );
}

/**
 * The phone's buy bar. Once the page's own Add to cart and Buy now have
 * scrolled away above the screen, the price and the same two buttons float
 * over the tab bar, so somebody reading the specifications or the reviews buys
 * from where they are instead of scrolling back up for the buttons. The same
 * handlers, the same disabled state and the same labels as the buttons it
 * stands in for — the quantity and options chosen above go with it. A wide
 * screen keeps its buy box sticky beside the photos, so it never draws there.
 * Hidden, it is `inert` and out of the accessibility tree, so a keyboard or a
 * screen reader never meets two sets of the same buttons at once.
 */
function StickyBuyBar({ shown, name, price, addLabel, buyLabel, disabled, onAdd, onBuy, reminder }: {
  shown: boolean;
  name: string;
  price: string;
  addLabel: string;
  buyLabel: string;
  disabled: boolean;
  onAdd: () => void;
  onBuy: () => void;
  /** A sold-out product's reminder, in the pair's place. */
  reminder?: ReactNode;
}) {
  return (
    <PhoneActionBar shown={shown} label={name}>
      <div className="flex items-center gap-2">
        {/* Never cut: beside the Arabic buttons' longer words the price was
            "39.900 …", the currency lost to an ellipsis. Short of room it
            breaks between the figure and the currency instead (the formatter
            joins them with a non-breaking space, so that space is opened). */}
        <p className="min-w-0 flex-1 px-1.5 text-[15px] font-extrabold leading-tight text-[#0a285a] min-[360px]:px-2 min-[360px]:text-[16px]">{price.replace(/[\u00a0\u202f]/g, " ")}</p>
        {reminder ?? (<>
        <button type="button" onClick={onAdd} disabled={disabled} className={`${PREVIEW_TONE.add} flex h-11 shrink-0 items-center justify-center gap-1.5 rounded-full px-3 text-[13px] font-bold disabled:cursor-not-allowed disabled:opacity-50 min-[360px]:px-3 min-[360px]:text-[14px]`}>
          <ShoppingBag className="hidden size-4 min-[380px]:block" aria-hidden />
          {addLabel}
        </button>
        <button type="button" onClick={onBuy} disabled={disabled} className={`${PREVIEW_TONE.buy} flex h-11 shrink-0 items-center justify-center gap-1.5 rounded-full px-3 text-[13px] font-bold disabled:cursor-not-allowed disabled:opacity-50 min-[360px]:px-3 min-[360px]:text-[14px]`}>
          <Zap className="hidden size-4 fill-current min-[380px]:block" aria-hidden />
          {buyLabel}
        </button>
        </>)}
      </div>
    </PhoneActionBar>
  );
}
