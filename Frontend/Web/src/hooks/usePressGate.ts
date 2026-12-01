/**
 * A press gate kept for the component's life (`lib/pressGate.ts`): the first
 * press of a burst goes through, no other within a second, none while pending.
 */
import { useState } from "react";
import { pressGate } from "@/lib/pressGate";

export function usePressGate(): (busy?: boolean) => boolean {
  const [gate] = useState(() => pressGate());
  return gate;
}
