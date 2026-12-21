import { describe, expect, it } from "vitest";
import { ADMIN_MENU } from "@/content/adminMenu";
import { badgeText, badgesFor, menuPageFor, pageOf, parseFolded, serialiseFolded } from "./menuBadges";

const PAGES = ADMIN_MENU.flatMap(group => group.links.map(link => link.href));

describe("what waits, by menu page", () => {
  it("reads a link's page without its view or its place", () => {
    expect(pageOf("/admin/orders?view=toDo")).toBe("/admin/orders");
    expect(pageOf("/admin/review#catalogues")).toBe("/admin/review");
    expect(pageOf("/admin/fraud?view=waiting#top")).toBe("/admin/fraud");
    expect(pageOf("/admin/stock/")).toBe("/admin/stock");
    expect(pageOf("/admin")).toBe("/admin");
  });

  it("files one store's page under Vendors, and never a page under Overview", () => {
    expect(menuPageFor("/admin/vendors/3", PAGES)).toBe("/admin/vendors");
    expect(menuPageFor("/admin/vendors", PAGES)).toBe("/admin/vendors");
    /* `/admin` is a link too; a page under another link must not fall to it. */
    expect(menuPageFor("/admin/orders", PAGES)).toBe("/admin/orders");
    expect(menuPageFor("/admin/no-such-page", ["/admin/orders"])).toBeNull();
    expect(menuPageFor("/admin/devices", ["/admin", "/admin/orders"])).toBeNull();
    expect(menuPageFor("/admin", ["/admin", "/admin/orders"])).toBe("/admin");
  });

  it("adds the queues of one page together", () => {
    const badges = badgesFor([
      { href: "/admin/orders?view=toDo", value: 5 },
      { href: "/admin/orders?view=toCollect", value: 2 },
      { href: "/admin/orders", value: 1 },
      { href: "/admin/review", value: 4 },
      { href: "/admin/review#catalogues", value: 3 },
      { href: "/admin/vendors/3", value: 1 },
      { href: "/admin/vendors", value: 2 },
    ], PAGES);
    expect(badges.get("/admin/orders")).toBe(8);
    expect(badges.get("/admin/review")).toBe(7);
    expect(badges.get("/admin/vendors")).toBe(3);
  });

  it("leaves out a standing level, an empty queue and a page not in the menu", () => {
    const badges = badgesFor([
      { href: "/admin/stock", value: 40, menu: false },
      { href: "/admin/returns", value: 0 },
      { href: "/admin/devices", value: 2 },
    ], PAGES.filter(page => page !== "/admin/devices"));
    expect(badges.size).toBe(0);
  });

  it("keeps a badge a badge", () => {
    expect(badgeText(7)).toBe("7");
    expect(badgeText(99)).toBe("99");
    expect(badgeText(100)).toBe("99+");
    expect(badgeText(4210)).toBe("99+");
  });

  it("keeps the folded groups as the device stored them", () => {
    expect([...parseFolded(null)]).toEqual([]);
    expect([...parseFolded("")]).toEqual([]);
    const folded = parseFolded("admin.navMoney, admin.navPlatform,");
    expect(folded.has("admin.navMoney")).toBe(true);
    expect(folded.has("admin.navPlatform")).toBe(true);
    expect(folded.size).toBe(2);
    expect(serialiseFolded(folded)).toBe("admin.navMoney,admin.navPlatform");
    expect([...parseFolded(serialiseFolded(folded))].sort()).toEqual([...folded].sort());
  });
});
