/**
 * "Add a payment method", drawn ahead of the payment provider, on the owner's
 * word ("add a mockup design for adding your payment method … so do the
 * design for now for it to be ready for future"). The Payment methods page's
 * Add opens it: a sheet from a phone's foot, a card from `sm`.
 *
 * **A card or PayPal, on the owner's word** ("there shouldn't be KNET or Apple
 * Pay. There should be credit card and PayPal"): KNET and Apple Pay are ways
 * to pay at checkout and save nothing, so they left this sheet. Each is a
 * tile in a radio group, the card's carrying the marks of the three networks
 * NetLet takes and PayPal's its own.
 *
 * **The card's number is recognised as it is typed** ("it should
 * automatically detect what type of card it is. Visa, Mastercard or American
 * Express"; `Shared/commerce/cardNumber.ts`): the card's face turns that
 * network's colour and carries its mark, the mark shows at the end of the box,
 * the other two fade in the row of the cards taken, and a screen reader is
 * told once. The number is grouped as the card prints it, the security code
 * asks four digits of an American Express, and a number none of the three
 * could be, a check digit that does not add up, a month that is not one and
 * a card that has expired are each said under their box.
 *
 * **It is still a preview, and says so before anything else**: the boxes take
 * typing so the card can be recognised, and **nothing typed is sent or kept**
 * — the sheet holds it in its own state and forgets it when it closes, and
 * Save card (and PayPal's Connect) stay off with "Coming soon" until a
 * payment provider takes the number itself (its tokenising call). The boxes
 * wear the `autocomplete` names a card form needs, so turning it on is that
 * call, not a redesign.
 */
import { MarkBadge, PaymentMark } from "@/components/account/PaymentMarks";
import { useOverlay } from "@/hooks/useOverlay";
import { useTranslation } from "@/hooks/useTranslation";
import {
  CARD_BRANDS,
  cardBrand,
  cardDigits,
  cardGroups,
  cardMaxDigits,
  cardNumberProblem,
  cvcDigits,
  cvcLength,
  expiryProblem,
  formatCardNumber,
  formatExpiry,
  type CardBrand,
} from "@shared/commerce/cardNumber";
import type { MessageKey } from "@shared/i18n/dictionary";
import { Check, CreditCard, Lock, Sparkles, X } from "lucide-react";
import { useEffect, useId, useRef, useState, type ReactNode } from "react";
import { createPortal } from "react-dom";

type Way = "card" | "paypal";

const BRAND_NAME: Record<CardBrand, MessageKey> = {
  visa: "payments.brand.visa",
  mastercard: "payments.brand.mastercard",
  amex: "payments.brand.amex",
};

/* The card's face in the network's own colour once it is known; NetLet's navy before. */
const FACE: Record<CardBrand | "none", string> = {
  none: "bg-[#0a285a]",
  visa: "bg-[#1a1f71]",
  mastercard: "bg-[#1d1d1f]",
  amex: "bg-[#006fcf]",
};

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
            <div className="grid grid-cols-2 gap-2.5">
              <WayTile way="card" chosen={way === "card"} onChoose={setWay} title={t("payments.add.typeCard")}>
                <span className="flex items-center gap-1">
                  {CARD_BRANDS.map(brand => <MarkBadge key={brand} name={brand} size="sm" />)}
                </span>
              </WayTile>
              <WayTile way="paypal" chosen={way === "paypal"} onChoose={setWay} title={t("payments.add.typePaypal")}>
                <PaypalWordmark className="h-6" />
              </WayTile>
            </div>
          </fieldset>

          {way === "card" ? <CardPreview /> : <PaypalPreview />}
        </div>

        <div className="border-t border-[#eef1f5] px-4 pb-[max(1rem,env(safe-area-inset-bottom))] pt-3">
          {way === "card" ? (
            <button
              type="button"
              disabled
              aria-describedby={previewId}
              data-testid="add-payment-save"
              className="flex min-h-12 w-full items-center justify-center gap-2 rounded-full bg-[#0a285a] px-5 text-[15px] font-bold text-white disabled:cursor-not-allowed disabled:bg-[#c9d2df] disabled:text-[#4a5a72]"
            >
              <Lock className="size-4" aria-hidden />
              {t("payments.add.save")}
              <span className="rounded-full bg-white/70 px-2 py-0.5 text-[12px] font-bold text-[#4a5a72]">{t("checkout.paySoon")}</span>
            </button>
          ) : (
            /* PayPal's own button: its gold and its mark, off with the rest of the preview. */
            <button
              type="button"
              disabled
              aria-describedby={previewId}
              aria-label={t("payments.add.connectPaypal")}
              data-testid="add-payment-paypal-connect"
              className="flex min-h-12 w-full cursor-not-allowed items-center justify-center gap-2.5 rounded-full bg-[#ffc439] px-5 opacity-60"
            >
              <PaypalWordmark className="h-[22px]" />
              <span className="rounded-full bg-white/80 px-2 py-0.5 text-[12px] font-bold text-[#4a3a00]">{t("checkout.paySoon")}</span>
            </button>
          )}
        </div>
      </div>
    </div>,
    document.body,
  );
}

/** A way to save, as a tile: its marks, its name, a navy rim and a tick while it is chosen. A real radio underneath. */
function WayTile({ way, chosen, onChoose, title, children }: { way: Way; chosen: boolean; onChoose: (way: Way) => void; title: string; children: ReactNode }) {
  return (
    <label
      data-testid={`add-payment-way-${way}`}
      className={`relative flex min-h-[92px] min-w-0 cursor-pointer flex-col items-center justify-center gap-2.5 rounded-2xl border px-2 py-3 text-center transition-[border-color,box-shadow] has-[:focus-visible]:ring-4 has-[:focus-visible]:ring-[#0a285a]/20 ${
        chosen ? "border-[#0a285a] bg-[#f5f8fc] shadow-[inset_0_0_0_1px_#0a285a]" : "border-[#d6dfeb] bg-white hover:bg-[#f0f2f5]"
      }`}
    >
      <input type="radio" name="add-payment-way" value={way} checked={chosen} onChange={() => onChoose(way)} className="sr-only" />
      {children}
      <span className="text-[13px] font-bold leading-4 text-[#0a285a]">{title}</span>
      {chosen ? (
        <span aria-hidden className="absolute -end-1.5 -top-1.5 grid size-5 place-items-center rounded-full border-2 border-white bg-[#0a285a] text-white">
          <Check className="size-3" strokeWidth={3} />
        </span>
      ) : null}
    </label>
  );
}

/** PayPal's mark and its name in its two blues, drawn left to right in either language. */
function PaypalWordmark({ className }: { className?: string }) {
  return (
    <span aria-hidden className={`inline-flex items-center gap-1 [direction:ltr] ${className ?? ""}`}>
      <PaymentMark name="paypal" className="h-full w-auto" />
      <span className="text-[17px] font-extrabold italic leading-none tracking-[-0.02em]">
        <span className="text-[#003087]">Pay</span>
        <span className="text-[#003087]">Pal</span>
      </span>
    </span>
  );
}

/** The card: its face as the boxes fill it, the networks taken, the boxes, the default switch and how the number is kept. */
function CardPreview() {
  const { t } = useTranslation();
  const id = useId();
  const [number, setNumber] = useState("");
  const [name, setName] = useState("");
  const [expiry, setExpiry] = useState("");
  const [cvc, setCvc] = useState("");
  const digits = cardDigits(number);
  const brand = cardBrand(digits);
  const numberProblem = cardNumberProblem(digits);
  const today = new Date();
  const expiryIssue = expiryProblem(expiry, { year: today.getFullYear(), month: today.getMonth() + 1 });
  const box =
    "block h-12 w-full rounded-[14px] border border-[#d6dfeb] bg-[#f5f8fc] px-3.5 text-[16px] text-[#0a285a] placeholder:text-[#8693a6] focus:border-[#0a285a] focus:bg-white focus:outline-none focus:ring-4 focus:ring-[#0a285a]/10 aria-[invalid=true]:border-[#b42318]";
  const label = "block text-[13px] font-bold text-[#0a285a]";
  const problemLine = "mt-1 block text-[12px] font-semibold text-[#b42318]";
  return (
    <div className="space-y-4" data-testid="add-payment-card">
      <CardFace digits={digits} brand={brand} name={name} expiry={expiry} />
      <div className="flex flex-wrap items-center gap-x-3 gap-y-1.5">
        <span className="flex items-center gap-1.5" data-testid="add-payment-networks">
          {CARD_BRANDS.map(network => (
            <span key={network} data-network={network} data-dim={brand !== null && brand !== network ? "true" : "false"}>
              <MarkBadge name={network} dim={brand !== null && brand !== network} />
            </span>
          ))}
        </span>
        <p className="min-w-0 flex-1 basis-40 text-[13px] leading-5 ink-muted">{t("payments.add.accepts")}</p>
      </div>
      {/* Said once, as the network becomes known. */}
      <p className="sr-only" aria-live="polite">{brand ? t("payments.add.detected", { brand: t(BRAND_NAME[brand]) }) : ""}</p>
      <div className="space-y-3">
        <div>
          <label className={label} htmlFor={`${id}-number`}>{t("payments.add.cardNumber")}</label>
          {/* A card number reads left to right in either language, its network's mark at its end. */}
          <span dir="ltr" className="relative mt-1 block">
            <input
              id={`${id}-number`}
              dir="ltr"
              inputMode="numeric"
              autoComplete="cc-number"
              placeholder={brand === "amex" ? "3782 822463 10005" : "1234 5678 9012 3456"}
              value={formatCardNumber(digits)}
              onChange={event => setNumber(event.target.value)}
              maxLength={cardMaxDigits(brand) + cardGroups(brand).length}
              aria-invalid={numberProblem !== null}
              aria-describedby={numberProblem ? `${id}-number-problem` : undefined}
              data-testid="add-payment-number"
              className={`${box} pe-16 tabular-nums tracking-[0.04em]`}
            />
            <span className="pointer-events-none absolute inset-y-0 end-3 grid place-items-center">
              {brand ? (
                <span data-testid="add-payment-brand" data-brand={brand}>
                  <MarkBadge name={brand} />
                </span>
              ) : (
                <CreditCard aria-hidden className="size-5 text-[#8693a6]" />
              )}
            </span>
          </span>
          {numberProblem ? (
            <span id={`${id}-number-problem`} className={problemLine} data-testid="add-payment-number-problem">
              {t(numberProblem === "unsupported" ? "payments.add.unsupported" : "payments.add.invalidNumber")}
            </span>
          ) : null}
        </div>
        <label className={label} htmlFor={`${id}-name`}>
          {t("payments.add.nameOnCard")}
          <input id={`${id}-name`} autoComplete="cc-name" maxLength={60} placeholder={t("payments.add.nameHint")} value={name} onChange={event => setName(event.target.value)} className={`${box} mt-1`} />
        </label>
        <div className="grid grid-cols-2 gap-3">
          <div className="min-w-0">
            <label className={label} htmlFor={`${id}-expiry`}>{t("payments.add.expiry")}</label>
            <input
              id={`${id}-expiry`}
              dir="ltr"
              inputMode="numeric"
              autoComplete="cc-exp"
              placeholder={t("payments.add.expiryHint")}
              value={expiry}
              maxLength={5}
              onChange={event => setExpiry(formatExpiry(event.target.value))}
              aria-invalid={expiryIssue !== null}
              aria-describedby={expiryIssue ? `${id}-expiry-problem` : undefined}
              data-testid="add-payment-expiry"
              className={`${box} mt-1 tabular-nums rtl:text-right`}
            />
            {expiryIssue ? (
              <span id={`${id}-expiry-problem`} className={problemLine}>
                {t(expiryIssue === "month" ? "payments.add.badMonth" : "payments.add.expired")}
              </span>
            ) : null}
          </div>
          <div className="min-w-0">
            <label className={label} htmlFor={`${id}-cvv`}>{t("payments.add.cvv")}</label>
            <input
              id={`${id}-cvv`}
              dir="ltr"
              inputMode="numeric"
              autoComplete="cc-csc"
              placeholder={brand === "amex" ? "1234" : "123"}
              value={cvc}
              maxLength={cvcLength(brand)}
              onChange={event => setCvc(cvcDigits(event.target.value, brand))}
              aria-describedby={`${id}-cvv-hint`}
              data-testid="add-payment-cvv"
              className={`${box} mt-1 tabular-nums rtl:text-right`}
            />
            <span id={`${id}-cvv-hint`} className="mt-1 block text-[12px] font-medium ink-muted">
              {t(brand === "amex" ? "payments.add.cvvHintAmex" : "payments.add.cvvHint")}
            </span>
          </div>
        </div>
        <label className="flex min-h-12 items-center justify-between gap-3 rounded-2xl border border-[#e1e6ee] px-3.5 py-2.5 text-[14px] font-bold text-[#0a285a]">
          <span className="min-w-0">{t("payments.add.makeDefault")}</span>
          <input type="checkbox" role="switch" className="switch" />
        </label>
      </div>
      <p className="flex items-start gap-2 text-[13px] leading-5 ink-muted">
        <Lock className="mt-0.5 size-4 shrink-0" aria-hidden />
        {t("payments.add.tokenNote")}
      </p>
    </div>
  );
}

/** The number as the card shows it: what was typed, and dots for the rest, grouped as the network prints it. */
export function faceNumber(digits: string, brand: CardBrand | null): string {
  const length = brand === "amex" ? 15 : Math.max(16, digits.length);
  const padded = (digits + "•".repeat(length)).slice(0, length);
  const out: string[] = [];
  let at = 0;
  for (const size of cardGroups(brand)) {
    if (at >= padded.length) break;
    out.push(padded.slice(at, at + size));
    at += size;
  }
  return out.join(" ");
}

/**
 * The card as the boxes fill it, drawn for the eye alone: NetLet's navy until
 * the number says which network, then that network's colour and mark. A card
 * is printed left to right in either language, so its face keeps that
 * direction on the Arabic page, the map's rule.
 */
function CardFace({ digits, brand, name, expiry }: { digits: string; brand: CardBrand | null; name: string; expiry: string }) {
  const { t } = useTranslation();
  return (
    <div
      aria-hidden
      data-testid="add-payment-face"
      data-brand={brand ?? "none"}
      className={`relative mx-auto aspect-[1.586] w-full max-w-[340px] overflow-hidden rounded-[20px] p-5 text-white shadow-[0_14px_30px_-12px_rgba(10,40,90,.55)] transition-colors duration-300 [direction:ltr] ${FACE[brand ?? "none"]}`}
    >
      <span className="absolute -end-16 -top-20 size-56 rounded-full bg-white/[.07]" />
      <span className="absolute -bottom-24 -start-10 size-52 rounded-full bg-white/[.05]" />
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
        <p className="mt-auto whitespace-nowrap text-[19px] font-semibold tabular-nums tracking-[0.1em] text-white">{faceNumber(digits, brand)}</p>
        <div className="mt-3 flex items-end justify-between gap-3">
          <div className="min-w-0">
            <p className="truncate text-[12px] uppercase tracking-[0.06em] text-white">{name.trim() || t("payments.add.nameOnCard")}</p>
            <p className="mt-0.5 text-[13px] font-semibold tabular-nums text-white">{expiry || "MM/YY"}</p>
          </div>
          <span className="flex h-10 shrink-0 items-center">
            {brand === "visa" ? <PaymentMark name="visa" onDark className="h-[18px] w-auto" /> : null}
            {brand === "mastercard" ? <PaymentMark name="mastercard" className="h-9 w-auto" /> : null}
            {brand === "amex" ? <PaymentMark name="amex" onDark className="h-10 w-auto" /> : null}
          </span>
        </div>
      </div>
    </div>
  );
}

export function PaypalPreview() {
  const { t } = useTranslation();
  const steps: MessageKey[] = ["payments.add.paypalStep1", "payments.add.paypalStep2", "payments.add.paypalStep3"];
  return (
    <div className="space-y-4" data-testid="add-payment-paypal">
      <div className="flex items-start gap-3.5 rounded-2xl border border-[#e1e6ee] bg-[#f7fafd] px-3.5 py-3.5">
        <span aria-hidden className="grid size-12 shrink-0 place-items-center rounded-full border border-[#e1e6ee] bg-white">
          <PaymentMark name="paypal" className="h-6 w-auto" />
        </span>
        <p className="min-w-0 text-[14px] leading-6 text-[#2b3a55]">{t("payments.add.paypalBody")}</p>
      </div>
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
