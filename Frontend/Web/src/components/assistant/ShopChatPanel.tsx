/**
 * The shop assistant's conversation: the whole screen on a phone, a card in
 * the end corner on a wide screen. Fetched the first time the button is
 * pressed and kept mounted after, hidden while closed, and kept for the tab
 * (`useAIChat`'s `persist`), so the conversation survives closing it, moving
 * between pages and a reload.
 *
 * **It wears the header's liquid glass, on the owner's word** — the same
 * layers (`.glass-bar-surface`, a blur under a tint and a rim) at the search
 * panel's even 70% (`.glass-panel`), so the page shows through it blurred.
 * The layers sit inside the panel behind its contents, never as a filter on
 * the panel, and the panel's entrance moves it by a transform and fades only
 * its contents: a fade on the surface would make it a backdrop root and turn
 * the blur to plain white while it played. **Everything with words on it is
 * a plate of white** — every answer, every starter, the box — except the
 * title and the lines beside it, which are navy and a dark slate, 4.5:1 or
 * better over the darkest thing that passes beneath (the navy Deals band).
 *
 * **On a phone it is a sheet over the dimmed page, sized to what the keyboard
 * leaves.** A keyboard covers the screen without shrinking the layout, so a
 * sheet sized to the screen put its own box under the keys; it follows the
 * visual viewport instead, the search sheet's rule, and gives up the gap
 * above it while the keyboard is up. It rises from the foot of the screen,
 * and goes back down on Close, on a press on the dim, or on a drag down from
 * its top — the handle says it can. There it is a modal (`useOverlay`:
 * Escape, focus back, the page held still); a wide screen's card leaves the
 * page usable beside it, closes on Escape from inside it, hands focus back to
 * the button, and can be made larger for reading (remembered on the device).
 *
 * **A question can be spoken** where the browser can listen and voice search
 * is on: what is heard is written into the box, never sent, so it is read
 * back and fixed before Send (`useDictation`), and the line under the box says
 * where the sound goes while it listens.
 *
 * It opens on a short welcome, and the questions to start from are a row of
 * presses directly above the box, fitted to the page: on a product, that
 * product (named, with its photo, at the top of the log) and questions about
 * it; in a department, help choosing there; anywhere, finding something,
 * delivery, returns and paying. After each answer the same row holds the
 * questions that answer offered (`ChatSuggestions`, `nextQuestions`) — they
 * were drawn under the answer inside the log once, and landed below what it
 * showed. A search the model offers is NetLet's own shelf for those words
 * (`ChatAnswer`), and following anything out of the answer on a phone puts the
 * chat away so the page can be seen.
 *
 * **The log follows the newest words only while the reader is at the
 * bottom.** Somebody who scrolled up to reread an answer is not dragged down
 * by the next one arriving; a "Latest" button says there is more below. A
 * message sent or arriving rises into place; one restored from the tab, or
 * already there when the panel opens again, does not.
 *
 * An answer that finishes while the panel is closed says so on the button
 * (`onAnswered`), since somebody who closed it mid-answer has no other way to
 * know it is there.
 */
import { useEffect, useLayoutEffect, useRef, useState, type CSSProperties, type PointerEvent } from "react";
import { ArrowDown, CreditCard, LayoutGrid, Lightbulb, Maximize2, Mic, Minimize2, Package, Pencil, RotateCcw, Scale, Search, Send, Sparkles, Square, Truck, Undo2, X, type LucideIcon } from "lucide-react";
import { ChatAnswer } from "@/components/assistant/ChatAnswer";
import { ChatSuggestions } from "@/components/assistant/ChatSuggestions";
import { ThinkingBall, ThinkingWord } from "@/components/assistant/Thinking";
import { Thumb } from "@/components/product/Thumb";
import { chatDraftProblem, useAIChat } from "@/hooks/useAIChat";
import { useAuth } from "@/hooks/useAuth";
import { useDictation } from "@/hooks/useDictation";
import { useFeature } from "@/hooks/useFeature";
import { useMediaQuery } from "@/hooks/useMediaQuery";
import { useOverlay } from "@/hooks/useOverlay";
import { stopReadingAloud } from "@/hooks/useReadAloud";
import { useTranslation } from "@/hooks/useTranslation";
import { gatewayErrorMessage } from "@/lib/aiGateway";
import { readStored, writeStored } from "@/lib/browserStore";
import { isolate } from "@/lib/isolate";
import { canListen } from "@/lib/speech";
import type { ProductBrief } from "@shared/commerce/assistant";
import { departmentByName } from "@shared/commerce/departments";
import { greetingName, nextQuestions, partOfDay } from "@shared/ai/chatText";
import { MAX_CHAT_TEXT } from "@shared/ai/gateway";

/** The tab's conversation, in `sessionStorage`. */
const CHAT_KEY = "netlet:shop-chat";
/** The count beside the box appears this close to the limit. */
const COUNT_FROM = MAX_CHAT_TEXT - 200;
/** Whether the wide card was made larger, on this device. */
const SIZE_KEY = "netlet:shop-chat-size";
/** How far the phone's sheet is dragged down before letting go closes it. */
const DRAG_CLOSE = 110;
/** How long the sheet takes to go back down, matching `.chat-sheet`'s rise. */
const LEAVE_MS = 220;

/** Each starter's picture on the welcome's cards. */
const STARTER_ICONS: Record<StarterKey, LucideIcon> = {
  "shopChat.askProduct": Sparkles,
  "shopChat.askUse": Lightbulb,
  "shopChat.askCompare": Scale,
  "shopChat.askDelivery": Truck,
  "shopChat.askDepartment": LayoutGrid,
  "shopChat.askFind": Search,
  "shopChat.askReturns": Undo2,
  "shopChat.askPay": CreditCard,
};
type StarterKey = "shopChat.askProduct" | "shopChat.askUse" | "shopChat.askCompare" | "shopChat.askDelivery"
  | "shopChat.askDepartment" | "shopChat.askFind" | "shopChat.askReturns" | "shopChat.askPay";

const reducedMotion = () => typeof window !== "undefined" && window.matchMedia?.("(prefers-reduced-motion: reduce)").matches;

/** A round navy mark with the sparkle, which is the assistant wherever it speaks. */
function Mark({ size }: { size: "sm" | "md" | "lg" }) {
  const box = size === "lg" ? "size-14" : size === "md" ? "size-10" : "size-7";
  const icon = size === "lg" ? "size-6" : size === "md" ? "size-[18px]" : "size-3.5";
  return (
    <span aria-hidden className={`${box} grid shrink-0 place-items-center rounded-full bg-[#0a285a] text-white shadow-[0_4px_12px_rgba(10,40,90,.25)]`}>
      <Sparkles className={icon} />
    </span>
  );
}

export function ShopChatPanel({ open, onClose, onAnswered, product, department }: {
  open: boolean;
  /** `true` hands focus back to the button; following a link out does not. */
  onClose: (refocus: boolean) => void;
  /** An answer finished while the panel was closed. */
  onAnswered?: () => void;
  /** The product the shopper is looking at, when they are on one. */
  product: { brief: ProductBrief; image: string | null } | null;
  /** The department the page is in, by its catalogue name. */
  department: string | null;
}) {
  const { t, isArabic } = useTranslation();
  const wide = useMediaQuery("(min-width: 1024px)");
  const chat = useAIChat({ product: product?.brief ?? null, persist: CHAT_KEY });
  const [draft, setDraft] = useState("");
  /* The shopper's question being edited: sending replaces it and what follows. */
  const [editing, setEditing] = useState<number | null>(null);
  const { user } = useAuth();
  const field = useRef<HTMLTextAreaElement>(null);
  const log = useRef<HTMLDivElement>(null);
  const pinned = useRef(true);
  const [behind, setBehind] = useState(false);
  const [viewport, setViewport] = useState<{ top: number; height: number; keyboard: boolean } | null>(null);
  const [large, setLarge] = useState(() => readStored(SIZE_KEY) === "large");
  const [pull, setPull] = useState(0);
  const [leaving, setLeaving] = useState(false);
  const drag = useRef<{ y: number; at: number; id: number } | null>(null);
  const busy = chat.status !== "idle";
  const problem = chatDraftProblem(draft);
  const last = chat.messages[chat.messages.length - 1];
  const failed = last?.role === "assistant" && last.state === "failed" ? last : null;

  /* What was on screen before this mount does not rise; what arrives after does. */
  const settled = useRef<Set<number> | null>(null);
  if (settled.current === null) settled.current = new Set(chat.messages.map(message => message.id));

  /* Speaking into the box: what is heard goes after anything already typed. */
  const voiceOn = useFeature("voiceSearch") && canListen();
  const spokenAfter = useRef("");
  const dictation = useDictation({ arabic: isArabic, onHeard: text => setDraft(`${spokenAfter.current}${text}`) });
  const listen = () => {
    if (dictation.listening) { dictation.stop(); return; }
    spokenAfter.current = draft.trim() ? `${draft.trim()} ` : "";
    dictation.start();
  };
  const wasListening = useRef(false);
  useEffect(() => {
    if (wasListening.current && !dictation.listening) {
      const box = field.current;
      box?.focus({ preventScroll: true });
      box?.setSelectionRange(box.value.length, box.value.length);
    }
    wasListening.current = dictation.listening;
  }, [dictation.listening]);

  /* The phone's sheet goes back down before it is gone; a wide card simply closes. */
  const dismiss = (refocus: boolean) => {
    if (leaving) return;
    dictation.cancel();
    stopReadingAloud();
    if (wide || reducedMotion()) { onClose(refocus); return; }
    setLeaving(true);
    window.setTimeout(() => { setLeaving(false); setPull(0); onClose(refocus); }, LEAVE_MS);
  };
  const close = () => dismiss(true);
  useOverlay(open && !wide, close);

  /* Into the box on opening, so the first key pressed is the first word typed. */
  useEffect(() => {
    if (!open) { dictation.cancel(); return; }
    setPull(0);
    /* A phone's keyboard would cover the greeting and the questions to start
       from, so there the conversation takes the focus and the box waits for a tap. */
    (window.matchMedia("(min-width: 1024px)").matches ? field.current : log.current)?.focus({ preventScroll: true });
  }, [open, dictation.cancel]);

  /* An answer that lands while the panel is closed is news for the button. */
  const wasBusy = useRef(busy);
  useEffect(() => {
    if (wasBusy.current && !busy && !open && last?.role === "assistant" && last.state === "done") onAnswered?.();
    wasBusy.current = busy;
  }, [busy, open, last, onAnswered]);

  /* The phone's sheet is what the keyboard leaves of the screen. */
  useLayoutEffect(() => {
    if (!open || wide) return;
    const view = window.visualViewport;
    if (!view) return;
    const place = () => setViewport({
      top: Math.round(view.offsetTop),
      height: Math.round(view.height),
      keyboard: window.innerHeight - view.height > 120,
    });
    place();
    view.addEventListener("resize", place);
    view.addEventListener("scroll", place);
    return () => {
      view.removeEventListener("resize", place);
      view.removeEventListener("scroll", place);
    };
  }, [open, wide]);

  /* Follow the newest words while the reader is at the bottom; otherwise say
     there are more. Again as the answer ends, when the row of questions
     arrives above the box and the log is that much shorter. */
  useEffect(() => {
    if (!open) return;
    if (pinned.current) log.current?.scrollTo({ top: log.current.scrollHeight });
    else if (chat.messages.length) setBehind(true);
  }, [chat.messages.length, last?.text, last?.state, busy, open]);

  const toLatest = () => {
    pinned.current = true;
    setBehind(false);
    log.current?.scrollTo({ top: log.current.scrollHeight, behavior: "smooth" });
  };

  /* The box grows with what is typed, up to five lines, then scrolls. */
  useLayoutEffect(() => {
    const box = field.current;
    if (!box) return;
    box.style.height = "auto";
    box.style.height = `${Math.min(box.scrollHeight, 132)}px`;
  }, [draft]);

  /*
   * The box keeps focus on a wide screen, ready for the next question. A
   * phone's does not take it from a press on a suggestion: that would raise
   * the keyboard over the answer being waited for.
   */
  const send = (text: string) => {
    if (busy || chatDraftProblem(text)) return;
    dictation.cancel();
    setDraft("");
    pinned.current = true;
    setBehind(false);
    if (editing !== null) {
      void chat.resend(editing, text);
      setEditing(null);
    } else void chat.send(text);
    if (wide || document.activeElement === field.current) field.current?.focus({ preventScroll: true });
  };

  /*
   * A press on a question in the row: the row is gone while the answer comes,
   * so on a phone focus goes to the conversation rather than to <body> — not
   * into the box, whose keyboard would cover the answer — unless the box had
   * it already.
   */
  const ask = (question: string) => {
    const typing = document.activeElement === field.current;
    send(question);
    if (!wide && !typing) log.current?.focus({ preventScroll: true });
  };

  /* Following something out of an answer on a phone puts the chat away so the page shows. */
  const leave = wide ? undefined : () => { dictation.cancel(); onClose(false); };

  const resize = () => {
    setLarge(current => {
      writeStored(SIZE_KEY, current ? "normal" : "large");
      return !current;
    });
  };

  /* A drag down from the sheet's top, past the line or flicked, puts it away. */
  const grab = {
    onPointerDown: (event: PointerEvent<HTMLDivElement>) => {
      if (wide || (event.target as HTMLElement).closest("button")) return;
      drag.current = { y: event.clientY, at: event.timeStamp, id: event.pointerId };
      event.currentTarget.setPointerCapture(event.pointerId);
    },
    onPointerMove: (event: PointerEvent<HTMLDivElement>) => {
      if (drag.current?.id !== event.pointerId) return;
      setPull(Math.max(0, event.clientY - drag.current.y));
    },
    onPointerUp: (event: PointerEvent<HTMLDivElement>) => {
      const start = drag.current;
      drag.current = null;
      if (!start) return;
      const distance = event.clientY - start.y;
      const speed = distance / Math.max(1, event.timeStamp - start.at);
      if (distance > DRAG_CLOSE || (distance > 32 && speed > 0.6)) close();
      else setPull(0);
    },
    onPointerCancel: () => { drag.current = null; setPull(0); },
  };

  const shown = department ? departmentByName(department) : null;
  const starterKeys: readonly StarterKey[] = product
    ? ["shopChat.askProduct", "shopChat.askUse", "shopChat.askCompare", "shopChat.askDelivery"]
    /* Four cards, two by two: in a department, choosing there leads and paying gives way. */
    : department
      ? ["shopChat.askDepartment", "shopChat.askFind", "shopChat.askDelivery", "shopChat.askReturns"]
      : ["shopChat.askFind", "shopChat.askDelivery", "shopChat.askReturns", "shopChat.askPay"];
  const starterCards = starterKeys.map(key => ({
    key,
    text: t(key, key === "shopChat.askDepartment" ? { department: shown ? t(shown.label) : department ?? "" } : undefined),
  }));
  const offer = nextQuestions(chat.messages, starterCards.map(card => card.text));
  /* The question being edited goes if the conversation moved on without it. */
  const edited = editing === null ? null : chat.messages.find(message => message.id === editing && message.role === "user") ?? null;
  useEffect(() => {
    if (editing !== null && !edited) setEditing(null);
  }, [editing, edited]);
  const lastQuestion = [...chat.messages].reverse().find(message => message.role === "user");
  const startEditing = (id: number, text: string) => {
    dictation.cancel();
    setEditing(id);
    setDraft(text);
    window.requestAnimationFrame(() => {
      const box = field.current;
      box?.focus({ preventScroll: true });
      box?.setSelectionRange(box.value.length, box.value.length);
    });
  };
  const stopEditing = () => {
    setEditing(null);
    setDraft("");
    field.current?.focus({ preventScroll: true });
  };
  /* By the shopper's own clock, with their first name where the account has one. */
  const name = greetingName(user?.name);
  const part = partOfDay(new Date().getHours());
  const hello = name
    ? t(part === "morning" ? "shopChat.goodMorning" : part === "afternoon" ? "shopChat.goodAfternoon" : "shopChat.goodEvening", { name: isolate(name) })
    : t(part === "morning" ? "shopChat.goodMorningPlain" : part === "afternoon" ? "shopChat.goodAfternoonPlain" : "shopChat.goodEveningPlain");

  const titleId = "shop-chat-title";
  const iconButton = "grid size-10 shrink-0 place-items-center rounded-full bg-white/70 text-[#0a285a] ring-1 ring-white/80 hover:bg-[#f0f2f5]";
  /* The sheet's gap above it, given up while the keyboard is up. */
  const sheetStyle: CSSProperties | undefined = wide ? undefined : {
    ["--sheet-gap" as string]: viewport?.keyboard ? "0.5rem" : "max(2.75rem, calc(env(safe-area-inset-top) + 1rem))",
    top: `calc(${viewport?.top ?? 0}px + var(--sheet-gap))`,
    height: viewport ? `calc(${viewport.height}px - var(--sheet-gap))` : "calc(100dvh - var(--sheet-gap))",
    translate: leaving ? "0 100%" : pull ? `0 ${pull}px` : undefined,
    transition: drag.current ? "none" : `translate ${LEAVE_MS}ms cubic-bezier(0.3, 0, 0.8, 0.15)`,
  };
  return (
    <>
      {!wide && open ? (
        /* The dim over the page, under the sheet: a press on it puts the sheet away. */
        <div
          aria-hidden
          onClick={close}
          className={`chat-scrim fixed inset-0 z-[69] bg-[#0a1a33]/35 transition-opacity duration-200 ${leaving ? "opacity-0" : ""}`}
        />
      ) : null}
      <div
        role="dialog"
        aria-modal={!wide || undefined}
        aria-labelledby={titleId}
        onKeyDown={event => {
          if (wide && event.key === "Escape") {
            event.stopPropagation();
            close();
          }
        }}
        style={sheetStyle}
        className={`${open ? "flex" : "hidden"} glass-panel chat-panel flex-col ${wide
          ? `fixed end-6 z-50 rounded-[28px] border border-white/70 shadow-[0_24px_60px_rgba(10,40,90,.28)] motion-safe:transition-[width,height] motion-safe:duration-200 ${large
            /* Larger, it comes down to the foot of the screen — the button is out of the page while it is open — and stops under the header's bar. */
            ? "bottom-6 h-[min(860px,calc(100dvh-7.5rem))] w-[min(680px,calc(100vw-3rem))]"
            : "bottom-24 h-[min(640px,calc(100dvh-8rem))] w-[400px]"}`
          : "chat-sheet fixed inset-x-0 z-[70] rounded-t-[28px] border-t border-white/70 shadow-[0_-12px_40px_rgba(10,40,90,.22)]"}`}
      >
      {/* The header's glass, behind everything in the panel and inside its corners. */}
      <span aria-hidden className="glass-bar-surface glass-bar-round">
        <span className="glass-bar-bend" />
        <span className="glass-bar-face" />
      </span>

      <div className="chat-panel-body flex min-h-0 flex-1 flex-col">
        <div {...grab} className={wide ? "" : "touch-none select-none"}>
          {wide ? null : <span aria-hidden className="mx-auto mt-2 block h-1.5 w-10 rounded-full bg-[#0a285a]/25" />}
          <div className="flex items-center gap-3 px-4 pb-3 pt-2.5 lg:pt-4">
            <Mark size="md" />
            <div className="min-w-0 flex-1">
              <h2 id={titleId} className="text-[16px] leading-6 font-extrabold text-[#0a285a]">{t("shopChat.title")}</h2>
              <p className="text-[12px] leading-5 font-medium text-[#2b3a55]">{t("shopChat.note")}</p>
            </div>
            {chat.messages.length ? (
              <button
                type="button"
                onClick={() => { chat.reset(); stopReadingAloud(); setDraft(""); setEditing(null); pinned.current = true; setBehind(false); field.current?.focus(); }}
                aria-label={t("shopChat.newChat")}
                title={t("shopChat.newChat")}
                className={iconButton}
              >
                <RotateCcw className="size-[18px]" aria-hidden />
              </button>
            ) : null}
            {wide ? (
              <button
                type="button"
                onClick={resize}
                aria-label={t(large ? "shopChat.shrink" : "shopChat.expand")}
                title={t(large ? "shopChat.shrink" : "shopChat.expand")}
                className={iconButton}
              >
                {large ? <Minimize2 className="size-[18px] rtl:-scale-x-100" aria-hidden /> : <Maximize2 className="size-[18px] rtl:-scale-x-100" aria-hidden />}
              </button>
            ) : null}
            <button type="button" onClick={close} aria-label={t("shopChat.close")} title={t("shopChat.close")} className={iconButton}>
              <X className="size-5" aria-hidden />
            </button>
          </div>
        </div>
        <div aria-hidden className="mx-4 h-px bg-[#0a285a]/10" />

        <div className="relative min-h-0 flex-1">
          <div
            ref={log}
            role="log"
            tabIndex={-1}
            aria-busy={busy}
            aria-label={t("shopChat.title")}
            onScroll={event => {
              const box = event.currentTarget;
              const near = box.scrollHeight - box.scrollTop - box.clientHeight < 40;
              pinned.current = near;
              if (near) setBehind(false);
            }}
            className="absolute inset-0 space-y-4 overflow-y-auto overscroll-contain px-4 py-4 outline-none"
          >
            {chat.messages.length === 0 ? (
              /* The welcome, in the middle of what the log has to spare. */
              <div className="flex min-h-full flex-col gap-4">
                {product ? <ProductChip brief={product.brief} image={product.image} /> : null}
                <div className="my-auto flex flex-col items-center px-2 py-4 text-center">
                  <Mark size="lg" />
                  <p className="mt-3 text-[21px] leading-7 font-extrabold text-[#0a285a]">{hello}</p>
                  <p className="mt-0.5 text-[16px] leading-6 font-bold text-[#0a285a]">{t("shopChat.welcome")}</p>
                  <p className="mt-1.5 max-w-[34ch] text-[13px] leading-5 font-medium text-[#2b3a55]">{t("shopChat.greeting")}</p>
                </div>
              </div>
            ) : product ? <ProductChip brief={product.brief} image={product.image} /> : null}

            {chat.messages.map(message => message.role === "user" ? (
              <div key={message.id} className={`flex flex-col items-end gap-1.5 ${settled.current?.has(message.id) ? "" : "chat-rise"}`}>
                <p className={`w-fit max-w-[85%] whitespace-pre-line rounded-[20px] rounded-se-md bg-[#0a285a] px-4 py-2.5 text-[14px] leading-6 font-medium text-white shadow-[0_4px_12px_rgba(10,40,90,.2)] ${editing === message.id ? "ring-2 ring-[#f2683a]" : ""}`}>
                  <span className="sr-only">{t("shopChat.you")} </span><span dir="auto" className="block">{message.text}</span>
                </p>
                {/* The last question can be put back in the box and asked again, changed. */}
                {message === lastQuestion && !busy && editing === null ? (
                  <button
                    type="button"
                    onClick={() => startEditing(message.id, message.text)}
                    className="tap-target inline-flex min-h-8 items-center gap-1.5 rounded-full bg-white/90 px-3 text-[12px] font-semibold text-[#0a285a] ring-1 ring-white hover:bg-[#f0f2f5]"
                  >
                    <Pencil className="size-3" aria-hidden />{t("shopChat.edit")}
                  </button>
                ) : null}
              </div>
            ) : message.text || message.state === "streaming" || message === failed ? (
              <div key={message.id} className={`flex items-start gap-2 ${settled.current?.has(message.id) ? "" : "chat-rise"}`}>
                {/* While it thinks the mark is the ball with the light turning round it. */}
                <span className="mt-1">{message.state === "streaming" && !message.text ? <ThinkingBall size={28} /> : <Mark size="sm" />}</span>
                <div className="min-w-0 flex-1 space-y-2">
                  <span className="sr-only">{t("shopChat.them")}</span>
                  {message.text ? (
                    <ChatAnswer
                      message={message}
                      note="shopChat.generated"
                      onNavigate={leave}
                      onRegenerate={message === last && !busy && message.state === "done" ? () => { pinned.current = true; setBehind(false); stopReadingAloud(); chat.retry(); } : undefined}
                    />
                  ) : message.state === "streaming" ? (
                    <span className="flex min-h-9 items-center"><ThinkingWord word={t("shopChat.thinking")} /></span>
                  ) : null}
                  {message === failed ? (
                    <div className="flex flex-wrap items-center gap-x-3 gap-y-1 rounded-2xl bg-white px-3.5 py-2.5 ring-1 ring-[#efc6bd]">
                      <p className="min-w-0 flex-1 text-[13px] font-semibold text-[#8c2f22]">{t(gatewayErrorMessage(chat.error ?? "model_unavailable"))}</p>
                      <button type="button" onClick={() => { pinned.current = true; chat.retry(); }} className="inline-flex min-h-9 items-center gap-1.5 rounded-full bg-[#0a285a] px-3.5 text-[13px] font-bold text-white hover:bg-[#0d3372]">
                        <RotateCcw className="size-3.5" aria-hidden />{t("shopChat.retry")}
                      </button>
                    </div>
                  ) : null}
                </div>
              </div>
            ) : null)}
          </div>

          {behind ? (
            <button
              type="button"
              onClick={toLatest}
              className="absolute bottom-3 left-1/2 inline-flex -translate-x-1/2 items-center gap-1.5 rounded-full bg-[#0a285a] px-3.5 py-2 text-[13px] font-bold text-white shadow-[0_8px_20px_rgba(10,40,90,.3)] hover:bg-[#0d3372]"
            >
              <ArrowDown className="size-4" aria-hidden />{t("shopChat.latest")}
            </button>
          ) : null}
        </div>

        {/* The questions to start from, then each answer's own: one row above the box. */}
        {/* Put away while a phone's keyboard is up, on the owner's word: there is
            a question being typed, and the room is the conversation's. */}
        {busy || (!wide && viewport?.keyboard) ? null : chat.messages.length === 0 ? (
          <StarterCards cards={starterCards} label={t("shopChat.suggestions")} onAsk={ask} />
        ) : (
          <ChatSuggestions
            questions={offer.questions}
            label={t(offer.followUps ? "shopChat.followUps" : "shopChat.suggestions")}
            onAsk={ask}
            rise
            className="px-3 pt-3"
          />
        )}

        <form
          onSubmit={event => { event.preventDefault(); send(draft); }}
          className="px-3 pb-[max(0.75rem,env(safe-area-inset-bottom))] pt-3 lg:pb-3"
        >
          {edited ? (
            <div className="mb-2 flex items-center gap-2 rounded-xl bg-white px-3 py-1.5 ring-1 ring-white">
              <Pencil className="size-3.5 shrink-0 text-[#0a285a]" aria-hidden />
              <p className="min-w-0 flex-1 text-[13px] font-semibold text-[#0a285a]">{t("shopChat.editing")}</p>
              <button
                type="button"
                onClick={stopEditing}
                className="inline-flex min-h-9 items-center rounded-full px-3 text-[13px] font-bold text-[#0a285a] hover:bg-[#0a285a]/[.06]"
              >
                {t("common.cancel")}
              </button>
            </div>
          ) : null}
          <div aria-live="polite">
            {problem?.kind === "contact" || problem?.kind === "tooLong" || (chat.error && !failed && !problem) ? (
              <p className="mb-2 rounded-xl bg-white px-3 py-2 text-[13px] font-semibold text-[#8c2f22] ring-1 ring-[#efc6bd]">
                {t(problem?.kind === "contact" ? "ai.error.contact" : problem?.kind === "tooLong" ? "ai.error.tooLarge" : gatewayErrorMessage(chat.error!))}
              </p>
            ) : dictation.listening ? (
              <p className="mb-2 rounded-xl bg-white px-3 py-2 text-[12px] leading-5 font-medium text-[#2b3a55] ring-1 ring-white">
                <b className="font-bold text-[#0a285a]">{t("search.voiceListening")}</b> {t("search.voicePrivacy")}
              </p>
            ) : dictation.problem ? (
              <p className="mb-2 rounded-xl bg-white px-3 py-2 text-[13px] font-semibold text-[#8c2f22] ring-1 ring-[#efc6bd]">
                {t(dictation.problem === "denied" ? "search.voiceDeniedNote" : dictation.problem === "unsupported" ? "search.voiceUnsupported" : "search.voiceNothing")}
              </p>
            ) : null}
          </div>
          <div className="flex items-end gap-2 rounded-[26px] bg-white p-1.5 ps-4 shadow-[0_6px_20px_rgba(10,40,90,.12)] ring-1 ring-[#0a285a]/10 focus-within:ring-2 focus-within:ring-[#0a285a]/45">
            <textarea
              ref={field}
              dir="auto"
              rows={1}
              value={draft}
              maxLength={MAX_CHAT_TEXT + 1}
              onChange={event => {
                setDraft(event.target.value);
                if (chat.error && !failed) chat.dismissError();
                if (dictation.problem) dictation.dismiss();
              }}
              onKeyDown={event => {
                if (event.key === "Escape" && editing !== null) {
                  event.preventDefault();
                  event.stopPropagation();
                  stopEditing();
                  return;
                }
                if (event.key === "Enter" && !event.shiftKey && !event.nativeEvent.isComposing) {
                  event.preventDefault();
                  send(draft);
                }
              }}
              placeholder={t(dictation.listening ? "search.voiceListening" : "shopChat.placeholder")}
              aria-label={t("shopChat.inputLabel")}
              aria-invalid={Boolean(problem && problem.kind !== "empty") || undefined}
              className="min-h-10 min-w-0 flex-1 resize-none bg-transparent py-2 text-[14px] leading-6 text-[#0a285a] outline-none placeholder:text-[#5b6b82]"
            />
            {draft.length >= COUNT_FROM ? (
              <span dir="ltr" className={`self-center text-[12px] font-semibold ${draft.length > MAX_CHAT_TEXT ? "text-[#8c2f22]" : "ink-muted"}`}>
                {draft.length}/{MAX_CHAT_TEXT}
              </span>
            ) : null}
            {voiceOn && !busy ? (
              <button
                type="button"
                onClick={listen}
                aria-label={t(dictation.listening ? "shopChat.stopListening" : "shopChat.speak")}
                title={t(dictation.listening ? "shopChat.stopListening" : "shopChat.speak")}
                aria-pressed={dictation.listening}
                className={`grid size-10 shrink-0 place-items-center rounded-full ${dictation.listening
                  ? "mic-listening bg-[#0a285a] text-white hover:bg-[#0d3372]"
                  : "text-[#0a285a] hover:bg-[#0a285a]/[.06]"}`}
              >
                <Mic className="size-[18px]" aria-hidden />
              </button>
            ) : null}
            {busy ? (
              <button type="button" onClick={chat.stop} aria-label={t("assistant.stop")} title={t("assistant.stop")} className="stop-ring relative grid size-10 shrink-0 place-items-center rounded-full bg-[#0a285a] text-white hover:bg-[#0d3372]">
                <Square className="size-3.5 fill-current" aria-hidden />
              </button>
            ) : (
              <button
                type="submit"
                disabled={Boolean(problem)}
                aria-label={t("shopChat.send")}
                title={t("shopChat.send")}
                className="grid size-10 shrink-0 place-items-center rounded-full bg-[#0a285a] text-white hover:bg-[#0d3372] disabled:bg-[#0a285a]/35"
              >
                <Send className="size-4 rtl:-scale-x-100" aria-hidden />
              </button>
            )}
          </div>
        </form>
      </div>
      </div>
    </>
  );
}

/**
 * The welcome's questions to start from, as four cards two by two, each with
 * its picture — on white plates over the glass, like every press with words.
 * After the first answer the same place is the row of chips.
 */
function StarterCards({ cards, label, onAsk }: {
  cards: readonly { key: StarterKey; text: string }[];
  label: string;
  onAsk: (question: string) => void;
}) {
  return (
    <ul aria-label={label} className="grid grid-cols-2 gap-2 px-3 pt-3">
      {cards.map(card => {
        const Icon = STARTER_ICONS[card.key];
        return (
          <li key={card.key} className="min-w-0">
            <button
              type="button"
              onClick={() => onAsk(card.text)}
              className="flex h-full min-h-[60px] w-full items-center gap-2.5 rounded-2xl bg-white p-2.5 text-start shadow-[0_1px_2px_rgba(10,40,90,.06)] ring-1 ring-[#0a285a]/10 hover:bg-[#f0f2f5]"
            >
              <span aria-hidden className="grid size-8 shrink-0 place-items-center rounded-full bg-[#e8eef8] text-[#0a285a]">
                <Icon className={`size-4 ${card.key === "shopChat.askDelivery" || card.key === "shopChat.askReturns" ? "rtl:-scale-x-100" : ""}`} />
              </span>
              <bdi dir="auto" className="min-w-0 text-[13px] leading-[18px] font-semibold text-[#0a285a]">{card.text}</bdi>
            </button>
          </li>
        );
      })}
    </ul>
  );
}

/** The product the page is on, at the top of the log: what "this product" means. */
function ProductChip({ brief, image }: { brief: ProductBrief; image: string | null }) {
  const { t } = useTranslation();
  return (
    <p className="flex items-center gap-2.5 rounded-2xl bg-white/90 p-2 pe-3 ring-1 ring-white">
      <span className="size-10 shrink-0 overflow-hidden rounded-xl bg-[#f4f6f9]">
        <Thumb src={image} alt="" className="size-full bg-white object-contain" icon={<Package className="size-4 text-[#536b8c]" />} />
      </span>
      <span className="min-w-0 text-[12px] leading-4">
        <span className="block font-semibold ink-muted">{t("shopChat.aboutProduct")}</span>
        <bdi dir="auto" className="block truncate text-[13px] font-bold text-[#0a285a]">{brief.title}</bdi>
      </span>
    </p>
  );
}
