/** How long a session lasts, and when it stops (`Shared/auth/sessionRules.ts`). */
import { describe, expect, it } from "vitest";
import { ADMIN_SESSION, PORTAL_SESSION, SHOPPER_SESSION, SHORT_SESSION, legacyAllowed, lifetimeFor, sessionSideFor, standing, wantsTouch } from "./sessionRules.js";

const DAY = 24 * 60 * 60 * 1000;

describe("a session's clocks", () => {
  it("are an administrator's shortest, a portal's shorter than a shopper's", () => {
    expect(lifetimeFor({ side: "admin", admin: true, remembered: true })).toBe(ADMIN_SESSION);
    expect(lifetimeFor({ side: "app", admin: true, remembered: true })).toBe(ADMIN_SESSION);
    expect(lifetimeFor({ side: "vendor", admin: false, remembered: true })).toBe(PORTAL_SESSION);
    expect(lifetimeFor({ side: "delivery", admin: false, remembered: true })).toBe(PORTAL_SESSION);
    expect(lifetimeFor({ side: "shop", admin: false, remembered: true })).toBe(SHOPPER_SESSION);
    expect(lifetimeFor({ side: "shop", admin: false, remembered: false })).toBe(SHORT_SESSION);
  });

  it("stand while neither has run out and nobody ended it", () => {
    const now = new Date("2026-12-20T12:00:00Z");
    const row = { createdAt: new Date(now.getTime() - 10 * DAY), lastSeenAt: new Date(now.getTime() - DAY), expiresAt: new Date(now.getTime() + DAY), endedAt: null };
    expect(standing(row, SHOPPER_SESSION, now)).toBe("live");
    expect(standing({ ...row, endedAt: now }, SHOPPER_SESSION, now)).toBe("ended");
    expect(standing({ ...row, createdAt: new Date(now.getTime() - 4 * DAY), lastSeenAt: new Date(now.getTime() - 3 * DAY) }, ADMIN_SESSION, now)).toBe("idle");
    expect(standing({ ...row, expiresAt: now }, SHOPPER_SESSION, now)).toBe("expired");
    /* A row written for a longer life is held to the account's clock now. */
    expect(standing(row, ADMIN_SESSION, now)).toBe("expired");
  });

  it("are written down again at most every few minutes", () => {
    const now = new Date("2026-12-20T12:00:00Z");
    expect(wantsTouch(new Date(now.getTime() - 60_000), now)).toBe(false);
    expect(wantsTouch(new Date(now.getTime() - 6 * 60_000), now)).toBe(true);
  });
});

describe("which kind of sign-in a request starts", () => {
  it("is the portal's own address, else the shop in a browser, else the app", () => {
    expect(sessionSideFor("admin", true)).toBe("admin");
    expect(sessionSideFor(null, true)).toBe("shop");
    expect(sessionSideFor(null, false)).toBe("app");
  });
});

describe("a sign-in from before sessions were kept", () => {
  it("stands until somebody signs out everywhere after it", () => {
    const reset = new Date("2026-12-20T12:00:00Z");
    expect(legacyAllowed(reset.getTime() - 1000, null)).toBe(true);
    expect(legacyAllowed(reset.getTime() - 1000, reset)).toBe(false);
    expect(legacyAllowed(reset.getTime() + 1000, reset)).toBe(true);
  });
});
