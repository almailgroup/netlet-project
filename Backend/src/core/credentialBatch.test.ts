/**
 * A sign-in, a code or a reset is counted however it is sent.
 *
 * tRPC reads the procedures a request names from the last segment of its path,
 * decoded, split at its commas — so `auth.login,auth.login?batch=1` is two
 * sign-ins, and so are `auth.login%2Cauth.login` and `x/auth.login`. The
 * coarse limiters were mounted on the bare path (`/api/trpc/auth.login`),
 * which none of those spellings matches, so one request could carry fifty
 * guesses past the address ceiling. (The Postgres throttle counted after it
 * checked, too, until `services/heldTries.ts`.)
 * Driven through the real app, with no database: what is asserted is the
 * refusal, which comes before anything is looked up.
 */
import type { AddressInfo } from "node:net";
import type { Server } from "node:http";
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";

let server: Server;
let base = "";

/* A fresh app for each test, so each starts with its own ceilings: a refused
   batch of two sign-ins is two failures counted, rightly. */
beforeEach(async () => {
  vi.stubEnv("JWT_SECRET", "a-test-secret-for-signing-sessions-0123456789");
  vi.stubEnv("DATABASE_URL", "");
  vi.resetModules();
  const { createApp } = await import("./app.js");
  server = createApp().listen(0);
  await new Promise(resolve => server.once("listening", resolve));
  base = `http://127.0.0.1:${(server.address() as AddressInfo).port}`;
});

afterEach(() => new Promise<void>(resolve => server.close(() => resolve())));

const signIn = { json: { email: "nobody@example.com", password: "a-wrong-password" } };

/** Posts a batch and answers each call's error message, or "ok". */
async function batch(path: string, inputs: unknown[]): Promise<string[]> {
  const body = Object.fromEntries(inputs.map((input, index) => [String(index), input]));
  const response = await fetch(`${base}/api/trpc/${path}?batch=1`, {
    method: "POST",
    headers: { "content-type": "application/json" },
    body: JSON.stringify(body),
  });
  const answers = (await response.json()) as Array<{ error?: { json?: { message?: string } } }>;
  return answers.map(answer => answer.error?.json?.message ?? "ok");
}

describe("credential calls inside a batch", () => {
  it("refuses a batch that names more than one, however the comma is written", async () => {
    expect(await batch("auth.login,auth.login", [signIn, signIn])).toEqual(["auth.tooManyAttempts", "auth.tooManyAttempts"]);
    expect(await batch("auth.login%2Cauth.login", [signIn, signIn])).toEqual(["auth.tooManyAttempts", "auth.tooManyAttempts"]);
    expect(await batch("auth.login,auth.codeSignIn", [signIn, { json: { email: "x@example.com", code: "123456" } }]))
      .toEqual(["auth.tooManyAttempts", "auth.tooManyAttempts"]);
  });

  it("refuses a pile of the changes that ask for the password again", async () => {
    /* An administrator's own password, asked for before a member's email or a
       store's payout account changes (`services/reconfirm.ts`). */
    const change = { json: { userId: 1, confirm: "a-guess" } };
    for (const name of ["team.editMember", "inventory.vendors.updateProfile"]) {
      expect(await batch(`${name},${name}`, [change, change])).toEqual(["auth.tooManyAttempts", "auth.tooManyAttempts"]);
    }
  });

  it("names only calls the server has", async () => {
    /* A misspelt name would guard nothing and say nothing. */
    const { CREDENTIAL_PROCEDURES } = await import("./security.js");
    const { appRouter } = await import("../routes/index.js");
    const known = (appRouter as unknown as { _def: { procedures: Record<string, unknown> } })._def.procedures;
    expect(CREDENTIAL_PROCEDURES.size).toBeGreaterThan(20);
    expect([...CREDENTIAL_PROCEDURES].filter(name => !(name in known))).toEqual([]);
  });

  it("counts a sign-in toward the address ceiling however its path is spelled", async () => {
    /* The ceiling is twenty failed sign-ins a quarter hour from one address. */
    for (let sent = 0; sent < 20; sent += 1) {
      const [answer] = await batch("auth.login", [signIn]);
      expect(answer).not.toBe("auth.tooManyAttempts");
    }
    expect(await batch("auth.login", [signIn])).toEqual(["auth.tooManyAttempts"]);
    expect(await batch("auth.logout,auth.login", [{ json: null }, signIn])).toEqual(["auth.tooManyAttempts", "auth.tooManyAttempts"]);
    expect(await batch("auth%2Elogin", [signIn])).toEqual(["auth.tooManyAttempts"]);
    expect(await batch("anything/auth.login", [signIn])).toEqual(["auth.tooManyAttempts"]);
  });

  it("refuses a batch over fifty calls", async () => {
    const response = await fetch(`${base}/api/trpc/${Array.from({ length: 51 }, () => "ai.available").join(",")}?batch=1`);
    expect(response.status).toBe(400);
  });
});
