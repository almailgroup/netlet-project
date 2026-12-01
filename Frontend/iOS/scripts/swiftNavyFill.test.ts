import { readdirSync, readFileSync } from "node:fs";
import path from "node:path";
import { describe, expect, it } from "vitest";

/* `Brand.navy` is navy *words and marks*, and in the dark it is white; a navy
   *fill* under white words is `Brand.navyFill`, which stays a blue. The
   keyboard's Done filled its pill with `UIColor(Brand.navy)`, so in dark mode
   it was a blank white pill — white words on white (the CI's dark picture of
   the search). A UIKit fill or a SwiftUI background in `Brand.navy` is that
   mistake; a stroke, a tint of a mark or a spinner is not, being a mark. */
const NAVY_FILL = [
  /\b(baseBackgroundColor|backgroundColor|fillColor)\s*=\s*UIColor\(Brand\.navy\)/,
  /\.background\(\s*Brand\.navy\s*[,)]/,
];

const IOS = path.resolve(import.meta.dirname, "..");
const APP_FOLDERS = ["NetLet", "NetLetShared", "NetLetWidgets"].map((folder) => path.join(IOS, folder));

function swiftSources(dir: string): { file: string; text: string }[] {
  return readdirSync(dir, { withFileTypes: true }).flatMap((entry) => {
    const full = path.join(dir, entry.name);
    if (entry.isDirectory()) return entry.name.startsWith(".") ? [] : swiftSources(full);
    return entry.name.endsWith(".swift") ? [{ file: path.relative(IOS, full), text: readFileSync(full, "utf-8") }] : [];
  });
}

/** The lines of a file that fill with the navy that turns white in the dark, comments left out. */
export function navyFills(text: string): number[] {
  return text.split("\n").flatMap((line, index) => {
    const code = line.replace(/\/\/.*$/, "");
    return NAVY_FILL.some((shape) => shape.test(code)) ? [index + 1] : [];
  });
}

describe("a navy fill in the app", () => {
  it("is told apart from navy words", () => {
    expect(navyFills("configuration.baseBackgroundColor = UIColor(Brand.navy)")).toEqual([1]);
    expect(navyFills("view.backgroundColor = UIColor(Brand.navy)")).toEqual([1]);
    expect(navyFills(".background(Brand.navy)")).toEqual([1]);
    expect(navyFills(".background(Brand.navy, in: Capsule())")).toEqual([1]);
    expect(navyFills("configuration.baseBackgroundColor = UIColor(Brand.navyFill)")).toEqual([]);
    expect(navyFills(".background(Brand.navyFill)")).toEqual([]);
    expect(navyFills(".foregroundStyle(Brand.navy)")).toEqual([]);
    expect(navyFills(".overlay(Capsule().strokeBorder(Brand.navy, lineWidth: 1))")).toEqual([]);
    expect(navyFills("// .background(Brand.navy) was the bug")).toEqual([]);
  });

  it("is never Brand.navy, which is white in the dark", () => {
    const sources = APP_FOLDERS.flatMap(swiftSources);
    expect(sources.length).toBeGreaterThan(250);
    const found = sources.flatMap(({ file, text }) => navyFills(text).map((line) => `${file}:${line}`));
    expect(found).toEqual([]);
  });
});
