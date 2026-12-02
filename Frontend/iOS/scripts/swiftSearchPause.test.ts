import { readdirSync, readFileSync } from "node:fs";
import path from "node:path";
import { describe, expect, it } from "vitest";

/* A search that waits for typing to pause has to drop the wait before it.

       .onChange(of: search) { Task { try? await Task.sleep(for: .milliseconds(300)); await reload() } }

   started a reload 300ms after every letter and dropped none of them: typing
   "wireless" was eight requests, each reading the box at its own moment, and
   an answer for "wir" landing after the one for "wireless" left the portal's
   product list showing the shorter search under the longer one. A wait is
   either `.task(id:)`, which SwiftUI cancels when the term changes, or a Task
   kept and cancelled (`searching?.cancel()`), or one that checks the term is
   still what it was after sleeping (`guard term == search`). This reads every
   view for the shape that does none of them: an `.onChange` whose own body is
   a Task that sleeps and then acts. */

const IOS = path.resolve(import.meta.dirname, "..");

function swiftSources(dir: string): { file: string; text: string }[] {
  return readdirSync(dir, { withFileTypes: true }).flatMap((entry) => {
    const full = path.join(dir, entry.name);
    if (entry.isDirectory()) return entry.name.startsWith(".") ? [] : swiftSources(full);
    return entry.name.endsWith(".swift") ? [{ file: path.relative(IOS, full), text: readFileSync(full, "utf-8") }] : [];
  });
}

const UNDROPPED = /\.onChange\(of: \w+\)\s*\{\s*Task\s*\{\s*try\? await Task\.sleep\([^)]*\)\)?;?\s*await \w+\(\)\s*\}\s*\}/g;

describe("the app's searches", () => {
  it("drop the wait before a new letter, rather than asking for every one", () => {
    const sources = swiftSources(path.join(IOS, "NetLet"));
    expect(sources.length).toBeGreaterThan(200);
    const found = sources.flatMap(({ file, text }) => [...text.matchAll(UNDROPPED)].map(match => `${file}: ${match[0]}`));
    expect(found).toEqual([]);
  });

  it("finds the shape it is looking for", () => {
    const old = ".onChange(of: search) { Task { try? await Task.sleep(for: .milliseconds(300)); await reload() } }";
    expect(old.match(UNDROPPED)).toHaveLength(1);
  });
});
