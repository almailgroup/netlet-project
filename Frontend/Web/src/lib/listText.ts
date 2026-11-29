import type { LocaleCode } from "@shared/i18n/dictionary";

/**
 * A list drawn inside a sentence, joined by the page's own comma: ", " in
 * English and "، " in Arabic. Not `Intl.ListFormat`'s "and": in Arabic it
 * joins the و to the next word, so a Latin store name read "وGadget Hub".
 */
export function listText(items: readonly string[], locale: LocaleCode): string {
  return items.join(locale === "ar" ? "، " : ", ");
}
