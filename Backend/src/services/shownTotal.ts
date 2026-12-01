/**
 * Whether the bag's total has moved since the page showed it.
 *
 * An order reads every price as it is placed, because a cart stores none —
 * and the page a shopper confirms on was drawn from a read made before the
 * press. A seller who raised a price in between had the order placed at a
 * figure nobody had seen. The page sends the total it showed
 * (`cart.total.amount`, what `commerce.cart.get` answered for the lines being
 * checked out), and this asks the same function the same question now: the
 * prices, each store's delivery, the lines' own codes, a member's free
 * delivery, an agreed price that ran out and the tax all move it, and none of
 * the arithmetic is done twice, so the two figures cannot disagree for any
 * reason but a change.
 *
 * It answers only for a bag with something in it to check out. A bag that is
 * gone, or emptied — by an order placed a moment ago, as often as not — is the
 * order's own refusal to make, and says more than "the total changed".
 */
import { toFils } from "../../../Shared/money.js";
import { getCart } from "./catalog.js";

export async function totalMovedSince(cartId: string, skip: readonly string[] | undefined, shown: string): Promise<boolean> {
  const now = await getCart(cartId, skip ?? []);
  if (!now) return false;
  const going = now.chosenCount ?? now.items.reduce((count, item) => count + item.quantity, 0);
  if (going === 0) return false;
  return toFils(now.total.amount) !== toFils(shown);
}
