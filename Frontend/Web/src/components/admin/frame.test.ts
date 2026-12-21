/**
 * The portal's menu says what waits behind each page, and its groups fold.
 *
 * The menu was thirty links that all looked alike, so finding out whether
 * anything needed doing meant opening the overview. Each link now carries the
 * count its page's own desk would show, in its name for a screen reader too; a
 * folded group still says the sum of what is inside it; and the rail, which
 * has no room for a number, says it in the link's tooltip.
 */
import { createElement } from "react";
import { renderToStaticMarkup } from "react-dom/server";
import { Router } from "wouter";
import { describe, expect, it, vi } from "vitest";

vi.mock("@/hooks/useTranslation", () => ({
  useTranslation: () => ({
    t: (key: string, params?: Record<string, unknown>) => (params ? `${key}(${Object.values(params).join(",")})` : key),
    locale: "en",
    isArabic: false,
    dir: "ltr",
  }),
}));

const { Sidebar } = await import("./frame");
const { readFileSync } = await import("node:fs");
const { fileURLToPath } = await import("node:url");

const groups = [
  { label: null, links: [{ href: "/admin", label: "admin.overview", icon: null }] },
  {
    label: "shell.groupOrders",
    links: [
      { href: "/admin/orders", label: "admin.orders", icon: null, waiting: 7 },
      { href: "/admin/dispatch", label: "admin.dispatch", icon: null, waiting: 2 },
      { href: "/admin/returns", label: "admin.returns", icon: null },
    ],
  },
] as never;

function menu({ rail = false, shut = [] as string[] } = {}) {
  return renderToStaticMarkup(createElement(Router, { ssrPath: "/admin/products" },
    createElement(Sidebar, {
      groups,
      folded: rail,
      onFold: () => {},
      fold: { folded: new Set(shut), setFolded: () => {} },
    })));
}

const link = (html: string, href: string) => new RegExp(`<a[^>]*href="${href}"[^>]*>.*?</a>`).exec(html)?.[0] ?? "";

describe("the portal's menu", () => {
  it("says what waits behind a page, in the link's own name", () => {
    const html = menu();
    const orders = link(html, "/admin/orders");
    expect(orders).toMatch(/<bdi dir="ltr">7<\/bdi>/);
    expect(orders).toContain("shell.waitingCount(7)");
    /* A page nothing waits on carries no badge and no words. */
    expect(link(html, "/admin/returns")).not.toContain("shell.waitingCount");
  });

  it("keeps a folded group's sum beside its name", () => {
    const open = menu();
    expect(open).toMatch(/aria-expanded="true"/);
    expect(open).not.toMatch(/<ul[^>]*hidden=""/);

    const shut = menu({ shut: ["shell.groupOrders"] });
    const heading = /<button[^>]*aria-expanded="false"[^>]*>.*?<\/button>/.exec(shut)?.[0] ?? "";
    expect(heading).toContain("shell.groupOrders");
    expect(heading).toContain("shell.waitingCount(9)");
    expect(shut).toMatch(/<ul[^>]*hidden=""/);
  });

  it("says it in the rail's tooltip, where there is no room for a number", () => {
    const html = menu({ rail: true });
    const orders = link(html, "/admin/orders");
    expect(orders).toContain('title="admin.orders · shell.waitingCount(7)"');
    expect(orders).not.toMatch(/<bdi dir="ltr">7<\/bdi>/);
    /* The rail has no group headings to fold, so nothing in it is hidden. */
    expect(menu({ rail: true, shut: ["shell.groupOrders"] })).not.toMatch(/<ul[^>]*hidden=""/);
  });
});

describe("the portal's notifications", () => {
  const source = readFileSync(fileURLToPath(new URL("./PortalNotices.tsx", import.meta.url)), "utf8");

  /* A notice about the page already open changes no address, and the panel
     closed only on a change of address — so it stayed open over the page the
     press was meant to show. Found by the store owner's walk. */
  it("puts the panel away when a notice is followed, whatever page is open", () => {
    expect(source).toMatch(/<Link href=\{entry\.link\}[^>]*onClick=\{onFollow\}/);
    expect(source).toMatch(/<NoticePage[\s\S]{0,80}onFollow=\{onClose\}/);
  });

  it("says a refused Mark all as read", () => {
    const markAll = source.slice(source.indexOf("const markAll"));
    expect(markAll.slice(0, markAll.indexOf("});"))).toContain("onError");
  });
});
