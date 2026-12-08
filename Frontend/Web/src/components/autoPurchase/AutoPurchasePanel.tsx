/**
 * Auto purchase on the product page (on the owner's word: "the user can set
 * what they want to auto purchase at a given time, with their default
 * payment method"; migration 0095).
 *
 * One line and a button until it is pressed, the price request's rule: a form
 * open under every product's buttons would push the description a screen
 * down for the few who use it. Open, it asks whether this goes in a new plan
 * or one the shopper already has, and for a new one the day, the hour, the
 * repeat and the address — the account's default address chosen to start.
 * The way to pay is never asked: it is the account's default, said here.
 *
 * It says the promise that makes it safe to agree to, in the panel and not in
 * small print: **never charged more than the price shown here.** That is the
 * server's rule — a dearer item is left out — and the shopper is deciding
 * whether to trust a schedule with their money.
 */
import { useId, useState } from "react";
import { Link, useLocation } from "wouter";
import { toast } from "sonner";
import { CalendarClock } from "lucide-react";
import AuthDialog from "@/components/auth/AuthDialog";
import { Select } from "@/components/ui/Select";
import { useAuth } from "@/hooks/useAuth";
import { useFeature } from "@/hooks/useFeature";
import { usePressGate } from "@/hooks/usePressGate";
import { useMoney, useTranslation } from "@/hooks/useTranslation";
import { failedToLoad } from "@/lib/queryState";
import { trpc } from "@/lib/trpc";
import { MAX_AUTO_QUANTITY, cleanPlanName, nameProblem, scheduleProblem, slotAt, suggestedSlot, type AutoPlanProblem } from "@shared/commerce/autoPurchase";
import type { Product, ProductVariant } from "@shared/commerce/types";
import type { MessageKey } from "@shared/i18n/dictionary";
import { multiplyMoney } from "@shared/money";
import { ScheduleFields, planTitle, useSlotLabel, type Schedule } from "./ScheduleFields";

const field = "glass-field mt-1 h-10 w-full rounded-full px-4 text-sm";
const NEW = "new";

/** What a way to pay is called. */
export const PAYMENT_WORDS: Record<string, MessageKey> = {
  cod: "storePay.method.cod",
  knet: "storePay.method.knet",
  card: "storePay.method.card",
  apple_pay: "storePay.method.apple_pay",
};

export function AutoPurchasePanel({ product, variant, quantity }: { product: Product; variant: ProductVariant | undefined; quantity: number }) {
  const on = useFeature("autoPurchase");
  if (!on || !variant || variant.preorder || !variant.availableForSale) return null;
  return <Panel product={product} variant={variant} quantity={quantity} />;
}

function Panel({ product, variant, quantity }: { product: Product; variant: ProductVariant; quantity: number }) {
  const { t, tError, isArabic } = useTranslation();
  const money = useMoney();
  const slotLabel = useSlotLabel();
  const { isAuthenticated } = useAuth();
  const [, navigate] = useLocation();
  const titleId = useId();
  const dayId = useId();
  const nameId = useId();
  const [open, setOpen] = useState(false);
  const [authOpen, setAuthOpen] = useState(false);
  const [target, setTarget] = useState<string>(NEW);
  const [schedule, setSchedule] = useState<Schedule>(() => ({ repeat: "weekly", ...suggestedSlot(new Date()) }));
  const [name, setName] = useState("");
  const [addressId, setAddressId] = useState<number | null>(null);
  const [problem, setProblem] = useState<AutoPlanProblem | null>(null);

  const mine = trpc.autoPurchase.mine.useQuery(undefined, { enabled: isAuthenticated, staleTime: 30_000 });
  const book = trpc.customer.addresses.list.useQuery(undefined, { enabled: isAuthenticated && open });
  const defaults = trpc.customer.defaults.get.useQuery(undefined, { enabled: isAuthenticated && open, staleTime: 60_000, retry: false });
  const chosenAddress = addressId
    ?? (defaults.data?.addressId && book.data?.some(address => address.id === defaults.data?.addressId) ? defaults.data.addressId : null)
    ?? book.data?.[0]?.id
    ?? null;
  const plans = (mine.data?.plans ?? []).filter(plan => plan.status !== "done");
  const payment = mine.data?.payment ?? null;
  const count = Math.min(Math.max(1, quantity), MAX_AUTO_QUANTITY);
  const unit = variant.price.amount;
  const amount = (value: string) => money({ amount: value, currencyCode: variant.price.currencyCode });

  const utils = trpc.useUtils();
  const gate = usePressGate(open);
  const done = (message: string) => {
    toast.success(message, { action: { label: t("auto.see"), onClick: () => navigate("/account/auto-purchase") } });
    setOpen(false);
    void utils.autoPurchase.mine.invalidate();
  };
  const refused = (error: { message: string }) => {
    toast.error(tError(error.message));
    /* Most often the product moved under the page — its price above all —
       so it is read again and the panel shows what it costs now. */
    void utils.commerce.products.byHandle.invalidate();
  };
  const create = trpc.autoPurchase.create.useMutation({
    onSuccess: reply => done(t("auto.done", { when: slotLabel(reply.nextRunAt ?? slotAt(schedule.day, schedule.hour)) })),
    onError: refused,
  });
  const add = trpc.autoPurchase.add.useMutation({
    onSuccess: () => {
      const plan = plans.find(row => String(row.id) === target);
      done(t("auto.added", { plan: plan ? planTitle(plan, t, isArabic) : product.title }));
    },
    onError: refused,
  });
  const pending = create.isPending || add.isPending;

  const submit = () => {
    if (target === NEW) {
      const issue = scheduleProblem(schedule, new Date()) ?? nameProblem(name);
      setProblem(issue);
      if (issue) {
        document.getElementById(issue === "auto.nameTooLong" ? nameId : dayId)?.focus();
        return;
      }
      if (!chosenAddress || !gate(pending)) return;
      create.mutate({
        name: cleanPlanName(name),
        ...schedule,
        addressId: chosenAddress,
        items: [{ variantId: Number(variant.id), quantity: count, expectPrice: unit }],
      });
      return;
    }
    if (!gate(pending)) return;
    add.mutate({ planId: Number(target), variantId: Number(variant.id), quantity: count, expectPrice: unit });
  };

  return (
    <section aria-labelledby={titleId} className="mt-5 rounded-2xl border border-[#d5dfeb] bg-white p-4">
      <h2 id={titleId} className="flex items-center gap-2 text-[14px] font-extrabold text-[#0a285a]">
        <CalendarClock className="size-4" aria-hidden />
        {t("auto.title")}
      </h2>
      <p className="mt-1 text-[12px] leading-5 text-[#0a285a]">
        {isAuthenticated && mine.data && !payment
          ? t("auto.introNoPayment")
          : t("auto.intro", { method: t(PAYMENT_WORDS[payment ?? "cod"]) })}
      </p>
      <p className="mt-1 text-[12px] leading-5 ink-muted">{t("auto.promise", { price: amount(unit) })}</p>

      {!open ? (
        <button
          type="button"
          onClick={() => (isAuthenticated ? setOpen(true) : setAuthOpen(true))}
          className="glass pressable type-control mt-3 rounded-full px-4 py-2"
        >
          {t(isAuthenticated ? "auto.setUp" : "auto.signIn")}
        </button>
      ) : (
        <form
          className="mt-3 grid gap-3 sm:grid-cols-2"
          noValidate
          onSubmit={event => { event.preventDefault(); submit(); }}
        >
          {plans.length ? (
            <label className="block sm:col-span-2">
              <span className="block text-[12px] font-extrabold ink-muted">{t("auto.addTo")}</span>
              <Select aria-label={t("auto.addTo")} value={target} onChange={event => { setTarget(event.target.value); setProblem(null); }} className={field}>
                <option value={NEW}>{t("auto.newPlan")}</option>
                {plans.map(plan => (
                  <option key={plan.id} value={String(plan.id)}>
                    {planTitle(plan, t, isArabic)}
                  </option>
                ))}
              </Select>
            </label>
          ) : null}

          {target === NEW ? (
            <>
              <ScheduleFields value={schedule} onChange={next => { setSchedule(next); setProblem(null); }} problem={problem && problem !== "auto.nameTooLong" ? problem : null} dayId={dayId} />
              <div className="sm:col-span-2">
                {failedToLoad(book) ? (
                  <p role="alert" className="text-[12px] text-[#0a285a]">
                    {t("delivery.loadFailed")}{" "}
                    <button type="button" onClick={() => void book.refetch()} className="font-extrabold ink-accent underline underline-offset-2">{t("home.refreshCatalog")}</button>
                  </p>
                ) : book.data && book.data.length === 0 ? (
                  <p className="text-[12px] text-[#0a285a]">
                    {t("auto.needAddress")}{" "}
                    <Link href="/account/addresses" className="font-extrabold ink-accent underline underline-offset-2">{t("auto.addAddress")}</Link>
                  </p>
                ) : (
                  <label className="block">
                    <span className="block text-[12px] font-extrabold ink-muted">{t("auto.deliverTo")}</span>
                    <Select aria-label={t("auto.deliverTo")} value={chosenAddress ?? ""} onChange={event => setAddressId(Number(event.target.value))} className={field}>
                      {(book.data ?? []).map(address => <option key={address.id} value={address.id}>{address.label}</option>)}
                    </Select>
                  </label>
                )}
              </div>
              <label className="block sm:col-span-2">
                <span className="block text-[12px] font-extrabold ink-muted">{t("auto.name")}</span>
                <input
                  id={nameId}
                  type="text"
                  value={name}
                  maxLength={120}
                  placeholder={t("auto.namePlaceholder")}
                  onChange={event => { setName(event.target.value); setProblem(null); }}
                  aria-invalid={problem === "auto.nameTooLong" ? true : undefined}
                  className={field}
                />
                {problem === "auto.nameTooLong" ? <span className="mt-1 block text-[12px] font-semibold text-[#8c2f22]">{t(problem)}</span> : null}
              </label>
            </>
          ) : null}

          <p className="text-[12px] text-[#0a285a] sm:col-span-2">
            {t("auto.summary", { count: String(count), price: amount(unit), total: amount(multiplyMoney(unit, count)) })}
          </p>
          <div className="flex flex-wrap gap-2 sm:col-span-2">
            <button type="submit" disabled={pending || (target === NEW && !chosenAddress)} className="glass-navy pressable type-control rounded-full px-5 py-2 disabled:opacity-50">
              {t(target === NEW ? "auto.create" : "auto.addToPlan")}
            </button>
            <button type="button" onClick={() => setOpen(false)} className="glass pressable type-control rounded-full px-4 py-2">{t("auto.notNow")}</button>
          </div>
        </form>
      )}
      <AuthDialog open={authOpen} onClose={() => setAuthOpen(false)} />
    </section>
  );
}
