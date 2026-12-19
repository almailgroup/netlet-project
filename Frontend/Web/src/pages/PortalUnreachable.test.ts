import { describe, expect, it, vi } from "vitest";
import { createElement } from "react";
import { renderToStaticMarkup } from "react-dom/server";

vi.mock("@/hooks/useTranslation", () => ({
  useTranslation: () => ({ t: (key: string) => key, tError: (key: string) => key, locale: "en", isArabic: false }),
  useMoney: () => () => "KWD 1.000",
}));

const { PortalUnreachable } = await import("./SignIn");

const draw = (error?: { message?: string } | null) => renderToStaticMarkup(createElement(PortalUnreachable, { onRetry: () => {}, error }));

describe("PortalUnreachable", () => {
  /* Found by the bug hunt's browser sweep: the admin portal's sign-in page,
     refused for asking too often, said "Check your connection" over a
     connection that was fine. */
  it("says a refusal for asking too often as the throttle, not the connection", () => {
    const page = draw({ message: "error.tooManyRequests" });
    expect(page).toContain("error.tooManyRequests");
    expect(page).not.toContain("common.loadFailedNote");
  });

  it("asks to check the connection when NetLet could not be reached", () => {
    expect(draw({ message: "Failed to fetch" })).toContain("common.loadFailedNote");
    expect(draw(null)).toContain("common.loadFailedNote");
  });
});
