import { describe, expect, it, vi } from "vitest";
import { createElement } from "react";
import { renderToStaticMarkup } from "react-dom/server";

/* A static render has no document to portal into, so the sheet is drawn in place. */
vi.mock("react-dom", async importOriginal => ({ ...(await importOriginal<typeof import("react-dom")>()), createPortal: (node: unknown) => node }));
vi.stubGlobal("document", { body: {} });
vi.mock("@/hooks/useOverlay", () => ({ useOverlay: () => {} }));
vi.mock("@/hooks/useTranslation", () => ({
  useTranslation: () => ({ t: (key: string) => key, locale: "en", isArabic: false }),
}));

const { AddPaymentMethod, KnetPreview, ApplePreview } = await import("./AddPaymentMethod");
const { SavedCards } = await import("./SavedCards");

describe("Add a payment method (a preview)", () => {
  /* It was a greyed button that did nothing; it opens the preview now. */
  it("lets the Payment methods page's Add be pressed", () => {
    const html = renderToStaticMarkup(createElement(SavedCards));
    const button = html.match(/<button[^>]*data-testid="add-payment-open"[^>]*>/)?.[0] ?? "";
    expect(button).not.toBe("");
    expect(button).not.toContain("disabled");
    expect(button).toContain('aria-haspopup="dialog"');
  });

  it("says it is a preview before anything else, and offers the three ways", () => {
    const html = renderToStaticMarkup(createElement(AddPaymentMethod, { onClose: () => {} }));
    expect(html).toContain('role="dialog"');
    expect(html.indexOf("payments.add.preview")).toBeLessThan(html.indexOf("payments.add.chooseType"));
    expect(html.match(/name="add-payment-way"/g)).toHaveLength(3);
    for (const way of ["payments.add.typeCard", "checkout.payKnet", "checkout.payApple"]) expect(html).toContain(way);
  });

  /* A box that takes a real card number and cannot keep it would be a form that lies. */
  it("draws the card's boxes, the default switch and Save switched off, ready for the provider", () => {
    const html = renderToStaticMarkup(createElement(AddPaymentMethod, { onClose: () => {} }));
    const fieldset = html.match(/<fieldset disabled=""[^>]*>[\s\S]*?<\/fieldset>/)?.[0] ?? "";
    for (const name of ["cc-number", "cc-name", "cc-exp", "cc-csc"]) expect(fieldset.toLowerCase()).toContain(`autocomplete="${name}"`);
    expect(fieldset).toContain('role="switch"');
    const save = html.match(/<button[^>]*>(?:(?!<\/button>)[\s\S])*payments\.add\.save/)?.[0] ?? "";
    expect(save).toMatch(/<button[^>]*disabled=""/);
    expect(html).toContain("payments.add.tokenNote");
  });

  it("explains KNET in three steps and Apple Pay with nothing to add", () => {
    const knet = renderToStaticMarkup(createElement(KnetPreview));
    expect(knet.match(/<li/g)).toHaveLength(3);
    expect(knet).toContain("payments.add.knetBody");
    expect(knet).not.toContain("<input");
    const apple = renderToStaticMarkup(createElement(ApplePreview));
    expect(apple).toContain("payments.add.appleBody");
    expect(apple).not.toContain("<input");
  });
});
