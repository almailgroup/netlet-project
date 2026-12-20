import { readdirSync, readFileSync } from "node:fs";
import path from "node:path";

/* What the Swift scans in this folder share: the app's sources, and a copy of
   each with its strings and comments blanked out so a scan reads code alone.
   A file of its own rather than exported from one test, which would run that
   test's cases again in every file importing it. */

export const IOS = path.resolve(import.meta.dirname, "..");
export const APP_FOLDERS = ["NetLet", "NetLetShared", "NetLetWidgets", "NetLetTests", "NetLetUITests"].map((folder) => path.join(IOS, folder));

export function swiftSources(dir: string): { file: string; text: string }[] {
  return readdirSync(dir, { withFileTypes: true }).flatMap((entry) => {
    const full = path.join(dir, entry.name);
    if (entry.isDirectory()) return entry.name.startsWith(".") ? [] : swiftSources(full);
    return entry.name.endsWith(".swift") ? [{ file: path.relative(IOS, full), text: readFileSync(full, "utf-8") }] : [];
  });
}

/** The index just past the string that opens at `at`, interpolations and the strings inside them included. */
export function pastString(text: string, at: number): number {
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
