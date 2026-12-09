/**
 * NetLet Delivery's ratings: what shoppers said about this company's
 * deliveries (3.4.4) — its score, the three parts and the comments, with no
 * shopper's name. The section the dispatch desk draws under its board.
 */
import { AdminShell } from "@/components/admin/AdminShell";
import { DeliveryScores } from "@/components/admin/DeliveryScores";
import { usePortalTitle } from "@/hooks/usePortalTitle";
import { useTranslation } from "@/hooks/useTranslation";

export default function DeliveryRatings() {
  usePortalTitle("driver.navRatings");
  const { t } = useTranslation();
  return (
    <AdminShell need="delivery.view">
      {() => (
        <>
          <h1 className="text-[22px] font-extrabold leading-7">{t("driver.navRatings")}</h1>
          <DeliveryScores className="mt-4" />
        </>
      )}
    </AdminShell>
  );
}
