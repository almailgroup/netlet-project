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

  /* The line arrived with the details and pushed the tiles, Quick settings and
     every row under them 23px down (a layout shift of 0.11 to 0.18 on a page
     reached by a link). Found by the signed-in browser sweep. */
  it("keeps the phone's line while the details are read, so nothing moves when they arrive", () => {
    const html = card({ phone: null, phoneRead: false });
    const name = html.slice(html.indexOf('<span class="min-w-0 flex-1">'));
    expect(name.match(/class="mt-0\.5 [^"]*text-\[14px\]/g)).toHaveLength(2);
    expect(html).toMatch(/aria-hidden="true" class="mt-0\.5 block text-\[14px\] invisible"/);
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

  /* The outline and the empty line were 4:1.3 and a row of pictures is taller
     (29% wide at 3:4, so 29/75 of the tile), so every tile grew as its
     pictures came and pushed the page down. All four bodies are the pictures'
     height now. */
  it("is the same height loading, empty, failed or showing its pictures", () => {
    const sized = (html: string) => /aspect-\[75\/29\]/.test(html);
    expect(sized(tile({ loading: true }))).toBe(true);
    expect(sized(tile({}))).toBe(true);
    expect(sized(tile({ failed: "account.tileFailed" }))).toBe(true);
    const pictures = tile({ photos: ["/media/a.webp"] });
    expect(pictures).toMatch(/w-\[29%\]/);
    expect(pictures).toMatch(/aspect-\[3\/4\]/);
  });

  /* On a wide screen the tiles are one row of four, and an empty one was a
     big grey box with a line of muted words in its corner. It draws its
     tile's icon over the line there, centred; a phone's two-by-two tile has
     no room for both, so it keeps the line alone. */
  it("draws its icon over the empty line on a wide screen only", async () => {
    const { Repeat } = await import("lucide-react");
    const html = tile({ emptyIcon: Repeat });
    const box = html.slice(html.indexOf("<p"), html.indexOf("</p>"));
    expect(box).toContain("lucide-repeat");
    expect(box).toMatch(/<span aria-hidden="true" class="hidden lg:block">/);
    expect(box).toMatch(/lg:flex-col/);
    expect(tile({ emptyIcon: Repeat, failed: "account.tileFailed" })).not.toContain("lucide-repeat");
  });
});

describe("the account home on a wide screen", () => {
  /* On the owner's word ("improve the account page on desktop"): one column
     670px wide on a 1920 screen. It is 1152px from lg, the four tiles one
     row, and the settings beside the sections. */
  it("widens from lg, the tiles in one row and the settings beside the sections", async () => {
    const { readFileSync } = await import("node:fs");
    const source = readFileSync(new URL("./AccountHome.tsx", import.meta.url), "utf8");
    expect(source).toContain('className="mx-auto max-w-2xl space-y-3 lg:max-w-6xl lg:space-y-4"');
    expect(source).toMatch(/lg:grid-cols-4" : "lg:grid-cols-3"/);
    expect(source).toContain('className="space-y-3 lg:grid lg:grid-cols-2 lg:items-start lg:gap-4 lg:space-y-0"');
  });
});

describe("the Saved items and wishlists tile", () => {
  /* It read Saved alone, so a shopper whose hearts all went to a wishlist was
     told "Nothing saved yet" under the tile's own name, "Saved items and
     wishlists". Found on the signed-in account page: a public list of four
     and nothing under Saved. */
  it("shows the hearts on the wishlists as well as Saved", async () => {
    const { savedTile } = await import("./AccountHome");
    const shown = savedTile({ heartedIds: ["3", "7", "9"], savedUnread: false, wishedUnread: false, wishedReading: false });
    expect(shown.ids).toEqual(["3", "7", "9"]);
    expect(savedTile({ heartedIds: ["1", "2", "3", "4", "5"], savedUnread: false, wishedUnread: false, wishedReading: false }).ids).toHaveLength(4);
  });

  it("never says nothing is saved while the wishlists are read or could not be", async () => {
    const { savedTile } = await import("./AccountHome");
    expect(savedTile({ heartedIds: [], savedUnread: false, wishedUnread: false, wishedReading: true }).reading).toBe(true);
    expect(savedTile({ heartedIds: [], savedUnread: false, wishedUnread: true, wishedReading: false }).unread).toBe(true);
  });

  it("is what the account home draws, from the hearts", async () => {
    const { readFileSync } = await import("node:fs");
    const source = readFileSync(new URL("./AccountHome.tsx", import.meta.url), "utf8");
    expect(source).toMatch(/savedTile\(\{ heartedIds, savedUnread, wishedUnread, wishedReading \}\)/);
    expect(source).toMatch(/useProductsByIds\(savedShown\.ids\)/);
  });
});
