import { readdirSync, readFileSync } from "node:fs";
import path from "node:path";
import { describe, expect, it } from "vitest";

/* The app's colours are named in a few enums — `Brand` (shared with the
   widgets), `Calm` (the sign-in's pale sky and peach) and `PortalLook` (the
   portal's charts). The delivery companies' page asked for `Brand.peach`,
   which is `Calm`'s, and the Mac refused the whole build: that push never
   reached TestFlight. A Linux check cannot compile Swift, but it can hold every
   `Brand.x`, `Calm.x` and `PortalLook.x` to a member that enum declares. */
const COLOUR_ENUMS = ["Brand", "Calm", "PortalLook"];

const IOS = path.resolve(import.meta.dirname, "..");
const APP_FOLDERS = ["NetLet", "NetLetShared", "NetLetWidgets"].map((folder) => path.join(IOS, folder));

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

/** The static members declared on a type, across its declaration and every extension of it. */
export function declaredMembers(texts: string[], type: string): Set<string> {
  const names = new Set<string>();
  const opener = new RegExp(`\\b(?:enum|struct|extension|class)\\s+${type}\\b[^{]*\\{`, "g");
  for (const raw of texts) {
    const text = codeOnly(raw);
    for (const match of text.matchAll(opener)) {
      let depth = 1;
      let index = (match.index ?? 0) + match[0].length;
      const start = index;
      while (index < text.length && depth > 0) {
        if (text[index] === "{") depth += 1;
        else if (text[index] === "}") depth -= 1;
        index += 1;
      }
      const body = text.slice(start, index - 1);
      for (const member of body.matchAll(/\bstatic\s+(?:let|var|func)\s+([A-Za-z_][A-Za-z0-9_]*)/g)) {
        names.add(member[1]);
      }
    }
  }
  return names;
}

/** Each `Type.member` a file names, with its line, comments and strings left out. */
export function usedMembers(text: string, type: string): { member: string; line: number }[] {
  const code = codeOnly(text);
  const lines = code.split("\n");
  return lines.flatMap((line, index) =>
    [...line.matchAll(new RegExp(`(?<![A-Za-z0-9_.])${type}\\.([a-z][A-Za-z0-9_]*)`, "g"))].map((use) => ({
      member: use[1],
      line: index + 1,
    })),
  );
}

describe("the app's colour names", () => {
  it("reads a member declared in an extension, and a use", () => {
    const texts = ["enum Brand {\n  static let navy = Color.blue\n}", "extension Brand {\n  static var line: Color { .gray }\n}"];
    expect([...declaredMembers(texts, "Brand")].sort()).toEqual(["line", "navy"]);
    expect(usedMembers('.fill(Brand.peach) // Brand.nothing\nText("Brand.words")', "Brand")).toEqual([{ member: "peach", line: 1 }]);
    expect(usedMembers("x.Brand.peach; MyBrand.peach", "Brand")).toEqual([]);
  });

  it("names only colours each enum has", () => {
    const sources = APP_FOLDERS.flatMap(swiftSources);
    const texts = sources.map((source) => source.text);
    const unknown: string[] = [];
    let uses = 0;
    for (const type of COLOUR_ENUMS) {
      const declared = declaredMembers(texts, type);
      expect(declared.size, `${type} declares nothing this check can read`).toBeGreaterThan(3);
      for (const { file, text } of sources) {
        for (const use of usedMembers(text, type)) {
          uses += 1;
          if (!declared.has(use.member)) unknown.push(`${file}:${use.line} ${type}.${use.member}`);
        }
      }
    }
    // A check that reads nothing passes; this one has to have read the app.
    expect(uses).toBeGreaterThan(500);
    expect(unknown).toEqual([]);
  });
});
