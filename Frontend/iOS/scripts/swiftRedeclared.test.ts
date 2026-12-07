import { describe, expect, it } from "vitest";
import { APP_FOLDERS, codeOnly, swiftSources } from "./swiftSource";

/* A name declared twice in one scope:

       let counts = try XCTUnwrap(low.counts)
       …
       let counts = try await client.call(API.portalCounts, .init())

   A test written beside an older one in the same function took the name the
   older one used further down, and the test target did not build ("invalid
   redeclaration of 'counts'", iOS run 47853762448), so that push reached no
   phone. No Swift compiler runs where this repository is edited, so this
   reads for the shape: a `let` or `var` naming what the same block already
   declared. A `switch`'s cases share a brace and not a scope, so a `case`
   starts afresh; `if let` and `while let` bind inside their own braces, and `guard let` may
   shadow a name of its own scope, which Swift allows. */

/** Each name declared again in a block that already declared it, as "line: name". */
export function redeclared(text: string): string[] {
  const lines = codeOnly(text).split("\n");
  const blocks: Set<string>[] = [new Set()];
  const found: string[] = [];
  lines.forEach((line, index) => {
    const trimmed = line.trim();
    /* A `switch`'s next case, or the other side of an `#if`, starts afresh. */
    if (/^(case\b|default\s*:|#else\b|#elseif\b)/.test(trimmed)) blocks[blocks.length - 1] = new Set();
    /* A plain declaration at the start of a statement: not `if let`, `guard
       let`, `case let`, a closure's parameters or a `for`. */
    const declared = /^(?:(?:private|fileprivate|internal|public|static|nonisolated|lazy|weak|unowned|@\w+(?:\([^)]*\))?)\s+)*(?:let|var)\s+([A-Za-z_]\w*)\b/.exec(trimmed);
    /* `guard let x` may shadow an `x` of its own scope, which Swift allows,
       so it is not counted. */
    const name = declared?.[1];
    if (name && name !== "_") {
      const block = blocks[blocks.length - 1];
      if (block.has(name)) found.push(`${index + 1}: ${name}`);
      block.add(name);
    }
    for (const character of line) {
      if (character === "{") blocks.push(new Set());
      else if (character === "}" && blocks.length > 1) blocks.pop();
    }
  });
  return found;
}

describe("names declared twice in one scope", () => {
  it("finds the shape that broke a build, and leaves cases and branches alone", () => {
    expect(redeclared("func a() {\n  let counts = 1\n  let other = 2\n  let counts = 3\n}\n")).toEqual(["4: counts"]);
    expect(redeclared("func a() {\n  if x {\n    let counts = 1\n  } else {\n    let counts = 2\n  }\n}\n")).toEqual([]);
    expect(redeclared("switch x {\ncase .a:\n  let y = 1\ncase .b:\n  let y = 2\n}\n")).toEqual([]);
    expect(redeclared('func a() {\n  let s = "let s = 1"\n}\n')).toEqual([]);
    expect(redeclared("func a() {\n  let x: Int?\n  x = 1\n  guard let x else { return }\n}\n")).toEqual([]);
    expect(redeclared("enum A {\n  #if DEBUG\n  static let on = true\n  #else\n  static let on = false\n  #endif\n}\n")).toEqual([]);
  });

  it("has none in the app or its tests", () => {
    const sources = APP_FOLDERS.flatMap(swiftSources);
    expect(sources.length).toBeGreaterThan(300);
    const found = sources.flatMap(({ file, text }) => redeclared(text).map((entry) => `${file}:${entry}`));
    expect(found).toEqual([]);
  });
});
