/**
 * The assistant at work, on the owner's word ("a circular animation played
 * when thinking to give response"), drawn after their own recording: a small
 * glowing ball with a light running round it, and the word beside it.
 *
 * - **Thinking** — the ball breathes and the light turns; after a second the
 *   word comes up out of a blur with a sheen passing over it, so an answer
 *   that comes at once never flashes a word nobody could read. After four
 *   seconds it counts, because a wait somebody can see the length of is
 *   shorter than one they cannot.
 * - **Searching** — while a shelf it suggested is being looked up, three dots
 *   go round the ball instead of the light.
 *
 * Drawn in CSS (`.think-*`, index.css): transforms and opacities, so nothing
 * is laid out again on any frame, and held still for reduced motion.
 * The ball is for the eye; the word is what a screen reader is given.
 */
import { useEffect, useState } from "react";
import { useTranslation } from "@/hooks/useTranslation";

/** Seconds before the wait is counted out loud. */
const COUNT_AFTER = 4;

export function ThinkingBall({ size = 28, searching = false }: { size?: number; searching?: boolean }) {
  return (
    <span aria-hidden className="think-ball" data-searching={searching || undefined} style={{ width: size, height: size }}>
      <span className="think-glow" />
      <span className="think-core" />
      {searching
        ? <span className="think-orbit"><i /><i /><i /></span>
        : <span className="think-ring" />}
    </span>
  );
}

/** The word beside the ball: up out of a blur, a sheen passing over it, then how long. */
export function ThinkingWord({ word }: { word: string }) {
  const { t } = useTranslation();
  const [seconds, setSeconds] = useState(0);
  useEffect(() => {
    const started = Date.now();
    const timer = window.setInterval(() => setSeconds(Math.floor((Date.now() - started) / 1000)), 1000);
    return () => window.clearInterval(timer);
  }, []);
  return (
    <span className="think-word inline-flex items-baseline gap-2 text-[14px] leading-6 font-semibold">
      <span className="think-sheen">{word}</span>
      {seconds >= COUNT_AFTER ? (
        <span aria-hidden className="text-[12px] font-medium tabular-nums text-[#3f5270]">{t("shopChat.seconds", { count: String(seconds) })}</span>
      ) : null}
    </span>
  );
}

/** The ball and its word in one line, for a conversation with no mark of its own. */
export function Thinking({ word }: { word: string }) {
  return (
    <p className="flex items-center gap-2.5">
      <ThinkingBall size={24} />
      <ThinkingWord word={word} />
    </p>
  );
}
