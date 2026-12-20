/**
 * How the account is kept safe, on "Your profile": two-step sign-in with an
 * authenticator app (`services/twoStep.ts`) and every place the account is
 * signed in (`services/sessions.ts`), both from migration 0098 and neither
 * drawn before it is pasted.
 *
 * Two-step sign-in is set up in three steps: the app reads a QR code (or the
 * key is typed), the first code it shows turns it on, and ten backup codes
 * are shown once — each works once, for a phone that is lost. Turning it off
 * or making new backup codes asks for a code from the app. `TwoStepSetup` is
 * also what the portal draws for somebody who must set it up before anything
 * else (`TwoStepGate`).
 */
import { useEffect, useId, useRef, useState, createContext, useContext } from "react";
import { toast } from "sonner";
import { CircleAlert, Copy, Download, KeyRound, LaptopMinimal, LoaderCircle, LogOut, ShieldCheck, Smartphone } from "lucide-react";
import { trpc } from "@/lib/trpc";
import { sendOnce } from "@/lib/pressGate";
import { useTranslation } from "@/hooks/useTranslation";
import { useDateTimeFormat } from "@/hooks/useDateFormat";
import { ConfirmDialog } from "@/components/ui/ConfirmDialog";
import { CodeBoxes, Issue, inputClass, labelClass } from "@/components/auth/AuthForm";
import { PANEL, primary, secondary } from "@/components/account/profileParts";
import { isCodeShaped, normaliseCode } from "@shared/auth/emailCode";
import { showRecoveryCode, showSecret } from "@shared/auth/twoStep";
import type { MessageKey } from "@shared/i18n/dictionary";

/* The set-up's headings sit under a section on Your profile (h3) and under
   the portal gate's own h1 (h2), so their level is the caller's. */
const HeadingLevel = createContext<"h2" | "h3">("h3");

export function SignInSecurity() {
  const twoStep = trpc.auth.twoStep.useQuery(undefined, { staleTime: 30_000 });
  const sessions = trpc.auth.sessions.useQuery(undefined, { staleTime: 30_000 });
  const showTwoStep = twoStep.data?.ready === true;
  const showSessions = sessions.data?.ready === true;
  if (!showTwoStep && !showSessions) return null;
  return (
    <div className="space-y-3">
      {showTwoStep ? <section className={`${PANEL} p-5`}><TwoStepSetup /></section> : null}
      {showSessions ? <section className={`${PANEL} p-5`}><SignedInDevices /></section> : null}
    </div>
  );
}

/** The two-step sign-in card's whole life: off, being set up, the backup codes once, and on. */
export function TwoStepSetup({ headingLevel = "h3", ...props }: {
  /** The backup codes have been saved (or put away). */
  onTurnedOn?: () => void;
  /** The backup codes are on screen, shown this once. */
  onCodesShown?: () => void;
  headingLevel?: "h2" | "h3";
}) {
  return (
    <HeadingLevel.Provider value={headingLevel}>
      <TwoStepSetupInner {...props} />
    </HeadingLevel.Provider>
  );
}

function TwoStepSetupInner({ onTurnedOn, onCodesShown }: { onTurnedOn?: () => void; onCodesShown?: () => void }) {
  const { t, tError } = useTranslation();
  const utils = trpc.useUtils();
  const ownId = useId();
  const facts = trpc.auth.twoStep.useQuery(undefined, { staleTime: 30_000 });
  const [key, setKey] = useState<{ secret: string; uri: string } | null>(null);
  const [askPassword, setAskPassword] = useState(false);
  const [password, setPassword] = useState("");
  const [codes, setCodes] = useState<string[] | null>(null);
  const [acting, setActing] = useState<"off" | "codes" | null>(null);
  const [refusal, setRefusal] = useState<string | null>(null);
  const passwordRef = useRef<HTMLInputElement>(null);

  const refresh = () => {
    void utils.auth.twoStep.invalidate();
    void utils.auth.sessions.invalidate();
    void utils.inventory.me.invalidate();
  };
  const begin = trpc.auth.twoStepBegin.useMutation({
    onSuccess: answer => { setKey(answer); setAskPassword(false); setPassword(""); setRefusal(null); },
    onError: error => {
      /* A sign-in older than a quarter of an hour, or an account with a
         password, is asked for it: whoever sets this up decides who can sign
         in afterwards. */
      if (error.message === "twoStep.signInAgain" || error.message === "auth.wrongCurrentPassword") {
        setAskPassword(true);
        if (error.message === "auth.wrongCurrentPassword") setRefusal(error.message);
        window.setTimeout(() => passwordRef.current?.focus(), 30);
        return;
      }
      setRefusal(error.message);
    },
  });
  const confirm = trpc.auth.twoStepConfirm.useMutation({
    onSuccess: answer => { onCodesShown?.(); setCodes(answer.backupCodes); setKey(null); refresh(); toast.success(t("twoStep.turnedOn")); },
  });
  const newCodes = trpc.auth.twoStepNewCodes.useMutation({
    onSuccess: answer => { setCodes(answer.backupCodes); setActing(null); refresh(); },
  });
  const off = trpc.auth.twoStepOff.useMutation({
    onSuccess: () => { setActing(null); refresh(); toast.success(t("twoStep.turnedOff")); },
  });

  if (!facts.data?.ready) return null;
  const { enrolled, required, backupLeft } = facts.data;

  if (codes) {
    return (
      <BackupCodes
        codes={codes}
        onDone={() => { setCodes(null); if (onTurnedOn) onTurnedOn(); }}
      />
    );
  }

  if (key) {
    return (
      <div>
        <CardTitle on={false} />
        <ol className="mt-4 space-y-5 text-[14px] leading-6 text-[#3d5170]">
          <li>
            <p className="font-semibold text-[#0a285a]">{t("twoStep.scanTitle")}</p>
            <p className="mt-1">{t("twoStep.scanBody")}</p>
            <QrCode uri={key.uri} label={t("twoStep.qrLabel")} />
            <p className="mt-3">{t("twoStep.keyNote")}</p>
            <div className="mt-1.5 flex flex-wrap items-center gap-2">
              <code className="rounded-lg bg-[#f2f5f9] px-3 py-2 font-mono text-[14px] tracking-[0.08em] text-[#0a285a]"><bdi dir="ltr">{showSecret(key.secret)}</bdi></code>
              <button type="button" onClick={() => void copy(key.secret, t("twoStep.keyCopied"), t("twoStep.copyFailed"))} className={secondary}>
                <Copy className="size-4" aria-hidden />{t("twoStep.copyKey")}
              </button>
            </div>
          </li>
          <li>
            <p className="font-semibold text-[#0a285a]">{t("twoStep.confirmTitle")}</p>
            <CodeForm
              label={t("twoStep.codeLabel")}
              button={t("twoStep.turnOn")}
              pending={confirm.isPending}
              refusal={confirm.error?.message ?? null}
              onCode={code => confirm.mutate({ code })}
            />
          </li>
        </ol>
        <button type="button" onClick={() => setKey(null)} className={`mt-4 ${secondary}`}>{t("common.cancel")}</button>
      </div>
    );
  }

  if (!enrolled) {
    return (
      <div>
        <CardTitle on={false} />
        <p className="mt-2 text-[14px] leading-6 text-[#3d5170]">{t("twoStep.offBody")}</p>
        {required ? <p className="mt-2 rounded-xl bg-[#fff4e5] px-3.5 py-2.5 text-[13px] font-semibold leading-5 text-[#8a5300]">{t("twoStep.requiredNote")}</p> : null}
        {askPassword ? (
          <form
            noValidate
            className="mt-4"
            onSubmit={event => {
              event.preventDefault();
              if (!password) { setRefusal("auth.passwordRequired"); passwordRef.current?.focus(); return; }
              setRefusal(null);
              begin.mutate({ password });
            }}
          >
            <label htmlFor={`${ownId}-password`} className={labelClass}>{t("twoStep.passwordLabel")}</label>
            <input
              id={`${ownId}-password`}
              ref={passwordRef}
              type="password"
              dir="ltr"
              autoComplete="current-password"
              value={password}
              onChange={event => { setPassword(event.target.value); setRefusal(null); }}
              aria-invalid={Boolean(refusal)}
              aria-describedby={refusal ? `${ownId}-issue` : undefined}
              className={`mt-1.5 ${inputClass}`}
            />
            {refusal ? <Issue id={`${ownId}-issue`}>{tError(refusal)}</Issue> : null}
            <button type="submit" disabled={begin.isPending} className={`mt-4 ${primary}`}>
              {begin.isPending ? <LoaderCircle className="size-4 animate-spin" aria-hidden /> : <KeyRound className="size-4" aria-hidden />}
              {t("twoStep.start")}
            </button>
          </form>
        ) : (
          <>
            <button type="button" onClick={() => sendOnce(begin, {})} disabled={begin.isPending} className={`mt-4 ${primary}`}>
              {begin.isPending ? <LoaderCircle className="size-4 animate-spin" aria-hidden /> : <ShieldCheck className="size-4" aria-hidden />}
              {t("twoStep.start")}
            </button>
            {refusal ? <p role="alert" className="mt-3 flex gap-2 text-[14px] text-[#b42318]"><CircleAlert className="mt-0.5 size-4 shrink-0" aria-hidden />{tError(refusal)}</p> : null}
          </>
        )}
      </div>
    );
  }

  return (
    <div>
      <CardTitle on />
      <p className="mt-2 text-[14px] leading-6 text-[#3d5170]">{t("twoStep.onBody")}</p>
      <p className="mt-2 text-[13px] font-semibold text-[#536b8c]">{t("twoStep.backupLeft", { count: backupLeft })}</p>
      {acting ? (
        <div className="mt-4 rounded-2xl border border-[#e1e7ef] p-4">
          <p className="text-[14px] leading-6 text-[#3d5170]">{t(acting === "off" ? (required ? "twoStep.offRequiredBody" : "twoStep.offAskBody") : "twoStep.newCodesBody")}</p>
          <CodeForm
            label={t("twoStep.codeOrBackupLabel")}
            button={t(acting === "off" ? "twoStep.turnOff" : "twoStep.newCodes")}
            danger={acting === "off"}
            allowBackup
            pending={off.isPending || newCodes.isPending}
            refusal={(acting === "off" ? off.error : newCodes.error)?.message ?? null}
            onCode={code => (acting === "off" ? off.mutate({ code }) : newCodes.mutate({ code }))}
          />
          <button type="button" onClick={() => { setActing(null); off.reset(); newCodes.reset(); }} className={`mt-3 ${secondary}`}>{t("common.cancel")}</button>
        </div>
      ) : (
        <div className="mt-4 flex flex-wrap gap-2">
          <button type="button" onClick={() => setActing("codes")} className={secondary}><KeyRound className="size-4" aria-hidden />{t("twoStep.newCodes")}</button>
          <button type="button" onClick={() => setActing("off")} className={secondary}>{t("twoStep.turnOff")}</button>
        </div>
      )}
    </div>
  );
}

function CardTitle({ on }: { on: boolean }) {
  const { t } = useTranslation();
  const Heading = useContext(HeadingLevel);
  return (
    <div className="flex items-start gap-3">
      <span aria-hidden className={`grid size-10 shrink-0 place-items-center rounded-xl ${on ? "bg-[#e9f4ee] text-[#1f5e3a]" : "bg-[#eef2f8] text-[#0a285a]"}`}>
        <ShieldCheck className="size-5" />
      </span>
      <div className="min-w-0">
        <Heading className="text-[16px] font-bold text-[#0a285a]">{t("twoStep.cardTitle")}</Heading>
        <p className={`text-[13px] font-semibold ${on ? "text-[#1f5e3a]" : "text-[#536b8c]"}`}>{t(on ? "twoStep.stateOn" : "twoStep.stateOff")}</p>
      </div>
    </div>
  );
}

/** Six boxes for the app's code, or a box for a backup code; sent on Enter, or on the sixth digit. */
function CodeForm({ label, button, pending, refusal, onCode, allowBackup = false, danger = false }: {
  label: string;
  button: string;
  pending: boolean;
  refusal: string | null;
  onCode: (code: string) => void;
  allowBackup?: boolean;
  danger?: boolean;
}) {
  const { t, tError } = useTranslation();
  const ownId = useId();
  const [backup, setBackup] = useState(false);
  const [code, setCode] = useState("");
  const [typed, setTyped] = useState("");
  const [issue, setIssue] = useState<MessageKey | null>(null);
  const input = useRef<HTMLInputElement>(null);
  useEffect(() => { if (refusal) { input.current?.focus(); input.current?.select(); } }, [refusal]);
  const said = issue ? t(issue) : refusal ? tError(refusal) : null;
  return (
    <form
      noValidate
      className="mt-3"
      onSubmit={event => {
        event.preventDefault();
        if (backup) {
          if (!typed.trim()) { setIssue("twoStep.backupRequired"); input.current?.focus(); return; }
          setIssue(null);
          onCode(typed.trim());
          return;
        }
        if (!isCodeShaped(code)) { setIssue(code ? "auth.codeShape" : "auth.codeRequired"); input.current?.focus(); return; }
        setIssue(null);
        onCode(code);
      }}
    >
      {backup ? (
        <>
          <label htmlFor={`${ownId}-code`} className={labelClass}>{t("twoStep.backupLabel")}</label>
          <input
            id={`${ownId}-code`}
            ref={input}
            dir="ltr"
            autoComplete="off"
            autoCapitalize="characters"
            spellCheck={false}
            maxLength={20}
            value={typed}
            onChange={event => { setTyped(event.target.value); setIssue(null); }}
            aria-invalid={Boolean(said)}
            aria-describedby={said ? `${ownId}-issue` : undefined}
            className={`mt-1.5 ${inputClass} font-mono tracking-[0.12em]`}
          />
        </>
      ) : (
        <>
          <label htmlFor={`${ownId}-code`} className="sr-only">{label}</label>
          <CodeBoxes
            id={`${ownId}-code`}
            inputRef={input}
            value={code}
            onChange={raw => {
              const next = normaliseCode(raw);
              setCode(next);
              setIssue(null);
              if (isCodeShaped(next) && !pending) onCode(next);
            }}
            invalid={Boolean(said)}
            describedBy={said ? `${ownId}-issue` : ""}
          />
        </>
      )}
      {said ? <Issue id={`${ownId}-issue`}>{said}</Issue> : null}
      <div className="mt-4 flex flex-wrap items-center gap-x-4 gap-y-2">
        <button type="submit" disabled={pending} className={danger ? `${secondary} border-[#f2c4b9] text-[#a3261c]` : primary}>
          {pending ? <LoaderCircle className="size-4 animate-spin" aria-hidden /> : null}
          {button}
        </button>
        {allowBackup ? (
          <button type="button" onClick={() => { setBackup(value => !value); setIssue(null); setCode(""); setTyped(""); }} className="min-h-11 text-[14px] font-semibold text-[#0a285a] underline underline-offset-4">
            {t(backup ? "twoStep.useApp" : "twoStep.useBackup")}
          </button>
        ) : null}
      </div>
    </form>
  );
}

/** The QR code an authenticator app reads, drawn here from the key's address and never sent anywhere. */
function QrCode({ uri, label }: { uri: string; label: string }) {
  const [src, setSrc] = useState<string | null>(null);
  useEffect(() => {
    let live = true;
    void import("qrcode")
      .then(QR => QR.toDataURL(uri, { errorCorrectionLevel: "M", margin: 1, width: 360, color: { dark: "#0a285a", light: "#ffffff" } }))
      .then(url => { if (live) setSrc(url); })
      .catch(() => { if (live) setSrc(null); });
    return () => { live = false; };
  }, [uri]);
  return (
    <div className="mt-3 grid size-44 place-items-center rounded-2xl border border-[#e1e7ef] bg-white p-2">
      {src ? <img src={src} alt={label} width={160} height={160} loading="eager" decoding="async" className="size-40" /> : <span aria-hidden className="size-40 animate-pulse rounded-xl bg-[#eef2f8]" />}
    </div>
  );
}

/** The ten backup codes, shown once: copied, saved as a file, or written down. */
function BackupCodes({ codes, onDone }: { codes: string[]; onDone: () => void }) {
  const { t } = useTranslation();
  const shown = codes.map(showRecoveryCode);
  const text = `${t("twoStep.backupFileTitle")}\n\n${shown.join("\n")}\n`;
  const heading = useRef<HTMLHeadingElement>(null);
  const Heading = useContext(HeadingLevel);
  useEffect(() => { heading.current?.focus(); }, []);
  return (
    <div>
      <Heading ref={heading} tabIndex={-1} className="text-[16px] font-bold text-[#0a285a] outline-none">{t("twoStep.backupTitle")}</Heading>
      <p className="mt-1 text-[14px] leading-6 text-[#3d5170]">{t("twoStep.backupShownOnce")}</p>
      <ul className="mt-3 grid grid-cols-2 gap-2 rounded-2xl bg-[#f2f5f9] p-4 font-mono text-[15px] tracking-[0.08em] text-[#0a285a]">
        {shown.map(code => <li key={code}><bdi dir="ltr">{code}</bdi></li>)}
      </ul>
      <div className="mt-4 flex flex-wrap gap-2">
        <button type="button" onClick={() => void copy(text, t("twoStep.codesCopied"), t("twoStep.copyFailed"))} className={secondary}><Copy className="size-4" aria-hidden />{t("twoStep.copyCodes")}</button>
        <button
          type="button"
          onClick={() => {
            const link = document.createElement("a");
            link.href = URL.createObjectURL(new Blob([text], { type: "text/plain;charset=utf-8" }));
            link.download = "netlet-backup-codes.txt";
            link.click();
            window.setTimeout(() => URL.revokeObjectURL(link.href), 10_000);
          }}
          className={secondary}
        >
          <Download className="size-4" aria-hidden />{t("twoStep.downloadCodes")}
        </button>
        <button type="button" onClick={onDone} className={primary}>{t("twoStep.savedCodes")}</button>
      </div>
    </div>
  );
}

async function copy(text: string, done: string, failed: string) {
  try {
    await navigator.clipboard.writeText(text);
    toast.success(done);
  } catch {
    toast.error(failed);
  }
}

/** Where the account is signed in, this device first; each can be signed out, or all but this one. */
function SignedInDevices() {
  const { t, tError } = useTranslation();
  const utils = trpc.useUtils();
  const dateTime = useDateTimeFormat();
  const sessions = trpc.auth.sessions.useQuery(undefined, { staleTime: 30_000 });
  const [ending, setEnding] = useState<{ id: string; current: boolean } | null>(null);
  const [endingAll, setEndingAll] = useState(false);
  const fail = (error: { message: string }) => toast.error(tError(error.message));
  const end = trpc.auth.endSession.useMutation({
    onSuccess: answer => {
      setEnding(null);
      if (answer.signedOut) { window.location.assign("/"); return; }
      void utils.auth.sessions.invalidate();
      toast.success(t("sessions.ended"));
    },
    onError: error => { setEnding(null); fail(error); },
  });
  const endAll = trpc.auth.endOtherSessions.useMutation({
    onSuccess: answer => { setEndingAll(false); void utils.auth.sessions.invalidate(); toast.success(t("sessions.endedOthers", { count: answer.ended })); },
    onError: error => { setEndingAll(false); fail(error); },
  });
  const list = sessions.data?.sessions ?? [];
  const others = list.filter(session => !session.current).length;

  return (
    <div>
      <div className="flex items-start gap-3">
        <span aria-hidden className="grid size-10 shrink-0 place-items-center rounded-xl bg-[#eef2f8] text-[#0a285a]"><LaptopMinimal className="size-5" /></span>
        <div className="min-w-0">
          <h3 className="text-[16px] font-bold text-[#0a285a]">{t("sessions.title")}</h3>
          <p className="text-[13px] leading-5 text-[#536b8c]">{t("sessions.note")}</p>
        </div>
      </div>
      <ul className="mt-4 divide-y divide-dashed divide-[#e3e6ec]">
        {list.map(session => {
          const phone = /iPhone|Android|iPad|NetLet\//i.test(session.device ?? "");
          const Icon = phone ? Smartphone : LaptopMinimal;
          return (
            <li key={session.id} className="flex flex-wrap items-center gap-x-3 gap-y-2 py-3">
              <Icon className="size-5 shrink-0 text-[#536b8c]" aria-hidden />
              <div className="min-w-0 flex-1 basis-48">
                <p className="text-[14px] font-semibold text-[#0a285a]">
                  <bdi dir="auto">{session.device || t("sessions.unknownDevice")}</bdi>
                  {session.current ? <span className="ms-2 rounded-full bg-[#e9f4ee] px-2 py-0.5 text-[12px] font-bold text-[#1f5e3a]">{t("sessions.thisDevice")}</span> : null}
                </p>
                <p className="text-[13px] leading-5 text-[#536b8c]">
                  {t("sessions.lastUsed", { when: dateTime(session.lastSeenAt) })}
                  {session.address ? <> · <bdi dir="ltr">{session.address}</bdi></> : null}
                </p>
              </div>
              <button type="button" onClick={() => setEnding({ id: session.id, current: session.current })} className={secondary}>
                <LogOut className="size-4 rtl:-scale-x-100" aria-hidden />{t(session.current ? "sessions.signOutHere" : "sessions.signOut")}
              </button>
            </li>
          );
        })}
      </ul>
      {others > 0 ? (
        <button type="button" onClick={() => setEndingAll(true)} className={`mt-2 ${secondary}`}>{t("sessions.signOutOthers")}</button>
      ) : null}
      <ConfirmDialog
        open={ending !== null}
        title={t(ending?.current ? "sessions.endHereTitle" : "sessions.endTitle")}
        body={t(ending?.current ? "sessions.endHereBody" : "sessions.endBody")}
        confirmLabel={t(ending?.current ? "sessions.signOutHere" : "sessions.signOut")}
        tone="danger"
        pending={end.isPending}
        onClose={() => setEnding(null)}
        onConfirm={() => { if (ending) end.mutate({ id: ending.id }); }}
      />
      <ConfirmDialog
        open={endingAll}
        title={t("sessions.endOthersTitle")}
        body={t("sessions.endOthersBody", { count: others })}
        confirmLabel={t("sessions.signOutOthers")}
        tone="danger"
        pending={endAll.isPending}
        onClose={() => setEndingAll(false)}
        onConfirm={() => endAll.mutate()}
      />
    </div>
  );
}
