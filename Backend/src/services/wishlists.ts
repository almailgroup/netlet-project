/**
 * Wishlists: the part that needs a database.
 *
 * The rules are `Shared/commerce/wishlist.ts` and are pure. What is here is
 * the reading and the writing, and one thing that is neither: **which columns
 * each caller is allowed to select**. That is the security property of this
 * whole feature and it is enforced in the queries rather than in the router,
 * for the reason the inventory guards sit next to their queries — a second
 * caller added later skips a check written once at the top.
 *
 * Three rules are written into the queries themselves:
 *
 * **An owner's read never selects `claimedAt` or `claimedBy`.** A list whose
 * owner can watch items go grey tells them what they are getting for their
 * birthday. There is no flag for this and no "unless" — `listMine` and
 * `itemsForOwner` simply do not name those columns.
 *
 * **A public read is scoped by `visibility = 'public'` inside the where
 * clause**, not filtered after. A private list must be indistinguishable from
 * a list that does not exist, and a query that fetches it and then decides is
 * one that eventually returns it.
 *
 * **Nothing about the owner leaves except the name they chose to publish.**
 * No join to `users`. The name is copied onto the list row precisely so that
 * this file never has to reach for that table.
 *
 * Outside `db.ts` for the reason `profile.ts`, `orders.ts` and
 * `recommendations.ts` are: functions inside `db.ts` call its module-local
 * `getDb`, which nothing outside can redirect, so they cannot be tested
 * against a real database.
 */
import { randomBytes } from "node:crypto";
import { and, desc, eq, gte, inArray, isNotNull, isNull, like, lt, or, sql } from "drizzle-orm";
import { outer } from "./sqlRefs.js";
import {
  customerPreferences,
  orderItems,
  savedProducts,
  wishlistGiftGivers,
  wishlistItems,
  wishlists,
} from "../../database/schema.js";
import { getDb } from "./db.js";
import {
  CLAIM_HOLD_DAYS,
  LIST_PREVIEW_PHOTOS,
  MAX_HELD_CLAIMS,
  MAX_ITEMS_PER_LIST,
  MAX_LISTS_PER_SHOPPER,
  claimStateFor,
  cleanGiverName,
  type GiftFrom,
  giverNameProblem,
  type GiverNameProblem,
  type HeldClaim,
  normalisePhone,
  type OwnerListView,
  type PublicListView,
  type Visibility,
} from "../../../Shared/commerce/wishlist.js";

/**
 * Why a write was refused, as a code rather than a sentence.
 *
 * The same shape `refusalFor` uses for orders: the server decides and the page
 * translates, so a refusal reads in Arabic without the server knowing there is
 * an Arabic.
 */
export type WishlistRefusal =
  | "notFound"
  | "tooManyLists"
  | "listFull"
  | "phoneInvalid"
  | "phoneTaken"
  | "alreadyClaimed"
  | GiverNameProblem;

export class WishlistError extends Error {
  constructor(readonly reason: WishlistRefusal) {
    super(reason);
  }
}

/**
 * A token for a URL: 32 URL-safe characters from a real random source.
 *
 * `randomBytes`, not `Math.random`, because this is the only thing standing
 * between a published list and anybody who fancies walking the space — the
 * same argument the cart id makes for not being a serial.
 */
const newToken = () => randomBytes(24).toString("base64url");

async function db() {
  const database = await getDb();
  if (!database) throw new Error("wishlists: no database configured");
  return database;
}

type Database = NonNullable<Awaited<ReturnType<typeof getDb>>>;
type Tx = Parameters<Parameters<Database["transaction"]>[0]>[0];

/* ------------------------------------------------- who it is from (0092) --- */

/* Once the table is found it stays found; while it is missing it is asked
   about again a minute later, not on every read. */
const ASK_AGAIN_MS = 60_000;
let giversPresent = false;
let giversCheckedAt = 0;

/**
 * Has migration 0092 been pasted? Until it is, nobody is offered the choice of
 * a name (`namesOpen`), a claim keeps none and the owner is told nothing —
 * wishlists work as they did. Asked before a write rather than caught after
 * one, because a failed insert inside a transaction aborts the rest of it.
 */
export async function giverNamesReady(database: Database | Tx): Promise<boolean> {
  if (giversPresent) return true;
  if (giversCheckedAt !== 0 && Date.now() - giversCheckedAt < ASK_AGAIN_MS) return false;
  const result = await database.execute<{ ready: boolean }>(
    sql`select to_regclass('public.wishlist_gift_givers') is not null as ready`,
  );
  const rows = Array.isArray(result) ? result : (result as { rows: { ready: boolean }[] }).rows;
  giversPresent = Boolean(rows[0]?.ready);
  giversCheckedAt = Date.now();
  return giversPresent;
}

/** For tests that rename the table away and back. */
export function forgetGiverReadiness(): void {
  giversPresent = false;
  giversCheckedAt = 0;
}

/**
 * Who each delivered gift on a list is from, for its owner and nobody else.
 *
 * Only an item whose giver row names the order that bought it, and only once
 * that order's line for the product has been delivered: until then the owner
 * is told nothing, as before, so the surprise lasts until the gift does. Two
 * plain reads rather than a correlated subquery — the giver rows, then which
 * of their order lines have arrived.
 */
async function giftsFromFor(
  database: Database,
  items: { id: number; productId: string }[],
): Promise<Map<number, GiftFrom>> {
  const found = new Map<number, GiftFrom>();
  if (items.length === 0 || !(await giverNamesReady(database))) return found;
  const givers = await database
    .select({ itemId: wishlistGiftGivers.itemId, giverName: wishlistGiftGivers.giverName, orderId: wishlistGiftGivers.orderId })
    .from(wishlistGiftGivers)
    .where(and(inArray(wishlistGiftGivers.itemId, items.map(item => item.id)), isNotNull(wishlistGiftGivers.orderId)));
  if (givers.length === 0) return found;
  const orderIds = [...new Set(givers.map(giver => giver.orderId as number))];
  const arrived = await database
    .select({ orderId: orderItems.orderId, productId: orderItems.productId })
    .from(orderItems)
    .where(and(inArray(orderItems.orderId, orderIds), isNotNull(orderItems.deliveredAt)));
  const delivered = new Set(arrived.map(line => `${line.orderId}:${line.productId}`));
  const productOf = new Map(items.map(item => [item.id, item.productId]));
  for (const giver of givers) {
    if (delivered.has(`${giver.orderId}:${productOf.get(giver.itemId)}`)) {
      found.set(giver.itemId, { name: giver.giverName });
    }
  }
  return found;
}

/* --------------------------------------------------------- the owner --- */

/** The shopper's own lists. Deliberately carries no claim information. */
export async function listMine(userId: number): Promise<OwnerListView[]> {
  const rows = await (await db())
    .select({
      id: wishlists.id,
      title: wishlists.title,
      visibility: wishlists.visibility,
      updatedAt: wishlists.updatedAt,
      itemCount: sql<number>`(select count(*)::int from ${wishlistItems} where ${wishlistItems.wishlistId} = ${outer(wishlists.id)})`,
    })
    .from(wishlists)
    .where(eq(wishlists.userId, userId))
    .orderBy(wishlists.createdAt, wishlists.id);

  const [phone, previews] = await Promise.all([phoneFor(userId), previewsFor(rows.map(row => row.id))]);

  return rows.map(row => ({
    id: row.id,
    title: row.title,
    visibility: row.visibility,
    itemCount: row.itemCount,
    phone,
    updatedAt: row.updatedAt.toISOString(),
    previewIds: previews.get(row.id) ?? [],
  }));
}

/**
 * Each list's newest products, for the photos on its card — newest first,
 * ties to the later row, at most `LIST_PREVIEW_PHOTOS` a list. One read for
 * every list the shopper has: twelve lists of two hundred is the ceiling, and
 * the ids are all it carries.
 */
async function previewsFor(listIds: number[]): Promise<Map<number, string[]>> {
  const previews = new Map<number, string[]>();
  if (listIds.length === 0) return previews;
  const rows = await (await db())
    .select({ listId: wishlistItems.wishlistId, productId: wishlistItems.productId })
    .from(wishlistItems)
    .where(inArray(wishlistItems.wishlistId, listIds))
    .orderBy(desc(wishlistItems.createdAt), desc(wishlistItems.id));
  for (const row of rows) {
    const ids = previews.get(row.listId) ?? [];
    if (ids.length >= LIST_PREVIEW_PHOTOS || ids.includes(row.productId)) continue;
    ids.push(row.productId);
    previews.set(row.listId, ids);
  }
  return previews;
}

/**
 * The share link for one of the shopper's own lists.
 *
 * Split out from `listMine` rather than included in it, because a token is a
 * capability: it belongs on the screen where somebody asked to share, not in
 * the payload of every page that happens to list their wishlists.
 */
export async function shareTokenFor(userId: number, listId: number): Promise<string | null> {
  const [row] = await (await db())
    .select({ token: wishlists.shareToken, visibility: wishlists.visibility })
    .from(wishlists)
    .where(and(eq(wishlists.id, listId), eq(wishlists.userId, userId)));
  if (!row) throw new WishlistError("notFound");
  return row.visibility === "public" ? row.token : null;
}

/**
 * What the owner sees of one list: the wishes, and nothing about claims — but
 * for a gift that has arrived, who it is from (`giftFrom`: the name the giver
 * chose, or null for "someone"). Never before it is delivered.
 */
export async function itemsForOwner(userId: number, listId: number) {
  const database = await db();
  const [list] = await database
    .select({ id: wishlists.id, title: wishlists.title, visibility: wishlists.visibility, ownerName: wishlists.ownerName })
    .from(wishlists)
    .where(and(eq(wishlists.id, listId), eq(wishlists.userId, userId)));
  if (!list) throw new WishlistError("notFound");

  const items = await database
    .select({
      id: wishlistItems.id,
      productId: wishlistItems.productId,
      note: wishlistItems.note,
      quantity: wishlistItems.quantity,
      // claimedAt and claimedBy are absent on purpose. See the file comment.
    })
    .from(wishlistItems)
    .where(eq(wishlistItems.wishlistId, listId))
    .orderBy(wishlistItems.createdAt, wishlistItems.id);

  const from = await giftsFromFor(database, items);
  return { list, items: items.map(item => ({ ...item, giftFrom: from.get(item.id) ?? null })) };
}

export async function createList(userId: number, title: string, visibility: Visibility = "private"): Promise<number> {
  const database = await db();
  const [{ n }] = await database
    .select({ n: sql<number>`count(*)::int` })
    .from(wishlists)
    .where(eq(wishlists.userId, userId));
  if (n >= MAX_LISTS_PER_SHOPPER) throw new WishlistError("tooManyLists");

  const [row] = await database
    .insert(wishlists)
    .values({ userId, title, visibility, shareToken: newToken() })
    .returning({ id: wishlists.id });
  return row.id;
}

/**
 * Publish, unpublish, rename, or set the name strangers see.
 *
 * **Unpublishing mints a new token**, so a link already pasted into a group
 * chat stops working. Without that, "make this private again" would only stop
 * *new* people finding it by phone number and would leave every existing link
 * live — which is not what anybody means by the word private.
 */
export async function updateList(
  userId: number,
  listId: number,
  patch: { title?: string; visibility?: Visibility; ownerName?: string | null },
): Promise<void> {
  const database = await db();
  const [existing] = await database
    .select({ visibility: wishlists.visibility })
    .from(wishlists)
    .where(and(eq(wishlists.id, listId), eq(wishlists.userId, userId)));
  if (!existing) throw new WishlistError("notFound");

  const goingPrivate = patch.visibility === "private" && existing.visibility === "public";
  const changes = {
    ...(patch.title === undefined ? {} : { title: patch.title }),
    ...(patch.visibility === undefined ? {} : { visibility: patch.visibility }),
    ...(patch.ownerName === undefined ? {} : { ownerName: patch.ownerName }),
    ...(goingPrivate ? { shareToken: newToken() } : {}),
  };
  /* A save that changes nothing writes nothing: Drizzle refuses an empty set. */
  if (Object.keys(changes).length === 0) return;

  const result = await database
    .update(wishlists)
    .set(changes)
    .where(and(eq(wishlists.id, listId), eq(wishlists.userId, userId)))
    .returning({ id: wishlists.id });
  if (result.length === 0) throw new WishlistError("notFound");
}

export async function deleteList(userId: number, listId: number): Promise<void> {
  const result = await (await db())
    .delete(wishlists)
    .where(and(eq(wishlists.id, listId), eq(wishlists.userId, userId)))
    .returning({ id: wishlists.id });
  if (result.length === 0) throw new WishlistError("notFound");
}

/**
 * Put a product on a list.
 *
 * Every write takes the owner's id and joins on it, so a list id typed into a
 * request adds nothing to somebody else's list. That is the same argument the
 * orders router makes about a serial being short enough to guess.
 */
export async function addItem(
  userId: number,
  listId: number,
  item: { productId: string; note?: string | null; quantity?: number },
): Promise<void> {
  const database = await db();
  const [owned] = await database
    .select({ id: wishlists.id })
    .from(wishlists)
    .where(and(eq(wishlists.id, listId), eq(wishlists.userId, userId)));
  if (!owned) throw new WishlistError("notFound");

  const [{ n }] = await database
    .select({ n: sql<number>`count(*)::int` })
    .from(wishlistItems)
    .where(eq(wishlistItems.wishlistId, listId));
  if (n >= MAX_ITEMS_PER_LIST) throw new WishlistError("listFull");

  /*
   * Adding something already on the list updates the note rather than
   * refusing. Somebody pressing the button twice meant to say something about
   * the item the second time, and an error that reads "already on your list"
   * throws away what they typed.
   */
  /*
   * Only the fields the caller actually sent are overwritten. Setting both
   * every time meant saving a note silently reset the quantity to one — an
   * upsert that writes a default over somebody's data is invisible until the
   * field it clobbers grows a control.
   *
   * And when the caller sent neither — a plain "add this to my list" — there
   * is nothing to update, so the row is left alone. `onConflictDoUpdate` with
   * an empty `set` is not a no-op: Drizzle refuses to *build* the statement,
   * which broke every add rather than just the repeat ones. Found by pressing
   * the button in a browser; the tests all happened to send a note.
   */
  const changes = {
    ...(item.note === undefined ? {} : { note: item.note }),
    ...(item.quantity === undefined ? {} : { quantity: item.quantity }),
  };
  const insert = database
    .insert(wishlistItems)
    .values({ wishlistId: listId, productId: item.productId, note: item.note ?? null, quantity: item.quantity ?? 1 });

  await (Object.keys(changes).length === 0
    ? insert.onConflictDoNothing({ target: [wishlistItems.wishlistId, wishlistItems.productId] })
    : insert.onConflictDoUpdate({ target: [wishlistItems.wishlistId, wishlistItems.productId], set: changes }));
}

export async function removeItem(userId: number, listId: number, itemId: number): Promise<void> {
  const database = await db();
  const [owned] = await database
    .select({ id: wishlists.id })
    .from(wishlists)
    .where(and(eq(wishlists.id, listId), eq(wishlists.userId, userId)));
  if (!owned) throw new WishlistError("notFound");

  await database.delete(wishlistItems).where(and(eq(wishlistItems.id, itemId), eq(wishlistItems.wishlistId, listId)));
}

/* ---------------------------------------------------------- the heart --- */

/** The first key of the lock `wishProduct` takes; the shopper's id is the second. */
const WISH_LOCK = 7_301;

/**
 * The heart's "Wishlist" answered: put a product on the shopper's private or
 * public wishlist (on the owner's word — the heart asks Saved items or a
 * wishlist, and which wishlist, before it fills).
 *
 * The list is the shopper's oldest of that kind; with none, one is made under
 * the title the page sends, in the shopper's language. Two quick presses must
 * not make two lists, so the read and the insert sit under a lock on the
 * shopper, the way a placement's capacity does. **It does not go in Saved
 * too**, on the owner's word: "wishlists and saved items are a totally
 * different thing". It used to, because the heart's fill was Saved's; the
 * heart fills now for either (`wishedProductIds`).
 */
export async function wishProduct(
  userId: number,
  productId: string,
  visibility: Visibility,
  titleIfNew: string,
): Promise<{ listId: number; title: string; created: boolean }> {
  return (await db()).transaction(async tx => {
    await tx.execute(sql`select pg_advisory_xact_lock(${WISH_LOCK}, ${userId})`);
    const [found] = await tx
      .select({ id: wishlists.id, title: wishlists.title })
      .from(wishlists)
      .where(and(eq(wishlists.userId, userId), eq(wishlists.visibility, visibility)))
      .orderBy(wishlists.createdAt, wishlists.id)
      .limit(1);

    let list = found;
    let created = false;
    if (!list) {
      const [{ n }] = await tx
        .select({ n: sql<number>`count(*)::int` })
        .from(wishlists)
        .where(eq(wishlists.userId, userId));
      if (n >= MAX_LISTS_PER_SHOPPER) throw new WishlistError("tooManyLists");
      [list] = await tx
        .insert(wishlists)
        .values({ userId, title: titleIfNew, visibility, shareToken: newToken() })
        .returning({ id: wishlists.id, title: wishlists.title });
      created = true;
    }

    const [{ n }] = await tx
      .select({ n: sql<number>`count(*)::int` })
      .from(wishlistItems)
      .where(eq(wishlistItems.wishlistId, list.id));
    const [already] = await tx
      .select({ id: wishlistItems.id })
      .from(wishlistItems)
      .where(and(eq(wishlistItems.wishlistId, list.id), eq(wishlistItems.productId, productId)));
    if (!already && n >= MAX_ITEMS_PER_LIST) throw new WishlistError("listFull");

    await tx
      .insert(wishlistItems)
      .values({ wishlistId: list.id, productId, quantity: 1 })
      .onConflictDoNothing({ target: [wishlistItems.wishlistId, wishlistItems.productId] });
    return { listId: list.id, title: list.title, created };
  });
}

/** Where one item can go from a list: the shopper's list of the other kind, or Saved. */
export type MoveTarget = Visibility | "saved";

/**
 * One item moved off a list, on the owner's word ("I cannot … transfer only
 * one product from public to private or private to public, it forced you to
 * transfer all the list; there is no option to transfer from wishlist to
 * saved"). To a kind of list, it goes on the shopper's oldest list of that
 * kind — made under `titleIfNew` when there is none, the heart's own rule
 * (`wishProduct`), under the same lock so a move and a heart cannot make two
 * lists — keeping its note; to "saved", it goes in Saved items. Either way it
 * comes off this list, in the same transaction, so it is never on both or on
 * neither. A product already on the other list stays there once: the note it
 * has is kept, or this one's where it had none. The row itself moves, so a
 * claim a giver holds on it goes with it; the owner is never shown claims,
 * and moving cannot tell them one exists. Moving to the kind it is already
 * on changes nothing.
 */
export async function moveItem(
  userId: number,
  listId: number,
  itemId: number,
  to: MoveTarget,
  titleIfNew: string,
): Promise<{ to: MoveTarget; listId: number | null; title: string | null; created: boolean }> {
  return (await db()).transaction(async tx => {
    await tx.execute(sql`select pg_advisory_xact_lock(${WISH_LOCK}, ${userId})`);
    const [item] = await tx
      .select({
        id: wishlistItems.id,
        productId: wishlistItems.productId,
        note: wishlistItems.note,
        visibility: wishlists.visibility,
        title: wishlists.title,
      })
      .from(wishlistItems)
      .innerJoin(wishlists, eq(wishlists.id, wishlistItems.wishlistId))
      .where(and(eq(wishlistItems.id, itemId), eq(wishlistItems.wishlistId, listId), eq(wishlists.userId, userId)));
    if (!item) throw new WishlistError("notFound");

    if (to === "saved") {
      await tx
        .insert(savedProducts)
        .values({ userId, productId: item.productId })
        .onConflictDoNothing({ target: [savedProducts.userId, savedProducts.productId] });
      await tx.delete(wishlistItems).where(eq(wishlistItems.id, item.id));
      return { to, listId: null, title: null, created: false };
    }
    if (to === item.visibility) return { to, listId, title: item.title, created: false };

    const [found] = await tx
      .select({ id: wishlists.id, title: wishlists.title })
      .from(wishlists)
      .where(and(eq(wishlists.userId, userId), eq(wishlists.visibility, to)))
      .orderBy(wishlists.createdAt, wishlists.id)
      .limit(1);
    let list = found;
    let created = false;
    if (!list) {
      const [{ n }] = await tx
        .select({ n: sql<number>`count(*)::int` })
        .from(wishlists)
        .where(eq(wishlists.userId, userId));
      if (n >= MAX_LISTS_PER_SHOPPER) throw new WishlistError("tooManyLists");
      [list] = await tx
        .insert(wishlists)
        .values({ userId, title: titleIfNew, visibility: to, shareToken: newToken() })
        .returning({ id: wishlists.id, title: wishlists.title });
      created = true;
    }

    const [already] = await tx
      .select({ id: wishlistItems.id, note: wishlistItems.note })
      .from(wishlistItems)
      .where(and(eq(wishlistItems.wishlistId, list.id), eq(wishlistItems.productId, item.productId)));
    if (already) {
      if (!already.note && item.note) {
        await tx.update(wishlistItems).set({ note: item.note }).where(eq(wishlistItems.id, already.id));
      }
      await tx.delete(wishlistItems).where(eq(wishlistItems.id, item.id));
    } else {
      const [{ n }] = await tx
        .select({ n: sql<number>`count(*)::int` })
        .from(wishlistItems)
        .where(eq(wishlistItems.wishlistId, list.id));
      if (n >= MAX_ITEMS_PER_LIST) throw new WishlistError("listFull");
      await tx.update(wishlistItems).set({ wishlistId: list.id }).where(eq(wishlistItems.id, item.id));
    }
    return { to, listId: list.id, title: list.title, created };
  });
}

/**
 * Every product on any of the shopper's wishlists, once each — what fills a
 * heart beside Saved, now that the two are kept apart.
 */
export async function wishedProductIds(userId: number): Promise<string[]> {
  const rows = await (await db())
    .selectDistinct({ productId: wishlistItems.productId })
    .from(wishlistItems)
    .innerJoin(wishlists, eq(wishlists.id, wishlistItems.wishlistId))
    .where(eq(wishlists.userId, userId))
    .orderBy(wishlistItems.productId);
  return rows.map(row => row.productId);
}

/**
 * A filled heart pressed: out of Saved and off every list of the shopper's,
 * since the heart is how they said they wanted it. Answers how many lists it
 * came off, so the page can say so.
 */
export async function unwishProduct(userId: number, productId: string): Promise<{ lists: number }> {
  return (await db()).transaction(async tx => {
    await tx
      .delete(savedProducts)
      .where(and(eq(savedProducts.userId, userId), eq(savedProducts.productId, productId)));
    const mine = tx.select({ id: wishlists.id }).from(wishlists).where(eq(wishlists.userId, userId));
    const removed = await tx
      .delete(wishlistItems)
      .where(and(eq(wishlistItems.productId, productId), inArray(wishlistItems.wishlistId, mine)))
      .returning({ id: wishlistItems.id });
    return { lists: removed.length };
  });
}

/* ---------------------------------------------------------- the phone --- */

export async function phoneFor(userId: number): Promise<string | null> {
  const [row] = await (await db())
    .select({ phone: customerPreferences.wishlistPhone })
    .from(customerPreferences)
    .where(eq(customerPreferences.userId, userId));
  return row?.phone ?? null;
}

/**
 * Whether a thrown thing is Postgres saying "that already exists".
 *
 * It walks `cause`, because Drizzle wraps the driver's error and the code is
 * not on the object it hands back — which is how the first version of this
 * silently fell through and sent the shopper a `TRPCError` whose message was
 * the entire INSERT statement with its parameters. Ugly, and worse than ugly:
 * a client that can read our SQL from a duplicate phone number has been told
 * more about the schema than a client ever needs.
 */
function isUniqueViolation(error: unknown): boolean {
  for (let step: unknown = error, depth = 0; step && depth < 5; depth++) {
    const code = (step as { code?: unknown }).code;
    if (code === "23505" || code === 23505) return true;
    step = (step as { cause?: unknown }).cause;
  }
  return false;
}

/**
 * Set or clear the number friends and family type.
 *
 * Normalised through the same pure function the lookup uses, so one person is
 * one key however their aunt spelled it.
 *
 * Checked *and* caught. The read is what produces a decent message in the
 * ordinary case; the catch is the actual guarantee, because between the read
 * and the write somebody else can take the number. Relying on the read alone
 * is the classic check-then-act race, and relying on the catch alone worked
 * until Drizzle wrapped the error.
 *
 * It deliberately never says whose number it is. "Already in use" is all a
 * caller needs, and anything more would make this a second way to ask which
 * numbers shop at NetLet.
 */
export async function setPhone(userId: number, raw: string | null): Promise<string | null> {
  const phone = raw === null || raw.trim() === "" ? null : normalisePhone(raw);
  if (raw !== null && raw.trim() !== "" && phone === null) throw new WishlistError("phoneInvalid");

  const database = await db();

  if (phone !== null) {
    const [taken] = await database
      .select({ userId: customerPreferences.userId })
      .from(customerPreferences)
      .where(eq(customerPreferences.wishlistPhone, phone));
    if (taken && taken.userId !== userId) throw new WishlistError("phoneTaken");
  }

  try {
    await database
      .insert(customerPreferences)
      .values({ userId, wishlistPhone: phone })
      .onConflictDoUpdate({ target: customerPreferences.userId, set: { wishlistPhone: phone } });
  } catch (error) {
    if (isUniqueViolation(error)) throw new WishlistError("phoneTaken");
    throw error;
  }
  return phone;
}

/* --------------------------------------------------------- the public --- */

/**
 * Shape a published list for somebody who is not its owner.
 *
 * The single place the public payload is built, so there is one answer to
 * "what does a stranger see" rather than one per call site.
 */
async function publicFrom(
  list: { id: number; title: string; ownerName: string | null; shareToken: string },
  viewerId: number | null,
): Promise<PublicListView> {
  const database = await db();
  const items = await database
    .select({
      id: wishlistItems.id,
      productId: wishlistItems.productId,
      note: wishlistItems.note,
      quantity: wishlistItems.quantity,
      claimedAt: wishlistItems.claimedAt,
      claimedBy: wishlistItems.claimedBy,
      boughtAt: wishlistItems.boughtAt,
    })
    .from(wishlistItems)
    .where(eq(wishlistItems.wishlistId, list.id))
    .orderBy(wishlistItems.createdAt, wishlistItems.id);

  const now = new Date();
  const yours = (item: (typeof items)[number]) =>
    viewerId !== null && item.claimedBy === viewerId && claimStateFor(item, now) === "claimed";

  /* The name a viewer chose for their own claims, and only theirs: the one
     thing about a giver row that is safe to say is what *you* said. */
  const namesOpen = await giverNamesReady(database);
  const mine = items.filter(yours).map(item => item.id);
  const chosen = new Map<number, string | null>();
  if (namesOpen && mine.length > 0) {
    const rows = await database
      .select({ itemId: wishlistGiftGivers.itemId, giverName: wishlistGiftGivers.giverName })
      .from(wishlistGiftGivers)
      .where(inArray(wishlistGiftGivers.itemId, mine));
    for (const row of rows) chosen.set(row.itemId, row.giverName);
  }

  return {
    token: list.shareToken,
    title: list.title,
    ownerName: list.ownerName,
    namesOpen,
    items: items.map(item => ({
      productId: item.productId,
      note: item.note,
      quantity: item.quantity,
      // The state, not the timestamps. A giver has no business knowing when
      // somebody else pressed the button, and `claimedBy` never leaves as an
      // id — only as the one boolean that is a fact about the viewer.
      state: claimStateFor(item, now),
      claimedByYou: yours(item),
      yourName: yours(item) ? chosen.get(item.id) ?? null : null,
    })),
  };
}

/**
 * Every published list belonging to the shopper at this number.
 *
 * Plural because somebody may keep a birthday list and a wedding list, and
 * asking a relative which one they meant is better than picking for them.
 *
 * `visibility = 'public'` is inside the where clause, so an unpublished list
 * is not fetched and then hidden — it is never read. The caller cannot tell a
 * number with no account from a number whose owner publishes nothing, and
 * that is the point: both return an empty array.
 */
export async function publicListsByPhone(rawPhone: string, viewerId: number | null = null): Promise<PublicListView[]> {
  const phone = normalisePhone(rawPhone);
  if (!phone) return [];

  const rows = await (await db())
    .select({
      id: wishlists.id,
      title: wishlists.title,
      ownerName: wishlists.ownerName,
      shareToken: wishlists.shareToken,
    })
    .from(wishlists)
    .innerJoin(customerPreferences, eq(customerPreferences.userId, wishlists.userId))
    .where(and(eq(customerPreferences.wishlistPhone, phone), eq(wishlists.visibility, "public")))
    .orderBy(wishlists.createdAt, wishlists.id);

  return Promise.all(rows.map(row => publicFrom(row, viewerId)));
}

/** The most lists one name search answers with: a name is not unique. */
export const NAME_SEARCH_LIMIT = 20;

/**
 * Published lists by the name their owner shows on them — the owner's word:
 * "search for someone's public wishlist by their phone number or their
 * username". NetLet has no usernames; the name a giver can know is the one a
 * list shows (`ownerName`), set on that list by its owner, and only on a list
 * made public. A list with no name shown is found by its phone number or its
 * link alone.
 *
 * The whole name, or its first word or words ("Noura" finds "Noura
 * Al-Sabah"), compared without case; never a fragment of a word, so "No"
 * finds nobody. At most `NAME_SEARCH_LIMIT`, and the router counts every
 * search against the caller's address, as it does a phone. What comes back is
 * what the phone lookup answers with: the list, its name and its link —
 * nothing about the account behind it.
 */
export async function publicListsByName(rawName: string, viewerId: number | null = null): Promise<PublicListView[]> {
  const name = rawName.normalize("NFC").trim().replace(/\s+/g, " ").toLowerCase();
  if (name.length < 2) return [];
  const escaped = name.replace(/[\\%_]/g, character => `\\${character}`);
  const shown = sql`lower(trim(${wishlists.ownerName}))`;

  const rows = await (await db())
    .select({
      id: wishlists.id,
      title: wishlists.title,
      ownerName: wishlists.ownerName,
      shareToken: wishlists.shareToken,
    })
    .from(wishlists)
    .where(and(
      eq(wishlists.visibility, "public"),
      or(eq(shown, name), like(shown, `${escaped} %`)),
    ))
    .orderBy(wishlists.createdAt, wishlists.id)
    .limit(NAME_SEARCH_LIMIT);

  return Promise.all(rows.map(row => publicFrom(row, viewerId)));
}

/** One published list by its share token, for a pasted link. */
export async function publicListByToken(token: string, viewerId: number | null = null): Promise<PublicListView | null> {
  const [row] = await (await db())
    .select({
      id: wishlists.id,
      title: wishlists.title,
      ownerName: wishlists.ownerName,
      shareToken: wishlists.shareToken,
    })
    .from(wishlists)
    .where(and(eq(wishlists.shareToken, token), eq(wishlists.visibility, "public")));

  return row ? publicFrom(row, viewerId) : null;
}

/**
 * "I am getting this one."
 *
 * The predicate is the whole safety property, and it is the same shape the
 * stock take uses: the condition lives *inside* the write, so two relatives
 * pressing at the same moment cannot both be told they have it. Anything
 * already bought, or claimed and still inside its hold, fails the where clause
 * and the update touches no rows.
 *
 * Reached by token rather than by list id, because the person doing it is
 * usually signed out — the token is the capability, and a claim on a list
 * nobody published is refused for the same reason reading one is.
 *
 * **Who it is from goes with it** (migration 0092): `shownAs` is the name the
 * giver typed to be shown to the owner once the gift arrives, or null to stay
 * anonymous. A giver who is not signed in is always anonymous, whatever was
 * sent — nothing would say the name was theirs — and a name is checked before
 * anything is claimed, so a refused name claims nothing. The giver row is
 * written in the claim's own transaction, so a claim never stands with
 * somebody else's name from an earlier hold on it.
 */
export async function claimItem(
  token: string,
  productId: string,
  byUserId: number | null,
  shownAs: string | null = null,
): Promise<void> {
  const name = byUserId === null || shownAs === null ? null : cleanGiverName(shownAs);
  if (name !== null) {
    const problem = giverNameProblem(name);
    if (problem) throw new WishlistError(problem);
  }

  const database = await db();
  const [list] = await database
    .select({ id: wishlists.id })
    .from(wishlists)
    .where(and(eq(wishlists.shareToken, token), eq(wishlists.visibility, "public")));
  if (!list) throw new WishlistError("notFound");

  const namesOpen = await giverNamesReady(database);
  await database.transaction(async tx => {
    const [claimed] = await claimTheItem(tx, list.id, productId, byUserId);
    if (!claimed) throw new WishlistError("alreadyClaimed");
    if (!namesOpen) return;
    await tx
      .insert(wishlistGiftGivers)
      .values({ itemId: claimed.id, giverName: name, orderId: null })
      .onConflictDoUpdate({ target: wishlistGiftGivers.itemId, set: { giverName: name, orderId: null, updatedAt: new Date() } });
  });
}

/** The claim's write, with its predicate; see `claimItem`. */
function claimTheItem(tx: Tx, listId: number, productId: string, byUserId: number | null) {
  const lapsed = new Date(Date.now() - CLAIM_HOLD_DAYS * 24 * 60 * 60 * 1000);
  return tx
    .update(wishlistItems)
    .set({ claimedAt: new Date(), claimedBy: byUserId })
    .where(
      and(
        eq(wishlistItems.wishlistId, listId),
        eq(wishlistItems.productId, productId),
        isNull(wishlistItems.boughtAt),
        /*
         * Free, or held by a claim that has already lapsed.
         *
         * `lt(column, date)` rather than a raw `sql` fragment. Interpolating a
         * JS Date into a raw fragment skips the column's own mapper and hands
         * the driver an object it cannot bind — postgres.js throws
         * ERR_INVALID_ARG_TYPE on it. PGlite accepted it happily, so the tests
         * were green and every claim failed with a 500 in the browser: the
         * difference between a test database and the real driver, found by
         * pressing the button.
         */
        or(isNull(wishlistItems.claimedAt), lt(wishlistItems.claimedAt, lapsed)),
      ),
    )
    .returning({ id: wishlistItems.id });
}

/**
 * The giver has bought what they claimed.
 *
 * A claim lapses after `CLAIM_HOLD_DAYS` and a purchase never does — and
 * nothing ever wrote the purchase, so a week after an aunt claimed a present
 * and bought it, it read as free again and the next relative bought it too:
 * the one failure claiming exists to prevent. Placing an order marks every
 * item this account holds a claim on for a product in it, a claim that has
 * lapsed included, as long as nobody else has claimed it since.
 *
 * A claim made signed out names nobody, so it is matched by what the device
 * that made it remembers (`heldHere`, see `HeldClaim`): the list's token and
 * the product, and only while that claim still stands, still names nobody,
 * and is for something in this order. It then names this account, so the
 * purchase has a name like any other. Matched only when it is still standing,
 * because a lapsed one may have been taken since by somebody else's device.
 *
 * **And the order is written beside who the gift is from** (migration 0092),
 * which is how the owner's read learns it has arrived: a giver row gains this
 * order's id, and an item bought with no row — claimed before the table, or
 * signed out — gains one with no name, so it reads to the owner as "From
 * someone" once it is delivered.
 */
export async function markClaimsBought(
  database: NonNullable<Awaited<ReturnType<typeof getDb>>>,
  userId: number,
  productIds: string[],
  heldHere: HeldClaim[] = [],
  orderId: number | null = null,
): Promise<void> {
  if (productIds.length === 0) return;
  const now = new Date();
  const bought = await database
    .update(wishlistItems)
    .set({ boughtAt: now })
    .where(and(
      eq(wishlistItems.claimedBy, userId),
      inArray(wishlistItems.productId, productIds),
      isNull(wishlistItems.boughtAt),
    ))
    .returning({ id: wishlistItems.id });

  const inOrder = new Set(productIds);
  const lapsed = new Date(now.getTime() - CLAIM_HOLD_DAYS * 24 * 60 * 60 * 1000);
  for (const held of heldHere.filter(claim => inOrder.has(claim.productId)).slice(0, MAX_HELD_CLAIMS)) {
    const taken = await database
      .update(wishlistItems)
      .set({ boughtAt: now, claimedBy: userId })
      .where(and(
        inArray(wishlistItems.wishlistId, database.select({ id: wishlists.id }).from(wishlists).where(eq(wishlists.shareToken, held.token))),
        eq(wishlistItems.productId, held.productId),
        isNull(wishlistItems.claimedBy),
        isNull(wishlistItems.boughtAt),
        gte(wishlistItems.claimedAt, lapsed),
      ))
      .returning({ id: wishlistItems.id });
    bought.push(...taken);
  }

  if (orderId === null || bought.length === 0 || !(await giverNamesReady(database))) return;
  await database
    .insert(wishlistGiftGivers)
    .values(bought.map(item => ({ itemId: item.id, giverName: null, orderId })))
    .onConflictDoUpdate({ target: wishlistGiftGivers.itemId, set: { orderId, updatedAt: now } });
}

/**
 * Claims made signed out on this device, made the account's own — for an order
 * placed to be paid online (0099), whose presents are marked bought only once
 * the money arrives, by when the device's note of them is not to hand. The
 * claim is held either way; this only says whose it is.
 */
export async function holdClaimsFor(
  database: NonNullable<Awaited<ReturnType<typeof getDb>>>,
  userId: number,
  productIds: string[],
  heldHere: HeldClaim[],
): Promise<void> {
  const inOrder = new Set(productIds);
  const lapsed = new Date(Date.now() - CLAIM_HOLD_DAYS * 24 * 60 * 60 * 1000);
  for (const held of heldHere.filter(claim => inOrder.has(claim.productId)).slice(0, MAX_HELD_CLAIMS)) {
    await database
      .update(wishlistItems)
      .set({ claimedBy: userId })
      .where(and(
        inArray(wishlistItems.wishlistId, database.select({ id: wishlists.id }).from(wishlists).where(eq(wishlists.shareToken, held.token))),
        eq(wishlistItems.productId, held.productId),
        isNull(wishlistItems.claimedBy),
        isNull(wishlistItems.boughtAt),
        gte(wishlistItems.claimedAt, lapsed),
      ));
  }
}

/**
 * Let go of a claim.
 *
 * Only whoever made it, and only while signed in — otherwise a passer-by with
 * the link could free every hold on a list and let the same present be bought
 * three times, which is the exact failure claiming exists to prevent. A giver
 * who claimed while signed out cannot release, and waits out the hold instead;
 * that is the honest cost of not making people register to buy a gift.
 */
export async function releaseClaim(token: string, productId: string, byUserId: number): Promise<void> {
  const database = await db();
  const [list] = await database
    .select({ id: wishlists.id })
    .from(wishlists)
    .where(and(eq(wishlists.shareToken, token), eq(wishlists.visibility, "public")));
  if (!list) throw new WishlistError("notFound");

  /* The name chosen goes with the claim, in the same transaction: an item let
     go of is nobody's gift, and the next giver writes their own. */
  const namesOpen = await giverNamesReady(database);
  await database.transaction(async tx => {
    const released = await tx
      .update(wishlistItems)
      .set({ claimedAt: null, claimedBy: null })
      .where(
        and(
          eq(wishlistItems.wishlistId, list.id),
          eq(wishlistItems.productId, productId),
          eq(wishlistItems.claimedBy, byUserId),
          isNull(wishlistItems.boughtAt),
        ),
      )
      .returning({ id: wishlistItems.id });
    if (!namesOpen || released.length === 0) return;
    await tx.delete(wishlistGiftGivers).where(inArray(wishlistGiftGivers.itemId, released.map(item => item.id)));
  });
}
