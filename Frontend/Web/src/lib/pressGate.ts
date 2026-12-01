/**
 * A press that cannot land twice in one go.
 *
 * A button greyed out on a mutation's `isPending` is pressable for the moment
 * before React Query reports it — long enough for a double-click to send the
 * act twice. The gate answers yes to the first press of a burst and no to the
 * rest within `windowMs`, and no to any press while `busy`. A press after the
 * moment has passed is a deliberate one (trying again after a refusal) and
 * goes through.
 */
export const PRESS_GATE_MS = 1_000;

export function pressGate(windowMs = PRESS_GATE_MS, now: () => number = () => performance.now()): (busy?: boolean) => boolean {
  let last = -Infinity;
  return (busy = false) => {
    const at = now();
    if (busy || at - last < windowMs) return false;
    last = at;
    return true;
  };
}
