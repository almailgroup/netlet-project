/**
 * Every procedure the demo build can reach must have a demo answer.
 *
 * `demoLink` throws for an unhandled path, so a procedure added to the router
 * and wired to a button — but not listed there — turns that button into an
 * error in the demo. That is exactly how "New product" came to throw: the
 * procedure existed, the button existed, and nothing compared the two lists.
 *
 * The paths come from tRPC's own registry rather than a regex over the source,
 * because a parser that mis-tracks nesting reports the wrong names and a guard
 * that lies is worse than no guard.
 */
import { readFileSync } from "node:fs";
import path from "node:path";
import { describe, expect, it } from "vitest";
import { appRouter } from "./index.js";

const ROOT = path.resolve(import.meta.dirname, "../../..");

/**
 * Procedures the demo never reaches, with the reason.
 *
 * Auth is the storefront's own path and `demoLink` answers what it needs;
 * `search.refine` requires the AI gateway and falls back to local filtering by
 * design, which is behaviour worth keeping in the demo rather than faking.
 */
const NOT_IN_DEMO = new Set([
  /* What is left before a shop opens: the demo is a shop that has, so there is no list to draw. */
  "inventory.launch",
  "auth.login",
  "auth.register",
  // Registering needs a server to send the code and take it back.
  "auth.verifyEmail",
  "auth.resendCode",
  "auth.logout",
  // The demo has no backend and no mail: there is nothing to send from.
  "auth.requestPasswordReset",
  // Reached only from a reset link in a mail the demo never sent.
  "auth.completeReset",
  // Reached only with the code in that same mail.
  "auth.resetWithCode",
  // Signing in by an emailed code needs a server to send the code.
  "auth.codeStart",
  "auth.codeSignIn",
  // Face ID signs with a key in the phone's Secure Enclave; there is nothing
  // for a recording to sign with, and the app's tests stand in for the phone.
  "auth.biometricChallenge",
  "auth.biometricSignIn",
  "auth.biometricRegister",
  "auth.biometricKeys",
  "auth.biometricRemove",
  "auth.me",
  "search.refine",
  // The demo is one address with no portals of its own to hand a sign-in on to.
  "auth.portalPass",
  "auth.portalHandoff",
  // Authorised devices are a real administrator's real devices: the demo's
  // portal has no sign-in and no owner, and never asks.
  "devices.access",
  "devices.request",
  "devices.codeStart",
  "devices.codeVerify",
  "devices.desk",
  "devices.waiting",
  "devices.decide",
  "devices.removeOthers",
  "devices.rename",
  "devices.clearSignIns",
  // Two-step sign-in and the session list answer "not open" in the demo
  // (`auth.twoStep`, `auth.sessions`), so nothing draws a press for these: a
  // guest has no account to set two-step up on and no sessions to end.
  "auth.twoStepVerify",
  "auth.twoStepBegin",
  "auth.twoStepConfirm",
  "auth.twoStepNewCodes",
  "auth.twoStepOff",
  "inventory.people.resetTwoStep",
  "auth.endSession",
  "auth.endOtherSessions",
]);

describe("demo mode", () => {
  it("answers every procedure it can be asked", () => {
    const demo = readFileSync(path.join(ROOT, "Frontend/Web/src/lib/demoLink.ts"), "utf-8");
    const exposed = Object.keys((appRouter as unknown as { _def: { procedures: Record<string, unknown> } })._def.procedures);

    expect(exposed.length).toBeGreaterThan(20);

    const missing = exposed
      .filter(name => !NOT_IN_DEMO.has(name))
      .filter(name => !demo.includes(`"${name}"`));

    expect(missing).toEqual([]);
  });
});
