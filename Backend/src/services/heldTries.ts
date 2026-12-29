/**
 * A try counted while it is being made.
 *
 * Every ceiling asked how many tries there had been and wrote the new one down
 * afterwards, so tries sent together all read the same count and all went
 * through: on a real Postgres, 100 password guesses at once got past a ceiling
 * of ten, and 200 gift-list lookups past one of sixty. A run of codes guessed
 * that way is a run of codes with no ceiling.
 *
 * So asking takes a place at once, under a lock on what is being counted
 * (`rateLimit.ts`), and the place is held for as long as the call lasts.
 * Recording the try keeps it. A place nobody kept — the password was right —
 * is given back as the call ends, so only failures count, as before. A call
 * that dies half-way leaves its place taken for the window, which is the safe
 * way round.
 *
 * Opened round every tRPC call by the base procedure (`core/trpc.ts`). It is a
 * file of its own so that file need not import the ceilings themselves.
 */
import { AsyncLocalStorage } from "node:async_hooks";
import { inArray } from "drizzle-orm";
import { authAttempts } from "../../database/schema.js";
import { getDb } from "./db.js";

type Holds = {
  /** Places taken and not kept yet: the row's id, by what it counts. */
  held: Map<string, number[]>;
};

const current = new AsyncLocalStorage<Holds>();

/** What a place counts against: one bucket, one kind. */
export const holdKey = (bucket: string, kind: string) => `${kind}|${bucket}`;

/** Whether a call is open to hold places for. */
export const holdsOpen = () => current.getStore() !== undefined;

/** Whether this call already has a place that has not been recorded. */
export const isHeld = (key: string) => (current.getStore()?.held.get(key)?.length ?? 0) > 0;

/** A place taken for this call. */
export function hold(key: string, id: number): void {
  const store = current.getStore();
  if (!store) return;
  store.held.set(key, [...(store.held.get(key) ?? []), id]);
}

/** Keeps a place this call holds, so it counts. False when there is none to keep. */
export function keepHold(key: string): boolean {
  const ids = current.getStore()?.held.get(key);
  if (!ids?.length) return false;
  ids.pop();
  return true;
}

/** Runs a call with places of its own, and gives back the ones it did not keep. */
export async function withHeldTries<T>(run: () => Promise<T>): Promise<T> {
  const store: Holds = { held: new Map() };
  try {
    return await current.run(store, run);
  } finally {
    const spare = [...store.held.values()].flat();
    if (spare.length > 0) {
      try {
        const db = await getDb();
        if (db) await db.delete(authAttempts).where(inArray(authAttempts.id, spare));
      } catch (error) {
        /* Never fails the call it follows; the place lapses with the window. */
        console.error("[ceilings] could not give back a held try:", error);
      }
    }
  }
}
