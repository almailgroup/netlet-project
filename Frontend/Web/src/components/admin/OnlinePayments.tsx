/**
 * Money taken online, on the finance page (0099): what needs a person first —
 * a refund the payment company refused or never answered about, a payment
 * whose answer did not match its order — then the newest payments.
 *
 * Read by whoever reads finance; sending a refund again and recording what
 * became of one are `payouts.record`, asked again by the server. Both ask
 * first, because the first moves money and the second is what the books say
 * about money that may have moved.
 */
import { cell, head, Scroller } from "@/components/admin/FinanceTable";
import { Notice, Pill, smallButtonClass } from "@/components/admin/ui";
import { ConfirmDialog } from "@/components/ui/ConfirmDialog";
import { QueryGate } from "@/components/ui/QueryGate";
import { useDateFormat } from "@/hooks/useDateFormat";
import { useMoney, useTranslation } from "@/hooks/useTranslation";
import { sendOnce } from "@/lib/pressGate";
import { trpc } from "@/lib/trpc";
import { isOnlineMethod } from "@shared/commerce/onlinePayment";
import type { MessageKey } from "@shared/i18n/dictionary";
import { Undo2 } from "lucide-react";
import { useState } from "react";
import { toast } from "sonner";

/** What a gateway's answer can be refused for (`settlementProblem`), and money that came after the hold. */
const PROBLEMS: ReadonlySet<string> = new Set(["reference", "order", "currency", "amount", "late"]);

const REFUND_TONE = { asked: "warning", sent: "navy", done: "good", failed: "danger" } as const;

export function OnlinePayments({ mayRecord }: { mayRecord: boolean }) {
  const { t, tError } = useTranslation();
  const money = useMoney();
  const formatDate = useDateFormat();
  const utils = trpc.useUtils();
  const desk = trpc.finance.online.useQuery();
  const [asked, setAsked] = useState<{ act: "retry" | "settle"; id: number; amount: string } | null>(null);
  /* Whatever was answered, the list is read again: the refund may have moved. */
  const settled = () => { setAsked(null); void utils.finance.online.invalidate(); void utils.returns.list.invalidate(); };
  const refused = (error: { message: string }) => { toast.error(tError(error.message)); };
  const retry = trpc.finance.refundRetry.useMutation({
    onSuccess: () => { toast.success(t("admin.onlineRetried")); },
    onError: refused,
    onSettled: settled,
  });
  const mark = trpc.finance.refundMark.useMutation({
    onSuccess: () => { toast.success(t("admin.onlineRecorded")); },
    onError: refused,
    onSettled: settled,
  });
  const amount = (value: string | null) => value === null ? "" : money({ amount: value, currencyCode: "KWD" });
  const name = (method: string) => isOnlineMethod(method) ? t(`storePay.method.${method}`) : method;
  const problem = (code: string | null) => t(code !== null && PROBLEMS.has(code) ? `admin.onlineProblem.${code}` as MessageKey : "admin.onlineProblem.other");

  return (
    <QueryGate queries={[desk]}>
      {() => {
        const data = desk.data;
        if (!data) return null;
        const reference = (value: string | null) => value ? <bdi dir="ltr">{value}</bdi> : null;
        return (
          <section>
            <h2 id="finance-online" className="text-[16px] font-bold text-[#0a285a]">{t("admin.onlineTitle")}</h2>
            <p className="mt-1 max-w-2xl text-[13px] leading-5 ink-muted">{t("admin.onlineNote")}</p>
            <Notice className="mt-3" tone={data.testPage ? "warning" : "info"}>
              {data.gateway ? t("admin.onlineConnected", { name: data.gateway === "tahseel" ? "Tahseel" : data.gateway })
                : !data.ready ? t("admin.onlineNotReady")
                : t(data.testPage ? "admin.onlineTestPage" : "admin.onlineNotConnected")}
            </Notice>

            {data.problems.length > 0 ? (
              <>
                <h3 id="finance-online-problems" className="mt-5 text-[14px] font-bold text-[#8c2f22]">{t("admin.onlineProblems")}</h3>
                <p className="mt-0.5 max-w-2xl text-[13px] leading-5 ink-muted">{t("admin.onlineProblemsNote")}</p>
                <Scroller labelledBy="finance-online-problems">
                  <table className="w-full min-w-[560px] border-collapse">
                    <thead>
                      <tr className="border-b border-[#e1e7ef]">
                        <th scope="col" className={`${head} text-start`}>{t("admin.columnOrder")}</th>
                        <th scope="col" className={`${head} text-end`}>{t("admin.cardAmount")}</th>
                        <th scope="col" className={`${head} text-start`}>{t("admin.onlineWhy")}</th>
                        <th scope="col" className={`${head} text-start`}>{t("admin.onlineWhen")}</th>
                      </tr>
                    </thead>
                    <tbody>
                      {data.problems.map(row => (
                        <tr key={row.id} className="border-b border-[#f0f2f6] last:border-0">
                          <th scope="row" className={`${cell} text-start font-bold text-[#0a285a]`}>{reference(row.reference) ?? "—"}</th>
                          <td className={`${cell} text-end`}><bdi dir="ltr">{amount(row.amount) || "—"}</bdi></td>
                          <td className={`${cell} text-start`}>{problem(row.problem)}</td>
                          <td className={`${cell} text-start ink-muted`}>{formatDate(row.receivedAt)}</td>
                        </tr>
                      ))}
                    </tbody>
                  </table>
                </Scroller>
              </>
            ) : null}

            {data.ready ? (
              <>
                <h3 id="finance-online-refunds" className="mt-5 text-[14px] font-bold text-[#0a285a]">{t("admin.onlineRefunds")}</h3>
                {data.refunds.length === 0 ? <p className="mt-1 text-[13px] ink-muted">{t("admin.onlineRefundsEmpty")}</p> : (
                  <Scroller labelledBy="finance-online-refunds">
                    <table className="w-full min-w-[680px] border-collapse">
                      <thead>
                        <tr className="border-b border-[#e1e7ef]">
                          <th scope="col" className={`${head} text-start`}>{t("admin.columnOrder")}</th>
                          <th scope="col" className={`${head} text-end`}>{t("admin.cardAmount")}</th>
                          <th scope="col" className={`${head} text-start`}>{t("admin.onlineWhy")}</th>
                          <th scope="col" className={`${head} text-start`}>{t("admin.onlineState")}</th>
                          <th scope="col" className={`${head} text-start`}>{t("admin.onlineWhen")}</th>
                          <th scope="col" className={`${head} text-end`}><span className="sr-only">{t("admin.onlineSettle")}</span></th>
                        </tr>
                      </thead>
                      <tbody>
                        {data.refunds.map(row => (
                          <tr key={row.id} className="border-b border-[#f0f2f6] last:border-0">
                            <th scope="row" className={`${cell} text-start font-bold text-[#0a285a]`}>{reference(row.reference)}</th>
                            <td className={`${cell} text-end font-bold text-[#0a285a]`}><bdi dir="ltr">{amount(row.amount)}</bdi></td>
                            <td className={`${cell} text-start`}>{t(`admin.onlineReason.${row.reason}` as MessageKey)}</td>
                            <td className={`${cell} text-start`}><Pill tone={REFUND_TONE[row.status as keyof typeof REFUND_TONE]}>{t(`admin.onlineRefund.${row.status}` as MessageKey)}</Pill></td>
                            <td className={`${cell} text-start ink-muted`}>{formatDate(row.createdAt)}</td>
                            <td className={`${cell} text-end`}>
                              {mayRecord && row.status === "failed" ? (
                                <button type="button" onClick={() => setAsked({ act: "retry", id: row.id, amount: amount(row.amount) })} className={smallButtonClass.primary}>{t("admin.onlineRetry")}</button>
                              ) : mayRecord && row.status === "sent" ? (
                                <button type="button" onClick={() => setAsked({ act: "settle", id: row.id, amount: amount(row.amount) })} className={smallButtonClass.secondary}>{t("admin.onlineSettle")}</button>
                              ) : null}
                            </td>
                          </tr>
                        ))}
                      </tbody>
                    </table>
                  </Scroller>
                )}

                <h3 id="finance-online-latest" className="mt-5 text-[14px] font-bold text-[#0a285a]">{t("admin.onlinePayments")}</h3>
                {data.payments.length === 0 ? <p className="mt-1 text-[13px] ink-muted">{t("admin.onlinePaymentsEmpty")}</p> : (
                  <Scroller labelledBy="finance-online-latest">
                    <table className="w-full min-w-[620px] border-collapse">
                      <thead>
                        <tr className="border-b border-[#e1e7ef]">
                          <th scope="col" className={`${head} text-start`}>{t("admin.columnOrder")}</th>
                          <th scope="col" className={`${head} text-end`}>{t("admin.cardAmount")}</th>
                          <th scope="col" className={`${head} text-start`}>{t("admin.onlineHow")}</th>
                          <th scope="col" className={`${head} text-start`}>{t("admin.onlineState")}</th>
                          <th scope="col" className={`${head} text-start`}>{t("admin.onlineWhen")}</th>
                        </tr>
                      </thead>
                      <tbody>
                        {data.payments.map(row => (
                          <tr key={row.id} className="border-b border-[#f0f2f6] last:border-0">
                            <th scope="row" className={`${cell} text-start font-bold text-[#0a285a]`}>{reference(row.reference)}</th>
                            <td className={`${cell} text-end font-bold text-[#0a285a]`}><bdi dir="ltr">{amount(row.amount)}</bdi></td>
                            <td className={`${cell} text-start`}>{name(row.method)}</td>
                            <td className={`${cell} text-start`}>
                              <Pill tone={row.status === "paid" ? "good" : "neutral"}>{t(row.status === "paid" ? "admin.onlinePaid" : "admin.onlineRefunded")}</Pill>
                              {row.provider === "test" ? <span className="ms-2 text-[12px] ink-muted">{t("admin.onlineTest")}</span> : null}
                            </td>
                            <td className={`${cell} text-start ink-muted`}>{formatDate(row.paidAt ?? row.createdAt)}</td>
                          </tr>
                        ))}
                      </tbody>
                    </table>
                  </Scroller>
                )}
              </>
            ) : null}

            <ConfirmDialog
              open={asked?.act === "retry"}
              title={t("admin.onlineRetryTitle", { amount: asked?.amount ?? "" })}
              body={t("admin.onlineRetryBody")}
              confirmLabel={t("admin.onlineRetry")}
              icon={<Undo2 className="size-5" aria-hidden />}
              pending={retry.isPending}
              onConfirm={() => asked && retry.mutate({ refundId: asked.id })}
              onClose={() => setAsked(null)}
            />
            <ConfirmDialog
              open={asked?.act === "settle"}
              title={t("admin.onlineSettleTitle", { amount: asked?.amount ?? "" })}
              body={t("admin.onlineSettleBody")}
              confirmLabel={t("admin.onlineWasBack")}
              icon={<Undo2 className="size-5" aria-hidden />}
              pending={mark.isPending}
              onConfirm={() => asked && mark.mutate({ refundId: asked.id, paidBack: true })}
              onClose={() => setAsked(null)}
            >
              <button type="button" disabled={mark.isPending} onClick={() => asked && sendOnce(mark, { refundId: asked.id, paidBack: false })} className={`${smallButtonClass.quietDanger} mt-3`}>
                {t("admin.onlineNotBack")}
              </button>
            </ConfirmDialog>
          </section>
        );
      }}
    </QueryGate>
  );
}
