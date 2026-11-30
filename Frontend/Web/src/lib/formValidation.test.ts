/**
 * A shop form says its own problems, never the browser's.
 *
 * A `<form>` the browser validates (no `noValidate`) answers an empty
 * `required` box, an email without an @ or a date out of its `min`/`max` with
 * its own bubble — "Please fill out this field", in the browser's language
 * rather than the page's, gone the moment the pointer moves and read by no
 * screen reader the shop wrote for. The help page's "Find an order" and
 * Subscribe & Save's first delivery did. A shop form is `noValidate` and
 * says its problems under the box with the press, as the sign-in form does.
 * The portal is left out: its forms are its staff's.
 */
import { readdirSync, readFileSync, statSync } from "node:fs";
import path from "node:path";
import { describe, expect, it } from "vitest";

const SRC = path.resolve(import.meta.dirname, "..");

function files(dir: string): string[] {
  return readdirSync(dir).flatMap(name => {
    const full = path.join(dir, name);
    if (statSync(full).isDirectory()) return name === "admin" ? [] : files(full);
    return name.endsWith(".tsx") && !name.includes(".test.") ? [full] : [];
  });
}

/** Each `<form …>…</form>` in a file, by its opening tag and its body. */
function forms(source: string): { open: string; body: string; line: number }[] {
  const found: { open: string; body: string; line: number }[] = [];
  for (const match of source.matchAll(/<form\b/g)) {
    const start = match.index!;
    let depth = 0;
    let at = start;
    let openEnd = -1;
    /* The opening tag ends at the first `>` outside braces. */
    for (; at < source.length; at++) {
      const char = source[at];
      if (char === "{") depth++;
      else if (char === "}") depth--;
      else if (char === ">" && depth === 0) { openEnd = at + 1; break; }
    }
    const close = source.indexOf("</form>", openEnd);
    found.push({
      open: source.slice(start, openEnd),
      body: source.slice(openEnd, close < 0 ? source.length : close),
      line: source.slice(0, start).split("\n").length,
    });
  }
  return found;
}

/** What makes the browser step in: a required box, an email's shape, a number's or a date's bounds. */
const BROWSER_CHECKS = /\srequired[\s/>={]|type="(email|url)"|\smin=\{|\smax=\{|\spattern=/;

describe("a shop form", () => {
  const all = files(path.join(SRC, "pages")).concat(files(path.join(SRC, "components")))
    .flatMap(file => forms(readFileSync(file, "utf8")).map(form => ({ ...form, file: path.relative(SRC, file) })));

  it("is read", () => {
    expect(all.length).toBeGreaterThan(15);
  });

  /* Greyed out with no sentence beside it is the other way a form keeps its
     problem to itself: a new wishlist's Create and a price ask's Send were,
     while their box was empty. The one left is a code box's Apply, which sits
     in the box it applies and does nothing else. */
  it("greys no button out over an empty box", () => {
    const greyed = files(path.join(SRC, "pages")).concat(files(path.join(SRC, "components")))
      .flatMap(file => [...readFileSync(file, "utf8").matchAll(/disabled=\{[^}]*!\s*([a-zA-Z]+)\.trim\(\)/g)]
        .map(match => `${path.relative(SRC, file)} (${match[1]})`))
      .filter(where => where !== "components/cart/BagSavings.tsx (draft)");
    expect(greyed).toEqual([]);
  });

  it("leaves no problem to the browser", () => {
    const left = all
      .filter(form => BROWSER_CHECKS.test(form.body) && !/\bnoValidate\b/.test(form.open))
      .map(form => `${form.file}:${form.line}`);
    expect(left).toEqual([]);
  });
});
