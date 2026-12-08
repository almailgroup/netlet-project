/**
 * The day, the hour and the repeat of an auto purchase (migration 0095): one
 * set of boxes for setting one up on the product page and for giving a plan
 * a new time on the account page, so the two cannot ask different things.
 *
 * Every hour is Kuwait's, and drawn as Kuwait's clock reads it, whatever the
 * device's own zone (`slotAt`, `SHOP_TIME_ZONE`). The server's rule is asked
 * on the press (`scheduleProblem`) and said under the boxes, with the first
 * box focused — never left to the browser's own bubble.
 */
import { useId } from "react";
import { Select } from "@/components/ui/Select";
import { SHOP_TIME_ZONE } from "@/hooks/useDateFormat";
import { useTranslation } from "@/hooks/useTranslation";
import { AUTO_REPEATS, MAX_AUTO_AHEAD_DAYS, slotAt, slotOf, type AutoPlanProblem, type AutoRepeat } from "@shared/commerce/autoPurchase";
import type { MessageKey } from "@shared/i18n/dictionary";

export type Schedule = { repeat: AutoRepeat; day: string; hour: number };

export const REPEAT_WORDS: Record<AutoRepeat, MessageKey> = {
  once: "auto.repeat.once",
  daily: "auto.repeat.daily",
  weekly: "auto.repeat.weekly",
  biweekly: "auto.repeat.biweekly",
  monthly: "auto.repeat.monthly",
};

const field = "glass-field mt-1 h-10 w-full rounded-full px-4 text-sm";
const HOURS = Array.from({ length: 24 }, (_, hour) => hour);

/** "10:00" for an hour of a Kuwaiti day, as Kuwait's clock reads it. */
export function useHourLabel() {
  const { isArabic } = useTranslation();
  return (day: string, hour: number) =>
    slotAt(day, hour).toLocaleTimeString(isArabic ? "ar-KW-u-nu-latn" : "en-GB", { hour: "2-digit", minute: "2-digit", timeZone: SHOP_TIME_ZONE });
}

/** "Thu 17 Dec, 10:00": when a plan runs, on Kuwait's calendar and clock. */
export function useSlotLabel() {
  const { isArabic } = useTranslation();
  return (when: Date | string) =>
    new Date(when).toLocaleString(isArabic ? "ar-KW-u-nu-latn" : "en-GB", {
      weekday: "short", day: "numeric", month: "short", hour: "2-digit", minute: "2-digit", timeZone: SHOP_TIME_ZONE,
    });
}

type Named = { title: string; titleAr?: string | null };

/** A product in a plan by its title in the page's language, the English where there is no Arabic. */
export function itemTitle(item: Named, isArabic: boolean): string {
  return (isArabic && item.titleAr?.trim()) || item.title;
}

/**
 * What a run left out, named as the plan's item is now, in the page's
 * language — a run keeps only the English title it had then, for an item
 * since taken out of the plan.
 */
export function leftOutTitle(plan: { items: readonly (Named & { id: number })[] }, entry: { item: number; title: string }, isArabic: boolean): string {
  const item = plan.items.find(row => row.id === entry.item);
  return item ? itemTitle(item, isArabic) : entry.title;
}

/** What a plan is called: its name, else its product, else its first and "and more". */
export function planTitle(plan: { name: string | null; items: readonly Named[] }, t: (key: MessageKey, values?: Record<string, string>) => string, isArabic: boolean): string {
  if (plan.name) return plan.name;
  if (!plan.items.length) return t("auto.title");
  const first = itemTitle(plan.items[0], isArabic);
  return plan.items.length === 1 ? first : t("auto.untitled", { product: first });
}

/** Today in Kuwait, and the last day a plan may start on. */
export function dayBounds(now = new Date()) {
  const today = slotOf(now).day;
  const last = slotOf(new Date(now.getTime() + MAX_AUTO_AHEAD_DAYS * 86_400_000)).day;
  return { today, last };
}

export function ScheduleFields({ value, onChange, problem, dayId }: {
  value: Schedule;
  onChange: (next: Schedule) => void;
  problem: AutoPlanProblem | null;
  /** The day box's id, so the caller can focus it when the rule refuses. */
  dayId: string;
}) {
  const { t } = useTranslation();
  const hourLabel = useHourLabel();
  const problemId = useId();
  const { today, last } = dayBounds();
  const described = problem ? problemId : undefined;
  return (
    <>
      <label className="block">
        <span className="block text-[12px] font-extrabold ink-muted">{t("auto.day")}</span>
        <input
          id={dayId}
          type="date"
          value={value.day}
          min={today}
          max={last}
          onChange={event => onChange({ ...value, day: event.target.value })}
          aria-invalid={problem ? true : undefined}
          aria-describedby={described}
          className={field}
        />
      </label>
      <label className="block">
        <span className="block text-[12px] font-extrabold ink-muted">{t("auto.time")}</span>
        <Select aria-label={t("auto.time")} value={value.hour} onChange={event => onChange({ ...value, hour: Number(event.target.value) })} className={field}>
          {HOURS.map(hour => <option key={hour} value={hour}>{hourLabel(value.day || today, hour)}</option>)}
        </Select>
      </label>
      <label className="block sm:col-span-2">
        <span className="block text-[12px] font-extrabold ink-muted">{t("auto.repeat")}</span>
        <Select aria-label={t("auto.repeat")} value={value.repeat} onChange={event => onChange({ ...value, repeat: event.target.value as AutoRepeat })} className={field}>
          {AUTO_REPEATS.map(repeat => <option key={repeat} value={repeat}>{t(REPEAT_WORDS[repeat])}</option>)}
        </Select>
      </label>
      {problem ? <p id={problemId} className="text-[12px] font-semibold text-[#8c2f22] sm:col-span-2">{t(problem)}</p> : null}
    </>
  );
}
