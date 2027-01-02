/**
 * "Compare with similar products", under a product's buy buttons: the product
 * joins the comparison on this device and `/compare` opens, where products
 * like it are one press away. One already in it opens the page as it stands,
 * and says how many are there; a fifth is not added, and the page says why.
 *
 * On the product page alone, never on a card: a card is a photograph, a name,
 * a price and Add to cart, on the owner's word.
 */
import { Columns2 } from "lucide-react";
import { toast } from "sonner";
import { useLocation } from "wouter";
import { comparePath, MAX_COMPARE } from "@shared/commerce/compare";
import type { Product } from "@shared/commerce/types";
import { useTranslation } from "@/hooks/useTranslation";
import { compareProduct, readCompared, useCompared } from "@/lib/compareList";

export function CompareButton({ product }: { product: Product }) {
  const { t } = useTranslation();
  const [, navigate] = useLocation();
  const list = useCompared();
  const inIt = list.some(entry => entry.id === product.id);

  const open = () => {
    if (!inIt && compareProduct(product).full) toast(t("compare.full", { max: MAX_COMPARE }));
    navigate(comparePath(readCompared().map(entry => entry.id)));
  };

  return (
    <button
      type="button"
      onClick={open}
      data-testid="compare-open"
      className="glass pressable mt-3 inline-flex h-10 w-full items-center justify-center gap-2 rounded-xl border border-[#0a285a]/15 px-4 text-xs font-extrabold text-[#0a285a]"
    >
      <Columns2 className="size-4" aria-hidden />
      {inIt && list.length > 1 ? t("compare.openCount", { count: list.length }) : t("compare.open")}
    </button>
  );
}
