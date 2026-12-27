/**
 * When each order's money is due to its seller (3.3.21) — on the finance panel
 * for NetLet and on the payouts page for a store's own manager, from one copy.
 */
import { QueryGate } from "@/components/ui/QueryGate";
import { cell, head, Scroller } from "@/components/admin/FinanceTable";
import { useDateFormat } from "@/hooks/useDateFormat";
import { useMoney, useTranslation } from "@/hooks/useTranslation";
import { trpc } from "@/lib/trpc";
import { owedIsKnown, SETTLEMENT_DAYS, type PayoutDue } from "@shared/commerce/payoutSchedule";
import { toFils } from "@shared/money";

/**
 * When each order's money is actually due (3.3.21).
 *
 * Per order rather than per week, because the schedule runs from when the
 * money *arrived*: a cash order collected on the Sunday and one still
 * uncollected on the Thursday are not the same obligation even though they
 * fall in one week.
 *
 * **Overdue is shown rather than hidden.** A due date that has passed with no
 * payment is exactly what a seller needs to see, and a schedule that only ever
 * shows comfortable numbers is one nobody believes.
 */
export function PayoutsDue() {
  const { t } = useTranslation();
  const money = useMoney();
  const formatDate = useDateFormat();
  const due = trpc.finance.payoutsDue.useQuery({});
  const amount = (value: string) => money({ amount: value, currencyCode: "KWD" });

  const state = (row: { due: PayoutDue; owed: string; paid: string; sending: string }) => {
    /* Sent already, in full: the ledger's answer wins over the schedule's. */
    const paid = toFils(row.paid);
    const sending = toFils(row.sending);
    const owed = toFils(row.owed);
    if (paid > 0n && paid >= owed) return { text: t("admin.payoutSent"), tone: "ink-muted" };
    /* Prepared and not yet out of the bank: committed, and not "Sent" until it is. */
    if (sending > 0n && paid + sending >= owed) return { text: t("admin.payoutBeingSent"), tone: "text-[#0a285a]" };
    if (row.due.state === "refunded") return { text: t("admin.payoutRefunded"), tone: "ink-muted" };
    /* Every line returned or cancelled on an order that was paid: the schedule
       says "due", but nothing is, and "Overdue" over a zero told a seller they
       were owed money that had gone back to the shopper. */
    if (row.due.state === "due" && owed <= 0n && paid === 0n && sending === 0n) return { text: t("admin.payoutNothingOwed"), tone: "ink-muted" };
    if (row.due.state === "unpaid") return { text: t(row.due.delivery ? "admin.payoutAwaitDelivery" : "admin.payoutUnpaid"), tone: "ink-muted" };
    if (row.due.state === "held") {
      return { text: t("admin.payoutHeld", { from: formatDate(row.due.window.from) }), tone: "text-[#404553]" };
    }
    const same = row.due.window.from.getTime() === row.due.window.to.getTime();
    const text = same
      ? t("admin.payoutDueOn", { from: formatDate(row.due.window.from) })
      : t("admin.payoutDueBetween", { from: formatDate(row.due.window.from), to: formatDate(row.due.window.to) });
    return row.due.overdue
      ? { text: `${t("admin.payoutOverdue")} · ${text}`, tone: "font-extrabold text-[#8c2f22]" }
      : { text, tone: "text-[#0a285a]" };
  };

  return (
    <QueryGate queries={[due]}>
      {() => {
        const rows = due.data ?? [];
        return (
          <section>
            <h2 id="finance-due" className="text-[16px] font-bold text-[#0a285a]">{t("admin.payoutsDue")}</h2>
            <p className="mt-1 max-w-2xl text-[13px] leading-5 ink-muted">
              {t("admin.payoutsDueNote", {
                cod: String(SETTLEMENT_DAYS.cod.min),
                cardMin: String(SETTLEMENT_DAYS.card.min),
                cardMax: String(SETTLEMENT_DAYS.card.max),
              })}
            </p>
            {rows.length === 0 ? (
              <p className="mt-3 rounded-2xl border border-dashed border-[#b8c9dc] bg-white px-5 py-8 text-center text-[14px] leading-6 text-[#536b8c]">
                {t("admin.payoutsDueEmpty")}
              </p>
            ) : (
              <Scroller labelledBy="finance-due">
                <table className="w-full min-w-[560px] border-collapse">
                  <thead>
                    <tr className="border-b border-[#e1e7ef]">
                      <th scope="col" className={`${head} text-start`}>{t("admin.payoutOrder")}</th>
                      <th scope="col" className={`${head} text-start`}>{t("admin.financeSeller")}</th>
                      <th scope="col" className={`${head} text-end`}>{t("admin.payoutOwed")}</th>
                      <th scope="col" className={`${head} text-start`}>{t("admin.payoutsDue")}</th>
                    </tr>
                  </thead>
                  <tbody>
                    {rows.map(row => {
                      const shown = state(row);
                      return (
                        <tr key={`${row.orderId}-${row.vendorId}`} className="border-b border-[#f0f2f6] last:border-0">
                          <th scope="row" className={`${cell} text-start font-bold text-[#0a285a]`}>
                            <bdi dir="ltr">{row.reference}</bdi>
                          </th>
                          <td className={`${cell} text-start text-[#536b8c]`}><span dir="auto">{row.vendorName}</span></td>
                          <td className={`${cell} text-end font-extrabold text-[#0a285a]`}>
                            {/* No figure before the money exists: "KWD 0" over
                                "Waiting on payment" read as owed nothing. */}
                            {owedIsKnown(row.due.state)
                              ? <bdi dir="ltr">{amount(row.owed)}</bdi>
                              : <><span aria-hidden className="font-semibold ink-muted">—</span><span className="sr-only">{t("admin.payoutNotYetOwed")}</span></>}
                          </td>
                          <td className={`${cell} text-start ${shown.tone}`}>{shown.text}</td>
                        </tr>
                      );
                    })}
                  </tbody>
                </table>
              </Scroller>
            )}
          </section>
        );
      }}
    </QueryGate>
  );
}
