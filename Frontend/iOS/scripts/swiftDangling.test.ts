import { readdirSync, readFileSync } from "node:fs";
import path from "node:path";
import { describe, expect, it } from "vitest";

/* A modifier cannot be chained onto an `if`:

       FlowLayout { … }
       if full { Text("…") }
       .sheet(item: $intake) { … }

   The sheets were the row's, and a line added between the row and its sheets
   left them hanging off the `if`. Swift does not say "a modifier cannot follow
   an if": it reported the whole body as "unable to type-check this expression
   in reasonable time", on the line of `var body`, and the build that carried
   it never reached a phone (iOS run 362). No Swift compiler runs where this
   repository is edited, so this reads for the shape: a line that starts a
   modifier (`.name`) straight after the `}` that closes an `if`, an `else`, a
   `for`, a `switch`, a `guard` or a `while`. */

const IOS = path.resolve(import.meta.dirname, "..");
const APP_FOLDERS = ["NetLet", "NetLetShared", "NetLetWidgets", "NetLetTests", "NetLetUITests"].map((folder) => path.join(IOS, folder));

function swiftSources(dir: string): { file: string; text: string }[] {
  return readdirSync(dir, { withFileTypes: true }).flatMap((entry) => {
    const full = path.join(dir, entry.name);
    if (entry.isDirectory()) return entry.name.startsWith(".") ? [] : swiftSources(full);
    return entry.name.endsWith(".swift") ? [{ file: path.relative(IOS, full), text: readFileSync(full, "utf-8") }] : [];
  });
}

/** The index just past the string that opens at `at`, interpolations and the strings inside them included. */
function pastString(text: string, at: number): number {
  const triple = text.startsWith('"""', at);
  let i = at + (triple ? 3 : 1);
  while (i < text.length) {
    if (text[i] === "\\") {
      if (text[i + 1] !== "(") {
        i += 2;
        continue;
      }
      // `\( … )`: code again, which may hold strings of its own.
      let depth = 1;
      i += 2;
      while (i < text.length && depth > 0) {
        if (text[i] === '"') {
          i = pastString(text, i);
          continue;
        }
        if (text[i] === "(") depth += 1;
        else if (text[i] === ")") depth -= 1;
        i += 1;
      }
      continue;
    }
    if (triple ? text.startsWith('"""', i) : text[i] === '"') return i + (triple ? 3 : 1);
    if (!triple && text[i] === "\n") return i;
    i += 1;
  }
  return text.length;
}

/** The source with its strings and comments blanked out, line for line. */
export function codeOnly(text: string): string {
  let out = "";
  let i = 0;
  const blank = (from: number, to: number) => text.slice(from, to).replace(/[^\n]/g, " ");
  while (i < text.length) {
    if (text.startsWith("//", i)) {
      const end = text.indexOf("\n", i);
      const to = end === -1 ? text.length : end;
      out += blank(i, to);
      i = to;
    } else if (text.startsWith("/*", i)) {
      const end = text.indexOf("*/", i + 2);
      const to = end === -1 ? text.length : end + 2;
      out += blank(i, to);
      i = to;
    } else if (text[i] === '"') {
      const to = pastString(text, i);
      out += blank(i, to);
      i = to;
    } else {
      out += text[i];
      i += 1;
    }
  }
  return out;
}

const STATEMENT = /^(?:\}\s*else\b|else\b|if\s|for\s|switch\s|guard\s|while\s)/;

/** Lines that start a modifier straight after the `}` of a statement, and how many follow any `}`. */
export function danglingModifiers(text: string): { offenders: { line: number; after: string }[]; chains: number } {
  const lines = codeOnly(text).split("\n");
  const stack: number[] = [];
  const openerOf = new Map<number, number>();
  lines.forEach((line, index) => {
    for (const c of line) {
      if (c === "{") stack.push(index);
      else if (c === "}") {
        const open = stack.pop();
        if (open !== undefined) openerOf.set(index, open);
      }
    }
  });
  const offenders: { line: number; after: string }[] = [];
  let chains = 0;
  lines.forEach((line, index) => {
    if (!/^\s*\.[A-Za-z]/.test(line)) return;
    let before = index - 1;
    while (before >= 0 && lines[before].trim() === "") before -= 1;
    if (before < 0 || lines[before].trim() !== "}") return;
    chains += 1;
    let open = openerOf.get(before);
    if (open === undefined) return;
    // A condition over several lines: the statement starts where its first line does.
    while (open > 0 && /(?:,|&&|\|\|)\s*$/.test(lines[open - 1])) open -= 1;
    const opener = lines[open].trim();
    if (STATEMENT.test(opener)) offenders.push({ line: index + 1, after: opener.slice(0, 60) });
  });
  return { offenders, chains };
}

describe("a modifier in the app", () => {
  it("is read the way Swift reads it", () => {
    const broken = `VStack {
        FlowLayout { Text("a } b") }
        // what follows
        if full && !(tried && count != nil) {
            Text(l.t("admin.galleryFull", ["max": "\\(maxPhotos)"]))
        }
        .sheet(item: $intake) { entering in Text("x") }
    }`;
    expect(danglingModifiers(broken).offenders).toEqual([{ line: 7, after: "if full && !(tried && count != nil) {" }]);

    const sound = `VStack {
        FlowLayout {
            Text("\\(l.t("a")) (\\(l.t("b")))")
        }
        .sheet(item: $intake) { entering in Text("x") }
        if full {
            Text("y")
        }
    }
    .padding(4)`;
    expect(danglingModifiers(sound)).toEqual({ offenders: [], chains: 2 });

    const longCondition = `if first,
       second {
        Text("a")
    }
    .padding(4)`;
    expect(danglingModifiers(longCondition).offenders.map((found) => found.line)).toEqual([5]);
    expect(danglingModifiers(`if on { Text("a") } else {\n Text("b")\n}\n.font(.body)`).offenders.map((found) => found.line)).toEqual([4]);
  });

  it("never hangs off an if, an else, a for or a switch", () => {
    const sources = APP_FOLDERS.flatMap((folder) => swiftSources(folder));
    const offenders: string[] = [];
    let chains = 0;
    for (const { file, text } of sources) {
      const found = danglingModifiers(text);
      chains += found.chains;
      for (const offender of found.offenders) offenders.push(`${file}:${offender.line} after \`${offender.after}\``);
    }
    // A scan that finds nothing passes: it has read the app's modifiers.
    expect(sources.length).toBeGreaterThan(200);
    expect(chains).toBeGreaterThan(1000);
    expect(offenders).toEqual([]);
  });
});
