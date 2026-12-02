/**
 * The orders desk's stages and search, against a real Postgres.
 *
 * The stage is decided twice — in SQL, to filter and count a desk of any size
 * on the server, and by `deskStage` for each row drawn — so the first test
 * classifies every order both ways, as NetLet and as each store, and fails on
 * the first that disagrees. The rest hold the search to what each reader may
 * search: a store finds its own lines and never the shopper's phone or email.
 */
import { PGlite } from "@electric-sql/pglite";
import { drizzle } from "drizzle-orm/pglite";
import { readFileSync, readdirSync } from "node:fs";
import path from "node:path";
import { beforeAll, describe, expect, it, vi } from "vitest";
import { eq } from "drizzle-orm";
import { fulfilmentCentres, orderItems, orders, users, vendors } from "../../database/schema.js";
import type { Actor } from "../../../Shared/inventory/permissions.js";
import { DESK_STAGES, deskStage, type DeskStage } from "../../../Shared/commerce/sellerDesk.js";
import type { FulfilmentState } from "../../../Shared/commerce/fulfilment.js";

let db: ReturnType<typeof drizzle>;
let desk: typeof import("./orders.js");
const ids = { admin: 0, owner: 0, acme: 0, other: 0 };

type Line = { vendor: "acme" | "other"; fulfilment: FulfilmentState; title?: string; sku?: string };
type Seed = { reference: string; status: "pending_payment" | "paid" | "cancelled" | "refunded"; method?: string | null; name?: string; phone?: string; email?: string; lines: Line[] };

const SEEDS: Seed[] = [
  { reference: "NL-20261201-AAAAA", status: "pending_payment", method: "cod", name: "Noura Al-Sabah", phone: "+965 5080 8606", email: "noura@example.test", lines: [{ vendor: "acme", fulfilment: "pending", title: "Desk lamp", sku: "LAMP-1" }] },
  { reference: "NL-20261201-BBBBB", status: "pending_payment", method: "cod", lines: [{ vendor: "acme", fulfilment: "shipped" }, { vendor: "other", fulfilment: "preparing", title: "Rival kettle" }] },
  { reference: "NL-20261201-CCCCC", status: "pending_payment", method: "cod", lines: [{ vendor: "acme", fulfilment: "delivered" }, { vendor: "other", fulfilment: "delivered" }] },
  { reference: "NL-20261201-DDDDD", status: "paid", method: "cod", lines: [{ vendor: "acme", fulfilment: "delivered" }] },
  { reference: "NL-20261201-EEEEE", status: "cancelled", method: "cod", lines: [{ vendor: "acme", fulfilment: "cancelled" }] },
  { reference: "NL-20261201-FFFFF", status: "pending_payment", method: "cod", lines: [{ vendor: "acme", fulfilment: "cancelled" }, { vendor: "other", fulfilment: "pending" }] },
  { reference: "NL-20261201-GGGGG", status: "refunded", method: "cod", lines: [{ vendor: "acme", fulfilment: "returned" }, { vendor: "acme", fulfilment: "cancelled" }] },
  { reference: "NL-20261201-HHHHH", status: "pending_payment", method: "knet", lines: [{ vendor: "acme", fulfilment: "delivered" }] },
  { reference: "NL-20261201-JJJJJ", status: "pending_payment", method: "cod", name: "100% Cotton Ltd", lines: [{ vendor: "other", fulfilment: "shipped" }, { vendor: "other", fulfilment: "delivered" }] },
];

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
  desk = await import("./orders.js");

  const [admin] = await db.insert(users).values({ email: "admin@netlet.test", role: "admin" }).returning();
  const [owner] = await db.insert(users).values({ email: "owner@acme.test" }).returning();
  const [acme] = await db.insert(vendors).values({ slug: "acme", name: "Acme", status: "approved" }).returning();
  const [other] = await db.insert(vendors).values({ slug: "other", name: "Other", status: "approved" }).returning();
  Object.assign(ids, { admin: admin.id, owner: owner.id, acme: acme.id, other: other.id });

  let minute = 0;
  for (const seed of SEEDS) {
    minute += 1;
    const [row] = await db.insert(orders).values({
      reference: seed.reference, email: seed.email ?? "s@example.test", status: seed.status, paymentMethod: seed.method ?? null,
      contactName: seed.name ?? null, contactPhone: seed.phone ?? null, placedAt: new Date(Date.UTC(2026, 11, 1, 10, minute)),
      itemsTotal: "0.000", deliveryTotal: "0.000", grandTotal: "10.000", commissionTotal: "0.000",
    }).returning();
    for (const line of seed.lines) {
      await db.insert(orderItems).values({
        orderId: row.id, vendorId: line.vendor === "acme" ? acme.id : other.id, vendorName: line.vendor,
        productTitle: line.title ?? "Thing", sku: line.sku ?? null, unitPrice: "5.000", quantity: 1,
        lineTotal: "5.000", commissionAmount: "0.500", vendorNet: "4.500", fulfilment: line.fulfilment,
      });
    }
  }
}, 60_000);

const admin = (): Actor => ({ kind: "admin", userId: ids.admin });
const acmeOwner = (): Actor => ({ kind: "vendor", userId: ids.owner, vendorId: ids.acme, role: "owner" });
const otherOwner = (): Actor => ({ kind: "vendor", userId: ids.owner, vendorId: ids.other, role: "owner" });

/** What `deskStage` says of each seed, for a reader who sees `vendor`'s lines (or all). */
function expected(vendor: "acme" | "other" | null): Map<string, DeskStage> {
  const out = new Map<string, DeskStage>();
  for (const seed of SEEDS) {
    const seen = seed.lines.filter(line => vendor === null || line.vendor === vendor);
    if (seen.length === 0) continue;
    out.set(seed.reference, deskStage({ status: seed.status, paymentMethod: seed.method ?? null }, seen));
  }
  return out;
}

describe("the desk's stages", () => {
  for (const [who, actor, vendor] of [["NetLet", admin, null], ["Acme", acmeOwner, "acme"], ["Other", otherOwner, "other"]] as const) {
    it(`agree in SQL and in TypeScript, for ${who}`, async () => {
      const want = expected(vendor);
      const all = await desk.listOrdersFor(actor(), { pageSize: 100 });
      expect(new Set(all.rows.map(row => row.reference))).toEqual(new Set(want.keys()));
      for (const row of all.rows) expect(row.stage, row.reference).toBe(want.get(row.reference));
      for (const stage of DESK_STAGES) {
        const filtered = await desk.listOrdersFor(actor(), { pageSize: 100, view: stage });
        const wanted = [...want].filter(([, value]) => value === stage).map(([reference]) => reference).sort();
        expect(filtered.rows.map(row => row.reference).sort(), `${who} ${stage}`).toEqual(wanted);
        expect(filtered.total).toBe(wanted.length);
        expect(all.counts[stage]).toBe(wanted.length);
      }
      expect(all.counts.all).toBe(want.size);
    });
  }

  it("never tells a store another seller's parcel is waiting", async () => {
    const acme = await desk.listOrdersFor(acmeOwner(), { pageSize: 100 });
    /* Acme's line in B is shipped while Other still packs its own. */
    expect(acme.rows.find(row => row.reference === "NL-20261201-BBBBB")?.stage).toBe("onTheWay");
    const everything = await desk.listOrdersFor(admin(), { pageSize: 100 });
    expect(everything.rows.find(row => row.reference === "NL-20261201-BBBBB")?.stage).toBe("toDo");
  });

  it("counts what is left to pack among the reader's own lines", async () => {
    const acme = await desk.listOrdersFor(acmeOwner(), { pageSize: 100 });
    expect(acme.rows.find(row => row.reference === "NL-20261201-AAAAA")?.toPack).toBe(1);
    expect(acme.rows.find(row => row.reference === "NL-20261201-FFFFF")?.toPack).toBe(0);
  });

  /* "KWD 0" beside "Cancelled" read as an order that cost nothing. */
  it("say what a cancelled order was placed at, a store's own lines alone", async () => {
    const acme = await desk.listOrdersFor(acmeOwner(), { pageSize: 100 });
    const cancelled = acme.rows.find(row => row.reference === "NL-20261201-EEEEE");
    expect(cancelled).toMatchObject({ orderTotal: "0.000", placedTotal: "5.000" });
    /* B holds a line of Acme's and one of Other's: Acme was placed for its own. */
    expect(acme.rows.find(row => row.reference === "NL-20261201-BBBBB")?.placedTotal).toBe("5.000");
    const everything = await desk.listOrdersFor(admin(), { pageSize: 100 });
    expect(everything.rows.find(row => row.reference === "NL-20261201-EEEEE")?.placedTotal).toBe("10.000");
  });

  it("are what the overview's tiles count", async () => {
    expect(await desk.deskCountsFor(acmeOwner())).toEqual((await desk.listOrdersFor(acmeOwner(), {})).counts);
  });
});

describe("the desk's search", () => {
  const found = async (actor: Actor, q: string) => (await desk.listOrdersFor(actor, { pageSize: 100, q })).rows.map(row => row.reference).sort();

  it("finds a reference however it is typed", async () => {
    for (const typed of ["NL-20261201-AAAAA", "nl20261201aaaaa", "aaaaa", " NL 20261201 AAAAA "]) {
      expect(await found(admin(), typed), typed).toEqual(["NL-20261201-AAAAA"]);
    }
  });

  it("finds the name it goes to and a product or SKU among the reader's lines", async () => {
    expect(await found(acmeOwner(), "noura")).toEqual(["NL-20261201-AAAAA"]);
    expect(await found(acmeOwner(), "desk lamp")).toEqual(["NL-20261201-AAAAA"]);
    expect(await found(acmeOwner(), "lamp-1")).toEqual(["NL-20261201-AAAAA"]);
  });

  /*
   * What was typed was matched as one phrase, so "noura sabah" found nothing
   * for "Noura Al-Sabah", nor "noura lamp" for her lamp. Every word now has to
   * be found somewhere; the whole phrase still counts, so a phone written
   * with its country code and spaces is still found by its digits.
   */
  it("finds an order by its words in any order", async () => {
    expect(await found(acmeOwner(), "sabah noura")).toEqual(["NL-20261201-AAAAA"]);
    expect(await found(acmeOwner(), "noura lamp")).toEqual(["NL-20261201-AAAAA"]);
    expect(await found(admin(), "+965 5080 8606")).toEqual(["NL-20261201-AAAAA"]);
    expect(await found(acmeOwner(), "noura kettle")).toEqual([]);
  });

  it("does not search another seller's lines for a store", async () => {
    expect(await found(acmeOwner(), "rival kettle")).toEqual([]);
    expect(await found(otherOwner(), "rival kettle")).toEqual(["NL-20261201-BBBBB"]);
  });

  it("finds a shopper's phone or email for NetLet, never for a store", async () => {
    expect(await found(admin(), "50808606")).toEqual(["NL-20261201-AAAAA"]);
    expect(await found(admin(), "noura@example")).toEqual(["NL-20261201-AAAAA"]);
    expect(await found(acmeOwner(), "50808606")).toEqual([]);
    expect(await found(acmeOwner(), "noura@example")).toEqual([]);
  });

  it("reads digits typed on an Arabic keyboard as digits", async () => {
    expect(await found(admin(), "٥٠٨٠٨٦٠٦")).toEqual(["NL-20261201-AAAAA"]);
    expect(await found(admin(), "NL-٢٠٢٦١٢٠١-AAAAA")).toEqual(["NL-20261201-AAAAA"]);
  });

  it("reads % and _ as themselves", async () => {
    expect(await found(admin(), "100%")).toEqual(["NL-20261201-JJJJJ"]);
    expect(await found(admin(), "_")).toEqual([]);
    expect(await found(admin(), "%")).toEqual(["NL-20261201-JJJJJ"]);
  });

  it("narrows the counts too", async () => {
    const answer = await desk.listOrdersFor(admin(), { q: "noura" });
    expect(answer.counts.all).toBe(1);
    expect(answer.counts.toDo).toBe(1);
  });
});

describe("the shopper's number on a store's desk", () => {
  const orderA = async () => (await desk.listOrdersFor(acmeOwner(), { q: "AAAAA" })).rows[0].id;

  it("is not a store's when somebody else carries its parcels", async () => {
    const opened = await desk.getOrderFor(acmeOwner(), await orderA());
    expect(opened?.order.contactPhone ?? null).toBeNull();
  });

  it("is a store's that carries its own, since it is the driver", async () => {
    await db.update(vendors).set({ deliveryMode: "own" }).where(eq(vendors.id, ids.acme));
    try {
      const opened = await desk.getOrderFor(acmeOwner(), await orderA());
      expect(opened?.order.contactPhone).toBe("+965 5080 8606");
    } finally {
      await db.update(vendors).set({ deliveryMode: "netlet" }).where(eq(vendors.id, ids.acme));
    }
  });
});

describe("the desk's download", () => {
  it("holds what the list shows, newest first, with each order's stage", async () => {
    for (const [actor, request] of [[admin, {}], [acmeOwner, {}], [acmeOwner, { view: "toCollect" as const }], [admin, { q: "noura" }]] as const) {
      const listed = await desk.listOrdersFor(actor(), { pageSize: 100, ...request });
      const file = await desk.exportDeskOrders(actor(), request);
      expect(file.capped).toBe(false);
      expect(file.orders.map(order => order.reference)).toEqual(listed.rows.map(row => row.reference));
      expect(file.orders.map(order => order.stage)).toEqual(listed.rows.map(row => row.stage));
    }
  });

  it("gives a store its own lines alone, and NetLet every store's", async () => {
    const acme = await desk.exportDeskOrders(acmeOwner());
    const b = acme.orders.find(order => order.reference === "NL-20261201-BBBBB");
    expect(b?.lines.map(line => line.vendorName)).toEqual(["acme"]);
    const everything = await desk.exportDeskOrders(admin());
    expect(everything.orders.find(order => order.reference === "NL-20261201-BBBBB")?.lines.map(line => line.vendorName).sort()).toEqual(["acme", "other"]);
  });

  it("never carries the shopper's name, address, phone or email", async () => {
    const file = JSON.stringify(await desk.exportDeskOrders(admin()));
    for (const personal of ["Noura", "5080", "noura@example", "contactName", "address", "email", "phone"]) {
      expect(file, personal).not.toContain(personal);
    }
  });
});

/* A store's accounts are kept by the month: the desk, its counts and its
   download are narrowed by the Kuwaiti days an order was placed. Kuwait's day
   starts at 21:00 UTC, so an order at 21:30 UTC is the next day's. */
describe("the desk's dates", () => {
  it("narrows the list, the counts and the download by Kuwait's days", async () => {
    const at = async (reference: string, when: string) => {
      await db.update(orders).set({ placedAt: new Date(when) }).where(eq(orders.reference, reference));
    };
    await at("NL-20261201-AAAAA", "2026-11-30T20:30:00Z"); // 23:30 on the 30th in Kuwait
    await at("NL-20261201-BBBBB", "2026-11-30T21:30:00Z"); // 00:30 on the 1st in Kuwait
    try {
      const thirtieth = await desk.listOrdersFor(admin(), { pageSize: 100, from: "2026-11-30", to: "2026-11-30" });
      expect(thirtieth.rows.map(row => row.reference)).toEqual(["NL-20261201-AAAAA"]);
      expect(thirtieth.counts.all).toBe(1);
      expect(thirtieth.total).toBe(1);
      const first = await desk.listOrdersFor(admin(), { pageSize: 100, from: "2026-12-01" });
      expect(first.rows.map(row => row.reference)).toContain("NL-20261201-BBBBB");
      expect(first.rows.map(row => row.reference)).not.toContain("NL-20261201-AAAAA");
      expect(first.counts.all).toBe(SEEDS.length - 1);
      const file = await desk.exportDeskOrders(admin(), { from: "2026-11-30", to: "2026-11-30" });
      expect(file.orders.map(order => order.reference)).toEqual(["NL-20261201-AAAAA"]);
      /* A store's desk is its own and the days narrow it the same way. */
      const acme = await desk.listOrdersFor(acmeOwner(), { pageSize: 100, to: "2026-11-30" });
      expect(acme.rows.map(row => row.reference)).toEqual(["NL-20261201-AAAAA"]);
      /* Two days the wrong way round are the days between them; a day that is not one is left open. */
      const backwards = await desk.listOrdersFor(admin(), { pageSize: 100, from: "2026-12-01", to: "2026-11-30" });
      expect(backwards.total).toBe(SEEDS.length);
      const odd = await desk.listOrdersFor(admin(), { pageSize: 100, from: "2026-02-30" });
      expect(odd.total).toBe(SEEDS.length);
    } finally {
      await at("NL-20261201-AAAAA", "2026-12-01T10:01:00Z");
      await at("NL-20261201-BBBBB", "2026-12-01T10:02:00Z");
    }
  });
});

describe("moving several orders along at once", () => {
  const made: Record<string, number> = {};
  let centre = 0;
  const lineOf = async (reference: string) => (await db.select().from(orderItems).where(eq(orderItems.orderId, made[reference])).orderBy(orderItems.id))
    .map(line => `${line.vendorName}:${line.fulfilment}`);

  beforeAll(async () => {
    const [row] = await db.insert(fulfilmentCentres).values({ name: "Shuwaikh", governorate: "capital", addressLine: "Shuwaikh Industrial, Block 1" }).returning();
    centre = row.id;
    const seeds: { reference: string; status: "pending_payment" | "cancelled"; lines: { vendor: "acme" | "other"; fulfilment: FulfilmentState; centre?: boolean }[] }[] = [
      { reference: "MOVE-1", status: "pending_payment", lines: [{ vendor: "acme", fulfilment: "pending" }, { vendor: "other", fulfilment: "pending" }] },
      { reference: "MOVE-2", status: "pending_payment", lines: [{ vendor: "acme", fulfilment: "preparing" }, { vendor: "acme", fulfilment: "cancelled" }, { vendor: "acme", fulfilment: "shipped" }] },
      { reference: "MOVE-3", status: "cancelled", lines: [{ vendor: "acme", fulfilment: "pending" }] },
      { reference: "MOVE-4", status: "pending_payment", lines: [{ vendor: "acme", fulfilment: "pending", centre: true }] },
    ];
    for (const seed of seeds) {
      const [order] = await db.insert(orders).values({
        reference: seed.reference, email: "m@example.test", status: seed.status, paymentMethod: "cod",
        itemsTotal: "0.000", deliveryTotal: "0.000", grandTotal: "5.000", commissionTotal: "0.000",
      }).returning();
      made[seed.reference] = order.id;
      for (const line of seed.lines) {
        await db.insert(orderItems).values({
          orderId: order.id, vendorId: line.vendor === "acme" ? ids.acme : ids.other, vendorName: line.vendor,
          productTitle: "Thing", unitPrice: "5.000", quantity: 1, lineTotal: "5.000", commissionAmount: "0.500", vendorNet: "4.500",
          fulfilment: line.fulfilment, centreId: line.centre ? centre : null,
        });
      }
    }
  });

  it("moves only a store's own lines that are behind the step, and says how many", async () => {
    const answer = await desk.moveOrdersAlong(acmeOwner(), ["MOVE-1", "MOVE-2", "MOVE-3", "MOVE-4"].map(reference => made[reference]), "shipped");
    expect(answer).toEqual({ lines: 2, orders: 2, refused: [] });
    expect(await lineOf("MOVE-1")).toEqual(["acme:shipped", "other:pending"]);
    /* Already shipped stays, cancelled stays. */
    expect(await lineOf("MOVE-2")).toEqual(["acme:shipped", "acme:cancelled", "acme:shipped"]);
    /* A closed order is left whole, and NetLet packs what is on its own shelf. */
    expect(await lineOf("MOVE-3")).toEqual(["acme:pending"]);
    expect(await lineOf("MOVE-4")).toEqual(["acme:pending"]);
  });

  it("moves nothing twice", async () => {
    const answer = await desk.moveOrdersAlong(acmeOwner(), [made["MOVE-1"], made["MOVE-2"]], "shipped");
    expect(answer).toEqual({ lines: 0, orders: 0, refused: [] });
  });

  it("moves every line for NetLet, its own shelf's included", async () => {
    const answer = await desk.moveOrdersAlong(admin(), [made["MOVE-1"], made["MOVE-4"]], "preparing");
    expect(answer).toEqual({ lines: 2, orders: 2, refused: [] });
    expect(await lineOf("MOVE-1")).toEqual(["acme:shipped", "other:preparing"]);
    expect(await lineOf("MOVE-4")).toEqual(["acme:preparing"]);
  });

  it("does not move another store's order for a store", async () => {
    const answer = await desk.moveOrdersAlong(otherOwner(), [made["MOVE-2"]], "delivered");
    expect(answer.lines).toBe(0);
    expect(await lineOf("MOVE-2")).toEqual(["acme:shipped", "acme:cancelled", "acme:shipped"]);
  });

  it("stamps the day a line arrives, as a single press does", async () => {
    await desk.moveOrdersAlong(acmeOwner(), [made["MOVE-2"]], "delivered");
    const lines = await db.select().from(orderItems).where(eq(orderItems.orderId, made["MOVE-2"])).orderBy(orderItems.id);
    expect(lines.filter(line => line.fulfilment === "delivered").every(line => line.deliveredAt instanceof Date)).toBe(true);
    expect(lines.map(line => line.fulfilment)).toEqual(["delivered", "cancelled", "delivered"]);
  });
});
