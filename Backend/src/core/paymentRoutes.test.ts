/**
 * The two addresses a payment gateway reaches (0099), served by the real app:
 * a notice that does not prove itself is turned away and reaches nothing, and
 * the return is an ordinary page on NetLet whatever it was sent.
 */
import type { AddressInfo } from "node:net";
import type { Server } from "node:http";
import { afterAll, beforeAll, describe, expect, it, vi } from "vitest";

let server: Server;
let base = "";
let connect: typeof import("./paymentGateways.js").connectGateway;
const heard: { rawBody: string }[] = [];

beforeAll(async () => {
  vi.stubEnv("JWT_SECRET", "a-test-secret-for-signing-sessions-0123456789");
  vi.resetModules();
  const { createApp } = await import("./app.js");
  ({ connectGateway: connect } = await import("./paymentGateways.js"));
  server = createApp().listen(0);
  await new Promise(resolve => server.once("listening", resolve));
  base = `http://127.0.0.1:${(server.address() as AddressInfo).port}`;
}, 60_000);
afterAll(() => { connect?.(null); return new Promise<void>(resolve => server.close(() => resolve())); });

const notice = (provider: string, headers: Record<string, string> = {}) =>
  fetch(`${base}/api/payments/notice/${provider}`, { method: "POST", body: '{"id": "1"}', headers: { "content-type": "application/json", ...headers } });

describe("a gateway's notice", () => {
  it("has nowhere to go while no gateway is connected", async () => {
    expect((await notice("tahseel")).status).toBe(404);
    /* NetLet's own test page sends none. */
    expect((await notice("test")).status).toBe(404);
  });

  it("is turned away unless it proves itself, over the body exactly as sent", async () => {
    connect({
      provider: "tahseel", test: false, methods: ["knet"],
      start: async () => null, read: async () => null, refund: async () => ({ state: "done" }),
      notice: ({ rawBody, headers }) => {
        heard.push({ rawBody });
        return headers["x-signature"] === "good" ? { eventKey: "1", providerRef: "nobody" } : null;
      },
    });
    expect((await notice("tahseel")).status).toBe(401);
    expect((await notice("tahseel", { "x-signature": "good" })).status).toBe(200);
    expect(heard[0]!.rawBody).toBe('{"id": "1"}');
  });
});

describe("the way back from the gateway", () => {
  const back = (path: string, init: RequestInit = {}) => fetch(`${base}/api/payments/return/${path}`, { redirect: "manual", ...init });
  it("lands on the order's payment page, by a link or a posted form", async () => {
    for (const init of [{}, { method: "POST", body: "status=paid", headers: { "content-type": "application/x-www-form-urlencoded" } }]) {
      const answer = await back("NL-20261227-ABCDE", init);
      expect(answer.status).toBe(303);
      expect(answer.headers.get("location")).toBe("/pay/NL-20261227-ABCDE?back=1");
    }
  });
  it("never sends anybody somewhere the address says", async () => {
    expect((await back(encodeURIComponent("//evil.example"))).headers.get("location")).toBe("/account/orders");
  });
});
