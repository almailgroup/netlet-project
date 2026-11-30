import { readFileSync } from "node:fs";
import { join } from "node:path";
import { describe, expect, it } from "vitest";

/* A name with no space in it — a seller's 120-letter product title, a store's
   name written as one word, a street typed without spaces — pushed the page
   sideways on a phone: the product page by 1,277px, its "Sold by" line, and
   the address book's cards. Found by lengthening names in a scratch database
   and measuring every page and overlay at 320 in both languages
   (`.scratch/long-overlays.mjs`). */
const src = join(__dirname, "..");
const read = (path: string) => readFileSync(join(src, path), "utf8");

describe("a name longer than its line", () => {
  it("breaks rather than overflowing, everywhere", () => {
    const css = read("index.css");
    const base = css.slice(css.indexOf("@layer base {"));
    const body = base.slice(base.indexOf("\n  body {"), base.indexOf("\n  }", base.indexOf("\n  body {")));
    // `break-word`, never `anywhere`: no box's own smallest width changes, so no column shrinks to a letter.
    expect(body).toMatch(/overflow-wrap:\s*break-word;/);
    expect(body).not.toMatch(/overflow-wrap:\s*anywhere/);
  });

  it("can shrink to its row where it is a flex or grid item", () => {
    // The product page's seller line, in a wrapping row beside the store's badges.
    const product = read("pages/ProductDetail.tsx");
    expect(product).toMatch(/<Link href=\{`\/stores\/\$\{encodeURIComponent\(product\.vendorSlug\)\}`\} className="min-w-0 /);
    // The address book: each card is a grid item, and its label a flex item.
    const book = read("components/account/AddressBook.tsx");
    expect(book).toMatch(/<li key=\{row\.id\} className=\{`min-w-0 /);
    expect(book).toContain('<span dir="auto" className="min-w-0">{row.label}</span>');
  });

  it("is cut by the portal's dropdown rather than widening the form", () => {
    // A field is a grid item: with a store's 63-letter name chosen, the new-product
    // form was 259px wider than a phone until the field could shrink to its column.
    const kit = read("components/admin/ui.tsx");
    const field = kit.slice(kit.indexOf("export function Field("));
    expect(field.slice(0, field.indexOf("<label"))).toMatch(/<div className=\{`min-w-0 \$\{className\}`\}>/);
    // And the dropdown's own words end in "…" once its box may shrink.
    expect(read("components/ui/Select.tsx")).toMatch(/<span className=\{`min-w-0 truncate /);
  });
});
