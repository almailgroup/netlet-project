/**
 * The feature switchboard (2.3): every advanced feature, on or off for the
 * whole shop.
 *
 * Each row says what turning it off actually does, in the words a shopper or
 * a seller would notice — "price requests stop; prices already agreed are
 * still honoured" — because the useful question before pressing a switch is
 * what breaks, and "Price offers: on" does not answer it. Turning one off asks
 * first; turning one back on does not, since that only restores what the shop
 * had before.
 *
 * A switch is `role="switch"` with `aria-checked`, so a screen reader says
 * "on" or "off" rather than "button".
 */
import { AlertTriangle, Info } from "lucide-react";
import { usePortalTitle } from "@/hooks/usePortalTitle";
import { useState } from "react";
import { toast } from "sonner";
import { AdminShell } from "@/components/admin/AdminShell";
import { QueryGate } from "@/components/ui/QueryGate";
import { ConfirmDialog } from "@/components/ui/ConfirmDialog";
import { buttonClass, Card, Field, fieldClass, PageHeader, SkeletonCards } from "@/components/admin/ui";
import { useDateFormat } from "@/hooks/useDateFormat";
import { useTranslation } from "@/hooks/useTranslation";
import { trpc } from "@/lib/trpc";
import type { FeatureKey } from "@shared/features";
import { normaliseSetting, SETTINGS, type SettingKey } from "@shared/settings";
import type { MessageKey } from "@shared/i18n/dictionary";
import { rateLabel } from "@shared/commerce/tax";

const NAME: Record<FeatureKey, MessageKey> = {
  ai: "features.ai",
  assistant: "features.assistant",
  recommendations: "features.recommendations",
  boughtTogether: "features.boughtTogether",
  priceOffers: "features.priceOffers",
  returns: "features.returns",
  deliveryRatings: "features.deliveryRatings",
  damageClaims: "features.damageClaims",
  wishlists: "features.wishlists",
  giftCards: "features.giftCards",
  affiliates: "features.affiliates",
  ads: "features.ads",
  subscriptions: "features.subscriptions",
  autoPurchase: "features.autoPurchase",
  fulfilment: "features.fulfilment",
  membership: "features.membership",
  voiceSearch: "features.voiceSearch",
  photoSearch: "features.photoSearch",
  appBanner: "features.appBanner",
  articles: "features.articles",
  tryOn: "features.tryOn",
  cashOnDelivery: "features.cashOnDelivery",
  testPayments: "features.testPayments",
  tax: "features.tax",
  taxAllProducts: "features.taxAllProducts",
};

const WHEN_OFF: Record<FeatureKey, MessageKey> = {
  ai: "features.aiOff",
  assistant: "features.assistantOff",
  recommendations: "features.recommendationsOff",
  boughtTogether: "features.boughtTogetherOff",
  priceOffers: "features.priceOffersOff",
  returns: "features.returnsOff",
  deliveryRatings: "features.deliveryRatingsOff",
  damageClaims: "features.damageClaimsOff",
  wishlists: "features.wishlistsOff",
  giftCards: "features.giftCardsOff",
  affiliates: "features.affiliatesOff",
  ads: "features.adsOff",
  subscriptions: "features.subscriptionsOff",
  autoPurchase: "features.autoPurchaseOff",
  fulfilment: "features.fulfilmentOff",
  membership: "features.membershipOff",
  voiceSearch: "features.voiceSearchOff",
  photoSearch: "features.photoSearchOff",
  appBanner: "features.appBannerOff",
  articles: "features.articlesOff",
  tryOn: "features.tryOnOff",
  cashOnDelivery: "features.cashOnDeliveryOff",
  testPayments: "features.testPaymentsOff",
  tax: "features.taxOff",
  taxAllProducts: "features.taxAllProductsOff",
};

/* Twenty switches in one column read as a wall; grouped by what a shopper or
   a seller would notice them as. `Record` so a feature added to the list and
   not to a group is a compile error rather than a switch nobody can find. */
type Group = "search" | "shopping" | "tax" | "afterSale" | "selling" | "content";
const GROUP_OF: Record<FeatureKey, Group> = {
  ai: "search",
  assistant: "search",
  recommendations: "search",
  boughtTogether: "search",
  voiceSearch: "search",
  photoSearch: "search",
  priceOffers: "shopping",
  wishlists: "shopping",
  giftCards: "shopping",
  subscriptions: "shopping",
  autoPurchase: "shopping",
  membership: "shopping",
  returns: "afterSale",
  deliveryRatings: "afterSale",
  damageClaims: "afterSale",
  ads: "selling",
  affiliates: "selling",
  fulfilment: "selling",
  appBanner: "content",
  articles: "content",
  tryOn: "shopping",
  cashOnDelivery: "shopping",
  testPayments: "shopping",
  tax: "tax",
  taxAllProducts: "tax",
};
const GROUPS: { key: Group; title: MessageKey }[] = [
  { key: "search", title: "features.groupSearch" },
  { key: "shopping", title: "features.groupShopping" },
  { key: "tax", title: "features.groupTax" },
  { key: "afterSale", title: "features.groupAfterSale" },
  { key: "selling", title: "features.groupSelling" },
  { key: "content", title: "features.groupContent" },
];

export default function AdminFeatures() {
  usePortalTitle("admin.features");
  return <AdminShell need="platform.configure">{() => <Features />}</AdminShell>;
}

function Features() {
  const { t, tError } = useTranslation();
  const formatDate = useDateFormat();
  const utils = trpc.useUtils();
  const list = trpc.features.list.useQuery();
  const [confirming, setConfirming] = useState<FeatureKey | null>(null);
  /* Turning tax on changes what every order costs, so it asks first, saying the rate. */
  const [confirmingTax, setConfirmingTax] = useState(false);
  const taxRate = trpc.features.settings.useQuery(undefined, { enabled: confirmingTax });

  const set = trpc.features.set.useMutation({
    onSuccess: (_reply, input) => {
      setConfirming(null);
      setConfirmingTax(false);
      toast.success(t(input.enabled ? "features.turnedOn" : "features.turnedOff", { name: t(NAME[input.key]) }));
      void utils.features.list.invalidate();
      void utils.features.states.invalidate();
    },
    onError: error => toast.error(tError(error.message)),
  });
  const rows = list.data ?? [];
  const on = rows.filter(row => row.enabled).length;

  return (
    <>
      <PageHeader
        title={t("admin.features")}
        description={t("features.note")}
        /* The summary's line is kept while the switches are read, or the
           description under it dropped 26px when they arrived. */
        meta={list.data
          ? <span className="font-semibold text-[#3d5376]">{t("features.summary", { on: String(on), total: String(rows.length) })}</span>
          : list.isLoading ? <span aria-hidden className="invisible">&nbsp;</span> : null}
      />

      {list.isLoading ? (
        /* As tall as the switches roughly are, past the screen's foot: three
           outlines pushed the settings under them off the screen when the
           list arrived. */
        <SkeletonCards count={8} label={t("admin.loading")} />
      ) : (
        <QueryGate queries={[list]}>
          {() => (
            <div className="space-y-5">
              {GROUPS.map(group => {
                const members = rows.filter(row => GROUP_OF[row.key as FeatureKey] === group.key);
                if (members.length === 0) return null;
                return (
                  <Card key={group.key} title={t(group.title)}>
                    <ul className="-my-3 divide-y divide-[#eef1f5]">
                      {members.map(row => {
                        const key = row.key as FeatureKey;
                        const labelId = `feature-${key}`;
                        return (
                          <li key={key} className="flex items-start justify-between gap-4 py-3.5">
                            <div className="min-w-0 flex-1">
                              <p id={labelId} className="text-[14px] font-bold text-[#0a285a]">{t(NAME[key])}</p>
                              <p className="mt-0.5 text-[13px] leading-5 text-[#536b8c]">{t(WHEN_OFF[key])}</p>
                              {/* On, and still drawing nothing: say what it waits for. */}
                              {row.enabled && row.why ? (
                                <p className={`mt-1.5 flex items-start gap-1.5 text-[12px] leading-5 ${row.why.kind === "blocked" ? "font-semibold text-[#7a4a10]" : "ink-muted"}`}>
                                  {row.why.kind === "blocked" ? <AlertTriangle className="mt-0.5 size-3.5 shrink-0" aria-hidden /> : <Info className="mt-0.5 size-3.5 shrink-0" aria-hidden />}
                                  {t(row.why.reason)}
                                </p>
                              ) : null}
                              {row.updatedAt ? (
                                <p className="mt-1 text-[12px] ink-muted">
                                  {t("features.changedBy", { date: formatDate(row.updatedAt) })}{" "}
                                  {row.updatedByEmail ? <bdi dir="ltr">{row.updatedByEmail}</bdi> : t("features.someone")}
                                </p>
                              ) : null}
                            </div>
                            <button
                              type="button"
                              role="switch"
                              aria-checked={row.enabled}
                              aria-labelledby={labelId}
                              disabled={set.isPending}
                              onClick={() => (row.enabled ? setConfirming(key) : key === "tax" ? setConfirmingTax(true) : set.mutate({ key, enabled: true }))}
                              className="inline-flex shrink-0 items-center gap-2.5 rounded-full py-1 text-[13px] font-semibold text-[#0a285a] focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-[#0a285a] disabled:cursor-not-allowed disabled:opacity-60"
                            >
                              <span className={row.enabled ? "" : "text-[#536b8c]"}>{t(row.enabled ? "features.stateOn" : "features.stateOff")}</span>
                              <span aria-hidden className={`relative h-6 w-11 rounded-full transition-colors ${row.enabled ? "bg-[#0a285a]" : "bg-[#c3ccda]"}`}>
                                <span className={`absolute top-0.5 size-5 rounded-full bg-white shadow-sm transition-[inset-inline-start] ${row.enabled ? "start-[22px]" : "start-0.5"}`} />
                              </span>
                            </button>
                          </li>
                        );
                      })}
                    </ul>
                  </Card>
                );
              })}
            </div>
          )}
        </QueryGate>
      )}

      <SettingsCard title="tax.settingsTitle" intro="tax.settingsIntro" keys={["tax.ratePercent"]} />
      <SettingsCard title="returns.settingsTitle" intro="returns.settingsIntro" keys={["returns.windowDays"]} />
      <SettingsCard title="settings.title" intro="settings.intro" keys={["referral.productPercent", "referral.invitePercent"]} />

      <ConfirmDialog
        open={confirming !== null}
        title={confirming ? t("features.confirmTitle", { name: t(NAME[confirming]) }) : ""}
        body={confirming ? t(WHEN_OFF[confirming]) : ""}
        confirmLabel={t("features.turnOff")}
        tone="danger"
        pending={set.isPending}
        onClose={() => setConfirming(null)}
        onConfirm={() => confirming && set.mutate({ key: confirming, enabled: false })}
      />
      <ConfirmDialog
        open={confirmingTax}
        title={t("features.taxConfirmOnTitle")}
        body={t("features.taxConfirmOnBody", { rate: rateLabel(taxRate.data?.find(row => row.key === "tax.ratePercent")?.value ?? "5.00") })}
        confirmLabel={t("features.turnOn")}
        pending={set.isPending}
        onClose={() => setConfirmingTax(false)}
        onConfirm={() => set.mutate({ key: "tax", enabled: true })}
      />
    </>
  );
}

const SETTING_LABEL: Record<SettingKey, { label: MessageKey; hint: MessageKey }> = {
  "referral.productPercent": { label: "settings.productPercent", hint: "settings.productPercentHint" },
  "referral.invitePercent": { label: "settings.invitePercent", hint: "settings.invitePercentHint" },
  "returns.windowDays": { label: "returns.windowDaysLabel", hint: "returns.windowDaysHint" },
  "tax.ratePercent": { label: "tax.rateLabel", hint: "tax.rateHint" },
};

/**
 * The numbers beside the switches, each saved on its own, set without a
 * deploy and recorded on the trail: the referral programme's two rates
 * (3.1.15), and the return window (on the owner's word, "controlled by super
 * admin, like 14 days"). The box says what the server would refuse before
 * Save is pressed.
 */
function SettingsCard({ title, intro, keys }: { title: MessageKey; intro: MessageKey; keys: SettingKey[] }) {
  const { t, tError } = useTranslation();
  const formatDate = useDateFormat();
  const utils = trpc.useUtils();
  const settings = trpc.features.settings.useQuery();
  const [drafts, setDrafts] = useState<Partial<Record<SettingKey, string>>>({});
  const save = trpc.features.setSetting.useMutation({
    onSuccess: (_reply, input) => {
      toast.success(t(SETTINGS[input.key as SettingKey].unit === "days" ? "settings.savedDays" : "settings.saved"));
      setDrafts(current => ({ ...current, [input.key]: undefined }));
      void utils.features.settings.invalidate();
    },
    onError: error => toast.error(tError(error.message)),
  });

  return (
    <div className="mt-5">
      <Card title={t(title)} description={t(intro)}>
        {settings.isLoading ? (
          <SkeletonCards label={t("admin.loading")} />
        ) : (
          <QueryGate queries={[settings]}>
            {() => (
              <ul className="-my-3 divide-y divide-[#eef1f5]">
                {(settings.data ?? []).filter(row => keys.includes(row.key as SettingKey)).map(row => {
                  const key = row.key as SettingKey;
                  const days = SETTINGS[key].unit === "days";
                  const draft = drafts[key] ?? row.value;
                  const valid = normaliseSetting(key, draft) !== null;
                  const changed = valid && normaliseSetting(key, draft) !== row.value;
                  return (
                    <li key={key} className="py-3.5">
                      <form
                        className="flex flex-wrap items-end gap-3"
                        onSubmit={event => {
                          event.preventDefault();
                          if (changed) save.mutate({ key, value: draft });
                        }}
                      >
                        <Field
                          className="min-w-0 flex-1 basis-56"
                          label={t(SETTING_LABEL[key].label)}
                          hint={t(days ? "settings.rangeDays" : "settings.range", { min: row.min, max: row.max, default: row.defaultValue })}
                          error={valid ? undefined : t(days ? "settings.badDays" : "settings.badValue")}
                        >
                          <input
                            inputMode={days ? "numeric" : "decimal"}
                            dir="ltr"
                            value={draft}
                            onChange={event => setDrafts(current => ({ ...current, [key]: event.target.value }))}
                            className={`${fieldClass} max-w-40`}
                          />
                        </Field>
                        <button type="submit" disabled={!changed || save.isPending} className={buttonClass.primary}>
                          {save.isPending && save.variables?.key === key ? t("admin.saving") : t("admin.save")}
                        </button>
                      </form>
                      <p className="mt-2 text-[13px] leading-5 text-[#536b8c]">{t(SETTING_LABEL[key].hint)}</p>
                      {row.updatedAt ? (
                        <p className="mt-1 text-[12px] ink-muted">
                          {t("features.changedBy", { date: formatDate(row.updatedAt) })}{" "}
                          {row.updatedByEmail ? <bdi dir="ltr">{row.updatedByEmail}</bdi> : t("features.someone")}
                        </p>
                      ) : null}
                    </li>
                  );
                })}
              </ul>
            )}
          </QueryGate>
        )}
      </Card>
    </div>
  );
}
