/**
 * The portal's search: what it looks for, how many of each it shows, and the
 * page each result opens. Pure, and shared, so the server builds every
 * address and the website and the app only draw what it sends.
 *
 * **It is each desk's own search, asked at once.** A product is found the way
 * the products list finds one, an order the way the orders desk does, and so
 * on — the same words, the same scope — so the search never shows somebody a
 * row their own desk would not, and a press on "See all" lands on a desk that
 * holds what was promised. Which kinds a person searches is what their role
 * opens (`can()`), decided on the server.
 */
import { MAX_SEARCH_TERM } from "../commerce/search.js";
import { can, type Actor, type Capability } from "./permissions.js";

/** What the search looks for, in the order its sections are drawn. */
export const PORTAL_SEARCH_KINDS = ["product", "order", "store", "person", "return", "code"] as const;
export type PortalSearchKind = (typeof PORTAL_SEARCH_KINDS)[number];

/** Fewer letters than this find too much to be worth asking about. */
export const PORTAL_SEARCH_MIN = 2;
/** How many of each kind a section shows; "See all" opens the rest. */
export const PORTAL_SEARCH_PER_KIND = 5;
/** As long as a desk's own search takes. */
export const PORTAL_SEARCH_MAX = MAX_SEARCH_TERM;

/** One thing found. Words are as written; a status is the kind's own value, which each client words. */
export type PortalHit = {
  kind: PortalSearchKind;
  id: number;
  /** The portal page it opens, `/admin/…`, which the website and the app both route. */
  path: string;
  /** A product's or a store's name, an order's number, a person's name, a returned item, a code. */
  title: string;
  /** The Arabic name, where the thing has one. */
  titleAr: string | null;
  /** One line under it, as written: the store, an email, the order's number. */
  detail: string | null;
  photoUrl: string | null;
  /** The kind's own status: a product's, a store's, a desk stage, a return's, a role. */
  status: string | null;
  /** Money in dinars, as the server holds it. */
  amount: string | null;
  /** What it was for, drawn struck: an order whose every item was cancelled or sent back (`deskTotal`). */
  struck: boolean;
  date: Date | null;
};

export type PortalSearchSection = {
  kind: PortalSearchKind;
  /** How many there are in all, of which `hits` are the first. */
  total: number;
  hits: PortalHit[];
  /** The desk with these words in its search. */
  seeAll: string;
};

export type PortalSearchAnswer = { query: string; sections: PortalSearchSection[] };

/**
 * The kinds this person's role opens, in the order they are drawn — the
 * capabilities each desk asks for. The server searches these and no other;
 * the box says them, so nobody is told they can find what they cannot.
 */
export function searchableKinds(actor: Actor): PortalSearchKind[] {
  const own = actor.kind === "vendor" ? actor.vendorId : undefined;
  return PORTAL_SEARCH_KINDS.filter(kind => PORTAL_SEARCH_NEEDS[kind].some(capability => can(actor, capability, own)));
}

/**
 * What each kind's desk asks of whoever opens it — any one of these, for the
 * person's own store where they act for one. Exported to the app, which
 * offers the same kinds in its box.
 */
export const PORTAL_SEARCH_NEEDS: Record<PortalSearchKind, Capability[]> = {
  product: ["product.view"],
  order: ["orders.view"],
  store: ["stores.view"],
  /* Finding an account is the stores' desk and HR's (`listPeople`). */
  person: ["stores.manage", "team.manage"],
  return: ["returns.handle"],
  code: ["promotion.netlet", "promotion.manage"],
};

/** What was typed, as the search reads it: trimmed, inner spaces made one, cut to the desks' length. */
export function portalSearchTerm(typed: string | null | undefined): string {
  const plain = (typed ?? "").replace(/\s+/g, " ").trim();
  return Array.from(plain).slice(0, PORTAL_SEARCH_MAX).join("").trim();
}

/** Whether there is enough typed to ask the server. */
export function asksServer(typed: string | null | undefined): boolean {
  return Array.from(portalSearchTerm(typed)).length >= PORTAL_SEARCH_MIN;
}

function withSearch(path: string, words: string, extra: Record<string, string> = {}): string {
  const query = new URLSearchParams();
  if (words) query.set("q", words);
  for (const [key, value] of Object.entries(extra)) query.set(key, value);
  const tail = query.toString();
  return tail ? `${path}?${tail}` : path;
}

/** The desk each kind's "See all" opens, with the words in its search. */
export function seeAllPath(kind: PortalSearchKind, words: string): string {
  switch (kind) {
    case "product": return withSearch("/admin/products", words);
    case "order": return withSearch("/admin/orders", words);
    case "store": return withSearch("/admin/vendors", words);
    case "person": return withSearch("/admin/people", words);
    case "return": return withSearch("/admin/returns", words);
    case "code": return withSearch("/admin/promotions", words);
  }
}

/**
 * The page one result opens. A product and a store have pages of their own;
 * an order opens on the orders desk searched for its number and opened; a
 * person, a return and a code on their desk searched for the thing itself.
 */
export function hitPath(kind: PortalSearchKind, id: number, key: string): string {
  switch (kind) {
    case "product": return `/admin/products/${id}`;
    case "store": return `/admin/vendors/${id}`;
    case "order": return withSearch("/admin/orders", key, { open: String(id) });
    case "person": return withSearch("/admin/people", key);
    case "return": return withSearch("/admin/returns", key);
    case "code": return withSearch("/admin/promotions", key);
  }
}

/** A person's own words to search their desk for: the address, else the number, else the name. */
export function personKey(person: { email: string | null; phone: string | null; name: string | null }): string {
  return person.email?.trim() || person.phone?.trim() || person.name?.trim() || "";
}
