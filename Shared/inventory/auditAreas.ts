/**
 * Which part of the shop an act on the audit trail belongs to.
 *
 * The trail is one list of everything — a price changed, an administrator
 * signed in, a payout sent — and once a shop is busy, "who changed this
 * store's commission last month" is a needle under hundreds of sign-ins. So
 * the page narrows it by area, and the server filters on the same rule, so
 * the count it says is the count of what is shown.
 *
 * By the act's own prefix, which is how every act is named
 * ("vendor.setCommission", "payout.record"): an act added later lands in its
 * area without a list to keep in step, and the test holds that every act the
 * trail records has an area of its own rather than the fallback.
 */

export const AUDIT_AREAS = ["products", "stores", "orders", "money", "people", "settings"] as const;
export type AuditArea = (typeof AUDIT_AREAS)[number];

const BY_PREFIX: Record<string, AuditArea> = {
  product: "products",
  stock: "products",
  bundle: "products",
  subcategory: "products",
  vendor: "stores",
  commission: "stores",
  order: "orders",
  return: "orders",
  delivery: "orders",
  payout: "money",
  payment: "money",
  affiliate: "money",
  membership: "money",
  ads: "money",
  sponsor: "money",
  user: "people",
  team: "people",
  device: "people",
  admin: "people",
  platform: "settings",
  guide: "settings",
  occasion: "settings",
  homeBanner: "settings",
};

/** The area an act belongs to, or null for one this list does not name. */
export function auditAreaOf(action: string): AuditArea | null {
  const prefix = action.split(".", 1)[0] ?? "";
  return BY_PREFIX[prefix] ?? null;
}

export function isAuditArea(value: unknown): value is AuditArea {
  return typeof value === "string" && (AUDIT_AREAS as readonly string[]).includes(value);
}

/** The prefixes an area is made of, for the server's filter. */
export function prefixesOf(area: AuditArea): string[] {
  return Object.entries(BY_PREFIX).filter(([, value]) => value === area).map(([prefix]) => prefix);
}
