/**
 * "Share my location while delivering" — the driver's half of live tracking
 * (3.4.3), on the dispatch board.
 *
 * Off until the driver presses it, every time the page is opened: a location
 * that starts being shared because somebody once pressed a button last week is
 * not a choice anybody made today. While on, the browser reports the position
 * and the page sends at most one in fifteen seconds; the server keeps only the
 * latest. Stopping deletes it at once. Closing the page stops the reports, and
 * the last position stops being shown ten minutes later on its own.
 *
 * The panel says exactly who sees it, because a driver deciding whether to
 * share is deciding about their own whereabouts.
 */
import { SHOP_TIME_ZONE } from "@/hooks/useDateFormat";
import { smallButtonClass } from "@/components/admin/ui";
import { useEffect, useRef, useState } from "react";
import { ChevronDown, LocateFixed } from "lucide-react";
import { useTranslation } from "@/hooks/useTranslation";
import { trpc } from "@/lib/trpc";
import type { MessageKey } from "@shared/i18n/dictionary";

const SEND_EVERY_MS = 15_000;

/**
 * `driver` is NetLet Delivery's own card (on the owner's word: "the icons
 * should be big and clear … optimized well for mobile"): a large icon that
 * turns green while sharing, what is happening in one line, one big button,
 * and who sees it folded under "Who sees it" rather than a paragraph a driver
 * reads every morning. The desk's board keeps the plain panel.
 */
export function ShareLocation({ variant = "desk" }: { variant?: "desk" | "driver" }) {
  const { t, tError, isArabic } = useTranslation();
  const utils = trpc.useUtils();
  const server = trpc.dispatch.mySharing.useQuery();
  const [problem, alertProblem] = useState<string | null>(null);
  const share = trpc.dispatch.sharePosition.useMutation();
  /* A refused stop is said: the last position is still shown to shoppers, and
     the line under the buttons and "Remove my last position" say so too. */
  const stop = trpc.dispatch.stopSharing.useMutation({
    onSuccess: () => void utils.dispatch.mySharing.invalidate(),
    onError: error => { alertProblem(tError(error.message)); void utils.dispatch.mySharing.invalidate(); },
  });
  const [on, setOn] = useState(false);
  const [status, setStatus] = useState<{ key: MessageKey; tone: "ok" | "problem" } | null>(null);
  const [lastSent, setLastSent] = useState<Date | null>(null);
  const watch = useRef<number | null>(null);
  const sentAt = useRef(0);
  const supported = typeof navigator !== "undefined" && "geolocation" in navigator;

  useEffect(() => {
    if (!on) return;
    setStatus({ key: "tracking.locating", tone: "ok" });
    watch.current = navigator.geolocation.watchPosition(
      position => {
        if (Date.now() - sentAt.current < SEND_EVERY_MS) return;
        sentAt.current = Date.now();
        share.mutate(
          { lat: position.coords.latitude, lng: position.coords.longitude, accuracy: position.coords.accuracy },
          {
            onSuccess: () => { setLastSent(new Date()); setStatus({ key: "tracking.sharing", tone: "ok" }); },
            onError: error => { setStatus(null); setOn(false); alertProblem(tError(error.message)); },
          },
        );
      },
      error => {
        setOn(false);
        setStatus({ key: error.code === error.PERMISSION_DENIED ? "tracking.denied" : "tracking.unavailable", tone: "problem" });
      },
      { enableHighAccuracy: true, maximumAge: 10_000, timeout: 30_000 },
    );
    return () => {
      if (watch.current !== null) navigator.geolocation.clearWatch(watch.current);
      watch.current = null;
    };
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [on]);

  if (!supported) return null;
  const visible = on || server.data?.sharing;
  const time = on && lastSent
    ? t("tracking.lastSent", { time: lastSent.toLocaleTimeString(isArabic ? "ar-KW-u-nu-latn" : "en-GB", { timeZone: SHOP_TIME_ZONE, hour: "2-digit", minute: "2-digit" }) })
    : null;
  const start = () => { alertProblem(null); setOn(true); };
  const stopNow = () => { setOn(false); alertProblem(null); stop.mutate(); setStatus(null); };

  if (variant === "driver") {
    const line = status ? t(status.key) : visible ? t("tracking.stillVisible") : t("tracking.offShort");
    const sharing = on && status?.key === "tracking.sharing";
    return (
      <section aria-labelledby="share-location" className="rounded-3xl border border-[#e3e8f0] bg-white p-4 text-[#0a285a] shadow-[0_1px_2px_rgba(10,40,90,0.05)] sm:p-5">
        <div className="flex flex-wrap items-center gap-x-4 gap-y-3">
          <div className="flex min-w-0 flex-1 basis-64 items-center gap-3.5">
            <span aria-hidden className={`relative grid size-14 shrink-0 place-items-center rounded-2xl ${on ? "bg-[#e6f4ea] text-[#1f6a35]" : "bg-[#eef2f9] text-[#0a285a]"}`}>
              <LocateFixed className="size-7" />
              {sharing ? <span className="absolute end-2 top-2 size-2.5 rounded-full bg-[#1f9d4c] ring-2 ring-[#e6f4ea] motion-safe:animate-pulse" /> : null}
            </span>
            <div className="min-w-0">
              <h2 id="share-location" className="text-[16px] font-bold leading-5">{t("tracking.shareTitle")}</h2>
              <p role="status" className={`mt-0.5 text-[13px] leading-5 ${status?.tone === "problem" ? "font-bold text-[#8c2f22]" : sharing ? "font-semibold text-[#1f6a35]" : "ink-muted"}`}>
                {line}{time ? <> · {time}</> : null}
              </p>
            </div>
          </div>
          <div className="flex w-full flex-wrap gap-2 sm:w-auto">
            {on ? (
              <button type="button" onClick={stopNow} className="flex h-12 flex-1 items-center justify-center gap-2 rounded-2xl border border-[#cfd9e6] bg-white px-5 text-[15px] font-bold hover:bg-[#f0f2f5] sm:flex-none">{t("tracking.stop")}</button>
            ) : (
              <button type="button" onClick={start} className="flex h-12 flex-1 items-center justify-center gap-2 rounded-2xl bg-[#0a285a] px-5 text-[15px] font-bold text-white hover:bg-[#0d3372] sm:flex-none">
                <LocateFixed className="size-5" aria-hidden />{t("tracking.start")}
              </button>
            )}
            {!on && server.data?.sharing ? (
              <button type="button" onClick={() => { alertProblem(null); stop.mutate(); }} className="flex h-12 flex-1 items-center justify-center rounded-2xl border border-[#cfd9e6] bg-white px-4 text-[14px] font-bold hover:bg-[#f0f2f5] sm:flex-none">{t("tracking.clear")}</button>
            ) : null}
          </div>
        </div>
        {problem ? <p role="alert" className="mt-3 text-[13px] font-bold text-[#8c2f22]">{problem}</p> : null}
        <details className="group mt-3 border-t border-[#eef1f5] pt-2">
          <summary className="flex min-h-10 cursor-pointer list-none items-center gap-1.5 text-[13px] font-semibold text-[#3d5376] [&::-webkit-details-marker]:hidden">
            {t("tracking.whoSees")}
            <ChevronDown className="size-4 transition group-open:rotate-180" aria-hidden />
          </summary>
          <p className="pb-1 text-[13px] leading-5 ink-muted">{t("tracking.shareNote")}</p>
        </details>
      </section>
    );
  }

  return (
    <section aria-labelledby="share-location" className="mb-5 max-w-2xl rounded-2xl border border-[#e3e8f0] bg-white shadow-[0_1px_2px_rgba(10,40,90,0.05)] p-4 text-[13px] text-[#0a285a] sm:p-5">
      <h2 id="share-location" className="flex items-center gap-2 text-[16px] font-bold">
        <LocateFixed className="size-4" aria-hidden />{t("tracking.shareTitle")}
      </h2>
      <p className="mt-1 leading-5 ink-muted">{t("tracking.shareNote")}</p>
      <div className="mt-3 flex flex-wrap items-center gap-2">
        {on ? (
          <button type="button" onClick={stopNow} className={smallButtonClass.secondary}>{t("tracking.stop")}</button>
        ) : (
          <button type="button" onClick={start} className={smallButtonClass.primary}>{t("tracking.start")}</button>
        )}
        {!on && server.data?.sharing ? (
          <button type="button" onClick={() => { alertProblem(null); stop.mutate(); }} className={smallButtonClass.secondary}>{t("tracking.clear")}</button>
        ) : null}
      </div>
      <p role="status" className={`mt-2 ${status?.tone === "problem" ? "font-bold text-[#8c2f22]" : "ink-muted"}`}>
        {status ? t(status.key) : visible ? t("tracking.stillVisible") : null}
        {time ? <> · {time}</> : null}
      </p>
      {problem ? <p role="alert" className="mt-1 font-bold text-[#8c2f22]">{problem}</p> : null}
    </section>
  );
}
