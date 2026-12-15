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

const { AddPaymentMethod, PaypalPreview, faceNumber } = await import("./AddPaymentMethod");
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

  /* On the owner's word: a card or PayPal, never KNET or Apple Pay, which save nothing. */
  it("says it is a preview before anything else, and offers a card or PayPal", () => {
    const html = renderToStaticMarkup(createElement(AddPaymentMethod, { onClose: () => {} }));
    expect(html).toContain('role="dialog"');
    expect(html.indexOf("payments.add.preview")).toBeLessThan(html.indexOf("payments.add.chooseType"));
    expect(html.match(/name="add-payment-way"/g)).toHaveLength(2);
    for (const way of ["payments.add.typeCard", "payments.add.typePaypal"]) expect(html).toContain(way);
    expect(html).not.toContain("checkout.payKnet");
    expect(html).not.toContain("checkout.payApple");
  });

  /* The number can be typed so the card can be recognised; Save stays off, nothing is kept. */
  it("takes the card's boxes with the names a card form needs, and keeps Save off", () => {
    const html = renderToStaticMarkup(createElement(AddPaymentMethod, { onClose: () => {} }));
    expect(html).not.toMatch(/<fieldset disabled/);
    for (const name of ["cc-number", "cc-name", "cc-exp", "cc-csc"]) expect(html.toLowerCase()).toContain(`autocomplete="${name}"`);
    const number = html.match(/<input[^>]*data-testid="add-payment-number"[^>]*>/)?.[0] ?? "";
    expect(number).not.toContain("disabled");
    expect(html).toContain('role="switch"');
    const save = html.match(/<button[^>]*data-testid="add-payment-save"[^>]*>/)?.[0] ?? "";
    expect(save).toContain('disabled=""');
    expect(html).toContain("payments.add.tokenNote");
    // The three networks taken, each by its own mark, none faded before a number is typed.
    expect(html.match(/data-network="(visa|mastercard|amex)"/g)).toEqual(['data-network="visa"', 'data-network="mastercard"', 'data-network="amex"']);
    expect(html).not.toContain('data-dim="true"');
  });

  it("explains PayPal in three steps, with nothing to type", () => {
    const paypal = renderToStaticMarkup(createElement(PaypalPreview));
    expect(paypal.match(/<li/g)).toHaveLength(3);
    expect(paypal).toContain("payments.add.paypalBody");
    expect(paypal).not.toContain("<input");
  });

  it("draws the number on the card's face as typed, with dots for the rest", () => {
    expect(faceNumber("", null)).toBe("•••• •••• •••• ••••");
    expect(faceNumber("424242", "visa")).toBe("4242 42•• •••• ••••");
    expect(faceNumber("3782", "amex")).toBe("3782 •••••• •••••");
    expect(faceNumber("4242424242424242424", "visa")).toBe("4242 4242 4242 4242 424");
  });
});
