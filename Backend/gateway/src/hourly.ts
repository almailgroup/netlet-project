/**
 * NetLet's hourly call (auto purchase, migration 0095).
 *
 * A shopper sets an auto purchase for an hour of a Kuwaiti day, and Vercel's
 * own scheduler runs once a day on NetLet's plan. Cloudflare's runs on any
 * cron for nothing, and this Worker is already deployed, so its cron trigger
 * (`wrangler.toml`, a few minutes past every hour) asks NetLet's server to
 * place every plan whose hour has come.
 *
 * The call carries NetLet's scheduler secret, the one Vercel's daily call
 * carries: `NETLET_CRON_SECRET` here, the same value as `CRON_SECRET` on
 * Vercel. Unset, the Worker calls nothing — plans then run once a day from
 * Vercel's call, which is the backstop either way.
 */

/** The endpoint, on NetLet's own server. */
export const HOURLY_PATH = "/api/cron/auto-purchase";

/** Where NetLet is served. A deployment elsewhere sets `NETLET_ORIGIN`. */
export const DEFAULT_ORIGIN = "https://netlet.net";

export type HourlyEnv = {
  /** Secret: the same value as NetLet's own `CRON_SECRET`. `wrangler secret put NETLET_CRON_SECRET`. */
  NETLET_CRON_SECRET?: string;
  /** NetLet's address, scheme and host; `DEFAULT_ORIGIN` when unset. */
  NETLET_ORIGIN?: string;
};

export type HourlyResult = { called: false } | { called: true; status: number };

/** Ask NetLet to run what is due. Never throws: a failed hour is logged, and the next one asks again. */
export async function callHourly(env: HourlyEnv, fetcher: typeof fetch = fetch): Promise<HourlyResult> {
  const secret = env.NETLET_CRON_SECRET?.trim();
  if (!secret) return { called: false };
  const origin = (env.NETLET_ORIGIN?.trim() || DEFAULT_ORIGIN).replace(/\/+$/, "");
  /* Only an https address of NetLet's own: the secret goes in the header. */
  if (!/^https:\/\/[a-z0-9.-]+(:\d+)?$/i.test(origin)) {
    console.error("[hourly] NETLET_ORIGIN is not an https origin; nothing called");
    return { called: false };
  }
  try {
    const response = await fetcher(`${origin}${HOURLY_PATH}`, {
      headers: { authorization: `Bearer ${secret}` },
      signal: AbortSignal.timeout(50_000),
    });
    if (!response.ok) console.error(`[hourly] NetLet answered ${response.status}`);
    return { called: true, status: response.status };
  } catch (error) {
    console.error(`[hourly] NetLet could not be reached: ${error instanceof Error ? error.name : "error"}`);
    return { called: true, status: 0 };
  }
}
