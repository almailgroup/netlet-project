import { APP_FOLDERS, codeOnly, swiftSources } from "./swiftSource";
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
