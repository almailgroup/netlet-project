/**
 * The orders this shopper began paying for online and has not finished.
 *
 * An order paid online is not placed until the money arrives (0099), and its
 * things are held meanwhile, so somebody who closed the payment company's page
 * would find an empty cart and no order. This says where they went and is the
 * way back, for as long as they are held. Nothing at all when there is none,
 * which is nearly always, and nothing for a guest, who cannot have placed one.
 */
import { BUTTON_PRIMARY } from "@/components/layout/Page";
import { useAuth } from "@/hooks/useAuth";
import { useTranslation } from "@/hooks/useTranslation";
import { minutesUntil } from "@/lib/payChoice";
import { trpc } from "@/lib/trpc";
import { formatMoney } from "@/lib/format";
import { Hourglass } from "lucide-react";
import { useEffect, useState } from "react";
import { Link } from "wouter";

export function AwaitingPayment({ className = "" }: { className?: string }) {
  const { t, locale } = useTranslation();
  const { isAuthenticated } = useAuth();
  const waiting = trpc.orders.awaitingPayment.useQuery(undefined, { enabled: isAuthenticated });
  const rows = isAuthenticated ? waiting.data ?? [] : [];
  /* The minutes left are read off the clock, twice a minute while one waits. */
  const [now, setNow] = useState(() => Date.now());
  const any = rows.length > 0;
  useEffect(() => {
    if (!any) return;
    setNow(Date.now());
    const timer = setInterval(() => setNow(Date.now()), 30_000);
    return () => clearInterval(timer);
  }, [any]);
  const held = rows.filter(row => minutesUntil(row.payBy, now) > 0);
  if (held.length === 0) return null;

  return (
    <ul className={`space-y-2 ${className}`}>
      {held.map(row => (
        <li key={row.reference} className="flex flex-wrap items-center gap-3 rounded-[1.35rem] border border-[#f1d9b8] bg-[#fff8ec] p-4">
          <span aria-hidden className="grid size-10 shrink-0 place-items-center rounded-full bg-white text-[#a44a2b]"><Hourglass className="size-5" /></span>
          <div className="min-w-0 flex-1 basis-40">
            <p className="text-[14px] font-bold leading-5 text-[#0a285a]">{t("pay.waitingTitle")}</p>
            <p className="mt-0.5 text-[13px] leading-5 text-[#3d5170]">
              {t("pay.waitingBody", { amount: formatMoney(row.amount, { currencyCode: "KWD", locale }), minutes: minutesUntil(row.payBy, now) })}
            </p>
          </div>
          <Link href={`/pay/${encodeURIComponent(row.reference)}`} className={BUTTON_PRIMARY}>{t("pay.finish")}</Link>
        </li>
      ))}
    </ul>
  );
}
