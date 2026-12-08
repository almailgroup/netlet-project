/**
 * The shopper's auto purchases (migration 0095), and every way to change one.
 *
 * Each plan says when it runs next and on what repeat, where it goes, how it
 * is paid (the account's default, never asked), what it holds and what each
 * item costs now against the price agreed — and, item by item, whether the
 * next run would leave it out and why, so "it was left out because the price
 * rose" is read here before the parcel comes short. The last runs say what
 * each did. Pause, resume, skip, a new time, another address, a name and
 * delete are one press each; delete and removing an item ask first.
 *
 * `?plan=` brings one plan into view: a notice about a run links to it.
 */
import { useEffect, useId, useState } from "react";
import { Link } from "wouter";
import { toast } from "sonner";
import { CalendarClock, MapPin, Pause, Pencil, Play, SkipForward, Trash2, Wallet } from "lucide-react";
import { QueryGate } from "@/components/ui/QueryGate";
import { Thumb } from "@/components/product/Thumb";
import { ConfirmDialog } from "@/components/ui/ConfirmDialog";
import { useConfirmRemoval } from "@/components/ui/ConfirmRemoval";
import { QuantityStepper } from "@/components/cart/QuantityStepper";
import { Select } from "@/components/ui/Select";
import { usePressGate } from "@/hooks/usePressGate";
import { useMoney, useTranslation } from "@/hooks/useTranslation";
import { trpc } from "@/lib/trpc";
import { sendOnce } from "@/lib/pressGate";
import { isolate } from "@/lib/isolate";
import { MAX_AUTO_QUANTITY, cleanPlanName, nameProblem, scheduleProblem, slotOf, suggestedSlot, type AutoPlanProblem, type AutoPauseReason, type AutoStatus, type LeftOutReason } from "@shared/commerce/autoPurchase";
import type { MessageKey } from "@shared/i18n/dictionary";
import { isDefaultVariantTitle } from "@shared/commerce/fromInventory";
import type { AppRouter } from "../../../../../Backend/src/routes";
import type { inferRouterOutputs } from "@trpc/server";
import { PAYMENT_WORDS } from "./AutoPurchasePanel";
import { REPEAT_WORDS, ScheduleFields, itemTitle, leftOutTitle, planTitle, useSlotLabel, type Schedule } from "./ScheduleFields";

type Plans = inferRouterOutputs<AppRouter>["autoPurchase"]["mine"];
type Plan = Plans["plans"][number];
type Item = Plan["items"][number];

const STATUS: Record<AutoStatus, { key: MessageKey; tone: string }> = {
  active: { key: "auto.status.active", tone: "bg-[#e6f4ea] text-[#1d5b2c]" },
  paused: { key: "auto.status.paused", tone: "bg-[#fff4e0] text-[#7a4a00]" },
  done: { key: "auto.status.done", tone: "bg-[#eef1f6] text-[#3a4a63]" },
};
const PAUSED: Record<AutoPauseReason, MessageKey> = {
  byShopper: "auto.paused.byShopper",
  noAddress: "auto.paused.noAddress",
  noPayment: "auto.paused.noPayment",
};
const WHY: Record<LeftOutReason, MessageKey> = {
  priceRose: "auto.why.priceRose",
  soldOut: "auto.why.soldOut",
  unavailable: "auto.why.unavailable",
  notTaken: "auto.why.notTaken",
};
const SHORT: Record<string, MessageKey> = {
  priceRose: "auto.short.priceRose",
  soldOut: "auto.short.soldOut",
  unavailable: "auto.short.unavailable",
  notTaken: "auto.short.notTaken",
};
const RUN: Record<string, MessageKey> = {
  placed: "auto.run.placed",
  partial: "auto.run.partial",
  skipped: "auto.run.skipped",
  refused: "auto.run.refused",
};

const pill = "glass pressable type-control inline-flex items-center gap-1.5 rounded-full px-3.5 py-2";

export function AccountAutoPurchase() {
  const { t } = useTranslation();
  const mine = trpc.autoPurchase.mine.useQuery();
  const asked = Number(new URLSearchParams(window.location.search).get("plan")) || null;
  return (
    <QueryGate audience="shopper" queries={[mine]}>
      {() => {
        const data = mine.data!;
        if (!data.ready) return <p className="rounded-2xl border border-[#e6e9ef] bg-white px-5 py-6 text-sm text-[#536b8c]">{t("auto.notOpen")}</p>;
        if (!data.plans.length) {
          return (
            <div className="rounded-2xl border border-[#e6e9ef] bg-white px-5 py-6 text-sm text-[#536b8c]">
              <CalendarClock className="mb-2 size-6 text-[#0a285a]" aria-hidden />
              <p>{t("auto.none")}</p>
            </div>
          );
        }
        return <ul className="space-y-3">{data.plans.map(plan => <PlanCard key={plan.id} plan={plan} payment={data.payment} highlighted={plan.id === asked} />)}</ul>;
      }}
    </QueryGate>
  );
}

function PlanCard({ plan, payment, highlighted }: { plan: Plan; payment: string | null; highlighted: boolean }) {
  const { t, tError, isArabic } = useTranslation();
  const money = useMoney();
  const slotLabel = useSlotLabel();
  const utils = trpc.useUtils();
  const [editing, setEditing] = useState<"schedule" | "address" | "name" | null>(null);
  const [deleting, setDeleting] = useState(false);
  const cardId = `auto-plan-${plan.id}`;
  const amount = (value: string) => money({ amount: value, currencyCode: "KWD" });
  const title = planTitle(plan, t, isArabic);

  useEffect(() => {
    if (highlighted) document.getElementById(cardId)?.scrollIntoView({ block: "start" });
  }, [highlighted, cardId]);

  const change = trpc.autoPurchase.change.useMutation({
    onSuccess: () => { setEditing(null); setDeleting(false); toast.success(t("auto.saved")); void utils.autoPurchase.mine.invalidate(); },
    onError: error => { setDeleting(false); toast.error(tError(error.message)); void utils.autoPurchase.mine.invalidate(); },
  });

  return (
    <li id={cardId} className={`scroll-mt-24 rounded-2xl border bg-white p-4 text-[12px] text-[#0a285a] ${highlighted ? "border-[#0a285a]" : "border-[#e6e9ef]"}`}>
      <div className="flex flex-wrap items-start justify-between gap-2">
        <h3 className="min-w-0 flex-1 text-[14px] font-extrabold"><bdi>{title}</bdi></h3>
        <span className={`rounded-full px-2.5 py-1 text-[11px] font-extrabold ${STATUS[plan.status].tone}`}>{t(STATUS[plan.status].key)}</span>
      </div>

      <ul className="mt-2 space-y-1">
        <li className="flex items-start gap-2">
          <CalendarClock className="mt-0.5 size-3.5 shrink-0" aria-hidden />
          <span>
            {t(REPEAT_WORDS[plan.repeat])}
            {plan.status === "active" && plan.nextRunAt ? <> · {t("auto.next", { when: slotLabel(plan.nextRunAt) })}</> : null}
          </span>
        </li>
        <li className="flex items-start gap-2">
          <MapPin className="mt-0.5 size-3.5 shrink-0" aria-hidden />
          <span>{plan.address ? <bdi>{plan.address.label}</bdi> : t("auto.paused.noAddress")}</span>
        </li>
        <li className="flex items-start gap-2">
          <Wallet className="mt-0.5 size-3.5 shrink-0" aria-hidden />
          <span>{payment ? t("auto.payWith", { method: t(PAYMENT_WORDS[payment] ?? "storePay.method.cod") }) : t("auto.paused.noPayment")}</span>
        </li>
      </ul>
      {plan.status === "paused" && plan.pausedReason ? <p className="mt-2 font-bold text-[#7a4a00]">{t(PAUSED[plan.pausedReason])}</p> : null}
      {plan.status === "done" ? <p className="mt-2 font-bold ink-muted">{t("auto.finished")}</p> : null}

      <h4 className="mt-3 text-[12px] font-extrabold ink-muted">{t("auto.items")}</h4>
      <ul className="mt-1 divide-y divide-[#eef1f6]">
        {plan.items.map(item => <ItemRow key={item.id} item={item} lastOne={plan.items.length === 1} />)}
      </ul>
      <p className="mt-2 font-extrabold">{t("auto.estimate", { total: amount(plan.estimate) })}</p>

      {plan.runs.length ? (
        <>
          <h4 className="mt-3 text-[12px] font-extrabold ink-muted">{t("auto.runs")}</h4>
          <ul className="mt-1 space-y-1">
            {plan.runs.map(run => (
              <li key={`${run.dueAt}`}>
                <span className="ink-muted">{slotLabel(run.dueAt)}</span>{" · "}
                {run.orderReference
                  ? <Link href={`/account/orders?order=${encodeURIComponent(run.orderReference)}`} className="font-bold underline underline-offset-2">{t(RUN[run.outcome] ?? "auto.run.refused", { reference: run.orderReference })}</Link>
                  : <span className="font-bold">{t(RUN[run.outcome] ?? "auto.run.refused", { reference: "" })}</span>}
                {run.skipped.length ? (
                  <ul className="ms-4 list-disc ink-muted">
                    {run.skipped.map(entry => (
                      <li key={`${entry.item}-${entry.reason}`}>
                        {t("auto.run.leftOut", { title: isolate(leftOutTitle(plan, entry, isArabic)), reason: SHORT[entry.reason] ? t(SHORT[entry.reason]) : tError(entry.reason) })}
                      </li>
                    ))}
                  </ul>
                ) : null}
              </li>
            ))}
          </ul>
        </>
      ) : null}

      <div className="mt-3 flex flex-wrap gap-2">
        {plan.status === "active" ? (
          <>
            <button type="button" disabled={change.isPending} onClick={() => sendOnce(change, { id: plan.id, change: { action: "pause" } })} className={pill}><Pause className="size-3.5" aria-hidden />{t("auto.pause")}</button>
            {plan.repeat !== "once" ? <button type="button" disabled={change.isPending} onClick={() => sendOnce(change, { id: plan.id, change: { action: "skip" } })} className={pill}><SkipForward className="size-3.5" aria-hidden />{t("auto.skip")}</button> : null}
          </>
        ) : null}
        {plan.status === "paused" && plan.pausedReason !== "noAddress" && !(plan.repeat === "once" && !plan.nextRunAt) ? (
          <button type="button" disabled={change.isPending} onClick={() => sendOnce(change, { id: plan.id, change: { action: "resume" } })} className={pill}><Play className="size-3.5" aria-hidden />{t("auto.resume")}</button>
        ) : null}
        <button type="button" aria-expanded={editing === "schedule"} onClick={() => setEditing(editing === "schedule" ? null : "schedule")} className={pill}><CalendarClock className="size-3.5" aria-hidden />{t("auto.reschedule")}</button>
        <button type="button" aria-expanded={editing === "address"} onClick={() => setEditing(editing === "address" ? null : "address")} className={pill}><MapPin className="size-3.5" aria-hidden />{t("auto.changeAddress")}</button>
        <button type="button" aria-expanded={editing === "name"} onClick={() => setEditing(editing === "name" ? null : "name")} className={pill}><Pencil className="size-3.5" aria-hidden />{t("auto.rename")}</button>
        <button type="button" onClick={() => setDeleting(true)} className={`${pill} text-[#8c2f22]`}><Trash2 className="size-3.5" aria-hidden />{t("auto.delete")}</button>
      </div>

      {editing === "schedule" ? <RescheduleForm plan={plan} onSave={schedule => sendOnce(change, { id: plan.id, change: { action: "schedule", ...schedule } })} pending={change.isPending} /> : null}
      {editing === "address" ? <AddressForm plan={plan} onSave={addressId => sendOnce(change, { id: plan.id, change: { action: "address", addressId } })} pending={change.isPending} /> : null}
      {editing === "name" ? <NameForm plan={plan} onSave={name => sendOnce(change, { id: plan.id, change: { action: "rename", name } })} pending={change.isPending} /> : null}

      <ConfirmDialog
        open={deleting}
        tone="danger"
        icon={<Trash2 className="size-5" />}
        title={t("auto.deleteTitle", { plan: isolate(title) })}
        body={t("auto.deleteBody")}
        confirmLabel={t("auto.delete")}
        pending={change.isPending}
        onClose={() => setDeleting(false)}
        onConfirm={() => change.mutate({ id: plan.id, change: { action: "delete" } })}
      />
    </li>
  );
}

function ItemRow({ item, lastOne }: { item: Item; lastOne: boolean }) {
  const { t, tError, isArabic } = useTranslation();
  const name = itemTitle(item, isArabic);
  const money = useMoney();
  const ask = useConfirmRemoval();
  const utils = trpc.useUtils();
  const amount = (value: string) => money({ amount: value, currencyCode: "KWD" });
  const change = trpc.autoPurchase.changeItem.useMutation({
    onSuccess: () => void utils.autoPurchase.mine.invalidate(),
    onError: error => { toast.error(tError(error.message)); void utils.autoPurchase.mine.invalidate(); },
  });
  return (
    <li className="flex gap-3 py-2">
      <Thumb src={item.image} alt="" className="size-12 shrink-0 rounded-xl bg-white object-contain" />
      <div className="min-w-0 flex-1">
        <p className="text-[13px] font-extrabold">
          {item.productHandle
            ? <Link href={`/products/${item.productHandle}`} className="underline underline-offset-2"><bdi>{name}</bdi></Link>
            : <bdi>{name}</bdi>}
          {item.variantTitle && !isDefaultVariantTitle(item.variantTitle) ? <span className="font-bold ink-muted"> · <bdi>{item.variantTitle}</bdi></span> : null}
        </p>
        <p className="mt-0.5 ink-muted">
          {item.priceNow && item.priceNow !== item.priceCeiling
            ? t("auto.priceLine", { price: amount(item.priceNow), ceiling: amount(item.priceCeiling) })
            : t("auto.each", { price: amount(item.priceCeiling) })}
        </p>
        {item.leftOut ? <p className="mt-0.5 font-bold text-[#8c2f22]">{t(WHY[item.leftOut])}</p> : null}
        <div className="mt-1.5 flex flex-wrap items-center gap-2">
          <div role="group" aria-label={t("auto.quantityOf", { name })}>
          <QuantityStepper
            size="compact"
            value={item.quantity}
            max={MAX_AUTO_QUANTITY}
            onChange={next => {
              const quantity = typeof next === "function" ? next(item.quantity) : next;
              if (quantity !== item.quantity && quantity >= 1) change.mutate({ id: item.id, change: { action: "quantity", quantity } });
            }}
          />
          </div>
          {item.leftOut === "priceRose" && item.priceNow ? (
            <button type="button" disabled={change.isPending} onClick={() => sendOnce(change, { id: item.id, change: { action: "acceptPrice", price: item.priceNow! } })} className="glass-navy pressable type-control rounded-full px-3.5 py-2">
              {t("auto.acceptPrice", { price: amount(item.priceNow) })}
            </button>
          ) : null}
          {!lastOne ? (
            <button
              type="button"
              aria-label={t("auto.remove", { name })}
              onClick={async () => {
                if (await ask({ title: t("auto.removeTitle"), body: t("auto.removeBody", { name: isolate(name) }) })) {
                  sendOnce(change, { id: item.id, change: { action: "remove" } });
                }
              }}
              className="glass pressable inline-flex size-9 items-center justify-center rounded-full"
            >
              <Trash2 className="size-4" aria-hidden />
            </button>
          ) : null}
        </div>
      </div>
    </li>
  );
}

function RescheduleForm({ plan, onSave, pending }: { plan: Plan; onSave: (schedule: Schedule) => void; pending: boolean }) {
  const { t } = useTranslation();
  const dayId = useId();
  const start = plan.nextRunAt && new Date(plan.nextRunAt).getTime() > Date.now() ? slotOf(new Date(plan.nextRunAt)) : suggestedSlot(new Date());
  const [schedule, setSchedule] = useState<Schedule>({ repeat: plan.repeat, day: start.day, hour: plan.nextRunAt ? plan.runHour : start.hour });
  const [problem, setProblem] = useState<AutoPlanProblem | null>(null);
  const gate = usePressGate();
  return (
    <form
      noValidate
      className="mt-3 grid gap-3 rounded-2xl bg-[#f6f8fb] p-3 sm:grid-cols-2"
      onSubmit={event => {
        event.preventDefault();
        const issue = scheduleProblem(schedule, new Date());
        setProblem(issue);
        if (issue) { document.getElementById(dayId)?.focus(); return; }
        if (gate(pending)) onSave(schedule);
      }}
    >
      <ScheduleFields value={schedule} onChange={next => { setSchedule(next); setProblem(null); }} problem={problem} dayId={dayId} />
      <div className="sm:col-span-2"><button type="submit" className="glass-navy pressable type-control rounded-full px-5 py-2">{t("auto.save")}</button></div>
    </form>
  );
}

function AddressForm({ plan, onSave, pending }: { plan: Plan; onSave: (addressId: number) => void; pending: boolean }) {
  const { t } = useTranslation();
  const book = trpc.customer.addresses.list.useQuery();
  const [chosen, setChosen] = useState<number | null>(plan.address?.id ?? null);
  const gate = usePressGate();
  const value = chosen ?? book.data?.[0]?.id ?? null;
  return (
    <form
      noValidate
      className="mt-3 rounded-2xl bg-[#f6f8fb] p-3"
      onSubmit={event => { event.preventDefault(); if (value && gate(pending)) onSave(value); }}
    >
      {book.data && book.data.length === 0 ? (
        <p>{t("auto.needAddress")} <Link href="/account/addresses" className="font-extrabold ink-accent underline underline-offset-2">{t("auto.addAddress")}</Link></p>
      ) : (
        <>
          <label className="block">
            <span className="block text-[12px] font-extrabold ink-muted">{t("auto.deliverTo")}</span>
            <Select aria-label={t("auto.deliverTo")} value={value ?? ""} onChange={event => setChosen(Number(event.target.value))} className="glass-field mt-1 h-10 w-full rounded-full px-4 text-sm">
              {(book.data ?? []).map(address => <option key={address.id} value={address.id}>{address.label}</option>)}
            </Select>
          </label>
          <button type="submit" className="glass-navy pressable type-control mt-3 rounded-full px-5 py-2">{t("auto.save")}</button>
        </>
      )}
    </form>
  );
}

function NameForm({ plan, onSave, pending }: { plan: Plan; onSave: (name: string | null) => void; pending: boolean }) {
  const { t } = useTranslation();
  const id = useId();
  const [name, setName] = useState(plan.name ?? "");
  const [problem, setProblem] = useState<AutoPlanProblem | null>(null);
  const gate = usePressGate();
  return (
    <form
      noValidate
      className="mt-3 rounded-2xl bg-[#f6f8fb] p-3"
      onSubmit={event => {
        event.preventDefault();
        const issue = nameProblem(name);
        setProblem(issue);
        if (issue) { document.getElementById(id)?.focus(); return; }
        if (gate(pending)) onSave(cleanPlanName(name));
      }}
    >
      <label className="block">
        <span className="block text-[12px] font-extrabold ink-muted">{t("auto.name")}</span>
        <input id={id} type="text" value={name} maxLength={120} placeholder={t("auto.namePlaceholder")} onChange={event => { setName(event.target.value); setProblem(null); }} aria-invalid={problem ? true : undefined} className="glass-field mt-1 h-10 w-full rounded-full px-4 text-sm" />
        {problem ? <span className="mt-1 block text-[12px] font-semibold text-[#8c2f22]">{t(problem)}</span> : null}
      </label>
      <button type="submit" className="glass-navy pressable type-control mt-3 rounded-full px-5 py-2">{t("auto.save")}</button>
    </form>
  );
}
