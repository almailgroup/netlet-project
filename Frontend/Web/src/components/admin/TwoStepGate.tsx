/**
 * What the portal draws for an account that must use two-step sign-in and
 * has not set it up (`Shared/auth/twoStep.ts`'s `twoStepRequired`): NetLet's
 * administrators and team, and a store's owners and managers. Their rights
 * are held back on the server until it is on (`authenticateRequest`), so
 * nothing of the portal is drawn — only why, and the setup itself, which is
 * "Your profile"'s own (`TwoStepSetup`). Once the backup codes are saved the
 * portal opens on the page that was asked for.
 */
import { LogOut } from "lucide-react";
import { trpc } from "@/lib/trpc";
import { useTranslation } from "@/hooks/useTranslation";
import { useAuth } from "@/hooks/useAuth";
import { TwoStepSetup } from "@/components/account/SignInSecurity";
import { buttonClass } from "@/components/admin/ui";

export function TwoStepGate({ side, onCodesShown, onDone }: {
  side: "admin" | "vendor";
  /** The backup codes are on screen: the frame keeps the gate drawn until they are saved. */
  onCodesShown?: () => void;
  /** They are saved: the portal may open. */
  onDone?: () => void;
}) {
  const { t } = useTranslation();
  const { logout } = useAuth();
  const utils = trpc.useUtils();
  return (
    <section aria-labelledby="two-step-gate-title" className="mx-auto w-full max-w-lg rounded-3xl border border-[#e1e7ef] bg-white px-6 py-8 text-start shadow-[0_18px_50px_-30px_rgba(10,40,90,.45)] sm:px-8">
      <h1 id="two-step-gate-title" className="text-[22px] leading-8 font-extrabold text-[#0a285a]">{t("twoStep.gateTitle")}</h1>
      <p className="mt-2 text-[15px] leading-6 text-[#3d5170]">{t(side === "admin" ? "twoStep.gateBodyAdmin" : "twoStep.gateBodyStore")}</p>
      <div className="mt-6">
        <TwoStepSetup headingLevel="h2" onCodesShown={onCodesShown} onTurnedOn={() => { onDone?.(); void utils.invalidate(); }} />
      </div>
      <button type="button" onClick={() => void logout()} className={`mt-6 ${buttonClass.secondary}`}>
        <LogOut className="size-4" aria-hidden />{t("admin.otherAccount")}
      </button>
    </section>
  );
}
