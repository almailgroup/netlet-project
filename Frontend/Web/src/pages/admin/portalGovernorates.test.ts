/**
 * A governorate is stored by its key ("farwaniya", "mubarak-al-kabeer") and
 * drawn by its name in the page's language. The applications desk printed
 * the key ("ahmadi" under "Governorate"), and a store's page offered the
 * governorates in English on the Arabic portal. Each portal page names one
 * through `zoneLabel`.
 */
import { readFileSync, readdirSync } from "node:fs";
import path from "node:path";
import { describe, expect, it } from "vitest";
import { zoneLabel } from "@shared/customer";

const ADMIN = import.meta.dirname;
const sources = readdirSync(ADMIN)
  .filter(name => name.endsWith(".tsx"))
  .map(name => ({ name, text: readFileSync(path.join(ADMIN, name), "utf8") }));

describe("a governorate on the portal", () => {
  it("is named in the page's language", () => {
    expect(zoneLabel("farwaniya", false)).toBe("Farwaniya");
    expect(zoneLabel("farwaniya", true)).toBe("الفروانية");
    expect(zoneLabel("nowhere", true)).toBe("nowhere");
    expect(zoneLabel(null, false)).toBeNull();
  });

  it("is never printed by its key, nor offered in English alone", () => {
    expect(sources.length).toBeGreaterThan(40);
    const raw = sources.filter(({ text }) => /value=\{row\.governorate\}/.test(text)).map(({ name }) => name);
    const english = sources.filter(({ text }) => />\{zone\.label\}</.test(text)).map(({ name }) => name);
    expect(raw).toEqual([]);
    expect(english).toEqual([]);
  });
});
