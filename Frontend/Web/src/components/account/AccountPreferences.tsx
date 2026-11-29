/**
 * What NetLet tells a shopper, and what the shop keeps on this device — two
 * compact cards of rows, on the owner's word ("remove the delivery area from
 * the page, and enhance the UI of the options that are there; make them
 * compact"). The delivery area left: where an order goes is the cart's and
 * the header's address book.
 *
 * **What NetLet tells a shopper is five groups, as a shop's settings are, on
 * the owner's word** (`Shared/commerce/noticeCategories.ts`): orders and
 * delivery, deals, personalised offers, recommendations, and account and
 * security. Each switch is one of the four the account already keeps; what
 * no switch silences — an order's confirmation, a refund, a changed password
 * — is said once, in the line under the heading, and account and security
 * reads "Always on".
 *
 * **The language and the currency are on My Profile itself**, with the
 * country, in `QuickSettings`.
 */
import type { ReactNode } from "react";
import { useTranslation } from "@/hooks/useTranslation";
import { trpc } from "@/lib/trpc";
import { QueryGate } from "@/components/ui/QueryGate";
import { defaultNotificationPreferences, type NotificationKind } from "@shared/customer";
import { NOTICE_CATEGORIES, type NoticeCategory } from "@shared/commerce/noticeCategories";
import { StorageRow } from "@/components/account/StorageRow";
import { HapticsRow } from "@/components/account/HapticsRow";
import { canBuzz } from "@/lib/haptics";
import { PANEL, RowIcon } from "@/components/account/profileParts";
import { Package, Percent, ShieldCheck, Sparkles, Store } from "lucide-react";
import { toast } from "sonner";

/** Each group's picture, so a row is found by its shape before its words. */
const CATEGORY_ICONS: Record<NoticeCategory["id"], typeof Package> = {
  orders: Package,
  deals: Percent,
  personal: Sparkles,
  recommendations: Store,
  account: ShieldCheck,
};

export function AccountPreferences() {
  const { t } = useTranslation();

  const notifications = trpc.customer.notifications.list.useQuery();
  const setNotification = trpc.customer.notifications.set.useMutation({
    onSuccess: () => notifications.refetch(),
    onError: () => toast.error(t("account.preferenceFailed")),
  });
  const stored = new Map((notifications.data ?? []).map(item => [item.kind as NotificationKind, item.enabled]));
  const buzzes = canBuzz();

  return (
    <div className="space-y-5">
      <PreferenceGroup id="prefs-notices" title={t("notify.title")} note={t("notify.intro")}>
        {/* The shopper's own switches or nothing: drawn before they were read,
            or after the read failed, they showed the defaults, so a switch the
            shopper had turned off read as on. */}
        <QueryGate queries={[notifications]} audience="shopper">{() => (
          <ul className="divide-y divide-[#e6ebf2]" aria-label={t("notify.title")}>
            {NOTICE_CATEGORIES.map(category => {
              const enabled = category.preference ? stored.get(category.preference) ?? defaultNotificationPreferences[category.preference] : true;
              const Icon = CATEGORY_ICONS[category.id];
              const id = `notify-${category.id}`;
              const words = (
                <>
                  <RowIcon><Icon className="size-4" strokeWidth={2} /></RowIcon>
                  <span className="min-w-0 flex-1">
                    <span id={`${id}-title`} className="block text-[14px] font-semibold leading-5 text-[#0a285a]">{t(category.title)}</span>
                    <span id={`${id}-body`} className="block text-[12px] leading-[18px] ink-muted">{t(category.body)}</span>
                    {/* Under the words, so a narrow phone gives the line the whole width. */}
                    {category.preference ? null : (
                      <span className="mt-1.5 inline-flex rounded-full bg-[#e9f4ee] px-2.5 py-0.5 text-[12px] font-bold text-[#1f5e3a]">{t("notify.alwaysOn")}</span>
                    )}
                  </span>
                </>
              );
              return (
                <li key={category.id}>
                  {category.preference ? (
                    <label className="flex cursor-pointer items-start gap-3 px-4 py-3">
                      {words}
                      <input
                        id={id}
                        type="checkbox"
                        role="switch"
                        checked={enabled}
                        aria-labelledby={`${id}-title`}
                        aria-describedby={`${id}-body`}
                        disabled={setNotification.isPending}
                        onChange={event => setNotification.mutate({ kind: category.preference!, enabled: event.target.checked })}
                        className="switch mt-0.5"
                      />
                    </label>
                  ) : (
                    <div className="flex items-start gap-3 px-4 py-3">{words}</div>
                  )}
                </li>
              );
            })}
          </ul>
        )}</QueryGate>
      </PreferenceGroup>

      <PreferenceGroup id="prefs-device" title={t("prefs.thisDevice")}>
        <div className="divide-y divide-[#e6ebf2]">
          {buzzes ? <HapticsRow /> : null}
          <StorageRow />
        </div>
      </PreferenceGroup>
    </div>
  );
}

/** A group of rows: its heading over one card, the account's own. */
function PreferenceGroup({ id, title, note, children }: { id: string; title: string; note?: string; children: ReactNode }) {
  return (
    <section aria-labelledby={id}>
      <h3 id={id} className="px-1 text-[15px] font-bold text-[#0a285a]">{title}</h3>
      {note ? <p className="mt-0.5 px-1 text-[12px] leading-[18px] ink-muted">{note}</p> : null}
      <div className={`${PANEL} mt-2 overflow-hidden`}>{children}</div>
    </section>
  );
}
