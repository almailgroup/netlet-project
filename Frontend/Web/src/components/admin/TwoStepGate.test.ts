/**
 * The portal's two-step gate keeps itself drawn while the backup codes are on
 * screen. Turning two-step on lifts the hold on the server, and the gate's
 * own refresh of who is asking then opened the portal over ten codes shown
 * only once, before anybody could save them — found by the browser walk,
 * whose "I've saved them" vanished under it. Reads the source, as the other
 * guards here do: the frame's whole sign-in is too much to render in a test.
 */
import { readFileSync } from "node:fs";
import { fileURLToPath } from "node:url";
import { describe, expect, it } from "vitest";

const read = (path: string) => readFileSync(fileURLToPath(new URL(path, import.meta.url)), "utf8");
const shell = read("./AdminShell.tsx");
const gate = read("./TwoStepGate.tsx");
const setup = read("../account/SignInSecurity.tsx");

describe("the two-step gate while the backup codes are shown", () => {
  it("is kept by the frame until the codes are saved", () => {
    expect(shell).toMatch(/twoStepHeldBack\(actor\)\s*\?\?\s*gateKept/);
    expect(shell).toMatch(/onCodesShown=\{\(\) => setGateKept\(side\)\}/);
    expect(shell).toMatch(/onDone=\{\(\) => setGateKept\(null\)\}/);
  });

  it("says the codes are shown before anything is read again", () => {
    const confirm = setup.slice(setup.indexOf("trpc.auth.twoStepConfirm.useMutation"));
    const success = confirm.slice(0, confirm.indexOf("}),"));
    expect(success.indexOf("onCodesShown?.()")).toBeGreaterThan(-1);
    expect(success.indexOf("onCodesShown?.()")).toBeLessThan(success.indexOf("refresh()"));
  });

  it("opens the portal only from the saved codes' press", () => {
    expect(gate).toMatch(/onTurnedOn=\{\(\) => \{ onDone\?\.\(\); void utils\.invalidate\(\); \}\}/);
  });
});
