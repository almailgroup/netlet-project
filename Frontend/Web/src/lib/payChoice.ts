/**
 * Which ways to pay checkout draws, which can be pressed, and the one chosen
 * — pure, so the page never offers a payment the server would refuse.
 *
 * A way is drawn only while every store in the basket takes it (`shared`).
 * Cash can be chosen while the basket's cash is not refused; an online way
 * while the shop can really take it now (`online`, the gateway's or NetLet's
 * test page). **While nothing online is offered the online ways are drawn as
 * coming; once something is, one the gateway does not have is not drawn at
 * all** — "coming soon" beside a KNET that works would be a promise nobody
 * made.
 *
 * The shopper's own press wins while it can still be chosen; then the
 * account's default; then cash; then the first online way.
 */
import { ONLINE_METHODS, type OnlineMethod } from "@shared/commerce/onlinePayment";
import type { StoreMethod } from "@shared/commerce/storePayments";

export type PayWay = { method: StoreMethod; state: "ready" | "refused" | "soon" };

export function payWays(cart: {
  codAvailable: boolean;
  shared?: readonly StoreMethod[] | null;
  online?: { methods: readonly OnlineMethod[] } | null;
}): PayWay[] {
  const taken = (method: StoreMethod) => !cart.shared || cart.shared.includes(method);
  const ways: PayWay[] = [];
  if (taken("cod")) ways.push({ method: "cod", state: cart.codAvailable ? "ready" : "refused" });
  for (const method of ONLINE_METHODS) {
    if (!taken(method)) continue;
    if (!cart.online) ways.push({ method, state: "soon" });
    else if (cart.online.methods.includes(method)) ways.push({ method, state: "ready" });
  }
  return ways;
}

export function chosenWay(ways: readonly PayWay[], picked: StoreMethod | null, preferred: string | null | undefined): StoreMethod | null {
  const ready = (method: string | null | undefined) => ways.find(way => way.state === "ready" && way.method === method)?.method ?? null;
  return ready(picked) ?? ready(preferred) ?? ready("cod") ?? ways.find(way => way.state === "ready")?.method ?? null;
}

/** Whole minutes until the held order is let go, never below nothing; the last one reads as one. */
export function minutesUntil(payBy: Date | string, now: number = Date.now()): number {
  return Math.max(0, Math.ceil((new Date(payBy).getTime() - now) / 60_000));
}

/** Where a started payment sends the shopper: a page of NetLet's own by the router, the gateway's by the browser. */
export function goToPayment(url: string, navigate: (path: string) => void): void {
  if (url.startsWith("/") && !url.startsWith("//")) navigate(url);
  else window.location.assign(url);
}
