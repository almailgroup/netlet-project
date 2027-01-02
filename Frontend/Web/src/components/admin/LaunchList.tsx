/**
 * What to do first, at the top of the overview until it is done: NetLet's own
 * list before the shop opens, a store's before it sells
 * (`Shared/inventory/launch.ts`).
 *
 * The step to do next is open, with its words and its button; the rest are one
 * line each, still links, so nothing has to be done in this order. A step
 * waiting on NetLet says so rather than asking twice. It can be put away on
 * this device, and brought back by the line it leaves.
 */
import { buttonClass, surfaceClass } from "@/components/admin/ui";
import { useTranslation } from "@/hooks/useTranslation";
import { readStored, writeStored } from "@/lib/browserStore";
import type { MessageKey } from "@shared/i18n/dictionary";
import { launchLeft, nextStep, type LaunchList as LaunchAnswer, type LaunchStep } from "@shared/inventory/launch";
import { Check, ChevronRight, Hourglass, ListChecks } from "lucide-react";
import { useState } from "react";
import { Link } from "wouter";

const HIDDEN_KEY = "portal:launchHidden";

export function LaunchList({ list }: { list: LaunchAnswer }) {
  const { t } = useTranslation();
  const [hidden, setHidden] = useState(() => readStored(HIDDEN_KEY) === "1");
  const { steps } = list;
  if (!launchLeft(steps)) return null;

  const put = (away: boolean) => {
    setHidden(away);
    writeStored(HIDDEN_KEY, away ? "1" : "0");
  };
  const done = steps.filter(step => step.done).length;
  const progress = t("launch.progress", { done, total: steps.length });

  if (hidden) {
    return (
      <button type="button" onClick={() => put(false)} className="mb-4 inline-flex min-h-11 items-center gap-2 rounded-xl px-3 text-[14px] font-semibold text-[#0a285a]">
        <ListChecks className="size-4" aria-hidden />
        {t("launch.show")}
        <span className="ink-muted font-normal">{progress}</span>
      </button>
    );
  }

  const next = nextStep(steps);
  return (
    <section aria-labelledby="launch-list" className={`mb-6 overflow-hidden ${surfaceClass}`}>
      <header className="flex flex-wrap items-center gap-x-6 gap-y-3 bg-[#0a285a] px-5 py-4 text-white">
        <div className="min-w-0 flex-1 basis-56">
          <h2 id="launch-list" className="text-[18px] leading-7 font-bold">{t(list.audience === "store" ? "launch.titleStore" : "launch.titleNetlet")}</h2>
          <p className="text-[14px] text-white/85">{progress}</p>
        </div>
        <div aria-hidden className="h-2 w-full overflow-hidden rounded-full bg-white/20 sm:w-56">
          <div className="h-full rounded-full bg-[#f2683a]" style={{ width: `${(done / steps.length) * 100}%` }} />
        </div>
      </header>
      <ol className="divide-y divide-[#eef1f6]">
        {steps.map(step => <li key={step.key}><Step step={step} next={step === next} /></li>)}
      </ol>
      <div className="border-t border-[#eef1f6] px-3 py-1.5">
        <button type="button" onClick={() => put(true)} className="min-h-11 rounded-xl px-2 text-[13px] font-semibold text-[#536b8c]">{t("launch.hide")}</button>
      </div>
    </section>
  );
}

function Step({ step, next }: { step: LaunchStep; next: boolean }) {
  const { t } = useTranslation();
  const name = t(`launch.step.${step.key}` as MessageKey);
  const mark = (
    <span aria-hidden className={`grid size-7 shrink-0 place-items-center rounded-full ${
      step.done ? "bg-[#2f7d4f] text-white" : step.waiting ? "bg-[#fff4e0] text-[#8a5300]" : next ? "border-2 border-[#f2683a]" : "border-2 border-[#cfd9e6]"
    }`}>
      {step.done ? <Check className="size-4" strokeWidth={3} /> : step.waiting ? <Hourglass className="size-3.5" /> : null}
    </span>
  );
  const row = "flex w-full gap-3.5 px-5 py-3.5";

  if (step.done) {
    return <div className={`${row} items-center`}>{mark}<p className="text-[14px] text-[#536b8c]">{name}<span className="sr-only">, {t("launch.doneMark")}</span></p></div>;
  }
  if (step.waiting) {
    return (
      <div className={`${row} items-start`}>
        {mark}
        <div className="min-w-0 flex-1">
          <p className="text-[15px] leading-7 font-semibold text-[#0a285a]">{name}</p>
          <p className="text-[14px] leading-6 text-[#404553]">{t("launch.waiting.goLive")}</p>
        </div>
        <span className="shrink-0 rounded-full bg-[#fff4e0] px-2.5 max-sm:hidden py-1 text-[12px] font-semibold text-[#8a5300]">{t("launch.waitingMark")}</span>
      </div>
    );
  }
  /* The next one is open. So is one with no page of its own: its words are all
     there is of it. */
  if (next || !step.href) {
    return (
      <div className={`${row} flex-wrap items-start ${next ? "bg-[#fffaf7]" : ""}`}>
        {mark}
        <div className="min-w-0 flex-1 basis-44">
          <p className="text-[15px] leading-7 font-semibold text-[#0a285a]">{name}{next ? <span className="sr-only">, {t("launch.next")}</span> : null}</p>
          <p className="max-w-2xl text-[14px] leading-6 text-[#404553]">{t(`launch.note.${step.key}` as MessageKey)}</p>
        </div>
        {step.href ? <Link href={step.href} className={`${buttonClass.primary} max-sm:ms-[2.625rem]`}>{t(`launch.act.${step.key}` as MessageKey)}</Link> : null}
      </div>
    );
  }
  return (
    <Link href={step.href} className={`${row} items-center`}>
      {mark}
      <span className="min-w-0 flex-1 text-[15px] font-semibold text-[#0a285a]">{name}</span>
      <ChevronRight className="size-4 shrink-0 text-[#536b8c] rtl:-scale-x-100" aria-hidden />
    </Link>
  );
}
