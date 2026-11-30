import { readdirSync, readFileSync } from "node:fs";
import { join } from "node:path";
import { describe, expect, it } from "vitest";

/* A page that reads a row's id from its address (`/admin/products/:id`,
   `/pay/test/:id`) reads it by the one rule, `rowIdFromAddress`. Each page
   had its own — `Number()` alone, or that and "a whole number above nothing",
   one with the bound copied in — and the four editors without the bound drew
   `/admin/products/2147483648` as "This page could not load" over a Try again
   the server refused the same way. */

function sources(dir: string): string[] {
  return readdirSync(dir, { withFileTypes: true }).flatMap(entry => {
    const path = join(dir, entry.name);
    if (entry.isDirectory()) return sources(path);
    return /\.tsx$/.test(entry.name) && !/\.test\./.test(entry.name) ? [path] : [];
  });
}

describe("an id read from an address", () => {
  const root = join(__dirname, "..");
  const files = [...sources(join(root, "pages")), ...sources(join(root, "components"))];
  const text = (file: string) => readFileSync(file, "utf8");
  const short = (file: string) => file.slice(root.length + 1);

  it("is read by rowIdFromAddress on every page whose address carries one", () => {
    const withId = files.filter(file => /useRoute\("[^"]*\/:id"\)/.test(text(file)));
    // The four editors and the test payment page: a scan that finds none has read nothing.
    expect(withId.length).toBeGreaterThanOrEqual(5);
    expect(withId.filter(file => !text(file).includes("rowIdFromAddress(")).map(short)).toEqual([]);
  });

  it("is never Number() of the address's own text, nor a copy of the bound", () => {
    const shapes = [/Number\(\s*params\b/, /2_147_483_647|2147483647/];
    const found = files.flatMap(file =>
      text(file).split("\n").flatMap((line, index) => (shapes.some(shape => shape.test(line)) ? [`${short(file)}:${index + 1}: ${line.trim()}`] : [])),
    );
    expect(files.length).toBeGreaterThan(200);
    expect(found).toEqual([]);
  });
});
