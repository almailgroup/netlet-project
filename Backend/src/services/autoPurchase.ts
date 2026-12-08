/**
 * Auto purchase, the database half (migration 0095). The rules are
 * `Shared/commerce/autoPurchase.ts`.
 *
 * **Every query is scoped by the shopper inside the data layer**, the
 * standing order's rule: a plan's id is a serial, so "pause plan 4" has to be
 * refused by the query itself, and another shopper's plan is "not found".
 *
 * **A run is claimed before it is placed.** The scheduler may be called twice
 * at once — Cloudflare's hourly call and Vercel's daily one meeting, a retry,
 * an administrator's "run now" — so each due plan is claimed by an `UPDATE`
 * whose predicate is the hour it was due at: the first caller moves the hour
 * on, the second finds nothing to move. Behind it, the runs table holds one
 * row per plan and hour.
 *
 * **A run is an ordinary order.** It goes through `placeOrder` on a cart made
 * for the purpose, so stock, the cash-on-delivery ceiling, each seller's
 * delivery fee, the invoice, the order's own confirmation and the dispatch
 * board treat it as they treat an order somebody pressed a button for.
 *
 * **Closed, not broken, until 0095 is pasted.** A missing table reads as
 * `ready: false` and every write refuses with `auto.notOpen`.
 */
import { randomBytes } from "node:crypto";
import { and, asc, desc, eq, gte, inArray, lt, lte, ne, sql } from "drizzle-orm";
import {
  autoPurchaseItems,
  autoPurchaseRuns,
  autoPurchases,
  cartItems,
  carts,
  customerAddresses,
  orders,
  platformSettings,
  productImages,
  productVariants,
  products,
  users,
  vendors,
} from "../../database/schema.js";
import {
  AUTO_RUNS_SHOWN,
  MAX_AUTO_ITEMS,
  MAX_AUTO_PURCHASES,
  MAX_AUTO_QUANTITY,
  cleanPlanName,
  judgeItem,
  nameProblem,
  nextSlotAfter,
  resumeSlot,
  runOutcome,
  scheduleProblem,
  slotAt,
  slotOf,
  type AutoPauseReason,
  type AutoPlanProblem,
  type AutoRepeat,
  type AutoRunOutcome,
  type AutoStatus,
  type LeftOutReason,
} from "../../../Shared/commerce/autoPurchase.js";
import { PART_KEYS, cleanParts, missingParts, type AddressParts } from "../../../Shared/commerce/kuwaitAddress.js";
import { isDefaultVariantTitle } from "../../../Shared/commerce/fromInventory.js";
import { fromFils, toFils } from "../../../Shared/money.js";
import type { PaymentMethod } from "../../../Shared/commerce/customerDefaults.js";
import { defaultsFor } from "./customerDefaults.js";
import { getDb } from "./db.js";
import { notifyQuietly } from "./notifications.js";
import { OrderRefused, placeOrder } from "./orders.js";
import { isMissingTable } from "../core/describeError.js";

type Db = NonNullable<Awaited<ReturnType<typeof getDb>>>;

export type AutoRefusal =
  | AutoPlanProblem
  | "auto.notOpen"
  | "auto.notFound"
  | "auto.unavailable"
  | "auto.unknownAddress"
  | "auto.needsAddress"
  | "auto.tooMany"
  | "auto.tooManyItems"
  | "auto.needsItems"
  | "auto.badQuantity"
  | "auto.priceMoved"
  | "auto.priceChanged"
  | "auto.needsSlot"
  | "auto.notPaused"
  | "auto.cannotSkip"
  | "auto.lastItem";

export class AutoPurchaseRefused extends Error {
  constructor(readonly reason: AutoRefusal) {
    super(reason);
    this.name = "AutoPurchaseRefused";
  }
}

async function handle(): Promise<Db> {
  const db = await getDb();
  if (!db) throw new Error("Database is not configured");
  return db;
}

/* ------------------------------------------------------------ readiness --- */

/** Asked again this long after the tables were found missing. */
const ASK_AGAIN_MS = 60_000;
let present = false;
let checkedAt = 0;

/** Whether migration 0095 has been pasted. Kept once found; asked again a minute later while missing. */
export async function autoPurchaseReady(db: Db): Promise<boolean> {
  if (present) return true;
  if (checkedAt !== 0 && Date.now() - checkedAt < ASK_AGAIN_MS) return false;
  const result = await db.execute<{ ready: boolean }>(
    sql`select to_regclass('public.auto_purchase_runs') is not null as ready`,
  );
  const rows = Array.isArray(result) ? result : (result as { rows: { ready: boolean }[] }).rows;
  present = Boolean(rows[0]?.ready);
  checkedAt = Date.now();
  return present;
}

/** For tests that rename the tables away and back. */
export function forgetAutoPurchaseReadiness(): void {
  present = false;
  checkedAt = 0;
}

async function openDb(): Promise<Db> {
  const db = await handle();
  if (!(await autoPurchaseReady(db))) throw new AutoPurchaseRefused("auto.notOpen");
  return db;
}

/* ---------------------------------------------------------- live terms --- */

type LiveItem = {
  variantId: number;
  productId: number;
  productTitle: string;
  productTitleAr: string | null;
  variantTitle: string | null;
  handle: string;
  vendorId: number;
  /** The price of one today, or null when the shop does not sell it now. */
  price: string | null;
  orderable: number;
  acceptsCod: boolean;
};

/** What each variant is today, read in one go. Absent from the map: no such option. */
async function liveItems(db: Db, variantIds: readonly number[]): Promise<Map<number, LiveItem>> {
  const ids = [...new Set(variantIds)];
  if (!ids.length) return new Map();
  const rows = await db
    .select({
      variantId: productVariants.id,
      variantTitle: productVariants.title,
      price: productVariants.price,
      stock: productVariants.stock,
      preorderStock: productVariants.preorderStock,
      productId: products.id,
      productTitle: products.title,
      productTitleAr: products.titleAr,
      handle: products.handle,
      productStatus: products.status,
      vendorId: vendors.id,
      vendorStatus: vendors.status,
      acceptsCod: vendors.acceptsCod,
    })
    .from(productVariants)
    .innerJoin(products, eq(productVariants.productId, products.id))
    .innerJoin(vendors, eq(products.vendorId, vendors.id))
    .where(inArray(productVariants.id, ids));
  return new Map(rows.map(row => [row.variantId, {
    variantId: row.variantId,
    productId: row.productId,
    productTitle: row.productTitle,
    productTitleAr: row.productTitleAr,
    variantTitle: isDefaultVariantTitle(row.variantTitle) ? null : row.variantTitle,
    handle: row.handle,
    vendorId: row.vendorId,
    price: row.productStatus === "published" && row.vendorStatus === "approved" ? row.price : null,
    /* A line is wholly stocked or wholly pre-ordered, so what can be ordered
       is the larger pool, never the sum (`Pre-order`). */
    orderable: Math.max(row.stock, row.preorderStock),
    acceptsCod: row.acceptsCod,
  }]));
}

/** Whether a store takes the way the account pays. Only cash can be chosen today. */
function storeTakes(item: LiveItem, payment: PaymentMethod | null): boolean {
  if (payment === "cod") return item.acceptsCod;
  return false;
}

/**
 * An address book entry as its parts, when it has every part a driver needs;
 * else null, and the order goes by its line, as one saved before the parts
 * existed always has.
 */
function partsOf(address: Record<(typeof PART_KEYS)[number], string | null>): AddressParts | null {
  const parts = cleanParts(Object.fromEntries(PART_KEYS.map(key => [key, address[key]])) as AddressParts);
  return parts && missingParts(parts).length === 0 ? parts : null;
}

/** The shopper's own address, or null. */
async function addressOf(db: Db, userId: number, addressId: number) {
  const [address] = await db
    .select()
    .from(customerAddresses)
    .where(and(eq(customerAddresses.id, addressId), eq(customerAddresses.userId, userId)))
    .limit(1);
  return address ?? null;
}

/* -------------------------------------------------------------- create --- */

export type PlanItemRequest = {
  variantId: number;
  quantity: number;
  /** The price of one the page showed. A price that moved since is refused for the shopper to see. */
  expectPrice?: string | null;
};

export type CreatePlanRequest = {
  name?: string | null;
  repeat: string;
  day: string;
  hour: number;
  /** Null takes the account's default address. */
  addressId?: number | null;
  items: PlanItemRequest[];
};

function quantityOk(quantity: number): boolean {
  return Number.isInteger(quantity) && quantity >= 1 && quantity <= MAX_AUTO_QUANTITY;
}

/** The items asked for, one per option, each held to what the shop sells and the price shown. */
async function checkedItems(db: Db, requests: readonly PlanItemRequest[]) {
  const merged = new Map<number, PlanItemRequest>();
  for (const request of requests) {
    if (!quantityOk(request.quantity)) throw new AutoPurchaseRefused("auto.badQuantity");
    const earlier = merged.get(request.variantId);
    merged.set(request.variantId, earlier
      ? { ...request, quantity: Math.min(MAX_AUTO_QUANTITY, earlier.quantity + request.quantity) }
      : request);
  }
  if (merged.size > MAX_AUTO_ITEMS) throw new AutoPurchaseRefused("auto.tooManyItems");
  const live = await liveItems(db, [...merged.keys()]);
  return [...merged.values()].map(request => {
    const item = live.get(request.variantId);
    if (!item || item.price === null) throw new AutoPurchaseRefused("auto.unavailable");
    if (request.expectPrice != null && toFils(request.expectPrice) !== toFils(item.price)) {
      throw new AutoPurchaseRefused("auto.priceMoved");
    }
    return { item, quantity: request.quantity, ceiling: item.price };
  });
}

/** Start an auto purchase. The price of each item now becomes the ceiling no run charges above. */
export async function createPlan(userId: number, request: CreatePlanRequest, now = new Date()) {
  const problem = scheduleProblem(request, now) ?? nameProblem(request.name);
  if (problem) throw new AutoPurchaseRefused(problem);
  if (!request.items.length) throw new AutoPurchaseRefused("auto.needsItems");
  const db = await openDb();

  const items = await checkedItems(db, request.items);
  let addressId = request.addressId ?? null;
  if (addressId === null) addressId = (await defaultsFor(userId)).addressId;
  if (addressId === null) throw new AutoPurchaseRefused("auto.needsAddress");
  if (!(await addressOf(db, userId, addressId))) throw new AutoPurchaseRefused("auto.unknownAddress");

  return db.transaction(async tx => {
    /* Counted under a lock on the account's row, so two tabs cannot each
       start the twentieth. */
    await tx.execute(sql`select id from ${users} where ${users.id} = ${userId} for update`);
    const [{ count }] = await tx
      .select({ count: sql<number>`count(*)::int` })
      .from(autoPurchases)
      .where(and(eq(autoPurchases.userId, userId), ne(autoPurchases.status, "done")));
    if (count >= MAX_AUTO_PURCHASES) throw new AutoPurchaseRefused("auto.tooMany");

    const at = slotAt(request.day, request.hour);
    const [plan] = await tx
      .insert(autoPurchases)
      .values({
        userId,
        name: cleanPlanName(request.name),
        repeat: request.repeat,
        runHour: request.hour,
        anchorDay: Number(request.day.slice(8, 10)),
        nextRunAt: at,
        addressId,
      })
      .returning({ id: autoPurchases.id, nextRunAt: autoPurchases.nextRunAt });
    await tx.insert(autoPurchaseItems).values(items.map(({ item, quantity, ceiling }, position) => ({
      planId: plan.id,
      variantId: item.variantId,
      productId: item.productId,
      productTitle: item.productTitle.slice(0, 255),
      variantTitle: item.variantTitle?.slice(0, 255) ?? null,
      quantity,
      priceCeiling: ceiling,
      position,
    })));
    return plan;
  });
}

/**
 * The plan's next hour is the one read, to the millisecond. Never `eq`: a
 * time the database wrote carries microseconds and its copy in JavaScript
 * does not, so an equality would match nothing and nobody could claim the
 * run. Within the millisecond read is the same hour for every caller.
 */
function stillAt(when: Date) {
  return and(gte(autoPurchases.nextRunAt, when), lt(autoPurchases.nextRunAt, new Date(when.getTime() + 1)));
}

/** The shopper's own plan, or a refusal that says nothing about anybody else's. */
async function ownPlan(db: Db, userId: number, planId: number) {
  const [plan] = await db
    .select()
    .from(autoPurchases)
    .where(and(eq(autoPurchases.id, planId), eq(autoPurchases.userId, userId)))
    .limit(1);
  if (!plan) throw new AutoPurchaseRefused("auto.notFound");
  return plan;
}

/**
 * Put one product in a plan the shopper already has — or, when the option is
 * already there, set how many and take today's price as agreed (the shopper
 * has just looked at it).
 */
export async function addToPlan(userId: number, planId: number, request: PlanItemRequest) {
  const db = await openDb();
  await ownPlan(db, userId, planId);
  const [{ item, quantity, ceiling }] = await checkedItems(db, [request]);
  return db.transaction(async tx => {
    await tx.execute(sql`select id from ${autoPurchases} where ${autoPurchases.id} = ${planId} for update`);
    const held = await tx
      .select({ id: autoPurchaseItems.id, variantId: autoPurchaseItems.variantId, position: autoPurchaseItems.position })
      .from(autoPurchaseItems)
      .where(eq(autoPurchaseItems.planId, planId));
    const same = held.find(row => row.variantId === item.variantId);
    if (same) {
      await tx.update(autoPurchaseItems).set({ quantity, priceCeiling: ceiling }).where(eq(autoPurchaseItems.id, same.id));
      return { itemId: same.id, added: false };
    }
    if (held.length >= MAX_AUTO_ITEMS) throw new AutoPurchaseRefused("auto.tooManyItems");
    const [row] = await tx.insert(autoPurchaseItems).values({
      planId,
      variantId: item.variantId,
      productId: item.productId,
      productTitle: item.productTitle.slice(0, 255),
      variantTitle: item.variantTitle?.slice(0, 255) ?? null,
      quantity,
      priceCeiling: ceiling,
      position: Math.max(-1, ...held.map(row => row.position)) + 1,
    }).returning({ id: autoPurchaseItems.id });
    return { itemId: row.id, added: true };
  });
}

/* ---------------------------------------------------------------- read --- */

export type PlanItemView = {
  id: number;
  variantId: number | null;
  productHandle: string | null;
  title: string;
  titleAr: string | null;
  variantTitle: string | null;
  image: string | null;
  quantity: number;
  /** The price of one agreed to, which no run charges above. */
  priceCeiling: string;
  /** The price of one today, or null when the shop does not sell it now. */
  priceNow: string | null;
  /** What a run would do with it now: null goes in, else why it would be left out. */
  leftOut: LeftOutReason | null;
};

export type PlanRunView = {
  dueAt: Date;
  ranAt: Date;
  outcome: AutoRunOutcome;
  orderReference: string | null;
  skipped: { item: number; title: string; reason: string }[];
};

export type PlanView = {
  id: number;
  name: string | null;
  repeat: AutoRepeat;
  runHour: number;
  anchorDay: number;
  nextRunAt: Date | null;
  status: AutoStatus;
  pausedReason: AutoPauseReason | null;
  address: { id: number; label: string } | null;
  items: PlanItemView[];
  /** What the next run would come to today, of the items that would go in. */
  estimate: string;
  runs: PlanRunView[];
};

export type MyPlans = {
  /** False until migration 0095 is pasted. */
  ready: boolean;
  /** The way the account pays by default, which every run uses; null while the shop takes none. */
  payment: PaymentMethod | null;
  plans: PlanView[];
};

/** The shopper's plans: running and paused first, newest first, then the finished. */
export async function myPlans(userId: number): Promise<MyPlans> {
  const db = await handle();
  const payment = (await defaultsFor(userId)).payment;
  if (!(await autoPurchaseReady(db))) return { ready: false, payment, plans: [] };
  try {
    const plans = await db
      .select({ plan: autoPurchases, label: customerAddresses.label })
      .from(autoPurchases)
      .leftJoin(customerAddresses, and(eq(autoPurchases.addressId, customerAddresses.id), eq(customerAddresses.userId, userId)))
      .where(eq(autoPurchases.userId, userId))
      .orderBy(sql`${autoPurchases.status} = 'done'`, desc(autoPurchases.id))
      .limit(MAX_AUTO_PURCHASES * 3);
    if (!plans.length) return { ready: true, payment, plans: [] };
    const planIds = plans.map(row => row.plan.id);

    const items = await db
      .select()
      .from(autoPurchaseItems)
      .where(inArray(autoPurchaseItems.planId, planIds))
      .orderBy(asc(autoPurchaseItems.position), asc(autoPurchaseItems.id));
    const live = await liveItems(db, items.flatMap(item => item.variantId ? [item.variantId] : []));
    const productIds = [...new Set(items.flatMap(item => item.productId ? [item.productId] : []))];
    const images = productIds.length
      ? await db
        .selectDistinctOn([productImages.productId], { productId: productImages.productId, url: productImages.url })
        .from(productImages)
        .where(and(inArray(productImages.productId, productIds), eq(productImages.kind, "image")))
        .orderBy(productImages.productId, asc(productImages.position), asc(productImages.id))
      : [];
    const imageOf = new Map(images.map(row => [row.productId, row.url]));

    const runs = await db
      .select({ run: autoPurchaseRuns, reference: orders.reference })
      .from(autoPurchaseRuns)
      .leftJoin(orders, eq(autoPurchaseRuns.orderId, orders.id))
      .where(inArray(autoPurchaseRuns.planId, planIds))
      .orderBy(desc(autoPurchaseRuns.dueAt), desc(autoPurchaseRuns.id));

    return {
      ready: true,
      payment,
      plans: plans.map(({ plan, label }) => {
        const own = items.filter(item => item.planId === plan.id).map(item => {
          const now = item.variantId ? live.get(item.variantId) : undefined;
          const priceNow = now?.price ?? null;
          return {
            id: item.id,
            variantId: item.variantId,
            productHandle: now?.handle ?? null,
            title: now?.productTitle ?? item.productTitle,
            titleAr: now?.productTitleAr ?? null,
            variantTitle: now ? now.variantTitle : item.variantTitle,
            image: item.productId ? imageOf.get(item.productId) ?? null : null,
            quantity: item.quantity,
            priceCeiling: item.priceCeiling,
            priceNow,
            leftOut: judgeItem({
              priceNow,
              ceiling: item.priceCeiling,
              quantity: item.quantity,
              orderable: now?.orderable ?? 0,
              storeTakesPayment: now ? storeTakes(now, payment) : false,
            }),
          } satisfies PlanItemView;
        });
        const estimate = own
          .filter(item => item.leftOut === null && item.priceNow !== null)
          .reduce((sum, item) => sum + toFils(item.priceNow!) * BigInt(item.quantity), 0n);
        return {
          id: plan.id,
          name: plan.name,
          repeat: plan.repeat as AutoRepeat,
          runHour: plan.runHour,
          anchorDay: plan.anchorDay,
          nextRunAt: plan.nextRunAt,
          status: plan.status as AutoStatus,
          pausedReason: (plan.pausedReason as AutoPauseReason | null) ?? null,
          address: plan.addressId && label ? { id: plan.addressId, label } : null,
          items: own,
          estimate: fromFils(estimate),
          runs: runs
            .filter(row => row.run.planId === plan.id)
            .slice(0, AUTO_RUNS_SHOWN)
            .map(({ run, reference }) => ({
              dueAt: run.dueAt,
              ranAt: run.ranAt,
              outcome: run.outcome as AutoRunOutcome,
              orderReference: reference,
              skipped: run.skipped,
            })),
        } satisfies PlanView;
      }),
    };
  } catch (error) {
    if (isMissingTable(error)) {
      forgetAutoPurchaseReadiness();
      return { ready: false, payment, plans: [] };
    }
    throw error;
  }
}

/* -------------------------------------------------------------- change --- */

export type PlanChange =
  | { action: "pause" }
  | { action: "resume" }
  | { action: "skip" }
  | { action: "delete" }
  | { action: "rename"; name: string | null }
  | { action: "address"; addressId: number }
  /** A new hour, a new repeat, or both — and a finished one-off started again. */
  | { action: "schedule"; repeat: string; day: string; hour: number };

/**
 * Change a plan. Each action is one `UPDATE` scoped by the shopper, with the
 * state it was read in in the predicate where two presses could cross.
 */
export async function changePlan(userId: number, planId: number, change: PlanChange, now = new Date()): Promise<void> {
  const db = await openDb();
  const plan = await ownPlan(db, userId, planId);
  const mine = and(eq(autoPurchases.id, planId), eq(autoPurchases.userId, userId));
  const shape = { repeat: plan.repeat as AutoRepeat, runHour: plan.runHour, anchorDay: plan.anchorDay, nextRunAt: plan.nextRunAt };

  switch (change.action) {
    case "pause":
      if (plan.status !== "active") throw new AutoPurchaseRefused("auto.notPaused");
      await db.update(autoPurchases).set({ status: "paused", pausedReason: "byShopper" }).where(and(mine, eq(autoPurchases.status, "active")));
      return;
    case "resume": {
      if (plan.status !== "paused") throw new AutoPurchaseRefused("auto.notPaused");
      const at = resumeSlot(shape, now);
      if (!at) throw new AutoPurchaseRefused("auto.needsSlot");
      await db.update(autoPurchases).set({ status: "active", pausedReason: null, nextRunAt: at }).where(and(mine, eq(autoPurchases.status, "paused")));
      return;
    }
    case "skip": {
      if (plan.repeat === "once" || plan.status !== "active" || !plan.nextRunAt) throw new AutoPurchaseRefused("auto.cannotSkip");
      const next = nextSlotAfter(plan.nextRunAt, shape, now);
      await db.update(autoPurchases).set({ nextRunAt: next }).where(and(mine, stillAt(plan.nextRunAt)));
      return;
    }
    case "delete":
      await db.delete(autoPurchases).where(mine);
      return;
    case "rename": {
      const problem = nameProblem(change.name);
      if (problem) throw new AutoPurchaseRefused(problem);
      await db.update(autoPurchases).set({ name: cleanPlanName(change.name) }).where(mine);
      return;
    }
    case "address": {
      if (!(await addressOf(db, userId, change.addressId))) throw new AutoPurchaseRefused("auto.unknownAddress");
      /* A plan waiting for an address runs again once it has one, at its
         next hour still ahead. */
      const resumes = plan.status === "paused" && plan.pausedReason === "noAddress" ? resumeSlot(shape, now) : null;
      await db.update(autoPurchases)
        .set({ addressId: change.addressId, ...(resumes ? { status: "active", pausedReason: null, nextRunAt: resumes } : {}) })
        .where(mine);
      return;
    }
    case "schedule": {
      const problem = scheduleProblem(change, now);
      if (problem) throw new AutoPurchaseRefused(problem);
      await db.update(autoPurchases).set({
        repeat: change.repeat,
        runHour: change.hour,
        anchorDay: Number(change.day.slice(8, 10)),
        nextRunAt: slotAt(change.day, change.hour),
        status: "active",
        pausedReason: null,
      }).where(mine);
      return;
    }
  }
}

export type ItemChange =
  | { action: "quantity"; quantity: number }
  /** Today's price as the new ceiling: the price the page showed, so one that moved again is not agreed to. */
  | { action: "acceptPrice"; price: string }
  | { action: "remove" };

/** Change one item of one of the shopper's plans. */
export async function changeItem(userId: number, itemId: number, change: ItemChange): Promise<void> {
  const db = await openDb();
  const [row] = await db
    .select({ item: autoPurchaseItems })
    .from(autoPurchaseItems)
    .innerJoin(autoPurchases, eq(autoPurchaseItems.planId, autoPurchases.id))
    .where(and(eq(autoPurchaseItems.id, itemId), eq(autoPurchases.userId, userId)))
    .limit(1);
  if (!row) throw new AutoPurchaseRefused("auto.notFound");
  const { item } = row;

  switch (change.action) {
    case "quantity":
      if (!quantityOk(change.quantity)) throw new AutoPurchaseRefused("auto.badQuantity");
      await db.update(autoPurchaseItems).set({ quantity: change.quantity }).where(eq(autoPurchaseItems.id, itemId));
      return;
    case "acceptPrice": {
      const live = item.variantId ? (await liveItems(db, [item.variantId])).get(item.variantId) : undefined;
      if (!live || live.price === null) throw new AutoPurchaseRefused("auto.unavailable");
      if (toFils(live.price) !== toFils(change.price)) throw new AutoPurchaseRefused("auto.priceChanged");
      await db.update(autoPurchaseItems).set({ priceCeiling: live.price }).where(eq(autoPurchaseItems.id, itemId));
      return;
    }
    case "remove": {
      /* A plan of nothing is no plan: the last item goes with the plan, which
         the page asks about by name. */
      const [{ count }] = await db
        .select({ count: sql<number>`count(*)::int` })
        .from(autoPurchaseItems)
        .where(eq(autoPurchaseItems.planId, item.planId));
      if (count <= 1) throw new AutoPurchaseRefused("auto.lastItem");
      await db.delete(autoPurchaseItems).where(eq(autoPurchaseItems.id, itemId));
      return;
    }
  }
}

/* ----------------------------------------------------------------- runs --- */

const TICK_KEY = "autoPurchase:lastTick";

/** When the scheduler last asked, so the features page can say whether it asks every hour. */
export async function lastTick(): Promise<Date | null> {
  const db = await handle();
  const [row] = await db.select({ value: platformSettings.value }).from(platformSettings).where(eq(platformSettings.key, TICK_KEY)).limit(1);
  const time = row ? Date.parse(String(row.value)) : NaN;
  return Number.isFinite(time) ? new Date(time) : null;
}

async function noteTick(db: Db, now: Date) {
  await db
    .insert(platformSettings)
    .values({ key: TICK_KEY, value: now.toISOString() })
    .onConflictDoUpdate({ target: platformSettings.key, set: { value: now.toISOString() } });
}

export type AutoRunSummary = { due: number; placed: number; partial: number; skipped: number; refused: number; paused: number };

/** What a notice calls the plan: its name, else its first product. */
function planWords(plan: { name: string | null }, items: readonly { productTitle: string }[]) {
  return plan.name ?? items[0]?.productTitle ?? "";
}

function planLink(planId: number) {
  return `/account/auto-purchase?plan=${planId}`;
}

/**
 * Place every plan whose hour has come. Called every hour by the scheduler
 * (`/api/cron/auto-purchase`), once a day by Vercel's as a backstop, and by
 * an administrator's "run now".
 */
export async function runDueAutoPurchases(now = new Date(), limit = 200, options: { tick?: boolean } = {}): Promise<AutoRunSummary> {
  const summary: AutoRunSummary = { due: 0, placed: 0, partial: 0, skipped: 0, refused: 0, paused: 0 };
  const db = await handle();
  if (!(await autoPurchaseReady(db))) return summary;
  if (options.tick) await noteTick(db, now);

  const due = await db
    .select({ id: autoPurchases.id, nextRunAt: autoPurchases.nextRunAt, repeat: autoPurchases.repeat, runHour: autoPurchases.runHour, anchorDay: autoPurchases.anchorDay })
    .from(autoPurchases)
    .where(and(eq(autoPurchases.status, "active"), lte(autoPurchases.nextRunAt, now)))
    .orderBy(asc(autoPurchases.nextRunAt), asc(autoPurchases.id))
    .limit(limit);

  for (const candidate of due) {
    if (!candidate.nextRunAt) continue;
    const dueAt = candidate.nextRunAt;
    const shape = { repeat: candidate.repeat as AutoRepeat, runHour: candidate.runHour, anchorDay: candidate.anchorDay };
    const next = nextSlotAfter(dueAt, shape, now);
    /* Claimed by moving the hour on: a second caller finds it already moved.
       A one-off is done the moment it is claimed. */
    const [plan] = await db
      .update(autoPurchases)
      .set({ nextRunAt: next, status: next ? "active" : "done", lastRunAt: now })
      .where(and(eq(autoPurchases.id, candidate.id), eq(autoPurchases.status, "active"), stillAt(dueAt)))
      .returning();
    if (!plan) continue;
    summary.due++;
    try {
      const outcome = await runOne(db, plan, dueAt);
      summary[outcome]++;
    } catch (error) {
      /* One shopper's broken run must not stop everybody else's. The hour has
         already moved on, so it is not retried in a loop. */
      console.error(`[auto-purchase] plan ${plan.id} failed`, error);
    }
  }
  return summary;
}

type PlanRow = typeof autoPurchases.$inferSelect;
type Outcome = "placed" | "partial" | "skipped" | "refused" | "paused";

async function pauseFor(db: Db, plan: PlanRow, reason: AutoPauseReason, words: string): Promise<"paused"> {
  /* A one-off claimed as done waits for a new hour; a repeating plan keeps
     the next one it was moved to, for when the shopper resumes. */
  await db.update(autoPurchases).set({ status: "paused", pausedReason: reason }).where(eq(autoPurchases.id, plan.id));
  await notifyQuietly({
    userId: plan.userId,
    kind: "auto_purchase_paused",
    params: { plan: words },
    link: planLink(plan.id),
    dedupe: `auto:${plan.id}:paused:${reason}:${slotOf(plan.lastRunAt ?? new Date()).day}`,
  });
  return "paused";
}

async function record(db: Db, planId: number, dueAt: Date, outcome: AutoRunOutcome, orderId: number | null, skipped: { item: number; title: string; reason: string }[]) {
  await db.insert(autoPurchaseRuns).values({ planId, dueAt, outcome, orderId, skipped }).onConflictDoNothing();
}

async function runOne(db: Db, plan: PlanRow, dueAt: Date): Promise<Outcome> {
  const items = await db
    .select()
    .from(autoPurchaseItems)
    .where(eq(autoPurchaseItems.planId, plan.id))
    .orderBy(asc(autoPurchaseItems.position), asc(autoPurchaseItems.id));
  const words = planWords(plan, items);

  const address = plan.addressId ? await addressOf(db, plan.userId, plan.addressId) : null;
  if (!address) return pauseFor(db, plan, "noAddress", words);
  const payment = (await defaultsFor(plan.userId)).payment;
  if (!payment) return pauseFor(db, plan, "noPayment", words);
  const [user] = await db.select({ email: users.email, name: users.name }).from(users).where(eq(users.id, plan.userId)).limit(1);
  if (!user) return "paused";

  /* Judged fresh, and judged again after a refusal for stock, which another
     shopper may have taken between the read and the order. */
  for (let attempt = 0; attempt < 2; attempt++) {
    const live = await liveItems(db, items.flatMap(item => item.variantId ? [item.variantId] : []));
    const going: typeof items = [];
    const skipped: { item: number; title: string; reason: string }[] = [];
    for (const item of items) {
      const now = item.variantId ? live.get(item.variantId) : undefined;
      const reason = judgeItem({
        priceNow: now?.price ?? null,
        ceiling: item.priceCeiling,
        quantity: item.quantity,
        orderable: now?.orderable ?? 0,
        storeTakesPayment: now ? storeTakes(now, payment) : false,
      });
      if (reason) skipped.push({ item: item.id, title: item.productTitle, reason });
      else going.push(item);
    }

    if (!going.length) {
      await record(db, plan.id, dueAt, "skipped", null, skipped);
      await notifyQuietly({ userId: plan.userId, kind: "auto_purchase_not_placed", params: { plan: words }, link: planLink(plan.id), dedupe: `auto:${plan.id}:run:${dueAt.toISOString()}` });
      return "skipped";
    }

    const cartId = randomBytes(24).toString("base64url");
    await db.insert(carts).values({ id: cartId, userId: plan.userId });
    try {
      await db.insert(cartItems).values(going.map(item => ({ cartId, variantId: item.variantId!, quantity: item.quantity })));
      const parts = partsOf(address);
      const placed = await placeOrder(cartId, {
        email: user.email,
        userId: plan.userId,
        contactName: address.contactName ?? user.name ?? null,
        contactPhone: address.contactPhone ?? null,
        deliveryZoneId: address.governorate ?? null,
        addressLine: address.addressLine,
        addressNotes: address.addressNotes ?? null,
        pin: address.pin ?? null,
        addressParts: parts,
        paymentMethod: payment,
      });
      const outcome = runOutcome(going.length, skipped.length);
      await record(db, plan.id, dueAt, outcome, placed.order.id, skipped);
      if (outcome === "partial") {
        await notifyQuietly({
          userId: plan.userId,
          kind: "auto_purchase_left_out",
          params: { plan: words, reference: placed.order.reference },
          link: planLink(plan.id),
          dedupe: `auto:${plan.id}:run:${dueAt.toISOString()}`,
        });
      }
      return outcome;
    } catch (error) {
      if (error instanceof OrderRefused) {
        if (error.reason === "order.outOfStock" && attempt === 0) continue;
        /* Anything else — the basket past a store's cash ceiling, an address
           the order could not take — is a run that did not happen, said with
           the order's own reason. */
        await record(db, plan.id, dueAt, "refused", null, items.map(item => ({ item: item.id, title: item.productTitle, reason: error.reason })));
        await notifyQuietly({ userId: plan.userId, kind: "auto_purchase_not_placed", params: { plan: words }, link: planLink(plan.id), dedupe: `auto:${plan.id}:run:${dueAt.toISOString()}` });
        return "refused";
      }
      throw error;
    } finally {
      /* The cart existed only to carry this run. */
      await db.delete(cartItems).where(eq(cartItems.cartId, cartId));
      await db.delete(carts).where(eq(carts.id, cartId));
    }
  }
  return "refused";
}

/** How many plans there are and how many are due — for an administrator, never a shopper. */
export async function autoPurchaseOverview(now = new Date()) {
  const db = await handle();
  if (!(await autoPurchaseReady(db))) return { ready: false, active: 0, paused: 0, due: 0, lastTick: null as Date | null };
  const [row] = await db
    .select({
      active: sql<number>`count(*) filter (where ${autoPurchases.status} = 'active')::int`,
      paused: sql<number>`count(*) filter (where ${autoPurchases.status} = 'paused')::int`,
      /* `lte`, never the Date in the fragment: postgres.js refuses a Date there. */
      due: sql<number>`count(*) filter (where ${autoPurchases.status} = 'active' and ${lte(autoPurchases.nextRunAt, now)})::int`,
    })
    .from(autoPurchases);
  return { ready: true, active: row?.active ?? 0, paused: row?.paused ?? 0, due: row?.due ?? 0, lastTick: await lastTick() };
}
