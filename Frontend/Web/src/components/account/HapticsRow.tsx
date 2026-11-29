/**
 * Haptic feedback, on the owner's word ("an option in the preferences that
 * will allow the user to fully disable haptic feedback"): one switch, kept on
 * this device, that `lib/haptics.ts` reads before every buzz — a row of
 * Preferences' device card. Drawn only where the browser can buzz at all
 * (Android's Chrome; `canBuzz`, asked by the page): Safari on an iPhone and a
 * computer cannot, and a switch that changes nothing is not a control.
 */
import { useState } from "react";
import { Vibrate } from "lucide-react";
import { useTranslation } from "@/hooks/useTranslation";
import { hapticsOn, pressHaptic, setHapticsOn } from "@/lib/haptics";
import { RowIcon } from "@/components/account/profileParts";

export function HapticsRow() {
  const { t } = useTranslation();
  const [on, setOn] = useState(hapticsOn);
  return (
    <label className="flex cursor-pointer items-center gap-3 px-4 py-3">
      <RowIcon><Vibrate className="size-4" strokeWidth={2} /></RowIcon>
      <span className="min-w-0 flex-1">
        <span id="haptics-title" className="block text-[14px] font-semibold leading-5 text-[#0a285a]">{t("haptics.title")}</span>
        <span id="haptics-body" className="block text-[12px] leading-[18px] ink-muted">{t("haptics.switch")}</span>
      </span>
      <input
        id="haptics-switch"
        type="checkbox"
        role="switch"
        checked={on}
        aria-labelledby="haptics-title"
        aria-describedby="haptics-body"
        onChange={event => {
          setHapticsOn(event.target.checked);
          setOn(event.target.checked);
          /* Turned back on, it says so the way it will from now on. */
          if (event.target.checked) pressHaptic();
        }}
        className="switch"
      />
    </label>
  );
}
