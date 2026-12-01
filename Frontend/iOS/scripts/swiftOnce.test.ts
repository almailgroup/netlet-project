import { readFileSync } from "node:fs";
import path from "node:path";
import { describe, expect, it } from "vitest";

/* A press that adds to the bag is made one at a time. Buy again on an opened
   order's bar puts the chosen items in one after another, a round trip each,
   with nothing on screen until the last: pressed again in that second or two
   it started a second run and every item went in twice. The website's bar
   held the second press (`buying`); the app's started a task per press. */
const IOS = path.resolve(import.meta.dirname, "..");

describe("the app's Buy again", () => {
  const source = readFileSync(path.join(IOS, "NetLet/Views/Account/OrdersView.swift"), "utf8");

  it("holds a second press while the first is still adding", () => {
    const start = source.indexOf("case .buyAgain:");
    expect(start).toBeGreaterThan(-1);
    const body = source.slice(start, source.indexOf("case .help:", start));
    const guard = body.indexOf("guard !rebuying else { return }");
    expect(guard).toBeGreaterThan(-1);
    expect(guard).toBeLessThan(body.indexOf("Task {"));
    expect(body).toContain("rebuying = false");
  });
});

/* "Talk to a person" in the order's help and the help centre: the button greys
   out on `opening`, which its task sets, so two taps that both got in before
   the task ran each opened a conversation — the website opened two from one
   double-click (`pressGate.test.ts`). Each hand-over returns at once while one
   is already opening. */
describe("the app's hand-over to a person", () => {
  it.each(["NetLet/Views/Account/OrderAfterSales.swift", "NetLet/Views/Account/SelfHelpViews.swift"])("%s hands over once", file => {
    const source = readFileSync(path.join(IOS, file), "utf8");
    const start = source.indexOf("private func handOver() async {");
    expect(start).toBeGreaterThan(-1);
    const head = source.slice(start, source.indexOf("opening = true", start));
    expect(head).toContain("guard !opening else { return }");
  });
});

/* The app's forms the server takes once: each sets its busy flag inside the
   send's task, so two taps that both got in before the first ran sent twice,
   and the second's "there is already one" was said after the first's success —
   the website's double-click (`pressGate.test.ts`). Each returns at once while
   one is already sending. */
describe("the app's one-shot forms", () => {
  it.each([
    ["NetLet/Views/Account/OrderCarePanels.swift", "private func submit() async {", "sending"],
    ["NetLet/Views/Account/OrderActions.swift", "private func send() async {", "sending"],
    ["NetLet/Views/Account/OrderAfterSales.swift", "private func send() async {", "sending"],
    ["NetLet/Views/Reviews/ReviewSheet.swift", "private func submit() async {", "sending"],
    ["NetLet/Views/Info/GiftListsView.swift", "private func claim(_ variant: ProductVariant?) async {", "working"],
    /* The help centre's act card: a second "Cancel the order" said "already closed" over the first. */
    ["NetLet/Views/Account/SelfHelpViews.swift", "private func run() async {", "working"],
  ])("%s sends once", (file, signature, flag) => {
    const source = readFileSync(path.join(IOS, file), "utf8");
    const start = source.indexOf(signature);
    expect(start, `${signature} is not in ${file}`).toBeGreaterThan(-1);
    const head = source.slice(start, source.indexOf(`${flag} = true`, start));
    expect(head).toContain(`guard !${flag} else { return }`);
  });
});

/* Presses that only send, and stay pressable while the answer is on its way:
   a second tap during the round trip sent a second code, withdrew a claim
   twice (the second refused after "withdrawn") or said "Marked as answered"
   twice — the website's `sendOnce`. Each returns at once while one is going. */
describe("the app's one-press sends", () => {
  it.each([
    ["NetLet/ViewModels/AuthViewModel.swift", "func resend() async {", "guard resendWait == 0, !resending else { return }"],
    ["NetLet/ViewModels/PhoneSignInModel.swift", "func resend() async {", "guard !resending else { return }"],
    ["NetLet/Views/Account/OrderAfterSales.swift", "private func withdraw(_ id: Int) async {", "guard withdrawing == nil else { return }"],
    ["NetLet/Views/Account/SupportView.swift", "if data.status != \"resolved\" {", "guard !resolving else { return }"],
    ["NetLet/Views/Portal/PortalHelpDeskViews.swift", "private func resolve() async {", "guard !busy else { return }"],
    /* No flag at all: a second tap's "already withdrawn" followed the first. */
    ["NetLet/Views/Product/ProductPanels.swift", "Button(l.t(\"offers.withdraw\")) {", "guard !withdrawing else { return }"],
  ])("%s sends once", (file, from, guard) => {
    const source = readFileSync(path.join(IOS, file), "utf8");
    const start = source.indexOf(from);
    expect(start, `${from} is not in ${file}`).toBeGreaterThan(-1);
    expect(source.slice(start, start + 600)).toContain(guard);
  });
});

