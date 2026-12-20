/**
 * Who may do what, as a pure function.
 *
 * The requirements are specific about this: a vendor gets access "with specific
 * roles… meaning that they don't have full access to the whole inventory
 * system". Two things follow, and both are enforced here rather than in the
 * UI, because a hidden button is not a permission:
 *
 *   1. **Scope.** A vendor member reaches their own vendor's products and
 *      nothing else. An admin reaches everything.
 *   2. **Rank.** Within a vendor, what a member may do depends on their role —
 *      warehouse staff adjust stock but cannot publish, so nobody who is only
 *      trusted to count boxes can put something in front of customers.
 *
 * Kept pure and in `Shared/` so the server enforces it and the client can ask
 * the same question to decide what to render, without two versions of the
 * answer that can disagree.
 */

import { areasAllow, type TeamSeat } from "./team.js";

export const VENDOR_ROLES = ["staff", "manager", "owner"] as const;
export type VendorRole = (typeof VENDOR_ROLES)[number];

/** Rank order. Higher clears everything a lower rank clears. */
export const RANK: Record<VendorRole, number> = { staff: 0, manager: 1, owner: 2 };

/**
 * One capability an administrator has granted to one account (3.3.9,
 * `staff_grants`): "allowed to set commission", and nothing else that comes
 * with being an administrator. Only what `GRANTABLE` names can be granted.
 */
type Grants = {
  grants?: readonly Capability[];
  /**
   * An administrator's rights, or a granted capability, held back because
   * this request's device is not one the owner authorised
   * (`Shared/auth/adminDevice.ts`). The account can do nothing an ordinary
   * shopper cannot, and still belongs on the admin portal — which is where
   * the device is authorised.
   */
  adminLocked?: true;
  /**
   * Rights held back until the account sets up two-step sign-in
   * (`Shared/auth/twoStep.ts`, migration 0098): an administrator's, a member
   * of NetLet's team's or a granted capability's (`"admin"`), or a store
   * owner's or manager's (`"vendor"`). The account can do nothing a shopper
   * cannot, and still belongs on its portal, which asks for it first.
   */
  twoStepNeeded?: "admin" | "vendor";
};

export type Actor =
  /**
   * A platform administrator. Not scoped to any vendor. `owner` is the shop's
   * owner (`OWNER_EMAIL`), the one account that decides which devices may
   * carry an administrator's rights. `team` is a member of NetLet's team
   * (migration 0090, `Shared/inventory/team.ts`): an administrator whose role
   * opens only some areas of the panel. Without it, a full administrator.
   */
  | { kind: "admin"; userId: number; owner?: true; team?: TeamSeat }
  /** Somebody acting for one vendor, at one rank. */
  | ({ kind: "vendor"; userId: number; vendorId: number; role: VendorRole } & Grants)
  /**
   * Somebody acting for a delivery company (2.2, 3.4.2).
   *
   * The fifth party the requirements name, and the one that had no interface
   * at all. There is no rank: a delivery company's people all do the same job,
   * and inventing `driver`/`dispatcher` would be a permission model nobody
   * asked for. Scope is the whole of it — they reach the parcels assigned to
   * *their* company and nothing else, which the queries enforce the way vendor
   * scope is enforced.
   */
  | ({ kind: "courier"; userId: number; courierId: number } & Grants)
  /** Signed in, but neither — an ordinary shopper, or an employee holding a grant. */
  | ({ kind: "customer"; userId: number } & Grants);

/**
 * Everything the inventory system can be asked to do.
 *
 * Named for the act rather than the table, so the answer to "may I?" does not
 * change when the storage does.
 */
export type Capability =
  /* The portal's overview, whose tiles are each drawn by their own capability.
     Every store rank and every area of NetLet's team reaches it; a delivery
     company's people, whose portal is their board, do not. */
  | "portal.home"
  | "product.view"
  | "product.create"
  | "product.edit"
  | "product.publish"
  | "product.delete"
  | "stock.adjust"
  /*
   * Quoting one shopper a special price, and reading the requests for one.
   * They are a single capability rather than a view and an answer, because a
   * rank that may read the inbox and not reply is a rank that watches requests
   * expire. `manager` rather than `staff`: this is a pricing decision, and
   * `staff` moves stock.
   */
  | "offer.answer"
  /*
   * A store's own discount codes, for its store or its products (migration
   * 0074, on the owner's word: "owners and managers"). A pricing decision,
   * so `manager`, like answering a price request; the code is paid for out of
   * the store's own earnings, and NetLet's codes stay NetLet's.
   */
  | "promotion.manage"
  /*
   * Returns (3.2.8). `manager`: answering a request a rule could not decide,
   * and saying what came back and whether it goes on the shelf, are decisions
   * about money and stock together, which is a manager's.
   */
  | "returns.handle"
  /*
   * The order desk: reading a store's orders, and moving its lines (packed,
   * shipped, cancelled) and recording the cash. `staff`, as reading the
   * products and moving stock were, which is what they were guarded by
   * before NetLet's team needed the desk apart from the shelf.
   */
  | "orders.view"
  | "orders.manage"
  | "vendor.viewMembers"
  | "vendor.manageMembers"
  | "vendor.editProfile"
  /*
   * Which ways the store's shoppers may pay (`Shared/commerce/storePayments.ts`),
   * on the owner's word: its owner and its managers, since it decides who
   * can buy and is not the payout account an owner alone edits.
   */
  | "vendor.payments"
  /*
   * Dispatch (2.2, 3.4.2). `view` is the board; `move` is "collected" and
   * "handed over", the two things a delivery company actually witnesses.
   * Assigning a parcel to a company is admin-only and listed below — a courier
   * who could assign would be helping themselves to a rival's work.
   */
  | "delivery.view"
  | "delivery.move"
  /* Admin-only. Listed here so an attempt is answered rather than unhandled. */
  | "delivery.assign"
  /*
   * Damage in transit (3.4.2). Filing is the seller's — whoever packs the
   * parcels is who hears about a broken one first, so `staff` reaches it.
   * Deciding is NetLet's alone: a claim is money one company owes another,
   * and neither of them gets to rule on it.
   */
  | "delivery.fileClaim"
  | "delivery.decideClaims"
  | "vendor.setCommission"
  | "vendor.approve"
  | "product.review"
  /* Moving a product to another store. Admin-only: a store that could take a
     product from another — or hand its own away — would be moving stock,
     reviews and sales history between two companies' books. */
  | "product.reassign"
  /*
   * NetLet-wide reads and desks, each its own so a role on NetLet's team can
   * open one without the rest (`Shared/inventory/team.ts`). They were one
   * `platform.viewAll`, which opened the finance panel, every store, the audit
   * trail and fraud watch together.
   */
  /* The finance panel, invoices, and payouts across every store. */
  | "finance.view"
  /* The stores: the list and a store's page. */
  | "stores.view"
  /* Opening stores, deciding applications and their papers, adding a store's people. */
  | "stores.manage"
  /* The audit trail and what the sellers changed. */
  | "audit.view"
  /* Fraud watch, and the reviews waiting for a person. */
  | "fraud.view"
  /* NetLet's own discount codes and gift cards, beside the stores'. */
  | "promotion.netlet"
  /* Bundles NetLet puts together across stores. */
  | "bundles.netlet"
  /* NetLet's words and pictures on the shop: guides, occasions, subcategory pictures. */
  | "content.manage"
  /* Approving paid placements and sponsored requests. */
  | "ads.review"
  /* NetLet's team: who is on it and with which role (HR). */
  | "team.manage"
  /*
   * A full administrator's alone, and in no area of the team: making somebody
   * a full administrator, changing what a team role opens, and granting one
   * capability on its own (`GRANTABLE`). Nobody on the team can reach it, so
   * nobody can give themselves more than their role.
   */
  | "platform.manageUsers"
  /* The feature switchboard (2.3). Turning a feature off for every store and
     every shopper at once is NetLet's decision about NetLet. */
  | "platform.configure"
  /* Which devices may carry an administrator's rights (`Shared/auth/adminDevice.ts`):
     the shop's owner alone, on the owner's word — not every administrator. */
  | "platform.devices"
  /* Approving affiliates and setting their rate (3.7): money NetLet pays out
     of its own cut, so it sits with commission, outside any vendor rank. */
  | "affiliate.manage"
  /*
   * Payouts (3.3.21). Reading a store's own is a manager's — it is the money
   * the store runs on — while recording that money was sent is NetLet's
   * alone: a seller who could mark their own payout paid would be telling
   * the ledger they had been paid.
   */
  | "payouts.view"
  | "payouts.record"
  /*
   * Booking a paid placement (3.3.15). `owner`, like the payout IBAN: the fee
   * comes off what NetLet pays the store, so this spends the store's money,
   * and a manager running the catalogue is not who decides that. Cancelling
   * is the same capability — whoever may commit the money may stop spending
   * it. An administrator reaches every store's, to take one down.
   */
  | "ads.book"
  /*
   * Answering shoppers on NetLet's own behalf (3.5.1). Admin-only: this is the
   * shop speaking, and a seller is a party to many of these conversations.
   */
  | "support.answer"
  /*
   * Sending stock to NetLet to hold (4.2). `manager`, like running the
   * catalogue: it decides where the store's goods are sold from.
   */
  | "fulfilment.send"
  /*
   * Running a NetLet fulfilment centre — counting stock in, picking, packing,
   * sending it back. Admin-only: it is NetLet's warehouse, and a seller whose
   * "received 50" moved stock would be counting their own shelf in a building
   * they are not standing in.
   */
  | "fulfilment.operate"
  /*
   * Granting and ending NetLet memberships (4.1), and setting the programme's
   * terms. Admin-only: a membership is NetLet spending its own money on
   * somebody's delivery.
   */
  | "membership.manage";

/** The lowest vendor rank that clears each capability. */
export const NEEDS: Partial<Record<Capability, VendorRole>> = {
  "portal.home": "staff",
  "product.view": "staff",
  "orders.view": "staff",
  "orders.manage": "staff",
  "stock.adjust": "staff",
  "vendor.viewMembers": "staff",
  "delivery.fileClaim": "staff",
  "returns.handle": "manager",
  "product.create": "manager",
  "product.edit": "manager",
  "product.publish": "manager",
  "product.delete": "manager",
  "offer.answer": "manager",
  "promotion.manage": "manager",
  "payouts.view": "manager",
  "vendor.payments": "manager",
  "vendor.editProfile": "owner",
  "vendor.manageMembers": "owner",
  "ads.book": "owner",
  "fulfilment.send": "manager",
};

/**
 * Capabilities no vendor rank can reach, at any level.
 *
 * Commission is the load-bearing one: the requirements say rates are "entirely
 * outside the vendor's control", so an owner is deliberately not enough. It is
 * absent from NEEDS, and this list says so out loud rather than leaving it to
 * be inferred from an omission.
 */
export const ADMIN_ONLY: Capability[] = [
  /* Who carries a parcel is NetLet's arrangement with a company, not a
     decision either the seller or the driver gets to make. */
  "delivery.assign",
  "delivery.decideClaims",
  "vendor.setCommission",
  "vendor.approve",
  "product.review",
  "product.reassign",
  "finance.view",
  "stores.view",
  "stores.manage",
  "audit.view",
  "fraud.view",
  "promotion.netlet",
  "bundles.netlet",
  "content.manage",
  "ads.review",
  "team.manage",
  // Who reaches the admin panel is decided by people who are already in it.
  // A vendor owner runs their own team — `vendor.manageMembers` — and that is
  // a different question from who is an administrator of NetLet.
  "platform.manageUsers",
  "platform.configure",
  "platform.devices",
  "affiliate.manage",
  "payouts.record",
  "support.answer",
  "fulfilment.operate",
  "membership.manage",
];

/**
 * May this actor do this, to this vendor's things?
 *
 * `vendorId` is the vendor the action touches. Leaving it out asks whether the
 * actor could do it to anything at all, which is how a UI decides whether to
 * show a control before a specific product is in hand.
 */
/** All a delivery company's people may do: see their board and move its parcels. */
export const COURIER_CAPABILITIES: Capability[] = ["delivery.view", "delivery.move"];

/**
 * What an administrator may grant to one account on its own (3.3.9). Setting
 * commission is the one the document names — "only the admin, or an employee
 * specifically authorised to do so" — and the audit row then names the
 * administrator who granted it. Everything else stays with administrators.
 */
export const GRANTABLE: Capability[] = ["vendor.setCommission"];

/** An administrator's rights, or a grant, held back on this request's device (`Shared/auth/adminDevice.ts`). */
export function adminHeldBack(actor: Actor | null | undefined): boolean {
  return Boolean(actor && actor.kind !== "admin" && (actor.adminLocked || actor.twoStepNeeded === "admin"));
}

/** Rights held back until two-step sign-in is set up, and whose they are. */
export function twoStepHeldBack(actor: Actor | null | undefined): "admin" | "vendor" | null {
  return actor && actor.kind !== "admin" && actor.twoStepNeeded ? actor.twoStepNeeded : null;
}

export function can(actor: Actor, capability: Capability, vendorId?: number): boolean {
  /* Which devices carry an administrator's rights is the owner's alone. */
  if (capability === "platform.devices") return actor.kind === "admin" && actor.owner === true && !actor.team;
  /* A full administrator may do anything; a member of NetLet's team what
     their role's areas open, across every store like the administrator's. */
  if (actor.kind === "admin") return actor.team ? areasAllow(actor.team.areas, capability) : true;
  /* A granted capability is platform-wide, like the administrator's it is cut from. */
  if (actor.grants?.includes(capability) && GRANTABLE.includes(capability)) return true;
  if (actor.kind === "customer") return false;
  /*
   * A delivery company reaches dispatch and nothing else — not a product, not
   * a price, not another company's board. *Which* parcels is scoped inside the
   * queries by `actor.courierId`, exactly as a vendor's rows are: a check up
   * here would be one a second caller could skip.
   */
  if (actor.kind === "courier") return COURIER_CAPABILITIES.includes(capability);
  if (ADMIN_ONLY.includes(capability)) return false;

  // Scope first: rank inside another vendor means nothing here.
  if (vendorId !== undefined && vendorId !== actor.vendorId) return false;

  const needed = NEEDS[capability];
  if (!needed) return false;
  return RANK[actor.role] >= RANK[needed];
}

/**
 * The same question, as a throw.
 *
 * Routers want the guard to end the request rather than return a boolean they
 * might forget to check — the failure mode of `can()` used as a statement is
 * silent and total.
 */
export function assertCan(actor: Actor, capability: Capability, vendorId?: number): void {
  if (!can(actor, capability, vendorId)) {
    throw new Error(`FORBIDDEN:${capability}`);
  }
}

/** A member of NetLet's team rather than a full administrator. */
export function onTeam(actor: Actor | null | undefined): actor is Extract<Actor, { kind: "admin" }> & { team: TeamSeat } {
  return Boolean(actor && actor.kind === "admin" && actor.team);
}

/** A full administrator: an administrator whose rights no team role narrows. */
export function fullAdmin(actor: Actor | null | undefined): boolean {
  return Boolean(actor && actor.kind === "admin" && !actor.team);
}

/** Vendor ids this actor may read, or "all" for an admin. */
export function readableVendors(actor: Actor): number[] | "all" {
  if (actor.kind === "admin") return "all";
  if (actor.kind === "vendor") return [actor.vendorId];
  return [];
}

/**
 * The delivery company whose parcels this actor may read, or "all".
 *
 * The mirror of `readableVendors`, and what the dispatch queries scope on.
 * Anybody else gets an empty list rather than a throw, so a page that asks
 * before checking gets nothing rather than an error.
 */
export function readableCouriers(actor: Actor): number[] | "all" {
  if (actor.kind === "admin") return "all";
  if (actor.kind === "courier") return [actor.courierId];
  return [];
}
