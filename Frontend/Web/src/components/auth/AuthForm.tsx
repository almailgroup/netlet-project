/**
 * Sign in, create an account, reset a password — the form, wherever it is drawn.
 *
 * One form for three places: the dialog the header opens where the shopper is,
 * the `/signin` and `/signup` pages a link can point at, and `/account` while
 * signed out. Three copies is how a rule gets fixed in one and not the others.
 *
 * **It is the title, the switch, the boxes and one button, and nothing else,
 * on the owner's word** ("perfect, user friendly and understandable — simple,
 * sleek, no unnecessary stuff"). "Welcome to NetLet" holds still over the
 * Sign in | Create account switch; what creating an account involves is one
 * quiet line under its button. The line about the password travelling
 * encrypted, the note under "Keep me signed in", the hint under the name, the
 * step bar and the password's three optional chips all went: each was true,
 * and together they made a form read like a contract.
 *
 * Credentials go to NetLet's own `auth.login` / `auth.register`, which set an
 * httpOnly session cookie, so nothing token-shaped is ever held in JavaScript.
 * Sign in with Apple and with Google are the other ways in (`AppleButton`,
 * `GoogleButton`), under an "or" line beneath the form's own button, each only
 * while the server says Supabase has it on and the website has its client id;
 * there is no other, because a provider's button that does nothing is worse
 * than none.
 *
 * What the form does for the person filling it in, each for a reason:
 *
 * - **Labels sit above the boxes and stay there.** A label inside the box that
 *   lifts as you type is a template's flourish; a filled form should still say
 *   what each box is.
 * - **It says what is wrong under the box that is wrong**, once Submit has
 *   been pressed, and stops saying it the moment the box is put right. Submit
 *   moves focus to the first one, and is never greyed out with no reason
 *   beside it.
 * - **A mistyped email domain is offered back** ("Did you mean …@gmail.com?",
 *   `Shared/auth/emailTypo.ts`) once typing pauses: an account made at
 *   `gmial.com` has no way back in once its password is forgotten.
 * - **Nothing appears because a box lost focus.** It did, and a line arriving
 *   above a button as the pointer went down on it moved the button before the
 *   pointer came up, so the press landed on nothing — on a phone, after Caps
 *   Lock had been said, "Create an account" took two taps.
 * - **The password can be shown, Caps Lock is said while it is on**, and on
 *   sign-up the two rules that block are two ticks from the start rather
 *   than a list of failures afterwards, with a strength bar once something is
 *   typed. Nothing asks for a symbol: composition rules that refuse a long
 *   passphrase make passwords worse.
 * - **A refusal offers the next step.** A wrong password offers the reset; a
 *   taken address offers signing in with it.
 * - **"Keep me signed in"** is on by default; off, the session ends with the
 *   browser, for a shared device.
 * - **Reset ends on a page that says what happened**, naming the address, with
 *   a way to send it again and a way to correct the address. The reply is the
 *   same whether or not the address has an account, so it cannot be used to
 *   ask who is registered.
 * - **An account is made from an address somebody has shown they read.**
 *   Create account is two steps — the details and Google's "I'm not a robot"
 *   box, then a six-digit code sent to the address — said under its button
 *   before it is pressed. Nothing is made until the
 *   code comes back, and the form keeps everything typed in the first step,
 *   so "use a different email" loses nothing else. A sign-in with the right
 *   password on an account whose code never came back goes to the same step
 *   rather than being told the password is wrong.
 * - **A link in Supabase's own email lands here and is answered**
 *   (`lib/emailReturn.ts`): a reset link opens "Choose a new password", which
 *   sets it and signs in; a confirmed address or an expired link is said in a
 *   line above the form. Before, the reset link changed no password and the
 *   sign-up link left a shopper on a page that said nothing.
 */
import { trpc } from "@/lib/trpc";
import { appPath } from "@/lib/basePath";
import { saysEmailFailure } from "@/lib/transportFailure";
import { SecondStepContext, useTakeSecondStep } from "@/lib/secondStep";
import { ResetByCode } from "@/components/auth/ResetByCode";
import {
  ArrowLeft, Check, CircleAlert, CircleCheck, Eye, EyeOff, KeyRound, LoaderCircle, LockKeyhole, Mail, MailCheck, ShieldCheck, Smartphone,
} from "lucide-react";
import { useEffect, useId, useMemo, useRef, useState } from "react";
import { toast } from "sonner";
import { pressHaptic } from "@/lib/haptics";
import { useTranslation } from "@/hooks/useTranslation";
import { usePressGate } from "@/hooks/usePressGate";
import { AdminElsewhere } from "@/components/auth/AdminElsewhere";
import { checkPassword, passwordAgainProblem, type PasswordRule } from "@shared/auth/passwordStrength";
import { suggestEmail } from "@shared/auth/emailTypo";
import { CODE_LENGTH, isCodeShaped, normaliseCode, RESEND_WAIT_SECONDS as CODE_RESEND_SECONDS } from "@shared/auth/emailCode";
import type { MessageKey } from "@shared/i18n/dictionary";
import { clearReferral, storedReferral } from "@/lib/referral";
import { clearEmailReturn, peekEmailReturn, type EmailReturn } from "@/lib/emailReturn";
import { PORTAL_SIDE } from "@/lib/portalHost";
import { openPortalTab } from "@/lib/portalPass";
import type { PortalSide } from "@shared/portal";
import { HumanCheck } from "./HumanCheck";
import { PhoneSignIn } from "./PhoneSignIn";
import { SignInCode } from "./SignInCode";
import { readStored, writeStored } from "@/lib/browserStore";
import { AppleButton, OrDivider } from "./AppleButton";
import { GoogleButton } from "./GoogleButton";
import type { AppleProof } from "@/lib/appleSignIn";
import type { GoogleProof } from "@/lib/googleSignIn";

export type AuthMode = "signin" | "register" | "reset";

/** Good enough to catch a typo; the server is what actually decides. */
const EMAIL_SHAPE = /^[^\s@]+@[^\s@]+\.[^\s@]{2,}$/;

/** How long typing has to pause before an email domain is second-guessed. */
const SUGGEST_AFTER_MS = 700;

/** How long "Send again" waits, so a reset cannot be posted in a loop from one page. */
const RESEND_WAIT_SECONDS = 30;

const BAND_LABEL = {
  weak: "auth.strengthWeak",
  fair: "auth.strengthFair",
  good: "auth.strengthGood",
  strong: "auth.strengthStrong",
} as const;

/* The bar's colours. The band's word beside it is navy: these are fills, and
   the amber and red are not inks at 12px. */
const BAND_FILL = {
  weak: "#d0453a",
  fair: "#d08a1e",
  good: "#2f7d4f",
  strong: "#1d6b40",
} as const;

/** The two rules that block — the only two the form names. */
const REQUIRED: { rule: PasswordRule; label: MessageKey }[] = [
  { rule: "length", label: "auth.ruleLength" },
  { rule: "notCommon", label: "auth.ruleNotCommon" },
];

/** A refusal and, where there is one, what to do about it. */
type Refusal = { message: string; next?: "reset" | "signin" | "password" };

/**
 * How somebody signs in: with their password, or with a one-time code emailed
 * to them. Remembered on this device (`browserStore`), a convenience and
 * nothing more — whichever was chosen last is what the form opens on.
 */
export type SignInMethod = "password" | "code";
const METHOD_KEY = "netlet.signInMethod";
const storedMethod = (): SignInMethod => (readStored(METHOD_KEY) === "code" ? "code" : "password");

/** Everything the code step needs to make the account, held by the form. */
type AwaitingCode = {
  email: string;
  password: string;
  name?: string;
  referral?: string;
  remember: boolean;
  /** Registering, or signing in to an account whose code never came back. */
  from: "register" | "signin";
};

type AuthFormProps = {
  mode: AuthMode;
  onModeChange: (mode: AuthMode) => void;
  /** After a sign-in or a registration has landed. */
  onDone?: () => void;
  /** The dialog's title is an `h2` under the page's; a page of its own makes it the `h1`. */
  heading?: "h1" | "h2";
  titleId?: string;
  /** Focus the first box on arrival. A dialog or a page of its own does; a section of a page does not. */
  autoFocus?: boolean;
  /**
   * The portal whose own address this is (`portalHost`): signing in and
   * resetting only, with no Create account — an account there is one a store
   * or NetLet made — under that portal's own name, so whoever opens
   * `admin.netlet.net` is asked to sign in as an administrator.
   */
  portal?: PortalSide | null;
};

/**
 * The form, and the ticket a sign-in answered with when the account uses
 * two-step sign-in (`lib/secondStep.ts`): every door inside hands its ticket
 * here, and the form becomes the code step.
 */
export function AuthForm(props: AuthFormProps) {
  const [ticket, setTicket] = useState<string | null>(null);
  return (
    <SecondStepContext.Provider value={setTicket}>
      <AuthFormBody {...props} ticket={ticket} onTicketDone={() => setTicket(null)} />
    </SecondStepContext.Provider>
  );
}

function AuthFormBody({
  mode,
  onModeChange,
  onDone,
  heading: Heading = "h2",
  titleId,
  autoFocus = false,
  portal = null,
  ticket,
  onTicketDone,
}: AuthFormProps & { ticket: string | null; onTicketDone: () => void }) {
  const { t, tError, locale } = useTranslation();
  const utils = trpc.useUtils();
  const takeSecondStep = useTakeSecondStep();
  const ownId = useId();
  const id = (part: string) => `${ownId}-${part}`;
  const headingId = titleId ?? id("title");

  const [email, setEmail] = useState("");
  const [password, setPassword] = useState("");
  const [name, setName] = useState("");
  const [remember, setRemember] = useState(true);
  const [reveal, setReveal] = useState(false);
  const [capsLock, setCapsLock] = useState(false);
  const [suggestion, setSuggestion] = useState<string | null>(null);
  const [submitted, setSubmitted] = useState(false);
  const [refusal, setRefusal] = useState<Refusal | null>(null);
  /** The address a reset link went to, which turns the reset form into its confirmation. */
  const [sentTo, setSentTo] = useState<string | null>(null);
  const [wait, setWait] = useState(0);
  /** Set once a code has gone out, which turns the form into the code step. */
  const [awaiting, setAwaiting] = useState<AwaitingCode | null>(null);
  const [captcha, setCaptcha] = useState<string | null>(null);
  const [captchaReset, setCaptchaReset] = useState(0);
  /* "Continue with phone number" has the form's place while it is chosen. */
  const [byPhone, setByPhone] = useState(false);
  /* Password or a one-time code, the shopper's choice on signing in. */
  const [method, setMethod] = useState<SignInMethod>(storedMethod);
  /** The address a sign-in code went to, which turns the form into its code step. */
  const [codeFor, setCodeFor] = useState<string | null>(null);
  const choose = (next: SignInMethod) => {
    setMethod(next);
    writeStored(METHOD_KEY, next);
    setRefusal(null);
    setSubmitted(false);
  };
  /** What a link in Supabase's email came back with, read once on arrival. */
  const [arrival, setArrival] = useState<EmailReturn | null>(() => (mode === "signin" ? peekEmailReturn() : null));
  useEffect(() => { if (arrival) clearEmailReturn(); }, [arrival]);

  const nameRef = useRef<HTMLInputElement>(null);
  const emailRef = useRef<HTMLInputElement>(null);
  const passwordRef = useRef<HTMLInputElement>(null);
  const sentRef = useRef<HTMLHeadingElement>(null);
  const captchaRef = useRef<HTMLDivElement>(null);
  /* Whether the next mode change was asked for here, which is when focus has to
     move: the control pressed has gone by the next frame. */
  const movedByUs = useRef(false);

  const isRegister = mode === "register";
  const isReset = mode === "reset";
  /* Signing in with a code asks for the address alone. */
  const byCode = mode === "signin" && method === "code";

  /* A fresh start for each mode; the email carries over, because it is the same person. */
  useEffect(() => {
    setPassword("");
    setReveal(false);
    setCapsLock(false);
    setSubmitted(false);
    setRefusal(null);
    setSentTo(null);
    setAwaiting(null);
    setCodeFor(null);
    if (!movedByUs.current && !autoFocus) return;
    movedByUs.current = false;
    const first = mode === "register" ? nameRef.current : email && mode === "signin" && passwordRef.current ? passwordRef.current : emailRef.current;
    window.setTimeout(() => first?.focus(), 30);
    // The email is read for where to land, not watched.
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [mode, autoFocus]);

  useEffect(() => {
    if (wait <= 0) return;
    const timer = window.setTimeout(() => setWait(seconds => seconds - 1), 1000);
    return () => window.clearTimeout(timer);
  }, [wait]);

  const go = (next: AuthMode) => {
    movedByUs.current = true;
    /* The line about a link is for the sign-in it arrived on. */
    if (arrival?.kind !== "reset") setArrival(null);
    onModeChange(next);
  };

  const settle = async (displayName: string | null, said?: string) => {
    await utils.auth.me.invalidate();
    toast.success(said ?? (displayName ? t("auth.welcomeName", { name: displayName.split(/\s+/)[0] }) : t("auth.signedIn")));
    setPassword("");
    onDone?.();
  };

  /*
   * Somebody who belongs on a portal, signed in on the shop: the portal opens
   * in a new tab, signed in by the pass the answer carried (`portalPass`), and
   * this tab stays the shop, signed in too. Opened before anything else is
   * awaited, while the press still lets a page open a tab; a browser that
   * refuses is offered a button, whose own press opens it.
   */
  const handOn = (portalTab: { side: PortalSide; url: string }): string | undefined => {
    if (openPortalTab(portalTab.url)) return t(`auth.portalOpened.${portalTab.side}`);
    toast(t("auth.portalBlocked"), {
      duration: 30_000,
      action: { label: t(`auth.portalOpen.${portalTab.side}`), onClick: () => void openPortalTab(portalTab.url) },
    });
    return undefined;
  };

  const resendCode = trpc.auth.resendCode.useMutation();
  const login = trpc.auth.login.useMutation({
    onSuccess: user => void settle(user.name, user.portal ? handOn(user.portal) : undefined),
    onError: (error, input) => {
      if (takeSecondStep(error)) return;
      /* The right password, and a code that never came back: a fresh code, and
         the step that takes it. The one it was first sent may be long expired. */
      if (error.message === "auth.emailNotConfirmed") {
        setAwaiting({ email: input.email, password: input.password, remember: input.remember !== false, from: "signin" });
        resendCode.mutate({ email: input.email });
        return;
      }
      setRefusal({ message: error.message, next: error.message === "auth.invalidCredentials" ? "reset" : undefined });
      if (error.message === "auth.invalidCredentials") { passwordRef.current?.focus(); passwordRef.current?.select(); }
    },
  });
  /* Google's box, when the server has it configured. Asked only on Create
     account, so nobody else fetches anything of Google's. */
  const signupOptions = trpc.auth.signupOptions.useQuery(undefined, { enabled: isRegister, staleTime: Infinity });
  const captchaKey = signupOptions.data?.captchaSiteKey ?? null;
  const register = trpc.auth.register.useMutation({
    onSuccess: (answer, input) => {
      if (answer.status === "verify") {
        setAwaiting({ email: answer.email, password: input.password, name: input.name, referral: input.referral, remember: true, from: "register" });
        return;
      }
      /* A project that confirms addresses itself made the account on the spot.
         Forgotten once used, so an invitation cannot ride along on a second
         account made from the same browser. */
      clearReferral();
      void settle(answer.user.name);
    },
    onError: error => setRefusal({ message: error.message, next: error.message === "auth.emailTaken" ? "signin" : undefined }),
    /* A tick is good once, sent or refused — forgotten here too, because the
       box may already have gone (the code step replaced it) and cannot say so. */
    onSettled: () => { setCaptcha(null); setCaptchaReset(count => count + 1); },
  });
  const reset = trpc.auth.requestPasswordReset.useMutation({
    onSuccess: (_answer, input) => { setSentTo(input.email); setWait(RESEND_WAIT_SECONDS); setRefusal(null); },
    onError: (error, input) => {
      /* The throttle counts every request whoever the address belongs to, and
         a request that never arrived says nothing about anybody, so both are
         said; any other failure reads as sent, because the reply must not
         vary by address (`saysEmailFailure`). */
      if (saysEmailFailure(error.message)) setRefusal({ message: error.message });
      else { setSentTo(input.email); setWait(RESEND_WAIT_SECONDS); }
    },
  });
  /* A one-time code: the same answer for an address with no account, so any
     failure but the throttle or no connection reads as sent (the reset's rule). */
  const codeStart = trpc.auth.codeStart.useMutation({
    onSuccess: answer => setCodeFor(answer.email),
    onError: (error, input) => {
      if (saysEmailFailure(error.message)) setRefusal({ message: error.message });
      else setCodeFor(input.email.trim().toLowerCase());
    },
  });
  /* Sign in with Apple, on the shop's own address only — a portal's accounts
     are ones a store or NetLet made — and only while the server says Apple is
     on in Supabase and the website has its Services ID. */
  const providers = trpc.auth.providers.useQuery(undefined, { enabled: !portal, staleTime: 5 * 60_000 });
  const appleClientId = portal || isReset ? null : providers.data?.apple.web ?? null;
  const googleClientId = portal || isReset ? null : providers.data?.google?.web ?? null;
  /* A phone sign-in, on the shop's own address and while it can text. */
  const phoneOffered = !portal && !isReset && providers.data?.phone === true;
  /* Apple and Google land the same way: a new account forgets the invitation
     it used, and somebody who belongs on a portal is handed on to it. */
  const providerAnswers = {
    onSuccess: (user: { name: string | null; created: boolean; portal: { side: PortalSide; url: string } | null }) => {
      if (user.created) clearReferral();
      void settle(user.name, user.portal ? handOn(user.portal) : undefined);
    },
    onError: (error: { message: string }) => {
      if (takeSecondStep(error)) return;
      setRefusal({
        message: error.message,
        next: (error.message === "auth.appleEmailTaken" || error.message === "auth.googleEmailTaken") && isRegister ? "signin" : undefined,
      });
    },
  };
  const apple = trpc.auth.appleSignIn.useMutation(providerAnswers);
  const google = trpc.auth.googleSignIn.useMutation(providerAnswers);
  const withApple = (proof: AppleProof) => {
    setRefusal(null);
    apple.mutate({ ...proof, remember: isRegister ? true : remember, referral: storedReferral(), portal: !PORTAL_SIDE });
  };
  const withGoogle = (proof: GoogleProof) => {
    setRefusal(null);
    google.mutate({ ...proof, remember: isRegister ? true : remember, referral: storedReferral(), portal: !PORTAL_SIDE });
  };
  const pending = login.isPending || register.isPending || reset.isPending || codeStart.isPending || apple.isPending || google.isPending;

  /* The heading, so what happened is the first thing read; the button pressed has gone. */
  useEffect(() => {
    if (sentTo) window.setTimeout(() => sentRef.current?.focus(), 30);
  }, [sentTo]);

  /* Read once: a code that arrives while the form is open belongs to the next visit. */
  const invited = useMemo(() => storedReferral(), []);
  const verdict = useMemo(() => checkPassword(password), [password]);
  /* Offered once typing pauses, and withdrawn as soon as it no longer applies. */
  useEffect(() => {
    const likely = isReset ? null : suggestEmail(email);
    if (!likely) { setSuggestion(null); return; }
    const timer = window.setTimeout(() => setSuggestion(likely), SUGGEST_AFTER_MS);
    return () => window.clearTimeout(timer);
  }, [email, isReset]);

  const trimmed = email.trim();
  const emailIssue: MessageKey | null = !trimmed ? "auth.emailRequired" : !EMAIL_SHAPE.test(trimmed) ? "auth.emailInvalid" : null;
  const passwordIssue: MessageKey | null = isReset || byCode
    ? null
    : !password
      ? "auth.passwordRequired"
      : isRegister && !verdict.acceptable ? "auth.passwordNeedsRules" : null;
  const captchaIssue: MessageKey | null = isRegister && captchaKey && !captcha ? "auth.captchaRequired" : null;
  /* Said once Submit has been pressed, and only for as long as it is true. */
  const showEmailIssue = submitted && emailIssue;
  const showPasswordIssue = submitted && passwordIssue;
  const showCaptchaIssue = submitted && captchaIssue;

  const submit = (event: React.FormEvent) => {
    event.preventDefault();
    setRefusal(null);
    setSubmitted(true);
    setSuggestion(isReset ? null : suggestEmail(email));
    if (emailIssue) { emailRef.current?.focus(); return; }
    if (passwordIssue) { passwordRef.current?.focus(); return; }
    /* Google's box is an iframe and cannot take focus from here; it is brought
       into view, with the sentence under it saying what it wants. */
    if (captchaIssue) { captchaRef.current?.scrollIntoView({ block: "center", behavior: "smooth" }); return; }
    /* The locale is sent and unused for now: Supabase composes the reset mail
       from a dashboard template. It is here for when those are translated. */
    if (isReset) reset.mutate({ email: trimmed, locale });
    else if (byCode) codeStart.mutate({ email: trimmed });
    else if (isRegister) register.mutate({ email: trimmed, password, name: name.trim() || undefined, referral: storedReferral(), captcha: captcha ?? undefined });
    /* On the shop, a sign-in by somebody who belongs on a portal is handed on
       to it; on a portal's own address there is nowhere further to go. */
    else login.mutate({ email: trimmed, password, remember, portal: !PORTAL_SIDE });
  };

  /* Caps Lock, read from any key pressed in the form, and kept when the box
     loses focus: it is still on, and taking the line away would move what is
     under it while somebody presses it. */
  const readCapsLock = (event: React.KeyboardEvent) => {
    if (event.getModifierState) setCapsLock(event.getModifierState("CapsLock"));
  };

  if (ticket) {
    return (
      <SecondStep
        ticket={ticket}
        Heading={Heading}
        headingId={headingId}
        onSignedIn={(user, said) => { onTicketDone(); setPassword(""); void settle(user.name, said ?? (user.portal ? handOn(user.portal) : undefined)); }}
        onBack={() => { onTicketDone(); go("signin"); }}
      />
    );
  }

  if (awaiting) {
    return (
      <CodeStep
        awaiting={awaiting}
        Heading={Heading}
        headingId={headingId}
        resending={resendCode.isPending}
        onDone={user => {
          if (awaiting.from === "register") clearReferral();
          setAwaiting(null);
          void settle(user.name);
        }}
        onDifferent={() => {
          setAwaiting(null);
          window.setTimeout(() => emailRef.current?.focus(), 30);
        }}
      />
    );
  }

  if (codeFor) {
    return (
      <SignInCode
        email={codeFor}
        remember={remember}
        Heading={Heading}
        headingId={headingId}
        onSignedIn={user => { setCodeFor(null); void settle(user.name, user.portal ? handOn(user.portal) : undefined); }}
        onUsePassword={() => {
          setCodeFor(null);
          choose("password");
          window.setTimeout(() => passwordRef.current?.focus(), 30);
        }}
        onDifferent={() => {
          setCodeFor(null);
          window.setTimeout(() => emailRef.current?.focus(), 30);
        }}
      />
    );
  }

  if (arrival?.kind === "reset") {
    return (
      <NewPassword
        arrival={arrival}
        Heading={Heading}
        headingId={headingId}
        onSignedIn={displayName => { setArrival(null); void settle(displayName); }}
        onVerify={(address, chosen) => {
          setArrival(null);
          setAwaiting({ email: address, password: chosen, remember: true, from: "signin" });
        }}
        onAskAgain={() => {
          setArrival(null);
          if (arrival.email) setEmail(arrival.email);
          go("reset");
        }}
        onBack={() => { setArrival(null); go("signin"); }}
      />
    );
  }

  if (byPhone) {
    return (
      <PhoneSignIn
        Heading={Heading}
        headingId={headingId}
        remember={isRegister ? true : remember}
        onSignedIn={(user, said) => void settle(user.name, said ?? (user.portal ? handOn(user.portal) : undefined))}
        onBack={() => setByPhone(false)}
      />
    );
  }

  if (isReset && sentTo) {
    return (
      <ResetSent
        email={sentTo}
        Heading={Heading}
        headingId={headingId}
        wait={wait}
        sending={reset.isPending}
        refusal={refusal?.message ?? null}
        headingRef={sentRef}
        onResend={() => { setRefusal(null); reset.mutate({ email: sentTo, locale }); }}
        onDifferent={() => { setRefusal(null); setSentTo(null); window.setTimeout(() => emailRef.current?.focus(), 30); }}
        onBack={() => go("signin")}
        onSignedIn={displayName => { setSentTo(null); void settle(displayName); }}
        onVerify={(address, chosen) => {
          setSentTo(null);
          setAwaiting({ email: address, password: chosen, remember: true, from: "signin" });
        }}
      />
    );
  }

  const describe = (...ids: (string | false | null | undefined)[]) => ids.filter(Boolean).join(" ") || undefined;
  const busyLabel: MessageKey = isReset ? "auth.sending" : isRegister ? "auth.sendingCode" : byCode ? "auth.sendingSignInCode" : "auth.signingIn";

  return (
    <div>
      {isReset ? <BackToSignIn onClick={() => go("signin")} /> : null}

      {arrival && mode === "signin" ? (
        <p
          role="status"
          className={`mb-5 flex items-start gap-2.5 rounded-xl border px-4 py-3 text-[14px] leading-5 ${
            arrival.kind === "confirmed" ? "border-[#cfe3d6] bg-[#e9f4ee] text-[#1f5e3a]" : "border-[#f0dcb0] bg-[#fdf6e7] text-[#8c5a12]"
          }`}
        >
          {arrival.kind === "confirmed"
            ? <CircleCheck className="mt-0.5 size-4 shrink-0" aria-hidden />
            : <CircleAlert className="mt-0.5 size-4 shrink-0" aria-hidden />}
          {t(arrival.kind === "confirmed" ? "auth.linkConfirmed" : "auth.linkExpired")}
        </p>
      ) : null}

      {/* One title for signing in and creating an account alike, so it holds
          still while the switch under it changes what the form asks for; a
          reset is its own page and says so. */}
      <Heading id={headingId} className={titleClass}>
        {t(isReset ? "auth.resetTitle" : portal ? `auth.portalTitle.${portal}` : "auth.welcome")}
      </Heading>
      {isReset
        ? <p className="mt-2 text-[15px] leading-6 text-[#536b8c]">{t("auth.resetNote")}</p>
        : portal
          ? <p className="mt-2 text-[15px] leading-6 text-[#536b8c]">{t(`auth.portalNote.${portal}`)}</p>
          : <ModeSwitch mode={mode} onChoose={go} />}

      {/* Somebody who followed a friend's link is told what it gets them, on
          the form where they are deciding whether to register at all (3.1.14). */}
      {isRegister && invited ? (
        <p className="mt-4 rounded-xl bg-[#f3f2ed] px-4 py-3 text-[13px] leading-5 text-[#3d5170]">
          {t("auth.referralInvited")}
        </p>
      ) : null}

      <form onSubmit={submit} onKeyDown={readCapsLock} onKeyUp={readCapsLock} noValidate className="mt-6 space-y-4">
        {isRegister ? (
          <div>
            <label htmlFor={id("name")} className={labelClass}>
              {t("auth.name")} <span className="font-normal text-[#536b8c]">{t("auth.optional")}</span>
            </label>
            <input
              id={id("name")}
              ref={nameRef}
              name="name"
              value={name}
              onChange={event => setName(event.target.value)}
              autoComplete="name"
              dir="auto"
              maxLength={255}
              className={`${inputClass} mt-1.5`}
            />
          </div>
        ) : null}

        <div>
          <label htmlFor={id("email")} className={labelClass}>{t("auth.email")}</label>
          <div className="relative mt-1.5">
          <FieldIcon><Mail className="size-[18px]" aria-hidden /></FieldIcon>
          <input
            id={id("email")}
            ref={emailRef}
            name="email"
            type="email"
            inputMode="email"
            dir="ltr"
            value={email}
            onChange={event => { setEmail(event.target.value); if (refusal?.next === "signin") setRefusal(null); }}
            autoComplete={mode === "signin" ? "username" : "email"}
            autoCapitalize="none"
            spellCheck={false}
            placeholder="name@example.com"
            maxLength={320}
            aria-invalid={showEmailIssue ? true : undefined}
            aria-describedby={describe(showEmailIssue && id("email-issue"), suggestion && id("email-suggest"))}
            /* Room for the envelope at the page's start: the box types left
               to right on either page, so on the Arabic page its start is the
               right, where its end would be. */
            className={`${inputClass} ps-11 rtl:ps-4 rtl:pe-11`}
          />
          </div>
          {showEmailIssue ? <Issue id={id("email-issue")}>{t(emailIssue)}</Issue> : null}
          {suggestion && !showEmailIssue ? (
            <EmailSuggestion
              id={id("email-suggest")}
              suggestion={suggestion}
              onTake={() => { setEmail(suggestion); emailRef.current?.focus(); }}
            />
          ) : null}
        </div>

        {mode === "signin" ? <MethodChoice method={method} onChoose={choose} /> : null}

        {!isReset && !byCode ? (
          <div>
            <label htmlFor={id("password")} className={labelClass}>{t("auth.password")}</label>
            <div className="relative mt-1.5">
              <FieldIcon><LockKeyhole className="size-[18px]" aria-hidden /></FieldIcon>
              <input
                id={id("password")}
                ref={passwordRef}
                name="password"
                type={reveal ? "text" : "password"}
                dir="ltr"
                value={password}
                onChange={event => setPassword(event.target.value)}
                autoComplete={isRegister ? "new-password" : "current-password"}
                maxLength={200}
                aria-invalid={showPasswordIssue ? true : undefined}
                aria-describedby={describe(
                  showPasswordIssue && id("password-issue"),
                  capsLock && id("caps"),
                  isRegister && id("rules"),
                )}
                /* Room for the lock at the page's start and the eye at its end.
                   The box types left to right on either page, so on the
                   Arabic page the two sides swap. */
                className={`${inputClass} ps-11 pe-12 rtl:ps-12 rtl:pe-11`}
              />
              <RevealButton shown={reveal} onToggle={() => setReveal(shown => !shown)} />
            </div>
            {capsLock ? (
              <p id={id("caps")} className="mt-2 flex items-center gap-1.5 text-[13px] font-semibold text-[#8c5a12]">
                <CircleAlert className="size-4 shrink-0" aria-hidden />{t("auth.capsLock")}
              </p>
            ) : null}
            {showPasswordIssue ? <Issue id={id("password-issue")}>{t(passwordIssue)}</Issue> : null}
            {isRegister ? <PasswordChecklist id={id("rules")} verdict={verdict} typed={password.length > 0} /> : null}
          </div>
        ) : null}

        {mode === "signin" ? (
          /* One row: the box somebody leaves ticked, and the way back in for
             somebody whose password was just refused, under the box they are
             looking at. */
          <div className="flex flex-wrap items-center justify-between gap-x-4 gap-y-1">
            <label className="flex min-h-11 cursor-pointer items-center gap-2.5 rounded-lg">
              <input
                type="checkbox"
                checked={remember}
                onChange={event => setRemember(event.target.checked)}
                className="size-[18px] shrink-0 cursor-pointer accent-[#0a285a]"
              />
              <span className="text-[14px] font-medium text-[#0a285a]">{t("auth.remember")}</span>
            </label>
            {byCode ? null : (
              <button
                type="button"
                onClick={() => go("reset")}
                className="min-h-11 rounded text-[14px] font-semibold text-[#0a285a] underline decoration-[#0a285a]/30 underline-offset-4 hover:decoration-[#0a285a]"
              >
                {t("auth.forgot")}
              </button>
            )}
          </div>
        ) : null}

        {refusal ? (
          <div role="alert" className={alertClass}>
            <CircleAlert className="mt-0.5 size-4 shrink-0" aria-hidden />
            <div>
              <p>{tError(refusal.message)}</p>
              <AdminElsewhere message={refusal.message} />
              {refusal.next ? (
                <button
                  type="button"
                  onClick={() => (refusal.next === "password" ? choose("password") : go(refusal.next as AuthMode))}
                  className="mt-1 rounded font-bold underline underline-offset-4"
                >
                  {t(refusal.next === "reset" ? "auth.resetInstead" : refusal.next === "password" ? "auth.usePasswordInstead" : "auth.signInInstead")}
                </button>
              ) : null}
            </div>
          </div>
        ) : null}

        {isRegister && captchaKey ? (
          <div ref={captchaRef}>
            <HumanCheck
              siteKey={captchaKey}
              onToken={setCaptcha}
              resetKey={captchaReset}
              issue={showCaptchaIssue ? t(captchaIssue) : null}
              issueId={id("captcha-issue")}
            />
          </div>
        ) : null}

        <div className={isReset ? "pt-1" : "pt-2"}>
          <button type="submit" disabled={pending} className={primaryClass}>
            {pending ? <LoaderCircle className="size-4 animate-spin" aria-hidden /> : null}
            {byCode && !pending ? <Mail className="size-[18px]" aria-hidden /> : null}
            {t(pending ? busyLabel : isReset ? "auth.resetSend" : isRegister ? "auth.continue" : byCode ? "auth.sendSignInCode" : "header.signIn")}
          </button>
        </div>
        {isRegister ? (
          /* What happens next, said once, quietly, where the press is. */
          <p className="text-center text-[13px] leading-5 text-[#536b8c] [text-wrap:balance]">{t("auth.codeWillBeSent")}</p>
        ) : null}
        {phoneOffered || appleClientId || googleClientId ? (
          <div className="space-y-3 pt-1">
            <div className="pb-1"><OrDivider /></div>
            {phoneOffered ? (
              <button
                type="button"
                onClick={() => { setRefusal(null); setByPhone(true); }}
                className="flex h-12 w-full items-center justify-center gap-2.5 rounded-xl border border-[#0a285a] bg-white px-5 text-[15px] font-semibold text-[#0a285a] transition hover:bg-[#f0f2f5]"
              >
                <Smartphone className="size-[18px] shrink-0" aria-hidden />
                <span>{t("auth.continueWithPhone")}</span>
              </button>
            ) : null}
            {appleClientId ? (
              <AppleButton
                clientId={appleClientId}
                busy={apple.isPending}
                onProof={withApple}
                onFailed={() => setRefusal({ message: "auth.appleWindowFailed" })}
              />
            ) : null}
            {googleClientId ? (
              <GoogleButton
                clientId={googleClientId}
                busy={google.isPending}
                onProof={withGoogle}
                onFailed={() => setRefusal({ message: "auth.googleWindowFailed" })}
              />
            ) : null}
          </div>
        ) : null}
        {isRegister ? (
          /* What agreeing means, for either button. */
          <div className="text-center text-[13px] leading-5 text-[#536b8c] [text-wrap:balance]">
            <AgreeLine />
          </div>
        ) : null}
      </form>
    </div>
  );
}

/** The reset's way back, at the top of every page of it. */
export function BackToSignIn({ onClick, label = "auth.resetBack" }: { onClick: () => void; label?: MessageKey }) {
  const { t } = useTranslation();
  return (
    <button
      type="button"
      onClick={onClick}
      className="-ms-1 mb-5 inline-flex min-h-11 items-center gap-1.5 rounded-lg px-1 text-[14px] font-semibold text-[#0a285a]"
    >
      <ArrowLeft className="size-4 rtl:-scale-x-100" aria-hidden />
      {t(label)}
    </button>
  );
}

/** The eye in a password box, the same in every one of them. */
function RevealButton({ shown, onToggle }: { shown: boolean; onToggle: () => void }) {
  const { t } = useTranslation();
  return (
    <button
      type="button"
      onClick={onToggle}
      aria-pressed={shown}
      aria-label={t(shown ? "auth.hidePassword" : "auth.showPassword")}
      title={t(shown ? "auth.hidePassword" : "auth.showPassword")}
      className="absolute end-1.5 top-1/2 grid size-10 -translate-y-1/2 place-items-center rounded-lg text-[#536b8c] hover:bg-[#0a285a]/[.06] hover:text-[#0a285a]"
    >
      {shown ? <EyeOff className="size-[18px]" aria-hidden /> : <Eye className="size-[18px]" aria-hidden />}
    </button>
  );
}

/**
 * "By continuing, you agree to NetLet's Terms of use and Privacy policy",
 * each a link — opened in a new tab, so reading them does not lose what was
 * typed in the form.
 */
function AgreeLine() {
  const { t } = useTranslation();
  const marker = "⁣";
  const [before, rest = ""] = t("auth.agreeTerms", { terms: marker, privacy: marker }).split(marker);
  const [between = "", after = ""] = rest.split(marker);
  const link = "font-semibold text-[#0a285a] underline decoration-[#0a285a]/30 underline-offset-4 hover:decoration-[#0a285a]";
  return (
    <p>
      {before}
      <a href={appPath("/terms")} target="_blank" rel="noopener" className={link}>{t("footer.terms")}</a>
      {between}
      <a href={appPath("/privacy")} target="_blank" rel="noopener" className={link}>{t("footer.privacy")}</a>
      {after}
    </p>
  );
}

/**
 * Sign in or create an account, as two halves of one switch under the title —
 * the way a phone's own apps open on it, and one press either way. It
 * replaced "New to NetLet? Create a NetLet account" at the form's foot, which
 * on a phone was two screens under the box somebody had just landed in. The
 * one chosen is a white pill on the grey track that slides to the other half
 * as it is pressed (a cut under reduced motion); pressing it again does
 * nothing.
 */
function ModeSwitch({ mode, onChoose }: { mode: AuthMode; onChoose: (mode: AuthMode) => void }) {
  const { t } = useTranslation();
  const choices = [
    { mode: "signin", label: t("header.signIn") },
    { mode: "register", label: t("auth.modeRegister") },
  ] as const;
  const second = mode === "register";
  return (
    <div role="group" aria-label={t("auth.modeSwitch")} className="relative mt-5 grid grid-cols-2 rounded-2xl bg-[#e9eff7] p-1">
      <span
        aria-hidden
        className={`absolute inset-y-1 start-1 w-[calc(50%-4px)] rounded-xl bg-white shadow-[0_1px_3px_rgba(10,40,90,.12),0_4px_12px_rgba(10,40,90,.06)] transition-transform duration-300 ease-[cubic-bezier(.2,.8,.2,1)] motion-reduce:transition-none ${
          second ? "translate-x-full rtl:-translate-x-full" : ""
        }`}
      />
      {choices.map(choice => {
        const on = mode === choice.mode;
        return (
          <button
            key={choice.mode}
            type="button"
            aria-pressed={on}
            onClick={() => { if (!on) { pressHaptic(); onChoose(choice.mode); } }}
            className={`relative flex h-11 min-w-0 items-center justify-center rounded-xl bg-transparent px-3 text-[15px] transition-colors duration-200 ${
              on ? "font-bold text-[#0a285a]" : "font-semibold text-[#3d5170] hover:text-[#0a285a]"
            }`}
          >
            <span className="truncate">{choice.label}</span>
          </button>
        );
      })}
    </div>
  );
}

/* Navy on focus, as every field in the shop is, and red while it holds a problem. */
/* A soft fill that turns white under the cursor's focus — a calm field that
   still reads as a field — with a navy ring on focus, as every field in the
   shop has, and red while it holds a problem. */
export const inputClass =
  "block h-[52px] w-full rounded-[14px] border border-[#d6dfeb] bg-[#f5f8fc] px-4 text-[16px] text-[#0a285a] outline-none transition placeholder:text-[#7d8ea6] hover:border-[#b4c3d6] focus:border-[#0a285a] focus:bg-white focus:ring-4 focus:ring-[#0a285a]/10 aria-[invalid=true]:border-[#b3261e] aria-[invalid=true]:bg-white aria-[invalid=true]:focus:ring-[#b3261e]/15";
export const labelClass = "block text-[14px] font-semibold text-[#0a285a]";
export const titleClass = "text-[26px] font-extrabold leading-tight tracking-[-0.01em] text-[#0a285a] outline-none sm:text-[28px]";
export const primaryClass =
  "flex h-[52px] w-full items-center justify-center gap-2 rounded-[14px] bg-[#0a285a] px-5 text-[15px] font-bold text-white shadow-[0_8px_20px_rgba(10,40,90,.16)] transition hover:bg-[#0d3372] disabled:cursor-wait disabled:opacity-80";
export const alertClass = "flex items-start gap-2.5 rounded-xl border border-[#f2c4b9] bg-[#fdeceb] px-4 py-3 text-[14px] leading-5 text-[#8c2f22]";
export const linkClass = "rounded font-semibold text-[#0a285a] underline decoration-[#0a285a]/30 underline-offset-4 hover:decoration-[#0a285a] disabled:cursor-default disabled:text-[#536b8c] disabled:no-underline";

/** An icon at a field's start, under the text, never a press of its own. */
function FieldIcon({ children }: { children: React.ReactNode }) {
  return (
    <span className="pointer-events-none absolute start-3.5 top-1/2 -translate-y-1/2 text-[#6b7f9c]" aria-hidden>
      {children}
    </span>
  );
}

/**
 * Password or one-time code, chosen under the email box (on the owner's word:
 * "two options for signing in … I want there to be tools for the user to
 * choose from"). Two radio buttons drawn as tiles — real radios, so the arrow
 * keys move between them and a screen reader hears one choice of two — each
 * with its own soft colour: the password's the pale sky of the navy, the
 * code's the pale peach of the orange. The code's line says what happens
 * next, so nobody wonders where their password box went.
 */
function MethodChoice({ method, onChoose }: { method: SignInMethod; onChoose: (method: SignInMethod) => void }) {
  const { t } = useTranslation();
  const name = useId();
  const choices = [
    { value: "password", Icon: KeyRound, label: "auth.methodPassword", tint: "bg-[#e3ecf8] text-[#0a285a]" },
    { value: "code", Icon: Mail, label: "auth.methodCode", tint: "bg-[#fde9de] text-[#a44a2b]" },
  ] as const;
  return (
    <fieldset>
      <legend className={labelClass}>{t("auth.methodLabel")}</legend>
      <div className="mt-1.5 grid grid-cols-2 gap-2.5">
        {choices.map(({ value, Icon, label, tint }) => {
          const on = method === value;
          return (
            <label
              key={value}
              className={`relative flex min-h-[60px] cursor-pointer items-center gap-2.5 rounded-[14px] border px-3 py-2.5 transition has-[:focus-visible]:ring-4 has-[:focus-visible]:ring-[#0a285a]/20 ${
                on ? "border-[#0a285a] bg-[#f3f7fc] shadow-[inset_0_0_0_1px_#0a285a]" : "border-[#d6dfeb] bg-white hover:border-[#b4c3d6] hover:bg-[#f0f2f5]"
              }`}
            >
              <input
                type="radio"
                name={name}
                value={value}
                checked={on}
                onChange={() => { pressHaptic(); onChoose(value); }}
                className="sr-only"
              />
              <span className={`grid size-9 shrink-0 place-items-center rounded-full ${tint}`}>
                <Icon className="size-[18px]" aria-hidden />
              </span>
              <span className="min-w-0 text-[14px] font-semibold leading-5 text-[#0a285a]">{t(label)}</span>
              {on ? (
                <span className="absolute -end-1.5 -top-1.5 grid size-5 place-items-center rounded-full bg-[#0a285a] text-white ring-2 ring-white" aria-hidden>
                  <Check className="size-3" strokeWidth={3} />
                </span>
              ) : null}
            </label>
          );
        })}
      </div>
      {method === "code" ? (
        <p className="mt-2 text-[13px] leading-5 text-[#536b8c]">{t("auth.methodCodeNote")}</p>
      ) : null}
    </fieldset>
  );
}

export function Issue({ id, children }: { id: string; children: React.ReactNode }) {
  return (
    <p id={id} className="mt-2 flex items-start gap-1.5 text-[13px] font-semibold leading-5 text-[#a3261c]">
      <CircleAlert className="mt-0.5 size-4 shrink-0" aria-hidden />
      <span>{children}</span>
    </p>
  );
}

/**
 * The likely address, offered as one press. The whole line is the button, so
 * it is one target to hit; the address inside it keeps its own direction on
 * the Arabic page.
 */
function EmailSuggestion({ id, suggestion, onTake }: { id: string; suggestion: string; onTake: () => void }) {
  const { t } = useTranslation();
  const marker = "⁣";
  const [before, after = ""] = t("auth.didYouMean", { email: marker }).split(marker);
  return (
    <p id={id} className="mt-2 text-[13px] leading-5 text-[#3d5170]">
      <button type="button" onClick={onTake} className="rounded text-start">
        {before}
        <bdi dir="ltr" className="font-bold text-[#0a285a] underline underline-offset-4">{suggestion}</bdi>
        {after}
      </button>
    </p>
  );
}

/**
 * What the password needs, from the start rather than after a refusal: the
 * two rules that block, as two ticks in one line, and once something is typed
 * a thin bar with its strength in a word. Nothing else — the case, number and
 * symbol advice that used to follow was a second list under the first, and
 * the bar already says how strong it is. The account page's new password and
 * the reset's draw the same one, so the three say the same thing.
 */
export function PasswordChecklist({ id, verdict, typed }: { id: string; verdict: ReturnType<typeof checkPassword>; typed: boolean }) {
  const { t } = useTranslation();
  const met = (rule: PasswordRule) => typed && !verdict.unmet.includes(rule);
  return (
    <div className="mt-2.5">
      {typed ? (
        <div className="mb-2 flex items-center gap-3">
          <div
            className="flex flex-1 gap-1"
            role="meter"
            aria-valuenow={verdict.score}
            aria-valuemin={0}
            aria-valuemax={4}
            aria-valuetext={t(BAND_LABEL[verdict.band])}
            aria-label={t("auth.strength")}
          >
            {[0, 1, 2, 3].map(segment => (
              <span
                key={segment}
                className="h-1 flex-1 rounded-full transition-colors"
                style={{ background: segment < Math.max(verdict.score, 1) ? BAND_FILL[verdict.band] : "#e3e7ee" }}
              />
            ))}
          </div>
          <span className="min-w-12 text-end text-[12px] font-bold text-[#0a285a]">{t(BAND_LABEL[verdict.band])}</span>
        </div>
      ) : null}
      {/* What the box is described by: the two rules that block. */}
      <div id={id}>
        <p className="sr-only">{t("auth.requirements")}</p>
        <ul className="flex flex-wrap gap-x-4 gap-y-1">
          {REQUIRED.map(item => {
            const done = met(item.rule);
            const failed = typed && item.rule === "notCommon" && !done;
            return (
              <li key={item.rule} className={`flex items-center gap-1.5 text-[13px] leading-5 ${done ? "text-[#1f5e3a]" : failed ? "text-[#a3261c]" : "text-[#536b8c]"}`}>
                <span className={`grid size-4 shrink-0 place-items-center rounded-full transition-colors ${done ? "bg-[#2f7d4f] text-white" : failed ? "bg-[#a3261c] text-white" : "border border-[#b6c2d2]"}`} aria-hidden>
                  {done ? <Check className="size-3" strokeWidth={3} /> : failed ? <span className="text-[10px] font-bold leading-none">!</span> : null}
                </span>
                <span>
                  {t(item.label)}
                  <span className="sr-only"> — {t(done ? "auth.ruleMet" : "auth.ruleNotMet")}</span>
                </span>
              </li>
            );
          })}
        </ul>
      </div>
    </div>
  );
}

/**
 * The end of a reset: the link in the mail has been opened, and Supabase has
 * handed back a token for the account (`lib/emailReturn.ts`). The new password
 * is held to the floor every new password is, with the same checklist; saving
 * it signs in. A link that had expired by the time Save was pressed offers a
 * new one, keeping the address, and a sign-up whose code never came back goes
 * to the code step from here too (`auth.completeReset` says why).
 */
function NewPassword({ arrival, Heading, headingId, onSignedIn, onVerify, onAskAgain, onBack }: {
  arrival: Extract<EmailReturn, { kind: "reset" }>;
  Heading: "h1" | "h2";
  headingId: string;
  onSignedIn: (displayName: string | null) => void;
  onVerify: (email: string, password: string) => void;
  onAskAgain: () => void;
  onBack: () => void;
}) {
  const { t, tError } = useTranslation();
  const ownId = useId();
  const id = (part: string) => `${ownId}-${part}`;
  const [password, setPassword] = useState("");
  const [again, setAgain] = useState("");
  const [reveal, setReveal] = useState(false);
  const [submitted, setSubmitted] = useState(false);
  const [refusal, setRefusal] = useState<string | null>(null);
  const input = useRef<HTMLInputElement>(null);
  const againInput = useRef<HTMLInputElement>(null);
  const verdict = useMemo(() => checkPassword(password), [password]);

  const takeSecondStep = useTakeSecondStep();
  const complete = trpc.auth.completeReset.useMutation({
    onSuccess: answer => (answer.status === "signedIn" ? onSignedIn(answer.user.name) : onVerify(answer.email, password)),
    onError: error => {
      if (takeSecondStep(error)) return;
      setRefusal(error.message);
      input.current?.focus();
    },
  });

  useEffect(() => {
    window.setTimeout(() => input.current?.focus(), 30);
  }, []);

  const issue: MessageKey | null = !password ? "auth.passwordRequired" : !verdict.acceptable ? "auth.passwordNeedsRules" : null;
  const showIssue = submitted && issue;
  const againIssue: MessageKey | null = issue ? null : passwordAgainProblem(password, again);
  const showAgain = submitted && againIssue;
  const expired = refusal === "auth.resetLinkExpired";
  const marker = "⁣";
  const [before, after = ""] = t("auth.newPasswordFor", { email: marker }).split(marker);

  const submit = (event: React.FormEvent) => {
    event.preventDefault();
    setRefusal(null);
    setSubmitted(true);
    if (issue) { input.current?.focus(); return; }
    if (againIssue) { againInput.current?.focus(); return; }
    complete.mutate({ token: arrival.token, password });
  };

  return (
    <div>
      <BackToSignIn onClick={onBack} />
      <Heading id={headingId} className={titleClass}>
        {t("auth.newPasswordTitle")}
      </Heading>
      <p className="mt-2 text-[15px] leading-6 text-[#536b8c]">
        {arrival.email ? <>{before}<bdi dir="ltr" className="font-bold text-[#0a285a]">{arrival.email}</bdi>{after}</> : t("auth.newPasswordNote")}
      </p>

      <form onSubmit={submit} noValidate className="mt-6 space-y-4">
        {/* So a password manager files the new password under the right account. */}
        {arrival.email ? <input type="email" name="email" autoComplete="username" value={arrival.email} readOnly hidden /> : null}
        <div>
          <label htmlFor={id("password")} className={labelClass}>{t("account.newPassword")}</label>
          <div className="relative mt-1.5">
            <input
              id={id("password")}
              ref={input}
              name="new-password"
              type={reveal ? "text" : "password"}
              dir="ltr"
              value={password}
              onChange={event => { setPassword(event.target.value); if (refusal && !expired) setRefusal(null); }}
              autoComplete="new-password"
              maxLength={200}
              aria-invalid={showIssue || (refusal && !expired) ? true : undefined}
              aria-describedby={[showIssue && id("issue"), id("rules")].filter(Boolean).join(" ")}
              className={`${inputClass} pe-12 rtl:pe-4 rtl:ps-12`}
            />
            <RevealButton shown={reveal} onToggle={() => setReveal(shown => !shown)} />
          </div>
          {showIssue ? <Issue id={id("issue")}>{t(issue)}</Issue> : null}
          <PasswordChecklist id={id("rules")} verdict={verdict} typed={password.length > 0} />
        </div>

        <div>
          <label htmlFor={id("again")} className={labelClass}>{t("auth.passwordAgainLabel")}</label>
          <input
            id={id("again")}
            ref={againInput}
            name="new-password-again"
            type={reveal ? "text" : "password"}
            dir="ltr"
            value={again}
            onChange={event => setAgain(event.target.value)}
            autoComplete="new-password"
            maxLength={200}
            aria-invalid={showAgain ? true : undefined}
            aria-describedby={showAgain ? id("again-issue") : undefined}
            className={`${inputClass} mt-1.5`}
          />
          {showAgain ? <Issue id={id("again-issue")}>{t(againIssue)}</Issue> : null}
        </div>

        {refusal ? (
          <div role="alert" className={alertClass}>
            <CircleAlert className="mt-0.5 size-4 shrink-0" aria-hidden />
            <div>
              <p>{tError(refusal)}</p>
              <AdminElsewhere message={refusal} />
              {expired ? (
                <button type="button" onClick={onAskAgain} className="mt-1 rounded font-bold underline underline-offset-4">
                  {t("auth.resetAskAgain")}
                </button>
              ) : null}
            </div>
          </div>
        ) : null}

        <button type="submit" disabled={complete.isPending || expired} className={`${primaryClass} disabled:cursor-not-allowed`}>
          {complete.isPending ? <LoaderCircle className="size-4 animate-spin" aria-hidden /> : null}
          {t(complete.isPending ? "auth.signingIn" : "auth.newPasswordSave")}
        </button>
      </form>
    </div>
  );
}

/**
 * Where a reset ends: what happened, to which address, the code and a new
 * password on the same screen (`ResetByCode`, on the owner's word), and the
 * two things somebody waiting for a mail does next — send it again, or fix the
 * address. "Send again" waits half a minute, which is about how long a mail
 * takes. The link in the same mail still works for anybody who opens it instead.
 */
export function ResetSent({ email, Heading, headingId, wait, sending, refusal = null, headingRef, onResend, onDifferent, onBack, onSignedIn, onVerify }: {
  email: string;
  Heading: "h1" | "h2";
  headingId: string;
  wait: number;
  sending: boolean;
  /** "Send it again" refused — the throttle, or no connection. This page drew
      no refusal, so a refused resend changed nothing and said nothing. */
  refusal?: string | null;
  headingRef: React.RefObject<HTMLHeadingElement | null>;
  onResend: () => void;
  onDifferent: () => void;
  onBack: () => void;
  onSignedIn: (displayName: string | null) => void;
  onVerify: (email: string, password: string) => void;
}) {
  const { t, tError } = useTranslation();
  const marker = "\u2063";
  const [before, after = ""] = t("auth.resetSentBody", { email: marker }).split(marker);
  return (
    <div>
      <BackToSignIn onClick={onBack} />
      <MailTile />
      <Heading ref={headingRef} id={headingId} tabIndex={-1} className={`mt-5 ${titleClass}`}>
        {t("auth.resetSentTitle")}
      </Heading>
      <p className="mt-2 text-[15px] leading-6 text-[#3d5170]">
        {before}<bdi dir="ltr" className="font-bold text-[#0a285a]">{email}</bdi>{after}
      </p>

      <div className="mt-6">
        <ResetByCode email={email} onSignedIn={onSignedIn} onVerify={onVerify} autoFocus={false} />
      </div>
      {refusal ? (
        <div role="alert" className={`mt-6 ${alertClass}`}>
          <CircleAlert className="mt-0.5 size-4 shrink-0" aria-hidden />
          <p>{tError(refusal)}</p>
        </div>
      ) : null}
      <NotArrived
        resendLabel={sending ? t("auth.sending") : wait > 0 ? t("auth.resendIn", { seconds: wait }) : t("auth.resend")}
        resendDisabled={wait > 0 || sending}
        onResend={onResend}
        onDifferent={onDifferent}
      />
    </div>
  );
}

/** The envelope over a "check your email" page, quiet and the same on both. */
/**
 * Two-step sign-in's second step (`services/twoStep.ts`): the code from the
 * account's authenticator app, sent by itself on the sixth digit, or one of
 * its backup codes. A wrong code is said under the boxes; five refuse even the
 * right one for a quarter of an hour; a ticket past its five minutes goes
 * back to the sign-in.
 */
function SecondStep({ ticket, Heading, headingId, onSignedIn, onBack }: {
  ticket: string;
  Heading: "h1" | "h2";
  headingId: string;
  onSignedIn: (user: { name: string | null; portal: { side: PortalSide; url: string } | null }, said?: string) => void;
  onBack: () => void;
}) {
  const { t, tError } = useTranslation();
  const ownId = useId();
  const [backup, setBackup] = useState(false);
  const [code, setCode] = useState("");
  const [typed, setTyped] = useState("");
  const [submitted, setSubmitted] = useState(false);
  const [refusal, setRefusal] = useState<string | null>(null);
  const input = useRef<HTMLInputElement>(null);
  const lastTried = useRef<string | null>(null);

  const verify = trpc.auth.twoStepVerify.useMutation({
    onSuccess: user => onSignedIn(user, user.usedBackupCode ? t("twoStep.backupUsed") : undefined),
    onError: error => {
      setRefusal(error.message);
      if (error.message === "auth.twoStepExpired") return;
      input.current?.focus();
      input.current?.select();
    },
  });
  useEffect(() => { window.setTimeout(() => input.current?.focus(), 30); }, [backup]);

  const send = (value: string) => {
    lastTried.current = value;
    setRefusal(null);
    verify.mutate({ ticket, code: value });
  };
  const change = (raw: string) => {
    const next = normaliseCode(raw);
    setCode(next);
    if (refusal === "auth.twoStepWrongCode") setRefusal(null);
    if (isCodeShaped(next) && next !== lastTried.current && !verify.isPending) send(next);
  };
  const submit = (event: React.FormEvent) => {
    event.preventDefault();
    setSubmitted(true);
    if (backup) {
      if (!typed.trim()) { input.current?.focus(); return; }
      send(typed.trim());
      return;
    }
    if (!isCodeShaped(code)) { input.current?.focus(); return; }
    send(code);
  };

  const issue: MessageKey | null = !submitted ? null
    : backup ? (!typed.trim() ? "twoStep.backupRequired" : null)
    : !code ? "auth.codeRequired" : !isCodeShaped(code) ? "auth.codeShape" : null;
  const expired = refusal === "auth.twoStepExpired";

  return (
    <div>
      <span className="grid size-12 place-items-center rounded-2xl bg-[#eef2f8] text-[#0a285a]">
        <ShieldCheck className="size-6" aria-hidden />
      </span>
      <Heading id={headingId} className={`mt-5 ${titleClass}`}>{t("twoStep.stepTitle")}</Heading>
      <p id={`${ownId}-body`} className="mt-2 text-[15px] leading-6 text-[#3d5170]">
        {t(backup ? "twoStep.backupBody" : "twoStep.stepBody")}
      </p>

      <form onSubmit={submit} noValidate className="mt-6">
        {backup ? (
          <>
            <label htmlFor={`${ownId}-code`} className={labelClass}>{t("twoStep.backupLabel")}</label>
            <input
              id={`${ownId}-code`}
              ref={input}
              dir="ltr"
              autoComplete="one-time-code"
              autoCapitalize="characters"
              spellCheck={false}
              maxLength={20}
              value={typed}
              onChange={event => { setTyped(event.target.value); if (refusal === "auth.twoStepWrongCode") setRefusal(null); }}
              aria-invalid={Boolean(issue) || refusal === "auth.twoStepWrongCode"}
              aria-describedby={[`${ownId}-body`, issue && `${ownId}-issue`].filter(Boolean).join(" ")}
              className={`mt-1.5 ${inputClass} font-mono tracking-[0.12em]`}
            />
          </>
        ) : (
          <>
            <label htmlFor={`${ownId}-code`} className="sr-only">{t("twoStep.codeLabel")}</label>
            <CodeBoxes
              id={`${ownId}-code`}
              inputRef={input}
              value={code}
              onChange={change}
              invalid={Boolean(issue) || refusal === "auth.twoStepWrongCode"}
              describedBy={[`${ownId}-body`, issue && `${ownId}-issue`].filter(Boolean).join(" ")}
            />
          </>
        )}
        {issue ? <Issue id={`${ownId}-issue`}>{t(issue)}</Issue> : null}

        {refusal ? (
          <div role="alert" className={`mt-4 ${alertClass}`}>
            <CircleAlert className="mt-0.5 size-4 shrink-0" aria-hidden />
            <p>{tError(refusal)}</p>
          </div>
        ) : null}

        {expired ? (
          <button type="button" onClick={onBack} className={`mt-5 ${primaryClass}`}>{t("twoStep.signInAgain")}</button>
        ) : (
          <button type="submit" disabled={verify.isPending} className={`mt-5 ${primaryClass}`}>
            {verify.isPending ? <LoaderCircle className="size-4 animate-spin" aria-hidden /> : null}
            {t(verify.isPending ? "auth.verifying" : "twoStep.verify")}
          </button>
        )}
      </form>

      <div className="mt-5 flex flex-wrap items-center justify-between gap-x-4 gap-y-2 text-[14px]">
        <button
          type="button"
          onClick={() => { setBackup(value => !value); setSubmitted(false); setRefusal(null); setCode(""); setTyped(""); lastTried.current = null; }}
          className={`min-h-11 ${linkClass}`}
        >
          {t(backup ? "twoStep.useApp" : "twoStep.useBackup")}
        </button>
        <button type="button" onClick={onBack} className={`min-h-11 ${linkClass}`}>{t("auth.resetBack")}</button>
      </div>
    </div>
  );
}

export function MailTile() {
  return (
    <span className="grid size-12 place-items-center rounded-2xl bg-[#eef2f8] text-[#0a285a]">
      <MailCheck className="size-6" aria-hidden />
    </span>
  );
}

/**
 * Under a code that has not come: where to look, then the two ways on —
 * another one, or a different address — on one line.
 */
export function NotArrived({ resendLabel, resendDisabled, onResend, onDifferent }: {
  resendLabel: string;
  resendDisabled: boolean;
  onResend: () => void;
  onDifferent: () => void;
}) {
  const { t } = useTranslation();
  /* A second "Send it again" in the same moment sent a second code. */
  const gate = usePressGate();
  return (
    <div className="mt-6 border-t border-[#ebe9e1] pt-5 text-[14px]">
      <p className="leading-6 text-[#536b8c]">{t("auth.codeTip")}</p>
      <div className="mt-2 flex flex-wrap items-center gap-x-5 gap-y-1">
        <button type="button" onClick={() => { if (gate(resendDisabled)) onResend(); }} disabled={resendDisabled} className={`min-h-11 ${linkClass}`}>
          {resendLabel}
        </button>
        <button type="button" onClick={onDifferent} className={`min-h-11 ${linkClass}`}>
          {t("auth.differentEmail")}
        </button>
      </div>
    </div>
  );
}

/**
 * The code step: six boxes, one field.
 *
 * **It is one input drawn as six boxes**, not six inputs. Six inputs is six
 * stops for a keyboard and a screen reader, a paste that lands one digit in the
 * first box, and a phone's "from Messages/Mail" suggestion that fills nothing;
 * one field with `autocomplete="one-time-code"` takes all of those whole. The
 * boxes are a picture of its value, and the field lies over them, transparent,
 * so a press anywhere on them is a press in it.
 *
 * Six digits submit on their own — the last one typed is the moment the
 * shopper is done — once per code, so a refused one is not sent again until it
 * changes. "Send a new code" waits a minute, which is Supabase's own interval
 * between mails to one address.
 */
function CodeStep({ awaiting, Heading, headingId, resending, onDone, onDifferent }: {
  awaiting: AwaitingCode;
  Heading: "h1" | "h2";
  headingId: string;
  resending: boolean;
  onDone: (user: { name: string | null }) => void;
  onDifferent: () => void;
}) {
  const { t, tError } = useTranslation();
  const ownId = useId();
  const [code, setCode] = useState("");
  const [submitted, setSubmitted] = useState(false);
  const [refusal, setRefusal] = useState<string | null>(null);
  const [wait, setWait] = useState(CODE_RESEND_SECONDS);
  const [resentTo, setResentTo] = useState<string | null>(null);
  const input = useRef<HTMLInputElement>(null);
  const lastTried = useRef<string | null>(null);

  const verify = trpc.auth.verifyEmail.useMutation({
    onSuccess: user => onDone(user),
    onError: error => {
      setRefusal(error.message);
      input.current?.focus();
      input.current?.select();
    },
  });
  const resend = trpc.auth.resendCode.useMutation({
    onSuccess: () => { setWait(CODE_RESEND_SECONDS); setResentTo(awaiting.email); setRefusal(null); },
    onError: error => setRefusal(error.message),
  });

  useEffect(() => {
    window.setTimeout(() => input.current?.focus(), 30);
  }, []);

  useEffect(() => {
    if (wait <= 0) return;
    const timer = window.setTimeout(() => setWait(seconds => seconds - 1), 1000);
    return () => window.clearTimeout(timer);
  }, [wait]);

  const send = (value: string) => {
    lastTried.current = value;
    setRefusal(null);
    verify.mutate({
      email: awaiting.email,
      password: awaiting.password,
      code: value,
      name: awaiting.name,
      referral: awaiting.referral,
      remember: awaiting.remember,
    });
  };

  const change = (raw: string) => {
    const next = normaliseCode(raw);
    setCode(next);
    if (refusal === "auth.codeWrong" || refusal === "auth.codeShape") setRefusal(null);
    if (isCodeShaped(next) && next !== lastTried.current && !verify.isPending) send(next);
  };

  const submit = (event: React.FormEvent) => {
    event.preventDefault();
    setSubmitted(true);
    if (!isCodeShaped(code)) { input.current?.focus(); return; }
    send(code);
  };

  const issue = submitted && !code ? "auth.codeRequired" : submitted && !isCodeShaped(code) ? "auth.codeShape" : null;
  const invalid = Boolean(issue) || refusal === "auth.codeWrong";
  const marker = "\u2063";
  const [before, after = ""] = t(awaiting.from === "register" ? "auth.verifyBody" : "auth.verifyBodySignIn", { email: marker }).split(marker);

  return (
    <div>
      <MailTile />
      <Heading id={headingId} className={`mt-5 ${titleClass}`}>
        {t("auth.verifyTitle")}
      </Heading>
      <p id={`${ownId}-body`} className="mt-2 text-[15px] leading-6 text-[#3d5170]">
        {before}<bdi dir="ltr" className="font-bold text-[#0a285a]">{awaiting.email}</bdi>{after}
      </p>

      <form onSubmit={submit} noValidate className="mt-6">
        {/* The sentence above says what goes in the boxes; the label is for
            a screen reader, which hears the boxes as one field. */}
        <label htmlFor={`${ownId}-code`} className="sr-only">{t("auth.codeLabel")}</label>
        <CodeBoxes
          id={`${ownId}-code`}
          inputRef={input}
          value={code}
          onChange={change}
          invalid={invalid}
          describedBy={[`${ownId}-body`, issue && `${ownId}-issue`].filter(Boolean).join(" ")}
        />
        {issue ? <Issue id={`${ownId}-issue`}>{t(issue)}</Issue> : null}

        {refusal && refusal !== "auth.codeShape" ? (
          <div role="alert" className={`mt-4 ${alertClass}`}>
            <CircleAlert className="mt-0.5 size-4 shrink-0" aria-hidden />
            <div>
              <p>{tError(refusal)}</p>
              <AdminElsewhere message={refusal} />
            </div>
          </div>
        ) : null}
        {resentTo && !refusal ? (
          <p role="status" className="mt-4 flex items-start gap-2 rounded-xl bg-[#e9f4ee] px-4 py-3 text-[14px] leading-5 text-[#1f5e3a]">
            <Check className="mt-0.5 size-4 shrink-0" aria-hidden />
            {t("auth.codeResent", { email: resentTo })}
          </p>
        ) : null}

        <button type="submit" disabled={verify.isPending} className={`mt-5 ${primaryClass}`}>
          {verify.isPending ? <LoaderCircle className="size-4 animate-spin" aria-hidden /> : null}
          {t(verify.isPending ? "auth.verifying" : awaiting.from === "register" ? "auth.verifyCreate" : "auth.verifySignIn")}
        </button>
      </form>

      <NotArrived
        resendLabel={resend.isPending || resending ? t("auth.sending") : wait > 0 ? t("auth.resendCodeIn", { seconds: wait }) : t("auth.resendCode")}
        resendDisabled={wait > 0 || resend.isPending || resending}
        onResend={() => resend.mutate({ email: awaiting.email })}
        onDifferent={onDifferent}
      />
    </div>
  );
}

/**
 * The six-digit code as six boxes over one field — one field so a paste, a
 * phone's one-time-code suggestion and a screen reader each take it whole —
 * read left to right on either page, since it is a number, not a sentence.
 * The sign-up's code step and the reset's draw the same one.
 */
export function CodeBoxes({ id, inputRef, value, onChange, invalid, describedBy }: {
  id: string;
  inputRef?: React.Ref<HTMLInputElement>;
  value: string;
  onChange: (raw: string) => void;
  invalid: boolean;
  describedBy?: string;
}) {
  const [focused, setFocused] = useState(false);
  const active = Math.min(value.length, CODE_LENGTH - 1);
  return (
    <div className="relative mt-2 [direction:ltr]">
      <div className="grid grid-cols-6 gap-2" aria-hidden>
        {Array.from({ length: CODE_LENGTH }, (_, index) => {
          const here = focused && index === active;
          return (
            <span
              key={index}
              className={`grid h-14 place-items-center rounded-[14px] border text-[24px] font-bold tabular-nums text-[#0a285a] transition ${
                here
                  ? "border-[#0a285a] bg-white ring-4 ring-[#0a285a]/10"
                  : invalid
                    ? "border-[#b3261e] bg-white"
                    : value[index] ? "border-[#9fb0c6] bg-white" : "border-[#d6dfeb] bg-[#f5f8fc]"
              }`}
            >
              {value[index] ?? (here ? <span className="h-6 w-px animate-pulse bg-[#0a285a]" /> : "")}
            </span>
          );
        })}
      </div>
      <input
        id={id}
        ref={inputRef}
        name="code"
        dir="ltr"
        value={value}
        onChange={event => onChange(event.target.value)}
        onFocus={() => setFocused(true)}
        onBlur={() => setFocused(false)}
        inputMode="numeric"
        autoComplete="one-time-code"
        pattern="[0-9]*"
        maxLength={32}
        spellCheck={false}
        aria-invalid={invalid ? true : undefined}
        aria-describedby={describedBy || undefined}
        className="absolute inset-0 h-full w-full cursor-text rounded-xl bg-transparent text-transparent caret-transparent outline-none selection:bg-transparent selection:text-transparent"
      />
    </div>
  );
}
