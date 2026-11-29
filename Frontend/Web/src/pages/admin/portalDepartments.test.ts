/**
 * The portal names every department NetLet keeps, Grocery included.
 *
 * Grocery left the shop on the owner's word and stays in the portal, where a
 * store still files products under it. The products list named a row's
 * department from the shop's list (`categoryMessageKey` over `categoryRail`),
 * so on the Arabic portal a grocery product read "Grocery" in English beside
 * every other department in Arabic. Found on the products list at 390.
 */
import { readFileSync, readdirSync } from "node:fs";
import path from "node:path";
import { describe, expect, it } from "vitest";
import { DEPARTMENTS, departmentByName } from "@shared/commerce/departments";
import { ar } from "@shared/i18n/dictionary";

const roots = ["../../pages/admin", "../../components/admin"].map(dir => path.resolve(import.meta.dirname, dir));

function portalSources(): [string, string][] {
  const out: [string, string][] = [];
  const walk = (dir: string) => {
    for (const entry of readdirSync(dir, { withFileTypes: true })) {
      const full = path.join(dir, entry.name);
      if (entry.isDirectory()) walk(full);
      else if (/\.tsx?$/.test(entry.name) && !entry.name.includes(".test.")) out.push([full, readFileSync(full, "utf8")]);
    }
  };
  roots.forEach(walk);
  return out;
}

describe("a department's name in the portal", () => {
  it("reads the portal's files", () => {
    expect(portalSources().length).toBeGreaterThan(60);
  });

  it("never comes from the shop's list, which leaves Grocery out", () => {
    const offenders = portalSources()
      .filter(([, source]) => /\b(categoryMessageKey|categoryRail)\b/.test(source))
      .map(([file]) => path.basename(file));
    expect(offenders).toEqual([]);
  });

  it("is in Arabic for every department the portal files under", () => {
    for (const department of DEPARTMENTS) {
      const known = departmentByName(department.name);
      expect(known?.label).toBe(department.label);
      expect(ar[known!.label]).toBeTruthy();
    }
  });
});
