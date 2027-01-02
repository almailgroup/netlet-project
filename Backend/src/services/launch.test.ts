/**
 * The overview's "what to do first" list against a real Postgres: NetLet's and
 * a store's, each step turning true from what is in the database, and the
 * database step naming a table or a column a paste has not added yet.
 */
import { PGlite } from "@electric-sql/pglite";
import { drizzle } from "drizzle-orm/pglite";
import { readFileSync, readdirSync } from "node:fs";
import path from "node:path";
import { beforeAll, describe, expect, it, vi } from "vitest";
import { couriers, platformSettings, products, users, vendorDocuments, vendors } from "../../database/schema.js";
import type { Actor } from "../../../Shared/inventory/permissions.js";

let client: PGlite;
let db: ReturnType<typeof drizzle>;
let launch: typeof import("./launch.js");
let store = 0;
let owner = 0;

beforeAll(async () => {
  client = new PGlite();
  db = drizzle(client);
  const dir = path.resolve(import.meta.dirname, "../../database");
  for (const name of readdirSync(dir).filter(n => n.endsWith(".sql")).sort()) {
    for (const statement of readFileSync(path.join(dir, name), "utf-8").split("--> statement-breakpoint")) {
      if (statement.trim()) await client.exec(statement);
    }
  }
  vi.doMock("./db", async importOriginal => ({ ...(await importOriginal<typeof import("./db.js")>()), getDb: async () => db }));
  launch = await import("./launch.js");
  owner = (await db.insert(users).values({ email: "owner@acme.test" }).returning())[0].id;
}, 60_000);

const admin: Actor = { kind: "admin", userId: 1 };
const done = async (actor: Actor) => Object.fromEntries((await launch.launchList(actor)).steps.map(step => [step.key, step.done]));

describe("the overview's first-things list", () => {
  it("reads NetLet's own steps off what is there", async () => {
    expect(await done(admin)).toEqual({ database: true, store: false, firstProduct: false, courier: false, banner: false, email: false });

    store = (await db.insert(vendors).values({ slug: "acme", name: "Acme", status: "pending" }).returning())[0].id;
    await db.insert(products).values({ vendorId: store, handle: "lamp", title: "Lamp", status: "published" });
    /* A store nobody has approved is not open, and its product is on no shelf. */
    expect(await done(admin)).toMatchObject({ store: false, firstProduct: false });
    await db.update(vendors).set({ status: "approved" });
    await db.insert(couriers).values({ name: "Shiplee" });
    await db.insert(platformSettings).values({ key: "homebanner:0:p", value: "/media/x" });
    expect(await done(admin)).toMatchObject({ store: true, firstProduct: true, courier: true, banner: true });
  });

  it("knows a database that is behind this build, by a column as by a table", async () => {
    await client.exec("alter table payment_events rename to payment_events_away");
    expect((await done(admin)).database).toBe(false);
    await client.exec("alter table payment_events_away rename to payment_events");
    await client.exec("alter table couriers rename column cash_limit to cash_limit_away");
    expect((await done(admin)).database).toBe(false);
    await client.exec("alter table couriers rename column cash_limit_away to cash_limit");
    expect((await done(admin)).database).toBe(true);
  });

  it("gives a store its own list, about its own shelf", async () => {
    const mine = (await db.insert(vendors).values({ slug: "fresh", name: "Fresh", status: "approved" }).returning())[0].id;
    const seller: Actor = { kind: "vendor", userId: owner, vendorId: mine, role: "owner" };
    expect(await launch.launchList(seller)).toEqual({
      audience: "store",
      steps: [
        { key: "addProduct", done: false, href: "/admin/products/new", waiting: false },
        { key: "goLive", done: false, href: "/admin/products", waiting: false },
        { key: "documents", done: false, href: "/admin/store-documents", waiting: false },
      ],
    });
    await db.insert(products).values({ vendorId: mine, handle: "cup", title: "Cup", status: "pending_review" });
    /* A paper NetLet keeps to itself is not one the store has handed in. */
    const paper = { vendorId: mine, kind: "trade_licence" as const, fileName: "a.pdf", contentType: "application/pdf" as const, byteSize: 3, sha256: "0".repeat(64), bytes: Buffer.from("abc") };
    await db.insert(vendorDocuments).values({ ...paper, netletOnly: true });
    const checking = (await launch.launchList(seller)).steps;
    expect(checking[0].done).toBe(true);
    expect(checking[1]).toMatchObject({ done: false, waiting: true });
    expect(checking[2].done).toBe(false);
    await db.insert(vendorDocuments).values(paper);
    await client.exec("update products set status = 'published'");
    expect((await launch.launchList(seller)).steps.every(step => step.done)).toBe(true);
  });

  it("leaves the papers out while there is nowhere to keep them, and refuses a shopper", async () => {
    await client.exec("alter table vendor_documents rename to vendor_documents_away");
    const seller: Actor = { kind: "vendor", userId: owner, vendorId: store, role: "owner" };
    expect((await launch.launchList(seller)).steps.map(step => step.key)).toEqual(["addProduct", "goLive"]);
    await client.exec("alter table vendor_documents_away rename to vendor_documents");
    await expect(launch.launchList({ kind: "customer", userId: owner })).rejects.toThrow();
  });
});
