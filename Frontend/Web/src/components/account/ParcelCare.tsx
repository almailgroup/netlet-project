/**
 * After the door: rate the delivery, report damage.
 *
 * Drawn per *parcel* rather than per line, because a parcel — one seller's
 * goods to one door — is what one driver carried. Three things arrive in one
 * box and the shopper has one opinion about how it was handed over.
 *
 * Apart from the product review on purpose (3.4.4): a lamp should not earn one
 * star because the van was late, and the seller does not employ the driver.
 *
 * **Nothing here decides.** Whether a rating is open and whether damage may be
 * reported come from the server with the server's clock, the way the return
 * window does; the page draws the answer and, where the answer is no, says why
 * — "this parcel came from the seller's own van" is something a shopper can act
 * on, and a missing button is not.
 */
import { formatMoney } from "@/lib/format";
import { trpc } from "@/lib/trpc";
import { useTranslation } from "@/hooks/useTranslation";
import { useDateFormat } from "@/hooks/useDateFormat";
import { useFeature } from "@/hooks/useFeature";
import { CLAIM_WINDOW_DAYS, claimCeiling, MAX_CLAIM_DESCRIPTION } from "@shared/commerce/damageClaims";
import { DELIVERY_RATING_WINDOW_DAYS, MAX_DELIVERY_COMMENT, RATING_MAX, RATING_PARTS, overallOf, partsValid, type RatingPart } from "@shared/commerce/deliveryRatings";
import { isMessageKey, type MessageKey } from "@shared/i18n/dictionary";
import type { AppRouter } from "../../../../../Backend/src/routes";
import type { inferRouterOutputs } from "@trpc/server";
import { ShieldAlert, Star, Truck } from "lucide-react";
import { useId, useMemo, useState } from "react";
import { toast } from "sonner";

type OrderDetail = NonNullable<inferRouterOutputs<AppRouter>["orders"]["get"]>;
type Parcel = OrderDetail["parcels"][number];

/** A refusal, with whichever window it is about filled in. Anything that is
    not a key is `tError`'s: it showed "Failed to fetch" as it came. */
export function useRefusal() {
  const { t, tError } = useTranslation();
  return (key: string) => {
    if (!isMessageKey(key)) return tError(key);
    const days = key.startsWith("claims.") ? CLAIM_WINDOW_DAYS : DELIVERY_RATING_WINDOW_DAYS;
    return t(key as MessageKey, { days: String(days) });
  };
}

export function ParcelCare({ reference, currency, parcels }: { reference: string; currency: string; parcels: Parcel[] }) {
  const { t } = useTranslation();
  /* Only parcels there is something to say about: one that has arrived, or one
     already carrying a claim. A list of "not yet" under every open order is
     noise somebody learns to scroll past. */
  const shown = parcels.filter(parcel => parcel.arrivedAt || parcel.claim);
  if (shown.length === 0) return null;

  return (
    <section aria-labelledby={`care-${reference}`} className="mt-5 border-t border-[#e7edf5] pt-4">
      <h4 id={`care-${reference}`} className="type-label ink-muted">{t("delivery.heading")}</h4>
      <ul className="mt-3 space-y-3">
        {shown.map(parcel => (
          <ParcelCard key={parcel.key} reference={reference} currency={currency} parcel={parcel} />
        ))}
      </ul>
    </section>
  );
}

function ParcelCard({ reference, currency, parcel }: { reference: string; currency: string; parcel: Parcel }) {
  const { t } = useTranslation();
  const formatDate = useDateFormat();
  const refusal = useRefusal();
  const [reporting, setReporting] = useState(false);
  const vendor = parcel.vendorName ?? "—";
  /* Both switchable (2.3). A claim already filed still shows its status: the
     switch stops new claims, not the answer to an open one. */
  const ratingsOn = useFeature("deliveryRatings");
  const claimsOn = useFeature("damageClaims");

  return (
    <li className="rounded-xl border border-[#e7edf5] bg-[#fbfcfe] p-4">
      <div className="flex flex-wrap items-baseline justify-between gap-x-4 gap-y-1">
        <p className="inline-flex items-center gap-2 text-sm font-extrabold text-[#0a285a]">
          <Truck className="size-4 shrink-0 rtl:-scale-x-100" aria-hidden />
          <span dir="auto">
            {parcel.destinationLabel
              ? t("delivery.parcelFromTo", { vendor, label: parcel.destinationLabel })
              : t("delivery.parcelFrom", { vendor })}
          </span>
        </p>
        {parcel.arrivedAt ? (
          <span className="text-[12px] ink-muted">{t("delivery.arrivedOn", { date: formatDate(parcel.arrivedAt) })}</span>
        ) : null}
      </div>

      {ratingsOn || parcel.rating ? <RateDelivery reference={reference} parcel={parcel} readOnly={!ratingsOn} /> : null}

      {/* The claim, once there is one: what the shopper is waiting to hear. */}
      {parcel.claim ? <ClaimStatus claim={parcel.claim} currency={currency} /> : null}

      {!claimsOn ? null : reporting ? (
        <ReportDamage reference={reference} currency={currency} parcel={parcel} onDone={() => setReporting(false)} />
      ) : parcel.claimRefusal === null ? (
        <button
          type="button"
          onClick={() => setReporting(true)}
          className="pressable mt-3 inline-flex items-center gap-1.5 rounded-full px-3 py-1.5 text-[12px] font-extrabold text-[#8c2f22] hover:bg-[#fdeceb]"
        >
          <ShieldAlert className="size-3.5" aria-hidden />{t("claims.report")}
        </button>
      ) : parcel.claimRefusal !== "claims.alreadyOpen" && parcel.claimRefusal !== "claims.alreadyPaid" && parcel.arrivedAt ? (
        /* Said rather than hidden, except for the two refusals the claim's own
           status line above already explains. */
        <p className="mt-3 text-[12px] leading-5 ink-muted">{refusal(parcel.claimRefusal)}</p>
      ) : null}

    </li>
  );
}

const PART_LABEL: Record<RatingPart, MessageKey> = {
  speed: "delivery.partSpeed",
  condition: "delivery.partCondition",
  conduct: "delivery.partConduct",
};

function RateDelivery({ reference, parcel, readOnly = false }: { reference: string; parcel: Parcel; readOnly?: boolean }) {
  const { t } = useTranslation();
  const formatDate = useDateFormat();
  const refusal = useRefusal();
  const utils = trpc.useUtils();
  /* Three parts (3.4.4). A rating given before the parts existed opens with
     each part at its one figure, so changing it starts from what was said. */
  const [parts, setParts] = useState<Record<RatingPart, number>>(() => ({
    speed: parcel.rating?.speed ?? parcel.rating?.rating ?? 0,
    condition: parcel.rating?.condition ?? parcel.rating?.rating ?? 0,
    conduct: parcel.rating?.conduct ?? parcel.rating?.rating ?? 0,
  }));
  const [comment, setComment] = useState(parcel.rating?.comment ?? "");

  const rate = trpc.orders.rateDelivery.useMutation({
    onSuccess: () => {
      toast.success(t("delivery.saved"));
      void utils.orders.get.invalidate({ reference });
    },
    onError: error => toast.error(refusal(error.message)),
  });

  const state = parcel.ratingState;
  if (!state.allowed || readOnly) {
    /* Closed: what they said stays visible; not arrived: nothing to say yet. */
    if (!parcel.rating) return !state.allowed && state.reason === "delivery.ratingClosed" ? <p className="mt-3 text-[12px] ink-muted">{refusal(state.reason)}</p> : null;
    const given = parcel.rating;
    return (
      <div className="mt-3 text-[12px] font-bold text-[#0a285a]">
        <p className="inline-flex items-center gap-2">{t("delivery.yourRating")} <Stars value={given.rating} /></p>
        {given.speed !== null && given.condition !== null && given.conduct !== null ? (
          <ul className="mt-1 flex flex-wrap gap-x-4 gap-y-1 font-semibold ink-muted">
            {RATING_PARTS.map(part => (
              <li key={part} className="inline-flex items-center gap-1.5">{t(PART_LABEL[part])} <Stars value={given[part] ?? 0} /></li>
            ))}
          </ul>
        ) : null}
      </div>
    );
  }

  const complete = partsValid(parts);
  const overall = complete ? overallOf(parts) : null;
  const name = `delivery-${reference}-${parcel.key}`;
  return (
    <form
      className="mt-3"
      onSubmit={event => {
        event.preventDefault();
        if (!partsValid(parts)) { toast.error(t("delivery.rateEveryPart")); return; }
        rate.mutate({ reference, parcelKey: parcel.key, ...parts, comment: comment.trim() || null });
      }}
    >
      <p className="text-[12px] font-extrabold text-[#0a285a]">{t("delivery.rateLegend")}</p>
      <p className="mt-0.5 text-[12px] leading-5 ink-muted">{t("delivery.rateNote")}</p>
      <div className="mt-2 space-y-1.5">
        {RATING_PARTS.map(part => (
          /* Radios, because five stars are one choice from a set — the same
             control the product review uses, and for the same reason. */
          <fieldset key={part} className="flex flex-wrap items-center gap-x-3 gap-y-1">
            <legend className="float-start w-24 text-[12px] font-bold text-[#0a285a] sm:w-28">{t(PART_LABEL[part])}</legend>
            <div className="flex gap-1">
              {Array.from({ length: RATING_MAX }, (_, index) => index + 1).map(star => (
                <label key={star} className="cursor-pointer">
                  <input
                    type="radio"
                    name={`${name}-${part}`}
                    value={star}
                    checked={parts[part] === star}
                    onChange={() => setParts(current => ({ ...current, [part]: star }))}
                    className="peer sr-only"
                  />
                  <span className="sr-only">{t(star === 1 ? "review.starsOne" : "review.stars", { count: star })}</span>
                  <Star
                    aria-hidden
                    className={`size-6 transition-colors peer-focus-visible:outline peer-focus-visible:outline-2 peer-focus-visible:outline-[#f2683a] ${
                      star <= parts[part] ? "fill-[#ffb800] text-[#ffb800]" : "text-[#c3ccda]"
                    }`}
                  />
                </label>
              ))}
            </div>
          </fieldset>
        ))}
      </div>
      {overall !== null ? (
        <p className="mt-2 inline-flex items-center gap-2 text-[12px] font-bold text-[#0a285a]" aria-live="polite">
          {t("delivery.overall")} <Stars value={overall} />
        </p>
      ) : null}
      <label className="mt-3 block">
        <span className="block text-[12px] font-extrabold ink-muted">{t("delivery.commentLabel")}</span>
        <input
          value={comment}
          onChange={event => setComment(event.target.value)}
          maxLength={MAX_DELIVERY_COMMENT}
          dir="auto"
          placeholder={t("delivery.commentPlaceholder")}
          className="glass-field mt-1 w-full rounded-full px-4 py-2 text-sm"
        />
      </label>
      <div className="mt-3 flex flex-wrap items-center gap-3">
        <button
          type="submit"
          disabled={rate.isPending}
          className="glass-navy type-control pressable rounded-full px-4 py-2 disabled:opacity-60"
        >
          {t("delivery.save")}
        </button>
        {parcel.rating ? (
          <span className="text-[12px] ink-muted">{t("delivery.openUntil", { date: formatDate(state.closesAt) })}</span>
        ) : null}
      </div>
    </form>
  );
}

function Stars({ value }: { value: number }) {
  const { t } = useTranslation();
  return (
    <span className="inline-flex gap-0.5">
      {Array.from({ length: RATING_MAX }, (_, index) => (
        <Star key={index} aria-hidden className={`size-3.5 ${index < value ? "fill-[#ffb800] text-[#ffb800]" : "text-[#c3ccda]"}`} />
      ))}
      <span className="sr-only">{t("review.outOf", { value })}</span>
    </span>
  );
}

function ClaimStatus({ claim, currency }: { claim: NonNullable<Parcel["claim"]>; currency: string }) {
  const { t, locale } = useTranslation();
  const money = (amount: string) => formatMoney(amount, { currencyCode: currency, locale });
  const line =
    claim.status === "accepted"
      ? t("claims.statusAccepted", { amount: money(claim.awardedAmount ?? claim.claimedAmount) })
      : claim.status === "rejected"
        ? t("claims.statusRejected")
        : t("claims.statusOpen");
  const tone =
    claim.status === "accepted" ? "bg-[#d8ead8] text-[#2f5d33]" : claim.status === "rejected" ? "bg-[#e7edf5] text-[#536b8c]" : "bg-[#fff0ab] text-[#705523]";
  return (
    <div className="mt-3">
      <span className={`inline-flex items-center gap-1.5 rounded-full px-2.5 py-1 text-[12px] font-extrabold ${tone}`}>
        <ShieldAlert className="size-3.5" aria-hidden />{line}
      </span>
      {claim.decisionNote ? <p dir="auto" className="mt-1 text-[12px] leading-5 ink-muted">{claim.decisionNote}</p> : null}
    </div>
  );
}

function ReportDamage({ reference, currency, parcel, onDone }: { reference: string; currency: string; parcel: Parcel; onDone: () => void }) {
  const { t, locale } = useTranslation();
  const refusal = useRefusal();
  const utils = trpc.useUtils();
  const [chosen, setChosen] = useState<number[]>(parcel.lines.length === 1 ? [parcel.lines[0].lineId] : []);
  const [amount, setAmount] = useState("");
  const [description, setDescription] = useState("");
  const [evidenceUrl, setEvidenceUrl] = useState("");
  /* Each problem the server would refuse, said under its box with the press:
     the browser said two in its own words and the third was a greyed button. */
  const [tried, setTried] = useState(false);
  const formId = useId();
  const problems = {
    lines: chosen.length === 0 ? "claims.noLines" : null,
    description: !description.trim() ? "claims.needsDescription" : null,
    evidence: evidenceUrl.trim() && !/^https:\/\//i.test(evidenceUrl.trim()) ? "claims.badEvidence" : null,
  } as const;
  const shown = (key: keyof typeof problems) => (tried ? problems[key] : null);

  /* The same ceiling the server holds a claim to, computed by the same
     function from the same frozen figures — so the hint cannot promise more
     than the API will accept. */
  const ceiling = useMemo(
    () => claimCeiling(parcel.lines.filter(line => chosen.includes(line.lineId))),
    [chosen, parcel.lines],
  );

  const file = trpc.orders.claimDamage.useMutation({
    onSuccess: () => {
      toast.success(t("claims.filed"));
      void utils.orders.get.invalidate({ reference });
      onDone();
    },
    onError: error => toast.error(refusal(error.message)),
  });

  return (
    <form
      className="mt-4 rounded-xl border border-[#f3d2cc] bg-white p-4"
      noValidate
      onSubmit={event => {
        event.preventDefault();
        setTried(true);
        const first = (["lines", "description", "evidence"] as const).find(key => problems[key]);
        if (first) {
          const box = document.getElementById(`${formId}-${first}`);
          (box?.matches("fieldset") ? box.querySelector("input") : box)?.focus();
          return;
        }
        file.mutate({
          reference,
          lineIds: chosen,
          amount: amount.trim() || ceiling,
          description,
          evidenceUrl: evidenceUrl.trim() || null,
        });
      }}
    >
      <h5 className="text-sm font-extrabold text-[#0a285a]">{t("claims.reportHeading")}</h5>
      <p className="mt-1 text-[12px] leading-5 ink-muted">{t("claims.reportNote")}</p>

      <fieldset id={`${formId}-lines`} className="mt-3" aria-describedby={shown("lines") ? `${formId}-lines-problem` : undefined}>
        <legend className="text-[12px] font-extrabold ink-muted">{t("claims.whichItems")}</legend>
        <ul className="mt-1 space-y-1">
          {parcel.lines.map(line => (
            <li key={line.lineId}>
              <label className="flex items-center gap-2 text-sm text-[#0a285a]">
                <input
                  type="checkbox"
                  checked={chosen.includes(line.lineId)}
                  onChange={event => setChosen(event.target.checked ? [...chosen, line.lineId] : chosen.filter(id => id !== line.lineId))}
                  className="size-4 accent-[#0a285a]"
                />
                <span dir="auto" className="min-w-0 flex-1 truncate">{line.productTitle}</span>
                <bdi dir="ltr" className="text-[12px] ink-muted">{formatMoney(line.lineTotal, { currencyCode: currency, locale })}</bdi>
              </label>
            </li>
          ))}
        </ul>
        {shown("lines") ? <p id={`${formId}-lines-problem`} className="mt-1 text-[12px] font-semibold text-[#8c2f22]">{t("claims.noLines")}</p> : null}
      </fieldset>

      <label className="mt-3 block">
        <span className="block text-[12px] font-extrabold ink-muted">{t("claims.amountLabel")}</span>
        <input
          value={amount}
          onChange={event => setAmount(event.target.value)}
          inputMode="decimal"
          dir="ltr"
          placeholder={ceiling}
          aria-describedby={`ceiling-${parcel.key}`}
          className="glass-field mt-1 w-40 rounded-full px-4 py-2 text-sm"
        />
        <span id={`ceiling-${parcel.key}`} className="mt-1 block text-[12px] ink-muted">
          {t("claims.amountHint", { amount: formatMoney(ceiling, { currencyCode: currency, locale }) })}
        </span>
      </label>

      <label className="mt-3 block">
        <span className="block text-[12px] font-extrabold ink-muted">{t("claims.descriptionLabel")}</span>
        <textarea
          id={`${formId}-description`}
          value={description}
          onChange={event => setDescription(event.target.value)}
          maxLength={MAX_CLAIM_DESCRIPTION}
          rows={3}
          dir="auto"
          aria-invalid={shown("description") ? true : undefined}
          aria-describedby={shown("description") ? `${formId}-description-problem` : undefined}
          className="glass-field mt-1 w-full rounded-2xl px-4 py-2.5 text-sm"
        />
      </label>
      {shown("description") ? <p id={`${formId}-description-problem`} className="mt-1 text-[12px] font-semibold text-[#8c2f22]">{t("claims.needsDescription")}</p> : null}

      <label className="mt-3 block">
        <span className="block text-[12px] font-extrabold ink-muted">{t("claims.evidenceLabel")}</span>
        <input
          id={`${formId}-evidence`}
          value={evidenceUrl}
          maxLength={2000}
          onChange={event => setEvidenceUrl(event.target.value)}
          type="url"
          dir="ltr"
          placeholder="https://"
          aria-invalid={shown("evidence") ? true : undefined}
          aria-describedby={shown("evidence") ? `${formId}-evidence-problem` : undefined}
          className="glass-field mt-1 w-full rounded-full px-4 py-2 text-sm"
        />
      </label>
      {shown("evidence") ? <p id={`${formId}-evidence-problem`} className="mt-1 text-[12px] font-semibold text-[#8c2f22]">{t("claims.badEvidence")}</p> : null}

      <div className="mt-4 flex flex-wrap gap-2">
        <button
          type="submit"
          disabled={file.isPending}
          className="glass-navy type-control pressable rounded-full px-4 py-2 disabled:opacity-60"
        >
          {t("claims.submit")}
        </button>
        <button type="button" onClick={onDone} className="glass type-control pressable rounded-full px-4 py-2">
          {t("claims.cancel")}
        </button>
      </div>
    </form>
  );
}
