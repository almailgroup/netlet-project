/**
 * The portal's search, against a real Postgres: that each person finds what
 * their own desks would show them and nothing else, that every result names
 * the page it opens, and that a word in Arabic, a phone number or an order's
 * number finds its thing.
 */
import { PGlite } from "@electric-sql/pglite";
import { drizzle } from "drizzle-orm/pglite";
import { readFileSync, readdirSync } from "node:fs";
import path from "node:path";
import { beforeAll, describe, expect, it, vi } from "vitest";
import {
  discountCodes, orderItems, orders, products, productVariants, returnRequests, users, vendorMembers, vendors,
} from "../../database/schema.js";
import type { Actor } from "../../../Shared/inventory/permissions.js";

let db: ReturnType<typeof drizzle>;
let search: typeof import("./portalSearch.js");

const ids = { admin: 0, acmeOwner: 0, other: 0, acme: 0, lamp: 0, rival: 0, order: 0, rivalOrder: 0, nour: 0, ret: 0, code: 0 };

beforeAll(async () => {
  const client = new PGlite();
  db = drizzle(client);
  const dir = path.resolve(import.meta.dirname, "../../database");
  for (const file of readdirSync(dir).filter(n => n.endsWith(".sql")).sort()) {
    for (const statement of readFileSync(path.join(dir, file), "utf-8").split("--> statement-breakpoint")) {
      if (statement.trim()) await client.exec(statement);
    }
  }
  vi.doMock("./db", async importOriginal => ({
    ...(await importOriginal<typeof import("./db.js")>()),
    getDb: async () => db,
  }));
  search = await import("./portalSearch.js");

  const [admin] = await db.insert(users).values({ email: "admin@netlet.test", role: "admin", name: "Admin" }).returning();
  const [acmeOwner] = await db.insert(users).values({ email: "owner@acme.test", name: "Salem Owner" }).returning();
  /* An account made with a phone alone (0077): no address, found by its number. */
  const [nour] = await db.insert(users).values({ email: null, phone: "+96550808606", name: "Nour Haddad" }).returning();

  const [acme] = await db.insert(vendors).values({ slug: "acme", name: "Acme Lighting", nameAr: "أكمي للإضاءة", status: "approved", contactEmail: "hello@acme.test" }).returning();
  const [other] = await db.insert(vendors).values({ slug: "glow", name: "Glow House", status: "approved" }).returning();
  await db.insert(vendorMembers).values({ vendorId: acme.id, userId: acmeOwner.id, role: "owner" });

  const [lamp] = await db.insert(products).values({ vendorId: acme.id, handle: "brass-lamp", title: "Brass table lamp", titleAr: "مصباح نحاسي", status: "published" }).returning();
  await db.insert(productVariants).values([
    { productId: lamp.id, title: "Small", sku: "LAMP-S", price: "18.500", stock: 4 },
    { productId: lamp.id, title: "Large", sku: "LAMP-L", price: "24.000", stock: 2 },
  ]);
  /* Another store's lamp: a store's search must never find it. */
  const [rival] = await db.insert(products).values({ vendorId: other.id, handle: "glow-lamp", title: "Glass lamp", status: "draft" }).returning();
  await db.insert(productVariants).values({ productId: rival.id, title: "Default", sku: "GLOW-1", price: "9.000", stock: 1 });

  const [order] = await db.insert(orders).values({
    reference: "NL-20261201-QRTVW", email: "nour@example.test", status: "pending_payment", userId: nour.id, contactName: "Nour Haddad",
    itemsTotal: "18.500", deliveryTotal: "0.000", grandTotal: "18.500", commissionTotal: "0.000",
  }).returning();
  const [line] = await db.insert(orderItems).values({
    orderId: order.id, vendorId: acme.id, productId: lamp.id, vendorName: "Acme Lighting", productTitle: "Brass table lamp",
    unitPrice: "18.500", quantity: 1, lineTotal: "18.500", commissionAmount: "0.000", vendorNet: "18.500", fulfilment: "delivered",
  }).returning();
  const [rivalOrder] = await db.insert(orders).values({
    reference: "NL-20261202-ZXYKM", email: "other@example.test", status: "paid", contactName: "Glow Buyer",
    itemsTotal: "9.000", deliveryTotal: "0.000", grandTotal: "9.000", commissionTotal: "0.000",
  }).returning();
  await db.insert(orderItems).values({
    orderId: rivalOrder.id, vendorId: other.id, productId: rival.id, vendorName: "Glow House", productTitle: "Glass lamp",
    unitPrice: "9.000", quantity: 1, lineTotal: "9.000", commissionAmount: "0.000", vendorNet: "9.000", fulfilment: "pending",
  });

  const [ret] = await db.insert(returnRequests).values({
    orderId: order.id, orderItemId: line.id, userId: nour.id, vendorId: acme.id, kind: "refund", reason: "damaged", status: "approved",
  }).returning();
  const [code] = await db.insert(discountCodes).values({ code: "LAMPS10", kind: "percent", value: "10", scope: "store", vendorId: acme.id, fundedBy: "store" }).returning();

  Object.assign(ids, {
    admin: admin.id, acmeOwner: acmeOwner.id, nour: nour.id, acme: acme.id, other: other.id,
    lamp: lamp.id, rival: rival.id, order: order.id, rivalOrder: rivalOrder.id, ret: ret.id, code: code.id,
  });
}, 60_000);

const netlet = (): Actor => ({ kind: "admin", userId: ids.admin });
const acmeOwner = (): Actor => ({ kind: "vendor", userId: ids.acmeOwner, vendorId: ids.acme, role: "owner" });
const acmeStaff = (): Actor => ({ kind: "vendor", userId: ids.acmeOwner, vendorId: ids.acme, role: "staff" });
/* A member of NetLet's team whose role opens only the money and the orders. */
const finance = (): Actor => ({
  kind: "admin", userId: ids.admin,
  team: { roleId: 1, slug: "finance", name: null, nameAr: null, areas: ["money", "orders"] },
});

const kinds = (answer: Awaited<ReturnType<typeof search.searchPortal>>) => answer.sections.map(section => section.kind);
const section = (answer: Awaited<ReturnType<typeof search.searchPortal>>, kind: string) => answer.sections.find(entry => entry.kind === kind);

describe("what NetLet finds", () => {
  it("finds a product, and the store, by their Arabic names, each opening its own page", async () => {
    const product = await search.searchPortal(netlet(), "نحاسي");
    expect(section(product, "product")?.hits).toEqual([
      expect.objectContaining({ id: ids.lamp, title: "Brass table lamp", titleAr: "مصباح نحاسي", path: `/admin/products/${ids.lamp}`, detail: "Acme Lighting", status: "published", amount: "18.500" }),
    ]);
    expect(section(product, "product")?.seeAll).toBe(`/admin/products?q=${encodeURIComponent("نحاسي")}`);

    const store = await search.searchPortal(netlet(), "أكمي");
    expect(section(store, "store")?.hits).toEqual([
      expect.objectContaining({ id: ids.acme, title: "Acme Lighting", path: `/admin/vendors/${ids.acme}`, status: "approved" }),
    ]);
  });

  it("finds an order by its number however it is typed, opening it on the desk", async () => {
    const answer = await search.searchPortal(netlet(), "qrtvw");
    expect(section(answer, "order")?.hits).toEqual([
      expect.objectContaining({ id: ids.order, title: "NL-20261201-QRTVW", detail: "Nour Haddad", path: `/admin/orders?q=NL-20261201-QRTVW&open=${ids.order}` }),
    ]);
  });

  it("finds an account made with a phone alone by its number, and opens People searched for it", async () => {
    const answer = await search.searchPortal(netlet(), "50808606");
    expect(section(answer, "person")?.hits).toEqual([
      expect.objectContaining({ id: ids.nour, title: "Nour Haddad", detail: "+96550808606", status: "shopper", path: `/admin/people?q=${encodeURIComponent("+96550808606")}` }),
    ]);
  });

  it("finds a return by its item and a code by its letters", async () => {
    const answer = await search.searchPortal(netlet(), "lamp");
    /* "LAMPS10" holds the word too: every desk that has it answers. */
    expect(kinds(answer)).toEqual(["product", "order", "return", "code"]);
    expect(section(answer, "product")?.total).toBe(2);
    expect(section(answer, "return")?.hits[0]).toMatchObject({ id: ids.ret, title: "Brass table lamp", detail: "NL-20261201-QRTVW", status: "approved", path: "/admin/returns?q=NL-20261201-QRTVW" });

    const codes = await search.searchPortal(netlet(), "lamps 10");
    expect(section(codes, "code")?.hits).toEqual([expect.objectContaining({ id: ids.code, title: "LAMPS10", status: "code", path: "/admin/promotions?q=LAMPS10" })]);
  });
});

describe("what a store finds", () => {
  it("finds only its own products and orders, and never stores or people", async () => {
    const answer = await search.searchPortal(acmeOwner(), "lamp");
    expect(section(answer, "product")?.hits.map(hit => hit.id)).toEqual([ids.lamp]);
    expect(section(answer, "product")?.hits[0]?.detail).toBe("LAMP-S");
    expect(section(answer, "order")?.hits.map(hit => hit.id)).toEqual([ids.order]);
    expect(kinds(answer)).not.toContain("store");
    expect(kinds(answer)).not.toContain("person");

    /* Another store's order number finds nothing for this one. */
    expect(section(await search.searchPortal(acmeOwner(), "ZXYKM"), "order")).toBeUndefined();
    /* Nor does another store's name or an account. */
    expect(await search.searchPortal(acmeOwner(), "glow house")).toEqual({ query: "glow house", sections: [] });
    /* The name an order goes to is the store's to read; the account is not. */
    expect(kinds(await search.searchPortal(acmeOwner(), "Nour"))).toEqual(["order", "return"]);
  });

  it("searches only the desks a rank opens", async () => {
    expect(search.searchableKinds(acmeOwner())).toEqual(["product", "order", "return", "code"]);
    /* Staff move stock: no codes, which are a manager's. */
    expect(search.searchableKinds(acmeStaff())).not.toContain("code");
    expect(search.searchableKinds(netlet())).toEqual(["product", "order", "store", "person", "return", "code"]);
    expect(search.searchableKinds(finance())).toEqual(["product", "order", "store", "return"]);
    expect(search.searchableKinds(finance())).not.toContain("person");
  });
});

describe("what is asked", () => {
  it("asks nothing for fewer than two letters, and cuts a pasted line to the desks' length", async () => {
    expect(await search.searchPortal(netlet(), " l ")).toEqual({ query: "l", sections: [] });
    const long = await search.searchPortal(netlet(), `lamp ${"x".repeat(400)}`);
    expect(Array.from(long.query)).toHaveLength(120);
  });
});
