import { describe, expect, it } from "vitest";
import { chosenWay, minutesUntil, payWays } from "./payChoice";

const every = ["cod", "knet", "card", "apple_pay"] as const;

describe("the ways to pay at checkout", () => {
  it("draws the online ways as coming while nothing online is taken", () => {
    const ways = payWays({ codAvailable: true, shared: every, online: null });
    expect(ways.map(way => `${way.method}:${way.state}`)).toEqual(["cod:ready", "knet:soon", "card:soon", "apple_pay:soon"]);
    /* A way still coming is never the one an order is placed with. */
    expect(chosenWay(ways, "knet", "card")).toBe("cod");
  });

  it("offers what the gateway has and the stores take, and nothing as coming", () => {
    const ways = payWays({ codAvailable: true, shared: ["cod", "knet", "apple_pay"], online: { methods: ["knet", "card"] } });
    expect(ways).toEqual([{ method: "cod", state: "ready" }, { method: "knet", state: "ready" }]);
    expect(chosenWay(ways, "knet", "cod")).toBe("knet");
    expect(chosenWay(ways, null, null)).toBe("cod");
    expect(chosenWay(ways, "card", null)).toBe("cod");
  });

  it("starts on an online way where cash is refused, and on none where nothing can be used", () => {
    const refused = payWays({ codAvailable: false, shared: every, online: { methods: ["knet"] } });
    expect(refused[0]).toEqual({ method: "cod", state: "refused" });
    expect(chosenWay(refused, "cod", "cod")).toBe("knet");
    expect(chosenWay(payWays({ codAvailable: false, online: null }), null, "cod")).toBeNull();
    expect(chosenWay(payWays({ codAvailable: true, shared: ["card"], online: null }), null, "cod")).toBeNull();
  });

  it("counts the last minute as one and never below nothing", () => {
    expect(minutesUntil(new Date(90_000), 0)).toBe(2);
    expect(minutesUntil(new Date(1), 0)).toBe(1);
    expect(minutesUntil(new Date(0), 5_000)).toBe(0);
  });
});
