import { readdirSync, readFileSync } from "node:fs";
import path from "node:path";
import { describe, expect, it } from "vitest";

/* A Swift file reaches SwiftUI's types only by importing SwiftUI: XCTest and
   Foundation bring CoreGraphics's `CGRect` with them, never `UnitPoint`. The
   home banner's test asked `HeroLayout.focus` for a `UnitPoint` with only
   XCTest imported, and the Mac refused the test target, so that push's build
   never reached TestFlight (iOS run 49359952123). A Linux check cannot compile
   Swift, but it can hold a file that names one of SwiftUI's own types to an
   `import SwiftUI`. */
export const SWIFTUI_ONLY = [
  "UnitPoint",
  "LayoutDirection",
  "ColorScheme",
  "ProposedViewSize",
  "HorizontalAlignment",
  "VerticalAlignment",
  "EdgeInsets",
  "LocalizedStringKey",
];

const IOS = path.resolve(import.meta.dirname, "..");
const FOLDERS = ["NetLet", "NetLetShared", "NetLetWidgets", "NetLetTests", "NetLetUITests"].map((folder) => path.join(IOS, folder));

function swiftSources(dir: string): { file: string; text: string }[] {
  return readdirSync(dir, { withFileTypes: true }).flatMap((entry) => {
    const full = path.join(dir, entry.name);
    if (entry.isDirectory()) return entry.name.startsWith(".") ? [] : swiftSources(full);
    return entry.name.endsWith(".swift") ? [{ file: path.relative(IOS, full), text: readFileSync(full, "utf-8") }] : [];
  });
}

/** Comments and string literals out, so a word in prose is never read as a use. */
function codeOnly(text: string): string {
  return text
    .replace(/\/\*[\s\S]*?\*\//g, "")
    .replace(/\/\/.*$/gm, "")
    .replace(/"(?:[^"\\\n]|\\.)*"/g, '""');
}

/** The SwiftUI types a file names without importing SwiftUI, each with its line. */
export function missingImport(text: string): { type: string; line: number }[] {
  if (/^\s*(?:@\w+\s+)*import\s+SwiftUI\b/m.test(text)) return [];
  const lines = codeOnly(text).split("\n");
  const pattern = new RegExp(`\\b(${SWIFTUI_ONLY.join("|")})\\b|\\bsome\\s+View\\b`, "g");
  return lines.flatMap((line, index) =>
    [...line.matchAll(pattern)].map((match) => ({ type: match[1] ?? "some View", line: index + 1 })),
  );
}

describe("SwiftUI's types come with an import of SwiftUI", () => {
  const files = FOLDERS.flatMap(swiftSources);

  it("reads the app, the widgets and both test targets", () => {
    expect(files.length).toBeGreaterThan(300);
    expect(files.some((f) => f.file.startsWith("NetLetTests/"))).toBe(true);
  });

  it("finds the file the Mac refused", () => {
    expect(missingImport("import XCTest\nlet p = UnitPoint(x: 0.5, y: 0.34)\n")).toEqual([{ type: "UnitPoint", line: 2 }]);
    expect(missingImport("import SwiftUI\nimport XCTest\nlet p = UnitPoint(x: 0, y: 0)\n")).toEqual([]);
    expect(missingImport("import XCTest\n// a UnitPoint in prose\nlet s = \"UnitPoint\"\n")).toEqual([]);
  });

  it("finds none in the app's own files", () => {
    const missing = files.flatMap(({ file, text }) => missingImport(text).map(({ type, line }) => `${file}:${line} ${type}`));
    expect(missing).toEqual([]);
  });
});
