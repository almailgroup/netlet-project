/**
 * What the shop says while nothing in it is on sale at all.
 *
 * Every page had its own "nothing here", and each pointed at the rest of the
 * shop: a department's said the rest of the catalogue was "a click away", over
 * a button that opened another page saying the same. With no product anywhere
 * that is a loop, and a search blamed the shopper's spelling. This is the one
 * true answer, and its way on is the one page that is not empty: selling.
 */
import { useAuth } from "@/hooks/useAuth";
import { useTranslation } from "@/hooks/useTranslation";
import { Store } from "lucide-react";
import { Link } from "wouter";
import { BUTTON_PLAIN, BUTTON_PRIMARY, EmptyState } from "@/components/layout/Page";

export function ShopOpening({ onHome = false }: { onHome?: boolean }) {
  const { t } = useTranslation();
  const { isAuthenticated, loading } = useAuth();
  return (
    <EmptyState icon={<Store className="size-6" />} title={t("opening.title")} note={t("opening.note")}>
      <Link href="/sell" className={BUTTON_PRIMARY}>{t("footer.sellWithUs")}</Link>
      {!onHome
        ? <Link href="/" className={BUTTON_PLAIN}>{t("opening.home")}</Link>
        : !loading && !isAuthenticated
          ? <Link href="/signup" className={BUTTON_PLAIN}>{t("opening.join")}</Link>
          : null}
    </EmptyState>
  );
}
