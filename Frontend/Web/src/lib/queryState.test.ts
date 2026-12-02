import { readFileSync } from "node:fs";
import { describe, expect, it } from "vitest";
import { accessRefused, failedToLoad, failedToLoadNamed, nameRefused } from "./queryState";

describe("failedToLoad", () => {
  it("is false while nothing has failed", () => {
    expect(failedToLoad({ isError: false })).toBe(false);
    expect(failedToLoad({ isError: false, data: [] })).toBe(false);
  });

  it("is true when the first read failed", () => {
    expect(failedToLoad({ isError: true })).toBe(true);
    expect(failedToLoad({ isError: true, data: undefined })).toBe(true);
  });

  it("keeps the answer already drawn when asking again fails", () => {
    expect(failedToLoad({ isError: true, data: { title: "Smart watch" } })).toBe(false);
    /* An answer of nothing is still an answer: a product the server said does not exist. */
    expect(failedToLoad({ isError: true, data: null })).toBe(false);
    expect(failedToLoad({ isError: true, data: [] })).toBe(false);
  });

  it("does not pass another page's placeholder off as this one's answer", () => {
    expect(failedToLoad({ isError: true, data: [1, 2], isPlaceholderData: true })).toBe(true);
    expect(failedToLoad({ isError: false, data: [1, 2], isPlaceholderData: true })).toBe(false);
  });
});

/* A store's, a guide's or a gift list's page asks about the name in its
   address. A name the server refuses outright (a 400-letter store address, a
   three-letter gift token) drew "could not be loaded just now" over a Try
   again that was refused the same way; it names nothing, so it is "not found". */
describe("a name the server refuses", () => {
  const refused = { isError: true, error: { data: { code: "BAD_REQUEST" } } };
  const dropped = { isError: true, error: { data: { code: "INTERNAL_SERVER_ERROR" } } };
  const offline = { isError: true, error: new Error("Failed to fetch") };

  it("is told apart from a read that failed", () => {
    expect(nameRefused(refused)).toBe(true);
    expect(nameRefused(dropped)).toBe(false);
    expect(nameRefused(offline)).toBe(false);
    expect(nameRefused({})).toBe(false);
    expect(nameRefused({ error: null })).toBe(false);
  });

  it("is not found, and a failed read still offers Try again", () => {
    expect(failedToLoadNamed(refused)).toBe(false);
    expect(failedToLoadNamed(dropped)).toBe(true);
    expect(failedToLoadNamed(offline)).toBe(true);
    // What is drawn stays when a refresh fails, as for any read.
    expect(failedToLoadNamed({ ...dropped, data: { name: "Acme" } })).toBe(false);
  });

  it("is the rule every page that reads a name from its address follows", () => {
    const pages = join(__dirname, "..", "pages");
    for (const page of ["Store.tsx", "Guide.tsx", "GiftList.tsx"]) {
      expect(readFileSync(join(pages, page), "utf8"), page).toContain("failedToLoadNamed(");
    }
    // A store and a guide read nothing but the named one: no plain failedToLoad left.
    for (const page of ["Store.tsx", "Guide.tsx"]) {
      expect(readFileSync(join(pages, page), "utf8"), page).not.toMatch(/\bfailedToLoad\(/);
    }
  });
});

/*
 * The rule is only worth having if a new page follows it, so the shapes that
 * broke it are refused in the source: a render branch on `.isError ? (`, and
 * an error state chosen by `error || !data` or `!data || error`, each of which
 * swapped a page already on screen for its error at the first failed refresh.
 */
import { readdirSync, readFileSync } from "node:fs";
import { join } from "node:path";

function sources(dir: string): string[] {
  return readdirSync(dir, { withFileTypes: true }).flatMap(entry => {
    const path = join(dir, entry.name);
    if (entry.isDirectory()) return sources(path);
    return /\.tsx$/.test(entry.name) && !/\.test\./.test(entry.name) ? [path] : [];
  });
}

describe("pages keep what they drew when a refresh fails", () => {
  const root = join(__dirname, "..");
  const files = [...sources(join(root, "pages")), ...sources(join(root, "components"))];

  it("reads every page and component", () => {
    expect(files.length).toBeGreaterThan(200);
  });

  it("draws an error branch through failedToLoad, never on isError or error alone", () => {
    const shapes = [/\.isError\s*\?\s*\(/, /\b\w+\.error\s*\|\|\s*!/, /\|\|\s*\w*\.?error\)\s*(return|\{)/];
    const found = files.flatMap(file =>
      readFileSync(file, "utf8").split("\n").flatMap((line, index) =>
        shapes.some(shape => shape.test(line)) ? [`${file.slice(root.length + 1)}:${index + 1}: ${line.trim()}`] : [],
      ),
    );
    expect(found).toEqual([]);
  });
});

/*
 * QueryGate shows staff the server's own sentence — "column x does not exist"
 * is what tells an administrator to run the migration — and a shopper a line
 * of ours. Left at its default on a shop page, it showed a shopper "Unexpected
 * token 'd', "down" is not valid JSON" under their saved items.
 */
describe("a shop page never shows a shopper the server's own words", () => {
  const root = join(__dirname, "..");
  const shop = [...sources(join(root, "pages")), ...sources(join(root, "components"))]
    .filter(file => !/[/\\](admin)[/\\]/.test(file));

  it("gives every QueryGate outside the portal the shopper's audience", () => {
    const found = shop.flatMap(file =>
      readFileSync(file, "utf8").split("\n").flatMap((line, index) =>
        /<QueryGate\b/.test(line) && !/audience="shopper"/.test(line) ? [`${file.slice(root.length + 1)}:${index + 1}`] : [],
      ),
    );
    expect(found).toEqual([]);
  });
});

/* A store's owner opening another store's product (an old link, a notice, an
   address shared by NetLet) was refused with a 403, and the editor drew "This
   page could not load" with no heading over a Try again refused the same way.
   Found by sweeping the portal as a second store's owner. */
describe("a thing the account may not open", () => {
  const forbidden = { isError: true, error: { data: { code: "FORBIDDEN" } } };
  it("is told apart from a read that failed", () => {
    expect(accessRefused(forbidden)).toBe(true);
    expect(accessRefused({ isError: true, error: { data: { code: "INTERNAL_SERVER_ERROR" } } })).toBe(false);
    expect(accessRefused({ isError: true, error: new Error("Failed to fetch") })).toBe(false);
    expect(accessRefused({})).toBe(false);
  });

  it("is read as not found by the product editor", () => {
    const editor = readFileSync(new URL("../pages/admin/ProductEditor.tsx", import.meta.url), "utf8");
    expect(editor).toMatch(/accessRefused\(product\)/);
  });
});
