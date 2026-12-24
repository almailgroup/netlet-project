/**
 * The inventory rules, against a real Postgres.
 *
 * These are the tests that matter most in this system: a permission bug here
 * is one vendor editing another's catalog. PGlite runs the actual SQL, so the
 * foreign keys, the enums and the unique indexes are genuinely exercised.
 */
import { PGlite } from "@electric-sql/pglite";
import { drizzle } from "drizzle-orm/pglite";
import { and, eq, inArray, sql } from "drizzle-orm";
import { readFileSync, readdirSync } from "node:fs";
import path from "node:path";
import { afterAll, beforeAll, describe, expect, it, vi } from "vitest";
import { auditLog, cartItemAddons, cartItems, carts, categories, followedProducts, productAddons, productImages, products, productVariants, stockMovements, users, vendorMembers, vendors } from "../../database/schema.js";
import type { Actor } from "../../../Shared/inventory/permissions.js";
import type { ProductSort } from "../../../Shared/inventory/productSort.js";

let db: ReturnType<typeof drizzle>;
let inv: typeof import("./inventory");
let audit: typeof import("./audit");
let inv2: typeof import("./productReview");

const ids = { acme: 0, other: 0, admin: 0, owner: 0, staff: 0, acmeProduct: 0, acmeVariant: 0, otherProduct: 0 };

beforeAll(async () => {
  const client = new PGlite();
  db = drizzle(client);

  const dir = path.resolve(import.meta.dirname, "../../database");
  for (const file of readdirSync(dir).filter(n => n.endsWith(".sql")).sort()) {
    for (const statement of readFileSync(path.join(dir, file), "utf-8").split("--> statement-breakpoint")) {
      if (statement.trim()) await client.exec(statement);
    }
  }

  /*
   * The data layer reaches for the app's pool; point it at this one.
   *
   * The rest of the module is kept, not replaced. It used to be stubbed out
   * wholesale with a hand-rolled `createUser`, which stopped being necessary
   * when the credential writes moved to `logins.ts`: that module takes `getDb`
   * as an import, so redirecting it here points the *real* `createUser` at this
   * database. Spreading the actual module also means a helper added to `db.ts`
   * later does not silently arrive here as `undefined`.
   */
  vi.doMock("./db", async () => {
    const actual = await vi.importActual<typeof import("./db.js")>("./db.js");
    return { ...actual, getDb: async () => db };
  });

  /*
   * One address stands in for the race the pre-check cannot close: the real
   * `createUser` returns null when the address was taken between the check and
   * the write, and that is what drives the store rollback. Everything else
   * delegates, so the rollback is tested against the real write.
   */
  vi.doMock("./logins", async () => {
    const actual = await vi.importActual<typeof import("./logins.js")>("./logins.js");
    return {
      ...actual,
      createUser: async (input: Parameters<typeof actual.createUser>[0]) =>
        input.email.trim().toLowerCase() === "race@netlet.test" ? null : actual.createUser(input),
    };
  });
  inv = await import("./inventory");
  audit = await import("./audit");
  inv2 = await import("./productReview");

  const [admin] = await db.insert(users).values({ email: "admin@netlet.test", role: "admin" }).returning();
  const [owner] = await db.insert(users).values({ email: "owner@acme.test" }).returning();
  const [staff] = await db.insert(users).values({ email: "staff@acme.test" }).returning();
  ids.admin = admin.id; ids.owner = owner.id; ids.staff = staff.id;

  const [acme] = await db.insert(vendors).values({ slug: "acme", name: "Acme", status: "approved" }).returning();
  const [other] = await db.insert(vendors).values({ slug: "other", name: "Other", status: "approved" }).returning();
  ids.acme = acme.id; ids.other = other.id;

  await db.insert(vendorMembers).values([
    { vendorId: acme.id, userId: owner.id, role: "owner" },
    { vendorId: acme.id, userId: staff.id, role: "staff" },
  ]);

  const [p1] = await db.insert(products).values({ vendorId: acme.id, handle: "acme-lamp", title: "Acme Lamp" }).returning();
  const [p2] = await db.insert(products).values({ vendorId: other.id, handle: "other-kettle", title: "Other Kettle" }).returning();
  ids.acmeProduct = p1.id; ids.otherProduct = p2.id;
  const [v1] = await db.insert(productVariants).values({ productId: p1.id, title: "Default", price: "24.500", stock: 5 }).returning();
  ids.acmeVariant = v1.id;
  // Priced, because publishing an unpriced product is refused — and a kettle
  // nobody can buy was never a realistic fixture anyway.
  await db.insert(productVariants).values({ productId: p2.id, title: "Default", price: "11.250", stock: 3 });
}, 60_000);

const adminActor = (): Actor => ({ kind: "admin", userId: ids.admin });
const ownerActor = (): Actor => ({ kind: "vendor", userId: ids.owner, vendorId: ids.acme, role: "owner" });
const staffActor = (): Actor => ({ kind: "vendor", userId: ids.staff, vendorId: ids.acme, role: "staff" });

describe("resolveActor", () => {
  it("makes a platform admin an admin, regardless of memberships", async () => {
    expect(await inv.resolveActor({ id: ids.admin, role: "admin" })).toEqual({ kind: "admin", userId: ids.admin });
  });

  it("reads a vendor's rank from their membership", async () => {
    expect(await inv.resolveActor({ id: ids.staff, role: "user" }))
      .toEqual({ kind: "vendor", userId: ids.staff, vendorId: ids.acme, role: "staff" });
  });

  it("leaves somebody with no membership an ordinary shopper", async () => {
    const [nobody] = await db.insert(users).values({ email: "nobody@example.test" }).returning();
    expect(await inv.resolveActor({ id: nobody.id, role: "user" })).toEqual({ kind: "customer", userId: nobody.id });
  });
});

describe("scope", () => {
  it("shows a vendor only its own products", async () => {
    const { rows } = await inv.listProductsFor(ownerActor());
    expect(rows.map(r => r.handle)).toEqual(["acme-lamp"]);
  });

  it("shows an admin every vendor's", async () => {
    const { rows } = await inv.listProductsFor(adminActor());
    expect(rows.map(r => r.handle).sort()).toEqual(["acme-lamp", "other-kettle"]);
  });

  /* A link naming products opens those alone, and never another store's for a seller. */
  it("narrows to the products a link names, inside the asker's scope", async () => {
    const named = await inv.listProductsFor(adminActor(), undefined, { ids: [ids.otherProduct] });
    expect(named.rows.map(r => r.handle)).toEqual(["other-kettle"]);
    expect(named.total).toBe(1);
    const seller = await inv.listProductsFor(ownerActor(), undefined, { ids: [ids.otherProduct] });
    expect(seller.rows).toEqual([]);
  });

  // The one that matters: asking for a specific id belonging to someone else
  // must refuse rather than answer.
  it("refuses to fetch another vendor's product by id", async () => {
    await expect(inv.getProduct(ownerActor(), ids.otherProduct)).rejects.toThrow("FORBIDDEN:product.view");
  });

  it("refuses to edit another vendor's product", async () => {
    await expect(inv.updateProduct(ownerActor(), ids.otherProduct, { title: "Hijacked" }))
      .rejects.toThrow("FORBIDDEN:product.edit");
    const [row] = await db.select().from(products).where(eq(products.id, ids.otherProduct));
    expect(row.title).toBe("Other Kettle");
  });
});

describe("rank", () => {
  it("lets staff move stock", async () => {
    const level = await inv.adjustStock(staffActor(), ids.acmeVariant, 10, "received");
    expect(level).toBe(15);
  });

  it("stops staff creating or publishing", async () => {
    await expect(inv.createProduct(staffActor(), { vendorId: ids.acme, title: "Sneaky" }))
      .rejects.toThrow("FORBIDDEN:product.create");
    await expect(inv.setProductStatus(staffActor(), ids.acmeProduct, "published"))
      .rejects.toThrow("FORBIDDEN:product.publish");
  });

  it("stops a vendor setting its own commission, at every rank", async () => {
    await expect(inv.setVendorCommission(ownerActor(), ids.acme, "0.00"))
      .rejects.toThrow("FORBIDDEN:vendor.setCommission");
  });
});

describe("stock", () => {
  it("never goes below zero, and records what really happened", async () => {
    const level = await inv.adjustStock(adminActor(), ids.acmeVariant, -1000, "correction");
    expect(level).toBe(0);
    const [latest] = await db.select().from(stockMovements)
      .where(eq(stockMovements.variantId, ids.acmeVariant))
      .orderBy(stockMovements.id);
    expect(latest).toBeDefined();
    const all = await db.select().from(stockMovements).where(eq(stockMovements.variantId, ids.acmeVariant));
    const clamped = all[all.length - 1];
    // Asked for -1000 from 15; the history says -15, matching the level.
    expect({ delta: clamped.delta, resulting: clamped.resulting }).toEqual({ delta: -15, resulting: 0 });
  });

  it("attributes the movement to whoever made it", async () => {
    await inv.adjustStock(staffActor(), ids.acmeVariant, 3, "returned");
    const all = await db.select().from(stockMovements).where(eq(stockMovements.variantId, ids.acmeVariant));
    expect(all[all.length - 1].actorId).toBe(ids.staff);
  });
});

describe("publishing", () => {
  it("sends an untrusted vendor's product to review rather than live", async () => {
    const status = await inv.setProductStatus(ownerActor(), ids.acmeProduct, "published");
    expect(status).toBe("pending_review");
  });

  it("publishes straight away for a vendor trusted with autoPublish", async () => {
    await db.update(vendors).set({ autoPublish: true }).where(eq(vendors.id, ids.acme));
    const status = await inv.setProductStatus(ownerActor(), ids.acmeProduct, "published");
    expect(status).toBe("published");
    await db.update(vendors).set({ autoPublish: false }).where(eq(vendors.id, ids.acme));
  });

  it("lets an admin publish anything directly", async () => {
    expect(await inv.setProductStatus(adminActor(), ids.otherProduct, "published")).toBe("published");
  });
});

describe("the storefront's view", () => {
  it("shows published products of approved vendors", async () => {
    const rows = await inv.publishedCatalog();
    expect(rows.map(r => r.handle).sort()).toEqual(["acme-lamp", "other-kettle"]);
  });

  // Suspension must empty the shelf without anyone editing a product.
  it("hides a suspended vendor's products without touching them", async () => {
    await db.update(vendors).set({ status: "suspended" }).where(eq(vendors.id, ids.other));
    const rows = await inv.publishedCatalog();
    expect(rows.map(r => r.handle)).toEqual(["acme-lamp"]);
    expect(await inv.publishedProduct("other-kettle")).toBeNull();
    const [row] = await db.select().from(products).where(eq(products.id, ids.otherProduct));
    expect(row.status).toBe("published");
    await db.update(vendors).set({ status: "approved" }).where(eq(vendors.id, ids.other));
  });

  it("carries variants and images with each product", async () => {
    const one = await inv.publishedProduct("acme-lamp");
    expect(one?.variants).toHaveLength(1);
    expect(one?.variants[0].price).toBe("24.500");
  });
});

describe("creating", () => {
  it("gives a new product a slug and a variant it can be priced with", async () => {
    const row = await inv.createProduct(ownerActor(), { vendorId: ids.acme, title: "Acme Lamp" });
    // The slug is taken, so it deduplicates rather than colliding.
    expect(row.handle).toBe("acme-lamp-2");
    const variants = await db.select().from(productVariants).where(eq(productVariants.productId, row.id));
    expect(variants).toHaveLength(1);
    expect(row.status).toBe("draft");
  });

  it("refuses to create inside another vendor", async () => {
    await expect(inv.createProduct(ownerActor(), { vendorId: ids.other, title: "Not mine" }))
      .rejects.toThrow("FORBIDDEN:product.create");
  });

  /* Every product starts as "New product", so without this every one was /products/new-product-N. */
  /* Drizzle refuses an update with nothing in it; a save that changed nothing was a 500. */
  it("treats a save with nothing in it as nothing to do", async () => {
    const made = await inv.createProduct(ownerActor(), { vendorId: ids.acme, title: "Untouched lamp" });
    const same = await inv.updateProduct(ownerActor(), made.id, {});
    expect(same.title).toBe("Untouched lamp");
  });

  it("re-makes a draft's address from its new name, and leaves a published one where it is", async () => {
    const first = await inv.createProduct(ownerActor(), { vendorId: ids.acme, title: "New product" });
    const second = await inv.createProduct(ownerActor(), { vendorId: ids.acme, title: "New product" });
    expect([first.handle, second.handle]).toEqual(["new-product", "new-product-2"]);

    const renamed = await inv.updateProduct(ownerActor(), first.id, { title: "Brass Floor Lamp" });
    expect(renamed.handle).toBe("brass-floor-lamp");
    /* The same name again, or a description edit, keeps it. */
    expect((await inv.updateProduct(ownerActor(), first.id, { title: "Brass Floor Lamp", description: "Tall." })).handle).toBe("brass-floor-lamp");
    /* Two drafts given one name do not collide. */
    expect((await inv.updateProduct(ownerActor(), second.id, { title: "Brass Floor Lamp" })).handle).toBe("brass-floor-lamp-2");

    await db.update(products).set({ status: "published" }).where(eq(products.id, first.id));
    expect((await inv.updateProduct(ownerActor(), first.id, { title: "Copper Floor Lamp" })).handle).toBe("brass-floor-lamp");
  });

  /* A department id comes from the form; an unknown one reached the foreign
     key as a 500. And what the list's "No department" filter narrows to is
     what "Move to department" files, one product at a time through this save. */
  it("refuses a department that does not exist, and files an unfiled product into one that does", async () => {
    await expect(inv.createProduct(ownerActor(), { vendorId: ids.acme, title: "Nowhere lamp", categoryId: 987654 }))
      .rejects.toThrow("NO_SUCH_DEPARTMENT");
    const unfiled = await inv.createProduct(ownerActor(), { vendorId: ids.acme, title: "Unfiled ring" });
    await expect(inv.updateProduct(ownerActor(), unfiled.id, { categoryId: 987654 })).rejects.toThrow("NO_SUCH_DEPARTMENT");

    const listed = await inv.listProductsFor(ownerActor(), ids.acme, { noDepartment: true, pageSize: 200 });
    expect(listed.rows.map(row => row.id)).toContain(unfiled.id);
    expect(listed.rows.every(row => row.categoryId === null)).toBe(true);

    const [style] = await db.insert(categories)
      .values({ slug: "style", name: "Style", nameAr: "الأزياء", position: 4 })
      .onConflictDoUpdate({ target: categories.slug, set: { name: "Style" } })
      .returning({ id: categories.id });
    await inv.updateProduct(ownerActor(), unfiled.id, { categoryId: style.id });
    const after = await inv.listProductsFor(ownerActor(), ids.acme, { noDepartment: true, pageSize: 200 });
    expect(after.rows.map(row => row.id)).not.toContain(unfiled.id);
  });

  /* The products list's "Set brand": the row the Brand filter reads, guarded by the product's own store. */
  it("sets a product's brand, and refuses another store's product", async () => {
    const made = await inv.createProduct(ownerActor(), { vendorId: ids.acme, title: "Branded ring" });
    await inv.setProductBrand(ownerActor(), made.id, "Gemellry");
    const [saved] = await db.select().from(products).where(eq(products.id, made.id));
    expect(saved.attributes.filter(row => row.key === "brand")).toEqual([{ namespace: "spec", key: "brand", label: "Brand", value: "Gemellry" }]);
    await expect(inv.setProductBrand(ownerActor(), ids.otherProduct, "Gemellry")).rejects.toThrow(/FORBIDDEN/);
    await expect(inv.setProductBrand(ownerActor(), made.id, "Call 99887766")).rejects.toThrow("admin.bulkBrandInvalid");
  });

  /* The products list's "Set subcategory": the Type row subcategoryFor reads first, only in that subcategory's own department. */
  it("files a product under one of its department's subcategories, and refuses another department's or none", async () => {
    const { subcategoryFor } = await import("../../../Shared/commerce/subcategories");
    const [electronics] = await db.insert(categories)
      .values({ slug: "electronics", name: "Electronics", nameAr: "إلكترونيات", position: 0 })
      .onConflictDoUpdate({ target: categories.slug, set: { name: "Electronics" } })
      .returning({ id: categories.id });
    const made = await inv.createProduct(ownerActor(), { vendorId: ids.acme, title: "Model X200", categoryId: electronics.id });
    await inv.setProductSubcategory(ownerActor(), made.id, { department: "electronics", sub: "phones" });
    const [saved] = await db.select().from(products).where(eq(products.id, made.id));
    expect(saved.attributes.filter(row => row.key === "type")).toEqual([{ namespace: "spec", key: "type", label: "Type", value: "Mobile phones" }]);
    expect(subcategoryFor({ department: "Electronics", titles: [saved.title], tags: [], type: "Mobile phones" })).toBe("phones");
    /* Moved on: the row is replaced, not doubled. */
    await inv.setProductSubcategory(ownerActor(), made.id, { department: "electronics", sub: "tablets" });
    const [moved] = await db.select().from(products).where(eq(products.id, made.id));
    expect(moved.attributes.filter(row => row.key === "type").map(row => row.value)).toEqual(["Tablets"]);
    await expect(inv.setProductSubcategory(ownerActor(), made.id, { department: "beauty", sub: "skincare" })).rejects.toThrow("admin.bulkSubcategoryElsewhere");
    const unfiled = await inv.createProduct(ownerActor(), { vendorId: ids.acme, title: "Loose item" });
    await expect(inv.setProductSubcategory(ownerActor(), unfiled.id, { department: "electronics", sub: "phones" })).rejects.toThrow("admin.bulkSubcategoryElsewhere");
    await expect(inv.setProductSubcategory(ownerActor(), ids.otherProduct, { department: "electronics", sub: "phones" })).rejects.toThrow(/FORBIDDEN/);
  });

  /* What "Copy photos to NetLet" works through: a photo still on another site. */
  it("narrows the list to products with a photo on another site", async () => {
    const away = await inv.createProduct(ownerActor(), { vendorId: ids.acme, title: "Photo elsewhere" });
    const home = await inv.createProduct(ownerActor(), { vendorId: ids.acme, title: "Photo at home" });
    await db.insert(productImages).values([
      { productId: away.id, url: "https://shop.example/a.jpg", position: 0 },
      { productId: home.id, url: "/media/abcdefghijklmnopqrstuvwx.jpg", position: 0 },
      { productId: home.id, url: "https://shop.example/clip.mp4", position: 1, kind: "video" },
    ]);
    const listed = await inv.listProductsFor(ownerActor(), ids.acme, { offSitePhotos: true, pageSize: 200 });
    const found = listed.rows.map(row => row.id);
    expect(found).toContain(away.id);
    expect(found).not.toContain(home.id);
  });

  /* A "Generate with AI" draft arrives with an Arabic description and rows by
     the department's keys; the editor reads `spec` rows, so that is where they go. */
  it("keeps the Arabic description and the department's rows, in the editor's namespace", async () => {
    const [electronics] = await db.insert(categories)
      .values({ slug: "electronics", name: "Electronics", nameAr: "الإلكترونيات", position: 1 })
      .onConflictDoUpdate({ target: categories.slug, set: { name: "Electronics" } })
      .returning({ id: categories.id });
    const row = await inv.createProduct(ownerActor(), {
      vendorId: ids.acme,
      title: "Drafted Phone",
      description: "A phone.",
      descriptionAr: "  هاتف.  ",
      categoryId: electronics.id,
      warranty: "12 months",
      specs: [{ key: "brand", value: "Acme" }, { key: "volume", value: "50" }, { key: "warranty", value: "6 months" }],
    });
    const [saved] = await db.select().from(products).where(eq(products.id, row.id));
    expect(saved.descriptionAr).toBe("هاتف.");
    expect(saved.attributes).toEqual([
      { namespace: "spec", key: "brand", label: "Brand", value: "Acme" },
      { namespace: "spec", key: "warranty", label: "Warranty", value: "12 months" },
    ]);
  });
});

/*
 * Bulk upload (3.3.3). The reading and the refusing are proved pure in
 * `Shared/inventory/bulkUpload.test.ts`; what is here is the half that cannot
 * be — that a file naming one title twice does not collide on the handle
 * index, that a category name is resolved to an id rather than invented, and
 * that a failure leaves the shelf exactly as it was.
 */
/*
 * The review queue's triage (3.6.2). The checks are proved pure in
 * `Shared/inventory/productReview.test.ts`; what is here is that it reads the
 * right rows — the variants' prices and the image count come from two other
 * tables, and a product with none of either is the ordinary case.
 */
describe("reviewing what is waiting", () => {
  it("reads a product's own variants and images", async () => {
    const [made] = await db.insert(products).values({
      vendorId: ids.acme,
      handle: "flagged-lamp",
      title: "Lamp",
      description: "Call 9123 4567",
      status: "pending_review",
    }).returning();
    await db.insert(productVariants).values({ productId: made.id, title: "Default", price: "0.000" });

    const [reviewed] = await inv2.reviewProducts(adminActor(), [made.id]);
    expect(reviewed.attention).toBe(true);
    const findings = reviewed.flags.map(flag => flag.finding);
    expect(findings).toEqual(expect.arrayContaining(["contactInText", "zeroPrice", "noImages", "noCategory"]));
  });

  it("refuses somebody who does not review products", async () => {
    await expect(inv2.reviewProducts(staffActor(), [ids.acmeProduct])).rejects.toThrow("FORBIDDEN:product.review");
  });

  it("asks for nothing when given nothing", async () => {
    expect(await inv2.reviewProducts(adminActor(), [])).toEqual([]);
  });

  /* With no key the pass is absent rather than broken — the branch a real
     deployment without one takes. */
  it("has no model opinion without a key", async () => {
    expect(await inv2.modelConcernFor({ title: "Lamp", description: "A lamp." })).toBeNull();
  });
});

describe("importing a spreadsheet", () => {
  const row = (over: Partial<Parameters<typeof inv.bulkCreateProducts>[1]["rows"][number]> = {}) => ({
    title: "Imported Lamp", sku: null, price: "10.000", compareAtPrice: null,
    stock: 3, category: null, description: "", imageUrl: null, ...over,
  });

  it("creates a product and a priced variant for every row", async () => {
    const { created } = await inv.bulkCreateProducts(ownerActor(), {
      vendorId: ids.acme,
      rows: [row({ title: "Import A", sku: "IMP-A", stock: 4 }), row({ title: "Import B", price: "2.500" })],
    });
    expect(created).toBe(2);

    const [product] = await db.select().from(products).where(eq(products.handle, "import-a"));
    expect(product.status).toBe("draft");
    const [variant] = await db.select().from(productVariants).where(eq(productVariants.productId, product.id));
    expect(variant).toMatchObject({ sku: "IMP-A", price: "10.000", stock: 4 });
  });

  /*
   * The same SKU rule the editor applies. Both doors onto the shelf, for the
   * reason `assertPriced` guards both: a rule enforced at one of them is a rule
   * somebody works around by using the other.
   */
  it("refuses a file naming one code twice", async () => {
    await expect(inv.bulkCreateProducts(ownerActor(), {
      vendorId: ids.acme,
      rows: [row({ title: "Twin A", sku: "TWIN-1" }), row({ title: "Twin B", sku: "TWIN-1" })],
    })).rejects.toThrow("SKU_TAKEN");
  });

  it("refuses a code already on this store's shelf", async () => {
    await inv.saveVariant(ownerActor(), {
      productId: ids.acmeProduct, title: "On the shelf", sku: "SHELF-1", price: "3.000",
    });
    await expect(inv.bulkCreateProducts(ownerActor(), {
      vendorId: ids.acme,
      rows: [row({ title: "Clashing", sku: "SHELF-1" })],
    })).rejects.toThrow("SKU_TAKEN");
  });

  it("accepts a code another store already uses", async () => {
    await inv.saveVariant(adminActor(), {
      productId: ids.otherProduct, title: "Their code", sku: "THEIRS-1", price: "3.000",
    });
    const { created } = await inv.bulkCreateProducts(ownerActor(), {
      vendorId: ids.acme,
      rows: [row({ title: "Same code, our shop", sku: "THEIRS-1" })],
    });
    expect(created).toBe(1);
  });

  /*
   * `uniqueHandle` reads what is committed, and inside one transaction the
   * rows above it are not — so two rows with one title would both ask for the
   * same handle and fail the unique index at the very end, after everything
   * looked fine.
   */
  it("gives two rows with the same title two different handles", async () => {
    await inv.bulkCreateProducts(ownerActor(), {
      vendorId: ids.acme,
      rows: [row({ title: "Twin Lamp" }), row({ title: "Twin Lamp" }), row({ title: "Twin Lamp" })],
    });
    const made = await db.select().from(products).where(eq(products.vendorId, ids.acme));
    const handles = made.map(p => p.handle).filter(handle => handle.startsWith("twin-lamp"));
    expect(new Set(handles).size).toBe(handles.length);
    expect(handles).toHaveLength(3);
  });

  it("files a row under a category the catalog actually has, and nowhere otherwise", async () => {
    /* The migrations create the table; the departments come from the seed,
       which these fixtures do not run. */
    await db.insert(categories)
      .values({ slug: "home-and-kitchen", name: "Home & Kitchen", nameAr: "المنزل والمطبخ", position: 2 })
      .onConflictDoNothing();

    await inv.bulkCreateProducts(ownerActor(), {
      vendorId: ids.acme,
      rows: [row({ title: "Filed Lamp", category: "Home & Kitchen" }), row({ title: "Unfiled Lamp", category: "Invented" })],
    });
    const [filed] = await db.select().from(products).where(eq(products.handle, "filed-lamp"));
    const [unfiled] = await db.select().from(products).where(eq(products.handle, "unfiled-lamp"));
    expect(filed.categoryId).not.toBeNull();
    expect(unfiled.categoryId).toBeNull();
  });

  /*
   * A handle is ASCII, so an Arabic title reduces to the fallback `product` —
   * import ten and they are `product`, `product-2`, `product-3`, which is a
   * shop whose URLs say nothing. The seller's own code is the better seed.
   */
  it("names an Arabic-titled row after its code rather than nothing", async () => {
    await inv.bulkCreateProducts(ownerActor(), {
      vendorId: ids.acme,
      rows: [row({ title: "سماعات لاسلكية", sku: "IMP-BUDS" })],
    });
    const [made] = await db.select().from(products).where(eq(products.handle, "imp-buds"));
    expect(made.title).toBe("سماعات لاسلكية");
  });

  it("falls back to the old handle when there is no code either", async () => {
    await inv.bulkCreateProducts(ownerActor(), { vendorId: ids.acme, rows: [row({ title: "قهوة", sku: null })] });
    const made = await db.select().from(products).where(eq(products.vendorId, ids.acme));
    expect(made.some(p => p.handle.startsWith("product"))).toBe(true);
  });

  it("refuses to import into another vendor", async () => {
    await expect(inv.bulkCreateProducts(ownerActor(), { vendorId: ids.other, rows: [row()] }))
      .rejects.toThrow("FORBIDDEN:product.create");
  });

  it("writes nothing at all for an empty file", async () => {
    expect(await inv.bulkCreateProducts(ownerActor(), { vendorId: ids.acme, rows: [] })).toEqual({ created: 0 });
  });
});

describe("members", () => {
  it("lets an owner change a rank, and lists who is there", async () => {
    const after = await inv.setMemberRole(ownerActor(), ids.acme, ids.staff, "manager");
    expect(after.find(m => m.userId === ids.staff)?.role).toBe("manager");
    await inv.setMemberRole(ownerActor(), ids.acme, ids.staff, "staff");
  });

  it("stops staff managing the team", async () => {
    await expect(inv.setMemberRole(staffActor(), ids.acme, ids.owner, "staff"))
      .rejects.toThrow("FORBIDDEN:vendor.manageMembers");
  });

  it("stops an owner reaching into another vendor's team", async () => {
    await expect(inv.listMembers(ownerActor(), ids.other)).rejects.toThrow("FORBIDDEN:vendor.viewMembers");
  });
});

describe("product images", () => {
  it("replaces the whole list, in the order given", async () => {
    await inv.setProductImages(ownerActor(), ids.acmeProduct, [
      { url: "https://img/a.jpg", altText: "A" },
      { url: "https://img/b.jpg", altText: null },
    ]);
    let row = await inv.getProduct(ownerActor(), ids.acmeProduct);
    expect(row.images.map(i => i.url)).toEqual(["https://img/a.jpg", "https://img/b.jpg"]);
    expect(row.images.map(i => i.position)).toEqual([0, 1]);

    // Saving a shorter list removes the rest rather than leaving orphans.
    await inv.setProductImages(ownerActor(), ids.acmeProduct, [{ url: "https://img/b.jpg" }]);
    row = await inv.getProduct(ownerActor(), ids.acmeProduct);
    expect(row.images.map(i => i.url)).toEqual(["https://img/b.jpg"]);
  });

  it("lets staff look but not change the pictures", async () => {
    await expect(
      inv.setProductImages(staffActor(), ids.acmeProduct, [{ url: "https://img/c.jpg" }]),
    ).rejects.toThrow("FORBIDDEN:product.edit");
  });

  it("refuses a vendor reaching into another vendor's product", async () => {
    await expect(
      inv.setProductImages(ownerActor(), ids.otherProduct, [{ url: "https://img/c.jpg" }]),
    ).rejects.toThrow("FORBIDDEN:product.edit");
  });

  it("empties the list when given nothing", async () => {
    await inv.setProductImages(ownerActor(), ids.acmeProduct, []);
    const row = await inv.getProduct(ownerActor(), ids.acmeProduct);
    expect(row.images).toEqual([]);
  });
});

/*
 * Warranty and installation (3.1.2), on the owner's word: installation, plans
 * of a length and other extras, each in both languages. The names and the
 * rules are proved pure in `Shared/commerce/addons.test.ts`; what is here is
 * what needs the database — that a save keeps each extra's row, so a shopper's
 * ticked fitting in their bag survives the seller fixing a price.
 */
describe("warranty and installation", () => {
  it("names a blank extra in both languages and keeps a plan's length", async () => {
    const row = await inv.setProductAddons(ownerActor(), ids.acmeProduct, [
      { kind: "installation", label: "", price: "5.000" },
      { kind: "warranty", label: "", price: "12.500", warrantyMonths: 24 },
    ]);
    expect(row.addons.map(a => [a.kind, a.label, a.labelAr, a.price, a.warrantyMonths])).toEqual([
      ["installation", "Installation", "التركيب", "5.000", null],
      ["warranty", "2-year extended warranty", "ضمان ممتد لمدة سنتين", "12.500", 24],
    ]);
  });

  it("keeps each extra's row across a save, so a ticked one stays in the bag", async () => {
    const before = await inv.setProductAddons(ownerActor(), ids.acmeProduct, [
      { kind: "installation", label: "", price: "5.000" },
      { kind: "warranty", label: "", price: "12.500", warrantyMonths: 24 },
    ]);
    const [fitting, plan] = before.addons;
    const [cart] = await db.insert(carts).values({ id: "addon-cart" }).returning();
    const [line] = await db.insert(cartItems).values({ cartId: cart.id, variantId: ids.acmeVariant, quantity: 1 }).returning();
    await db.insert(cartItemAddons).values({ cartItemId: line.id, addonId: fitting.id });

    const after = await inv.setProductAddons(ownerActor(), ids.acmeProduct, [
      { id: fitting.id, kind: "installation", label: "", price: "6.000" },
      { id: plan.id, kind: "warranty", label: "", price: "12.500", warrantyMonths: 36 },
    ]);
    expect(after.addons.map(a => a.id)).toEqual([fitting.id, plan.id]);
    expect(after.addons[0].price).toBe("6.000");
    expect(after.addons[1].label).toBe("3-year extended warranty");
    expect(await db.select().from(cartItemAddons).where(eq(cartItemAddons.cartItemId, line.id))).toHaveLength(1);

    // Taken off, its tick goes with it; another product's id is a new row, never a move.
    const [elsewhere] = await db.insert(productAddons).values({ productId: ids.otherProduct, kind: "installation", label: "Theirs", price: "1.000" }).returning();
    const last = await inv.setProductAddons(ownerActor(), ids.acmeProduct, [
      { id: elsewhere.id, kind: "installation", label: "", price: "4.000" },
    ]);
    expect(last.addons).toHaveLength(1);
    expect(last.addons[0].id).not.toBe(elsewhere.id);
    expect(await db.select().from(cartItemAddons).where(eq(cartItemAddons.cartItemId, line.id))).toEqual([]);
    const [theirs] = await db.select().from(productAddons).where(eq(productAddons.id, elsewhere.id));
    expect(theirs).toMatchObject({ productId: ids.otherProduct, label: "Theirs", price: "1.000" });
    await db.delete(carts).where(eq(carts.id, cart.id));
  });

  it("refuses what the form refuses", async () => {
    await expect(inv.setProductAddons(ownerActor(), ids.acmeProduct, [{ kind: "installation", label: "", price: "0.000" }]))
      .rejects.toThrow("ADDON_NOT_SELLABLE");
    await expect(inv.setProductAddons(ownerActor(), ids.acmeProduct, [{ kind: "other", label: " ", price: "3.000" }]))
      .rejects.toThrow("ADDON_NOT_SELLABLE");
    await expect(inv.setProductAddons(ownerActor(), ids.acmeProduct, [
      { kind: "warranty", label: "", price: "3.000", warrantyMonths: 12 },
      { kind: "warranty", label: "", price: "4.000", warrantyMonths: 12 },
    ])).rejects.toThrow("ADDON_NOT_SELLABLE");
    await expect(inv.setProductAddons(staffActor(), ids.acmeProduct, [{ kind: "installation", label: "", price: "5.000" }]))
      .rejects.toThrow("FORBIDDEN:product.edit");
  });

  /* Before 0083 is pasted a seller still saves extras, without lengths. */
  it("saves extras on a database without plan lengths", async () => {
    const lengths = await import("./warrantyLengths.js");
    const before = await inv.setProductAddons(ownerActor(), ids.acmeProduct, [{ kind: "installation", label: "", price: "5.000" }]);
    await db.execute(sql.raw("alter table product_addons drop column warranty_months"));
    lengths.forgetWarrantyLengths();
    try {
      const after = await inv.setProductAddons(ownerActor(), ids.acmeProduct, [
        { id: before.addons[0].id, kind: "installation", label: "", price: "7.000" },
        { kind: "warranty", label: "Two extra years", price: "9.000" },
      ]);
      expect(after.addons.map(a => [a.id === before.addons[0].id, a.label, a.price, a.warrantyMonths])).toEqual([
        [true, "Installation", "7.000", null],
        [false, "Two extra years", "9.000", null],
      ]);
      const made = await inv.createProduct(ownerActor(), { vendorId: ids.acme, title: "Fitted before 0083", addons: [{ kind: "installation", label: "", price: "2.000" }] });
      expect((await inv.getProduct(ownerActor(), made.id)).addons.map(a => a.label)).toEqual(["Installation"]);
    } finally {
      await db.execute(sql.raw("alter table product_addons add column warranty_months integer"));
      lengths.forgetWarrantyLengths();
    }
  });

  it("writes the extras with a new product, or nothing at all", async () => {
    const made = await inv.createProduct(ownerActor(), {
      vendorId: ids.acme, title: "Washer with fitting",
      addons: [{ kind: "warranty", label: "Gold care", labelAr: "العناية الذهبية", price: "9.000", warrantyMonths: 12 }],
    });
    const row = await inv.getProduct(ownerActor(), made.id);
    expect(row.addons.map(a => [a.label, a.labelAr, a.warrantyMonths])).toEqual([["Gold care", "العناية الذهبية", 12]]);

    await expect(inv.createProduct(ownerActor(), {
      vendorId: ids.acme, title: "Washer refused", addons: [{ kind: "warranty", label: "", price: "9.000" }],
    })).rejects.toThrow("ADDON_NOT_SELLABLE");
    expect(await db.select().from(products).where(eq(products.title, "Washer refused"))).toEqual([]);
  });
});

describe("who reaches the admin panel", () => {
  it("lists everyone with their memberships, for an admin", async () => {
    const { rows: people } = await inv.listPeople(adminActor());
    const staffRow = people.find(person => person.email === "staff@acme.test");
    expect(staffRow).toBeTruthy();
    expect(staffRow!.vendors.map(v => v.role)).toEqual(["staff"]);
  });

  it("narrows by email or name", async () => {
    const { rows: people } = await inv.listPeople(adminActor(), { query: "staff@" });
    expect(people.map(person => person.email)).toEqual(["staff@acme.test"]);
  });

  /*
   * An account made with a phone alone has no email (0077). People searched
   * the email and the name, so a driver or a shop assistant who signed up by
   * phone could not be found by the number they gave, their row printed a
   * blank where the address goes, and a store could not take them on: the
   * add took an email and nothing else.
   */
  it("finds an account made with a phone by its number, says the number, and adds it to a store by it", async () => {
    const [phoned] = await db.insert(users).values({ email: null, phone: "+96599887766", name: "Bader Phone" }).returning();
    for (const query of ["9988 7766", "+965 ٩٩٨٨ ٧٧٦٦", "99887766", "7766", "bader"]) {
      const { rows } = await inv.listPeople(adminActor(), { query });
      expect(rows.map(row => row.id), query).toContain(phoned.id);
      expect(rows.find(row => row.id === phoned.id)).toMatchObject({ email: null, phone: "+96599887766" });
    }
    await inv.addMemberByEmail(adminActor(), ids.acme, "٩٩٨٨ ٧٧٦٦", "staff");
    const members = await inv.listMembers(adminActor(), ids.acme);
    expect(members.find(member => member.userId === phoned.id)).toMatchObject({ role: "staff", phone: "+96599887766" });
    /* A landline, or a number nobody has, names nobody. */
    await expect(inv.addMemberByEmail(adminActor(), ids.acme, "2222 3333", "staff")).rejects.toThrow("NO_SUCH_ACCOUNT");
    await expect(inv.addMemberByEmail(adminActor(), ids.acme, "5555 0001", "staff")).rejects.toThrow("NO_SUCH_ACCOUNT");
  });

  // The escalation this blocks: a vendor owner reading, and then editing, the
  // list of who administers the platform.
  it("refuses a vendor owner entirely", async () => {
    await expect(inv.listPeople(ownerActor())).rejects.toThrow("FORBIDDEN:stores.manage");
    await expect(inv.setUserAdmin(ownerActor(), ids.staff, true)).rejects.toThrow("FORBIDDEN:platform.manageUsers");
    await expect(inv.addMemberByEmail(ownerActor(), ids.acme, "staff@acme.test", "manager"))
      .rejects.toThrow("FORBIDDEN:stores.manage");
  });

  it("grants and revokes administrator", async () => {
    await inv.setUserAdmin(adminActor(), ids.owner, true);
    let row = (await db.select().from(users).where(eq(users.id, ids.owner)))[0];
    expect(row.role).toBe("admin");

    await inv.setUserAdmin(adminActor(), ids.owner, false);
    row = (await db.select().from(users).where(eq(users.id, ids.owner)))[0];
    expect(row.role).toBe("user");
  });

  it("will not let an administrator revoke their own access", async () => {
    await expect(inv.setUserAdmin(adminActor(), ids.admin, false)).rejects.toThrow("CANNOT_DEMOTE_SELF");
  });

  it("will not let the last administrator be removed", async () => {
    // Promote a second admin, then demote the first — allowed, because one is
    // left. Demoting that last one is not.
    await inv.setUserAdmin(adminActor(), ids.owner, true);
    const second: Actor = { kind: "admin", userId: ids.owner };
    await inv.setUserAdmin(second, ids.admin, false);

    await expect(inv.setUserAdmin({ kind: "admin", userId: ids.staff }, ids.owner, false))
      .rejects.toThrow("LAST_ADMIN");

    // Put the fixtures back for the tests that follow.
    await inv.setUserAdmin(second, ids.admin, true);
    await inv.setUserAdmin(adminActor(), ids.owner, false);
  });

  /* On the owner's word: the account OWNER_EMAIL names stays an
     administrator — nobody can take it away, and a sign-in puts it back if
     anything else did. */
  it("never lets anybody take the shop owner's administrator away", async () => {
    const { ENV } = await import("../core/env.js");
    const before = ENV.ownerEmail;
    ENV.ownerEmail = " STAFF@acme.test ";
    try {
      await inv.setUserAdmin(adminActor(), ids.staff, true);
      await expect(inv.setUserAdmin(adminActor(), ids.staff, false)).rejects.toThrow("OWNER_STAYS");
      expect((await db.select().from(users).where(eq(users.id, ids.staff)))[0].role).toBe("admin");
      const { rows } = await inv.listPeople(adminActor(), { query: "staff@" });
      expect(rows.map(person => person.owner)).toEqual([true]);

      // Taken away by hand in the database, it comes back at the next sign-in.
      await db.update(users).set({ role: "user" }).where(eq(users.id, ids.staff));
      const { keepOwnerAdmin } = await import("./logins.js");
      const [row] = await db.select().from(users).where(eq(users.id, ids.staff));
      expect((await keepOwnerAdmin(row)).role).toBe("admin");
      expect((await db.select().from(users).where(eq(users.id, ids.staff)))[0].role).toBe("admin");
      // Anybody else is left as they are.
      const [other] = await db.select().from(users).where(eq(users.id, ids.owner));
      expect((await keepOwnerAdmin(other)).role).toBe(other.role);
    } finally {
      ENV.ownerEmail = before;
      await db.update(users).set({ role: "user" }).where(eq(users.id, ids.staff));
    }
  });

  it("adds somebody to a vendor by address, and takes them out again", async () => {
    await inv.addMemberByEmail(adminActor(), ids.other, "staff@acme.test", "manager");
    let members = await inv.listMembers(adminActor(), ids.other);
    expect(members.map(m => m.role)).toEqual(["manager"]);

    await inv.removeMemberAsAdmin(adminActor(), ids.other, ids.staff);
    members = await inv.listMembers(adminActor(), ids.other);
    expect(members).toEqual([]);
  });

  it("refuses an address that has no account, rather than inventing one", async () => {
    await expect(inv.addMemberByEmail(adminActor(), ids.acme, "nobody@nowhere.test", "staff"))
      .rejects.toThrow("NO_SUCH_ACCOUNT");
    const rows = await db.select().from(users).where(eq(users.email, "nobody@nowhere.test"));
    expect(rows).toEqual([]);
  });

  /* The store's number comes from the page; one that names no store reached the
     foreign key and answered with a 500 and Postgres's sentence. Found by the
     API sweep, as an administrator. */
  it("answers a store that does not exist with not found, never a 500", async () => {
    const missing = 999_999;
    await expect(inv.addMemberByEmail(adminActor(), missing, "staff@acme.test", "staff")).rejects.toThrow("NOT_FOUND");
    await expect(inv.setMemberRole(adminActor(), missing, ids.staff, "staff")).rejects.toThrow("NOT_FOUND");
    await expect(inv.createProduct(adminActor(), { vendorId: missing, title: "Nowhere lamp" })).rejects.toThrow("NOT_FOUND");
    await expect(inv.bulkCreateProducts(adminActor(), {
      vendorId: missing,
      rows: [{ title: "Nowhere lamp", sku: null, price: "1.000", compareAtPrice: null, stock: 1, category: null, description: "", imageUrl: null }],
    })).rejects.toThrow("NOT_FOUND");
    const left = await db.select().from(vendorMembers).where(eq(vendorMembers.vendorId, missing));
    expect(left).toEqual([]);
  });

  it("refuses to approve, rate or badge a store that does not exist, and puts nothing on the trail", async () => {
    const missing = 999_999;
    await expect(inv.setVendorStatus(adminActor(), missing, "approved")).rejects.toThrow("NOT_FOUND");
    await expect(inv.setVendorCommission(adminActor(), missing, "5.00", null)).rejects.toThrow("NOT_FOUND");
    await expect(inv.setVendorBadges(adminActor(), missing, ["verified"])).rejects.toThrow("NOT_FOUND");
    await inv.removeMemberAsAdmin(adminActor(), missing, ids.staff);
    const trail = await db.select().from(auditLog).where(eq(auditLog.vendorId, missing));
    expect(trail).toEqual([]);
  });

  it("answers an account that does not exist with no such account", async () => {
    await expect(inv.setMemberRole(adminActor(), ids.acme, 999_999, "staff")).rejects.toThrow("NO_SUCH_ACCOUNT");
  });
});

describe("the admin portal's reports", () => {
  /* The low list is the shelf on sale, so the products its cases stock are on sale while they run. */
  beforeAll(async () => {
    await db.update(products).set({ status: "published" }).where(inArray(products.id, [ids.acmeProduct, ids.otherProduct]));
  });
  afterAll(async () => {
    await db.update(products).set({ status: "draft" }).where(inArray(products.id, [ids.acmeProduct, ids.otherProduct]));
  });

  it("counts a vendor's own products only, for that vendor", async () => {
    const mine = await inv.overview(ownerActor());
    const all = await inv.overview(adminActor());
    expect(all.draft + all.published + all.pendingReview + all.archived)
      .toBeGreaterThan(mine.draft + mine.published + mine.pendingReview + mine.archived);
  });

  it("does not show a vendor the platform's vendor counts", async () => {
    const mine = await inv.overview(ownerActor());
    expect(mine.vendorsPending).toBe(0);
    expect(mine.vendorsApproved).toBe(0);
    const all = await inv.overview(adminActor());
    expect(all.vendorsApproved).toBeGreaterThan(0);
  });

  /* The list is the shelf the counts above it count: products on sale. It
     took every product, so a store's page read "Running low 2" over a list of
     106, a hundred of them products still in review, and nothing on a row
     said a draft or an archived product was not for sale. */
  it("lists only the shelf shoppers buy from, as the counts above it do", async () => {
    const [draft] = await db.insert(products).values({ vendorId: ids.acme, handle: "low-draft", title: "Low draft" }).returning();
    const [archived] = await db.insert(products).values({ vendorId: ids.acme, handle: "low-archived", title: "Low archived", status: "archived" }).returning();
    const [draftLow] = await db.insert(productVariants).values({ productId: draft.id, title: "Draft, low", price: "1.000", stock: 1, lowStockAt: 5 }).returning();
    const [archivedOut] = await db.insert(productVariants).values({ productId: archived.id, title: "Archived, out", price: "1.000", stock: 0 }).returning();
    const listed = (await inv.lowStock(ownerActor(), { pageSize: 100 })).rows.map(row => row.variantId);
    expect(listed).not.toContain(draftLow.id);
    expect(listed).not.toContain(archivedOut.id);
  });

  it("judges low against each variant's own threshold, not a shared number", async () => {
    const [urgent] = await db.insert(productVariants).values({
      productId: ids.acmeProduct, title: "Reorders at 20", price: "1.000", stock: 3, lowStockAt: 20,
    }).returning();
    const [fine] = await db.insert(productVariants).values({
      productId: ids.acmeProduct, title: "Reorders at 2", price: "1.000", stock: 3, lowStockAt: 2,
    }).returning();

    const listed = (await inv.lowStock(ownerActor())).rows.map(row => row.variantId);
    // Identical raw stock, opposite verdicts — which is the whole point.
    expect(listed).toContain(urgent.id);
    expect(listed).not.toContain(fine.id);
  });

  it("puts the most urgent shortfall first", async () => {
    const [worse] = await db.insert(productVariants).values({
      productId: ids.acmeProduct, title: "Deep shortfall", price: "1.000", stock: 1, lowStockAt: 40,
    }).returning();
    const [milder] = await db.insert(productVariants).values({
      productId: ids.acmeProduct, title: "Shallow shortfall", price: "1.000", stock: 9, lowStockAt: 10,
    }).returning();

    const listed = (await inv.lowStock(ownerActor())).rows.map(row => row.variantId);
    expect(listed.indexOf(worse.id)).toBeLessThan(listed.indexOf(milder.id));
  });

  /* The scope and the "low" rule were joined by a bare `and`, and drizzle does
     not parenthesise the conditions it joins — so "this store's AND at zero
     OR under its threshold" let every other store's low variants through. */
  it("never shows a store another store's low stock", async () => {
    const [theirs] = await db.insert(productVariants).values({
      productId: ids.otherProduct, title: "Theirs, running low", price: "1.000", stock: 2, lowStockAt: 10,
    }).returning();
    const listed = (await inv.lowStock(ownerActor())).rows.map(row => row.variantId);
    expect(listed).not.toContain(theirs.id);
    expect((await inv.lowStock(adminActor())).rows.map(row => row.variantId)).toContain(theirs.id);
  });

  it("tells the store how many shoppers are waiting for it, and never who", async () => {
    const [empty] = await db.insert(productVariants).values({
      productId: ids.acmeProduct, title: "Wanted", price: "1.000", stock: 0, lowStockAt: null,
    }).returning();
    await db.insert(followedProducts).values([
      { userId: ids.admin, productId: String(ids.acmeProduct), backInStock: true },
      { userId: ids.staff, productId: String(ids.acmeProduct), backInStock: false },
    ]);
    const row = (await inv.lowStock(ownerActor())).rows.find(entry => entry.variantId === empty.id);
    expect(row?.waiting).toBe(1);
    expect(Object.keys(row ?? {})).not.toContain("userId");
  });

  /* A store with many products sold out could not find the few running low
     among them, nor one product by name: the list was one order and one
     filter. It narrows by `stockState`'s own answer now, and by words. */
  it("narrows the list to one state and by words, and counts each state", async () => {
    const [out] = await db.insert(productVariants).values({ productId: ids.acmeProduct, title: "Teal", sku: "TEAL-1", price: "1.000", stock: 0 }).returning();
    const [pre] = await db.insert(productVariants).values({ productId: ids.acmeProduct, title: "Amber", price: "1.000", stock: 0, preorderStock: 5 }).returning();
    const [low] = await db.insert(productVariants).values({ productId: ids.acmeProduct, title: "Coral", price: "1.000", stock: 2, lowStockAt: 6 }).returning();

    const all = await inv.lowStock(ownerActor(), { pageSize: 200 });
    expect(all.counts.out + all.counts.preorder + all.counts.low).toBe(all.total);

    const soldOut = await inv.lowStock(ownerActor(), { pageSize: 200, state: "out" });
    expect(soldOut.rows.map(row => row.variantId)).toContain(out.id);
    expect(soldOut.rows.map(row => row.variantId)).not.toContain(pre.id);
    expect(soldOut.rows.map(row => row.variantId)).not.toContain(low.id);
    expect(soldOut.total).toBe(all.counts.out);
    expect((await inv.lowStock(ownerActor(), { pageSize: 200, state: "preorder" })).rows.map(row => row.variantId)).toEqual(
      expect.arrayContaining([pre.id]),
    );
    const running = await inv.lowStock(ownerActor(), { pageSize: 200, state: "low" });
    expect(running.rows.map(row => row.variantId)).toContain(low.id);
    expect(running.rows.every(row => row.stock > 0)).toBe(true);

    const bySku = await inv.lowStock(ownerActor(), { query: "teal-1" });
    expect(bySku.rows.map(row => row.variantId)).toEqual([out.id]);
    expect(bySku.counts).toEqual({ out: 1, preorder: 0, low: 0 });
    expect((await inv.lowStock(ownerActor(), { query: "coral" })).rows.map(row => row.variantId)).toEqual([low.id]);
    /* "%" is a percent sign, not a wildcard. */
    expect((await inv.lowStock(ownerActor(), { query: "%" })).total).toBe(0);
  });

  it("finds another store's shelf by the store's name for NetLet, and never for a store", async () => {
    const [theirs] = await db.insert(productVariants).values({ productId: ids.otherProduct, title: "Theirs, out", price: "1.000", stock: 0 }).returning();
    /* A word in the store's Arabic name alone, so nothing else on the row could be what matched. */
    await db.update(vendors).set({ nameAr: "متجر الغلاية" }).where(eq(vendors.id, ids.other));
    const word = "الغلاية";
    expect((await inv.lowStock(adminActor(), { query: word, pageSize: 200 })).rows.map(row => row.variantId)).toContain(theirs.id);
    expect((await inv.lowStock(ownerActor(), { query: word, pageSize: 200 })).rows.map(row => row.variantId)).not.toContain(theirs.id);
  });

  it("lists a variant at zero even when it declares no threshold", async () => {
    const [empty] = await db.insert(productVariants).values({
      productId: ids.acmeProduct, title: "Nothing left", price: "1.000", stock: 0, lowStockAt: null,
    }).returning();
    const listed = (await inv.lowStock(ownerActor())).rows.map(row => row.variantId);
    expect(listed).toContain(empty.id);
  });

  it("reads back who moved stock and why", async () => {
    await inv.adjustStock(staffActor(), ids.acmeVariant, 7, "received", "Two pallets");
    const history = await inv.stockHistory(ownerActor(), { variantId: ids.acmeVariant });
    expect(history[0]).toMatchObject({ delta: 7, reason: "received", note: "Two pallets" });
    expect(history[0].actorEmail).toBe("staff@acme.test");
  });

  it("keeps one vendor's stock history out of another's", async () => {
    const history = await inv.stockHistory(ownerActor());
    const productIds = new Set(history.map(row => row.productId));
    expect(productIds.has(ids.otherProduct)).toBe(false);
  });
});

/* Requirement 3.4.17: one account sells and shops, and the door between the
   two only exists for somebody who actually has both identities. */
/* Requirement 3.1.7: the rows a department expects, written back without
   losing what a seller typed before the schema existed. */
describe("specification rows", () => {
  it("saves the schema's rows and keeps a free-form one", async () => {
    const kept = { namespace: "spec", key: "boxcontents", label: "In the box", value: "Cable" };
    await inv.setProductAttributes(adminActor(), ids.acmeProduct, [
      kept,
      { namespace: "spec", key: "ram", label: "Memory", value: "16" },
    ]);
    const [row] = await db.select({ attributes: products.attributes }).from(products).where(eq(products.id, ids.acmeProduct));
    expect(row.attributes).toContainEqual(kept);
    expect(row.attributes).toContainEqual({ namespace: "spec", key: "ram", label: "Memory", value: "16" });
  });

  /* Checked against the product's own vendor, so another seller's id is a
     refusal rather than a write. */
  it("refuses a seller reaching for another seller's product", async () => {
    await expect(inv.setProductAttributes(ownerActor(), ids.otherProduct, []))
      .rejects.toThrow("FORBIDDEN:product.edit");
  });
});

/* Requirement 3.4.14: the size class the seller picks, which decides the
   vehicle a dispatcher sends. */
describe("how big it is for delivery", () => {
  it("stores the class the seller picked, and clears back to unknown", async () => {
    await inv.setProductSizeClass(adminActor(), ids.acmeProduct, "large");
    let [row] = await db.select({ sizeClass: products.sizeClass }).from(products).where(eq(products.id, ids.acmeProduct));
    expect(row.sizeClass).toBe("large");

    /* Unknown is a real answer rather than a gap to fill with "small":
       guessing small is how a sofa gets dispatched on a motorcycle. */
    await inv.setProductSizeClass(adminActor(), ids.acmeProduct, null);
    [row] = await db.select({ sizeClass: products.sizeClass }).from(products).where(eq(products.id, ids.acmeProduct));
    expect(row.sizeClass).toBeNull();
  });

  /* Checked against the product's own vendor, so another seller's id is a
     refusal rather than a write. */
  it("refuses a seller reaching for another seller's product", async () => {
    await expect(inv.setProductSizeClass(ownerActor(), ids.otherProduct, "large"))
      .rejects.toThrow("FORBIDDEN:product.edit");
  });
});

describe("which store the caller acts for", () => {
  it("names a vendor member's own store", async () => {
    expect(await inv.myStore(ownerActor())).toMatchObject({ id: ids.acme, name: "Acme" });
  });

  /* An administrator acts for NetLet rather than for a store, so there is no
     name to give — and inventing one would put them inside a company. */
  it("is null for an administrator", async () => {
    expect(await inv.myStore(adminActor())).toBeNull();
  });

  it("is null for a shopper, which is what hides the switch", async () => {
    expect(await inv.myStore({ kind: "customer", userId: ids.staff })).toBeNull();
  });
});

describe("the audit trail", () => {
  it("records a commission edit with both sides of the change", async () => {
    await inv.setVendorCommission(adminActor(), ids.acme, "12.50", "1.000");
    const rows = await audit.listAudit({ action: "vendor.setCommission" });
    expect(rows[0]).toMatchObject({
      action: "vendor.setCommission",
      subjectType: "vendor",
      subjectId: ids.acme,
      actorEmail: "admin@netlet.test",
    });
    // The pair is what makes it an audit row rather than a timestamp.
    expect(rows[0].after).toMatchObject({ commissionPercent: "12.50" });
    expect(rows[0].before).toBeTruthy();
  });

  it("records who changed a platform role, and to what", async () => {
    await inv.setUserAdmin(adminActor(), ids.staff, true);
    const rows = await audit.listAudit({ action: "user.setAdmin" });
    expect(rows[0]).toMatchObject({ subjectLabel: "staff@acme.test" });
    expect(rows[0].before).toMatchObject({ role: "user" });
    expect(rows[0].after).toMatchObject({ role: "admin" });
    await inv.setUserAdmin(adminActor(), ids.staff, false);
  });

  /*
   * Requirement 3.3.9 asks for who changed the commission **and who authorised
   * them**. The trail knew both facts separately and nothing joined them.
   */
  it("names who granted the actor their administrator rights", async () => {
    // `staff@` is made an administrator by `admin@`, and then uses it.
    await inv.setUserAdmin(adminActor(), ids.staff, true);
    await inv.setVendorCommission({ kind: "admin", userId: ids.staff }, ids.acme, "9.00", null);

    const [row] = await audit.listAudit({ action: "vendor.setCommission" });
    expect(row.authorisedByEmail).toBe("admin@netlet.test");
    expect(row.authorisedById).toBe(ids.admin);
    await inv.setUserAdmin(adminActor(), ids.staff, false);
  });

  /*
   * Null is ordinary and honest: the first administrator was made one by
   * whoever ran the bootstrap, and there is no row to point at. Inventing
   * "system" there would assert something the trail does not know.
   */
  it("leaves the chain empty for the installation's first administrator", async () => {
    /*
     * A fresh administrator with no grant row, rather than the fixture's own
     * `admin@` — which other tests in this file promote and demote, so it does
     * have a grant and is not the first administrator any more. The premise
     * had to be built rather than assumed, which is the whole point of the
     * case: "nobody granted this" is a fact about one specific account.
     */
    const [founder] = await db.insert(users).values({ email: "founder@netlet.test", role: "admin" }).returning();
    await inv.setVendorCommission({ kind: "admin", userId: founder.id }, ids.acme, "11.00", null);

    const [row] = await audit.listAudit({ action: "vendor.setCommission" });
    expect(row.actorEmail).toBe("founder@netlet.test");
    expect(row.authorisedByEmail).toBeNull();
    expect(row.authorisedById).toBeNull();
  });

  /*
   * `user.setAdmin` records revocations too. Taking the most recent row
   * without reading it would name whoever removed the rights as the person
   * who conferred them.
   */
  it("names the grant and not the revocation before it", async () => {
    await inv.setUserAdmin(adminActor(), ids.staff, true);
    await inv.setUserAdmin(adminActor(), ids.staff, false);
    await inv.setUserAdmin({ kind: "admin", userId: ids.owner }, ids.staff, true);

    await inv.setVendorCommission({ kind: "admin", userId: ids.staff }, ids.acme, "8.00", null);
    const [row] = await audit.listAudit({ action: "vendor.setCommission" });
    expect(row.authorisedByEmail).toBe("owner@acme.test");
    await inv.setUserAdmin(adminActor(), ids.staff, false);
  });

  /* One extra query per row is worth paying on an act no vendor can reach and
     not on a stock adjustment, so the list is short and deliberate. */
  it("does not spend the lookup on ordinary acts", async () => {
    await inv.adjustStock(adminActor(), ids.acmeVariant, 1, "correction");
    const [row] = await audit.listAudit({ action: "product.priceChange" });
    if (row) expect(row.authorisedByEmail).toBeNull();
  });

  /*
   * Requirement 3.3.8. The changes were always logged; the requirement is
   * that an admin can *see* them, which needs the seller's rank on the row
   * and a count of what has not been read.
   */
  describe("seller changes reaching an admin", () => {
    it("separates what a seller changed from what NetLet did", async () => {
      await inv.saveVariant(ownerActor(), {
        id: ids.acmeVariant, productId: ids.acmeProduct, title: "Default", price: "44.000",
      });
      await inv.setProductStatus(adminActor(), ids.acmeProduct, "draft");

      const { rows } = await audit.sellerChanges({});
      expect(rows.every(row => ["owner", "manager", "staff"].includes(row.actorRole ?? ""))).toBe(true);
      expect(rows.some(row => row.action === "product.priceChange")).toBe(true);
      // The admin's own status change is NetLet acting, not a seller.
      expect(rows.some(row => row.actorRole === "admin")).toBe(false);
      await inv.setProductStatus(adminActor(), ids.acmeProduct, "published");
    });

    it("freezes the rank the actor held rather than the one they hold now", async () => {
      await inv.saveVariant(ownerActor(), {
        id: ids.acmeVariant, productId: ids.acmeProduct, title: "Default", price: "45.000",
      });
      const { rows } = await audit.sellerChanges({});
      expect(rows[0].actorRole).toBe("owner");
    });

    it("counts only what this administrator has not read, and clears on request", async () => {
      const before = await audit.sellerChangesForAdmin(adminActor());
      expect(before.unseen).toBeGreaterThan(0);

      await audit.markAuditSeen(adminActor());
      const after = await audit.sellerChangesForAdmin(adminActor());
      expect(after.unseen).toBe(0);
      // Marking read hides nothing: the trail itself is unchanged.
      expect(after.rows.length).toBe(before.rows.length);

      await inv.saveVariant(ownerActor(), {
        id: ids.acmeVariant, productId: ids.acmeProduct, title: "Default", price: "46.000",
      });
      expect((await audit.sellerChangesForAdmin(adminActor())).unseen).toBe(1);
    });

    /* Every seller's activity, so a vendor reading it would be reading their
       competitors'. */
    it("refuses a vendor owner entirely", async () => {
      await expect(audit.sellerChangesForAdmin(ownerActor())).rejects.toThrow("FORBIDDEN:audit.view");
      await expect(audit.markAuditSeen(ownerActor())).rejects.toThrow("FORBIDDEN:audit.view");
    });
  });

  it("records a price change, and only when the price actually moved", async () => {
    const before = (await audit.listAudit({ action: "product.priceChange" })).length;
    await inv.saveVariant(ownerActor(), {
      id: ids.acmeVariant, productId: ids.acmeProduct, title: "Default", price: "31.000",
    });
    // Saving the same price again is not a change worth a row.
    await inv.saveVariant(ownerActor(), {
      id: ids.acmeVariant, productId: ids.acmeProduct, title: "Default", price: "31.000",
    });
    const rows = await audit.listAudit({ action: "product.priceChange" });
    expect(rows.length).toBe(before + 1);
    expect(rows[0].after).toMatchObject({ price: "31.000" });
  });

  /*
   * The trail is evidence, and evidence must never be able to take down the
   * thing it witnesses. A row that cannot be written is logged and dropped.
   */
  it("swallows a failed write rather than failing the caller", async () => {
    await expect(
      audit.recordAudit(
        { id: 999_999, email: "ghost@netlet.test" }, // no such user: the FK rejects it
        { action: "vendor.setStatus", subjectType: "vendor", subjectId: ids.acme },
      ),
    ).resolves.toBeUndefined();
  });
});

/* 3.3.18 suspends on three warnings NetLet issues (`warnings.test.ts`); a
   rejected listing is not one, whatever the reason it was turned down. */
describe("a rejection is not a strike", () => {
  it("leaves a store with three rejected listings open", async () => {
    const [v] = await db.insert(vendors).values({ slug: "strikes", name: "Strikes", status: "approved" }).returning();
    for (let i = 1; i <= 3; i += 1) {
      const [p] = await db.insert(products).values({
        vendorId: v.id, handle: `strike-${i}`, title: `Strike ${i}`, status: "pending_review",
      }).returning();
      await inv.reviewProduct(adminActor(), p.id, false, "not acceptable");
    }
    const [after] = await db.select().from(vendors).where(eq(vendors.id, v.id));
    expect(after.status).toBe("approved");
    expect(await audit.listAudit({ vendorId: v.id, action: "vendor.setStatus" })).toEqual([]);
  });

  it("is read a page at a time, counted, and narrowed by area, store and words", async () => {
    await inv.setVendorCommission(adminActor(), ids.acme, "11.00", null);

    const everything = await audit.listAuditPage({ pageSize: 2 });
    expect(everything.rows).toHaveLength(2);
    expect(everything.total).toBe((await audit.listAudit({ limit: 200 })).length);
    expect(everything.total).toBeGreaterThan(2);
    /* The second page carries on from the first, with nothing twice. */
    const next = await audit.listAuditPage({ pageSize: 2, page: 2 });
    expect(next.rows.map(row => row.id).filter(id => everything.rows.some(row => row.id === id))).toEqual([]);

    /* An area is the acts that make it: a store's commission is the stores',
       an administrator's rights are people's. */
    const stores = await audit.listAuditPage({ area: "stores", pageSize: 200 });
    expect(stores.rows.length).toBe(stores.total);
    expect(stores.rows.some(row => row.action === "vendor.setCommission")).toBe(true);
    expect(stores.rows.every(row => row.action.startsWith("vendor.") || row.action.startsWith("commission."))).toBe(true);
    const people = await audit.listAuditPage({ area: "people", pageSize: 200 });
    expect(people.rows.some(row => row.action === "user.setAdmin")).toBe(true);
    expect(people.rows.some(row => row.action === "vendor.setCommission")).toBe(false);

    /* One store's history, and words in who did it or what it was done to,
       each word somewhere, in any order. */
    const acme = await audit.listAuditPage({ vendorId: ids.acme, pageSize: 200 });
    expect(acme.total).toBeGreaterThan(0);
    expect(acme.rows.every(row => row.vendorId === ids.acme)).toBe(true);
    const found = await audit.listAuditPage({ query: "acme.test staff", pageSize: 200 });
    expect(found.rows.some(row => row.subjectLabel === "staff@acme.test")).toBe(true);
    expect(found.rows.every(row => /staff/.test(`${row.actorEmail} ${row.subjectLabel}`))).toBe(true);
    /* A "%" is a percent sign, never every row. */
    expect((await audit.listAuditPage({ query: "%" })).total).toBe(0);
  });
});

describe("per-product commission", () => {
  it("is refused to every vendor rank, exactly like the vendor rate", async () => {
    for (const who of [ownerActor(), staffActor()]) {
      await expect(inv.setProductCommission(who, ids.acmeProduct, { percent: "1.00" }))
        .rejects.toThrow("FORBIDDEN:vendor.setCommission");
    }
  });

  it("is written by an admin and recorded in the audit trail", async () => {
    await inv.setProductCommission(adminActor(), ids.acmeProduct, { percent: "5.00", fixed: "0.250" });
    const [row] = await db.select().from(products).where(eq(products.id, ids.acmeProduct));
    expect(row.commissionPercent).toBe("5.00");
    expect(row.commissionFixed).toBe("0.250");

    const rows = await audit.listAudit({ action: "vendor.setCommission", subjectType: "product" });
    expect(rows[0].after).toMatchObject({ commissionPercent: "5.00" });
  });

  it("clears back to the vendor's rate when set to nothing", async () => {
    await inv.setProductCommission(adminActor(), ids.acmeProduct, { percent: null, fixed: null });
    const [row] = await db.select().from(products).where(eq(products.id, ids.acmeProduct));
    expect(row.commissionPercent).toBeNull();
  });
});

describe("trust badges and account health", () => {
  it("lets an admin award a badge and refuses a vendor owner", async () => {
    /* Only verified is awarded; anything else asked for is not stored. */
    await inv.setVendorBadges(adminActor(), ids.acme, ["verified", "fastShipping"]);
    const [row] = await db.select().from(vendors).where(eq(vendors.id, ids.acme));
    expect(row.badges).toEqual(["verified"]);

    await expect(inv.setVendorBadges(ownerActor(), ids.acme, ["verified"]))
      .rejects.toThrow("FORBIDDEN:vendor.approve");
  });

  it("reports a vendor their own numbers, not another vendor's", async () => {
    const mine = await inv.vendorHealthFor(ownerActor());
    expect(mine.vendorId).toBe(ids.acme);
    // A vendor asking about someone else still gets their own: scope is not
    // a parameter they control.
    const still = await inv.vendorHealthFor(ownerActor(), ids.other);
    expect(still.vendorId).toBe(ids.acme);
  });

  it("shows the components behind the score, so a vendor can check it", async () => {
    const health = await inv.vendorHealthFor(adminActor(), ids.acme);
    expect(health.components.map(c => c.key).sort()).toEqual(["catalog", "compliance", "rating", "stock"]);
    expect(health.score).toBeGreaterThanOrEqual(0);
    expect(health.score).toBeLessThanOrEqual(100);
  });
});

/*
 * Opening a store is the flow that replaced "insert a row in Supabase, then
 * ask them to register, then attach them". The rollback is the part worth
 * testing hardest: a store that exists but cannot be signed into looks
 * finished, so nobody goes back to fix it.
 */
describe("account health", () => {
  it("is null for an admin who has named no vendor, not an error", async () => {
    // An admin belongs to no company, so they have no shelf and no rejection
    // count to score. This used to throw NOT_FOUND, which made every admin
    // visit to /admin a failed request the page then swallowed.
    await expect(inv.vendorHealthFor(adminActor())).resolves.toBeNull();
  });

  it("is that vendor's numbers when an admin names one", async () => {
    const health = await inv.vendorHealthFor(adminActor(), ids.acme);
    expect(health?.vendorId).toBe(ids.acme);
    expect(health?.score).toBeGreaterThanOrEqual(0);
  });

  it("is their own vendor's for a vendor member, whatever they ask for", async () => {
    const health = await inv.vendorHealthFor(ownerActor(), ids.other);
    expect(health?.vendorId).toBe(ids.acme);
  });
});

describe("opening a store", () => {
  it("creates the vendor, the login and the membership together", async () => {
    const { vendor, ownerUserId } = await inv.createVendorWithOwner(adminActor(), {
      name: "Bright Store",
      slug: "bright-store",
      status: "approved",
      contactEmail: "Shop@Bright.test",
      contactPhone: "55123456",
      governorate: "hawalli",
      licenceNumber: "0012345",
      payoutIban: "kw81 cbku 0000 0000 0000 1234 5601 01",
      owner: { email: "Owner@Bright.test", password: "a-long-enough-password", name: "Bright Owner" },
    });

    expect(vendor.slug).toBe("bright-store");
    // Normalised on the way in: an address that differs only by case is the
    // same address, and an IBAN with spaces is the same account.
    expect(vendor.contactEmail).toBe("shop@bright.test");
    expect(vendor.payoutIban).toBe("KW81CBKU0000000000001234560101");

    expect(ownerUserId).not.toBeNull();
    const [member] = await db
      .select()
      .from(vendorMembers)
      .where(eq(vendorMembers.userId, ownerUserId!));
    expect(member.vendorId).toBe(vendor.id);
    expect(member.role).toBe("owner");

    const [account] = await db.select().from(users).where(eq(users.id, ownerUserId!));
    expect(account.email).toBe("owner@bright.test");

    /* Found by its words in any order, as the products list is. */
    expect((await inv.listVendors(adminActor(), { query: "store bright" })).rows.map(row => row.slug)).toEqual(["bright-store"]);
    expect((await inv.listPeople(adminActor(), { query: "owner bright" })).rows.map(row => row.email)).toEqual(["owner@bright.test"]);
  });

  it("refuses a taken address before writing anything at all", async () => {
    const before = await db.select().from(vendors);

    await expect(inv.createVendorWithOwner(adminActor(), {
      name: "Doomed Store",
      slug: "doomed-store",
      owner: { email: "owner@acme.test", password: "a-long-enough-password" },
    })).rejects.toThrow("EMAIL_TAKEN");

    const after = await db.select().from(vendors);
    expect(after).toHaveLength(before.length);
    expect(after.some(row => row.slug === "doomed-store")).toBe(false);
  });

  it("rolls the store back when the account cannot be made", async () => {
    // The address passes the pre-check — nothing in `users` has it — and then
    // fails at creation, which is the window the rollback exists for.
    const before = await db.select().from(vendors);

    await expect(inv.createVendorWithOwner(adminActor(), {
      name: "Raced Store",
      slug: "raced-store",
      owner: { email: "race@netlet.test", password: "a-long-enough-password" },
    })).rejects.toThrow("EMAIL_TAKEN");

    const after = await db.select().from(vendors);
    expect(after).toHaveLength(before.length);
    expect(after.some(row => row.slug === "raced-store")).toBe(false);
  });

  it("refuses a slug that is already a store", async () => {
    await expect(inv.createVendorWithOwner(adminActor(), {
      name: "Another Acme",
      slug: "acme",
    })).rejects.toThrow("SLUG_TAKEN");
  });

  it("opens a store with no owner, for one attached later", async () => {
    const { vendor, ownerUserId } = await inv.createVendorWithOwner(adminActor(), {
      name: "Unstaffed Store",
      slug: "unstaffed-store",
    });
    expect(ownerUserId).toBeNull();
    expect(vendor.status).toBe("pending");
  });

  it("refuses a vendor owner, who may not create companies", async () => {
    await expect(inv.createVendorWithOwner(ownerActor(), {
      name: "Self Dealt",
      slug: "self-dealt",
    })).rejects.toThrow(/FORBIDDEN/);
  });

  it("records who opened the store", async () => {
    const rows = await audit.listAudit(adminActor(), { limit: 50 });
    const entry = rows.find(row => row.action === "vendor.create" && row.subjectLabel === "Bright Store");
    expect(entry).toBeTruthy();
    expect(entry!.actorId).toBe(ids.admin);
  });
});

describe("giving an existing store a new login", () => {
  it("creates the account and attaches it at the rank asked for", async () => {
    const { userId } = await inv.addMemberWithNewAccount(adminActor(), ids.acme, {
      email: "Warehouse@Acme.test",
      password: "a-long-enough-password",
      name: "Acme Warehouse",
      role: "staff",
    });

    const [account] = await db.select().from(users).where(eq(users.id, userId));
    expect(account.email).toBe("warehouse@acme.test");
    // An ordinary NetLet account: being in a vendor is the membership row, not
    // a platform role. Otherwise every warehouse hand is an administrator.
    expect(account.role).toBe("user");

    const [member] = await db
      .select()
      .from(vendorMembers)
      .where(and(eq(vendorMembers.vendorId, ids.acme), eq(vendorMembers.userId, userId)));
    expect(member.role).toBe("staff");
  });

  it("refuses an address that already has an account", async () => {
    await expect(inv.addMemberWithNewAccount(adminActor(), ids.acme, {
      email: "owner@acme.test",
      password: "a-long-enough-password",
      role: "manager",
    })).rejects.toThrow("EMAIL_TAKEN");
  });

  it("refuses a vendor owner, who may rank their team but not mint logins", async () => {
    // The line the requirements draw: vendor.manageMembers is running your own
    // team, platform.manageUsers is creating a NetLet account. An owner has
    // the first and never the second, or they could staff themselves up from
    // nothing.
    await expect(inv.addMemberWithNewAccount(ownerActor(), ids.acme, {
      email: "smuggled@acme.test",
      password: "a-long-enough-password",
      role: "owner",
    })).rejects.toThrow(/FORBIDDEN/);
  });

  it("refuses a store that does not exist", async () => {
    await expect(inv.addMemberWithNewAccount(adminActor(), 99999, {
      email: "nowhere@acme.test",
      password: "a-long-enough-password",
      role: "staff",
    })).rejects.toThrow("NOT_FOUND");
  });
});

/*
 * The money bug. `createProduct` starts a product with a Default variant at
 * 0.000 so that it has something to price; publishing before anyone types a
 * price put a KWD 0 item on the shelf that a shopper could buy for nothing.
 */
describe("publishing an unpriced product", () => {
  it("is refused, and the product stays where it was", async () => {
    const created = await inv.createProduct(adminActor(), { vendorId: ids.acme, title: "Unpriced Thing" });

    await expect(
      inv.setProductStatus(adminActor(), created.id, "published"),
    ).rejects.toThrow("UNPRICED");

    const [row] = await db.select().from(products).where(eq(products.id, created.id));
    expect(row.status).toBe("draft");
  });

  it("is allowed once a price is on every variant", async () => {
    const created = await inv.createProduct(adminActor(), { vendorId: ids.acme, title: "Priced Thing" });
    const [variant] = await db.select().from(productVariants).where(eq(productVariants.productId, created.id));
    await inv.saveVariant(adminActor(), { id: variant.id, productId: created.id, title: "Default", price: "12.750" });

    expect(await inv.setProductStatus(adminActor(), created.id, "published")).toBe("published");
  });

  it("blocks on one unpriced variant even when its siblings cost something", async () => {
    // The reason this is "any" and not "all": the zero one is buyable at zero
    // the moment the product goes live, whatever the others cost.
    const created = await inv.createProduct(adminActor(), { vendorId: ids.acme, title: "Half Priced" });
    const [variant] = await db.select().from(productVariants).where(eq(productVariants.productId, created.id));
    await inv.saveVariant(adminActor(), { id: variant.id, productId: created.id, title: "Default", price: "9.000" });
    await inv.saveVariant(adminActor(), { productId: created.id, title: "Spare", price: "0.000" });

    await expect(
      inv.setProductStatus(adminActor(), created.id, "published"),
    ).rejects.toThrow("UNPRICED");
  });

  it("is refused through the review queue too, which is the other door", async () => {
    const created = await inv.createProduct(adminActor(), { vendorId: ids.acme, title: "Awaiting Review" });
    await db.update(products).set({ status: "pending_review" }).where(eq(products.id, created.id));

    await expect(
      inv.reviewProduct(adminActor(), created.id, true),
    ).rejects.toThrow("UNPRICED");

    // Rejecting is still fine: that takes it off the path to the shelf.
    await inv.reviewProduct(adminActor(), created.id, false, "No price");
    const [after] = await db.select().from(products).where(eq(products.id, created.id));
    expect(after.status).toBe("rejected");
  });
});

describe("sending a member a password reset", () => {
  it("says it sent nothing when there is no mail to send with", async () => {
    // Supabase Auth is unconfigured here, which is exactly the case an
    // administrator must not be told "sent" for: they would wait for an email
    // that was never going to arrive.
    const result = await inv.sendMemberPasswordReset(adminActor(), ids.owner, "en");
    expect(result.sent).toBe(false);
    expect(result.email).toBe("owner@acme.test");
  });

  it("records who asked for it", async () => {
    await inv.sendMemberPasswordReset(adminActor(), ids.staff, "en");
    const rows = await audit.listAudit(adminActor(), { limit: 50 });
    const entry = rows.find(row => row.action === "user.sendPasswordReset" && row.subjectId === ids.staff);
    expect(entry).toBeTruthy();
    expect(entry!.actorId).toBe(ids.admin);
  });

  it("refuses a vendor owner, who could otherwise reset a colleague's login", async () => {
    await expect(
      inv.sendMemberPasswordReset(ownerActor(), ids.staff, "en"),
    ).rejects.toThrow(/FORBIDDEN/);
  });

  it("refuses an account that does not exist", async () => {
    await expect(
      inv.sendMemberPasswordReset(adminActor(), 999999, "en"),
    ).rejects.toThrow("NOT_FOUND");
  });
});

describe("two products with the same title at the same moment", () => {
  /*
   * `uniqueHandle` reads what is free and the insert follows, so creates racing
   * on one title all read the same handle as free and all but one hit the
   * unique index — a 500 for something nobody did wrong. A fuzz found it by
   * creating products in parallel; two sellers listing "iPhone 15 case" in the
   * same second is the version a shop meets.
   */
  it("gives each its own handle instead of refusing all but one", async () => {
    const results = await Promise.allSettled(
      Array.from({ length: 6 }, () => inv.createProduct(adminActor(), { vendorId: ids.acme, title: "Racing Title" })),
    );
    const refused = results.filter(r => r.status === "rejected").map(r => String((r as PromiseRejectedResult).reason));
    expect(refused).toEqual([]);

    const handles = results.map(r => (r as PromiseFulfilledResult<{ handle: string }>).value.handle);
    expect(new Set(handles).size).toBe(6);
    expect(handles.every(handle => handle.startsWith("racing-title"))).toBe(true);
  });

  it("lets a spreadsheet import and a single create race for one handle", async () => {
    const [bulk, single] = await Promise.allSettled([
      inv.bulkCreateProducts(adminActor(), {
        vendorId: ids.acme,
        rows: [{ title: "Raced Import", sku: null, price: "1.000", compareAtPrice: null, stock: 1, category: null, description: "", imageUrl: null }],
      }),
      inv.createProduct(adminActor(), { vendorId: ids.acme, title: "Raced Import" }),
    ]);
    expect([bulk.status, single.status]).toEqual(["fulfilled", "fulfilled"]);
  });
});

describe("editing a store's details", () => {
  it("saves what changed and leaves the rest alone", async () => {
    const { vendor } = await inv.createVendorWithOwner(adminActor(), {
      name: "Edit Me",
      slug: "edit-me",
      contactPhone: "55000000",
    });

    const updated = await inv.updateVendorProfile(adminActor(), vendor.id, {
      addressLine: "Block 4, Street 12",
    });
    expect(updated.addressLine).toBe("Block 4, Street 12");
    expect(updated.contactPhone).toBe("55000000");
  });

  it("refuses a vendor owner editing their own company's record", async () => {
    // Deliberate: the licence number and the payout account are NetLet's
    // record of who it is paying, not a field the payee edits.
    await expect(
      inv.updateVendorProfile(ownerActor(), ids.acme, { payoutIban: "KW81CBKU0000000000001234560101" }),
    ).rejects.toThrow(/FORBIDDEN/);
  });

  /*
   * Every detail the router accepts has to reach its column, through both
   * writers. Seven did not — the delivery fee and its threshold, the shipping
   * band, the carrier, the platform licence, cash on delivery and its ceiling —
   * and creating a store dropped the discount permit as well. Each was in the
   * schema, on the form and in the table; the save said yes and wrote nothing,
   * so every seller delivered free. The test beside this one only ever set
   * `addressLine`, which was wired, so it could not have noticed.
   *
   * So this one is driven by the router's own schema rather than by a list
   * written here: a detail added to `storeDetails` and not to
   * `storeDetailColumns` has no sample, and fails by name. The samples are
   * parsed through that same schema first, so what reaches the data layer is
   * exactly what the API would have sent.
   */
  const SAMPLES: Record<string, { input: unknown; stored: unknown }> = {
    nameAr: { input: "  متجر  ", stored: "متجر" },
    contactEmail: { input: "Shop@Example.COM", stored: "shop@example.com" },
    contactPhone: { input: "55001122", stored: "55001122" },
    description: { input: " A store. ", stored: "A store." },
    descriptionAr: { input: "متجر", stored: "متجر" },
    logoUrl: { input: "https://example.com/logo.png", stored: "https://example.com/logo.png" },
    governorate: { input: "hawalli", stored: "hawalli" },
    addressLine: { input: "Block 4", stored: "Block 4" },
    licenceNumber: { input: "CR-1234", stored: "CR-1234" },
    payoutIban: { input: "kw81 cbku 0000 0000 0000 1234 5601 01", stored: "KW81CBKU0000000000001234560101" },
    discountLicenceNumber: { input: "MOC-2026-1", stored: "MOC-2026-1" },
    discountLicenceExpiresAt: { input: "2026-12-31T00:00:00.000Z", stored: "2026-12-31T00:00:00.000Z" },
    deliveryFlat: { input: "2.000", stored: "2.000" },
    deliveryFreeOver: { input: "50.000", stored: "50.000" },
    deliverySpeed: { input: "next_day", stored: "next_day" },
    deliveryProvider: { input: " Aramex ", stored: "Aramex" },
    underPlatformLicence: { input: true, stored: true },
    acceptsCod: { input: false, stored: false },
    codCeiling: { input: "100.000", stored: "100.000" },
    subscriptionPercent: { input: "7.5", stored: "7.50" },
    fastDeliveryFee: { input: "3.500", stored: "3.500" },
    fastDeliverySpeed: { input: "same_day", stored: "same_day" },
    deliveryMode: { input: "own", stored: "own" },
    /* A company named here must exist; the case with one is its own test below. */
    deliveryCourierId: { input: null, stored: null },
  };

  async function everyDetail() {
    const { z } = await import("zod");
    const { storeDetails } = await import("../routes/inventory");
    const keys = Object.keys(storeDetails);
    const missing = keys.filter(key => !(key in SAMPLES));
    expect(missing, "accepted by the router with no sample here — wire it into storeDetailColumns, then add it").toEqual([]);
    const patch = z.object(storeDetails).parse(Object.fromEntries(keys.map(key => [key, SAMPLES[key].input])));
    return { keys, patch };
  }
  const columnValue = (value: unknown) => (value instanceof Date ? value.toISOString() : value);

  it("writes every detail the router accepts when a store is edited", async () => {
    const { keys, patch } = await everyDetail();
    const { vendor } = await inv.createVendorWithOwner(adminActor(), { name: "Every Field", slug: "every-field-edit" });

    const updated = await inv.updateVendorProfile(adminActor(), vendor.id, patch) as Record<string, unknown>;
    const [stored] = await db.select().from(vendors).where(eq(vendors.id, vendor.id));
    for (const key of keys) {
      expect([key, columnValue((stored as Record<string, unknown>)[key])]).toEqual([key, SAMPLES[key].stored]);
      expect([key, columnValue(updated[key])]).toEqual([key, SAMPLES[key].stored]);
    }
  });

  it("writes every detail the router accepts when a store is opened", async () => {
    const { keys, patch } = await everyDetail();
    const { vendor } = await inv.createVendorWithOwner(adminActor(), { name: "Every Field", slug: "every-field-open", ...patch });

    const [stored] = await db.select().from(vendors).where(eq(vendors.id, vendor.id));
    for (const key of keys) {
      expect([key, columnValue((stored as Record<string, unknown>)[key])]).toEqual([key, SAMPLES[key].stored]);
    }
  });

  /* A store's own carrier (3.3.13) is a company NetLet works with, or refused by name. */
  it("names its own delivery company only when that company exists and is active", async () => {
    const { couriers: couriersTable } = await import("../../database/schema.js");
    const { vendor } = await inv.createVendorWithOwner(adminActor(), { name: "Own Carrier", slug: "own-carrier" });
    const [active] = await db.insert(couriersTable).values({ name: "Fast Wheels" }).returning();
    const [stopped] = await db.insert(couriersTable).values({ name: "Gone Co", status: "suspended" }).returning();
    await expect(inv.updateVendorProfile(adminActor(), vendor.id, { deliveryCourierId: 999999 })).rejects.toThrow("dispatch.unknownCourier");
    await expect(inv.updateVendorProfile(adminActor(), vendor.id, { deliveryCourierId: stopped.id })).rejects.toThrow("dispatch.courierSuspended");
    const updated = await inv.updateVendorProfile(adminActor(), vendor.id, { deliveryMode: "own", deliveryCourierId: active.id }) as Record<string, unknown>;
    expect(updated).toMatchObject({ deliveryMode: "own", deliveryCourierId: active.id });
  });

  /* A blank clears a money field rather than reaching a numeric column as "",
     which Postgres refuses — the 500 a cleared delivery fee would otherwise be. */
  it("clears a delivery fee with a blank, and leaves alone what was not mentioned", async () => {
    const { z } = await import("zod");
    const { storeDetails } = await import("../routes/inventory");
    const { vendor } = await inv.createVendorWithOwner(adminActor(), {
      name: "Clearable", slug: "clearable", deliveryFlat: "3.000", deliveryProvider: "Aramex",
    });

    const blank = z.object(storeDetails).parse({ deliveryFlat: "" });
    const updated = await inv.updateVendorProfile(adminActor(), vendor.id, blank);
    expect(updated.deliveryFlat).toBeNull();
    expect(updated.deliveryProvider).toBe("Aramex");
  });

  /* Cash stays on for a store opened without a word about it: the column's own
     default, which an explicit `null` written by the old insert would have
     overridden had the field ever been wired that way. */
  it("leaves cash on delivery on for a store opened without saying", async () => {
    const { vendor } = await inv.createVendorWithOwner(adminActor(), { name: "Defaults", slug: "defaults" });
    const [stored] = await db.select().from(vendors).where(eq(vendors.id, vendor.id));
    expect(stored.acceptsCod).toBe(true);
  });
});

/**
 * Paging, over more rows than a page holds.
 *
 * The fixtures above are deliberately small, so these build their own vendor
 * with enough products to actually spill — a list that fits on one page proves
 * nothing about the one that does not, which is the whole failure being fixed.
 */
describe("paging a list longer than a page", () => {
  let pagedVendor = 0;

  beforeAll(async () => {
    const [vendor] = await db.insert(vendors).values({ slug: "paged", name: "Paged", status: "approved" }).returning();
    pagedVendor = vendor.id;
    await db.insert(products).values(
      Array.from({ length: 25 }, (_, index) => ({
        vendorId: vendor.id,
        // Zero-padded so lexical order matches numeric order when reading a failure.
        handle: `paged-${String(index).padStart(2, "0")}`,
        title: `Paged ${String(index).padStart(2, "0")}`,
      })),
    );
  }, 60_000);

  const pagedActor = (): Actor => ({ kind: "admin", userId: ids.admin });

  it("reports the true total on every page, not the size of the page", async () => {
    const first = await inv.listProductsFor(pagedActor(), pagedVendor, { page: 1, pageSize: 10 });
    const last = await inv.listProductsFor(pagedActor(), pagedVendor, { page: 3, pageSize: 10 });
    expect(first.total).toBe(25);
    expect(last.total).toBe(25);
    expect(first.rows).toHaveLength(10);
    expect(last.rows).toHaveLength(5);
  });

  it("hands back different rows on different pages, with none repeated or lost", async () => {
    const seen: string[] = [];
    for (const page of [1, 2, 3]) {
      const result = await inv.listProductsFor(pagedActor(), pagedVendor, { page, pageSize: 10 });
      seen.push(...result.rows.map(row => row.handle));
    }
    expect(new Set(seen).size).toBe(25);
  });

  /*
   * A bookmark of page 9 outlives the rows that made nine pages. Landing on
   * the last page is what somebody meant; an empty table is not.
   */
  /* The list was "recently changed" and nothing else: a store with thousands
     of products could not find its cheapest or its lowest stock. Sorted on the
     server, over every page. */
  it("sorts the whole list by name, price and stock, not only the page", async () => {
    const shelf = await db.select({ id: products.id, handle: products.handle }).from(products).where(eq(products.vendorId, pagedVendor));
    const byHandle = new Map(shelf.map(row => [row.handle, row.id]));
    /* Paged 07 is the cheapest and the shortest of stock; Paged 19 the dearest; Paged 03 has no option. */
    await db.insert(productVariants).values(shelf.filter(row => row.handle !== "paged-03").map(row => {
      const n = Number(row.handle.slice(-2));
      return {
        productId: row.id, title: "Default", sku: `PG-${n}`,
        price: n === 7 ? "0.500" : n === 19 ? "99.000" : `${10 + n}.000`,
        stock: n === 7 ? 0 : 5 + n,
      };
    }));
    const first = async (sort: ProductSort) =>
      (await inv.listProductsFor(pagedActor(), pagedVendor, { sort, pageSize: 10 })).rows[0]?.handle;
    expect(await first("priceLow")).toBe("paged-07");
    expect(await first("priceHigh")).toBe("paged-19");
    expect(await first("stockLow")).toBe("paged-03");
    expect(await first("name")).toBe("paged-00");
    const lastByPrice = await inv.listProductsFor(pagedActor(), pagedVendor, { sort: "priceLow", page: 3, pageSize: 10 });
    expect(lastByPrice.rows.at(-1)?.handle, "a product with no price goes last").toBe("paged-03");
    const seen: string[] = [];
    for (const page of [1, 2, 3]) seen.push(...(await inv.listProductsFor(pagedActor(), pagedVendor, { sort: "stockLow", page, pageSize: 10 })).rows.map(row => row.handle));
    expect(new Set(seen).size).toBe(25);
    expect(byHandle.size).toBe(25);
  });

  it("brings a page past the end back to the last real one", async () => {
    const result = await inv.listProductsFor(pagedActor(), pagedVendor, { page: 99, pageSize: 10 });
    expect(result.page).toBe(3);
    expect(result.rows).toHaveLength(5);
  });

  /*
   * The reason search moved to the server: filtering the rows already fetched
   * would search one page and report "no matches" for a product on another.
   */
  it("searches the whole list, not the page it is showing", async () => {
    const result = await inv.listProductsFor(pagedActor(), pagedVendor, { query: "Paged 23", pageSize: 10 });
    expect(result.total).toBe(1);
    expect(result.rows.map(row => row.handle)).toEqual(["paged-23"]);
  });

  /*
   * The search fragment carried an unbracketed `or`, so `and(scope, match)`
   * read "this store's title match, or anybody's handle match": a seller
   * searching their own catalogue was shown every other store's products,
   * drafts included. Acme searching "paged" must find nothing of Paged's.
   */
  it("searches only the caller's own store", async () => {
    const result = await inv.listProductsFor(ownerActor(), ids.acme, { query: "paged" });
    expect(result.rows.filter(row => row.vendorId === pagedVendor)).toEqual([]);
    expect(result.total).toBe(0);
  });

  /*
   * `%` and `_` are wildcards inside `LIKE`, so a search for "_" listed the
   * whole shelf and "2%" found every title with a 2 in it; and a SKU typed on
   * an Arabic keyboard found nothing. The term is itself now (`likeContains`).
   */
  it("reads % and _ as themselves, and Arabic digits as digits", async () => {
    expect((await inv.listProductsFor(pagedActor(), pagedVendor, { query: "_" })).total).toBe(0);
    expect((await inv.listProductsFor(pagedActor(), pagedVendor, { query: "%" })).total).toBe(0);
    expect((await inv.listProductsFor(pagedActor(), pagedVendor, { query: "Paged ٢٣" })).rows.map(row => row.handle)).toEqual(["paged-23"]);
    expect((await inv.listPeople(adminActor(), { query: "_" })).total).toBe(0);
  });

  /*
   * The search matched what was typed as one phrase, so "brass lamp" found
   * nothing for "Brass table lamp" and "23 paged" nothing for "Paged 23".
   * Every word now has to be found, in any order and any of the fields.
   */
  it("finds a product by its words in any order", async () => {
    expect((await inv.listProductsFor(pagedActor(), pagedVendor, { query: "23 paged" })).rows.map(row => row.handle)).toEqual(["paged-23"]);
    expect((await inv.listProductsFor(pagedActor(), pagedVendor, { query: "  Paged   ٢٣ " })).rows.map(row => row.handle)).toEqual(["paged-23"]);
    expect((await inv.listProductsFor(pagedActor(), pagedVendor, { query: "paged nothing" })).total).toBe(0);
  });

  it("counts what matches the filter, not the whole table", async () => {
    const all = await inv.listProductsFor(pagedActor(), pagedVendor, { pageSize: 10 });
    const drafts = await inv.listProductsFor(pagedActor(), pagedVendor, { status: "published", pageSize: 10 });
    expect(all.total).toBe(25);
    expect(drafts.total).toBe(0);
  });
});

/**
 * Rows that tie on the sort key.
 *
 * A bulk import gives every row the same `updatedAt`, and Postgres is free to
 * order ties differently between two queries — so offset paging over an
 * unstable sort repeats some rows on the next page and skips others entirely.
 * This is the case that found it: the pager looked fine until the fixtures had
 * matching timestamps.
 */
describe("paging rows that tie on the sort key", () => {
  let tiedVendor = 0;

  beforeAll(async () => {
    const [vendor] = await db.insert(vendors).values({ slug: "tied", name: "Tied", status: "approved" }).returning();
    tiedVendor = vendor.id;
    const sameMoment = new Date("2026-01-01T00:00:00.000Z");
    await db.insert(products).values(
      Array.from({ length: 30 }, (_, index) => ({
        vendorId: vendor.id,
        handle: `tied-${String(index).padStart(2, "0")}`,
        title: `Tied ${String(index).padStart(2, "0")}`,
        createdAt: sameMoment,
        updatedAt: sameMoment,
      })),
    );
  }, 60_000);

  it("visits every row exactly once across the pages", async () => {
    const actor: Actor = { kind: "admin", userId: ids.admin };
    const seen: string[] = [];
    for (const page of [1, 2, 3]) {
      const result = await inv.listProductsFor(actor, tiedVendor, { page, pageSize: 10 });
      seen.push(...result.rows.map(row => row.handle));
    }
    expect(seen).toHaveLength(30);
    expect(new Set(seen).size).toBe(30);
  });

  it("gives the same page the same rows when asked twice", async () => {
    const actor: Actor = { kind: "admin", userId: ids.admin };
    const once = await inv.listProductsFor(actor, tiedVendor, { page: 2, pageSize: 10 });
    const twice = await inv.listProductsFor(actor, tiedVendor, { page: 2, pageSize: 10 });
    expect(once.rows.map(row => row.handle)).toEqual(twice.rows.map(row => row.handle));
  });
});

/**
 * A SKU is the seller's own code, and the namespace it lives in is theirs.
 *
 * It was one namespace for the whole marketplace, so the first shop to type
 * "BATT-1" owned the string and every shop after it was refused — with the
 * index's own sentence, because nothing translated the violation into a
 * refusal. Both halves are tested: the grain, and the answer.
 */
describe("a variant's SKU", () => {
  it("lets two different stores use the same code", async () => {
    const acme = await inv.saveVariant(adminActor(), {
      productId: ids.acmeProduct, title: "Batteries", sku: "BATT-1", price: "1.500",
    });
    const other = await inv.saveVariant(adminActor(), {
      productId: ids.otherProduct, title: "Batteries", sku: "BATT-1", price: "1.750",
    });
    expect(acme).toBeGreaterThan(0);
    expect(other).toBeGreaterThan(0);
    expect(other).not.toBe(acme);
  });

  it("refuses a code already on another of the same store's products", async () => {
    const [second] = await db
      .insert(products)
      .values({ vendorId: ids.acme, handle: "acme-torch", title: "Acme Torch" })
      .returning();

    await inv.saveVariant(adminActor(), {
      productId: ids.acmeProduct, title: "Cell", sku: "CELL-9", price: "2.000",
    });

    await expect(
      inv.saveVariant(adminActor(), { productId: second.id, title: "Cell", sku: "CELL-9", price: "2.000" }),
    ).rejects.toThrow("SKU_TAKEN");
  });

  it("lets a variant keep the code it already has", async () => {
    const id = await inv.saveVariant(adminActor(), {
      productId: ids.acmeProduct, title: "Fuse", sku: "FUSE-2", price: "0.750",
    });
    // The same code on the same row is not a clash with itself — which is the
    // case an `exceptVariantId` the guard forgot would have broken on every
    // ordinary edit.
    await expect(
      inv.saveVariant(adminActor(), { id, productId: ids.acmeProduct, title: "Fuse", sku: "FUSE-2", price: "0.800" }),
    ).resolves.toBe(id);
  });

  it("lets any number of variants carry no code at all", async () => {
    const first = await inv.saveVariant(adminActor(), { productId: ids.acmeProduct, title: "Plain A", price: "1.000" });
    const second = await inv.saveVariant(adminActor(), { productId: ids.acmeProduct, title: "Plain B", sku: "", price: "1.000" });
    expect(first).not.toBe(second);
  });
});

/*
 * Stock moves by a delta with a reason, a sale or a receipt — never by saving
 * a variant. `saveVariant` wrote `input.stock ?? 0`, and the editor sends no
 * stock when it saves a price, so every variant edit emptied the shelf.
 */
describe("a variant's stock", () => {
  it("survives editing the variant's price and title", async () => {
    const id = await inv.saveVariant(ownerActor(), { productId: ids.acmeProduct, title: "Kept", price: "4.000", stock: 12 });
    await inv.saveVariant(ownerActor(), { id, productId: ids.acmeProduct, title: "Kept, renamed", price: "4.500" });
    const [row] = await db.select({ stock: productVariants.stock, title: productVariants.title }).from(productVariants).where(eq(productVariants.id, id));
    expect(row).toEqual({ stock: 12, title: "Kept, renamed" });
  });

  it("moves by an adjustment and records what actually happened, clamped at zero", async () => {
    const id = await inv.saveVariant(ownerActor(), { productId: ids.acmeProduct, title: "Counted", price: "4.000", stock: 3 });
    expect(await inv.adjustStock(ownerActor(), id, -5, "damaged")).toBe(0);
    const [movement] = await db.select().from(stockMovements).where(eq(stockMovements.variantId, id));
    expect(movement).toMatchObject({ delta: -3, resulting: 0, reason: "damaged" });
  });
});

describe("a variant's options", () => {
  it("survive a save that does not mention them, and are cleaned when it does", async () => {
    const id = await inv.saveVariant(ownerActor(), {
      productId: ids.acmeProduct, title: "Black, 256 GB", price: "4.000", options: { " Colour ": " Black ", Storage: "256 GB" },
    });
    const read = async () => (await db.select({ options: productVariants.options }).from(productVariants).where(eq(productVariants.id, id)))[0].options;
    expect(await read()).toEqual({ Colour: "Black", Storage: "256 GB" });

    /* The editor saved a price without options for a long time, and every such save emptied them. */
    await inv.saveVariant(ownerActor(), { id, productId: ids.acmeProduct, title: "Black, 256 GB", price: "4.500" });
    expect(await read()).toEqual({ Colour: "Black", Storage: "256 GB" });

    await inv.saveVariant(ownerActor(), { id, productId: ids.acmeProduct, title: "Black", price: "4.500", options: { Colour: "Black" } });
    expect(await read()).toEqual({ Colour: "Black" });
  });

  it("refuses half an option and one name twice", async () => {
    await expect(inv.saveVariant(ownerActor(), {
      productId: ids.acmeProduct, title: "Half", price: "4.000", options: { Colour: " " },
    })).rejects.toThrow("admin.optionHalf");
    await expect(inv.saveVariant(ownerActor(), {
      productId: ids.acmeProduct, title: "Twice", price: "4.000", options: { Colour: "Black", colour: "Red" },
    })).rejects.toThrow("admin.optionDuplicate");
  });
});

describe("repricing a product in bulk", () => {
  it("moves every variant's price and writes nothing else", async () => {
    const id = await inv.saveVariant(ownerActor(), {
      productId: ids.acmeProduct, title: "By weight", price: "2.000", unit: "g", stepAmount: 250, preorderStock: 7,
    });
    await inv.repriceProduct(ownerActor(), ids.acmeProduct, 10);
    const [row] = await db.select().from(productVariants).where(eq(productVariants.id, id));
    expect(row).toMatchObject({ price: "2.200", unit: "g", preorderStock: 7 });
    expect(Number(row.stepAmount)).toBe(250);
  });

  it("refuses a cut that would put a variant at or below its member price", async () => {
    const created = await inv.createProduct(adminActor(), { vendorId: ids.acme, title: "Member Thing" });
    const [variant] = await db.select().from(productVariants).where(eq(productVariants.productId, created.id));
    await inv.saveVariant(adminActor(), { id: variant.id, productId: created.id, title: "Default", price: "10.000", memberPrice: "9.000" });
    await expect(inv.repriceProduct(adminActor(), created.id, -20)).rejects.toThrow("membership.");
    const [kept] = await db.select().from(productVariants).where(eq(productVariants.id, variant.id));
    expect(kept.price).toBe("10.000");
  });
});
