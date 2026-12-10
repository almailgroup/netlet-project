import { describe, expect, it } from "vitest";
import { translate, type MessageKey } from "./dictionary";
import { ar, en } from "./everyMessage";
import { PLURAL_FORMS, pluralCategory } from "./plurals";
import { RETURN_WINDOW_DAYS } from "../commerce/returns";
import { ASK_WINDOW_DAYS } from "../commerce/priceOffers";
import { DELIVERY_RATING_WINDOW_DAYS } from "../commerce/deliveryRatings";
import { CLAIM_WINDOW_DAYS } from "../commerce/damageClaims";
import { PRODUCT_LINK_DAYS } from "../commerce/referral";

const placeholders = (text: string) => new Set([...text.matchAll(/\{(\w+)\}/g)].map(match => match[1]));

describe("Arabic counts", () => {
  it("says each band in its own form", () => {
    const say = (count: number) => translate("ar", "browse.countMany", { count });
    expect(say(2)).toBe("منتجان");
    expect(say(3)).toBe("3 منتجات");
    expect(say(10)).toBe("10 منتجات");
    expect(say(11)).toBe("11 منتجاً");
    expect(say(99)).toBe("99 منتجاً");
    expect(say(100)).toBe("100 منتج");
    expect(say(103)).toBe("103 منتجات");
  });

  it("counts a driver's minutes in their own form", () => {
    /* "قبل 4 دقيقة" on every app's tracking card until these were added. */
    expect(translate("ar", "tracking.updated", { minutes: 1 })).toBe("حُدّث الموقع قبل دقيقة");
    expect(translate("ar", "tracking.updated", { minutes: 2 })).toBe("حُدّث الموقع قبل دقيقتين");
    expect(translate("ar", "tracking.updated", { minutes: 4 })).toBe("حُدّث الموقع قبل 4 دقائق");
    expect(translate("ar", "tracking.updated", { minutes: 12 })).toBe("حُدّث الموقع قبل 12 دقيقة");
    expect(translate("ar", "tracking.band", { low: 5, high: 10 })).toBe("على بُعد 5 إلى 10 دقائق تقريباً");
    expect(translate("ar", "tracking.band", { low: 15, high: 20 })).toBe("على بُعد 15 إلى 20 دقيقة تقريباً");
    expect(translate("en", "tracking.updated", { minutes: 4 })).toBe("Location updated 4 min ago");
  });

  it("takes a number passed as text", () => {
    expect(translate("ar", "returns.openUntil", { date: "١ نوفمبر", days: "3" })).toContain("بقي 3 أيام");
    expect(translate("ar", "returns.openUntil", { date: "١ نوفمبر", days: "0" })).toContain("اليوم آخر يوم");
  });

  it("leaves English alone where it had the form already, and fixes the singular where it did not", () => {
    expect(translate("en", "browse.countMany", { count: 3 })).toBe("3 products");
    expect(translate("en", "wish.itemCount", { count: 1 })).toBe("1 item");
    expect(translate("en", "wish.itemCount", { count: 4 })).toBe("4 items");
  });

  it("leaves the string alone when the value is not a whole number", () => {
    expect(translate("ar", "browse.countMany", { count: "many" })).toBe("many منتج");
    expect(translate("ar", "browse.countMany")).toBe(ar["browse.countMany"]);
  });
});

describe("plural forms", () => {
  const entries = Object.entries(PLURAL_FORMS) as [MessageKey, NonNullable<(typeof PLURAL_FORMS)[MessageKey]>][];

  it("names a value the dictionary's own string carries", () => {
    for (const [key, entry] of entries) {
      expect(placeholders(en[key]), key).toContain(entry.param);
      expect(placeholders(ar[key]), key).toContain(entry.param);
    }
  });

  /* A form may drop the number itself (the dual says "منتجان", not "2
     منتجان"), but every other value the sentence carries has to survive, or
     a date or a name silently goes missing in one band. */
  it("keeps every other value in every form", () => {
    for (const [key, entry] of entries) {
      for (const locale of ["en", "ar"] as const) {
        const base = placeholders(locale === "en" ? en[key] : ar[key]);
        for (const [band, form] of Object.entries(entry[locale] ?? {})) {
          const own = placeholders(form);
          for (const name of base) if (name !== entry.param) expect(own, `${key} ${locale} ${band}`).toContain(name);
          for (const name of own) expect(base, `${key} ${locale} ${band}`).toContain(name);
        }
      }
    }
  });

  it("writes Arabic forms in Arabic", () => {
    for (const [key, entry] of entries) {
      for (const form of Object.values(entry.ar ?? {})) expect(form.replace(/\{\w+\}/g, ""), key).not.toMatch(/[A-Za-z]{3,}/);
    }
  });

  it("only uses the bands each language has", () => {
    const bands = { en: new Set(["one", "other", "zero"]), ar: new Set(["zero", "one", "two", "few", "many", "other"]) };
    for (const [key, entry] of entries) {
      for (const locale of ["en", "ar"] as const) {
        for (const band of Object.keys(entry[locale] ?? {})) expect(bands[locale].has(band), `${key} ${locale} ${band}`).toBe(true);
      }
    }
  });
});

/*
 * Sentences written for a constant are right for that constant only. Each
 * Arabic one below says its number in the band the constant is in today; when
 * a constant moves to another band this fails, and the sentence needs the
 * form for its new number — or an entry in `PLURAL_FORMS`.
 */
describe("sentences written for a constant", () => {
  it.each([
    ["offers.sent", ASK_WINDOW_DAYS, "few", "أيام"],
    ["delivery.ratingClosed", DELIVERY_RATING_WINDOW_DAYS, "many", "يوماً"],
    ["claims.windowClosed", CLAIM_WINDOW_DAYS, "few", "أيام"],
    ["affiliate.step2", PRODUCT_LINK_DAYS, "many", "يوماً"],
    ["affiliate.howToShare", PRODUCT_LINK_DAYS, "many", "يوماً"],
  ] as const)("%s says %i in the right form", (key, value, band, word) => {
    expect(pluralCategory("ar", value)).toBe(band);
    expect(ar[key]).toContain(`{days} ${word}`);
  });
});

/*
 * The return window is an administrator's figure now (`returns.windowDays`,
 * one to ninety days), so every sentence quoting it reads right at any of
 * them — not only at the code's fourteen.
 */
describe("the return window at any figure", () => {
  const KEYS = [
    "returns.emptyNote", "returns.howTo", "help.a.returns", "returnsPage.intro", "home.returnsWithin",
    "support.answerReturnClosed", "support.answerReturnPolicy", "returns.howToPaused", "terms.returns.window",
    "sellerTerms.returns.window", "returns.window.body", "ios.tutorial.ordersBody",
  ] as const;
  it.each(KEYS)("%s", key => {
    for (const days of [1, 2, 3, 10, 11, RETURN_WINDOW_DAYS, 90]) {
      const params = { days, reference: "NL-1", date: "1 Jan", profile: "P", orders: "O" };
      const arabic = translate("ar", key, params);
      const english = translate("en", key, params);
      if (days === 1) {
        expect(arabic).toContain("يوم واحد");
        expect(english).toContain("1 day");
        expect(english).not.toContain("1 days");
      } else if (days === 2) {
        expect(arabic).toMatch(/يومان|يومين/);
      } else if (days <= 10) {
        expect(arabic).toContain(`${days} أيام`);
      } else {
        expect(arabic).toMatch(new RegExp(`${days} (يوماً|يومًا)`));
      }
      expect(arabic).not.toContain("{days}");
    }
  });
});
