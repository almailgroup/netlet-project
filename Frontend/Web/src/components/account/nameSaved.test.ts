/**
 * A name saved on "Your profile" is the name the page then shows.
 *
 * The row draws the first and last name from the profile's details
 * (`customer.details.get`), and saving read only the session again
 * (`auth.me`). For an account whose parts were already stored, the page went
 * on showing the old name after "Name saved." — found by saving it twice
 * (`.scratch/name-row.mjs`: Tester6910 saved, Tester3016 shown).
 */
import { readFileSync } from "node:fs";
import { resolve } from "node:path";
import { describe, expect, it } from "vitest";

describe("saving the name", () => {
  it("reads the profile's details again, where the row takes the name from", () => {
    const source = readFileSync(resolve(__dirname, "ProfileManager.tsx"), "utf8");
    const call = source.indexOf("<NameEditor");
    expect(call).toBeGreaterThan(-1);
    const saved = source.slice(source.indexOf("onSaved={", call), source.indexOf("onCancel=", call));
    const name = saved.match(/onSaved=\{\(\) => \{ (\w+)\(\);/)?.[1];
    expect(name, "onSaved calls a refresh first").toBeTruthy();
    const body = source.slice(source.indexOf(`const ${name} = `), source.indexOf(";\n", source.indexOf(`const ${name} = `)) + 200);
    expect(body).toContain("utils.customer.details.get.invalidate()");
    expect(body).toContain("utils.auth.me.invalidate()");
  });
});
