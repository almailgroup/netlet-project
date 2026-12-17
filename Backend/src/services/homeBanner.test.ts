/**
 * The home page's banner against a real Postgres: kept as `platform_settings`
 * rows under `homebanner:`, replaced whole and read back in order, only
 * NetLet's own uploads that exist, only by somebody who manages the shop's
 * content, on the trail, and never read back as a setting.
 */
import { PGlite } from "@electric-sql/pglite";
import { drizzle } from "drizzle-orm/pglite";
import { readFileSync, readdirSync } from "node:fs";
import path from "node:path";
import { beforeAll, beforeEach, describe, expect, it, vi } from "vitest";
import { auditLog, mediaFiles, platformSettings, users } from "../../database/schema.js";
import type { Actor } from "../../../Shared/inventory/permissions.js";

let db: ReturnType<typeof drizzle>;
let banners: typeof import("./homeBanner.js");
let settings: typeof import("./settings.js");
let admin: Actor;
let seller: Actor;
const ONE = "abcdefghijklmnopqrstuvwx";
const TWO = "zyxwvutsrqponmlkjihgfedc";

beforeAll(async () => {
  const client = new PGlite();
  db = drizzle(client);
  const dir = path.resolve(import.meta.dirname, "../../database");
  for (const file of readdirSync(dir).filter(n => n.endsWith(".sql")).sort()) {
    for (const statement of readFileSync(path.join(dir, file), "utf-8").split("--> statement-breakpoint")) {
      if (statement.trim()) await client.exec(statement);
    }
  }
  vi.doMock("./db", async importOriginal => ({ ...(await importOriginal<typeof import("./db.js")>()), getDb: async () => db }));
  banners = await import("./homeBanner.js");
  settings = await import("./settings.js");
  const [owner] = await db.insert(users).values({ email: "admin@example.test", role: "admin" }).returning();
  const [store] = await db.insert(users).values({ email: "store@example.test" }).returning();
  admin = { kind: "admin", userId: owner.id };
  seller = { kind: "vendor", userId: store.id, vendorId: 1, role: "owner" };
  for (const id of [ONE, TWO]) {
    await db.insert(mediaFiles).values({ id, uploadedBy: owner.id, contentType: "image/webp", bytes: new Uint8Array([1, 2, 3]), width: 1600, height: 1000, byteSize: 3 });
  }
}, 60_000);

beforeEach(async () => {
  await db.delete(platformSettings);
  await db.delete(auditLog);
});

const picture = (id: string) => `/media/${id}.webp`;

describe("the home page's banner", () => {
  it("has none until NetLet uploads some", async () => {
    expect(await banners.homeBanners()).toEqual([]);
  });

  it("keeps the pictures in their order, with where each opens and its names", async () => {
    const kept = await banners.setHomeBanners(admin, [
      { picture: picture(TWO), link: "/category/electronics", nameEn: "Phones", nameAr: "هواتف" },
      { picture: picture(ONE), link: null, nameEn: null, nameAr: null },
    ]);
    expect(kept).toEqual([
      { picture: picture(TWO), link: "/category/electronics", nameEn: "Phones", nameAr: "هواتف" },
      { picture: picture(ONE), link: null, nameEn: null, nameAr: null },
    ]);
    expect(await banners.homeBanners()).toEqual(kept);
    const trail = await db.select().from(auditLog);
    expect(trail.map(entry => entry.action)).toEqual(["homeBanner.set"]);
  });

  it("replaces the list whole, and an empty one gives the tile back", async () => {
    await banners.setHomeBanners(admin, [
      { picture: picture(ONE), link: "/deals", nameEn: "A", nameAr: null },
      { picture: picture(TWO), link: null, nameEn: "B", nameAr: null },
    ]);
    expect(await banners.setHomeBanners(admin, [{ picture: picture(TWO), link: null, nameEn: null, nameAr: null }])).toEqual([
      { picture: picture(TWO), link: null, nameEn: null, nameAr: null },
    ]);
    expect(await db.select().from(platformSettings)).toHaveLength(1);
    expect(await banners.setHomeBanners(admin, [])).toEqual([]);
    expect(await db.select().from(platformSettings)).toHaveLength(0);
  });

  it("refuses an address, an upload that does not exist, another site and too many", async () => {
    const one = { link: null, nameEn: null, nameAr: null };
    await expect(banners.setHomeBanners(admin, [{ ...one, picture: "https://example.com/a.png" }])).rejects.toMatchObject({ reason: "homeBanner.badPicture" });
    await expect(banners.setHomeBanners(admin, [{ ...one, picture: "/media/qqqqqqqqqqqqqqqqqqqqqqqq.webp" }])).rejects.toMatchObject({ reason: "homeBanner.badPicture" });
    await expect(banners.setHomeBanners(admin, [{ ...one, picture: picture(ONE), link: "https://elsewhere.test" }])).rejects.toMatchObject({ reason: "homeBanner.badLink" });
    const seven = Array.from({ length: 7 }, () => ({ ...one, picture: picture(ONE) }));
    await expect(banners.setHomeBanners(admin, seven)).rejects.toMatchObject({ reason: "homeBanner.tooMany" });
    expect(await db.select().from(platformSettings)).toHaveLength(0);
  });

  it("is NetLet's to change, never a store's", async () => {
    await expect(banners.setHomeBanners(seller, [{ picture: picture(ONE), link: null, nameEn: null, nameAr: null }])).rejects.toThrow(/FORBIDDEN/);
  });

  it("never reaches the settings page", async () => {
    await banners.setHomeBanners(admin, [{ picture: picture(ONE), link: "/deals", nameEn: "Deals", nameAr: null }]);
    const listed = await settings.listSettings(admin);
    expect(listed.some(entry => entry.key.startsWith("homebanner:"))).toBe(false);
  });
});
