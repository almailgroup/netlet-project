/**
 * Deals, a brand's page, a season's page and the taste rails find a product
 * however old it is.
 *
 * Each read the shop's newest hundred products (the brands' list and Deals)
 * or its newest hundred and twenty or two hundred (Picked for you, Bought
 * together) and looked there. On a shop of nine hundred a saving on anything
 * older was on no page, a brand's page was empty, and a product page older
 * than the newest two hundred never drew what is bought with it. The shop
 * here holds the products being looked for behind a hundred and thirty newer
 * ones.
 */
import { PGlite } from "@electric-sql/pglite";
import { drizzle } from "drizzle-orm/pglite";
import { readFileSync, readdirSync } from "node:fs";
import path from "node:path";
import { beforeAll, describe, expect, it, vi } from "vitest";
import { cartItems, carts, categories, occasions, products, productVariants, vendors } from "../../database/schema.js";

let db: ReturnType<typeof drizzle>;
let catalog: typeof import("./catalog");
let shelves: typeof import("./homeShelves");
let recommendations: typeof import("./recommendations");
let together: typeof import("./together");
let occasionsOf: typeof import("./occasions");
const ids: Record<string, number> = {};
const variantOf: Record<string, number> = {};

type Made = {
  handle: string;
  vendorId: number;
  /** Minutes before now it was last changed: the shelf runs newest first. */
  age: number;
  categoryId?: number;
  brand?: string;
  tags?: string[];
  price?: string;
  was?: string;
  refurbished?: boolean;
  title?: string;
};

async function make(rows: Made[]) {
  const now = Date.now();
  const made = await db.insert(products).values(rows.map(row => ({
    vendorId: row.vendorId, categoryId: row.categoryId ?? null, handle: row.handle, title: row.title ?? row.handle, status: "published" as const,
    tags: row.tags ?? [],
    attributes: [
      ...(row.brand ? [{ namespace: "spec", key: "brand", label: "Brand", value: row.brand }] : []),
      ...(row.refurbished ? [{ namespace: "spec", key: "condition", label: "Condition", value: "refurbished" }] : []),
    ],
    updatedAt: new Date(now - row.age * 60_000),
  }))).returning();
  const variants = await db.insert(productVariants).values(made.map((row, index) => ({
    productId: row.id, title: "Default", price: rows[index].price ?? "10.000", compareAtPrice: rows[index].was ?? null, stock: 5,
  }))).returning();
  made.forEach((row, index) => { ids[row.handle] = row.id; variantOf[row.handle] = variants[index].id; });
}

beforeAll(async () => {
  const client = new PGlite();
  db = drizzle(client);
  const dir = path.resolve(import.meta.dirname, "../../database");
  for (const file of readdirSync(dir).filter(n => n.endsWith(".sql")).sort()) {
    for (const statement of readFileSync(path.join(dir, file), "utf-8").split("--> statement-breakpoint")) {
      if (statement.trim()) await client.exec(statement);
    }
  }
  vi.doMock("./db", () => ({ getDb: async () => db }));
  catalog = await import("./catalog");
  shelves = await import("./homeShelves");
  recommendations = await import("./recommendations");
  together = await import("./together");
  occasionsOf = await import("./occasions");

  const [permitted] = await db.insert(vendors).values({ slug: "permitted", name: "Permitted", status: "approved", discountLicenceNumber: "MOCI-1" }).returning();
  const [lapsed] = await db.insert(vendors).values({ slug: "lapsed", name: "Lapsed", status: "approved", discountLicenceNumber: "MOCI-2", discountLicenceExpiresAt: new Date(Date.now() - 86_400_000) }).returning();
  const [electronics] = await db.insert(categories).values({ slug: "electronics", name: "Electronics" }).returning();
  const [style] = await db.insert(categories).values({ slug: "style", name: "Style" }).returning();

  /* A hundred and thirty jewellery pieces, all newer than anything looked for. */
  await make(Array.from({ length: 130 }, (_, index) => ({ handle: `ring-${index}`, vendorId: permitted.id, age: index + 1, categoryId: style.id, brand: "Acme, Inc.", tags: ["ring"] })));
  const old = 5_000;
  await make([
    { handle: "tv", vendorId: permitted.id, age: old, categoryId: electronics.id, brand: "Samsung", price: "60.000", was: "100.000", tags: ["screen"] },
    { handle: "phone", vendorId: permitted.id, age: old + 1, categoryId: electronics.id, brand: "Samsung", price: "90.000", was: "100.000", tags: ["screen"] },
    { handle: "rug", vendorId: permitted.id, age: old + 2, price: "20.000", was: "40.000", brand: "Loom" },
    { handle: "raised", vendorId: permitted.id, age: old + 3, price: "50.000", was: "50.000" },
    { handle: "unlicensed", vendorId: lapsed.id, age: old + 4, price: "10.000", was: "90.000", brand: "Samsung" },
    { handle: "fixed-up", vendorId: permitted.id, age: old + 5, brand: "Samsung", price: "10.000", was: "20.000", refurbished: true },
    { handle: "school-bag", vendorId: permitted.id, age: old + 6, tags: ["Back-to-School"] },
    { handle: "lamp", vendorId: permitted.id, age: old + 7, tags: ["عيد الأم"] },
    { handle: "opening-gift", vendorId: permitted.id, age: old + 8, tags: ["Opening Week"] },
  ]);
}, 120_000);

const handles = (list: { handle: string }[]) => list.map(product => product.handle);

describe("the Deals page", () => {
  it("finds a saving however old the product is, the deepest first", async () => {
    expect(handles(await catalog.listProducts({ onOffer: true }))).toEqual(["rug", "tv", "phone"]);
  });

  it("keeps to the store's permit, and to a was-price that is really higher", async () => {
    const list = handles(await catalog.listProducts({ onOffer: true }));
    expect(list).not.toContain("unlicensed");
    expect(list).not.toContain("raised");
  });

  it("is the new shop's, and the refurbished section has its own", async () => {
    expect(handles(await catalog.listProducts({ onOffer: true, condition: "refurbished" }))).toEqual(["fixed-up"]);
  });

  it("narrows to a department, and to as many as were asked for", async () => {
    expect(handles(await catalog.listProducts({ onOffer: true, collectionHandle: "electronics" }))).toEqual(["tv", "phone"]);
    expect(handles(await catalog.listProducts({ onOffer: true, first: 1 }))).toEqual(["rug"]);
  });
});

describe("a brand's page", () => {
  it("finds every product of the brand, newest first", async () => {
    expect(handles(await catalog.listProducts({ brands: ["Samsung"] }))).toEqual(["tv", "phone", "unlicensed"]);
  });

  it("takes several brands, a brand with a comma in it, and offers with them", async () => {
    expect(handles(await catalog.listProducts({ brands: ["Samsung", "Loom"], onOffer: true }))).toEqual(["rug", "tv", "phone"]);
    expect(await catalog.listProducts({ brands: ["Acme, Inc."], first: 100 })).toHaveLength(100);
    expect(await catalog.listProducts({ brands: ["Nobody"] })).toEqual([]);
  });

  it("is counted over the whole shelf by the brands' list", async () => {
    expect(await shelves.listBrands()).toEqual([
      { name: "Acme, Inc.", count: 130 },
      { name: "Samsung", count: 3 },
      { name: "Loom", count: 1 },
    ]);
  });
});

describe("a season's page", () => {
  it("finds what the stores tagged for it, in either language and however spelled", async () => {
    expect(handles(await catalog.listProducts({ occasions: ["back-to-school"] }))).toEqual(["school-bag"]);
    expect(handles(await catalog.listProducts({ occasions: ["back-to-school", "mothers-day"] }))).toEqual(["school-bag", "lamp"]);
  });

  it("finds nothing for an address that names no season, never everything", async () => {
    expect(await catalog.listProducts({ occasions: ["not-a-season"] })).toEqual([]);
  });

  it("knows the words of a season NetLet made, while it takes the stores' tags", async () => {
    const row = { title: "Opening week", titleAr: "أسبوع الافتتاح", startsOn: "2026-01-01", endsOn: "2026-12-31" };
    await db.insert(occasions).values([
      { ...row, slug: "opening-week", status: "published", includeTagged: true },
      { ...row, slug: "opening-week-2", status: "published", includeTagged: false },
      { ...row, slug: "opening-week-3", status: "draft", includeTagged: true },
    ]);
    expect(handles(await catalog.listProducts({ occasions: ["opening-week"] }))).toEqual(["opening-gift"]);
    expect(await catalog.listProducts({ occasions: ["opening-week-2"] })).toEqual([]);
    expect(await catalog.listProducts({ occasions: ["opening-week-3"] })).toEqual([]);
  });

  /* Mother's Day is the calendar's on 10 March, and Opening week NetLet's own all year. */
  it("hands the home page what is tagged for today's, however old", async () => {
    const live = await occasionsOf.liveOccasions("en", new Date("2026-03-10T09:00:00.000Z"));
    expect(live.occasions.map(occasion => occasion.slug).sort()).toEqual(["opening-week", "opening-week-2"]);
    expect(handles(live.tagged)).toEqual(["lamp", "opening-gift"]);
  });
});

describe("a product's related shelf", () => {
  it("is chosen from its own kind, however many newer rings the shop has", async () => {
    await make([{ handle: "older-phone", title: "Galaxy mobile phone", vendorId: 1, categoryId: (await db.select().from(categories)).find(row => row.slug === "electronics")!.id, age: 9_000 }]);
    expect(handles(await catalog.relatedTo(ids.phone))).toEqual(["older-phone", "tv"]);
  });

  it("is empty for one filed nowhere that shares nothing, and for one the shop does not show", async () => {
    expect(await catalog.relatedTo(ids["fixed-up"])).toEqual([]);
    expect(await catalog.relatedTo(999_999)).toEqual([]);
  });
});

describe("the taste rails", () => {
  it("learn from a product older than the shelf they rank", async () => {
    const rail = await recommendations.recommendFor({ userId: null, cartId: null, viewed: [String(ids.phone), String(ids.tv), String(ids["ring-3"])], limit: 8 });
    expect(rail.terms).toContain("electronics");
  });

  it("pick a deal however old it is", async () => {
    const rail = await recommendations.recommendFor({ userId: null, cartId: null, viewed: [String(ids.phone), String(ids["ring-1"]), String(ids["ring-2"])], onOffer: true, limit: 8 });
    expect(handles(rail.items.map(item => item.product))).toContain("tv");
  });

  it("draw what is bought with a product older than the newest two hundred", async () => {
    await make(Array.from({ length: 90 }, (_, index) => ({ handle: `bead-${index}`, vendorId: 1, age: 200 + index })));
    for (let bag = 0; bag < 12; bag += 1) {
      const token = `bag-together-${bag}`;
      await db.insert(carts).values({ id: token });
      /* The phone and the rug go together; the rest are other bags. */
      await db.insert(cartItems).values(bag < 6
        ? [{ cartId: token, variantId: variantOf.phone, quantity: 1 }, { cartId: token, variantId: variantOf.rug, quantity: 1 }]
        : [{ cartId: token, variantId: variantOf[`ring-${bag}`], quantity: 1 }]);
    }
    const list = await together.boughtTogether(String(ids.phone));
    expect(handles(list.map(entry => entry.product))).toEqual(["rug"]);
  });
});
