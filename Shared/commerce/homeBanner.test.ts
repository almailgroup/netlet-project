import { describe, expect, it } from "vitest";
import {
  MAX_HOME_BANNERS,
  bannerHref,
  bannerLinkProblem,
  bannerName,
  bannerRows,
  bannersFromRows,
  cleanBannerLink,
  cleanBannerName,
  homeBannerProblems,
  homeBannersAcceptable,
  type HomeBanner,
} from "./homeBanner.js";

const PIC = "/media/abcdefghijklmnopqrstuvwx.webp";
const banner = (over: Partial<HomeBanner> = {}): HomeBanner => ({ picture: PIC, link: null, nameEn: null, nameAr: null, ...over });

describe("the home page's banner", () => {
  it("takes a page on the shop as a link, and nothing else", () => {
    expect(bannerLinkProblem(null)).toBeNull();
    expect(bannerLinkProblem("/category/electronics")).toBeNull();
    expect(bannerLinkProblem("/category/all?offer=1")).toBeNull();
    expect(bannerLinkProblem("https://example.com")).toBe("homeBanner.badLink");
    expect(bannerLinkProblem("//example.com/x")).toBe("homeBanner.badLink");
    expect(bannerLinkProblem("category/electronics")).toBe("homeBanner.badLink");
    expect(bannerLinkProblem("/a b")).toBe("homeBanner.badLink");
    expect(bannerLinkProblem("/a\\b")).toBe("homeBanner.badLink");
    expect(bannerLinkProblem(`/${"a".repeat(200)}`)).toBe("homeBanner.badLink");
    expect(bannerLinkProblem("javascript:alert(1)")).toBe("homeBanner.badLink");
  });

  it("reads an empty link and name as none", () => {
    expect(cleanBannerLink("  ")).toBeNull();
    expect(cleanBannerLink(" /deals ")).toBe("/deals");
    expect(cleanBannerName("  Summer   sale ")).toBe("Summer sale");
    expect(cleanBannerName("")).toBeNull();
  });

  it("reads a page's whole address on NetLet as its page", () => {
    expect(cleanBannerLink("https://netlet.net/category/electronics")).toBe("/category/electronics");
    expect(cleanBannerLink(" http://www.netlet.net/category/all?offer=1 ")).toBe("/category/all?offer=1");
    expect(cleanBannerLink("NetLet.net/stores/acme")).toBe("/stores/acme");
    expect(cleanBannerLink("https://netlet.net")).toBe("/");
    expect(cleanBannerLink("https://netlet.net?x=1")).toBe("/?x=1");
    for (const other of [
      "https://netlet.net.example/x", "https://netlet.net@example.com/x", "https://netlet.net:80/x", "https://admin.netlet.net/orders",
      "https://example.com/netlet.net/x", "https://netlet.net//example.com", "https://netlet.net/\\example.com",
    ]) expect(bannerLinkProblem(cleanBannerLink(other)), other).toBe("homeBanner.badLink");
  });

  it("says what is wrong with each picture, and with the list", () => {
    const { list, each } = homeBannerProblems([banner(), banner({ picture: "https://x.test/a.png", link: "x", nameEn: "a".repeat(121) })]);
    expect(list).toBeNull();
    expect(each[0]).toEqual({});
    expect(each[1]).toEqual({ picture: "homeBanner.badPicture", link: "homeBanner.badLink", nameEn: "homeBanner.nameTooLong" });
    const many = Array.from({ length: MAX_HOME_BANNERS + 1 }, () => banner());
    expect(homeBannerProblems(many).list).toBe("homeBanner.tooMany");
    expect(homeBannersAcceptable(many)).toBe(false);
    expect(homeBannersAcceptable([banner({ link: "/deals", nameEn: "Deals" })])).toBe(true);
    expect(homeBannersAcceptable([])).toBe(true);
  });

  it("keeps a list as rows and reads it back in its order", () => {
    const list = [
      banner({ link: "/category/electronics", nameEn: "Phones", nameAr: "هواتف" }),
      banner({ picture: "/media/zyxwvutsrqponmlkjihgfedc.jpg" }),
    ];
    const rows = bannerRows(list);
    expect(rows.map(row => row.key)).toEqual(["homebanner:0:p", "homebanner:0:l", "homebanner:0:e", "homebanner:0:a", "homebanner:1:p"]);
    expect(rows.every(row => row.value.length <= 200 && row.key.length <= 64)).toBe(true);
    expect(bannersFromRows([...rows].reverse())).toEqual(list);
  });

  it("reads past a row a hand edit got wrong", () => {
    const read = bannersFromRows([
      { key: "homebanner:0:p", value: "https://elsewhere.test/a.png" },
      { key: "homebanner:1:p", value: PIC },
      { key: "homebanner:1:l", value: "https://elsewhere.test" },
      { key: "homebanner:2:p", value: PIC },
      { key: "homebanner:2:x", value: "?" },
      { key: "homebanner:3:l", value: "/deals" },
      { key: "subpic:electronics/phones", value: PIC },
    ]);
    expect(read).toEqual([banner()]);
  });

  it("names a picture in the page's language, else the other one's", () => {
    expect(bannerName(banner({ nameEn: "Sale", nameAr: "تخفيضات" }), "ar")).toBe("تخفيضات");
    expect(bannerName(banner({ nameEn: "Sale" }), "ar")).toBe("Sale");
    expect(bannerName(banner({ nameAr: "تخفيضات" }), "en")).toBe("تخفيضات");
    expect(bannerName(banner(), "en")).toBeNull();
  });

  it("opens the Categories page when it has no link of its own", () => {
    expect(bannerHref(banner())).toBe("/categories");
    expect(bannerHref(banner({ link: "/deals" }))).toBe("/deals");
  });
});
