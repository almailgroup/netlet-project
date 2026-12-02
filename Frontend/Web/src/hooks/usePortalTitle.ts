/**
 * A portal page's tab title, in the page's language.
 *
 * Every portal page wrote its title as an English literal
 * (`privatePageMeta("Returns")`), so the Arabic portal's tabs, bookmarks and
 * history read "Returns — NetLet" — the fault the shop's pages had and lost
 * (`pageTitles.test.ts`). A page names its title by the key its menu link or
 * heading already uses, so the tab says what the menu says.
 */
import { useTranslation } from "@/hooks/useTranslation";
import { usePageMeta } from "@/hooks/usePageMeta";
import type { MessageKey } from "@shared/i18n/dictionary";
import { privatePageMeta } from "@shared/seo";

export function usePortalTitle(key: MessageKey): void {
  const { t } = useTranslation();
  usePageMeta(privatePageMeta(t(key)));
}
