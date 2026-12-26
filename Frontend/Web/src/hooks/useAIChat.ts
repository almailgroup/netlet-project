/**
 * A conversation with the shop's assistant, streamed from the AI gateway
 * (`Backend/gateway/`, `POST /api/ai/chat`).
 *
 * The words arrive as they are written — Server-Sent Events read off the
 * response body, through the same `createSseReader` the gateway uses on
 * Gemini's stream — so a phone shows the first sentence while the rest is
 * still coming. **They are typed out a letter at a time** (`createTypist`),
 * and the answer stays `streaming` until the last one is down, so everything
 * that waits for an answer — its shelves, its actions, the next questions,
 * the log following it — waits for the words the shopper can see. `available` is false until the server says the gateway is
 * set up and model calls are on; a caller draws nothing while it is false,
 * the rule every optional service here follows.
 *
 * What it refuses before anything leaves the page is what the gateway would
 * refuse — the length, and a phone number, an email or a link, by the contact
 * filter — so a shopper is told while typing rather than after a round
 * trip, and nothing they typed of that kind reaches a third party.
 *
 * `persist` keeps the conversation for the tab (`sessionStorage`, through
 * `browserStore`): a reload or a link opened in place finds it where it was,
 * and closing the tab ends it, so a shared computer does not hand the next
 * person somebody's questions. An answer still arriving when the page went is
 * kept as far as it got, marked stopped.
 */
import { useCallback, useEffect, useRef, useState } from "react";
import { trpc } from "@/lib/trpc";
import { useTranslation } from "@/hooks/useTranslation";
import { TicketHolder, callGateway } from "@/lib/aiGateway";
import { createTypist, lessMotion, type Typist } from "@/lib/typist";
import { readSession, removeSession, writeSession } from "@/lib/browserStore";
import { contactFindings, type ContactKind } from "@shared/commerce/contactFilter";
import type { ProductBrief } from "@shared/commerce/assistant";
import {
  GATEWAY_ROUTES,
  MAX_CHAT_TEXT,
  MAX_CHAT_TURNS,
  createSseReader,
  parseChatEvent,
  type ChatRequest,
  type GatewayErrorCode,
} from "@shared/ai/gateway";

export type ChatMessage = {
  id: number;
  role: "user" | "assistant";
  text: string;
  /** An answer still arriving, finished, cut short by Stop, stopped by the model's filter, or lost. */
  state: "streaming" | "done" | "stopped" | "blocked" | "failed";
};

export type ChatStatus = "idle" | "sending" | "streaming";

/** Why a message may not be sent as typed, or null when it may. */
export function chatDraftProblem(text: string): { kind: "empty" } | { kind: "tooLong" } | { kind: "contact"; found: ContactKind[] } | null {
  const trimmed = text.trim();
  if (!trimmed) return { kind: "empty" };
  if (trimmed.length > MAX_CHAT_TEXT) return { kind: "tooLong" };
  const found = contactFindings(trimmed);
  return found.length ? { kind: "contact", found } : null;
}

/** At most this many messages are kept for the tab; the gateway reads the last twelve anyway. */
const KEPT = 40;

function restore(key: string | undefined): ChatMessage[] {
  if (!key) return [];
  try {
    const parsed: unknown = JSON.parse(readSession(key) ?? "[]");
    if (!Array.isArray(parsed)) return [];
    return parsed
      .filter((entry): entry is ChatMessage =>
        Boolean(entry) && (entry.role === "user" || entry.role === "assistant") && typeof entry.text === "string" && typeof entry.id === "number")
      .map(entry => ({ ...entry, text: entry.text.slice(0, MAX_CHAT_TEXT * 4), state: entry.state === "streaming" ? "stopped" : entry.state }))
      .slice(-KEPT);
  } catch {
    return [];
  }
}

export function useAIChat(options: {
  product?: ProductBrief | null;
  /** One question at a time: each sends alone and replaces the last — the Help page's box. */
  single?: boolean;
  /** Keep the conversation for this tab under this key. */
  persist?: string;
} = {}) {
  const { locale } = useTranslation();
  const available = trpc.ai.available.useQuery(undefined, { staleTime: 5 * 60_000 });
  const mint = trpc.ai.chatSession.useMutation();
  const mintRef = useRef(mint.mutateAsync);
  mintRef.current = mint.mutateAsync;
  const holder = useRef(new TicketHolder(() => mintRef.current()));

  const [messages, setMessages] = useState<ChatMessage[]>(() => restore(options.persist));
  const [status, setStatus] = useState<ChatStatus>("idle");
  const [error, setError] = useState<GatewayErrorCode | null>(null);
  const controller = useRef<AbortController | null>(null);
  const typing = useRef<Typist | null>(null);
  const nextId = useRef(messages.reduce((top, message) => Math.max(top, message.id), 0) + 1);
  const product = options.product ?? null;
  const single = options.single ?? false;
  const persist = options.persist;

  /* Kept once an answer settles, not on every word of one arriving. */
  useEffect(() => {
    if (!persist || status !== "idle") return;
    if (messages.length) writeSession(persist, JSON.stringify(messages.slice(-KEPT)));
    else removeSession(persist);
  }, [persist, messages, status]);

  /* Leaving the page stops the answer, and the gateway stops Gemini with it. */
  useEffect(() => () => { controller.current?.abort(); typing.current?.flush(); }, []);

  const settle = useCallback((id: number, state: ChatMessage["state"]) => {
    setMessages(list => list.map(message => (message.id === id && message.state === "streaming" ? { ...message, state } : message)));
  }, []);

  /** Ask `text` after `base`, the conversation it follows. */
  const ask = useCallback(async (text: string, base: ChatMessage[]): Promise<boolean> => {
    const problem = chatDraftProblem(text);
    if (problem) {
      if (problem.kind === "contact") setError("contact_details");
      else if (problem.kind === "tooLong") setError("too_large");
      return false;
    }
    if (status !== "idle") return false;
    setError(null);

    const question: ChatMessage = { id: nextId.current++, role: "user", text: text.trim(), state: "done" };
    const answer: ChatMessage = { id: nextId.current++, role: "assistant", text: "", state: "streaming" };
    /* The conversation so far, the answers that arrived whole or in part, ending on this question. */
    const earlier = single ? [] : base.filter(message => message.text && message.state !== "failed");
    const history = [...earlier, question].slice(-MAX_CHAT_TURNS);
    while (history.length && history[0].role !== "user") history.shift();
    const body: ChatRequest = {
      locale,
      messages: history.map(message => ({ role: message.role, text: message.text.slice(0, MAX_CHAT_TEXT) })),
      product,
    };
    setMessages(single ? [question, answer] : [...base, question, answer]);
    setStatus("sending");

    const abort = new AbortController();
    controller.current = abort;
    const typist = createTypist(
      shown => setMessages(list => list.map(message => (message.id === answer.id ? { ...message, text: shown } : message))),
      { instant: lessMotion() },
    );
    typing.current = typist;
    try {
      const call = await callGateway(holder.current, GATEWAY_ROUTES.chat, body, abort.signal);
      if (!call.ok) {
        setError(call.code);
        settle(answer.id, "failed");
        return false;
      }
      setStatus("streaming");
      const reader = call.response.body!.pipeThrough(new TextDecoderStream()).getReader();
      let finish: ChatMessage["state"] = "done";
      const sse = createSseReader(data => {
        const event = parseChatEvent(data);
        if (!event) return;
        if (event.type === "delta") {
          typist.write(event.text);
        } else if (event.type === "done") {
          finish = event.finish === "blocked" ? "blocked" : "done";
        } else {
          finish = "failed";
          setError(event.code);
        }
      });
      for (;;) {
        const { value, done } = await reader.read();
        if (done) break;
        sse.push(value);
      }
      sse.end();
      /* An answer that broke off is shown as far as it got, not typed out over its own error. */
      if ((finish as string) === "failed") typist.flush();
      else await typist.finish();
      settle(answer.id, finish);
      return true;
    } catch {
      typist.flush();
      if (abort.signal.aborted) settle(answer.id, "stopped");
      else {
        setError("model_unavailable");
        settle(answer.id, "failed");
      }
      return false;
    } finally {
      if (controller.current === abort) controller.current = null;
      if (typing.current === typist) typing.current = null;
      setStatus("idle");
    }
  }, [locale, product, settle, single, status]);

  const send = useCallback((text: string) => ask(text, messages), [ask, messages]);

  /**
   * Ask the last question again, in its place, so the conversation does not
   * carry it twice: after an answer that did not come, or for another answer
   * to it ("Try another answer").
   */
  const retry = useCallback(() => {
    const at = messages.map(message => message.role).lastIndexOf("user");
    if (at < 0 || status !== "idle") return;
    void ask(messages[at].text, messages.slice(0, at));
  }, [ask, messages, status]);

  /**
   * Ask `text` in place of the shopper's question `id` — an edited question —
   * so it and everything after it give way to the new one.
   */
  const resend = useCallback((id: number, text: string) => {
    const at = messages.findIndex(message => message.id === id && message.role === "user");
    return ask(text, at < 0 ? messages : messages.slice(0, at));
  }, [ask, messages]);

  /**
   * Stop the answer being written; what has arrived stays. An answer that is
   * all here and only being typed out is not cut short: the rest of it goes
   * down at once, whole.
   */
  const stop = useCallback(() => {
    if (typing.current?.arrived()) typing.current.flush();
    else controller.current?.abort();
  }, []);

  const reset = useCallback(() => {
    controller.current?.abort();
    typing.current?.flush();
    setMessages([]);
    setError(null);
  }, []);

  return {
    /** Undefined while the server is asked; draw nothing until it is true. */
    available: available.data?.chat,
    messages,
    status,
    error,
    send,
    resend,
    retry,
    stop,
    reset,
    dismissError: () => setError(null),
  };
}
