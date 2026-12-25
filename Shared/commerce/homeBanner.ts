/**
 * The home page's banner: the pictures an administrator uploads for the big
 * tile at the top of the home page, on the owner's word ("remove the All
 * departments text from the banner … instead let the admin upload images or
 * an image, customized banner"). Pure, so the portal says what is wrong
 * before Save and the server refuses the same.
 *
 * **Kept in `platform_settings`, a few rows a picture, under `homebanner:`**
 * — an administrator's choice for the whole shop, like the subcategories'
 * pictures (`subpic:`), so no migration: `homebanner:<n>:p` is the picture
 * (one of NetLet's own `/media` uploads), `:l` where it opens (a page on the
 * shop, else the Categories page), `:e` and `:a` what it is called in English
 * and Arabic. A row's value holds at most 200 characters, which each piece
 * here keeps under. `resolveSettings` reads past a key it does not know, so
 * none of this reaches the features page.
 *
 * **One picture stays still; several change every three seconds** in the
 * big tile, which keeps its shape (16:10 on a phone, 2:1 from `sm`, 19:10
 * from `lg`): so a picture is made 16:10 before it is sent, and the portal
 * says to keep words away from its top and bottom edges. With none, the
 * tile shows NetLet's own pictures, with no words on it.
 */
import { isMediaPath } from "./media.js";

export const HOME_BANNER_PREFIX = "homebanner:";
/** At most this many pictures take turns in the tile. */
export const MAX_HOME_BANNERS = 6;
/** A picture's shape: the tile's own on a phone. */
export const HOME_BANNER_ASPECT = 16 / 10;
export const HOME_BANNER_MAX_WIDTH = 1600;
/** Narrower than this and a wide screen's tile, about 1000px across, is blurred. */
export const HOME_BANNER_MIN_WIDTH = 960;
export const HOME_BANNER_LINK_MAX = 180;
export const HOME_BANNER_NAME_MAX = 120;

export type HomeBanner = {
  /** One of NetLet's own uploads: `/media/<id>.webp`. */
  picture: string;
  /** A page on the shop it opens; null opens the Categories page. */
  link: string | null;
  /** What it is called, for a screen reader and the portal; null when none was given. */
  nameEn: string | null;
  nameAr: string | null;
};

/** Where a banner with no link of its own opens. */
export const HOME_BANNER_DEFAULT_LINK = "/categories";

export type HomeBannerProblem =
  | "homeBanner.tooMany"
  | "homeBanner.badPicture"
  | "homeBanner.badLink"
  | "homeBanner.nameTooLong";

/** The shop's own address, as somebody copies it from the browser's bar. */
export const HOME_BANNER_HOST = "netlet.net";
/** How long the box lets a link be: the page, and the address in front of it. */
export const HOME_BANNER_LINK_TYPED_MAX = HOME_BANNER_LINK_MAX + 40;

/**
 * A link as typed or pasted: empty is none, and a page's whole address on
 * NetLet ("https://netlet.net/stores", with or without the "https://" or a
 * "www.") is read as its page ("/stores"), since that is what somebody has to
 * hand. Anything else is left as it is for `bannerLinkProblem` to judge, so
 * another site's address is still refused, one that only starts like NetLet's
 * included ("netlet.net.example").
 */
export function cleanBannerLink(typed: string | null | undefined): string | null {
  const value = (typed ?? "").trim();
  if (value === "") return null;
  const address = value.replace(/^https?:\/\//i, "").replace(/^www\./i, "");
  if (!address.toLowerCase().startsWith(HOME_BANNER_HOST)) return value;
  const page = address.slice(HOME_BANNER_HOST.length);
  if (page === "") return "/";
  if (page.startsWith("/")) return page;
  return page.startsWith("?") || page.startsWith("#") ? `/${page}` : value;
}

/**
 * A page on the shop and nothing else: a path that starts with one "/",
 * with no space or backslash in it. Never another site — the front page is
 * NetLet's, and a link from it elsewhere is the off-platform sale at its
 * biggest audience.
 */
export function bannerLinkProblem(link: string | null): "homeBanner.badLink" | null {
  if (link === null) return null;
  if (link.length > HOME_BANNER_LINK_MAX) return "homeBanner.badLink";
  if (!link.startsWith("/") || link.startsWith("//")) return "homeBanner.badLink";
  if (/[\s\\]/.test(link)) return "homeBanner.badLink";
  return null;
}

/** A name as typed: empty is none. */
export function cleanBannerName(typed: string | null | undefined): string | null {
  const value = (typed ?? "").replace(/\s+/g, " ").trim();
  return value === "" ? null : value;
}

export type BannerFieldProblems = { picture?: HomeBannerProblem; link?: HomeBannerProblem; nameEn?: HomeBannerProblem; nameAr?: HomeBannerProblem };

/** What is wrong with each banner, by field; the list's own problem first. */
export function homeBannerProblems(banners: readonly HomeBanner[]): { list: HomeBannerProblem | null; each: BannerFieldProblems[] } {
  const each = banners.map(banner => {
    const problems: BannerFieldProblems = {};
    if (!isMediaPath(banner.picture)) problems.picture = "homeBanner.badPicture";
    const link = bannerLinkProblem(banner.link);
    if (link) problems.link = link;
    if ((banner.nameEn ?? "").length > HOME_BANNER_NAME_MAX) problems.nameEn = "homeBanner.nameTooLong";
    if ((banner.nameAr ?? "").length > HOME_BANNER_NAME_MAX) problems.nameAr = "homeBanner.nameTooLong";
    return problems;
  });
  return { list: banners.length > MAX_HOME_BANNERS ? "homeBanner.tooMany" : null, each };
}

/** Whether a list may be saved as it is. */
export function homeBannersAcceptable(banners: readonly HomeBanner[]): boolean {
  const { list, each } = homeBannerProblems(banners);
  return list === null && each.every(problems => Object.keys(problems).length === 0);
}

/** The rows a list is kept as, in its order. */
export function bannerRows(banners: readonly HomeBanner[]): { key: string; value: string }[] {
  const rows: { key: string; value: string }[] = [];
  banners.forEach((banner, at) => {
    rows.push({ key: `${HOME_BANNER_PREFIX}${at}:p`, value: banner.picture });
    if (banner.link) rows.push({ key: `${HOME_BANNER_PREFIX}${at}:l`, value: banner.link });
    if (banner.nameEn) rows.push({ key: `${HOME_BANNER_PREFIX}${at}:e`, value: banner.nameEn });
    if (banner.nameAr) rows.push({ key: `${HOME_BANNER_PREFIX}${at}:a`, value: banner.nameAr });
  });
  return rows;
}

/**
 * The list the rows hold, in its order. A row that is not one of these, a
 * picture that is not one of NetLet's own and a link that is not a page on
 * the shop are read past, so a hand edit in the database never puts
 * something on the front page the portal would have refused.
 */
export function bannersFromRows(rows: readonly { key: string; value: string }[]): HomeBanner[] {
  const byIndex = new Map<number, Partial<HomeBanner>>();
  for (const row of rows) {
    const match = /^homebanner:(\d{1,2}):([plea])$/.exec(row.key);
    if (!match) continue;
    const at = Number(match[1]);
    const banner = byIndex.get(at) ?? {};
    if (match[2] === "p") banner.picture = row.value;
    else if (match[2] === "l") banner.link = row.value;
    else if (match[2] === "e") banner.nameEn = row.value;
    else banner.nameAr = row.value;
    byIndex.set(at, banner);
  }
  return [...byIndex.entries()]
    .sort(([a], [b]) => a - b)
    .map(([, banner]) => ({
      picture: banner.picture ?? "",
      link: banner.link ?? null,
      nameEn: cleanBannerName(banner.nameEn),
      nameAr: cleanBannerName(banner.nameAr),
    }))
    .filter(banner => isMediaPath(banner.picture) && bannerLinkProblem(banner.link) === null)
    .slice(0, MAX_HOME_BANNERS);
}

/** What a banner is called in a language: its own name there, else the other one's, else null. */
export function bannerName(banner: HomeBanner, locale: "en" | "ar"): string | null {
  return (locale === "ar" ? banner.nameAr ?? banner.nameEn : banner.nameEn ?? banner.nameAr) ?? null;
}

/** Where a banner opens. */
export function bannerHref(banner: HomeBanner): string {
  return banner.link ?? HOME_BANNER_DEFAULT_LINK;
}
