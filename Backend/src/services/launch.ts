/**
 * The facts behind the overview's "what to do first" list
 * (`Shared/inventory/launch.ts` is the rule). One statement for each list, so
 * it costs the overview one round trip, and it is asked only until it is done.
 */
import { getTableConfig, PgTable } from "drizzle-orm/pg-core";
import { is, sql } from "drizzle-orm";
import * as schema from "../../database/schema.js";
import { shopSteps, storeSteps, type LaunchList } from "../../../Shared/inventory/launch.js";
import { assertCan, type Actor } from "../../../Shared/inventory/permissions.js";
import { HOME_BANNER_PREFIX } from "../../../Shared/commerce/homeBanner.js";
import { emailConfigured } from "../core/email.js";
import { getDb } from "./db.js";

type Database = NonNullable<Awaited<ReturnType<typeof getDb>>>;

/** Every `table.column` this build reads, from the schema itself, so it is never a list to keep up. */
export function columnsThisBuildReads(): string[] {
  return Object.values(schema).flatMap(value => {
    if (!is(value, PgTable)) return [];
    const table = getTableConfig(value as PgTable);
    return table.columns.map(column => `${table.name}.${column.name}`);
  });
}

async function rowsOf<T>(result: unknown): Promise<T[]> {
  return Array.isArray(result) ? result as T[] : (result as { rows: T[] }).rows;
}

/** What a paste of `docs/supabase-bootstrap.sql` would still add. */
async function missingColumns(db: Database): Promise<string[]> {
  const found = await rowsOf<{ name: string }>(await db.execute(sql`
    select table_name || '.' || column_name as name from information_schema.columns where table_schema = 'public'`));
  const present = new Set(found.map(row => row.name));
  return columnsThisBuildReads().filter(name => !present.has(name));
}

export async function launchList(actor: Actor): Promise<LaunchList> {
  if (actor.kind === "vendor") {
    assertCan(actor, "portal.home", actor.vendorId);
    const db = await getDb();
    if (!db) return { audience: "store", steps: [] };
    const [row] = await rowsOf<{ products: number; published: number; in_review: number; keeps_documents: boolean }>(await db.execute(sql`
      select count(*)::int as products,
        (count(*) filter (where status = 'published'))::int as published,
        (count(*) filter (where status = 'pending_review'))::int as in_review,
        to_regclass('public.vendor_documents') is not null as keeps_documents
      from products where vendor_id = ${actor.vendorId}`));
    /* A table that is not there yet cannot be named in a statement at all. */
    const documents = row.keeps_documents
      ? (await rowsOf<{ found: number }>(await db.execute(sql`select count(*)::int as found from vendor_documents where vendor_id = ${actor.vendorId} and not netlet_only`)))[0].found
      : null;
    return { audience: "store", steps: storeSteps(actor, actor.vendorId, { products: row.products, published: row.published, inReview: row.in_review, documents }) };
  }
  assertCan(actor, "portal.home");
  const db = await getDb();
  if (!db) return { audience: "netlet", steps: [] };
  const [[row], missing] = await Promise.all([
    db.execute(sql`
      select (select count(*) from vendors where status = 'approved')::int as approved_stores,
        (select count(*) from products p join vendors v on v.id = p.vendor_id where p.status = 'published' and v.status = 'approved')::int as on_sale,
        (select count(*) from couriers where status = 'active')::int as couriers,
        (select count(*) from platform_settings where key like ${`${HOME_BANNER_PREFIX}%`})::int as banners`)
      .then(result => rowsOf<{ approved_stores: number; on_sale: number; couriers: number; banners: number }>(result)),
    missingColumns(db),
  ]);
  return {
    audience: "netlet",
    steps: shopSteps(actor, {
      databaseCurrent: missing.length === 0,
      approvedStores: row.approved_stores,
      onSale: row.on_sale,
      couriers: row.couriers,
      banners: row.banners,
      emailConfigured: emailConfigured(),
    }),
  };
}
