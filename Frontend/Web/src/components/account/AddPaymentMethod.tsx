/**
 * "Add a payment method", drawn ahead of the payment provider, on the owner's
 * word ("add a mockup design for adding your payment method … later on we
 * will integrate the payment methods … so do the design for now for it to be
 * ready for future"). The Payment methods page's Add opens it: a sheet from a
 * phone's foot, a card from `sm`.
 *
 * **It is a preview, and says so before anything else.** The three ways are
 * checkout's own round faces (`RoundChoice`), and choosing one shows what
 * adding it will be: a card's face and its four boxes, a switch to make it the
 * default and Save card; KNET, which is paid on the bank's own page and saves
 * nothing; Apple Pay, which uses the cards in the shopper's Apple Wallet.
 * **The card's boxes are switched off** (one `fieldset disabled`), and so are
 * the switch and Save: a box that takes a real card number and then cannot
 * keep it is a form that lies, and somebody typing their card into it has
 * been taught to trust a page that did nothing with it. They wear the
 * `autocomplete` names a card form needs, so turning the form on is the
 * provider's tokenising call and taking `disabled` off, not a redesign.
 */
import { paymentFace, RoundFace, RoundLabel, type PaymentMark } from "@/components/checkout/RoundChoice";
import { useOverlay } from "@/hooks/useOverlay";
import { useTranslation } from "@/hooks/useTranslation";
import type { MessageKey } from "@shared/i18n/dictionary";
import { CreditCard, Lock, Sparkles, X } from "lucide-react";
import { useEffect, useId, useRef, useState } from "react";
import { createPortal } from "react-dom";

type Way = "card" | "knet" | "apple";

const WAYS: { way: Way; mark: PaymentMark; title: MessageKey }[] = [
  { way: "card", mark: "card", title: "payments.add.typeCard" },
  { way: "knet", mark: "knet", title: "checkout.payKnet" },
  { way: "apple", mark: "apple", title: "checkout.payApple" },
];

export function AddPaymentMethod({ onClose }: { onClose: () => void }) {
  const { t } = useTranslation();
  const [way, setWay] = useState<Way>("card");
  const titleId = useId();
  const previewId = useId();
  const close = useRef<HTMLButtonElement>(null);
  useOverlay(true, onClose);
  /* The overlay's own focus goes in after `useOverlay` has kept the opener. */
  useEffect(() => { close.current?.focus(); }, []);

  return createPortal(
    <div className="overlay-scrim fixed inset-0 z-[90] flex items-end justify-center bg-[#061b3b]/40 sm:items-center sm:p-6" onClick={onClose}>
      <div
        role="dialog"
        aria-modal="true"
        aria-labelledby={titleId}
        aria-describedby={previewId}
        data-testid="add-payment-method"
        onClick={event => event.stopPropagation()}
        className="overlay-sheet flex max-h-[92svh] w-full flex-col overflow-hidden rounded-t-3xl bg-white shadow-[0_-12px_40px_rgba(10,40,90,.18)] sm:max-w-md sm:rounded-3xl"
      >
        <div className="flex items-center gap-3 border-b border-[#eef1f5] px-4 pb-3 pt-4">
          <span aria-hidden className="grid size-10 shrink-0 place-items-center rounded-full bg-[#eef3fa] text-[#0a285a]">
            <CreditCard className="size-5" />
          </span>
          <h2 id={titleId} className="min-w-0 flex-1 text-[17px] font-extrabold leading-6 text-[#0a285a]">{t("payments.addCard")}</h2>
          <button ref={close} type="button" onClick={onClose} aria-label={t("common.close")} className="tap-target -m-1 grid size-9 shrink-0 place-items-center rounded-full text-[#536b8c] hover:bg-[#0a285a]/[.06]">
            <X className="size-5" aria-hidden />
          </button>
        </div>

        <div className="flex-1 space-y-5 overflow-y-auto overscroll-contain px-4 pb-5 pt-4">
          <p id={previewId} className="flex items-start gap-2.5 rounded-2xl border border-dashed border-[#e8b98f] bg-[#fff7ef] px-3.5 py-3 text-[13px] leading-5 text-[#7a3b1d]">
            <Sparkles className="mt-0.5 size-4 shrink-0" aria-hidden />
            <span>
              <span className="me-1.5 inline-block rounded-full bg-[#7a3b1d] px-2 py-px text-[11px] font-bold text-white">{t("checkout.paySoon")}</span>
              {t("payments.add.preview")}
            </span>
          </p>

          <fieldset>
            <legend className="mb-2 text-[14px] font-extrabold text-[#0a285a]">{t("payments.add.chooseType")}</legend>
            <div className="grid grid-cols-3 gap-2">
              {WAYS.map(entry => {
                const chosen = entry.way === way;
                const face = paymentFace(entry.mark, chosen);
                return (
                  <label key={entry.way} className="flex min-w-0 cursor-pointer flex-col items-center rounded-2xl px-0.5 pb-1 pt-1.5">
                    <input type="radio" name="add-payment-way" value={entry.way} checked={chosen} onChange={() => setWay(entry.way)} className="peer sr-only" />
                    <span className="rounded-full peer-focus-visible:outline peer-focus-visible:outline-2 peer-focus-visible:outline-offset-4 peer-focus-visible:outline-[#0a285a]">
                      <RoundFace fill={face.fill} ring={chosen}>{face.mark}</RoundFace>
                    </span>
                    <RoundLabel title={t(entry.title)} />
                  </label>
                );
              })}
            </div>
          </fieldset>

          {way === "card" ? <CardPreview /> : way === "knet" ? <KnetPreview /> : <ApplePreview />}
        </div>

        {way === "card" ? (
          <div className="border-t border-[#eef1f5] px-4 pb-[max(1rem,env(safe-area-inset-bottom))] pt-3">
            <button
              type="button"
              disabled
              aria-describedby={previewId}
              className="flex min-h-12 w-full items-center justify-center gap-2 rounded-full bg-[#0a285a] px-5 text-[15px] font-bold text-white disabled:cursor-not-allowed disabled:bg-[#c9d2df] disabled:text-[#4a5a72]"
            >
              <Lock className="size-4" aria-hidden />
              {t("payments.add.save")}
              <span className="rounded-full bg-white/70 px-2 py-0.5 text-[12px] font-bold text-[#4a5a72]">{t("checkout.paySoon")}</span>
            </button>
          </div>
        ) : null}
      </div>
    </div>,
    document.body,
  );
}

/** A card's face as the boxes would fill it, then the boxes, the default switch and how the number is kept. */
function CardPreview() {
  const { t } = useTranslation();
  const id = useId();
  const box =
    "mt-1 block h-12 w-full rounded-[14px] border border-[#d6dfeb] bg-[#f5f8fc] px-3.5 text-[16px] text-[#0a285a] placeholder:text-[#8693a6] disabled:cursor-not-allowed";
  const label = "block text-[13px] font-bold text-[#0a285a]";
  return (
    <div className="space-y-4" data-testid="add-payment-card">
      <CardFace />
      <p className="text-[13px] leading-5 ink-muted">{t("payments.add.accepts")}</p>
      <fieldset disabled className="space-y-3">
        <legend className="sr-only">{t("payments.add.typeCard")}</legend>
        <label className={label} htmlFor={`${id}-number`}>
          {t("payments.add.cardNumber")}
          <input id={`${id}-number`} dir="ltr" inputMode="numeric" autoComplete="cc-number" placeholder="1234 5678 9012 3456" className={`${box} rtl:text-right`} />
        </label>
        <label className={label} htmlFor={`${id}-name`}>
          {t("payments.add.nameOnCard")}
          <input id={`${id}-name`} autoComplete="cc-name" placeholder={t("payments.add.nameHint")} className={box} />
        </label>
        <div className="grid grid-cols-2 gap-3">
          <label className={`${label} min-w-0`} htmlFor={`${id}-expiry`}>
            {t("payments.add.expiry")}
            <input id={`${id}-expiry`} dir="ltr" inputMode="numeric" autoComplete="cc-exp" placeholder={t("payments.add.expiryHint")} className={`${box} rtl:text-right`} />
          </label>
          <label className={`${label} min-w-0`} htmlFor={`${id}-cvv`}>
            {t("payments.add.cvv")}
            <input id={`${id}-cvv`} dir="ltr" inputMode="numeric" autoComplete="cc-csc" placeholder="123" aria-describedby={`${id}-cvv-hint`} className={`${box} rtl:text-right`} />
            <span id={`${id}-cvv-hint`} className="mt-1 block text-[12px] font-medium ink-muted">{t("payments.add.cvvHint")}</span>
          </label>
        </div>
        <label className="flex min-h-12 items-center justify-between gap-3 rounded-2xl border border-[#e1e6ee] px-3.5 py-2.5 text-[14px] font-bold text-[#0a285a]">
          <span className="min-w-0">{t("payments.add.makeDefault")}</span>
          <input type="checkbox" role="switch" className="switch" />
        </label>
      </fieldset>
      <p className="flex items-start gap-2 text-[13px] leading-5 ink-muted">
        <Lock className="mt-0.5 size-4 shrink-0" aria-hidden />
        {t("payments.add.tokenNote")}
      </p>
    </div>
  );
}

/**
 * The card as the boxes above it would fill it, drawn for the eye alone. A
 * card is printed left to right in either language, so its face keeps that
 * direction on the Arabic page, the map's rule.
 */
function CardFace() {
  const { t } = useTranslation();
  return (
    <div aria-hidden className="relative mx-auto aspect-[1.586] w-full max-w-[340px] overflow-hidden rounded-[20px] bg-[#0a285a] p-5 text-white shadow-[0_14px_30px_-12px_rgba(10,40,90,.55)] [direction:ltr]">
      <span className="absolute -end-16 -top-20 size-56 rounded-full bg-[#123a78]" />
      <span className="absolute -bottom-24 -start-10 size-52 rounded-full bg-[#0d3372]" />
      <div className="relative flex h-full flex-col">
        <div className="flex items-center justify-between">
          <span className="grid h-8 w-11 grid-cols-3 gap-px overflow-hidden rounded-md bg-[#c9a24e] p-1">
            <span className="rounded-sm bg-[#e2c27a]" />
            <span className="rounded-sm bg-[#e2c27a]" />
            <span className="rounded-sm bg-[#e2c27a]" />
          </span>
          <svg viewBox="0 0 24 24" className="size-6 text-white/80" fill="none" stroke="currentColor" strokeWidth={2} strokeLinecap="round" focusable="false">
            <path d="M8.5 8a6 6 0 0 1 0 8" />
            <path d="M12 5.5a10 10 0 0 1 0 13" />
            <path d="M15.5 3a14 14 0 0 1 0 18" />
          </svg>
        </div>
        <p className="mt-auto text-[20px] font-semibold tabular-nums tracking-[0.12em] text-white/90">•••• •••• •••• ••••</p>
        <div className="mt-3 flex items-end justify-between gap-3">
          <div className="min-w-0">
            <p className="truncate text-[12px] text-white/65">{t("payments.add.nameOnCard")}</p>
            <p className="mt-0.5 text-[13px] font-semibold tabular-nums text-white/85">MM/YY</p>
          </div>
          <span className="flex shrink-0 items-center gap-2">
            <span className="text-[18px] font-black italic tracking-[-0.02em]">VISA</span>
            <svg viewBox="0 0 32 20" className="h-6 w-auto" focusable="false">
              <circle cx="11" cy="10" r="9" fill="#eb001b" />
              <circle cx="21" cy="10" r="9" fill="#f79e1b" />
              <path d="M16 2.6a9 9 0 0 1 0 14.8a9 9 0 0 1 0-14.8z" fill="#ff5f00" />
            </svg>
          </span>
        </div>
      </div>
    </div>
  );
}

export function KnetPreview() {
  const { t } = useTranslation();
  const steps: MessageKey[] = ["payments.add.knetStep1", "payments.add.knetStep2", "payments.add.knetStep3"];
  return (
    <div className="space-y-4" data-testid="add-payment-knet">
      <p className="text-[14px] leading-6 text-[#2b3a55]">{t("payments.add.knetBody")}</p>
      <ol className="space-y-2.5">
        {steps.map((step, index) => (
          <li key={step} className="flex items-start gap-3 rounded-2xl border border-[#e1e6ee] px-3.5 py-3">
            <span aria-hidden className="grid size-7 shrink-0 place-items-center rounded-full bg-[#eef3fa] text-[13px] font-extrabold text-[#0a285a]">{index + 1}</span>
            <span className="min-w-0 pt-0.5 text-[14px] leading-5 text-[#0a285a]">{t(step)}</span>
          </li>
        ))}
      </ol>
    </div>
  );
}

export function ApplePreview() {
  const { t } = useTranslation();
  const face = paymentFace("apple", false);
  return (
    <div className="flex items-start gap-3.5 rounded-2xl border border-[#e1e6ee] px-3.5 py-3.5" data-testid="add-payment-apple">
      <RoundFace fill={face.fill} ring={false}>{face.mark}</RoundFace>
      <p className="min-w-0 text-[14px] leading-6 text-[#2b3a55]">{t("payments.add.appleBody")}</p>
    </div>
  );
}
