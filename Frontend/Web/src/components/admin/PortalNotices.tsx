/**
 * The portal's notifications: a bell in the bar and what it opens.
 *
 * NetLet writes its people and a store's people notices — a new order, a
 * return, a listing the checks flagged, an order fraud watch stopped at, a
 * device asking for an administrator's rights — and the only inbox that drew
 * them was the shop's account page. An administrator cannot sign in on the
 * shop from a browser at all, and a store's people work here, so for both the
 * inbox was a page they were not on: the notices were written and went
 * unread. This is the same list (`notifications.list`, the reader's own and
 * nobody else's), where the work is.
 *
 * **The bell counts what has not been seen** (`notifications.unread`, asked
 * each minute while the tab is in front), navy on the brand's orange. Opened,
 * the panel marks what it shows read — they have been seen — and keeps "New"
 * on them for that opening, the shop inbox's rule, so somebody can still tell
 * which arrived since they last looked.
 *
 * **It is a disclosure, not a modal**: the page behind stays usable, Escape
 * and a press elsewhere put it away, and focus goes into it on opening and
 * back to the bell on Escape. On a phone it is the width of the screen under
 * the bar; from `sm` a card under the bell.
 *
 * A notice about a page of the portal opens it here; one about the shop (an
 * order of the reader's own) opens the shop's address, never a portal page of
 * the same name.
 */
import { useEffect, useId, useRef, useState, type RefObject } from "react";
import { Link, useLocation } from "wouter";
import { toast } from "sonner";
import {
  Ban, Bell, Boxes, CheckCircle2, ClipboardCheck, KeyRound, Landmark, LifeBuoy, MonitorSmartphone, Package, Receipt,
  Rocket, RotateCcw, ScanEye, ShieldAlert, ShoppingCart, Tag, TriangleAlert, Truck, Wallet, X, XCircle, type LucideIcon,
} from "lucide-react";
import { QueryGate } from "@/components/ui/QueryGate";
import { useDateTimeFormat } from "@/hooks/useDateFormat";
import { useTranslation } from "@/hooks/useTranslation";
import { formatMoney } from "@/lib/format";
import { shopHref } from "@/lib/portalHost";
import { sendOnce } from "@/lib/pressGate";
import { trpc } from "@/lib/trpc";
import { badgeText } from "@/components/admin/menuBadges";
import { isPortalPath } from "@shared/portal";
import { noticeValues, type NoticeKind } from "@shared/commerce/notices";
import { isMessageKey } from "@shared/i18n/dictionary";

const ICONS: Partial<Record<NoticeKind, LucideIcon>> = {
  seller_new_order: Receipt,
  seller_return: RotateCcw,
  seller_warning: TriangleAlert,
  seller_suspended: Ban,
  seller_cart_add: ShoppingCart,
  seller_bundle_asked: Boxes,
  seller_bundle_agreed: Boxes,
  seller_bundle_declined: Boxes,
  seller_sponsor_payment: Rocket,
  seller_sponsor_declined: Rocket,
  seller_sponsor_not_received: Rocket,
  seller_sponsor_live: Rocket,
  seller_sponsor_stopped: Rocket,
  seller_payout_account_changed: Landmark,
  staff_listing_flagged: ClipboardCheck,
  staff_fraud_order: ScanEye,
  staff_fraud_review: ScanEye,
  staff_fraud_referral: ScanEye,
  staff_device_request: MonitorSmartphone,
  staff_sign_in_spike: ShieldAlert,
  staff_sponsor_request: Rocket,
  staff_sponsor_sent: Rocket,
  staff_payment_problem: Wallet,
  account_password_changed: KeyRound,
  account_email_changed: KeyRound,
  order_placed: Package,
  order_on_the_way: Truck,
  order_delivered: CheckCircle2,
  line_cancelled: XCircle,
  return_approved: RotateCcw,
  return_declined: RotateCcw,
  exchange_sent: Truck,
  refund_done: Wallet,
  payment_refund_sent: Wallet,
  offer_answered: Tag,
  support_answered: LifeBuoy,
};

/** The kinds that say something is wrong, drawn on the pale orange plate. */
const ALERTS = new Set<string>([
  "seller_warning", "seller_suspended", "seller_payout_account_changed", "staff_listing_flagged", "staff_fraud_order",
  "staff_fraud_review", "staff_fraud_referral", "staff_device_request", "staff_sign_in_spike",
]);

/** How often the bell asks what is unread, while the tab is in front. */
const UNREAD_EVERY_MS = 60_000;

export function PortalNotices() {
  const { t } = useTranslation();
  const [open, setOpen] = useState(false);
  const [location] = useLocation();
  const id = useId();
  const wrapper = useRef<HTMLDivElement>(null);
  const bell = useRef<HTMLButtonElement>(null);
  const unread = trpc.notifications.unread.useQuery(undefined, { staleTime: UNREAD_EVERY_MS / 2, refetchInterval: UNREAD_EVERY_MS });
  const count = unread.data ?? 0;

  /* The frame outlives the page: a notice followed puts the panel away. */
  useEffect(() => setOpen(false), [location]);

  useEffect(() => {
    if (!open) return;
    const onKey = (event: KeyboardEvent) => {
      if (event.key !== "Escape") return;
      setOpen(false);
      bell.current?.focus();
    };
    const onPress = (event: PointerEvent) => {
      if (!wrapper.current?.contains(event.target as Node)) setOpen(false);
    };
    document.addEventListener("keydown", onKey);
    document.addEventListener("pointerdown", onPress);
    return () => {
      document.removeEventListener("keydown", onKey);
      document.removeEventListener("pointerdown", onPress);
    };
  }, [open]);

  const name = count > 0 ? `${t("notices.title")}, ${t("notices.unread", { count })}` : t("notices.title");
  return (
    <div
      ref={wrapper}
      className="sm:relative"
      /* Tabbing out of the panel puts it away; a control that left the page
         under the finger (its focus falling nowhere) does not. */
      onBlur={event => {
        const next = event.relatedTarget as Node | null;
        if (next && !event.currentTarget.contains(next)) setOpen(false);
      }}
    >
      <button
        ref={bell}
        type="button"
        onClick={() => setOpen(shown => !shown)}
        aria-expanded={open}
        aria-controls={open ? id : undefined}
        aria-label={name}
        title={t("notices.title")}
        data-testid="portal-bell"
        className={`relative grid size-10 shrink-0 place-items-center rounded-xl ${open ? "bg-[#0a285a] text-white" : "text-[#536b8c] hover:bg-[#0a285a]/[.06] hover:text-[#0a285a]"}`}
      >
        <Bell className="size-[18px]" aria-hidden />
        {count > 0 ? (
          <span aria-hidden className="absolute -end-0.5 -top-0.5 grid h-[18px] min-w-[18px] place-items-center rounded-full bg-[#f2683a] px-1 text-[10px] font-bold tabular-nums leading-none text-[#0a1f45] ring-2 ring-white">
            <bdi dir="ltr">{badgeText(count)}</bdi>
          </span>
        ) : null}
      </button>
      {open ? <NoticesPanel id={id} unread={count} bell={bell} onClose={() => setOpen(false)} /> : null}
    </div>
  );
}

function NoticesPanel({ id, unread, bell, onClose }: { id: string; unread: number; bell: RefObject<HTMLButtonElement | null>; onClose: () => void }) {
  const { t, tError } = useTranslation();
  const utils = trpc.useUtils();
  const heading = useRef<HTMLHeadingElement>(null);
  const [pages, setPages] = useState(1);
  /* What this opening saw as new, kept after the server has been told. */
  const fresh = useRef(new Set<number>());

  useEffect(() => {
    heading.current?.focus();
    /* The next opening reads the list afresh, so "New" is this opening's alone. */
    return () => void utils.notifications.list.reset();
  }, [utils]);

  const markAll = trpc.notifications.markRead.useMutation({
    onSuccess: () => {
      void utils.notifications.unread.invalidate();
      void utils.notifications.list.invalidate();
      /* The button pressed has gone with the count: the keyboard stays in the panel. */
      heading.current?.focus();
    },
    onError: error => toast.error(tError(error.message)),
  });

  return (
    <div
      id={id}
      role="dialog"
      aria-label={t("notices.title")}
      data-testid="portal-notices"
      className="overlay-menu fixed inset-x-2 top-[4.5rem] z-40 flex max-h-[min(34rem,calc(100dvh-5.5rem))] flex-col overflow-hidden rounded-2xl border border-[#e3e8f0] bg-white shadow-[0_18px_50px_rgba(10,40,90,0.18)] sm:absolute sm:inset-x-auto sm:end-0 sm:top-full sm:mt-2 sm:w-[25rem]"
    >
      <div className="flex min-h-14 shrink-0 items-center gap-1 border-b border-[#e3e8f0] ps-4 pe-2">
        <h2 ref={heading} tabIndex={-1} className="min-w-0 flex-1 text-[15px] font-bold text-[#0a285a] outline-none">{t("notices.title")}</h2>
        {unread > 0 ? (
          <button
            type="button"
            disabled={markAll.isPending}
            onClick={() => sendOnce(markAll, { all: true })}
            className="min-h-10 shrink-0 rounded-lg px-2.5 text-[13px] font-semibold text-[#0a285a] hover:bg-[#0a285a]/[.06] disabled:opacity-60"
          >
            {t("notices.markAll")}
          </button>
        ) : null}
        <button
          type="button"
          onClick={() => {
            onClose();
            bell.current?.focus();
          }}
          aria-label={t("common.close")}
          className="grid size-10 shrink-0 place-items-center rounded-lg text-[#536b8c] hover:bg-[#0a285a]/[.06] hover:text-[#0a285a]"
        >
          <X className="size-[18px]" aria-hidden />
        </button>
      </div>
      {/* Reachable by the keyboard when no notice in it is a link. */}
      <div role="group" aria-label={t("notices.title")} tabIndex={0} className="min-h-0 flex-1 overflow-y-auto overscroll-contain outline-none focus-visible:ring-2 focus-visible:ring-inset focus-visible:ring-[#0a285a]">
        {Array.from({ length: pages }, (_, index) => (
          <NoticePage
            key={index}
            onFollow={onClose}
            page={index + 1}
            last={index + 1 === pages}
            fresh={fresh.current}
            onMore={() => setPages(index + 2)}
          />
        ))}
      </div>
    </div>
  );
}

function NoticePage({ page, last, fresh, onMore, onFollow }: { page: number; last: boolean; fresh: Set<number>; onMore: () => void; onFollow: () => void }) {
  const { t, isArabic, locale } = useTranslation();
  const formatWhen = useDateTimeFormat();
  const utils = trpc.useUtils();
  const list = trpc.notifications.list.useQuery({ page });
  const markRead = trpc.notifications.markRead.useMutation({
    onSuccess: () => void utils.notifications.unread.invalidate(),
  });
  const entries = list.data?.entries ?? [];
  useEffect(() => {
    const unseen = entries.filter(entry => !entry.read && !fresh.has(entry.id)).map(entry => entry.id);
    if (!unseen.length) return;
    for (const entry of unseen) fresh.add(entry);
    markRead.mutate({ ids: unseen });
    /* Each page once, as it arrives; the mutation is not a reason to run again. */
  }, [entries]);

  const money = (amount: string) => formatMoney(amount, { locale });

  if (list.isLoading) {
    return (
      <div role="status" aria-label={t("admin.loading")} className="divide-y divide-[#eef1f6]">
        {[0, 1, 2].map(row => (
          <div key={row} className="flex items-start gap-3 px-4 py-3.5">
            <span className="portal-shimmer size-9 shrink-0 rounded-xl" />
            <span className="flex-1 space-y-2 pt-0.5">
              <span className="portal-shimmer block h-3.5 w-11/12 rounded" />
              <span className="portal-shimmer block h-3 w-1/3 rounded" />
            </span>
          </div>
        ))}
      </div>
    );
  }

  return (
    <QueryGate queries={[list]}>
      {() => {
        const data = list.data!;
        if (data.total === 0) {
          return (
            <div className="px-6 py-10 text-center">
              <span className="mx-auto grid size-12 place-items-center rounded-2xl bg-[#eef1f6] text-[#0a285a]">
                <Bell className="size-6" aria-hidden />
              </span>
              <p className="mx-auto mt-4 max-w-[19rem] text-[14px] leading-6 text-[#536b8c]">{t("shell.noticesEmpty")}</p>
            </div>
          );
        }
        const more = last && data.total > data.page * data.pageSize;
        return (
          <>
            <ul className="divide-y divide-[#eef1f6] border-b border-[#eef1f6] last:border-b-0">
              {data.entries.map(entry => {
                const Icon = ICONS[entry.kind as NoticeKind] ?? Bell;
                const sentence = isMessageKey(entry.messageKey)
                  ? t(entry.messageKey, noticeValues(entry.params, isArabic, money))
                  : "";
                const isNew = !entry.read || fresh.has(entry.id);
                const alert = ALERTS.has(entry.kind);
                const body = (
                  <span className="flex items-start gap-3">
                    <span className={`mt-0.5 grid size-9 shrink-0 place-items-center rounded-xl ${alert ? "bg-[#fdeee8] text-[#a44a2b]" : "bg-[#eef1f6] text-[#0a285a]"}`}>
                      <Icon className="size-[18px]" aria-hidden />
                    </span>
                    <span className="min-w-0 flex-1">
                      {/* A store's or a product's name inside it may be in either language. */}
                      <span dir="auto" className={`align-parent block text-[14px] leading-[1.45] ${isNew ? "font-semibold text-[#0a285a]" : "text-[#404553]"}`}>{sentence}</span>
                      <span className="mt-1 block text-[12px] text-[#536b8c]">{formatWhen(entry.createdAt)}</span>
                    </span>
                    {isNew ? (
                      <span className="mt-0.5 shrink-0 rounded-full bg-[#0a285a] px-2 py-0.5 text-[11px] font-bold text-white">{t("notices.new")}</span>
                    ) : null}
                  </span>
                );
                const row = "block px-4 py-3.5 hover:bg-[#0a285a]/[.06]";
                return (
                  <li key={entry.id} data-testid="portal-notice">
                    {entry.link && isPortalPath(entry.link) ? (
                      /* A notice about the page already open changes no address, so
                         the press itself puts the panel away. */
                      <Link href={entry.link} className={row} onClick={onFollow}>{body}</Link>
                    ) : entry.link ? (
                      /* The reader's own order or account: the shop's address. */
                      <a href={shopHref(entry.link)} className={row}>{body}</a>
                    ) : (
                      <div className="px-4 py-3.5">{body}</div>
                    )}
                  </li>
                );
              })}
            </ul>
            {more ? (
              <div className="p-2">
                <button type="button" onClick={onMore} className="min-h-10 w-full rounded-lg text-[13px] font-semibold text-[#0a285a] hover:bg-[#0a285a]/[.06]">
                  {t("shell.noticesOlder")}
                </button>
              </div>
            ) : null}
          </>
        );
      }}
    </QueryGate>
  );
}
