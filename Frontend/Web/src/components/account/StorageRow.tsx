/**
 * What NetLet keeps on this device, and Clear cache (on the owner's word:
 * "app storage usage display, and clear cache where the operating system
 * permits") — a row of Preferences' device card, the size under its name and
 * the press at its end. The size is the browser's own estimate (`navigator.storage`),
 * said only where the browser gives one; clearing empties the remembered
 * shop shelves (`lib/shelfMemory.ts`) and the site's Cache Storage — never
 * the session, the cart, the language or the browsing history, which are a
 * shopper's and have their own controls.
 */
import { useEffect, useState } from "react";
import { HardDrive, LoaderCircle } from "lucide-react";
import { toast } from "sonner";
import { RowIcon } from "@/components/account/profileParts";
import { useTranslation } from "@/hooks/useTranslation";
import { forgetShelves } from "@/lib/shelfMemory";

/** Bytes as a reader says them: 820 KB, 3.4 MB. */
export function storageSize(bytes: number, locale: "en" | "ar"): string {
  const units = locale === "ar" ? ["بايت", "ك.ب", "م.ب", "ج.ب"] : ["B", "KB", "MB", "GB"];
  let value = bytes;
  let unit = 0;
  while (value >= 1024 && unit < units.length - 1) {
    value /= 1024;
    unit += 1;
  }
  const shown = unit === 0 ? String(Math.round(value)) : value.toLocaleString(locale === "ar" ? "ar-KW-u-nu-latn" : "en-GB", { maximumFractionDigits: value < 10 ? 1 : 0 });
  return `${shown} ${units[unit]}`;
}

async function estimate(): Promise<number | null> {
  try {
    const answer = await navigator.storage?.estimate?.();
    return typeof answer?.usage === "number" ? answer.usage : null;
  } catch {
    return null;
  }
}

export function StorageRow() {
  const { t, locale } = useTranslation();
  const [usage, setUsage] = useState<number | null | undefined>(undefined);
  const [clearing, setClearing] = useState(false);

  useEffect(() => {
    let live = true;
    void estimate().then(bytes => { if (live) setUsage(bytes); });
    return () => { live = false; };
  }, []);

  const clear = async () => {
    setClearing(true);
    forgetShelves();
    try {
      if (typeof caches !== "undefined") for (const name of await caches.keys()) await caches.delete(name);
    } catch {
      /* A browser that refuses Cache Storage keeps it; the shelves are gone either way. */
    }
    setUsage(await estimate());
    setClearing(false);
    toast.success(t("storage.cleared"));
  };

  return (
    <div className="@container px-4 py-3">
      <div className="flex items-center gap-3">
        <RowIcon><HardDrive className="size-4" strokeWidth={2} /></RowIcon>
        {/* The press goes under the words where the row is too narrow for both. */}
        <div className="flex min-w-0 flex-1 flex-col items-start gap-2 @[17.5rem]:flex-row @[17.5rem]:items-center">
          <div className="min-w-0 flex-1">
            <p className="text-[14px] font-semibold leading-5 text-[#0a285a]">{t("storage.title")}</p>
            <p role="status" className="flex min-h-[18px] items-center text-[12px] leading-[18px] ink-muted">
              {usage === undefined ? <LoaderCircle className="size-3.5 animate-spin" aria-hidden /> : usage === null ? t("storage.unknown") : t("storage.used", { size: storageSize(usage, locale) })}
            </p>
          </div>
          <button
            type="button"
            onClick={() => void clear()}
            disabled={clearing}
            className="inline-flex h-9 shrink-0 items-center gap-1.5 rounded-full border border-[#d5dfeb] bg-white px-3.5 text-[13px] font-semibold text-[#0a285a] hover:bg-[#f0f2f5] disabled:opacity-60 tap-target"
          >
            {clearing ? <LoaderCircle className="size-3.5 animate-spin" aria-hidden /> : null}{t(clearing ? "storage.clearing" : "storage.clear")}
          </button>
        </div>
      </div>
    </div>
  );
}
