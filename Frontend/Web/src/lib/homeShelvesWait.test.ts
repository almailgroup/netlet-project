import { readFileSync } from "node:fs";
import { describe, expect, it } from "vitest";
import { homeShelvesShown } from "./homeShelvesWait";

const base = { catalogReady: true, mayBePersonal: true, railsPending: true, waitedOut: false };

describe("when the home page draws its shelves", () => {
  it("never before the catalogue is in", () => {
    expect(homeShelvesShown({ ...base, catalogReady: false, mayBePersonal: false, railsPending: false, waitedOut: true })).toBe(false);
  });

  it("waits for the personal rails of a shopper who may have one", () => {
    expect(homeShelvesShown(base)).toBe(false);
    expect(homeShelvesShown({ ...base, railsPending: false })).toBe(true);
  });

  it("stops waiting once the wait is over", () => {
    expect(homeShelvesShown({ ...base, waitedOut: true })).toBe(true);
  });

  it("never waits for a shopper who cannot have a personal rail", () => {
    expect(homeShelvesShown({ ...base, mayBePersonal: false })).toBe(true);
  });

  /* Signed in on a phone, "Deals picked for you" arrived after the shelves
     and pushed them down by its own height: a layout shift of 0.13. */
  it("is what the home page asks before drawing its shelves", () => {
    const source = readFileSync(new URL("../pages/Home.tsx", import.meta.url), "utf8");
    expect(source).toMatch(/homeShelvesShown\(/);
    expect(source).toMatch(/useForMe\(true\)/);
    expect(source).toMatch(/useForMe\(false\)/);
    expect(source).toMatch(/const ready = homeShelvesShown\(/);
  });
});
