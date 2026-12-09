import { readFileSync } from "node:fs";
import { describe, expect, it } from "vitest";

/* The app's tests and its pictures read Auto purchase's recorded plans for
   a price rise the last run left out. A recording made after an earlier one
   was cut short read the raised price as the agreed one, so nothing was left
   out, and only the Mac found it. This reads the same file here. */
const DEMO = new URL("../NetLet/Resources/Demo/", import.meta.url);
const read = (name: string) => JSON.parse(readFileSync(new URL(`demo.${name}.json`, DEMO), "utf8")).result.data.json;

describe("Auto purchase's recorded plans", () => {
  it("hold a weekly plan whose last run left the eggs out at a higher price", () => {
    const mine = read("autoPurchase.mine");
    expect(mine.ready).toBe(true);
    expect(mine.plans).toHaveLength(2);
    const weekly = mine.plans.find((plan: { repeat: string }) => plan.repeat === "weekly");
    const risen = weekly.items.find((item: { leftOut: string | null }) => item.leftOut === "priceRose");
    expect(risen, "no item left out for its price").toBeTruthy();
    expect(Number(risen.priceNow)).toBeGreaterThan(Number(risen.priceCeiling));
    const partial = weekly.runs.find((run: { outcome: string }) => run.outcome === "partial");
    expect(partial?.skipped.some((left: { item: number; reason: string }) => left.item === risen.id && left.reason === "priceRose")).toBe(true);
    expect(partial?.orderReference).toBeTruthy();
    expect(weekly.runs.some((run: { outcome: string }) => run.outcome === "placed")).toBe(true);
  });

  it("hold a paused one-off plan named by its product, in both languages", () => {
    const once = read("autoPurchase.mine").plans.find((plan: { repeat: string }) => plan.repeat === "once");
    expect(once.status).toBe("paused");
    expect(once.pausedReason).toBe("byShopper");
    expect(once.name).toBeNull();
    expect(once.items[0].titleAr).toBeTruthy();
    expect(once.items[0].titleAr).not.toBe(once.items[0].title);
  });
});
