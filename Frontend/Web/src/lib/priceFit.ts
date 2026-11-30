/**
 * How large a headline price is drawn, by how long it is written.
 *
 * The product page's total is 32px, and on a 320px phone its line holds about
 * fourteen characters at that size. "KWD 39.900" is ten; but the total follows
 * the quantity, and a shopper reading prices in another currency reads longer
 * ones — "≈ SAR 14,733.60" for a KWD 1,200 phone is fifteen — so a long total
 * ran past the card's edge and the page scrolled sideways. Each step down
 * fits a few characters more; the line's height is fixed by the caller, so a
 * smaller total moves nothing under it.
 */
export type PriceStep = 0 | 1 | 2 | 3;

/** The longest text each step holds on a 320px phone's line (238px), measured at the page's weight and tracking. */
export const PRICE_STEP_HOLDS = [14, 16, 19] as const;

export function priceStep(text: string): PriceStep {
  // Counted as drawn: a direction mark or a joiner takes no room.
  const length = Array.from(text.replace(/[‎‏؜⁦-⁩]/g, "")).length;
  if (length <= PRICE_STEP_HOLDS[0]) return 0;
  if (length <= PRICE_STEP_HOLDS[1]) return 1;
  if (length <= PRICE_STEP_HOLDS[2]) return 2;
  return 3;
}
