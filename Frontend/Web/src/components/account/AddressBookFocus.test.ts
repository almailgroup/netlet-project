/**
 * Deleting an address leaves the keyboard on the book, not the page's body.
 *
 * The question hands focus back to the address's Delete button, and the
 * deletion then removes that button with its card — so focus fell to <body>,
 * and the next Tab started from the top of the page. It goes to "Add an
 * address" once the book is read again, the one button always there. Found by
 * deleting an address by keyboard at 1440.
 */
import { readFileSync } from "node:fs";
import { describe, expect, it } from "vitest";

const source = readFileSync(new URL("./AddressBook.tsx", import.meta.url), "utf8");

describe("deleting an address", () => {
  it("hands the keyboard to Add an address once the book is read again", () => {
    const success = source.slice(source.indexOf("const remove = trpc.customer.addresses.remove.useMutation"), source.indexOf("onError: refused"));
    expect(success).toMatch(/await refresh\(\);\s*addButton\.current\?\.focus\(\);/);
    expect(source).toMatch(/<button\s+ref=\{addButton\}/);
  });
});
