/**
 * Types an answer onto the page as it arrives (`Shared/ai/typewriter.ts` is
 * the rule; this is its clock).
 *
 * A timer rather than `requestAnimationFrame`, because a hidden tab draws no
 * frames: an answer left to finish in another tab would have stood still,
 * where a timer slowed to one a second types what that second was owed.
 * Somebody who asked for less motion is given the words as they land.
 */
import { typeOn, typeRate } from "@shared/ai/typewriter";

/** Whether this browser was asked to hold things still. */
export const lessMotion = () => window.matchMedia?.("(prefers-reduced-motion: reduce)").matches ?? false;

/** How often letters are put down: quick enough to read as typing, slow enough to leave a phone its frames. */
const TICK_MS = 32;

export type Typist = {
  /** More words have arrived. */
  write: (more: string) => void;
  /** Everything has arrived; resolves once it is all on the page. */
  finish: () => Promise<void>;
  /** Put down whatever has arrived at once: Stop, or an answer that broke off. */
  flush: () => void;
  /** Whether the whole answer is here, only not typed out yet. */
  arrived: () => boolean;
};

export function createTypist(show: (text: string) => void, options: { instant?: boolean; now?: () => number } = {}): Typist {
  const now = options.now ?? (() => performance.now());
  let text = "";
  let shown = 0;
  let owed = 0;
  let arriving = true;
  let at = 0;
  let timer: ReturnType<typeof setTimeout> | null = null;
  let settle: (() => void) | null = null;

  const put = (to: number) => {
    if (to === shown) return;
    shown = to;
    show(text.slice(0, shown));
  };
  const rest = () => {
    if (timer) clearTimeout(timer);
    timer = null;
    owed = 0;
    if (!arriving) { settle?.(); settle = null; }
  };
  const tick = () => {
    timer = null;
    const time = now();
    owed += ((time - at) / 1000) * typeRate(text.length - shown);
    at = time;
    const letters = Math.floor(owed);
    const to = typeOn(text, shown, letters, arriving);
    owed -= letters;
    put(to);
    /* Nothing more to type until more arrives: the clock stops with it. */
    if (shown >= text.length || (letters >= 1 && typeOn(text, shown, 1, arriving) === shown)) rest();
    else timer = setTimeout(tick, TICK_MS);
  };
  const start = () => {
    if (options.instant) { put(typeOn(text, shown, text.length, arriving)); if (!arriving) put(text.length); rest(); return; }
    if (shown >= text.length) { rest(); return; }
    if (timer) return;
    at = now();
    owed = Math.max(owed, 1);
    tick();
  };

  return {
    write: more => { text += more; start(); },
    finish: () => new Promise(resolve => { arriving = false; settle = resolve; start(); }),
    flush: () => { arriving = false; put(text.length); rest(); },
    arrived: () => !arriving,
  };
}
