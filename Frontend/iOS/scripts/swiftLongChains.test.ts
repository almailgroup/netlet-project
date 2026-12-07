import { readdirSync, readFileSync } from "node:fs";
import path from "node:path";
import { describe, expect, it } from "vitest";

/* A chain of comparisons against string literals on an optional:

       bulk != nil && bulk != "reprice" && bulk != "restock" && bulk != "department"
         && bulk != "brand" && bulk != "tax" && bulk != "subcategory"

   Each `==` and `!=` has a dozen overloads, a literal could be any of several
   types, and an optional on the left doubles the choices, so the type checker's
   work grows with every term. Six literals compiled; the seventh, added for
   the products list's "Set subcategory", made Swift give up — "the compiler is
   unable to type-check this expression in reasonable time" — and the build
   that carried it never reached a phone (iOS run 47850903899). No Swift
   compiler runs where this repository is edited, so this reads for the shape:
   more than four literal comparisons on one line. A `Set` of the values and
   `contains` says the same with no chain at all. */

const IOS = path.resolve(import.meta.dirname, "..");
const APP_FOLDERS = ["NetLet", "NetLetShared", "NetLetWidgets", "NetLetTests", "NetLetUITests"].map((folder) => path.join(IOS, folder));
const MOST_ON_A_LINE = 4;

function swiftSources(dir: string): { file: string; text: string }[] {
  return readdirSync(dir, { withFileTypes: true }).flatMap((entry) => {
    const full = path.join(dir, entry.name);
    if (entry.isDirectory()) return entry.name.startsWith(".") ? [] : swiftSources(full);
    return entry.name.endsWith(".swift") ? [{ file: path.relative(IOS, full), text: readFileSync(full, "utf-8") }] : [];
  });
}

/** How many comparisons against a string literal a line makes, outside its comments. */
export function literalComparisons(line: string): number {
  const code = line.replace(/\/\/.*$/, "");
  return code.match(/(?:==|!=)\s*"/g)?.length ?? 0;
}

describe("long comparison chains in the app", () => {
  it("counts what it means to count", () => {
    expect(literalComparisons(`Binding(get: { bulk == "reprice" || bulk == "restock" || bulk == "tax" })`)).toBe(3);
    expect(literalComparisons(`bulk != nil && bulk != "a" && bulk != "b" && bulk != "c" && bulk != "d" && bulk != "e" && bulk != "f"`)).toBe(6);
    expect(literalComparisons(`if kind == other // == "a" == "b"`)).toBe(0);
  });

  it("has no line comparing against more than four string literals", () => {
    const sources = APP_FOLDERS.flatMap(swiftSources);
    expect(sources.length).toBeGreaterThan(300);
    const long = sources.flatMap(({ file, text }) =>
      text.split("\n").flatMap((line, index) => (literalComparisons(line) > MOST_ON_A_LINE ? [`${file}:${index + 1} (${literalComparisons(line)})`] : [])),
    );
    expect(long, "use a Set of the values and contains").toEqual([]);
  });
});
