import { describe, expect, it, vi } from "vitest";
import { createElement } from "react";
import { renderToStaticMarkup } from "react-dom/server";
import { Router } from "wouter";

vi.mock("@/lib/trpc", () => {
  const mutation = { mutate: () => {}, isPending: false };
  const node = (): unknown =>
    new Proxy(() => {}, {
      get(_target, key: string) {
        if (key === "useMutation") return () => mutation;
        if (key === "then") return undefined;
        return node();
      },
    });
  return { trpc: node() };
});
vi.mock("@/hooks/useTranslation", () => ({
  useTranslation: () => ({ t: (key: string) => key, locale: "en", isArabic: false }),
}));

const { PhoneCard } = await import("./WishlistManager");

function draw(current: string | null | undefined, failed = false) {
  return renderToStaticMarkup(
    createElement(Router, { ssrPath: "/saved" }, createElement(PhoneCard, { current, failed, onRetry: () => {}, onSaved: () => {} })),
  );
}

describe("the wishlists' phone card", () => {
  /* It drew the "add a number" form over a number the account holds
     whenever the read had not come back. */
  it("says the number could not be read, with Try again, rather than asking for one", () => {
    const html = draw(undefined, true);
    expect(html).toContain("account.sectionFailed");
    expect(html).toContain("home.refreshCatalog");
    expect(html).not.toContain("wish.phoneSave");
  });

  it("asks for nothing while the number is read", () => {
    const html = draw(undefined);
    expect(html).not.toContain("wish.phoneSave");
    expect(html).not.toContain("account.sectionFailed");
  });

  it("asks for a number once the account is known to hold none", () => {
    expect(draw(null)).toContain("wish.phoneSave");
  });

  /* Save greyed out over an empty box or a mistyped number, with nothing
     said: it stays pressable, and the press says what is wrong. */
  it("never greys Save out over the box", () => {
    const html = draw(null);
    const save = html.match(/<button[^>]*>wish\.phoneSave<\/button>/)?.[0] ?? "";
    expect(save).not.toBe("");
    expect(save).not.toMatch(/\sdisabled=""/);
    expect(html).toMatch(/<form[^>]*novalidate/i);
  });

  /* On the owner's word: the "Remove number" words became an icon that asks
     first, with a pencil beside it to change the number. */
  it("shows the number the account holds, with a pencil and a bin", () => {
    const html = draw("+96555001122");
    expect(html).toContain("5500 1122");
    expect(html).not.toContain("wish.phoneSave");
    const named = (key: string) => new RegExp(`<button[^>]*aria-label="${key.replace(".", "\\.")}"[^>]*>\\s*<svg`);
    expect(html).toMatch(named("wish.phoneEdit"));
    expect(html).toMatch(named("wish.phoneClear"));
    /* The bin is a picture, not the words. */
    expect(html).not.toMatch(/>wish\.phoneClear</);
  });
});
