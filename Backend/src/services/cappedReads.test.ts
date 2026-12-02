/**
 * A read capped at a ceiling says which rows it kept.
 *
 * The finance report, the payout schedule and the portal's dashboard each read
 * up to a ceiling of order lines and said "Showing the most recent lines only"
 * when they reached it — with no ordering at all, so which twenty thousand
 * lines were summed was whatever Postgres handed back first, and a busy shop's
 * totals could change between two loads of one page. A ceiling decides which
 * rows exist for the page, so it needs an ordering as much as a page does.
 *
 * PGlite hands rows back in the order they were written whatever the query
 * says, so no test against it could fail on this; it reads the source, as
 * `orderTies.test.ts` does.
 */
import { readFileSync, readdirSync, statSync } from "node:fs";
import path from "node:path";
import { describe, expect, it } from "vitest";

/* All of Backend/src — core, routes and services. */
const ROOT = path.resolve(import.meta.dirname, "..");

function sources(dir: string): string[] {
  return readdirSync(dir).flatMap(name => {
    const full = path.join(dir, name);
    if (statSync(full).isDirectory()) return sources(full);
    return name.endsWith(".ts") && !name.endsWith(".test.ts") ? [full] : [];
  });
}

/**
 * Each `.limit(…CEILING…)` and the chain in front of it: from the nearest
 * `.from(` before it, which is where a query's ordering has to sit.
 */
export function cappedChains(text: string): { ceiling: string; chain: string }[] {
  const found: { ceiling: string; chain: string }[] = [];
  const limit = /\.limit\(([^)]*CEILING[^)]*)\)/g;
  for (let match = limit.exec(text); match; match = limit.exec(text)) {
    const from = text.lastIndexOf(".from(", match.index);
    found.push({ ceiling: match[1].trim(), chain: from === -1 ? "" : text.slice(from, match.index) });
  }
  return found;
}

describe("a read capped at a ceiling", () => {
  it("reads the chain in front of the cap", () => {
    const text = "db.select().from(a).where(x).orderBy(desc(a.id)).limit(LINE_CEILING + 1); db.select().from(b).limit(SHELF_CEILING);";
    expect(cappedChains(text)).toEqual([
      { ceiling: "LINE_CEILING + 1", chain: ".from(a).where(x).orderBy(desc(a.id))" },
      { ceiling: "SHELF_CEILING", chain: ".from(b)" },
    ]);
  });

  it("is ordered everywhere in Backend/src/", () => {
    const read = sources(ROOT).flatMap(file =>
      cappedChains(readFileSync(file, "utf8")).map(each => ({ file: path.relative(ROOT, file), ...each })));
    /* A guard that finds nothing passes, so it counts what it read. */
    expect(read.length).toBeGreaterThanOrEqual(10);
    const unordered = read.filter(each => !each.chain.includes(".orderBy(")).map(each => `${each.file}: limit(${each.ceiling})`);
    expect(unordered).toEqual([]);
  });
});
