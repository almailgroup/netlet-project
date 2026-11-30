/**
 * A press that spends points reads the account again when it fails.
 *
 * The server commits and then answers, so a failure may be an answer lost on
 * its way back: months bought, or points converted, that the page never heard
 * of. Left showing the old balance under "could not be reached, try again",
 * the next press buys the months a second time. After any failure the card
 * asks again what the account holds, so a retry is made over the truth.
 */
import { readFileSync } from "node:fs";
import { resolve } from "node:path";
import { describe, expect, it } from "vitest";

const read = (file: string) => readFileSync(resolve(__dirname, file), "utf8");

/** The `onError` handler's own text, up to the end of the mutation's options. */
function onError(source: string, mutation: string): string {
  const start = source.indexOf(mutation);
  expect(start, `${mutation} is not sent here`).toBeGreaterThan(-1);
  const options = source.slice(start, source.indexOf("\n  });", start));
  const at = options.indexOf("onError");
  expect(at, `${mutation} has no onError`).toBeGreaterThan(-1);
  return options.slice(at);
}

describe("a spend that failed", () => {
  it("reads the membership and the points again", () => {
    const handler = onError(read("MembershipCard.tsx"), "trpc.membership.buy.useMutation");
    expect(handler).toContain("utils.membership.mine.invalidate()");
    expect(handler).toContain("utils.rewards.mine.invalidate()");
  });

  it("reads the points again after a conversion", () => {
    const handler = onError(read("PointsWallet.tsx"), "trpc.rewards.cashOut.useMutation");
    expect(handler).toContain("utils.rewards.mine.invalidate()");
  });
});
