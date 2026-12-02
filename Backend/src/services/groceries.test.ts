/**
 * NetLet Groceries' shelf (`listGroceries`), against a real Postgres: the
 * grocery products alone, only what the shop would show, each with its aisle.
 */
import { PGlite } from "@electric-sql/pglite";
import { drizzle } from "drizzle-orm/pglite";
import { readFileSync, readdirSync } from "node:fs";
import path from "node:path";
import { beforeAll, describe, expect, it, vi } from "vitest";
import { categories, products, productVariants, vendors } from "../../database/schema.js";

let db: ReturnType<typeof drizzle>;
let catalog: typeof import("./catalog");
const ids: Record<string, number> = {};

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

  const [store] = await db.insert(vendors).values({ slug: "souq", name: "Souq", status: "approved" }).returning();
  const [closed] = await db.insert(vendors).values({ slug: "closed", name: "Closed", status: "suspended" }).returning();
  const [grocery] = await db.insert(categories).values({ slug: "grocery", name: "Grocery", nameAr: "البقالة" }).returning();
  const [electronics] = await db.insert(categories).values({ slug: "electronics", name: "Electronics", nameAr: "إلكترونيات" }).returning();
  const product = async (handle: string, title: string, titleAr: string, values: Partial<typeof products.$inferInsert> = {}) => {
    const [row] = await db.insert(products).values({ vendorId: store.id, categoryId: grocery.id, handle, title, titleAr, status: "published", ...values }).returning();
    await db.insert(productVariants).values({ productId: row.id, title: "Default", price: "1.250", stock: 10 });
    ids[handle] = row.id;
  };
  await product("full-cream-milk", "Full cream milk 1L", "حليب كامل الدسم");
  await product("medjool-dates", "Medjool dates 1kg", "تمر مجدول");
  await product("mystery-box", "Mystery box", "صندوق");
  await product("draft-bread", "Arabic bread", "خبز عربي", { status: "draft" });
  await product("hidden-water", "Mineral water", "مياه معدنية", { vendorId: closed.id });
  await product("earbuds", "Wireless earbuds", "سماعات", { categoryId: electronics.id });
});

describe("NetLet Groceries' shelf", () => {
  it("is the grocery products the shop would show, newest first, and nothing else", async () => {
    const shelf = await catalog.listGroceries("en");
    expect(shelf.products.map(product => product.handle)).toEqual(["mystery-box", "medjool-dates", "full-cream-milk"]);
  });

  it("answers each product's aisle by its id, and none for one its words do not name", async () => {
    const shelf = await catalog.listGroceries("en");
    expect(shelf.aisles).toEqual({ [String(ids["full-cream-milk"])]: "dairy", [String(ids["medjool-dates"])]: "snacks" });
  });

  it("keeps them under no department, as the shop names them", async () => {
    const shelf = await catalog.listGroceries("ar");
    expect(shelf.products.every(product => product.productType === null)).toBe(true);
    expect(shelf.products.find(product => product.handle === "medjool-dates")?.title).toBe("تمر مجدول");
  });
});
