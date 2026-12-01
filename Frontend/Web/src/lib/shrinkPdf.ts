/**
 * Make a PDF smaller in the browser, for a catalogue over the 5 MB a product
 * may carry (`Shared/inventory/productCatalogues.ts`) — **until it fits, on
 * the owner's word** ("if it's more than 5 MB, the system should compress it
 * to be 5 MB"). It used to stop at what its pictures alone could give: an
 * 11.4 MB brochure came out at 9.4 MB and was refused.
 *
 * **First, the pictures, the text kept as it is.** What makes a brochure
 * heavy is nearly always its photographs, so each picture stored as a JPEG,
 * or as plain 8-bit grey, colour or print colour (CMYK), is drawn on a canvas
 * at most `maxEdge` pixels on its long side and stored again as a JPEG — kept
 * only when that is smaller — and each large soft mask (a cut-out's edge) is
 * stored again at that size too. The text, the drawings and the fonts are
 * left exactly as they are, and so is any picture this cannot read safely (a
 * palette, a stencil, a decode array of its own other than print colour's
 * usual inverted one), so nothing is drawn wrongly. Tried at four strengths,
 * gentlest first, each from the original; the first that fits is kept, and
 * the later ones reach smaller pictures as well.
 *
 * **Then, if it is still over, every page as a picture** (`asPagePictures`):
 * pdf.js draws each page, which is stored as a JPEG on a page of the same
 * size, at a size worked out from what the pages came to — the first pass
 * sized from the limit and the page count, each later one corrected by what
 * the last came to, down to `MIN_PAGE_EDGE`. That fits whatever made the file
 * heavy — fonts, drawings, pictures in a form this cannot rewrite — at the
 * cost of the words no longer being text that can be selected or searched,
 * which the form says. Only a file of so many pages that each would have to
 * be smaller than `MIN_PAGE_EDGE` is still refused.
 *
 * None of it is a model's work: it runs here, and the file is sent only once
 * it fits. `pdf-lib` and pdf.js are fetched only when a file is over the
 * limit, so they cost the portal nothing otherwise.
 */
import type * as PdfLib from "pdf-lib";

type Lib = typeof PdfLib;

/** The picture passes, gentlest first: the long side, the JPEG quality, and the smallest picture worth redrawing. */
const STEPS = [
  { maxEdge: 2000, quality: 0.78, minPixels: 160_000 },
  { maxEdge: 1400, quality: 0.68, minPixels: 160_000 },
  { maxEdge: 1000, quality: 0.6, minPixels: 60_000 },
  { maxEdge: 750, quality: 0.5, minPixels: 20_000 },
] as const;

/** The smallest long side a page is drawn at: under it a catalogue's words stop being readable. */
export const MIN_PAGE_EDGE = 760;
/** The largest a page is drawn at; past it a page gains bytes and nothing anybody can see. */
const MAX_PAGE_EDGE = 2200;
/** What a page drawn as a picture is aimed at, under the limit, for the PDF's own bytes round them. */
const PAGE_HEADROOM = 0.93;
/** The most times every page is drawn again, each pass sized by the last. */
const PAGE_PASSES = 4;

export type ShrinkResult = {
  bytes: Uint8Array;
  fits: boolean;
  /** Its pages were stored as pictures: the words can no longer be selected. */
  pages: boolean;
};

/** Where it has got to, for the form to say. */
export type ShrinkProgress = { kind: "pictures" } | { kind: "pages"; done: number; total: number };

/**
 * The gentlest result that brings the file to `limit` bytes, or the smallest
 * that could be made when none does (`fits: false`). A file this cannot open
 * at all — encrypted, broken — throws.
 */
export async function shrinkPdf(original: ArrayBuffer, limit: number, onProgress?: (progress: ShrinkProgress) => void): Promise<ShrinkResult> {
  onProgress?.({ kind: "pictures" });
  let best: Uint8Array | null = null;
  for (const step of STEPS) {
    const bytes = await shrinkOnce(original, step);
    if (!best || bytes.length < best.length) best = bytes;
    if (bytes.length <= limit) return { bytes, fits: true, pages: false };
  }
  const pages = await asPagePictures(original, limit, onProgress).catch(() => null);
  if (pages && pages.length < best!.length) return { bytes: pages, fits: pages.length <= limit, pages: true };
  return { bytes: best!, fits: false, pages: false };
}

/**
 * The long side to draw every page at so that `pages` of them come to about
 * `budget` bytes, given what a pass at `edge` came to (`measured`), or —
 * before any pass — from a rough figure for a catalogue page as a JPEG.
 * Pure, for the tests.
 */
export function pageEdgeFor(budget: number, pages: number, last?: { edge: number; bytes: number }): number {
  const raw = last
    /* Bytes follow the area, so the side follows the square root. */
    ? last.edge * Math.sqrt(budget / Math.max(1, last.bytes))
    /* About a fifth of a byte a pixel, on a page about √2 tall for its width. */
    : Math.sqrt(budget / pages / (0.2 / Math.SQRT2));
  return Math.round(Math.min(MAX_PAGE_EDGE, Math.max(MIN_PAGE_EDGE, raw)));
}

/** A page's JPEG quality at a long side: a little lower as it gets smaller, so small pages are not made smaller still by size alone. */
export function pageQualityFor(edge: number): number {
  return edge >= 1600 ? 0.72 : edge >= 1200 ? 0.66 : edge >= 950 ? 0.6 : 0.55;
}

async function asPagePictures(original: ArrayBuffer, limit: number, onProgress?: (progress: ShrinkProgress) => void): Promise<Uint8Array | null> {
  const [pdfjs, worker, lib] = await Promise.all([
    import("pdfjs-dist"),
    import("pdfjs-dist/build/pdf.worker.min.mjs?url"),
    import("pdf-lib"),
  ]);
  pdfjs.GlobalWorkerOptions.workerSrc = worker.default;
  /* No eval: the portal's content policy refuses it, and pdf.js draws the same without. */
  const source = await pdfjs.getDocument({ data: new Uint8Array(original.slice(0)), isEvalSupported: false }).promise;
  try {
    const total = source.numPages;
    const budget = limit * PAGE_HEADROOM;
    let edge = pageEdgeFor(budget, total);
    let best: Uint8Array | null = null;
    let tried = new Set<number>();
    for (let pass = 0; pass < PAGE_PASSES && !tried.has(edge); pass += 1) {
      tried.add(edge);
      const quality = pageQualityFor(edge);
      const target = await lib.PDFDocument.create();
      for (let number = 1; number <= total; number += 1) {
        onProgress?.({ kind: "pages", done: number - 1, total });
        const page = await source.getPage(number);
        const points = page.getViewport({ scale: 1 });
        const scale = edge / Math.max(points.width, points.height);
        const view = page.getViewport({ scale });
        const canvas = document.createElement("canvas");
        canvas.width = Math.max(1, Math.round(view.width));
        canvas.height = Math.max(1, Math.round(view.height));
        const context = canvas.getContext("2d");
        if (!context) return best;
        context.fillStyle = "#ffffff";
        context.fillRect(0, 0, canvas.width, canvas.height);
        await page.render({ canvasContext: context, viewport: view, background: "#ffffff" }).promise;
        page.cleanup();
        const blob = await new Promise<Blob | null>(resolve => canvas.toBlob(resolve, "image/jpeg", quality));
        canvas.width = 0;
        canvas.height = 0;
        if (!blob) return best;
        const picture = await target.embedJpg(new Uint8Array(await blob.arrayBuffer()));
        /* The page keeps its own size in points, turned as it was shown. */
        const out = target.addPage([points.width, points.height]);
        out.drawImage(picture, { x: 0, y: 0, width: points.width, height: points.height });
      }
      onProgress?.({ kind: "pages", done: total, total });
      const bytes = await target.save({ useObjectStreams: true });
      if (!best || bytes.length < best.length) best = bytes;
      if (bytes.length <= limit && bytes.length >= budget * 0.6) return bytes;
      if (bytes.length <= limit && edge >= MAX_PAGE_EDGE) return bytes;
      if (bytes.length > limit && edge <= MIN_PAGE_EDGE) break;
      /* Under the limit by a long way: one more pass, a little sharper. Over
         it: smaller, by what this one came to. */
      const next = pageEdgeFor(budget, total, { edge, bytes: bytes.length });
      if (bytes.length <= limit && next <= edge) return bytes;
      edge = next;
    }
    return best;
  } finally {
    void source.destroy();
  }
}

async function shrinkOnce(original: ArrayBuffer, step: (typeof STEPS)[number]): Promise<Uint8Array> {
  const { maxEdge, quality, minPixels } = step;
  const lib: Lib = await import("pdf-lib");
  const { PDFDocument, PDFName, PDFNumber, PDFRawStream: RawStream, decodePDFRawStream } = lib;
  const doc = await PDFDocument.load(original, { updateMetadata: false });
  const context = doc.context;
  const name = (value: string) => PDFName.of(value);
  const softMasks = new Set(
    context.enumerateIndirectObjects()
      .map(([, object]) => (object instanceof RawStream ? object.dict.get(name("SMask")) : undefined))
      .filter(Boolean),
  );

  for (const [ref, object] of context.enumerateIndirectObjects()) {
    if (!(object instanceof RawStream)) continue;
    const dict = object.dict;
    if (dict.lookup(name("Subtype")) !== name("Image")) continue;
    /* A stencil or a colour-keyed mask: left alone. */
    if (dict.has(name("ImageMask")) || dict.has(name("Mask"))) continue;
    const width = numberOf(lib, dict.lookup(name("Width")));
    const height = numberOf(lib, dict.lookup(name("Height")));
    if (!width || !height || width * height < minPixels) continue;
    const filters = filterNames(lib, dict.lookup(name("Filter")));

    /* A soft mask — the grey edge of a cut-out — is stored again smaller as
       grey, never as a JPEG, whose blocks would show round the edge. A
       viewer stretches a mask over its picture whatever their sizes. */
    if (softMasks.has(ref)) {
      if (dict.has(name("Decode")) || dict.has(name("Matte"))) continue;
      const smaller = shrinkMask(lib, object, width, height, filters, maxEdge);
      if (smaller) context.assign(ref, smaller);
      continue;
    }

    const colours = channelsOf(lib, context, dict.lookup(name("ColorSpace")));
    if (colours !== 1 && colours !== 3 && colours !== 4) continue;
    const decode = dict.lookup(name("Decode"));
    /* Print colour's JPEGs carry the inverted decode array that their
       Adobe marker already says, which the browser's own decoder reads; any
       other decode array is the picture's own and is left alone. */
    if (decode && !(colours === 4 && invertedCmyk(lib, decode) && filters.length === 1 && filters[0] === "DCTDecode")) continue;
    let picture: ImageBitmap | ImageData | null = null;
    try {
      if (filters.length === 1 && filters[0] === "DCTDecode") {
        picture = await createImageBitmap(new Blob([new Uint8Array(object.contents)], { type: "image/jpeg" }));
      } else if (filters.length === 1 && filters[0] === "FlateDecode") {
        if (numberOf(lib, dict.lookup(name("BitsPerComponent"))) !== 8) continue;
        const raw = decodePDFRawStream(object).decode();
        const pixels = unpredict(lib, raw, dict.lookup(name("DecodeParms")), width, colours);
        if (!pixels || pixels.length < width * height * colours) continue;
        picture = toImageData(pixels, width, height, colours);
      }
    } catch {
      picture = null;
    }
    if (!picture) continue;

    const scale = Math.min(1, maxEdge / Math.max(width, height));
    const outWidth = Math.max(1, Math.round(width * scale));
    const outHeight = Math.max(1, Math.round(height * scale));
    const jpeg = await encode(picture, outWidth, outHeight, quality);
    if ("close" in picture) picture.close();
    if (!jpeg || jpeg.length >= object.contents.length * 0.9) continue;

    const next = dict.clone(context);
    next.set(name("Width"), PDFNumber.of(outWidth));
    next.set(name("Height"), PDFNumber.of(outHeight));
    next.set(name("BitsPerComponent"), PDFNumber.of(8));
    next.set(name("ColorSpace"), name("DeviceRGB"));
    next.set(name("Filter"), name("DCTDecode"));
    next.delete(name("DecodeParms"));
    next.delete(name("Decode"));
    next.set(name("Length"), PDFNumber.of(jpeg.length));
    context.assign(ref, RawStream.of(next, jpeg));
  }
  return doc.save({ useObjectStreams: true, addDefaultPage: false });
}

/**
 * A soft mask at most `maxEdge` on its long side, as 8-bit grey kept with
 * Flate: every output pixel the average of the source pixels it covers. Null
 * when it is small enough already, not 8-bit Flate grey, or not smaller.
 */
function shrinkMask(lib: Lib, object: PdfLib.PDFRawStream, width: number, height: number, filters: string[], maxEdge: number): PdfLib.PDFRawStream | null {
  const name = (value: string) => lib.PDFName.of(value);
  const dict = object.dict;
  if (Math.max(width, height) <= maxEdge) return null;
  if (filters.length !== 1 || filters[0] !== "FlateDecode") return null;
  if (numberOf(lib, dict.lookup(name("BitsPerComponent"))) !== 8) return null;
  let grey: Uint8Array | null;
  try {
    grey = unpredict(lib, lib.decodePDFRawStream(object).decode(), dict.lookup(name("DecodeParms")), width, 1);
  } catch {
    return null;
  }
  if (!grey || grey.length < width * height) return null;
  const scale = maxEdge / Math.max(width, height);
  const outWidth = Math.max(1, Math.round(width * scale));
  const outHeight = Math.max(1, Math.round(height * scale));
  const out = downsampleGrey(grey, width, height, outWidth, outHeight);
  const next = dict.clone(object.dict.context);
  next.set(name("Width"), lib.PDFNumber.of(outWidth));
  next.set(name("Height"), lib.PDFNumber.of(outHeight));
  next.delete(name("DecodeParms"));
  next.delete(name("Filter"));
  next.delete(name("Length"));
  const stream = object.dict.context.flateStream(out, {});
  for (const [key, value] of next.entries()) stream.dict.set(key, value);
  return stream.contents.length < object.contents.length * 0.9 ? stream : null;
}

/** Box-filtered grey, each output pixel the mean of the source pixels it covers. Pure, for the tests. */
export function downsampleGrey(source: Uint8Array, width: number, height: number, outWidth: number, outHeight: number): Uint8Array {
  const out = new Uint8Array(outWidth * outHeight);
  for (let y = 0; y < outHeight; y += 1) {
    const top = Math.floor((y * height) / outHeight);
    const bottom = Math.max(top + 1, Math.floor(((y + 1) * height) / outHeight));
    for (let x = 0; x < outWidth; x += 1) {
      const left = Math.floor((x * width) / outWidth);
      const right = Math.max(left + 1, Math.floor(((x + 1) * width) / outWidth));
      let sum = 0;
      for (let row = top; row < bottom; row += 1) {
        for (let column = left; column < right; column += 1) sum += source[row * width + column];
      }
      out[y * outWidth + x] = Math.round(sum / ((bottom - top) * (right - left)));
    }
  }
  return out;
}

function numberOf(lib: Lib, value: unknown): number | null {
  return value instanceof lib.PDFNumber ? value.asNumber() : null;
}

/** [1 0 1 0 1 0 1 0]: the decode array print colour's Adobe JPEGs carry. */
function invertedCmyk(lib: Lib, decode: unknown): boolean {
  if (!(decode instanceof lib.PDFArray) || decode.size() !== 8) return false;
  return Array.from({ length: 8 }, (_, index) => numberOf(lib, decode.lookup(index))).every((value, index) => value === (index % 2 === 0 ? 1 : 0));
}

/** 1 for grey, 3 for colour, 4 for print colour; anything else (a palette, a separation) is 0 and left alone. */
function channelsOf(lib: Lib, context: PdfLib.PDFContext, space: unknown): number {
  const name = (value: string) => lib.PDFName.of(value);
  if (space === name("DeviceRGB") || space === name("CalRGB")) return 3;
  if (space === name("DeviceGray") || space === name("CalGray")) return 1;
  if (space === name("DeviceCMYK")) return 4;
  if (space instanceof lib.PDFArray && space.size() === 2 && space.lookup(0) === name("ICCBased")) {
    const profile = context.lookup(space.get(1));
    const count = profile instanceof lib.PDFRawStream ? numberOf(lib, profile.dict.lookup(name("N"))) : null;
    return count === 1 || count === 3 || count === 4 ? count : 0;
  }
  return 0;
}

function filterNames(lib: Lib, filter: unknown): string[] {
  const one = (value: unknown) => (value instanceof lib.PDFName ? value.asString().replace(/^\//, "") : "?");
  if (!filter) return [];
  if (filter instanceof lib.PDFArray) return Array.from({ length: filter.size() }, (_, index) => one(filter.lookup(index)));
  return [one(filter)];
}

/**
 * Undo a PNG predictor (`Predictor` 10 to 15), the one a Flate picture
 * usually carries: each row starts with the filter it was written with. No
 * predictor, or predictor 1, is the pixels as they are; a TIFF predictor is
 * not undone, and the picture is left alone.
 */
function unpredict(lib: Lib, raw: Uint8Array, params: unknown, width: number, colours: number): Uint8Array | null {
  const read = (key: string) => (params instanceof lib.PDFDict ? numberOf(lib, params.lookup(lib.PDFName.of(key))) : null);
  const predictor = read("Predictor") ?? 1;
  if (predictor === 1) return raw;
  if (predictor < 10) return null;
  const columns = read("Columns") ?? width;
  const perPixel = read("Colors") ?? colours;
  if (columns !== width || perPixel !== colours) return null;
  const stride = width * colours;
  const rows = Math.floor(raw.length / (stride + 1));
  const out = new Uint8Array(rows * stride);
  for (let row = 0; row < rows; row += 1) {
    const type = raw[row * (stride + 1)];
    const from = row * (stride + 1) + 1;
    const at = row * stride;
    for (let i = 0; i < stride; i += 1) {
      const value = raw[from + i];
      const left = i >= colours ? out[at + i - colours] : 0;
      const up = row > 0 ? out[at - stride + i] : 0;
      const corner = row > 0 && i >= colours ? out[at - stride + i - colours] : 0;
      let predicted = 0;
      if (type === 1) predicted = left;
      else if (type === 2) predicted = up;
      else if (type === 3) predicted = (left + up) >> 1;
      else if (type === 4) {
        const p = left + up - corner;
        const pa = Math.abs(p - left), pb = Math.abs(p - up), pc = Math.abs(p - corner);
        predicted = pa <= pb && pa <= pc ? left : pb <= pc ? up : corner;
      } else if (type !== 0) return null;
      out[at + i] = (value + predicted) & 0xff;
    }
  }
  return out;
}

/** Grey, colour or print colour as the canvas's RGBA; print colour by the plain formula, there being no profile to read here. */
function toImageData(pixels: Uint8Array, width: number, height: number, colours: number): ImageData {
  const rgba = new Uint8ClampedArray(width * height * 4);
  for (let i = 0, j = 0; i < width * height; i += 1, j += colours) {
    if (colours === 4) {
      const black = 1 - pixels[j + 3] / 255;
      rgba[i * 4] = Math.round((255 - pixels[j]) * black);
      rgba[i * 4 + 1] = Math.round((255 - pixels[j + 1]) * black);
      rgba[i * 4 + 2] = Math.round((255 - pixels[j + 2]) * black);
    } else {
      const r = pixels[j];
      rgba[i * 4] = r;
      rgba[i * 4 + 1] = colours === 3 ? pixels[j + 1] : r;
      rgba[i * 4 + 2] = colours === 3 ? pixels[j + 2] : r;
    }
    rgba[i * 4 + 3] = 255;
  }
  return new ImageData(rgba, width, height);
}

async function encode(picture: ImageBitmap | ImageData, width: number, height: number, quality: number): Promise<Uint8Array | null> {
  const canvas = document.createElement("canvas");
  canvas.width = width;
  canvas.height = height;
  const context = canvas.getContext("2d");
  if (!context) return null;
  context.fillStyle = "#ffffff";
  context.fillRect(0, 0, width, height);
  if (picture instanceof ImageData) {
    /* ImageData draws at its own size, so it goes through a bitmap to be scaled. */
    const bitmap = await createImageBitmap(picture);
    context.drawImage(bitmap, 0, 0, width, height);
    bitmap.close();
  } else {
    context.drawImage(picture, 0, 0, width, height);
  }
  const blob = await new Promise<Blob | null>(resolve => canvas.toBlob(resolve, "image/jpeg", quality));
  return blob ? new Uint8Array(await blob.arrayBuffer()) : null;
}
