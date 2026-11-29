import { describe, expect, it, vi } from "vitest";
import { readFileSync } from "node:fs";
import { createElement } from "react";
import { renderToStaticMarkup } from "react-dom/server";

vi.mock("@/hooks/useTranslation", () => ({
  useTranslation: () => ({ t: (key: string) => key, tError: (key: string) => key, locale: "en", isArabic: false }),
}));
vi.mock("@/hooks/useDateFormat", () => ({ useDateFormat: () => () => "1 Nov" }));

const { OrderChoices } = await import("./IssueCentre");

function draw(orders: Record<string, unknown>) {
  return renderToStaticMarkup(createElement(OrderChoices, {
    orders: { isLoading: false, isError: false, refetch: () => {}, ...orders } as never,
    onChoose: () => {},
  }));
}

describe("help's order picker", () => {
  /* A list that could not be read was an empty list with no way on — and in
     the app it said "You have no orders yet". */
  it("says the orders could not be read, with Try again, never 'no orders'", () => {
    const html = draw({ isError: true, data: undefined });
    expect(html).toContain("help.ordersFailed");
    expect(html).toContain("home.refreshCatalog");
    expect(html).toContain('role="alert"');
    expect(html).not.toContain("help.noOrders");
  });

  it("says there are none once the account is known to have none", () => {
    const html = draw({ data: { rows: [] } });
    expect(html).toContain("help.noOrders");
    expect(html).not.toContain("help.ordersFailed");
  });

  it("keeps the orders already drawn when asking again fails", () => {
    const html = draw({
      isError: true,
      data: { rows: [{ reference: "NL-20261101-QRTVW", placedAt: "2026-11-01T10:00:00Z", summary: { photos: [], first: { title: "Brass lamp" } } }] },
    });
    expect(html).toContain("Brass lamp");
    expect(html).not.toContain("help.ordersFailed");
  });
});

describe("a press in the help centre", () => {
  /* On a phone the eight issues fill the screen, so the order list a press
     opened was drawn below them, behind the tab bar: the press looked as
     though it had done nothing. Found by walking /help at 390. */
  const source = readFileSync(new URL("./IssueCentre.tsx", import.meta.url), "utf8");

  it("brings the step it opens into view, only after a press", () => {
    expect(source).toMatch(/if \(!pressed\.current\) return;/);
    expect(source).toMatch(/shown\.scrollIntoView\(\{ block: "start", behavior: still \? "auto" : "smooth" \}\);/);
    expect(source).toMatch(/\}, \[issue, reference\]\);/);
  });

  it("marks both presses: an issue and an order", () => {
    expect(source).toMatch(/const choose = \(next: HelpIssue \| null\) => \{ pressed\.current = next !== null;/);
    expect(source).toMatch(/onChoose=\{chooseOrder\}/);
  });
});
