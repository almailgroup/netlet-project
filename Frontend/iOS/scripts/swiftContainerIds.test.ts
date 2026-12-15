import { APP_FOLDERS, codeOnly, swiftSources } from "./swiftSource";
import { describe, expect, it } from "vitest";

/* A name for tests on a stack replaces the names of everything inside it:

       VStack {
           TextField(…).accessibilityIdentifier("add-payment-number")
       }
       .accessibilityIdentifier("add-payment-card")

   SwiftUI hands a stack's identifier down to each element in it, and the
   stack's wins, so the field above is "add-payment-card" to XCTest. iOS run
   49649023172 failed three tests on exactly that: the test's own record of the
   screen read `TextField, identifier: 'add-payment-card', label: 'Card number'`.
   A stack made an element of its own first (`.accessibilityElement(children:
   .contain)`) keeps its children's names. No Swift compiler runs where this
   repository is edited, so this reads for the shape: an identifier on the `}`
   of a stack whose body names something of its own, with no
   `.accessibilityElement` in the modifiers between them. */

const STACK = /^(?:VStack|HStack|ZStack|LazyVStack|LazyHStack|LazyVGrid|LazyHGrid|Group|FlowLayout|GlassGroup|TileGrid|Grid|GridRow)\b/;

/** Identifiers that would replace their stack's children's, and how many identifiers on a `}` were read. */
export function swallowingIdentifiers(text: string): { offenders: { line: number; stack: string }[]; read: number } {
  const lines = codeOnly(text).split("\n");
  // Each line that starts with a closer, to the line of its opener.
  const openerOf = new Map<number, number>();
  const stack: { char: string; line: number }[] = [];
  lines.forEach((line, index) => {
    let first = true;
    for (const c of line) {
      if (c === " " || c === "\t") continue;
      if (c === "{" || c === "(") stack.push({ char: c, line: index });
      else if (c === "}" || c === ")") {
        const open = stack.pop();
        if (open !== undefined && first) openerOf.set(index, open.line);
      }
      first = false;
    }
  });
  const offenders: { line: number; stack: string }[] = [];
  let read = 0;
  lines.forEach((line, index) => {
    if (!/^\s*\.accessibilityIdentifier\(/.test(line)) return;
    let made = false;
    let j = index - 1;
    for (;;) {
      while (j >= 0 && lines[j].trim() === "") j -= 1;
      if (j < 0) return;
      const t = lines[j].trim();
      if (t.startsWith(".")) {
        if (t.includes(".accessibilityElement(")) made = true;
        j -= 1;
        continue;
      }
      if (!/^[})]/.test(t)) return;
      const open = openerOf.get(j);
      if (open === undefined) return;
      const opener = lines[open].trim();
      if (opener.startsWith(".")) {
        // A modifier over several lines (`.overlay { … }`): still the chain.
        if (lines.slice(open, j + 1).some((l) => l.includes(".accessibilityElement("))) made = true;
        j = open - 1;
        continue;
      }
      read += 1;
      if (!STACK.test(opener) || made) return;
      const inside = lines.slice(open + 1, j);
      if (inside.some((l) => l.includes(".accessibilityIdentifier("))) offenders.push({ line: index + 1, stack: opener.slice(0, 60) });
      return;
    }
  });
  return { offenders, read };
}

describe("a name for tests on a stack", () => {
  it("is read the way SwiftUI reads it", () => {
    const swallowing = `VStack(alignment: .leading, spacing: 14) {
        TextField("1234", text: $number)
            .accessibilityIdentifier("add-payment-number")
    }
    .onChange(of: brand) { _, found in
        guard let found else { return }
    }
    .accessibilityIdentifier("add-payment-card")`;
    expect(swallowingIdentifiers(swallowing)).toEqual({ offenders: [{ line: 8, stack: "VStack(alignment: .leading, spacing: 14) {" }], read: 1 });

    const contained = swallowing.replace(`.accessibilityIdentifier("add-payment-card")`, `.accessibilityElement(children: .contain)\n    .accessibilityIdentifier("add-payment-card")`);
    expect(swallowingIdentifiers(contained)).toEqual({ offenders: [], read: 1 });

    // Nothing inside with a name of its own: nothing to swallow.
    const plain = `HStack {
        Text("a")
    }
    .accessibilityIdentifier("row")`;
    expect(swallowingIdentifiers(plain)).toEqual({ offenders: [], read: 1 });

    // A control's own label is the control: not a stack.
    const button = `Button {
        go()
    } label: {
        Text("x").accessibilityIdentifier("inner")
    }
    .accessibilityIdentifier("button")`;
    expect(swallowingIdentifiers(button).offenders).toEqual([]);
  });

  it("never replaces what is inside it, anywhere in the app", () => {
    let read = 0;
    const found: string[] = [];
    for (const folder of APP_FOLDERS) {
      for (const { file, text } of swiftSources(folder)) {
        const result = swallowingIdentifiers(text);
        read += result.read;
        for (const o of result.offenders) found.push(`${file}:${o.line} (${o.stack})`);
      }
    }
    // Counts what it read, so a scan that finds nothing to read fails too.
    expect(read).toBeGreaterThan(50);
    expect(found).toEqual([]);
  });
});
