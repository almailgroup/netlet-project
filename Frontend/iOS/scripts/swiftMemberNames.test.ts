import { readdirSync, readFileSync } from "node:fs";
import path from "node:path";
import { describe, expect, it } from "vitest";

/* A helper asked for on the type beside the one that has it. The filters'
   colour dots called `WebAssets.colour(…)`, and `colour` was declared in
   `WebAssets.swift` — inside `DepartmentArt`, the view under it. The Mac refused
   the build ("type 'WebAssets' has no member 'colour'"), and since it stops at
   the first file with an error, it could not say whether that was the only one.

   `swiftColourNames.test.ts` holds three colour enums to their members and
   `swiftUnknownTypes.test.ts` holds every type a file names to a declaration.
   This is the piece between them: every `Type.member` written on a type the app
   declares has to be something that type, or an extension of it, declares. */
const IOS = path.resolve(import.meta.dirname, "..");
const FOLDERS = ["NetLet", "NetLetShared", "NetLetWidgets", "NetLetTests", "NetLetUITests"];

/** What Swift itself gives a type, or a protocol it takes on. */
const GIVEN = new Set(["self", "Type", "Protocol", "init", "allCases", "AllCases", "ID", "Body", "Element", "RawValue", "CodingKeys", "Configuration"]);

/** Comments and string literals out, keeping the line each thing is on. */
function codeOnly(text: string): string {
  const lines = (found: string) => "\n".repeat(found.split("\n").length - 1);
  return text
    .replace(/#?"""[\s\S]*?"""#?/g, lines)
    .replace(/\/\*[\s\S]*?\*\//g, lines)
    .replace(/#"[^\n]*?"#/g, '""')
    .replace(/"(?:[^"\\\n]|\\.)*"/g, '""')
    .replace(/\/\/.*$/gm, "");
}

function swiftSources(dir: string): { file: string; text: string }[] {
  return readdirSync(dir, { withFileTypes: true }).flatMap((entry) => {
    const full = path.join(dir, entry.name);
    if (entry.isDirectory()) return entry.name.startsWith(".") ? [] : swiftSources(full);
    return entry.name.endsWith(".swift") ? [{ file: path.relative(IOS, full), text: codeOnly(readFileSync(full, "utf-8")) }] : [];
  });
}

const OPENER = /\b(?:enum|struct|class|actor|protocol|extension)\s+([A-Za-z_][\w.]*)[^{};]*?\{/g;

/** The body between a brace already opened and the one that closes it. */
function bodyFrom(text: string, start: number): string {
  let depth = 1;
  let index = start;
  while (index < text.length && depth > 0) {
    if (text[index] === "{") depth += 1;
    else if (text[index] === "}") depth -= 1;
    index += 1;
  }
  return text.slice(start, index - 1);
}

/** A body with everything inside a further brace taken out, so only its own members are left. */
function shallow(body: string): string {
  let depth = 0;
  let out = "";
  for (const letter of body) {
    if (letter === "{") depth += 1;
    if (depth === 0 || letter === "\n") out += letter;
    if (letter === "}") depth -= 1;
  }
  return out;
}

/** Each type the sources declare, by its last name, with everything said of it anywhere. */
export function members(texts: string[]): Map<string, Set<string>> {
  const known = new Map<string, Set<string>>();
  const declared = new Set<string>();
  for (const text of texts) {
    for (const match of text.matchAll(OPENER)) {
      const name = match[1].split(".").at(-1)!;
      if (!/^extension\b/.test(match[0])) declared.add(name);
      const mine = known.get(name) ?? new Set<string>();
      const own = shallow(bodyFrom(text, (match.index ?? 0) + match[0].length));
      for (const [, member] of own.matchAll(/\b(?:let|var|func|typealias|struct|class|enum|actor|protocol|associatedtype)\s+`?([A-Za-z_]\w*)/g)) mine.add(member);
      for (const [, cases] of own.matchAll(/\bcase\s+([^\n]+)/g)) {
        for (const [, member] of cases.replace(/\([^)]*\)/g, "").matchAll(/(?:^|,)\s*`?([A-Za-z_]\w*)/g)) mine.add(member);
      }
      known.set(name, mine);
    }
  }
  return new Map([...known].filter(([name]) => declared.has(name)));
}

/** Each `Type.member` in a file that the type does not have. */
export function unknownMembers(source: { file: string; text: string }, known: Map<string, Set<string>>): string[] {
  return source.text.split("\n").flatMap((line, index) =>
    [...line.matchAll(/(?<![\w.])([A-Z]\w*)\.([A-Za-z_]\w*)/g)]
      .filter(([, type, member]) => known.has(type) && !known.get(type)!.has(member) && !GIVEN.has(member))
      .map(([, type, member]) => `${source.file}:${index + 1} ${type}.${member}`),
  );
}

describe("the members the app's Swift asks its own types for", () => {
  it("tells a type's own helper from its neighbour's", () => {
    const text = codeOnly(`enum WebAssets {
  static let shared = 1
  enum Kind { case hero, tile(size: Int) }
}
struct DepartmentArt: View {
  static func colour(_ hex: String?) -> Color? { let inner = 1; return nil }
}
extension WebAssets { static func url(_ path: String) -> URL { path } }`);
    const known = members([text]);
    const use = (line: string) => unknownMembers({ file: "Filters.swift", text: codeOnly(line) }, known);
    expect(use("fill(WebAssets.colour(swatch))")).toEqual(["Filters.swift:1 WebAssets.colour"]);
    expect(use("DepartmentArt.colour(x); WebAssets.url(y); WebAssets.shared; WebAssets.Kind.hero; Kind.tile(size: 1)")).toEqual([]);
    expect(use("DepartmentArt.inner")).toEqual(["Filters.swift:1 DepartmentArt.inner"]);
    expect(use('Text("WebAssets.colour") // WebAssets.colour')).toEqual([]);
  });

  it("are members those types have", () => {
    const sources = FOLDERS.flatMap((folder) => swiftSources(path.join(IOS, folder)));
    const known = members(sources.map((source) => source.text));
    // A check that reads nothing passes; this one has to have read the app.
    expect(known.size).toBeGreaterThan(500);
    const uses = sources.reduce((sum, source) => sum + [...source.text.matchAll(/(?<![\w.])([A-Z]\w*)\.[A-Za-z_]/g)].filter(([, type]) => known.has(type)).length, 0);
    expect(uses).toBeGreaterThan(3000);
    expect(sources.flatMap((source) => unknownMembers(source, known))).toEqual([]);
  });
});
