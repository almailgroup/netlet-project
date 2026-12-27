/**
 * A confirm lands once, however fast it is pressed again.
 *
 * `ConfirmDialog`'s button greyed out on `pending`, which React Query reports
 * a moment after the click, so a double-click got two confirms through: two
 * months of membership bought with points from one "Spend 1,000 points"
 * (`.scratch/membership-double.mjs`: 2 purchases, 2,000 points). The gate
 * answers once for a burst of presses, and never while the act is pending.
 */
import { readdirSync, readFileSync, statSync } from "node:fs";
import { resolve } from "node:path";
import { describe, expect, it } from "vitest";
import { PRESS_GATE_MS, pressGate, sendOnce } from "./pressGate";

describe("the press gate", () => {
  it("lets the first press through and holds a second in the same moment", () => {
    let now = 1_000;
    const gate = pressGate(PRESS_GATE_MS, () => now);
    expect(gate()).toBe(true);
    now += 5;
    expect(gate()).toBe(false);
    now += 200;
    expect(gate()).toBe(false);
  });

  it("lets a deliberate press through once the moment has passed", () => {
    let now = 0;
    const gate = pressGate(PRESS_GATE_MS, () => now);
    expect(gate()).toBe(true);
    now += PRESS_GATE_MS;
    expect(gate()).toBe(true);
  });

  it("holds every press while the act is pending", () => {
    let now = 0;
    const gate = pressGate(PRESS_GATE_MS, () => now);
    now += 10 * PRESS_GATE_MS;
    expect(gate(true)).toBe(false);
    expect(gate(false)).toBe(true);
  });

  it("sends the same thing once in a moment, and another row's at once", () => {
    let now = 0;
    const sent: unknown[] = [];
    const mutation = { mutate: (variables: { id: number }) => { sent.push(variables); }, isPending: false };
    sendOnce(mutation, { id: 1 }, () => now);
    now += 5;
    sendOnce(mutation, { id: 1 }, () => now);
    sendOnce(mutation, { id: 2 }, () => now);
    expect(sent).toEqual([{ id: 1 }, { id: 2 }]);
    now += PRESS_GATE_MS;
    sendOnce(mutation, { id: 1 }, () => now);
    expect(sent).toHaveLength(3);
    sendOnce({ ...mutation, isPending: true }, { id: 3 }, () => now);
    expect(sent).toHaveLength(3);
  });

  /* Every button whose whole handler is a send asks `sendOnce`: nothing else
     in it re-draws the button disabled before a double-click's second press,
     so a return approved, a parcel moved or a review published was answered
     a second time with a refusal said over the first's success. */
  it("is what every button whose handler only sends asks", () => {
    const files: string[] = [];
    const walk = (dir: string) => {
      for (const name of readdirSync(dir)) {
        const full = resolve(dir, name);
        if (statSync(full).isDirectory()) walk(full);
        else if (name.endsWith(".tsx") && !name.includes(".test.")) files.push(full);
      }
    };
    walk(resolve(__dirname, ".."));
    const bare = files.flatMap(file => {
      const source = readFileSync(file, "utf8");
      /* Any handler handed to a button, by its own name or as a prop — but
         `onConfirm` (ConfirmDialog asks its own gate) and `onResend` ("Send it
         again" asks its own). */
      return [...source.matchAll(/(on[A-Z][A-Za-z]*)=\{\(\) => [A-Za-z_][A-Za-z0-9_]*\.mutate\(/g)]
        .filter(match => match[1] !== "onConfirm" && match[1] !== "onResend")
        .map(match => `${file}:${source.slice(0, match.index).split("\n").length}`);
    });
    const sent = files.reduce((count, file) => count + (readFileSync(file, "utf8").match(/sendOnce\(/g)?.length ?? 0), 0);
    expect(files.length).toBeGreaterThan(250);
    expect(sent).toBeGreaterThanOrEqual(47);
    expect(bare).toEqual([]);
  });

  it("is what checkout's Confirm order asks", () => {
    /* One order, but the second press's refusal ("not placed a second time")
       was said over the order placed (`.scratch/confirm-double.mjs`). */
    const checkout = readFileSync(resolve(__dirname, "../pages/Checkout.tsx"), "utf8");
    const start = checkout.indexOf("const confirmPlace = () => {");
    expect(start).toBeGreaterThan(-1);
    expect(checkout.slice(start, checkout.indexOf("place.mutate(", start))).toMatch(/!placeGate\(place\.isPending\)/);
  });

  /* The one-click sends a shopper makes that the server would do twice, or
     answer the second of with a refusal said over the first's success:
     "Talk to a person" opened two conversations on NetLet's desk from one
     double-click (`.scratch/person-double.mjs`). */
  it.each([
    ["../components/help/SelfHelp.tsx", "open.mutate({"],
    ["../components/account/OrderModify.tsx", "apply.mutate({"],
    ["../pages/PayOrder.tsx", "again.mutate({ reference, cartId }); }}"],
    ["../components/account/AccountAffiliate.tsx", "payout.mutate()"],
    ["../pages/TestPayment.tsx", "finish.mutate({ paymentId: id, outcome: \"paid\" })"],
    ["../pages/GiftList.tsx", "release.mutate({ token"],
    /* The portal's "Add a variant" had no guard at all: two clicks, two blank variants at nothing. */
    ["../pages/admin/ProductEditor.tsx", "saveVariant.mutate({ productId: row.id, title: t(\"admin.addVariant\")"],
    /* One-clicks with nothing else in the handler: no state change re-draws
       the button disabled before a double-click's second press, so a second
       withdraw's refusal followed "withdrawn", and a second code was sent. */
    ["../components/account/OrderWarranty.tsx", "withdraw.mutate({ id: claim.id })"],
    ["../components/account/AccountSupport.tsx", "resolve.mutate({ id })"],
    ["../components/auth/PhoneSignIn.tsx", "resend.mutate({ phone })"],
    ["../components/auth/PhoneSignIn.tsx", "start.mutate({ email: sentTo })"],
    ["../components/account/DeleteAccount.tsx", "text.mutate({ phone: user.phone! })"],
  ])("%s sends %s once", (file, send) => {
    const source = readFileSync(resolve(__dirname, file), "utf8");
    const at = source.indexOf(send);
    expect(at, `${send} is not in ${file}`).toBeGreaterThan(-1);
    const press = source.slice(source.lastIndexOf("onClick=", at), at);
    expect(press).toMatch(/if \(gate\([a-zA-Z]+\.isPending\)\)/);
  });

  /* Pay on an order starts one of two payments — the gateway's or the test
     page's — so one gate asks after both: two presses would open two. */
  it("is what paying for an order asks before starting either payment", () => {
    const source = readFileSync(resolve(__dirname, "../components/account/OrderPayment.tsx"), "utf8");
    expect(source).toMatch(/const starting = start\.isPending \|\| startOnline\.isPending;/);
    expect(source).toMatch(/if \(!gate\(starting\)\) return;\s*const asked = [^\n]+\n\s*if \(gateway\) startOnline\.mutate\(\{ \.\.\.asked, locale \}\);\s*else start\.mutate\(asked\);/);
  });

  /* A gift list's "I will get this": React Query hears only the last of two
     calls, so a double-click claimed the present, put nothing in the bag and
     said "Someone already took this one" — the second press's answer
     (`.scratch/claim-double.mjs`). */
  it("is what a gift list's claim asks before claiming", () => {
    const source = readFileSync(resolve(__dirname, "../pages/GiftList.tsx"), "utf8");
    const at = source.indexOf("claim.mutate({ token");
    expect(at).toBeGreaterThan(-1);
    const before = source.slice(source.lastIndexOf("const take = ", at), at);
    expect(before).toMatch(/if \(!gate\(claim\.isPending\)\) return;/);
  });

  /* A new wishlist's Create made two lists of one name from a double-click
     (`.scratch/list-double.mjs`); adding a saved product and moving an item
     are row by row, so each row has its own gate and a quick press down the
     list is never taken for an echo. */
  it("is what a wishlist's Create, Add and Move ask", () => {
    const source = readFileSync(resolve(__dirname, "../components/account/WishlistManager.tsx"), "utf8");
    const create = source.indexOf("create.mutate({ title");
    expect(source.slice(create - 120, create)).toMatch(/if \(!gate\(create\.isPending\)\) return;/);
    const add = source.indexOf("add.mutate({ listId, productId: product.id }");
    expect(source.slice(source.lastIndexOf("onClick=", add), add)).toMatch(/if \(rowGate\(`add:\$\{product\.id\}`\)\)/);
    const move = source.indexOf("move.mutate({ listId, itemId, to");
    expect(source.slice(move - 120, move)).toMatch(/if \(!rowGate\(`move:\$\{itemId\}`\)\) return;/);
  });

  /* A review's Publish: the second press's "already reviewed" was the answer
     heard, so the form stayed open over a review that had been saved. */
  it("is what a review's Publish asks before sending", () => {
    const source = readFileSync(resolve(__dirname, "../components/reviews/ReviewDialog.tsx"), "utf8");
    const start = source.indexOf("const submit = (event: React.FormEvent) => {");
    const send = source.indexOf("const fields = {", start);
    expect(source.slice(start, send)).toMatch(/if \(!gate\(pending\)\) return;/);
  });

  /* Forms the server takes once: a double-click's second answer, "there is
     already a return in progress", was said beside "Approved"
     (`.scratch/return-double.mjs`). */
  it.each([
    ["../components/account/LineReturn.tsx", "ask.mutate({ reference, orderItemId: line.id"],
    ["../components/account/OrderWarranty.tsx", "file.mutate({ reference, orderItemId: chosen"],
    ["../components/product/PriceOfferPanel.tsx", "request.mutate({ variantId: numericId"],
    ["../components/product/SubscribePanel.tsx", "create.mutate({ variantId: Number(variant.id)"],
  ])("%s asks before %s", (file, send) => {
    const source = readFileSync(resolve(__dirname, file), "utf8");
    const at = source.indexOf(send);
    expect(at, `${send} is not in ${file}`).toBeGreaterThan(-1);
    expect(source.slice(Math.max(0, at - 260), at)).toMatch(/if \(!gate\([a-zA-Z]+\.isPending\)\) return;/);
  });

  /* The help centre's act cards — return it, cancel the order, cancel an
     item, buy again: a double-click on "Cancel the order" cancelled it and
     then said "This order is already closed", the second press's answer
     (`.scratch/act-double.mjs`); buying the whole order again put it in the
     bag twice. */
  it("is what a help card's Confirm asks before acting", () => {
    const source = readFileSync(resolve(__dirname, "../components/help/SelfHelp.tsx"), "utf8");
    expect(source).toMatch(/onClick=\{\(\) => \{ if \(gate\(pending\)\) run\(\); \}\}/);
    expect(source).not.toMatch(/onClick=\{run\}/);
    const order = readFileSync(resolve(__dirname, "../components/account/OrderActions.tsx"), "utf8");
    const again = order.indexOf("again.mutate({ reference, cartId })");
    expect(order.slice(again - 80, again)).toMatch(/if \(gate\(again\.isPending\)\)/);
  });

  /* "Send it again" under every emailed code — signing up, signing in with a
     code, the reset — is one button for all three. */
  it("is what a code's Send it again asks", () => {
    const source = readFileSync(resolve(__dirname, "../components/auth/AuthForm.tsx"), "utf8");
    const start = source.indexOf("export function NotArrived(");
    const part = source.slice(start, source.indexOf("\n}\n", start));
    expect(part).toMatch(/onClick=\{\(\) => \{ if \(gate\(resendDisabled\)\) onResend\(\); \}\}/);
  });

  it("is what the confirmation dialog's button asks", () => {
    const dialog = readFileSync(resolve(__dirname, "../components/ui/ConfirmDialog.tsx"), "utf8");
    /* Fresh for each opening: the removal question is one dialog site-wide. */
    expect(dialog).toContain("usePressGate(open)");
    expect(dialog).not.toMatch(/onClick=\{onConfirm\}/);
  });
});
