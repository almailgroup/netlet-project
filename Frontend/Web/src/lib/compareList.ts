/**
 * The products being compared, kept on the device (`/compare`), never sent to
 * be stored: the browsing history's rule. `Shared/commerce/compare.ts` is the
 * rule; this is where its list lives and how a page hears it move.
 */
import { useSyncExternalStore } from "react";
import { cleanCompared, withCompared, type Compared } from "@shared/commerce/compare";
import type { Product } from "@shared/commerce/types";
import { readStored, removeStored, writeStored } from "@/lib/browserStore";

const KEY = "netlet.compare";
const MOVED = "netlet:compare";

export function readCompared(): Compared[] {
  try {
    return cleanCompared(JSON.parse(readStored(KEY) ?? "[]"));
  } catch {
    return [];
  }
}

/* The last answer, so a page reading twice in one draw is handed one list. */
let held: Compared[] | null = null;
const current = (): Compared[] => (held ??= readCompared());

export function keepCompared(list: readonly Compared[]): void {
  held = [...list];
  if (held.length) writeStored(KEY, JSON.stringify(held));
  else removeStored(KEY);
  window.dispatchEvent(new Event(MOVED));
}

/** Adds a product, and says whether there was no room for it. */
export function compareProduct(product: Pick<Product, "id" | "productType">): { full: boolean } {
  const next = withCompared(current(), product);
  if (!next.full) keepCompared(next.list);
  return { full: next.full };
}

function subscribe(heard: () => void): () => void {
  /* Another tab's change arrives as `storage`; this tab's own as the event. */
  const other = (event: StorageEvent) => {
    if (event.key !== KEY && event.key !== null) return;
    held = null;
    heard();
  };
  window.addEventListener(MOVED, heard);
  window.addEventListener("storage", other);
  return () => {
    window.removeEventListener(MOVED, heard);
    window.removeEventListener("storage", other);
  };
}

const NONE: Compared[] = [];

export function useCompared(): Compared[] {
  return useSyncExternalStore(subscribe, current, () => NONE);
}
