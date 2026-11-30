import { describe, expect, it, vi } from "vitest";
import { createElement } from "react";
import { renderToStaticMarkup } from "react-dom/server";
import { Router } from "wouter";

/* The lookup's mutation as the test sets it: idle, or failed with a message. */
let lookup: Record<string, unknown> = {};
vi.mock("@/lib/trpc", () => {
  const node = (): unknown =>
    new Proxy(() => {}, {
      get(_target, key: string) {
        if (key === "useMutation") return () => ({ mutate: () => {}, isPending: false, isSuccess: false, data: undefined, error: null, ...lookup });
        if (key === "useQuery") return () => ({ data: undefined, isLoading: false });
        if (key === "useUtils") return () => node();
        if (key === "then") return undefined;
        return node();
      },
      apply() { return node(); },
    });
  return { trpc: node() };
});
vi.mock("@/hooks/useTranslation", () => ({
  useTranslation: () => ({ t: (key: string) => key, tError: (message: string) => `said:${message}`, locale: "en", isArabic: false }),
}));
vi.mock("@/hooks/useAuth", () => ({ useAuth: () => ({ isAuthenticated: false, loading: false }) }));
vi.mock("@/hooks/useDateFormat", () => ({ useDateFormat: () => () => "1 Nov" }));

const { OrderLookup } = await import("./Help");

function draw(state: Record<string, unknown> = {}) {
  lookup = state;
  return renderToStaticMarkup(createElement(Router, { ssrPath: "/help" }, createElement(OrderLookup)));
}

describe("help's order lookup", () => {
  /* Every failure read as "No order matches that number and email" — a
     request that never reached NetLet included. */
  it("says a failed request as what it was, never as no order found", () => {
    const html = draw({ error: { message: "Failed to fetch" } });
    expect(html).toContain("said:Failed to fetch");
    expect(html).not.toContain("help.lookupNone");
  });

  it("still says no order matched when the server found none", () => {
    expect(draw({ isSuccess: true, data: null })).toContain("help.lookupNone");
  });

  /* The browser's own "Please fill out this field" is in its language,
     not the page's; the form says its own problems under the boxes. */
  it("leaves no problem to the browser", () => {
    const html = draw();
    expect(html).toMatch(/<form[^>]*novalidate/i);
    expect(html).not.toMatch(/<input[^>]*\srequired/);
  });
});
