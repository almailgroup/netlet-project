/**
 * An awaited mutation is caught.
 *
 * A mutation's own `onError` says a refusal, but `mutateAsync` still rejects,
 * and awaited in a click handler with no `catch` the rejection escapes as
 * "Uncaught (in promise)" — a console error on every refused press, which the
 * browser sweeps count as a fault. "Send for review" on /sell was the one left
 * (`try … finally`). Each `await x.mutateAsync(` must sit inside a `try` whose
 * block is followed by `catch`, or carry its own `.catch(` or `.then(…, …)`.
 */
import { readFileSync, readdirSync, statSync } from "node:fs";
import path from "node:path";
import { describe, expect, it } from "vitest";

const root = path.resolve(import.meta.dirname, "..");

function files(dir: string): string[] {
  return readdirSync(dir).flatMap(name => {
    const at = path.join(dir, name);
    if (statSync(at).isDirectory()) return files(at);
    return /\.(tsx?|ts)$/.test(name) && !/\.test\./.test(name) ? [at] : [];
  });
}

/** The index just past the block that opens at `open` (a `{`). */
function blockEnd(source: string, open: number): number {
  let depth = 0;
  for (let at = open; at < source.length; at++) {
    if (source[at] === "{") depth++;
    else if (source[at] === "}" && --depth === 0) return at + 1;
  }
  return source.length;
}

function caught(source: string, at: number): boolean {
  const statement = source.slice(at, source.indexOf(";", at) + 1 || source.length);
  if (/\)\s*\.(catch|then)\(/.test(statement)) return true;
  let from = at;
  for (;;) {
    const tryAt = source.lastIndexOf("try {", from);
    if (tryAt < 0) return false;
    const end = blockEnd(source, source.indexOf("{", tryAt));
    if (end > at && /^\s*catch\b/.test(source.slice(end))) return true;
    from = tryAt - 1;
  }
}

describe("an awaited mutation", () => {
  const found: string[] = [];
  const loose: string[] = [];
  for (const file of files(root)) {
    const source = readFileSync(file, "utf8");
    for (const match of source.matchAll(/await\s+[\w.]+\.mutateAsync\(/g)) {
      const where = `${path.relative(root, file)}:${source.slice(0, match.index).split("\n").length}`;
      found.push(where);
      if (!caught(source, match.index!)) loose.push(where);
    }
  }

  it("reads the web app's awaited mutations", () => {
    expect(found.length).toBeGreaterThan(12);
  });

  it("is caught", () => {
    expect(loose).toEqual([]);
  });
});
