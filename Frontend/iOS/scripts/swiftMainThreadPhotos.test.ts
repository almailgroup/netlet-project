import { readdirSync, readFileSync } from "node:fs";
import path from "node:path";
import { describe, expect, it } from "vitest";

/* A phone's photo is twelve megapixels: decoding it, drawing it smaller and
   encoding it again takes a few hundred milliseconds, and on the main thread
   that is a press that does not answer. A view or a view model runs on the
   main actor, so it never does that work itself: it awaits the helpers that
   do it on a task of their own (`ImagePreparation.*OffMain`,
   `PhotoShrinker.dataURLOffMain`). Seven screens still did it on the main
   thread — the three banner desks' crop, photo search, the try-on, the
   catalogue draft's photos, the seller's application, the photo fixer's
   NetLet AI copy and the subcategory pictures. */
const ON_THE_MAIN_THREAD = [
  /\.jpegData\s*\(\s*compressionQuality/,
  /\bUIGraphicsImageRenderer\s*\(/,
  /\bImagePreparation\.(jpeg|squareJPEG|coverJPEG|reencoded)\s*\(/,
  /\bPhotoShrinker\.dataURL\s*\(/,
];

/* Drawing that is not a photo: the tab bar's icons are a few vector paths. */
const ALLOWED = new Set([path.join("NetLet", "Views", "Chrome", "TabIcon.swift")]);

const IOS = path.resolve(import.meta.dirname, "..");
const SCREENS = ["Views", "ViewModels"].map((folder) => path.join(IOS, "NetLet", folder));

function swiftSources(dir: string): { file: string; text: string }[] {
  return readdirSync(dir, { withFileTypes: true }).flatMap((entry) => {
    const full = path.join(dir, entry.name);
    if (entry.isDirectory()) return entry.name.startsWith(".") ? [] : swiftSources(full);
    return entry.name.endsWith(".swift") ? [{ file: path.relative(IOS, full), text: readFileSync(full, "utf-8") }] : [];
  });
}

/** The lines that do a photo's heavy work where they stand, comments left out.
 *  A line inside a detached task is off the main thread already. */
export function photoWorkOnMain(text: string): number[] {
  const lines = text.split("\n");
  return lines.flatMap((line, index) => {
    const code = line.replace(/\/\/.*$/, "");
    if (!ON_THE_MAIN_THREAD.some((shape) => shape.test(code))) return [];
    const before = lines.slice(Math.max(0, index - 3), index + 1).join("\n");
    return /Task\.detached/.test(before) ? [] : [index + 1];
  });
}

describe("a photo's heavy work on a screen", () => {
  it("is found however it is written", () => {
    expect(photoWorkOnMain("let jpeg = UIImage(data: data)?.jpegData(compressionQuality: 0.85) ?? data")).toEqual([1]);
    expect(photoWorkOnMain("let drawn = UIGraphicsImageRenderer(size: size, format: format).image { _ in }")).toEqual([1]);
    expect(photoWorkOnMain("return try ImagePreparation.squareJPEG(from: image, edge: 384, minEdge: 1, maxBytes: 1)")).toEqual([1]);
    expect(photoWorkOnMain("guard let url = PhotoShrinker.dataURL(image) else { return }")).toEqual([1]);
    expect(photoWorkOnMain("guard let url = await PhotoShrinker.dataURLOffMain(image) else { return }")).toEqual([]);
    expect(photoWorkOnMain("let jpeg = await ImagePreparation.reencodedOffMain(data, quality: 0.85)")).toEqual([]);
    expect(photoWorkOnMain("// .jpegData(compressionQuality:) here held the screen still")).toEqual([]);
    expect(photoWorkOnMain("await Task.detached(priority: .userInitiated) {\n    dataURL(image)\n    small.jpegData(compressionQuality: 0.8)\n}.value")).toEqual([]);
  });

  it("is never done on the main thread by a view or a view model", () => {
    const sources = SCREENS.flatMap(swiftSources);
    expect(sources.length).toBeGreaterThan(150);
    const found = sources
      .filter(({ file }) => !ALLOWED.has(file))
      .flatMap(({ file, text }) => photoWorkOnMain(text).map((line) => `${file}:${line}`));
    expect(found).toEqual([]);
  });
});
