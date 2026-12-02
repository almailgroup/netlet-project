/**
 * What a search box asks the server: what is typed, trimmed, once typing has
 * paused for `SEARCH_PAUSE_MS`.
 *
 * The portal's search boxes asked on every letter, so "wireless earbuds" was
 * sixteen requests — sixteen function calls on Vercel, answers landing out of
 * the order they were asked in — and a picker that keeps no previous answer
 * emptied its list between letters. Emptying the box is answered at once,
 * since nobody is still typing an empty search. `portalSearchPause.test.ts`
 * holds every portal search box to it.
 */
import { useEffect, useState } from "react";

export const SEARCH_PAUSE_MS = 300;

export function usePausedSearch(typed: string, ms: number = SEARCH_PAUSE_MS): string {
  const wanted = typed.trim();
  const [asked, setAsked] = useState(wanted);
  useEffect(() => {
    if (wanted === asked) return;
    if (!wanted) {
      setAsked("");
      return;
    }
    const timer = setTimeout(() => setAsked(wanted), ms);
    return () => clearTimeout(timer);
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [wanted, ms]);
  return asked;
}
