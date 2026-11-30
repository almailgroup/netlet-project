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
 *
 * **So is a portal form.** It was left out at first, as its staff's — but a
 * store's people read the portal in Arabic, and declining a return, answering
 * a damage claim, a placement's first day or a maker's page each said "Please
 * fill out this field" in the browser's English over an Arabic page. They use
 * `useFormProblems` and the portal's `Field` error now.
 */
import { readdirSync, readFileSync, statSync } from "node:fs";
import path from "node:path";
import { describe, expect, it } from "vitest";

const SRC = path.resolve(import.meta.dirname, "..");

function files(dir: string, portal = false): string[] {
  return readdirSync(dir).flatMap(name => {
    const full = path.join(dir, name);
    if (statSync(full).isDirectory()) return name === "admin" && !portal ? [] : files(full, portal);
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

/**
 * A button greyed out over a box's words: any `disabled` that reads a box's
 * trimmed text or compares it with "". The guard first read `!x.trim()`
 * alone, and the review queue's Reject, the help page's Ask, /sell's Save
 * (`!form.storeName.trim()`), the applications desk's Reject
 * (`!(reasons[id] ?? "").trim()`) and a price answer got past it.
 */
function greyedOver(source: string): string[] {
  const found: string[] = [];
  /* A dialog's confirm too: `ConfirmDialog`'s `confirmDisabled` greyed the
     commission desk's Decline, a banner's Reject and the account's Delete
     over an empty box, and the guard read only `disabled`. */
  for (const match of source.matchAll(/(?:\bdisabled|confirmDisabled)=\{([^}]*)\}/g)) {
    for (const clause of match[1].split(/\|\||&&/)) {
      /* Or a flag that says a box holds something usable: `!valid` greyed
         the wishlists' number and a stock count with nothing said. */
      /* Or a rule asked inline, `Boolean(messageProblem(body))`: the support
         forms' Send greyed out over an empty message that way. */
      if (!/\.trim\(\)|=== ""|^\s*!(valid|ok)\s*$|Boolean\(\w*[Pp]roblem\(|^\s*\w*[Pp]roblem\([^)]*\)\s*!==?\s*null\s*$|^\s*\w*[Pp]roblems\.length\s*>\s*0\s*$/.test(clause)) continue;
      found.push((clause.replace(/Boolean\(/, "").match(/[a-zA-Z][a-zA-Z0-9.]*/)?.[0] ?? clause.trim()).replace(/\.trim$/, ""));
    }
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
      .flatMap(file => greyedOver(readFileSync(file, "utf8")).map(subject => `${path.relative(SRC, file)} (${subject})`))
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

describe("a portal form", () => {
  const all = [path.join(SRC, "pages", "admin"), path.join(SRC, "components", "admin")]
    .flatMap(dir => files(dir, true))
    .flatMap(file => forms(readFileSync(file, "utf8")).map(form => ({ ...form, file: path.relative(SRC, file) })));

  it("is read", () => {
    expect(all.length).toBeGreaterThan(30);
  });

  it("leaves no problem to the browser", () => {
    const left = all
      .filter(form => BROWSER_CHECKS.test(form.body) && !/\bnoValidate\b/.test(form.open))
      .map(form => `${form.file}:${form.line}`);
    expect(left).toEqual([]);
  });

  /* Fourteen Saves and Sends greyed out over an empty box with no sentence.
     The two left draft something with a model from a box beside them, each
     with a line saying what it drafts from — a helper, like a code box's
     Apply, rather than the form's own button. */
  it("greys no button out over an empty box", () => {
    const greyed = [path.join(SRC, "pages", "admin"), path.join(SRC, "components", "admin")]
      .flatMap(dir => files(dir, true))
      .flatMap(file => greyedOver(readFileSync(file, "utf8")).map(subject => `${path.relative(SRC, file)} (${subject})`))
      .filter(where => ![
        "pages/admin/NewProduct.tsx (draft.title)",
        "pages/admin/GuideEditor.tsx (topic)",
        /* Finding a maker's page by name says "type the product's name first" beside it. */
        "components/admin/PhotoUpload.tsx (productName)",
        /* A device's new name says "Give the device a name." under the box while it is empty. */
        "pages/admin/Devices.tsx (name)",
        /* Each says why under its box as it is typed, and greys only over what it says:
           membership's two figures, a centre's packing rate, a shelf's reorder point. */
        "pages/admin/Membership.tsx (ok)",
        "pages/admin/Fulfilment.tsx (ok)",
        "pages/admin/Stock.tsx (valid)",
        /* A guide's Publish lists what is still missing just above it. */
        "pages/admin/GuideEditor.tsx (problems.length)",
      ].includes(where));
    expect(greyed).toEqual([]);
  });

  /* A section's Save drawn by a helper that took a flag to grey it out by:
     the product editor's details over an empty name, and a store's profile
     over an empty name, its contact over a phone and its payments over an
     IBAN, none read by the `disabled={…}` scan above. */
  it("draws no button through a helper that takes a flag to grey it out by", () => {
    const helpers = [path.join(SRC, "pages"), path.join(SRC, "components")]
      .flatMap(dir => files(dir, true))
      .flatMap(file => {
        const source = readFileSync(file, "utf8");
        return [...source.matchAll(/const (\w*[Bb]utton) = \(/g)].map(match => {
          /* The parameters run to the bracket that closes this one, past any
             `() => void` inside them. */
          let depth = 0;
          let at = match.index! + match[0].length - 1;
          for (; at < source.length; at++) {
            if (source[at] === "(") depth++;
            else if (source[at] === ")" && --depth === 0) break;
          }
          return { where: `${path.relative(SRC, file)} (${match[1]})`, params: source.slice(match.index! + match[0].length, at) };
        });
      });
    expect(helpers.length).toBeGreaterThan(1);
    expect(helpers.filter(helper => /\bdisabled\b/.test(helper.params)).map(helper => helper.where)).toEqual([]);
  });
});
