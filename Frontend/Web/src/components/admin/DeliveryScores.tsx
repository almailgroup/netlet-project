/**
 * What shoppers said about the deliveries themselves (3.4.4), drawn under the
 * dispatch desk's board and as NetLet Delivery's ratings page.
 */
import { EmptyState, SectionHeading } from "@/components/admin/ui";
import { QueryGate } from "@/components/ui/QueryGate";
import { StarRow } from "@/components/product/ProductReviews";
import { useDateFormat } from "@/hooks/useDateFormat";
import { useTranslation } from "@/hooks/useTranslation";
import { trpc } from "@/lib/trpc";
import { RATING_PARTS, type RatingPart } from "@shared/commerce/deliveryRatings";
import type { MessageKey } from "@shared/i18n/dictionary";

/*
 * A company sees its own score and an administrator every company's — scoped by
 * the server. Comments carry no shopper's name: the company needs to know the
 * sofa was left in the rain, not who said so.
 */
const PART_LABEL: Record<RatingPart, MessageKey> = {
  speed: "delivery.partSpeed",
  condition: "delivery.partCondition",
  conduct: "delivery.partConduct",
};

export function DeliveryScores({ className = "mt-10" }: { className?: string } = {}) {
  const { t } = useTranslation();
  const formatDate = useDateFormat();
  const scores = trpc.dispatch.scores.useQuery();
  return (
    <section aria-labelledby="delivery-scores" className={className}>
      <SectionHeading description={t("delivery.scoresNote")}><span id="delivery-scores">{t("delivery.scoresHeading")}</span></SectionHeading>
      <QueryGate queries={[scores]}>
        {() => {
          const data = scores.data;
          if (!data || data.scores.length === 0) return <EmptyState title={t("delivery.noScores")} />;
          return (
            <>
              <ul className="grid gap-3 sm:grid-cols-2 lg:grid-cols-3">
                {data.scores.map(score => (
                  <li key={score.courierId ?? "seller"} className="rounded-2xl border border-[#e3e8f0] bg-white shadow-[0_1px_2px_rgba(10,40,90,0.05)] p-4">
                    <p className="text-[14px] font-bold text-[#0a285a]" dir="auto">{score.courierName ?? t("delivery.sellerCarried")}</p>
                    <p className="mt-1 flex items-center gap-2 text-[13px] text-[#536b8c]">
                      <StarRow value={score.average} />
                      <span>{t(score.count === 1 ? "delivery.scoreLineOne" : "delivery.scoreLine", { average: score.average.toFixed(1), count: score.count })}</span>
                    </p>
                    {/* The three parts (3.4.4), from the ratings that gave them. */}
                    {RATING_PARTS.some(part => score.parts[part] !== null) ? (
                      <dl className="mt-2 grid grid-cols-3 gap-2 text-[12px]">
                        {RATING_PARTS.map(part => (
                          <div key={part}>
                            <dt className="ink-muted">{t(PART_LABEL[part])}</dt>
                            <dd className="font-bold text-[#0a285a]"><bdi dir="ltr">{score.parts[part] === null ? "—" : score.parts[part]!.toFixed(1)}</bdi></dd>
                          </div>
                        ))}
                      </dl>
                    ) : null}
                  </li>
                ))}
              </ul>
              {data.recent.some(row => row.comment) ? (
                <>
                  <h3 className="mt-6 text-[14px] font-bold text-[#0a285a]">{t("delivery.recentHeading")}</h3>
                  <ul className="mt-2 space-y-2">
                    {data.recent.filter(row => row.comment).map((row, index) => (
                      <li key={index} className="rounded-xl border border-[#e1e7ef] bg-white px-4 py-3">
                        <p className="flex flex-wrap items-center gap-2 text-[12px] text-[#536b8c]">
                          <StarRow value={row.rating} />
                          <span>{formatDate(row.createdAt)}</span>
                          {row.vendorName ? <span dir="auto">· {row.vendorName}</span> : null}
                        </p>
                        <p dir="auto" className="mt-1 text-[14px] leading-6 text-[#3d5376]">{row.comment}</p>
                      </li>
                    ))}
                  </ul>
                </>
              ) : null}
            </>
          );
        }}
      </QueryGate>
    </section>
  );
}
