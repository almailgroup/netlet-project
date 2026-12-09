/**
 * A product's catalogue, open on its page (on the owner's word: "the product
 * catalogue … should show automatically. Should be opened and shown to the
 * user"). The PDF's pages are drawn here, one at a time, at the column's
 * width and never taller than most of the screen, with the page's number and
 * a press or a swipe to the next. View and Download stay beside it for the
 * whole file.
 *
 * Drawn with pdf.js rather than the browser's own viewer in a frame: an
 * iPhone's Safari shows a framed PDF's first page as a picture and Android's
 * Chrome has no viewer to frame, so a frame would show the catalogue on a
 * computer and nothing on the phones most of the shop is used on. The legacy
 * build, because the modern one needs `Promise.withResolvers`, which an iPhone
 * before iOS 17.4 has not got.
 *
 * Nothing is fetched until the section is within a screen or so of being
 * seen — a 5 MB brochure on every product view would spend a shopper's data
 * on pages most never scroll to — and a document already opened in this tab
 * is kept for the next look (`documents`, the newest few).
 *
 * The canvas is drawn left to right on either page: a canvas's text takes the
 * element's direction, and pdf.js places each letter itself, so on the Arabic
 * page an English brochure came out with its letters spread apart — a page is
 * a picture of paper, as the map is a picture of the ground.
 */
import { useEffect, useLayoutEffect, useRef, useState } from "react";
import { ChevronLeft, ChevronRight, FileWarning, LoaderCircle } from "lucide-react";
import type { PDFDocumentProxy, RenderTask } from "pdfjs-dist/legacy/build/pdf.mjs";
import { catalogueHref, readInParts } from "@shared/inventory/productCatalogues";
import { catalogueBlob } from "@/lib/catalogueFile";
import { useTranslation } from "@/hooks/useTranslation";

type Card = { id: number; sizeBytes: number };

/** How far from the screen the section starts fetching. */
const NEAR_MARGIN = "600px 0px";
/** A page is never taller than this share of the window, so its foot and the page controls stay in sight. */
const HEIGHT_SHARE = 0.78;
/** Nor wider than this, on a wide screen, where a page the column's width would be a metre tall. */
const MAX_PAGE_WIDTH = 820;
/** A swipe this far across, and more across than down, turns the page. */
const SWIPE_PX = 48;
/** Documents kept open in this tab for the next look. */
const KEEP = 4;

let pdfjs: Promise<typeof import("pdfjs-dist/legacy/build/pdf.mjs")> | null = null;

function loadPdfjs() {
  pdfjs ??= Promise.all([
    import("pdfjs-dist/legacy/build/pdf.mjs"),
    import("pdfjs-dist/legacy/build/pdf.worker.min.mjs?url"),
  ]).then(([lib, worker]) => {
    lib.GlobalWorkerOptions.workerSrc = worker.default;
    return lib;
  });
  return pdfjs;
}

const documents = new Map<number, Promise<PDFDocumentProxy>>();

async function fileBytes(card: Card): Promise<ArrayBuffer> {
  if (readInParts(card.sizeBytes)) return (await catalogueBlob(card.id, card.sizeBytes)).arrayBuffer();
  const response = await fetch(catalogueHref(card.id), { credentials: "same-origin" });
  if (!response.ok) throw new Error(`catalogue ${card.id}: ${response.status}`);
  return response.arrayBuffer();
}

function documentFor(card: Card): Promise<PDFDocumentProxy> {
  const kept = documents.get(card.id);
  if (kept) return kept;
  const opening = (async () => {
    const [bytes, lib] = await Promise.all([fileBytes(card), loadPdfjs()]);
    /* No eval: the shop's content policy refuses it, and pdf.js draws the same without. */
    return lib.getDocument({ data: new Uint8Array(bytes), isEvalSupported: false }).promise;
  })();
  documents.set(card.id, opening);
  opening.catch(() => documents.delete(card.id));
  while (documents.size > KEEP) {
    const [oldest] = documents.keys();
    void documents.get(oldest)?.then(doc => doc.destroy()).catch(() => undefined);
    documents.delete(oldest);
  }
  return opening;
}

/** The width a page is drawn at: the column's, held under the window's height and a wide screen's limit. */
export function pageWidth(column: number, ratio: number, windowHeight: number): number {
  const byHeight = (windowHeight * HEIGHT_SHARE) / ratio;
  return Math.max(160, Math.floor(Math.min(column, MAX_PAGE_WIDTH, byHeight)));
}

export function CatalogueViewer({ card, name }: { card: Card; name: string }) {
  const { t, locale } = useTranslation();
  const frame = useRef<HTMLDivElement>(null);
  const canvas = useRef<HTMLCanvasElement>(null);
  const swipe = useRef<{ x: number; y: number } | null>(null);
  const [near, setNear] = useState(false);
  const [state, setState] = useState<"waiting" | "loading" | "ready" | "failed">("waiting");
  const [doc, setDoc] = useState<PDFDocumentProxy | null>(null);
  const [page, setPage] = useState(1);
  /* A page's height over its width; A4's until the first page says otherwise. */
  const [ratio, setRatio] = useState(Math.SQRT2);
  const [column, setColumn] = useState(0);
  const [windowHeight, setWindowHeight] = useState(() => (typeof window === "undefined" ? 900 : window.innerHeight));
  const [attempt, setAttempt] = useState(0);
  const total = doc?.numPages ?? 0;

  useEffect(() => {
    const element = frame.current;
    if (!element || near) return;
    if (typeof IntersectionObserver === "undefined") { setNear(true); return; }
    const watcher = new IntersectionObserver(entries => {
      if (entries.some(entry => entry.isIntersecting)) {
        setNear(true);
        watcher.disconnect();
      }
    }, { rootMargin: NEAR_MARGIN });
    watcher.observe(element);
    return () => watcher.disconnect();
  }, [near]);

  /* Measured before the first paint, so the page is drawn at its own size from the start. */
  useLayoutEffect(() => {
    const element = frame.current;
    if (!element) return;
    const measure = () => {
      setColumn(element.clientWidth);
      setWindowHeight(window.innerHeight);
    };
    measure();
    if (typeof ResizeObserver === "undefined") return;
    const watcher = new ResizeObserver(measure);
    watcher.observe(element);
    return () => watcher.disconnect();
  }, []);

  useEffect(() => {
    if (!near) return;
    let gone = false;
    /* Another catalogue chosen: the frame keeps the last page's size while it opens, so nothing under it moves. */
    setDoc(null);
    setState("loading");
    documentFor(card).then(
      opened => {
        if (gone) return;
        setDoc(opened);
        setPage(1);
        setState("ready");
      },
      () => { if (!gone) setState("failed"); },
    );
    return () => { gone = true; };
  }, [near, card.id, card.sizeBytes, attempt]);

  const width = pageWidth(column || 320, ratio, windowHeight);

  useEffect(() => {
    if (!doc || !canvas.current || !column) return;
    let gone = false;
    let task: RenderTask | null = null;
    void doc.getPage(page).then(pdfPage => {
      if (gone || !canvas.current) return;
      const base = pdfPage.getViewport({ scale: 1 });
      const pageRatio = base.height / base.width;
      setRatio(pageRatio);
      const drawn = pageWidth(column, pageRatio, windowHeight);
      const density = Math.min(2, window.devicePixelRatio || 1);
      const view = pdfPage.getViewport({ scale: (drawn * density) / base.width });
      const target = canvas.current;
      target.width = Math.max(1, Math.round(view.width));
      target.height = Math.max(1, Math.round(view.height));
      const context = target.getContext("2d");
      if (!context) return;
      task = pdfPage.render({ canvasContext: context, viewport: view, background: "#ffffff" });
      return task.promise;
    }).catch(() => undefined);
    return () => {
      gone = true;
      task?.cancel();
    };
  }, [doc, page, column, windowHeight]);

  const go = (to: number) => setPage(current => Math.min(Math.max(1, to), total || current));
  const rtl = locale === "ar";
  const pageWords = t("catalogue.pageOf", { page, total });

  return (
    <div ref={frame} className="min-w-0 rounded-2xl border border-[#e2e7ef] bg-[#eef1f6] p-3 sm:p-4">
      <div
        className="relative mx-auto overflow-hidden rounded-lg bg-white shadow-[0_1px_3px_rgba(10,40,90,0.12),0_8px_24px_-12px_rgba(10,40,90,0.25)] [touch-action:pan-y]"
        style={{ width, height: Math.round(width * ratio) }}
        onPointerDown={event => {
          if (event.pointerType !== "mouse") swipe.current = { x: event.clientX, y: event.clientY };
        }}
        onPointerUp={event => {
          const start = swipe.current;
          swipe.current = null;
          if (!start || total < 2) return;
          const across = event.clientX - start.x;
          if (Math.abs(across) < SWIPE_PX || Math.abs(across) < Math.abs(event.clientY - start.y)) return;
          /* A swipe toward the start turns to the next page: leftward in English, rightward in Arabic. */
          go(page + ((across < 0) !== rtl ? 1 : -1));
        }}
        onPointerCancel={() => { swipe.current = null; }}
      >
        <canvas
          ref={canvas}
          role="img"
          aria-label={state === "ready" ? t("catalogue.pagePicture", { name, page, total }) : undefined}
          aria-hidden={state === "ready" ? undefined : true}
          className={`block size-full [direction:ltr] ${state === "ready" ? "" : "invisible"}`}
        />
        {state === "waiting" || state === "loading" ? (
          <div className="absolute inset-0 grid place-items-center bg-white">
            <div className="flex flex-col items-center gap-3 px-6 text-center text-sm font-semibold text-[#536b8c]">
              <LoaderCircle className="size-7 animate-spin text-[#0a285a]" aria-hidden="true" />
              <span role="status">{t("catalogue.opening")}</span>
            </div>
          </div>
        ) : null}
        {state === "failed" ? (
          <div className="absolute inset-0 grid place-items-center bg-white p-6">
            <div className="flex max-w-xs flex-col items-center gap-3 text-center">
              <FileWarning className="size-9 text-[#536b8c]" aria-hidden="true" />
              <p className="text-sm font-semibold text-[#0a285a]">{t("catalogue.showFailed")}</p>
              <button
                type="button"
                onClick={() => setAttempt(value => value + 1)}
                className="pressable inline-flex min-h-11 items-center rounded-full border border-[#0a285a]/15 bg-white px-5 text-[#0a285a] hover:bg-[#f0f2f5]"
              >
                {t("admin.retry")}
              </button>
            </div>
          </div>
        ) : null}
      </div>
      {state === "ready" && total > 1 ? (
        <div className="mt-3 flex items-center justify-center gap-3">
          <button
            type="button"
            onClick={() => go(page - 1)}
            disabled={page <= 1}
            aria-label={t("catalogue.previousPage")}
            className="grid size-11 place-items-center rounded-full border border-[#0a285a]/15 bg-white text-[#0a285a] hover:bg-[#f0f2f5] disabled:opacity-40"
          >
            <ChevronLeft className="size-5 rtl:-scale-x-100" aria-hidden="true" />
          </button>
          <p className="min-w-28 text-center text-sm font-semibold tabular-nums text-[#0a285a]" aria-live="polite">{pageWords}</p>
          <button
            type="button"
            onClick={() => go(page + 1)}
            disabled={page >= total}
            aria-label={t("catalogue.nextPage")}
            className="grid size-11 place-items-center rounded-full border border-[#0a285a]/15 bg-white text-[#0a285a] hover:bg-[#f0f2f5] disabled:opacity-40"
          >
            <ChevronRight className="size-5 rtl:-scale-x-100" aria-hidden="true" />
          </button>
        </div>
      ) : null}
    </div>
  );
}
