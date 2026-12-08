/**
 * NetLet's hourly call, driven through the Worker's own `scheduled` handler
 * with the network replaced, so what Cloudflare's cron trigger does is what
 * is tested.
 */
import { afterEach, describe, expect, it, vi } from "vitest";
import worker from "./index.js";
import { callHourly, HOURLY_PATH } from "./hourly.js";

type Call = { url: string; authorization: string | null };

function recorder(status = 200) {
  const calls: Call[] = [];
  const fetcher = (async (input: RequestInfo | URL, init?: RequestInit) => {
    calls.push({ url: String(input), authorization: new Headers(init?.headers).get("authorization") });
    return new Response("{}", { status });
  }) as typeof fetch;
  return { calls, fetcher };
}

afterEach(() => vi.unstubAllGlobals());

describe("the hourly call", () => {
  it("asks NetLet's own endpoint with the scheduler's secret", async () => {
    const { calls, fetcher } = recorder();
    expect(await callHourly({ NETLET_CRON_SECRET: "s".repeat(40) }, fetcher)).toEqual({ called: true, status: 200 });
    expect(calls).toEqual([{ url: `https://netlet.net${HOURLY_PATH}`, authorization: `Bearer ${"s".repeat(40)}` }]);
  });

  it("calls nothing without the secret", async () => {
    const { calls, fetcher } = recorder();
    expect(await callHourly({}, fetcher)).toEqual({ called: false });
    expect(await callHourly({ NETLET_CRON_SECRET: "  " }, fetcher)).toEqual({ called: false });
    expect(calls).toEqual([]);
  });

  it("sends the secret only to an https origin", async () => {
    const { calls, fetcher } = recorder();
    expect(await callHourly({ NETLET_CRON_SECRET: "s".repeat(40), NETLET_ORIGIN: "http://netlet.net" }, fetcher)).toEqual({ called: false });
    expect(await callHourly({ NETLET_CRON_SECRET: "s".repeat(40), NETLET_ORIGIN: "https://evil.example/path" }, fetcher)).toEqual({ called: false });
    expect(calls).toEqual([]);
    expect(await callHourly({ NETLET_CRON_SECRET: "s".repeat(40), NETLET_ORIGIN: "https://staging.netlet.net/" }, fetcher)).toEqual({ called: true, status: 200 });
    expect(calls[0].url).toBe(`https://staging.netlet.net${HOURLY_PATH}`);
  });

  it("never throws, whatever NetLet answers", async () => {
    vi.spyOn(console, "error").mockImplementation(() => {});
    expect(await callHourly({ NETLET_CRON_SECRET: "s".repeat(40) }, recorder(500).fetcher)).toEqual({ called: true, status: 500 });
    const down = (async () => { throw new TypeError("network"); }) as typeof fetch;
    expect(await callHourly({ NETLET_CRON_SECRET: "s".repeat(40) }, down)).toEqual({ called: true, status: 0 });
  });

  it("is what the Worker's cron trigger runs", async () => {
    const { calls, fetcher } = recorder();
    vi.stubGlobal("fetch", fetcher);
    const waited: Promise<unknown>[] = [];
    worker.scheduled({}, { NETLET_CRON_SECRET: "s".repeat(40) }, { waitUntil: promise => waited.push(promise) });
    await Promise.all(waited);
    expect(calls.map(call => call.url)).toEqual([`https://netlet.net${HOURLY_PATH}`]);
  });
});
