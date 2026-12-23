/**
 * What the filters are called and what their answers say, in the page's
 * language: one reader for the chips, the panel, the phone's sheets and the
 * row of filters that are on, so they cannot name one filter two ways.
 */
import { useMemo } from "react";
import { categoryMessageKey } from "@/content/homeLayout";
import { useDinars, useTranslation } from "@/hooks/useTranslation";
import type { FacetValue, Facets, FilterGroupKey, PriceBand } from "@shared/commerce/browse";
import { answerLabel, type FilterField } from "@shared/commerce/filterFields";
import type { MessageKey } from "@shared/i18n/dictionary";

/** A filter with one answer, "Yes": a tick, so its chip is the filter's own name. */
export const isTick = (field: FilterField | undefined) => field?.answers.length === 1 && field.answers[0].value === "Yes";

export function useFilterWords(facets: Facets) {
  const { t, locale } = useTranslation();
  const dinars = useDinars();
  return useMemo(() => {
    const arabic = locale === "ar";
    const fieldOf = (key: string) => facets.specs.find(spec => `spec:${spec.field.key}` === key)?.field;
    const chip = (key: FilterGroupKey): string => {
      switch (key) {
        case "offers": return t("browse.chipOffers");
        case "brand": return t("browse.chipBrand");
        case "price": return t("browse.price");
        case "category": return t("browse.category");
        case "rating": return t("browse.chipRating");
        case "seller": return t("browse.seller");
        case "speed": return t("browse.deliverySpeed");
        default: {
          if (!key.startsWith("spec:")) return key.slice("option:".length);
          const field = fieldOf(key);
          return field ? (arabic ? field.labelAr : field.label) : key.slice("spec:".length);
        }
      }
    };
    /** The group's full name where the chip's is short. */
    const title = (key: FilterGroupKey) =>
      key === "offers" ? t("browse.offers") : key === "rating" ? t("browse.rating") : key === "brand" ? t("browse.brand") : chip(key);
    const answer = (key: FilterGroupKey, value: string): string => {
      switch (key) {
        /* A department NetLet knows is named as the header names it, and a merchant's own type as they typed it. */
        case "category": { const known = categoryMessageKey(value); return known ? t(known) : value; }
        case "speed": return t(`speed.${value}` as MessageKey);
        case "rating": return t("browse.ratingAndUp", { stars: value });
        case "offers": return t(value === "stock" ? "browse.inStock" : value === "offer" ? "browse.onOffer" : "browse.expressOnly");
        default: {
          const field = key.startsWith("spec:") ? fieldOf(key) : undefined;
          return field ? answerLabel(field, value, arabic) : value;
        }
      }
    };
    /* In dinars whatever the shopper reads prices in: a band is what the two boxes under it hold. */
    const band = ({ min, max }: PriceBand): string =>
      min === null ? t("browse.priceUpTo", { max: dinars(max ?? 0) })
        : max === null ? t("browse.priceFrom", { min: dinars(min) })
          : t("browse.priceRange", { min: dinars(min), max: dinars(max) });
    return { chip, title, answer, band, fieldOf };
  }, [facets, t, locale, dinars]);
}

export type FilterWords = ReturnType<typeof useFilterWords>;

/** An answer a list draws: what it says, how many it would leave, and whether it can be ticked. */
export type Answer = { value: string; label: string; count: number; here: boolean; swatch?: string };

/** A group's answers, worded and counted. */
export function answersOf(key: FilterGroupKey, values: FacetValue[], words: FilterWords, count: (key: FilterGroupKey, value: string) => number): Answer[] {
  const swatches = new Map((words.fieldOf(key)?.answers ?? []).map(entry => [entry.value, entry.swatch]));
  return values.map(entry => ({
    value: entry.value,
    label: words.answer(key, entry.value),
    count: count(key, entry.value),
    here: entry.count > 0,
    swatch: swatches.get(entry.value),
  }));
}
