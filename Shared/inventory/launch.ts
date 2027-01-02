/**
 * What is still to do before there is a shop to open, and before a new store
 * has something to sell. Pure: the server reads the facts
 * (`Backend/src/services/launch.ts`) and both portals draw the list.
 *
 * The overview opened on four zeros, an empty chart and "Nothing is waiting"
 * — to somebody who had just been handed a shop with nothing in it, which is
 * the one day a list of what to do first is worth more than any figure.
 *
 * **Every step is read off the data, never ticked by hand**, so it cannot say
 * something is done that is not, and it comes off the page by itself once it
 * all is. **And each is offered only to somebody who can do it**: a step that
 * ends in a refusal is not a step.
 */
import { can, type Actor, type Capability } from "./permissions.js";

export const LAUNCH_STEPS = ["database", "store", "firstProduct", "courier", "banner", "email"] as const;
export const STORE_STEPS = ["addProduct", "goLive", "documents"] as const;
export type LaunchStepKey = (typeof LAUNCH_STEPS)[number] | (typeof STORE_STEPS)[number];

export type LaunchStep = {
  key: LaunchStepKey;
  done: boolean;
  /** The portal page that does it; null for one done outside NetLet, which its note says how. */
  href: string | null;
  /** Done by this person and now somebody else's turn: a product NetLet is checking. */
  waiting: boolean;
};

export type LaunchList = { audience: "netlet" | "store"; steps: LaunchStep[] };

/** What the shop has, for NetLet's own list. */
export type ShopFacts = {
  /** The database holds every table and column this build reads. */
  databaseCurrent: boolean;
  approvedStores: number;
  /** Products a shopper can see: published, in an approved store. */
  onSale: number;
  couriers: number;
  banners: number;
  emailConfigured: boolean;
};

/** What one store has. `documents` is null while its documents cannot be kept yet (0080). */
export type StoreFacts = { products: number; published: number; inReview: number; documents: number | null };

const SHOP_RULES: Record<(typeof LAUNCH_STEPS)[number], { need: Capability; href: string | null; done: (facts: ShopFacts) => boolean }> = {
  database: { need: "platform.configure", href: null, done: facts => facts.databaseCurrent },
  store: { need: "stores.manage", href: "/admin/vendors/new", done: facts => facts.approvedStores > 0 },
  firstProduct: { need: "product.create", href: "/admin/products/new", done: facts => facts.onSale > 0 },
  courier: { need: "delivery.assign", href: "/admin/couriers", done: facts => facts.couriers > 0 },
  banner: { need: "content.manage", href: "/admin/home-banner", done: facts => facts.banners > 0 },
  email: { need: "platform.configure", href: null, done: facts => facts.emailConfigured },
};

/** NetLet's list, for whichever of its people is asking; empty for somebody who can do none of it. */
export function shopSteps(actor: Actor, facts: ShopFacts): LaunchStep[] {
  return LAUNCH_STEPS
    .filter(key => can(actor, SHOP_RULES[key].need))
    .map(key => ({ key, done: SHOP_RULES[key].done(facts), href: SHOP_RULES[key].href, waiting: false }));
}

/** A store's own list. */
export function storeSteps(actor: Actor, vendorId: number, facts: StoreFacts): LaunchStep[] {
  const steps: LaunchStep[] = [];
  if (can(actor, "product.create", vendorId)) {
    steps.push({ key: "addProduct", done: facts.products > 0, href: "/admin/products/new", waiting: false });
    steps.push({ key: "goLive", done: facts.published > 0, href: "/admin/products", waiting: facts.published === 0 && facts.inReview > 0 });
  }
  if (facts.documents !== null && can(actor, "vendor.editProfile", vendorId)) {
    steps.push({ key: "documents", done: facts.documents > 0, href: "/admin/store-documents", waiting: false });
  }
  return steps;
}

/** The step to do next: the first one neither done nor waiting on somebody else. */
export function nextStep(steps: LaunchStep[]): LaunchStep | null {
  return steps.find(step => !step.done && !step.waiting) ?? null;
}

/** Whether there is a list to draw at all. */
export function launchLeft(steps: LaunchStep[]): boolean {
  return steps.some(step => !step.done);
}
