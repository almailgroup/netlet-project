import { describe, expect, it, vi } from "vitest";
import { createElement } from "react";
import { renderToStaticMarkup } from "react-dom/server";
import { Router } from "wouter";

vi.mock("@/hooks/useTranslation", () => ({
  useTranslation: () => ({ t: (key: string) => key, locale: "en", isArabic: false }),
}));
vi.mock("@/components/account/ProfileAvatar", () => ({
  ProfileAvatar: () => createElement("img", { alt: "", "data-avatar": "" }),
}));

const { PreviewTile, ProfileCard } = await import("./AccountHome");

function card(props: Record<string, unknown> = {}) {
  return renderToStaticMarkup(createElement(Router, { ssrPath: "/account" }, createElement(ProfileCard, {
    user: { name: "Kambiz", email: "kambiz@example.test", phone: null },
    phone: "+96560050924",
    phoneRead: true,
    ...props,
  } as never)));
}

describe("the account home's name card", () => {
  /* On the owner's word: a press anywhere on the card — the photo, the name,
     the email, the phone or the pencil — opens "Your profile". Only the
     pencil and "Add a phone number" were links before. */
  it("is one link to Your profile holding the photo, the name, the email, the phone and the pencil", () => {
    const html = card();
    const links = [...html.matchAll(/<a\b[^>]*>/g)];
    expect(links).toHaveLength(1);
    expect(links[0][0]).toContain('href="/account/details"');
    const inside = html.slice(html.indexOf("<a"), html.lastIndexOf("</a>"));
    for (const part of ["data-avatar", "Kambiz", "kambiz@example.test", "6005 0924", "lucide-pencil", "account.editDetails"]) {
      expect(inside).toContain(part);
    }
  });

  it("says to add a phone inside the same link, never as a second one", () => {
    const html = card({ phone: null });
    expect(html.match(/<a\b/g)).toHaveLength(1);
    expect(html.slice(html.indexOf("<a"), html.lastIndexOf("</a>"))).toContain("account.addPhone");
  });

  it("says nothing about a phone before the details are read", () => {
    expect(card({ phone: null, phoneRead: false })).not.toContain("account.addPhone");
  });
});

function tile(props: Record<string, unknown>) {
  return renderToStaticMarkup(createElement(Router, { ssrPath: "/account" }, createElement(PreviewTile, {
    href: "/account/orders", title: "My orders", photos: [], loading: false, empty: "orders.emptyTitle", waiting: null, ...props,
  } as never)));
}

describe("the account home's tiles", () => {
  /* A read that failed was drawn as the tile's empty line: "No orders yet"
     over an account with orders. */
  it("says the tile could not load, never its empty line, when its read failed", () => {
    const html = tile({ failed: "account.tileFailed" });
    expect(html).toContain("account.tileFailed");
    expect(html).not.toContain("orders.emptyTitle");
  });

  it("says the empty line once the account is known to hold none", () => {
    const html = tile({});
    expect(html).toContain("orders.emptyTitle");
    expect(html).not.toContain("account.tileFailed");
  });

  it("draws what it holds even when asking again failed", () => {
    const html = tile({ photos: ["/media/a.webp"], failed: "account.tileFailed" });
    expect(html).not.toContain("account.tileFailed");
    expect(html).not.toContain("orders.emptyTitle");
  });

  it("draws an outline while it is first read", () => {
    const html = tile({ loading: true });
    expect(html).toContain("animate-pulse");
    expect(html).not.toContain("orders.emptyTitle");
  });
});
