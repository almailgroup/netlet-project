/**
 * A guest's bag joins the account's at sign-in, on the owner's word ("when a
 * guest signs in their cart should be merged with their account's cart").
 *
 * It used to be one or the other: the bag the guest had filled was claimed
 * and the account pointed at it, so whatever the account already held — put
 * in on another device, or before signing out last week — dropped out of
 * sight. Now the guest's lines move into the account's bag, which keeps its
 * id: another device signed in to the account is reading that bag already,
 * and it then sees the merged one rather than a bag left behind.
 *
 * **A bag holds one line per variant** (`cart_items_cart_variant_unique`), so
 * a variant in both is one line: the quantities added, up to the line ceiling
 * (`putLines`' rule for adding the same thing twice), the guest's extras
 * joining it and a warranty plan the guest chose replacing another, Fast if
 * either line chose it, and the account's own code kept over the guest's. A
 * line only the guest had moves whole — its row, so its id, its extras and
 * its code go with it. A day and time the guest chose for a store moves too
 * where the account's bag chose none.
 *
 * **Only a guest's bag is merged**: one that is nobody's yet. A bag that is
 * already this account's (this device's own, from an earlier sign-in) is
 * pointed at as before, and somebody else's is refused, as `claimCart` did.
 *
 * Both bags are locked, the guest's first, so two tabs signing in with one
 * guest bag merge it once: the second finds it gone and reads as "none", and
 * the page then reads back the bag the account has.
 */
import { and, eq, inArray, ne, notInArray, sql } from "drizzle-orm";
import { cartDeliverySlots, cartItemAddons, cartItems, carts, customerPreferences, productAddons } from "../../database/schema.js";
import { MAX_LINE_QUANTITY } from "../../../Shared/commerce/types.js";
import { getDb } from "./db.js";

/** A guest line and the line it is now in the account's bag. */
export type MergedLine = { from: string; to: string };

export type CartArrival =
  /** No such bag. */
  | { kind: "none" }
  /** Somebody else's: the account is not pointed at it. */
  | { kind: "foreign" }
  /** Already this account's: the account points at it. */
  | { kind: "own" }
  /** A guest's, now this account's, the account having no bag of its own. */
  | { kind: "claimed" }
  /** A guest's, merged into the account's bag (`cartId`), and gone. */
  | { kind: "merged"; cartId: string; lines: MergedLine[]; all: string[] };

export async function bringCartToAccount(cartId: string, userId: number): Promise<CartArrival> {
  const db = await getDb();
  if (!db) return { kind: "none" };
  return db.transaction(async tx => {
    const [bag] = await tx.select({ userId: carts.userId }).from(carts).where(eq(carts.id, cartId)).limit(1).for("update");
    if (!bag) return { kind: "none" };
    if (bag.userId === userId) return { kind: "own" };
    if (bag.userId !== null) return { kind: "foreign" };

    const [pointer] = await tx
      .select({ cartId: customerPreferences.cartId })
      .from(customerPreferences)
      .where(eq(customerPreferences.userId, userId))
      .limit(1);
    const accountId = pointer?.cartId && pointer.cartId !== cartId ? pointer.cartId : null;
    const [account] = accountId
      ? await tx.select({ id: carts.id }).from(carts).where(and(eq(carts.id, accountId), eq(carts.userId, userId))).limit(1).for("update")
      : [];
    if (!account) {
      await tx.update(carts).set({ userId, updatedAt: new Date() }).where(eq(carts.id, cartId));
      return { kind: "claimed" };
    }

    const line = {
      id: cartItems.id,
      variantId: cartItems.variantId,
      quantity: cartItems.quantity,
      bundleId: cartItems.bundleId,
      deliveryChoice: cartItems.deliveryChoice,
      discountCodeId: cartItems.discountCodeId,
    };
    const guestLines = await tx.select(line).from(cartItems).where(eq(cartItems.cartId, cartId)).orderBy(cartItems.id);
    const accountLines = await tx.select(line).from(cartItems).where(eq(cartItems.cartId, account.id));
    const byVariant = new Map(accountLines.map(row => [row.variantId, row]));
    const lines: MergedLine[] = [];
    const now = new Date();

    for (const guest of guestLines) {
      const there = byVariant.get(guest.variantId);
      if (!there) {
        await tx.update(cartItems).set({ cartId: account.id, updatedAt: now }).where(eq(cartItems.id, guest.id));
        lines.push({ from: String(guest.id), to: String(guest.id) });
        continue;
      }
      await tx
        .update(cartItems)
        .set({
          quantity: Math.min(there.quantity + guest.quantity, MAX_LINE_QUANTITY),
          /* A bundled line over a plain one marks it bundled; a plain one leaves a set alone. */
          bundleId: guest.bundleId ?? there.bundleId,
          deliveryChoice: guest.deliveryChoice === "fast" ? "fast" : there.deliveryChoice,
          discountCodeId: there.discountCodeId ?? guest.discountCodeId,
          updatedAt: now,
        })
        .where(eq(cartItems.id, there.id));
      const extras = await tx
        .select({ addonId: cartItemAddons.addonId, kind: productAddons.kind })
        .from(cartItemAddons)
        .innerJoin(productAddons, eq(productAddons.id, cartItemAddons.addonId))
        .where(eq(cartItemAddons.cartItemId, guest.id));
      const plan = extras.find(extra => extra.kind === "warranty");
      if (plan) {
        await tx.delete(cartItemAddons).where(and(
          eq(cartItemAddons.cartItemId, there.id),
          ne(cartItemAddons.addonId, plan.addonId),
          inArray(cartItemAddons.addonId, tx.select({ id: productAddons.id }).from(productAddons).where(eq(productAddons.kind, "warranty"))),
        ));
      }
      if (extras.length) {
        await tx.insert(cartItemAddons).values(extras.map(extra => ({ cartItemId: there.id, addonId: extra.addonId }))).onConflictDoNothing();
      }
      lines.push({ from: String(guest.id), to: String(there.id) });
    }

    /* A day and time the guest chose for a store the account's bag has none for
       (0085). Asked about first: a missing table would abort the transaction. */
    const asked = await tx.execute<{ ready: boolean }>(sql`select to_regclass('public.cart_delivery_slots') is not null as ready`);
    const slots = (Array.isArray(asked) ? asked : (asked as { rows: { ready: boolean }[] }).rows)[0];
    if (slots?.ready) {
      const taken = tx.select({ vendorId: cartDeliverySlots.vendorId }).from(cartDeliverySlots).where(eq(cartDeliverySlots.cartId, account.id));
      await tx
        .update(cartDeliverySlots)
        .set({ cartId: account.id })
        .where(and(eq(cartDeliverySlots.cartId, cartId), notInArray(cartDeliverySlots.vendorId, taken)));
    }

    /* What is left of the guest's bag — the lines added into the account's — goes with it. */
    await tx.delete(carts).where(eq(carts.id, cartId));
    await tx.update(carts).set({ updatedAt: now }).where(eq(carts.id, account.id));
    const all = await tx.select({ id: cartItems.id }).from(cartItems).where(eq(cartItems.cartId, account.id)).orderBy(cartItems.id);
    return { kind: "merged", cartId: account.id, lines, all: all.map(row => String(row.id)) };
  });
}
