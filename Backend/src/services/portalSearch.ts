/**
 * The portal's search: every desk's own search, asked at once, the first few
 * of each kind (`Shared/inventory/portalSearch.ts` is the rule).
 *
 * **Nothing here decides who may see what.** Each kind is asked of the
 * function its desk already calls — `listProductsFor`, `listOrdersFor`,
 * `listVendors`, `listPeople`, `listReturns`, `listVouchers` — and each of
 * those scopes in its own query, so a store's search finds its own products,
 * orders, returns and codes and nobody else's, and a person whose role does
 * not open a desk is not asked about it. A kind the person may not open is
 * not asked at all (`searchableKinds`), and one that fails is left out rather than
 * failing the whole search; anything but a refusal is written to the log.
 */
import { inArray } from "drizzle-orm";
import { orders } from "../../database/schema.js";
import { deskTotal } from "../../../Shared/commerce/sellerDesk.js";
import type { Actor } from "../../../Shared/inventory/permissions.js";
import {
  asksServer,
  hitPath,
  personKey,
  PORTAL_SEARCH_PER_KIND,
  portalSearchTerm,
  searchableKinds,
  seeAllPath,
  type PortalHit,
  type PortalSearchAnswer,
  type PortalSearchKind,
  type PortalSearchSection,
} from "../../../Shared/inventory/portalSearch.js";
import { getDb } from "./db.js";
import { listPeople, listProductsFor, listVendors } from "./inventory.js";
import { listOrdersFor } from "./orders.js";
import { listReturns } from "./returns.js";
import { listVouchers } from "./vouchers.js";

export { searchableKinds };

const LIMIT = PORTAL_SEARCH_PER_KIND;

function hit(kind: PortalSearchKind, fields: Omit<PortalHit, "kind" | "path" | "struck"> & { key: string; struck?: boolean }): PortalHit {
  const { key, struck = false, ...rest } = fields;
  return { kind, path: hitPath(kind, fields.id, key), struck, ...rest };
}

/** The lowest price among a product's options, as written. */
function lowestPrice(variants: { price: string }[]): string | null {
  const prices = variants.map(variant => Number(variant.price)).filter(Number.isFinite);
  if (!prices.length) return null;
  const lowest = Math.min(...prices);
  return variants.find(variant => Number(variant.price) === lowest)?.price ?? null;
}

async function products(actor: Actor, query: string): Promise<PortalSearchSection> {
  const found = await listProductsFor(actor, undefined, { query, pageSize: LIMIT });
  return {
    kind: "product",
    total: found.total,
    seeAll: seeAllPath("product", query),
    hits: found.rows.map(row => hit("product", {
      id: row.id,
      key: String(row.id),
      title: row.title,
      titleAr: row.titleAr ?? null,
      /* NetLet reads every store's shelf, so it is told whose; a store, its own code. */
      detail: actor.kind === "admin" ? row.vendorName : row.variants.find(variant => variant.sku)?.sku ?? null,
      photoUrl: row.images.find(image => image.kind === "image")?.url ?? null,
      status: row.status,
      amount: lowestPrice(row.variants),
      date: null,
    })),
  };
}

async function ordersFound(actor: Actor, query: string): Promise<PortalSearchSection> {
  const found = await listOrdersFor(actor, { q: query, pageSize: LIMIT });
  /* The name it goes to, which the desk itself searches and shows the store too. */
  const db = await getDb();
  const ids = found.rows.map(row => row.id);
  const names = db && ids.length
    ? await db.select({ id: orders.id, name: orders.contactName }).from(orders).where(inArray(orders.id, ids))
    : [];
  return {
    kind: "order",
    total: found.total,
    seeAll: seeAllPath("order", query),
    hits: found.rows.map(row => {
      /* A cancelled or sent-back order says what it was for, struck, as the desk does. */
      const total = deskTotal(row.orderTotal, row.placedTotal);
      return hit("order", {
      id: row.id,
      key: row.reference,
      title: row.reference,
      titleAr: null,
      detail: names.find(entry => entry.id === row.id)?.name ?? null,
      photoUrl: null,
      status: row.stage,
      amount: total.amount,
      struck: total.struck,
      date: row.placedAt,
      });
    }),
  };
}

async function stores(actor: Actor, query: string): Promise<PortalSearchSection> {
  const found = await listVendors(actor, { query, pageSize: LIMIT });
  return {
    kind: "store",
    total: found.total,
    seeAll: seeAllPath("store", query),
    hits: found.rows.map(row => hit("store", {
      id: row.id,
      key: String(row.id),
      title: row.name,
      titleAr: row.nameAr ?? null,
      detail: row.contactEmail ?? row.slug,
      photoUrl: row.logoUrl ?? null,
      status: row.status,
      amount: null,
      date: null,
    })),
  };
}

async function people(actor: Actor, query: string): Promise<PortalSearchSection> {
  const found = await listPeople(actor, { query, pageSize: LIMIT });
  return {
    kind: "person",
    total: found.total,
    seeAll: seeAllPath("person", query),
    hits: found.rows.map(row => {
      const named = row.name?.trim();
      const reach = row.email ?? row.phone ?? null;
      return hit("person", {
        id: row.id,
        key: personKey(row),
        title: named || reach || `#${row.id}`,
        titleAr: null,
        detail: named ? reach : null,
        photoUrl: null,
        /* What the account is to NetLet: an administrator, in a store, or a shopper. */
        status: row.role === "admin" ? "admin" : row.vendors.length ? "store" : "shopper",
        amount: null,
        date: null,
      });
    }),
  };
}

async function returnsFound(actor: Actor, query: string): Promise<PortalSearchSection> {
  const found = await listReturns(actor, { query });
  return {
    kind: "return",
    total: found.length,
    seeAll: seeAllPath("return", query),
    hits: found.slice(0, LIMIT).map(row => hit("return", {
      id: row.id,
      key: row.reference,
      title: row.productTitle ?? row.reference,
      titleAr: null,
      detail: row.reference,
      photoUrl: null,
      status: row.status,
      amount: row.lineTotal,
      date: row.createdAt,
    })),
  };
}

async function codes(actor: Actor, query: string): Promise<PortalSearchSection> {
  const found = await listVouchers(actor, LIMIT, query);
  const codeHits = found.codes.map(row => hit("code", {
    id: row.id,
    key: row.code,
    title: row.code,
    titleAr: null,
    detail: actor.kind === "admin" ? row.vendorName ?? null : null,
    photoUrl: null,
    status: "code",
    amount: null,
    date: row.endsAt ?? null,
  }));
  const cardHits = found.cards.map(row => hit("code", {
    id: row.id,
    key: row.code,
    title: row.code,
    titleAr: null,
    detail: row.note ?? null,
    photoUrl: null,
    status: "card",
    amount: row.remaining,
    date: row.expiresAt ?? null,
  }));
  return {
    kind: "code",
    total: found.codeCount + found.cardCount,
    seeAll: seeAllPath("code", query),
    hits: [...codeHits, ...cardHits].slice(0, LIMIT),
  };
}

const ASK: Record<PortalSearchKind, (actor: Actor, query: string) => Promise<PortalSearchSection>> = {
  product: products,
  order: ordersFound,
  store: stores,
  person: people,
  return: returnsFound,
  code: codes,
};

/**
 * Searches every desk this person opens for what was typed. Fewer than two
 * letters ask nothing. Sections with nothing found are left out, and so is a
 * kind whose search failed.
 */
export async function searchPortal(actor: Actor, typed: string): Promise<PortalSearchAnswer> {
  const query = portalSearchTerm(typed);
  if (!asksServer(query)) return { query, sections: [] };
  const sections = await Promise.all(searchableKinds(actor).map(async kind => {
    try {
      return await ASK[kind](actor, query);
    } catch (error) {
      const message = error instanceof Error ? error.message : String(error);
      if (!message.startsWith("FORBIDDEN:")) console.error(`[portal search] ${kind}: ${message}`);
      return null;
    }
  }));
  return { query, sections: sections.filter((section): section is PortalSearchSection => section !== null && section.total > 0 && section.hits.length > 0) };
}
