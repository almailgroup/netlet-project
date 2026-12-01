/**
 * Turning email off is what "Notify me" then promises.
 *
 * "Notify me when back in stock" says how the notice will arrive — the inbox,
 * and email only while email can reach the shopper (`customer.follows.reach`,
 * kept five minutes) — so it never promises an email that will not come. The
 * email switch wrote only its own answer, so for five minutes after turning
 * email off the toast still said an email would come.
 */
import { readFileSync } from "node:fs";
import { resolve } from "node:path";
import { describe, expect, it } from "vitest";

describe("the email switch", () => {
  it("reads again how a reminder would reach the shopper", () => {
    const source = readFileSync(resolve(__dirname, "AccountNotifications.tsx"), "utf8");
    const start = source.indexOf("trpc.notifications.setEmail.useMutation");
    expect(start).toBeGreaterThan(-1);
    const handler = source.slice(source.indexOf("onSuccess", start), source.indexOf("onError", start));
    expect(handler).toContain("utils.customer.follows.reach.invalidate()");
  });
});
