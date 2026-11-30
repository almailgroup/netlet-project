/**
 * How to start a return names every press it takes.
 *
 * Three sentences told a shopper to "tick the item's circle and press Return",
 * but the circles are drawn only after "Edit order" is pressed, on the website
 * and in the app — so somebody following them found no circle to tick. Each
 * now says to press Edit order first, in both languages and every plural form.
 */
import { describe, expect, it } from "vitest";
import { en, ar } from "./dictionary";
import { laterEn, laterAr } from "./laterMessages";
import { PLURAL_FORMS } from "./plurals";

const KEYS = ["returns.howTo", "help.a.returns", "returnsPage.startNote", "returns.mineEmptyNote"] as const;

function sentence(locale: "en" | "ar", key: string): string {
  const first = (locale === "en" ? en : ar)[key as keyof typeof en];
  if (first) return first;
  return (locale === "en" ? laterEn : laterAr)[key as keyof typeof laterEn] as string;
}

describe("how to start a return", () => {
  for (const key of KEYS) {
    it(`${key} says to press Edit order first`, () => {
      expect(sentence("en", key)).toContain("Edit order");
      expect(sentence("ar", key)).toContain("«إدارة الطلب»");
      const forms = PLURAL_FORMS[key as keyof typeof PLURAL_FORMS];
      for (const text of Object.values(forms?.en ?? {})) expect(text).toContain("Edit order");
      for (const text of Object.values(forms?.ar ?? {})) expect(text).toContain("«إدارة الطلب»");
    });
  }

  it("no longer sends anybody to a circle that is not drawn", () => {
    for (const key of KEYS) expect(sentence("en", key)).not.toMatch(/circle/);
  });
});

describe("how to change the language", () => {
  /* It said "use the language button in the header", which a phone's header
     has not carried since the area took its place; on a phone it is the
     account's Quick settings. */
  it("says where it is on a phone as well as on a computer", () => {
    expect(en["help.a.language"]).toContain("Quick settings");
    expect(ar["help.a.language"]).toContain("«إعدادات سريعة»");
  });
});
