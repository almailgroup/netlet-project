/**
 * The home page's banner, the database half of `Shared/commerce/homeBanner.ts`:
 * a few `platform_settings` rows a picture, under `homebanner:`, written all
 * together, so the order the portal shows is the order the tile plays.
 */
import { inArray, like } from "drizzle-orm";
import { mediaFiles, platformSettings } from "../../database/schema.js";
import {
  HOME_BANNER_PREFIX,
  bannerRows,
  bannersFromRows,
  homeBannerProblems,
  type HomeBanner,
  type HomeBannerProblem,
} from "../../../Shared/commerce/homeBanner.js";
import { mediaIdOf } from "../../../Shared/commerce/media.js";
import { assertCan, type Actor } from "../../../Shared/inventory/permissions.js";
import { recordAudit } from "./audit.js";
import { auditActor } from "./inventory.js";
import { getDb } from "./db.js";

export class HomeBannerRefused extends Error {
  constructor(readonly reason: HomeBannerProblem) {
    super(reason);
    this.name = "HomeBannerRefused";
  }
}

/** The pictures in the order they play; none with no database. */
export async function homeBanners(): Promise<HomeBanner[]> {
  const db = await getDb();
  if (!db) return [];
  const rows = await db
    .select({ key: platformSettings.key, value: platformSettings.value })
    .from(platformSettings)
    .where(like(platformSettings.key, `${HOME_BANNER_PREFIX}%`));
  return bannersFromRows(rows);
}

/**
 * Keeps `banners` as the home page's banner, replacing what was there: each
 * one of NetLet's own uploads that exists, a page on the shop or none, and at
 * most `MAX_HOME_BANNERS`. An empty list gives the tile back to NetLet's own
 * pictures. Audited with how many there were and are.
 */
export async function setHomeBanners(actor: Actor, banners: HomeBanner[]): Promise<HomeBanner[]> {
  assertCan(actor, "content.manage");
  const { list, each } = homeBannerProblems(banners);
  if (list) throw new HomeBannerRefused(list);
  const first = each.flatMap(problems => Object.values(problems))[0];
  if (first) throw new HomeBannerRefused(first);
  const db = await getDb();
  if (!db) throw new Error("Database unavailable");
  if (banners.length) {
    const ids = [...new Set(banners.map(banner => mediaIdOf(banner.picture)))];
    const found = await db.select({ id: mediaFiles.id }).from(mediaFiles).where(inArray(mediaFiles.id, ids));
    if (found.length !== ids.length) throw new HomeBannerRefused("homeBanner.badPicture");
  }
  const before = await homeBanners();
  const now = new Date();
  await db.transaction(async tx => {
    await tx.delete(platformSettings).where(like(platformSettings.key, `${HOME_BANNER_PREFIX}%`));
    const rows = bannerRows(banners);
    if (rows.length) {
      await tx.insert(platformSettings).values(rows.map(row => ({ ...row, updatedBy: actor.userId, updatedAt: now })));
    }
  });
  await recordAudit(await auditActor(actor), {
    action: "homeBanner.set",
    subjectType: "setting",
    subjectLabel: "homeBanner",
    before: { pictures: before.length },
    after: { pictures: banners.length },
  });
  return homeBanners();
}
