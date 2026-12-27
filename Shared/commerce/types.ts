import type { SizeChart } from "./sizeGuide.js";
import type { Measure } from "./units.js";
import type { DeliverySpeed } from "./deliverySpeed.js";
import type { OnlineMethod } from "./onlinePayment.js";
import type { StoreMethod } from "./storePayments.js";
/**
 * Backend-agnostic commerce types.
 *
 * These shapes are the ONLY thing the frontend imports for commerce data, and
 * they expose nothing about the store behind them — no row ids typed as
 * numbers, no table names, no status enums. `Shared/commerce/fromInventory.ts`
 * is what turns NetLet's own inventory rows into them; a different store
 * would mean a different mapper and no change here.
 *
 * Keep `Money.amount` as a `string` — it mirrors what every commerce backend
 * returns and avoids float-precision risk on totals. The UI converts to a
 * number only when calling `Intl.NumberFormat`.
 */

/**
 * The most of one thing a single cart line holds. The stepper stops here and
 * so does the server, which used to add to a line without limit: pressing Add
 * on a product already in the bag added another 99 every time.
 */
export const MAX_LINE_QUANTITY = 99;

/**
 * The most products one `commerce.products.byIds` read names: a wishlist's
 * ceiling (`MAX_ITEMS_PER_LIST`), and more saved hearts than a page shows.
 */
export const MAX_PRODUCTS_BY_ID = 200;

export type Money = {
  amount: string; // decimal string, e.g. "385.00"
  currencyCode: string; // ISO 4217, e.g. "USD"
};

export type Image = {
  url: string;
  altText: string | null;
  width?: number;
  height?: number;
};

/**
 * One item in a product's gallery: a photograph, or a video beside them.
 *
 * `posterUrl` is the still shown before a video plays and in the thumbnail
 * strip. Null is ordinary — a vendor may have the clip and no poster — and the
 * player then shows its own first frame rather than the product refusing to
 * render.
 */
export type ProductMedia = Image & {
  kind: "image" | "video";
  posterUrl: string | null;
};

export type ProductOption = {
  name: string; // e.g. "Size"
  values: string[]; // e.g. ["Small", "Medium", "Large"]
};

export type SelectedOption = {
  name: string;
  value: string;
};

export type ProductVariant = {
  /** Opaque variant identifier — pass back to addItem / cart mutations as-is. */
  id: string;
  /**
   * Human label such as "Medium / Charcoal". A product with nothing to choose
   * gets DEFAULT_VARIANT_TITLE, which the UI hides rather than prints.
   */
  title: string;
  /** Merchant stock-keeping code. Null when the store leaves it blank. */
  sku: string | null;
  price: Money;
  compareAtPrice: Money | null;
  /**
   * What a member pays (4.1), when the seller set one below the shelf and the
   * store may advertise a saving. Shown only to a member: a price somebody is
   * told about and cannot have is not one to show them.
   */
  memberPrice?: Money | null;
  /**
   * Whether this can be bought at all, from either pool.
   *
   * True for a variant with nothing on the shelf but a pre-order allowance
   * behind it — the buy button works, it just promises a later parcel. What
   * kind of promise is `preorder`.
   */
  availableForSale: boolean;
  /**
   * Non-null exactly when buying this is a pre-order rather than a purchase
   * off the shelf. `releaseAt` is an ISO date, or null when the vendor has
   * committed to no date — which is also what a date that has already passed
   * becomes, because a stale date reads as a shop that stopped paying
   * attention. See `Shared/commerce/preorder.ts`.
   */
  preorder: { releaseAt: string | null } | null;
  /** The most that may be taken in one line. The two pools do not add up. */
  maxQuantity: number;
  /**
   * What this variant is sold in, when it is not simply counted.
   *
   * `{ unit: "each", stepAmount: 1 }` for every product in the shop today, so
   * a page that ignores this keeps working. `{ unit: "g", stepAmount: 250 }`
   * is a quarter-kilo step — `price` is then the price of one step and
   * `unitPrice` derives the per-kilo figure a shopper compares on.
   */
  measure: Measure;
  /** Flat list of selected options — sized for variant pickers. */
  selectedOptions: SelectedOption[];
};

export type ProductAttribute = {
  namespace: string;
  key: string;
  label: string;
  value: string;
};

/**
 * An optional extra a seller offers with a product (3.1.2).
 *
 * On the product rather than the variant: a fitting is the same visit
 * whichever colour was picked.
 */
export type ProductAddon = {
  id: string;
  kind: string;
  /** The name in the reader's language — the seller's words or the default — a plan's length in it. */
  label: string;
  price: Money;
  /** A warranty plan's length in months; null for any other kind. */
  warrantyMonths?: number | null;
};

export type Product = {
  id: string;
  /** URL-friendly slug used as the route param on PDP. */
  handle: string;
  title: string;
  description: string;
  descriptionHtml: string;
  /**
   * The department the shop files it under, by its catalogue name. Null for a
   * product in no department — and for one in a department the shop does not
   * show (Grocery, kept for NetLet Groceries), which is on sale under none.
   */
  productType: string | null;
  /**
   * The slug of the NetLet department whose specification rows its own
   * follow — its department's, shown or not — so a grocery product's rows
   * keep their labels and units in both languages with no department named.
   * Optional because a demo catalogue and a cart line's snapshot carry none;
   * `productType` answers then.
   */
  specsFrom?: string | null;
  vendor: string | null;
  /**
   * The store's public address (`/stores/<slug>`), so "Sold by" can go there.
   * Optional because a demo catalogue and a cart line's snapshot carry none.
   */
  vendorSlug?: string | null;
  /**
   * Every way the store lets its shoppers pay, in the shop's order
   * (`Shared/commerce/storePayments.ts`): drawn under the price. Optional
   * because a demo catalogue and a cart line's snapshot carry none.
   */
  payments?: StoreMethod[];
  /**
   * Trust badges the vendor has been awarded, as plain keys the client
   * translates. They are here rather than on a vendor object because the
   * storefront never loads a vendor — it loads products, and this is the one
   * place a shopper is told who they are buying from.
   */
  vendorBadges: string[];
  tags: string[];
  /**
   * When the listing was last changed, which is what "Newest first" and New
   * arrivals are sorted by. Optional because a demo catalogue and a cart
   * line's snapshot carry none.
   */
  updatedAt?: string;
  /**
   * Spec rows and the review score, from `products.attributes`. The
   * "reviews"/"rating" namespace is the score; anything else is a spec row.
   */
  attributes: ProductAttribute[];
  /**
   * The product's own visible reviews, measured on the read: their average
   * to one decimal and how many. Null with none. A card's stars are this
   * first (`productStars`) and a score the listing carries only without it.
   * Optional because a demo catalogue and a cart line's snapshot carry none.
   */
  reviewSummary?: { average: number; count: number } | null;
  /**
   * Which of its department's subcategories the product is in, by slug
   * (`subcategoryFor`: the seller's "Type", else its words), worked out on
   * the server from both titles. Null outside a department or matching none.
   */
  subcategory?: string | null;
  /**
   * What the product answers each of its subcategory's filters with, by the
   * filter's key (`productFacts.ts`): the seller's rows and options, else its
   * name and the opening of its description. Carried by a subcategory's own
   * shelf, where the filters are, and by nothing else. For the filters alone,
   * and never shown as something the seller said.
   */
  facts?: Record<string, string[]>;
  /**
   * The photographs, and only the photographs.
   *
   * Every card, rail, thumbnail and saved-item tile reads this, and each of
   * them wants a still picture: a card that renders a video is a rail that
   * cannot be scanned. Derived from `media` rather than stored separately, so
   * the rule holds by construction instead of by everybody remembering it.
   */
  images: Image[];
  /**
   * The gallery in the order the vendor arranged it, video included.
   *
   * The product page reads this. Nothing else needs to, which is why `images`
   * stays rather than every consumer learning to filter.
   */
  media: ProductMedia[];
  /** Min / max across all variants — useful for "from $X" pricing. */
  priceRange: { min: Money; max: Money };
  /** Available option dimensions (e.g. Size, Color) for the variant picker. */
  options: ProductOption[];
  variants: ProductVariant[];
  /**
   * How soon the seller says this ships, as a band (3.2.5).
   *
   * Already resolved — the product's own answer over its store's — so no page
   * has to know the override rule, and null means the seller has said nothing
   * rather than "slow". The band is the seller's statement, not a computed
   * guarantee: NetLet has no carrier integration to compute one from.
   */
  deliverySpeed: DeliverySpeed | null;
  /**
   * Who the seller ships with (3.4.13), as they typed it.
   *
   * Shown and attributed, and it claims nothing about tracking — NetLet
   * integrates with no carrier, and a name beside a live-tracking promise the
   * shop cannot keep would be worse than no name.
   */
  deliveryProvider: string | null;
  /**
   * Optional extras the seller offers with this product (3.1.2) — installation,
   * an extended warranty. Empty for nearly everything, which is why it is a
   * list rather than two nullable fields.
   */
  addons: ProductAddon[];
  /**
   * The seller's size chart (3.1.20), or null. The shopper's fit is worked out
   * against it in their own browser — no measurement of anybody is sent
   * anywhere — so the chart is all the page needs.
   */
  sizeChart: SizeChart | null;
  /**
   * Subscribe & Save (3.1.19): null when the store does not offer standing
   * orders, otherwise what a subscriber saves now, in percent. Already zero
   * when the store's discount permit is not valid — a saving is an advertised
   * discount — so no page has to know that rule.
   */
  subscription: { savingPercent: number } | null;
};

export type Collection = {
  id: string;
  handle: string;
  title: string;
  description: string;
  image: Image | null;
};

export type CartItem = {
  /** Cart-line identifier — required for update/remove. */
  lineId: string;
  /**
   * Chosen for this checkout (`cartChoice.ts`): the totals, the delivery and
   * the order are of the chosen lines alone. Absent from a bag read before
   * the choice existed, and from the demo's, which is then all chosen.
   */
  chosen?: boolean;
  /** The set this line was added as (3.3.11), so a choice moves it whole. */
  bundleId?: string | null;
  variantId: string;
  /**
   * The storefront product this line is of — the id Saved and the wishlists
   * keep — so the bag can move a line to either. Absent from a bag read
   * before it was sent, which then offers neither.
   */
  productId?: string;
  productHandle: string;
  productTitle: string;
  /** The seller's Arabic title, when they wrote one; the page picks (`lineTitle`). */
  productTitleAr?: string | null;
  variantTitle: string;
  image: Image | null;
  unitPrice: Money;
  /**
   * The shelf price, when this shopper is paying less than it because the
   * seller agreed a special price with them (requirement 3.1.13). Null the
   * rest of the time, which is nearly always.
   *
   * Deliberately not `compareAtPrice`: that field drives the public
   * strikethrough and the `−27%` badge, which are an advertised claim and need
   * a Ministry of Commerce permit. This is a private answer to one shopper who
   * asked, and it is shown as what it is.
   */
  agreedFrom?: Money | null;
  /**
   * Which reduction set `unitPrice` when `agreedFrom` is shown: an agreed
   * price, a subscriber's saving or a member's price (4.1). Words for the line
   * beside the struck figure, so a member is told why it is lower.
   */
  priceReason?: "agreed" | "subscriber" | "member" | null;
  /**
   * The agreed price was one the store sent to this cart unasked (on the
   * owner's word), rather than an answer to the shopper's own request: the
   * line reads "Your price from the store". A flag beside `priceReason`
   * rather than a fourth reason, so an app built before it still reads the
   * bag.
   */
  agreedByStore?: boolean;
  quantity: number;
  /**
   * The most of this variant there is to sell — the shelf, or for a pre-order
   * the seller's promise, the larger pool (`maxQuantityFor`), held to the line
   * ceiling. The bag's steppers stop there, and a bag asking for more than it
   * says so before checkout (`lineCeiling`, `shortLines`). Absent from a bag
   * read before it was sent.
   */
  maxQuantity?: number;
  /**
   * The optional extras this line carries (3.1.2) — a fitting, an extended
   * warranty. Priced from the catalog on every read, like everything else in a
   * basket: `cart_item_addons` stores which, never what they cost.
   */
  addons?: { id: string; label: string; labelAr?: string | null; kind: string; price: Money; warrantyMonths?: number | null }[];
  /** Those extras across the whole line. Included in `lineTotal`. */
  addonsTotal?: Money | null;
  /**
   * The bundle this line is priced as part of (3.3.11), when one is.
   *
   * A name rather than a figure: the price is already `unitPrice`, and this is
   * so a shopper can see which set made it lower.
   */
  bundleName?: string | null;
  /**
   * The saved address this line is going to (3.2.6), when it is not going
   * wherever the rest of the order goes.
   *
   * Null is the default rather than the unknown, so a shopper who never opens
   * the control — and a guest, who has no book to keep an address in — sees
   * nothing about destinations at all.
   */
  destination?: { id: number; label: string } | null;
  /**
   * The trip this line takes (3.2.5) — regular unless the shopper chose fast
   * — and what fast costs from its store, when the store offers it at all.
   * Absent on a bag from before the choice existed, which rides regular.
   */
  deliveryChoice?: "regular" | "fast";
  fastDelivery?: { fee: Money; speed: string | null } | null;
  /**
   * The seller's band for this line's regular trip (`speedForLine`), so
   * checkout can say when each parcel arrives. Null when the seller has said
   * nothing — NetLet does not promise for them — or when the line will be a
   * pre-order, whose promise is its release date.
   */
  deliverySpeed?: string | null;
  /**
   * The store selling this line, so the bag can draw each store's lines
   * together with that store's own delivery beside them. Absent from a bag
   * the demo build invents, which is then drawn as one list. The id is null
   * only on a line the bag draws before the server has answered for it.
   */
  vendor?: { id: number | null; name: string; nameAr: string | null; slug: string } | null;
  /** What the line is worth before its own code: the goods and the extras. */
  lineTotal: Money;
  /**
   * The line's own discount code (migration 0074) — a store's or a product's,
   * typed on this line at checkout — and what it takes off this line alone.
   * Judged again on every read, like the price, so it follows the quantity.
   */
  code?: { code: string; amount: Money; fundedBy: "netlet" | "store" } | null;
  /** A code on this line that no longer takes anything off, and why (a message key). */
  codeProblem?: { code: string; reason: string } | null;
  /**
   * What the variant is sold in, so the bag can read "1.5 kg" beside a
   * quantity of 6. `{ unit: "each", stepAmount: 1 }` for everything counted,
   * which is every line in the shop today.
   */
  measure: Measure;
};

/** One parcel's delivery charge on this basket (3.2.4, and 3.2.6 for the door). */
export type CartDeliveryLine = {
  vendorId: number | null;
  vendorName: string;
  /** The store's Arabic name, when it has one; the page picks (`storeName`). */
  vendorNameAr?: string | null;
  /**
   * Which door this parcel is for, when the basket is going to more than one.
   *
   * A parcel is a seller *and* a destination, so one seller asked for two
   * doors appears twice — and a row that did not say which would read as a
   * duplicate charge rather than as a second journey.
   */
  destinationLabel?: string | null;
  /** `fast` on a fast parcel (3.2.5), which is charged its own fee. */
  choice?: "regular" | "fast";
  /** What is in this parcel, which is what the threshold measures. */
  goods: Money;
  fee: Money;
  free: boolean;
  /**
   * What to add *at this seller* to stop paying, while that is still a nudge.
   * Null once cleared, and null when they have no threshold at all.
   */
  toFree: Money | null;
};

export type Cart = {
  id: string;
  /** Where checkout lives. A NetLet path, not an external host. */
  checkoutUrl: string;
  items: CartItem[];
  /** Every unit in the bag, chosen or not — the header's count. */
  itemCount: number;
  /**
   * The units chosen for this checkout (`cartChoice.ts`); `subtotal`,
   * `delivery`, `cod`, `codeDiscount` and `total` are all of these alone.
   * Absent from a bag read before the choice existed: everything is chosen.
   */
  chosenCount?: number;
  subtotal: Money;
  /**
   * Delivery, per seller and summed.
   *
   * Per seller because a basket from three shops is three parcels, and one
   * averaged figure hides which seller is expensive. The shopper sees each.
   */
  delivery: {
    perVendor: CartDeliveryLine[];
    total: Money;
    /** What a member's free delivery took off this basket (4.1). Null for everybody else. */
    memberWaived?: Money | null;
    /** Whether a member's free delivery covers every trip on this bag, fast included (4.1). */
    memberFree?: boolean;
  };
  /**
   * The addresses this shopper could send a line to (3.2.6).
   *
   * Sent with the bag so the picker has something to offer without a second
   * round trip, and empty for a guest — who has no account and therefore no
   * book, which is what makes the control absent rather than broken for them.
   */
  addresses?: { id: number; label: string }[];
  /**
   * Whether cash on delivery is available on this basket (3.2.2), and which
   * seller refused if not.
   *
   * Resolved on the server so the page cannot offer a method the API would
   * refuse — the rule the password floor already follows.
   */
  cod: { available: true } | { available: false; because: { kind: "shop"; vendorName: string } | { kind: "seller"; vendorName: string } | { kind: "ceiling"; vendorName: string; ceiling: string } };
  /**
   * Whether this basket looks forgotten (3.1.17), and for how long.
   *
   * A count and an age, never a total: a cart stores no prices, so an old
   * basket is re-priced on every read and a reminder quoting a figure that has
   * since moved is a shop arguing with its own page.
   */
  recovery: { remind: true; itemCount: number; hours: number } | { remind: false };
  /**
   * What the lines' own codes take off together (0074); null when none does.
   * `subtotal` is the lines before them, and `total` is after them.
   */
  codeDiscount?: Money | null;
  /**
   * Tax, added at checkout on the taxed goods (migration 0087): what it comes
   * to and the shop's rate. Null while tax is off, on a bag with nothing
   * taxed, and absent from a server before it. Inside `total`.
   */
  tax?: { amount: Money; ratePercent: string } | null;
  total: Money;
  /**
   * Each store's delivery as the shopper chose it (migration 0085): Standard
   * or Express, the door, and the day and time of day. Absent from a bag read
   * before it existed, which draws each store's delivery as it always did.
   */
  stores?: CartStoreDelivery[];
  /** Whether a day and time can be chosen at all: false until 0085 is pasted. */
  slotsReady?: boolean;
  /**
   * How this basket can be paid (`Shared/commerce/storePayments.ts`): what
   * each store takes, what every store being checked out takes, and the
   * store that leaves nothing in common, if one does. Absent from a server
   * before it, which offers what it always offered.
   */
  payments?: CartPayments;
};

export type CartPayments = {
  stores: { vendorId: number; methods: StoreMethod[] }[];
  shared: StoreMethod[];
  differs: { vendorId: number; vendorName: string; vendorNameAr: string | null } | null;
  /**
   * The ways this shop can really take a payment online now — the gateway's, or
   * NetLet's test page (`test`). Null or absent when none can, and the ways are
   * drawn as coming.
   */
  online?: { methods: OnlineMethod[]; test: boolean } | null;
};

/** One store's delivery in the bag, for the row beside its car (migration 0085). */
export type CartStoreDelivery = {
  vendorId: number;
  /** Standard or Express for this store's lines; `mixed` when lines chosen one by one before differ. */
  choice: "regular" | "fast" | "mixed";
  /** Express from this store, when it offers it: what it costs and how soon. */
  fast: { fee: Money; speed: string | null } | null;
  /** Standard from this store: its fee (null: free) and the goods total it is free over (null: never). */
  standard: { fee: Money | null; freeOver: Money | null };
  /** The saved address every line goes to; null for the order's own; `mixed` when lines differ. */
  addressId: number | null | "mixed";
  /** The days the store offers from its earliest, each with its windows; empty when it has said nothing. */
  days: { date: string; windows: ("morning" | "afternoon" | "evening")[] }[];
  /** The day and window the shopper would like, or null. */
  slot: { date: string; window: "morning" | "afternoon" | "evening" } | null;
  /** `gone` when that day is no longer offered: said beside the store, and the order waits. */
  slotState: "unset" | "kept" | "gone";
};
