import { describe, expect, it, vi } from "vitest";
import { createElement } from "react";
import { renderToStaticMarkup } from "react-dom/server";
import { Router } from "wouter";

/*
 * Preferences, on the owner's word: no delivery area (where an order goes is
 * the cart's and the header's address book), and the options compact — two
 * cards of rows, each switch a real switch beside its words.
 */
const buzz = vi.hoisted(() => ({ can: true }));

vi.mock("@/lib/trpc", () => ({
  trpc: {
    customer: {
      notifications: {
        list: {
          useQuery: () => ({
            data: [{ kind: "delivery_update", enabled: true }, { kind: "price_drop", enabled: false }],
            isLoading: false,
            isError: false,
            refetch: () => {},
          }),
        },
        set: { useMutation: () => ({ mutate: () => {}, isPending: false }) },
      },
    },
  },
}));
vi.mock("@/hooks/useTranslation", () => ({
  useTranslation: () => ({ t: (key: string) => key, locale: "en", isArabic: false }),
}));
vi.mock("@/lib/haptics", () => ({
  canBuzz: () => buzz.can,
  hapticsOn: () => true,
  pressHaptic: () => {},
  setHapticsOn: () => {},
}));

const { AccountPreferences } = await import("./AccountPreferences");

function draw(): string {
  return renderToStaticMarkup(createElement(Router, { ssrPath: "/account/preferences" }, createElement(AccountPreferences)));
}

describe("AccountPreferences", () => {
  it("has no delivery area", () => {
    const html = draw();
    expect(html).not.toContain("account.deliveryArea");
    expect(html).not.toContain("delivery.governorate");
    expect(html).not.toContain("delivery.selectGovernorate");
  });

  it("draws the notice groups and the device's settings as two cards of rows", () => {
    const html = draw();
    expect(html).toContain("notify.title");
    expect(html).toContain("prefs.thisDevice");
    for (const group of ["orders", "deals", "personal", "recommendations", "account"]) {
      expect(html).toContain(`notify.cat.${group}.title`);
    }
    expect(html).toContain("storage.title");
    expect(html).toContain("storage.clear");
  });

  it("makes every choice a switch named by its row's title", () => {
    const html = draw();
    /* Four notice groups that can be switched off, and haptics. */
    expect(html.match(/role="switch"/g)).toHaveLength(5);
    expect(html.match(/class="switch[ "]/g)).toHaveLength(5);
    expect(html).toContain('aria-labelledby="notify-orders-title"');
    expect(html).toContain('aria-labelledby="haptics-title"');
    /* The shopper's own answers: orders on, deals off. */
    expect(html).toMatch(/id="notify-orders"[^>]*checked/);
    expect(html).not.toMatch(/id="notify-deals"[^>]*checked/);
    /* Account and security cannot be switched off and says so. */
    expect(html).toContain("notify.alwaysOn");
  });

  it("leaves haptics out where the browser cannot buzz", () => {
    buzz.can = false;
    try {
      const html = draw();
      expect(html).not.toContain("haptics.title");
      expect(html.match(/role="switch"/g)).toHaveLength(4);
    } finally {
      buzz.can = true;
    }
  });
});
