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

/* One gate per mutation and per arguments: the same send twice in one moment
   is a double press, the same button on another row is not. Keyed by the
   mutation's own `mutate`, which React Query keeps stable while the component
   lives, so a gate goes with the component that made it. */
const sendGates = new WeakMap<object, Map<string, (busy?: boolean) => boolean>>();

/**
 * Send a mutation from a one-press button, once however fast it is pressed.
 * For a handler that only sends: one that sets state of its own is re-drawn
 * disabled before a double-click's second press (CLAUDE.md, "Which presses
 * are exposed").
 */
export function sendOnce<V>(
  mutation: { mutate: (variables: V) => void; isPending: boolean },
  variables: NoInfer<V>,
  now: () => number = () => performance.now(),
): void {
  let byArguments = sendGates.get(mutation.mutate);
  if (!byArguments) {
    byArguments = new Map();
    sendGates.set(mutation.mutate, byArguments);
  }
  const key = JSON.stringify(variables ?? null);
  let gate = byArguments.get(key);
  if (!gate) {
    gate = pressGate(PRESS_GATE_MS, now);
    byArguments.set(key, gate);
  }
  if (gate(mutation.isPending)) mutation.mutate(variables);
}
