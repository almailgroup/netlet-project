/**
 * Two rules about raw `sql` fragments that every test passed while they were
 * broken, because each was valid SQL answering a different question.
 *
 * A raw `sql` fragment carrying `or` must bracket itself.
 *
 * Drizzle's `and(a, b)` joins its conditions with " and " and wraps the whole,
 * but not each one — so `and(scope, sql\`x or y\`)` reads "scope and x, or y",
 * and the scope stops applying to half the rows. That is how a vendor's
 * low-stock list came to show every other store's low variants. A fragment
 * that starts with "(" cannot be split that way, wherever it ends up.
 *
 * And a subquery among the selected fields names the outer query's columns
 * through `outer()`. Drizzle writes a selected column bare when the query has
 * one table and no join, so `where ${items.listId} = ${lists.id}` became
 * `where list_id = id` — the inner table's own id — and every wishlist read
 * "0 items". See `sqlRefs.ts`.
 */
import { readFileSync, readdirSync, statSync } from "node:fs";
import path from "node:path";
import { describe, expect, it } from "vitest";

/* All of Backend/src — core, routes and services — not only the folder this test sits in. */
const ROOT = path.resolve(import.meta.dirname, "..");

function sources(dir: string): string[] {
  return readdirSync(dir).flatMap(name => {
    const full = path.join(dir, name);
    if (statSync(full).isDirectory()) return sources(full);
    return name.endsWith(".ts") && !name.endsWith(".test.ts") ? [full] : [];
  });
}

/*
 * The template's own text with every `${…}` replaced by X. A regex stopping at
 * the next backtick cannot do this: a search fragment interpolates a template
 * literal of its own (`${`%${term}%`}`), the regex stopped at that inner
 * backtick, and the `or` after it was never seen — which is how a seller's
 * product search came to return every other store's products while this test
 * passed.
 */
function readTemplate(text: string, start: number): { body: string; end: number } {
  let body = "";
  let i = start;
  while (i < text.length) {
    const ch = text[i];
    if (ch === "\\") { body += text.slice(i, i + 2); i += 2; continue; }
    if (ch === "`") return { body, end: i + 1 };
    if (ch === "$" && text[i + 1] === "{") { body += "X"; i = skipExpression(text, i + 2); continue; }
    body += ch;
    i += 1;
  }
  return { body, end: i };
}

/** Past the `}` that closes an interpolation, stepping over strings and nested templates. */
function skipExpression(text: string, start: number): number {
  let depth = 1;
  let i = start;
  while (i < text.length && depth > 0) {
    const ch = text[i];
    if (ch === "`") { i = readTemplate(text, i + 1).end; continue; }
    if (ch === "'" || ch === '"') {
      i += 1;
      while (i < text.length && text[i] !== ch) i += text[i] === "\\" ? 2 : 1;
      i += 1;
      continue;
    }
    if (ch === "{") depth += 1;
    if (ch === "}") depth -= 1;
    i += 1;
  }
  return i;
}

function sqlFragments(text: string): string[] {
  const bodies: string[] = [];
  let at = text.indexOf("sql`");
  while (at !== -1) {
    const { body, end } = readTemplate(text, at + 4);
    bodies.push(body.trim());
    at = text.indexOf("sql`", end);
  }
  return bodies;
}

describe("raw SQL fragments", () => {
  it("are read whole, nested templates and all", () => {
    expect(sqlFragments("x = sql`lower(${a}) like ${`%${term}%`} or ${b} like ${`%${term}%`}`;")).toEqual(["lower(X) like X or X like X"]);
    expect(sqlFragments("sql`(${a} or ${b})` + sql`count(*)`")).toEqual(["(X or X)", "count(*)"]);
  });

  it("bracket any `or` they carry", () => {
    const offenders: string[] = [];
    for (const file of sources(ROOT)) {
      const text = readFileSync(file, "utf-8");
      for (const body of sqlFragments(text)) {
        if (/\sor\s/i.test(body) && !body.startsWith("(")) offenders.push(`${path.relative(ROOT, file)}: ${body.slice(0, 80)}`);
      }
    }
    expect(offenders).toEqual([]);
  });
});

/*
 * Fragments written as a field's value — `name: sql<…>\`(select …)\`` — with
 * every interpolated expression kept, so the tables a subquery reads and the
 * columns it names can be told apart.
 */
function selectedFragments(text: string): { body: string; expressions: string[] }[] {
  const found: { body: string; expressions: string[] }[] = [];
  for (const match of text.matchAll(/\w+:\s*sql(?:<[^`\n]*>)?`/g)) {
    const expressions: string[] = [];
    let body = "";
    let i = (match.index ?? 0) + match[0].length;
    while (i < text.length && text[i] !== "`") {
      if (text[i] === "\\") { i += 2; continue; }
      if (text[i] === "$" && text[i + 1] === "{") {
        const end = skipExpression(text, i + 2);
        expressions.push(text.slice(i + 2, end - 1).trim());
        body += "X";
        i = end;
        continue;
      }
      body += text[i];
      i += 1;
    }
    found.push({ body, expressions });
  }
  return found;
}

/** A selected subquery's columns of a table it does not itself read — the outer query's. */
function bareOuterColumns(fragment: { body: string; expressions: string[] }): string[] {
  if (!/\(\s*select\b/i.test(fragment.body)) return [];
  const tables = new Set(fragment.expressions.filter(expression => /^\w+$/.test(expression)));
  return fragment.expressions.filter(expression => {
    const column = /^(\w+)\.\w+$/.exec(expression);
    return column !== null && !tables.has(column[1]);
  });
}

describe("selected subqueries", () => {
  it("are found with their expressions, and a bare outer column is named", () => {
    const [bare] = selectedFragments("itemCount: sql<number>`(select count(*)::int from ${items} where ${items.listId} = ${lists.id})`,");
    expect(bare.expressions).toEqual(["items", "items.listId", "lists.id"]);
    expect(bareOuterColumns(bare)).toEqual(["lists.id"]);
    const [named] = selectedFragments("itemCount: sql<number>`(select count(*)::int from ${items} where ${items.listId} = ${outer(lists.id)})`,");
    expect(bareOuterColumns(named)).toEqual([]);
  });

  it("name the outer query's columns through outer()", () => {
    const offenders: string[] = [];
    let read = 0;
    for (const file of sources(ROOT)) {
      for (const fragment of selectedFragments(readFileSync(file, "utf-8"))) {
        if (/\(\s*select\b/i.test(fragment.body)) read += 1;
        for (const column of bareOuterColumns(fragment)) offenders.push(`${path.relative(ROOT, file)}: ${column}`);
      }
    }
    /* A guard that finds nothing passes, so it counts what it read. */
    expect(read).toBeGreaterThanOrEqual(8);
    expect(offenders).toEqual([]);
  });
});

/*
 * A raw fragment never carries a JavaScript Date. Drizzle's column helpers
 * (`lt`, `lte`, `gte`…) map a Date through the column's own encoder; a value
 * written straight into `sql\`…\`` goes to the driver as it is, and
 * postgres.js refuses a Date there ("The "string" argument must be of type
 * string … Received an instance of Date") while PGlite, which every test here
 * runs on, takes it. So a claim on a wishlist 500ed on the live site with
 * every test green, and the auto purchase desk's count of what is due did the
 * same against the local Postgres. This reads every fragment's interpolations
 * and fails on one the same file declares as a Date.
 */
function fragmentExpressions(text: string): string[] {
  const found: string[] = [];
  for (const match of text.matchAll(/\bsql(?:<[^`\n]*>)?`/g)) {
    let i = (match.index ?? 0) + match[0].length;
    while (i < text.length && text[i] !== "`") {
      if (text[i] === "\\") { i += 2; continue; }
      if (text[i] === "$" && text[i + 1] === "{") {
        const end = skipExpression(text, i + 2);
        found.push(text.slice(i + 2, end - 1).trim());
        i = end;
        continue;
      }
      i += 1;
    }
  }
  return found;
}

/** Names the file declares as a Date: typed so, or made with `new Date(`. */
function dateNames(text: string): Set<string> {
  const names = new Set<string>();
  for (const match of text.matchAll(/\b(\w+)\s*\??:\s*Date\b(?!\w)/g)) names.add(match[1]);
  for (const match of text.matchAll(/\b(\w+)\s*(?::\s*\w+\s*)?=\s*new Date\(/g)) names.add(match[1]);
  return names;
}

function datesInFragments(text: string): string[] {
  const dates = dateNames(text);
  return fragmentExpressions(text).filter(expression => dates.has(expression) || /^new Date\(/.test(expression));
}

describe("dates in raw fragments", () => {
  it("are found when the file declares the value a Date", () => {
    expect(datesInFragments("async function f(now = new Date()) { return sql`${t.at} <= ${now}`; }")).toEqual(["now"]);
    expect(datesInFragments("function f(since: Date) { return sql`${t.at} > ${since}`; }")).toEqual(["since"]);
    expect(datesInFragments("const x = sql`${t.at} < ${new Date()}`;")).toEqual(["new Date()"]);
    expect(datesInFragments("function f(day: string) { return sql`${t.day} < ${day}::date`; }")).toEqual([]);
    expect(datesInFragments("function f(now = new Date()) { return and(lte(t.at, now), sql`${t.status} = 'active'`); }")).toEqual([]);
  });

  it("never carry a Date", () => {
    const offenders: string[] = [];
    let read = 0;
    for (const file of sources(ROOT)) {
      const text = readFileSync(file, "utf-8");
      read += fragmentExpressions(text).length;
      for (const expression of datesInFragments(text)) offenders.push(`${path.relative(ROOT, file)}: \${${expression}}`);
    }
    /* A guard that finds nothing passes, so it counts what it read. */
    expect(read).toBeGreaterThan(500);
    expect(offenders).toEqual([]);
  });
});
