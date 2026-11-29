/**
 * The home page's personal rails draw what the page waited for.
 *
 * The page holds its shelves until both personal rails have answered
 * (`homeShelvesShown`), and then drew the rails, which asked for themselves.
 * For a signed-in shopper the bag's id arrives after the first render, so the
 * rails asked a different question from the one the page had waited on, and
 * their answers landed after the shelves and pushed them down: a layout shift
 * of 0.185 on a phone, found by the overnight sweep signed in at 390. The page
 * hands its two reads to the rails now, and a rail asks for itself only when
 * nothing is handed in (/saved).
 */
import { readFileSync } from "node:fs";
import { describe, expect, it } from "vitest";

describe("the home page's personal rails", () => {
  const home = readFileSync(new URL("./Home.tsx", import.meta.url), "utf8");
  const rail = readFileSync(new URL("../components/product/RecommendedRail.tsx", import.meta.url), "utf8");

  it("are handed the reads the page waited for", () => {
    expect(home).toMatch(/<RecommendedRail deals quiet asked=\{forYouDeals\}/);
    expect(home).toMatch(/<RecommendedRail quiet asked=\{forYou\}/);
  });

  it("ask for themselves only when nothing is handed in", () => {
    expect(rail).toMatch(/const own = useForMe\(deals, !asked\);/);
    expect(rail).toMatch(/const query = asked \?\? own;/);
    expect(rail).toMatch(/\{ enabled, refetchOnWindowFocus: false, refetchOnReconnect: false \}/);
  });
});
