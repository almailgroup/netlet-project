/**
 * A typed term inside `LIKE`, as itself (`likePattern.ts`) — and no search in
 * `Backend/src` built the old way, with the term written straight into the
 * pattern, where `%` and `_` are wildcards.
 */
import { readFileSync, readdirSync, statSync } from "node:fs";
import path from "node:path";
import { describe, expect, it } from "vitest";
import { likeContains, likeEndsWith, searchTerm } from "./likePattern";

describe("a term inside LIKE", () => {
  it("escapes the wildcards and the escape character", () => {
    expect(likeContains("50%")).toBe("%50\\%%");
    expect(likeContains("a_b")).toBe("%a\\_b%");
    expect(likeContains("c:\\x")).toBe("%c:\\\\x%");
    expect(likeEndsWith("/media/a_b.webp")).toBe("%/media/a\\_b.webp");
  });

  it("reads what was typed as the search compares it", () => {
    expect(searchTerm("  BATT-١  ")).toBe("batt-1");
    expect(searchTerm("۵۰")).toBe("50");
    expect(searchTerm(undefined)).toBe("");
  });
});

function sources(dir: string): string[] {
  return readdirSync(dir).flatMap(name => {
    const full = path.join(dir, name);
    if (statSync(full).isDirectory()) return sources(full);
    return name.endsWith(".ts") && !name.endsWith(".test.ts") ? [full] : [];
  });
}

describe("every search in Backend/src", () => {
  const files = sources(path.resolve(import.meta.dirname, "../Backend/src"));

  it("reads the files it guards", () => {
    expect(files.length).toBeGreaterThan(100);
  });

  /* `like ${`%${term}%`}`: the term's own % and _ became wildcards, so a search
     for "_" listed every product, store, person and invoice. */
  it("puts a typed term into LIKE only through likeContains", () => {
    const offenders = files.filter(file => /like \$\{`%\$\{/.test(readFileSync(file, "utf8")));
    expect(offenders.map(file => path.relative(process.cwd(), file))).toEqual([]);
  });
});
