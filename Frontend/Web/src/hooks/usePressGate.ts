/**
 * A press gate kept for the component's life (`lib/pressGate.ts`): the first
 * press of a burst goes through, no other within a second, none while pending.
 *
 * `fresh` starts a new gate when it changes: the removal question is one
 * dialog for the whole site, and a second question opened within the second
 * would otherwise have its first press ignored as the last one's echo.
 */
import { useCallback, useEffect, useRef, useState } from "react";
import { pressGate } from "@/lib/pressGate";

export function usePressGate(fresh?: unknown): (busy?: boolean) => boolean {
  const [gate, setGate] = useState(() => pressGate());
  const first = useRef(true);
  useEffect(() => {
    if (first.current) { first.current = false; return; }
    setGate(() => pressGate());
  }, [fresh]);
  return gate;
}

/**
 * One gate per row, for a list whose rows each have their own button: a
 * double-click on one row lands once, and a quick press on the next row is
 * its own press rather than the last one's echo.
 */
export function useRowPressGate(): (key: string) => boolean {
  const gates = useRef(new Map<string, (busy?: boolean) => boolean>());
  return useCallback((key: string) => {
    let gate = gates.current.get(key);
    if (!gate) {
      gate = pressGate();
      gates.current.set(key, gate);
    }
    return gate();
  }, []);
}
