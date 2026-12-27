/**
 * NetLet database schema.
 *
 * Reconstructed from the application's own usage after the original file was
 * lost, then reworked when authentication moved in-house: `users` is now keyed
 * by email and carries its own password digest, rather than mirroring an
 * external OAuth provider's subject id.
 *
 * Several constraints are load-bearing rather than cosmetic. `users.email` is
 * what makes registration reject a duplicate account instead of creating a
 * second one, and `upsertCustomerProfile`, `setSavedProduct` and
 * `setNotificationPreference` all rely on `onDuplicateKeyUpdate`, which only
 * behaves as an upsert when the collision is caught by a unique key —
 * `customer_preferences.user_id` and the two composite uniques below.
 *
 * varchar widths are kept deliberate rather than unbounded. Postgres would not
 * require them, but a declared width documents the field and keeps the schema
 * portable.
 */
import type { AddressParts } from "../../Shared/commerce/kuwaitAddress.js";
import type { DeliveryWindow } from "../../Shared/commerce/deliverySlots.js";
import type { OnlineMethod, PaymentAttemptState, PaymentEventKind, PaymentProvider, PaymentRefundReason, PaymentRefundState } from "../../Shared/commerce/onlinePayment.js";
import type { PaymentMethod } from "../../Shared/commerce/customerDefaults.js";
import { relations, sql } from "drizzle-orm";
import {
  type AnyPgColumn,
  bigint,
  boolean,
  char,
  check,
  customType,
  date,
  foreignKey,
  index,
  integer,
  jsonb,
  numeric,
  pgEnum,
  pgTable,
  primaryKey,
  serial,
  smallint,
  text,
  time,
  timestamp,
  uniqueIndex,
  varchar,
} from "drizzle-orm/pg-core";
import { notificationKinds } from "../../Shared/customer.js";
import { GENDERS } from "../../Shared/commerce/profileDetails.js";
import { SELL_UNITS as sellUnits } from "../../Shared/commerce/units.js";
import { FULFILMENT_STATES } from "../../Shared/commerce/fulfilment.js";
import type { SizeChart } from "../../Shared/commerce/sizeGuide.js";
import { AD_SLOTS, type BannerStatus } from "../../Shared/commerce/adBookings.js";
import type { SponsorPaidWith, SponsorStatus } from "../../Shared/commerce/sponsorRequests.js";
import type { DocumentKind, DocumentStatus, DocumentType } from "../../Shared/inventory/applicationDocuments.js";
import type { StoreDocumentKind } from "../../Shared/inventory/storeDocuments.js";
import { SUPPORT_STATUSES, SUPPORT_TOPICS, type AnswerPart } from "../../Shared/commerce/support.js";
import { INBOUND_STATUSES } from "../../Shared/commerce/netletFulfilment.js";
import type { GuideAudience, GuideStatus, GuideStep } from "../../Shared/commerce/guides.js";
import type { OccasionStatus } from "../../Shared/commerce/occasionDesk.js";
import type { CatalogueStatus } from "../../Shared/inventory/productCatalogues.js";
import type { ViewChannel, ViewSource } from "../../Shared/commerce/productViews.js";

/* Postgres enums are named types created in the database, so they are declared
   once here rather than inline on the column as MySQL allows. */
export const userRole = pgEnum("user_role", ["user", "admin"]);
export const localeCode = pgEnum("locale_code", ["en", "ar"]);
export const wishlistVisibility = pgEnum("wishlist_visibility", ["private", "public"]);
/* What a variant's price is quoted against. `each` is every product today. */
export const sellUnit = pgEnum("sell_unit", sellUnits);
export const adSlot = pgEnum("ad_slot", AD_SLOTS);
export const supportTopic = pgEnum("support_topic", SUPPORT_TOPICS);
export const supportStatus = pgEnum("support_status", SUPPORT_STATUSES);
export const inboundStatus = pgEnum("inbound_status", INBOUND_STATUSES);
export const subscriptionStatus = pgEnum("subscription_status", ["active", "paused", "cancelled"]);
export const notificationKind = pgEnum("notification_kind", notificationKinds);
export const gender = pgEnum("gender", GENDERS);

/**
 * Shoppers, identified by email address.
 *
 * **Where the password lives is which of two columns this row has**, and
 * exactly one of them is ever set:
 *
 * - `supabaseUid` — Supabase Auth holds it. This is where a new account goes,
 *   and it is why a registration shows up under Authentication → Users in the
 *   Supabase dashboard.
 * - `passwordHash` — NetLet's own scrypt digest (`Backend/src/core/password.ts`),
 *   which is what a deployment with nothing configured falls back to.
 *
 * Two columns rather than one `auth_uid` plus a provider name, because the
 * column *is* the provider: two fields that must agree eventually do not.
 * `Backend/src/core/passwordStore.ts` is the one place that reads which is set.
 *
 * There was a third, `firebase_uid`: Firebase held every password until the move
 * to Supabase Auth. It was kept vestigial for one release so an operator could
 * still see which rows came from that era, then dropped once nothing did.
 *
 * The row exists in all three cases because the serial `id` is what
 * `customer_preferences`, `saved_products`, `customer_notification_preferences`
 * and `order_tracking_events` all point at. Moving the *credential* to a
 * hosted service must not turn four foreign keys into string lookups against
 * it.
 *
 * The address is stored lowercased so that a unique index is genuinely
 * case-insensitive regardless of the column's collation.
 */
export const users = pgTable(
  "users",
  {
    id: serial("id").primaryKey(),
    /**
     * Login identifier. Normalised to lowercase before it ever reaches here.
     * Null for an account made with a phone number alone (migration 0077),
     * until its owner adds and confirms one; `users_has_identifier` holds
     * that every account has one of the two.
     */
    email: varchar("email", { length: 320 }),
    /**
     * The mobile number an account signs in with by text-message code,
     * `+965` and eight digits (`Shared/auth/phone.ts`). Confirmed by the code
     * before it is ever written here, so it is a login identifier like the
     * email, unique while set. Not the driver's number, which is the
     * profile's (`customer_profiles.phone`) and may differ.
     */
    phone: varchar("phone", { length: 16 }),
    /**
     * scrypt digest with its parameters embedded, so the cost can be raised
     * later. Null for accounts whose password a hosted service holds.
     */
    passwordHash: varchar("password_hash", { length: 255 }),
    /**
     * Supabase Auth's user id — a uuid, held as text for the reason every
     * other external id here is: the column's job is to match what the service
     * returns, and a uuid type would make a malformed one a database error
     * rather than a caller's problem to report.
     */
    supabaseUid: varchar("supabase_uid", { length: 64 }),
    /** Optional display name; the shopper may never supply one. */
    name: varchar("name", { length: 255 }),
    role: userRole("role").notNull().default("user"),
    lastSignedIn: timestamp("last_signed_in", { withTimezone: true }).notNull().defaultNow(),
    /**
     * When this administrator last read the audit trail.
     *
     * Requirement 3.3.8 asks for a vendor's product changes to be *visible to
     * an admin*, and a log nobody opens is not visibility. This is what makes
     * "since you last looked" a real question. Null means never, which counts
     * everything — the honest answer for somebody arriving for the first time.
     */
    auditSeenAt: timestamp("audit_seen_at", { withTimezone: true }),
    createdAt: timestamp("created_at", { withTimezone: true }).notNull().defaultNow(),
    updatedAt: timestamp("updated_at", { withTimezone: true }).notNull().defaultNow().$onUpdate(() => new Date()),
  },
  table => [
    uniqueIndex("users_email_unique").on(table.email),
    // Partial, so the many rows with no value here — every account on the
    // local digest — do not all collide on a single null.
    uniqueIndex("users_supabase_uid_unique").on(table.supabaseUid).where(sql`${table.supabaseUid} is not null`),
    uniqueIndex("users_phone_unique").on(table.phone).where(sql`${table.phone} is not null`),
    check("users_has_identifier", sql`${table.email} is not null or ${table.phone} is not null`),
  ]
);

/** One row per shopper: locale, delivery area, and the active cart. */
export const customerPreferences = pgTable(
  "customer_preferences",
  {
    id: serial("id").primaryKey(),
    userId: integer("user_id")
      .notNull()
      .references(() => users.id, { onDelete: "cascade" }),
    /*
     * Nullable on purpose: null means "never chose", which is different from
     * choosing English. A row gets created the first time a shopper sets a
     * delivery zone or their bag syncs, and a NOT NULL default stamped "en"
     * onto people who had said nothing — then the client adopted it and
     * flipped an Arabic session to English on sign-in.
     */
    locale: localeCode("locale"),
    /** Governorate id from `Shared/customer.ts`; null until the shopper picks. */
    deliveryZoneId: varchar("delivery_zone_id", { length: 64 }),
    /** Opaque cart token, so a bag survives across devices. */
    cartId: varchar("cart_id", { length: 255 }),
    /*
     * The number friends and family type to find a published wishlist, stored
     * canonically (`+9655…`) by `normalisePhone` so one person has one key
     * whatever spelling their aunt used.
     *
     * Unique, and null until the shopper sets it. Unique because two accounts
     * answering one number makes the lookup ambiguous, and a gift list that
     * resolves to a coin toss is worse than no gift list. Nullable because
     * most shoppers never publish anything and must not be made to hand over
     * a phone number to shop.
     *
     * Deliberately not verified, and that is a known gap rather than an
     * oversight: verifying it needs SMS, which NetLet does not have. What it
     * costs is that somebody could publish a list under a number that is not
     * theirs — they would be advertising their own wishes at a stranger's
     * number, which is odd rather than dangerous, and the unique index keeps
     * it from displacing the real owner once they arrive.
     */
    wishlistPhone: varchar("wishlist_phone", { length: 24 }),
    /**
     * Whether NetLet emails this shopper what lands in their inbox. On unless
     * they turn it off; the inbox itself is written whatever this says.
     */
    notifyEmail: boolean("notify_email").notNull().default(true),
    createdAt: timestamp("created_at", { withTimezone: true }).notNull().defaultNow(),
    updatedAt: timestamp("updated_at", { withTimezone: true }).notNull().defaultNow().$onUpdate(() => new Date()),
  },
  table => [
    uniqueIndex("customer_preferences_user_id_unique").on(table.userId),
    // Partial, so the many shoppers with no number do not all collide on null.
    uniqueIndex("customer_preferences_wishlist_phone_unique")
      .on(table.wishlistPhone)
      .where(sql`${table.wishlistPhone} is not null`),
  ]
);

/*
 * What "Your profile" holds beyond the sign-in email and the password
 * (`Shared/commerce/profileDetails.ts`): the name in its parts, a phone,
 * a gender, a birthday. One row per shopper, made the first time one is
 * saved. The nationality was a column here until the owner took it off the
 * profile and then asked for the column to go too (migration 0075).
 *
 * A table of its own rather than columns on `users`, so every read of
 * `users` — sign-in, the session check, the portal's people — stays what it
 * was, and the live site keeps working in the minutes between a deploy and
 * the bootstrap being run. Every column is optional; `users.name` is still the
 * display name, written from the two parts whenever they are saved.
 */
export const customerProfiles = pgTable(
  "customer_profiles",
  {
    userId: integer("user_id")
      .primaryKey()
      .references(() => users.id, { onDelete: "cascade" }),
    firstName: varchar("first_name", { length: 60 }),
    lastName: varchar("last_name", { length: 60 }),
    /** Stored as `normalisePhone` writes it (`+965…`); checkout starts with it. */
    phone: varchar("phone", { length: 16 }),
    gender: gender("gender"),
    birthday: date("birthday", { mode: "string" }),
    updatedAt: timestamp("updated_at", { withTimezone: true }).notNull().defaultNow().$onUpdate(() => new Date()),
  }
);

/** Saved ("wishlisted") products. The product id is the storefront handle/id. */
export const savedProducts = pgTable(
  "saved_products",
  {
    id: serial("id").primaryKey(),
    userId: integer("user_id")
      .notNull()
      .references(() => users.id, { onDelete: "cascade" }),
    productId: varchar("product_id", { length: 191 }).notNull(),
    createdAt: timestamp("created_at", { withTimezone: true }).notNull().defaultNow(),
  },
  table => [
    uniqueIndex("saved_products_user_product_unique").on(table.userId, table.productId),
    index("saved_products_user_id_idx").on(table.userId),
  ]
);

/* -------------------------------------------------------------- wishlists --- */

/**
 * A list a shopper keeps, and may publish for other people to buy from.
 *
 * Distinct from `savedProducts` in the way `followedProducts` is: saving is
 * "I might buy this", following is "tell me when it changes", and a wishlist
 * is "I would like somebody to buy me this". Only the third has an audience,
 * and having an audience is what makes it a different table rather than a
 * column on the first — every rule here is about a stranger reading it.
 *
 * **Private is the default and public is a decision.** `visibility` has no
 * database default of "public" and never will: a list that becomes findable
 * because somebody did not notice a setting is the failure this whole feature
 * has to avoid.
 *
 * `shareToken` is what a URL carries, never the serial id. Ids are guessable
 * and a published list is a page people paste into a family group — a token
 * means the link cannot be walked, and it means a shopper can unpublish and
 * republish to get a fresh one when a link has gone somewhere they did not
 * intend.
 */
export const wishlists = pgTable(
  "wishlists",
  {
    id: serial("id").primaryKey(),
    userId: integer("user_id")
      .notNull()
      .references(() => users.id, { onDelete: "cascade" }),
    title: varchar("title", { length: 120 }).notNull(),
    visibility: wishlistVisibility("visibility").notNull().default("private"),
    /*
     * The name a stranger sees on a published list, copied rather than joined
     * to `users.name`. Two reasons, and the second is the important one: a
     * shopper may want "Noura" on a gift list and their full legal name on an
     * invoice, and a join would put whatever is on the account in front of
     * anybody who guesses a phone number. Null means the page says "This list".
     */
    ownerName: varchar("owner_name", { length: 120 }),
    /** Random, URL-safe, and regenerated whenever the list is republished. */
    shareToken: varchar("share_token", { length: 64 }).notNull(),
    createdAt: timestamp("created_at", { withTimezone: true }).notNull().defaultNow(),
    updatedAt: timestamp("updated_at", { withTimezone: true }).notNull().defaultNow().$onUpdate(() => new Date()),
  },
  table => [
    uniqueIndex("wishlists_share_token_unique").on(table.shareToken),
    index("wishlists_user_id_idx").on(table.userId),
  ]
);

/**
 * One wish, and whether anybody has taken it.
 *
 * `claimedAt` and `claimedBy` are the part the owner must never see. A list
 * whose owner can watch items go grey tells them exactly what they are getting
 * for their birthday, so the data layer's owner-facing reads leave both
 * columns out — the secrecy is enforced where the query is written, not by
 * asking every page to remember.
 *
 * `claimedBy` is nullable and `set null` on purpose: a giver need not have an
 * account, and one who deletes theirs must not take the hold with them.
 */
export const wishlistItems = pgTable(
  "wishlist_items",
  {
    id: serial("id").primaryKey(),
    wishlistId: integer("wishlist_id")
      .notNull()
      .references(() => wishlists.id, { onDelete: "cascade" }),
    /** The storefront product id, as `savedProducts` stores it. */
    productId: varchar("product_id", { length: 191 }).notNull(),
    /** "the blue one, size 42" — the owner's own words, for whoever buys it. */
    note: varchar("note", { length: 280 }),
    quantity: integer("quantity").notNull().default(1),
    /** When somebody said they were getting it. Lapses; see CLAIM_HOLD_DAYS. */
    claimedAt: timestamp("claimed_at", { withTimezone: true }),
    claimedBy: integer("claimed_by").references(() => users.id, { onDelete: "set null" }),
    /** Set when a claim became a real order. Never lapses. */
    boughtAt: timestamp("bought_at", { withTimezone: true }),
    createdAt: timestamp("created_at", { withTimezone: true }).notNull().defaultNow(),
    updatedAt: timestamp("updated_at", { withTimezone: true }).notNull().defaultNow().$onUpdate(() => new Date()),
  },
  table => [
    uniqueIndex("wishlist_items_list_product_unique").on(table.wishlistId, table.productId),
    index("wishlist_items_list_id_idx").on(table.wishlistId),
  ]
);

/**
 * Who a gift off somebody's list is from, as the giver chose to be shown
 * (migration 0092, on the owner's word: "the user that wants to buy another
 * user's wishlist can choose whether they want their profile to show as
 * public or private").
 *
 * One row per claimed item, written when it is claimed and gone when the
 * claim is let go. `giver_name` is the name the giver typed — null is
 * anonymous, and a giver who is not signed in is always anonymous — and
 * `order_id` is the order that bought it, written at checkout, which is what
 * tells the owner's read the gift has arrived. **The owner is shown it only
 * once that order's line for the product is delivered**, so the surprise
 * lasts until the gift does.
 *
 * A table of its own rather than columns on `wishlist_items`, for two reasons
 * that both matter: every read of an item names every column Drizzle knows,
 * so a column added before the paste would fail every wishlist read until it,
 * where a missing table reads as nobody named; and it keeps giver names out of
 * every existing read of the items, which already decline to tell the owner
 * anything about claims.
 */
export const wishlistGiftGivers = pgTable(
  "wishlist_gift_givers",
  {
    itemId: integer("item_id")
      .primaryKey()
      .references(() => wishlistItems.id, { onDelete: "cascade" }),
    /** What the giver typed to be shown as; null is anonymous. */
    giverName: varchar("giver_name", { length: 60 }),
    /** The order it was bought in, once it was. */
    orderId: integer("order_id").references(() => orders.id, { onDelete: "set null" }),
    updatedAt: timestamp("updated_at", { withTimezone: true }).notNull().defaultNow().$onUpdate(() => new Date()),
  },
  table => [index("wishlist_gift_givers_order_idx").on(table.orderId)]
);

/**
 * Products a shopper asked to be told about.
 *
 * Distinct from `savedProducts`: saving is "I might buy this", following is
 * "tell me when something changes". A shopper follows an out-of-stock item to
 * hear when it returns, or a expensive one to hear when it drops — and the
 * vendor learns how many people are waiting, which is the demand signal the
 * requirements ask for.
 *
 * `lastNotifiedPrice` is what the price was when we last told them, so a drop
 * is measured against the last thing the shopper heard rather than against
 * whatever the price happens to be on the next sweep. Null until the first
 * notification goes out.
 */
export const followedProducts = pgTable(
  "followed_products",
  {
    id: serial("id").primaryKey(),
    userId: integer("user_id")
      .notNull()
      .references(() => users.id, { onDelete: "cascade" }),
    productId: varchar("product_id", { length: 191 }).notNull(),
    /** Tell them when the price falls below what they last saw. */
    priceDrop: boolean("price_drop").notNull().default(true),
    /** Tell them when it is available again. */
    backInStock: boolean("back_in_stock").notNull().default(true),
    /** Decimal string, matching Money.amount — never a float. */
    lastNotifiedPrice: varchar("last_notified_price", { length: 32 }),
    createdAt: timestamp("created_at", { withTimezone: true }).notNull().defaultNow(),
    updatedAt: timestamp("updated_at", { withTimezone: true }).notNull().defaultNow().$onUpdate(() => new Date()),
  },
  table => [
    uniqueIndex("followed_products_user_product_unique").on(table.userId, table.productId),
    index("followed_products_user_id_idx").on(table.userId),
    // The sweep that looks for price drops reads by product, not by shopper.
    index("followed_products_product_id_idx").on(table.productId),
  ]
);

/** Per-shopper notification opt-ins, one row per notification kind. */
export const customerNotificationPreferences = pgTable(
  "customer_notification_preferences",
  {
    id: serial("id").primaryKey(),
    userId: integer("user_id")
      .notNull()
      .references(() => users.id, { onDelete: "cascade" }),
    /** Kinds come from `Shared/customer.ts` so the enum cannot drift. */
    kind: notificationKind("kind").notNull(),
    enabled: boolean("enabled").notNull().default(true),
    createdAt: timestamp("created_at", { withTimezone: true }).notNull().defaultNow(),
    updatedAt: timestamp("updated_at", { withTimezone: true }).notNull().defaultNow().$onUpdate(() => new Date()),
  },
  table => [
    uniqueIndex("customer_notification_user_kind_unique").on(table.userId, table.kind),
    index("customer_notification_user_id_idx").on(table.userId),
  ]
);

/**
 * Order tracking timeline. Only `userId` is pinned by existing code — the
 * account page reads the row count alone — so the remaining columns describe a
 * courier/order event in the ordinary way and are free to change as the real
 * order source is wired up.
 */
export const orderTrackingEvents = pgTable(
  "order_tracking_events",
  {
    id: serial("id").primaryKey(),
    userId: integer("user_id")
      .notNull()
      .references(() => users.id, { onDelete: "cascade" }),
    /** Order this event belongs to, as identified by the upstream system. */
    orderReference: varchar("order_reference", { length: 191 }).notNull(),
    status: varchar("status", { length: 64 }).notNull(),
    /** Human-readable detail, e.g. a courier's note. */
    message: text("message"),
    /** When the event happened upstream, which is not when we recorded it. */
    occurredAt: timestamp("occurred_at", { withTimezone: true }).notNull().defaultNow(),
    createdAt: timestamp("created_at", { withTimezone: true }).notNull().defaultNow(),
  },
  table => [
    index("order_tracking_user_id_idx").on(table.userId),
    index("order_tracking_user_occurred_idx").on(table.userId, table.occurredAt),
  ]
);


/* ══════════════════════════════════════════════════════════ inventory ═══ */

/**
 * What a member of a vendor may do.
 *
 * Ordered least to most: the check is "does this member rank at or above what
 * the action needs", so adding a tier later means putting it in the right
 * place rather than revisiting every call site.
 *
 *   staff   — sees the vendor's products and edits stock. Cannot publish, so a
 *             warehouse account cannot put something in front of customers.
 *   manager — the above, plus creating, editing and publishing products.
 *   owner   — the above, plus managing who else is in the vendor.
 *
 * Platform admins are not on this list. Their reach comes from `users.role`
 * and is not scoped to a vendor.
 */
export const vendorRole = pgEnum("vendor_role", ["staff", "manager", "owner"]);

/** Where a product is in its life, and whether a shopper can see it. */
export const productStatus = pgEnum("product_status", [
  "draft",
  "pending_review",
  "published",
  "rejected",
  "archived",
]);

/** Whether a vendor may trade at all. */
export const vendorStatus = pgEnum("vendor_status", ["pending", "approved", "suspended"]);

/**
 * Where an order is in the *money*, which is not where it is in the warehouse.
 *
 * Two lifecycles run over one order and conflating them is a classic
 * commerce bug: a basket spanning three vendors can be fully paid while two
 * of the three have shipped nothing. So payment lives here, on the order, and
 * fulfilment lives on the line — see `fulfilmentStatus`.
 *
 * `pending_payment` is the state every order is born in. Nothing else may
 * create one, because an order that exists without a payment attempt behind it
 * is a basket, and a basket is already a different table.
 */
export const orderStatus = pgEnum("order_status", [
  "pending_payment",
  "paid",
  "cancelled",
  "refunded",
  /* Placed to be paid online and not paid yet (0099): its items are held for
     `PAYMENT_HOLD_MINUTES` and no store, driver or report sees it. */
  "awaiting_payment",
]);

/**
 * Where a single line is in the warehouse.
 *
 * Per line rather than per order, and per line rather than per vendor, because
 * partial shipment is ordinary: two items from one seller where one is on the
 * shelf and one is not. Grouping lines by vendor gives the per-vendor view
 * without a table that would then have to be kept in step with the lines.
 */
/* The one list, from `Shared/`, so the enum, the router's input and the
   control that draws them cannot drift apart. */
export const fulfilmentStatus = pgEnum("fulfilment_status", FULFILMENT_STATES);

/**
 * A selling company.
 *
 * `commissionPercent` and `commissionFixed` live here rather than on the
 * product because most vendors have one rate; a product-level override goes on
 * the product. Both are outside a vendor's own control by design — the
 * requirements are explicit that only an admin may change them, which is
 * enforced in the router, not here.
 */
export const vendors = pgTable(
  "vendors",
  {
    id: serial("id").primaryKey(),
    /** URL-safe name, used in vendor-facing routes. */
    slug: varchar("slug", { length: 120 }).notNull(),
    name: varchar("name", { length: 255 }).notNull(),
    nameAr: varchar("name_ar", { length: 255 }),
    status: vendorStatus("status").notNull().default("pending"),
    /** Percent of each sale NetLet keeps, 0–100 with two decimals. */
    commissionPercent: numeric("commission_percent", { precision: 5, scale: 2 }).notNull().default("10.00"),
    /** A flat per-order amount instead of, or alongside, the percentage. */
    commissionFixed: numeric("commission_fixed", { precision: 12, scale: 3 }),
    /**
     * Trusted vendors skip review: their products publish without an admin
     * looking first, which the requirements ask for by name.
     */
    autoPublish: boolean("auto_publish").notNull().default(false),
    /**
     * Warnings issued before this moment no longer count toward suspension
     * (3.3.18). Set when an administrator reinstates a suspended store, so a
     * store let back in starts its count again rather than being suspended by
     * its next warning.
     */
    warningsSince: timestamp("warnings_since", { withTimezone: true }),

    /**
     * The Ministry of Commerce discount permit, which Kuwaiti law requires
     * before a shop may advertise a saving.
     *
     * A number and a window rather than a flag, because that is what is
     * actually issued — and the window is the part that matters: a permit
     * stops being valid on a date without anybody editing a product, so the
     * rule is applied when the storefront *reads* an offer and not only when a
     * vendor writes one. `Shared/inventory/discountLicence.ts` is the rule.
     *
     * Nullable, like every other store detail: an admin recording a seller
     * should not be blocked because the permit is on a document nobody has
     * scanned. What it costs is the ability to run an offer, which is the
     * honest consequence rather than a refused save.
     */
    discountLicenceNumber: varchar("discount_licence_number", { length: 120 }),
    discountLicenceExpiresAt: timestamp("discount_licence_expires_at", { withTimezone: true }),
    /**
     * Whether shoppers may ask this seller for a special price.
     *
     * Off until a seller says otherwise: a "make me an offer" button on a shop
     * that will never answer one is a dead control, and the inbox it fills is
     * the seller's time. Deliberately *not* governed by the discount permit —
     * that covers advertising a saving to the public, and a figure quoted to
     * one shopper who asked for it is not an advertisement.
     */
    acceptsOffers: boolean("accepts_offers").notNull().default(false),
    /**
     * What this seller charges to deliver, and when they stop charging.
     *
     * Per seller rather than per platform, because a NetLet basket is three
     * parcels from three warehouses and one averaged figure charges the cheap
     * seller's customers for the expensive one. `Shared/commerce/delivery.ts`
     * is the rule and is pure.
     *
     * Both nullable, and null means "not set": a seller with no fee recorded
     * delivers free, which errs toward the shopper. Charging them a number the
     * seller never typed would be inventing a price.
     */
    deliveryFlat: numeric("delivery_flat", { precision: 12, scale: 3 }),
    deliveryFreeOver: numeric("delivery_free_over", { precision: 12, scale: 3 }),
    /**
     * How soon this store usually ships, as a band (3.2.5).
     *
     * A band rather than hours, because that is what a seller can honestly
     * commit to. Null says nothing, and nothing is what the page shows — a
     * default would be NetLet promising on a seller's behalf.
     * `Shared/commerce/deliverySpeed.ts` is the rule.
     */
    deliverySpeed: varchar("delivery_speed", { length: 20 }),
    /**
     * Who this store ships with (3.4.13).
     *
     * Free text and deliberately so: NetLet integrates with no carrier, and a
     * fixed list would be this codebase asserting which companies exist in
     * Kuwait. It is recorded and shown, and it claims nothing about tracking —
     * a carrier name beside a live-tracking promise NetLet cannot keep would
     * be worse than no name at all.
     */
    deliveryProvider: varchar("delivery_provider", { length: 120 }),
    /**
     * Fast delivery, when the store offers it (3.2.5: "choice of delivery
     * speed (fast/regular) per individual product"). The fee a shopper pays
     * for a parcel they asked to come fast, and the band that promises; null
     * fee is no fast option at all, so nothing is offered that nobody priced.
     */
    fastDeliveryFee: numeric("fast_delivery_fee", { precision: 12, scale: 3 }),
    fastDeliverySpeed: varchar("fast_delivery_speed", { length: 20 }),
    /**
     * Who carries this store's parcels (3.3.13: "their own delivery company
     * or the platform's own delivery service"). `netlet`: they wait on
     * NetLet's dispatch board to be given to a delivery company, which is how
     * every parcel went before this column. `own`: the store's own company —
     * when that company is on NetLet (`delivery_courier_id`) its parcels go
     * straight to that company's board, and when it is not the store marks
     * them shipped itself.
     */
    deliveryMode: varchar("delivery_mode", { length: 10 }).notNull().default("netlet"),
    deliveryCourierId: integer("delivery_courier_id").references((): AnyPgColumn => couriers.id, { onDelete: "set null" }),
    /**
     * Selling under NetLet's own commercial licence rather than their own.
     *
     * Requirement 3.3.16: an individual who has no trade licence sells through
     * NetLet's. It is a fact about the arrangement, so it is recorded rather
     * than inferred from `licenceNumber` being blank — a seller who simply has
     * not handed their paperwork in is not the same as one trading under ours,
     * and collapsing the two would put NetLet's name behind somebody who never
     * asked for it.
     */
    underPlatformLicence: boolean("under_platform_licence").notNull().default(false),
    /**
     * Cash on delivery (3.2.2), and the most this seller will send a driver
     * to collect.
     *
     * On by default — the requirement says so, and a seller has to opt out —
     * because a new store that has recorded nothing must still be buyable
     * from. The ceiling is the seller's own risk appetite: a driver carrying a
     * thousand dinars is a different proposition from one carrying twenty.
     * Null means no ceiling, the honest reading of a seller who has not
     * thought about it.
     */
    acceptsCod: boolean("accepts_cod").notNull().default(true),
    codCeiling: numeric("cod_ceiling", { precision: 12, scale: 3 }),
    /**
     * Subscribe & Save (3.1.19): null when this store does not offer standing
     * orders, otherwise what a subscriber saves, in percent — zero is "offered
     * at the shelf price". The saving applies only while the discount permit
     * above is valid, because it is an advertised saving like any other.
     */
    subscriptionPercent: numeric("subscription_percent", { precision: 5, scale: 2 }),
    /**
     * Trust badges shown beside the vendor's name on a product page.
     *
     * Awarded by an admin rather than claimed by the vendor — a badge a seller
     * can grant themselves tells a buyer nothing. Stored as a list because the
     * set will grow, and a column per badge would mean a migration each time.
     */
    badges: text("badges").array().notNull().default([]),

    /*
     * The store's own details.
     *
     * All nullable, because a vendor row predating this and a vendor an admin
     * creates in a hurry are both legitimate — a required field here would
     * mean an admin cannot record a seller until they have chased down a
     * licence number. `preflight`-style completeness is a judgement for the
     * page to show, not a constraint that blocks the first save.
     */
    /** Where NetLet writes to the seller; not necessarily the owner's login. */
    contactEmail: varchar("contact_email", { length: 320 }),
    /** Kept as typed, including the +965: formatting a phone number loses it. */
    contactPhone: varchar("contact_phone", { length: 40 }),
    description: text("description"),
    descriptionAr: text("description_ar"),
    logoUrl: text("logo_url"),
    /** One of the six governorates, by the id in `Shared/customer.ts`. */
    governorate: varchar("governorate", { length: 40 }),
    addressLine: text("address_line"),
    /** Kuwait trade licence. A string, never a number — it carries leading zeros. */
    licenceNumber: varchar("licence_number", { length: 60 }),
    /**
     * When that trade licence runs out.
     *
     * Deliberately not `discount_licence_expires_at` beside it: that one is the
     * Ministry of Commerce *discount permit*, which governs whether a saving
     * may be advertised, and this is whether the company may trade at all. Two
     * facts in one column is how an expired permit would come to mean a closed
     * shop.
     *
     * Added when self-registration landed, because an applicant gives it and
     * approving used to drop it on the floor.
     */
    licenceExpiresAt: timestamp("licence_expires_at", { withTimezone: true }),
    /** Where payouts go. Stored as typed; validated as an IBAN, not parsed. */
    payoutIban: varchar("payout_iban", { length: 34 }),

    createdAt: timestamp("created_at", { withTimezone: true }).notNull().defaultNow(),
    updatedAt: timestamp("updated_at", { withTimezone: true }).notNull().defaultNow().$onUpdate(() => new Date()),
  },
  table => [uniqueIndex("vendors_slug_unique").on(table.slug)]
);

/**
 * Who works for a vendor, and at what rank.
 *
 * This is the join that makes "give a vendor access with specific roles"
 * work: a shopper account becomes a vendor account by gaining a row here, and
 * one person can belong to several vendors. Nothing about the shopper record
 * changes, so the same login is both — which the requirements ask for.
 */
export const vendorMembers = pgTable(
  "vendor_members",
  {
    id: serial("id").primaryKey(),
    vendorId: integer("vendor_id").notNull().references(() => vendors.id, { onDelete: "cascade" }),
    userId: integer("user_id").notNull().references(() => users.id, { onDelete: "cascade" }),
    role: vendorRole("role").notNull().default("staff"),
    createdAt: timestamp("created_at", { withTimezone: true }).notNull().defaultNow(),
  },
  table => [
    // One membership per person per vendor; the role is a column, not a row.
    uniqueIndex("vendor_members_vendor_user_unique").on(table.vendorId, table.userId),
    index("vendor_members_user_id_idx").on(table.userId),
  ]
);

/**
 * The department tree.
 *
 * `parentId` is self-referential so "Electronics → Laptops" is expressible
 * without a second table. Depth is not constrained here; the UI decides how
 * deep it is willing to render.
 */
export const categories = pgTable(
  "categories",
  {
    id: serial("id").primaryKey(),
    slug: varchar("slug", { length: 120 }).notNull(),
    name: varchar("name", { length: 160 }).notNull(),
    nameAr: varchar("name_ar", { length: 160 }),
    parentId: integer("parent_id"),
    /** Lower sorts first; ties fall back to name. */
    position: integer("position").notNull().default(0),
    createdAt: timestamp("created_at", { withTimezone: true }).notNull().defaultNow(),
  },
  table => [uniqueIndex("categories_slug_unique").on(table.slug)]
);

/**
 * A product, owned by exactly one vendor.
 *
 * Prices are `numeric`, never a float: a binary fraction cannot hold 24.375
 * exactly, and the Kuwaiti dinar has three decimal places, so rounding drift
 * here is money.
 */
export const products = pgTable(
  "products",
  {
    id: serial("id").primaryKey(),
    vendorId: integer("vendor_id").notNull().references(() => vendors.id, { onDelete: "cascade" }),
    categoryId: integer("category_id").references(() => categories.id, { onDelete: "set null" }),
    /** URL slug. Unique across the platform, not per vendor, since it routes. */
    handle: varchar("handle", { length: 191 }).notNull(),
    title: varchar("title", { length: 255 }).notNull(),
    titleAr: varchar("title_ar", { length: 255 }),
    description: text("description"),
    descriptionAr: text("description_ar"),
    status: productStatus("status").notNull().default("draft"),
    /** Why an admin rejected it, shown back to the vendor. */
    reviewNote: text("review_note"),
    tags: text("tags").array().notNull().default([]),
    /**
     * Commission for this product alone, overriding the vendor's rate.
     *
     * The requirements ask for commission "per vendor company or per
     * individual product", so this is the per-product half. Null means "use
     * the vendor's", which is the common case — an override is the exception
     * and should look like one in the data.
     *
     * Like the vendor's, no vendor rank can write these: `vendor.setCommission`
     * is admin-only, and the guard is the same one.
     */
    commissionPercent: numeric("commission_percent", { precision: 5, scale: 2 }),
    commissionFixed: numeric("commission_fixed", { precision: 12, scale: 3 }),
    /**
     * Whether *this* product may be haggled over, overriding the vendor's own
     * answer in either direction.
     *
     * Nullable for the reason the commission columns are: "not this one" and
     * "no opinion about this one" are different instructions, and a boolean
     * defaulting to false would lose the second. A seller who will move on a
     * sofa and not on batteries needs both. `negotiable()` in
     * `Shared/commerce/priceOffers.ts` resolves the pair.
     */
    acceptsOffers: boolean("accepts_offers"),
    /**
     * Offered to affiliates, and at what rate (3.7.1: vendors "opt in
     * specific products of their own"). Null is not offered; a percentage is
     * what the store pays an affiliate whose link sells it, on the line's
     * price, out of the store's own net — the store chose it. Frozen on the
     * line at the sale (`order_items.affiliate_vendor_percent`).
     */
    affiliatePercent: numeric("affiliate_percent", { precision: 5, scale: 2 }),
    /**
     * How soon *this* product ships, overriding the store's usual band.
     *
     * Nullable in the shape the commission rate and the price-request flag
     * both use: "no opinion about this one" is a different instruction from
     * picking the slowest band, and a non-null column would lose it. A sofa
     * built to order and a cable off the shelf leave the same warehouse.
     */
    deliverySpeed: varchar("delivery_speed", { length: 20 }),
    /**
     * How big it is, which is what decides the vehicle (3.4.14).
     *
     * A class the seller picks rather than dimensions, because a class is what
     * they can answer without a tape measure and it captures shape as well as
     * bulk — a mattress is light and still needs a van. Weight is the
     * fallback where there is no class, and `Shared/commerce/vehicle.ts` is
     * the rule. Null is a real answer: unknown beats guessing small, which is
     * how a sofa gets dispatched on a motorcycle.
     */
    sizeClass: varchar("size_class", { length: 20 }),
    /**
     * Spec rows, and the review score the cards and PDP read.
     *
     * A list rather than columns because what a spec row *is* differs per
     * department: a laptop has "Ram Size", a shoe has "Material", and neither
     * belongs in a table shared by both. `namespace` keeps the two kinds
     * apart — "reviews"/"rating" is the score, anything else is a spec.
     */
    attributes: jsonb("attributes")
      .$type<{ namespace: string; key: string; label: string; value: string }[]>()
      .notNull()
      .default([]),
    /**
     * The seller's size chart (3.1.20), or null for none — which is nearly
     * every product. JSON because a chart's columns are the measurements the
     * seller chose; `Shared/commerce/sizeGuide.ts` is what may be stored here.
     */
    sizeChart: jsonb("size_chart").$type<SizeChart | null>(),
    createdAt: timestamp("created_at", { withTimezone: true }).notNull().defaultNow(),
    updatedAt: timestamp("updated_at", { withTimezone: true }).notNull().defaultNow().$onUpdate(() => new Date()),
  },
  table => [
    index("products_affiliate_idx").on(table.affiliatePercent).where(sql`${table.affiliatePercent} is not null`),
    uniqueIndex("products_handle_unique").on(table.handle),
    index("products_vendor_id_idx").on(table.vendorId),
    index("products_category_id_idx").on(table.categoryId),
    // The storefront's hot path: everything published, newest first.
    index("products_status_idx").on(table.status),
  ]
);

/**
 * A buyable version of a product.
 *
 * `stock` lives here rather than on the product because stock is a property of
 * the thing on the shelf — a medium in charcoal runs out while a large does
 * not. `options` holds the axes as a JSON object (`{"Size":"M"}`), which keeps
 * a product with three dimensions from needing a table per dimension.
 */
export const productVariants = pgTable(
  "product_variants",
  {
    id: serial("id").primaryKey(),
    productId: integer("product_id").notNull().references(() => products.id, { onDelete: "cascade" }),
    /** Merchant's own code. Unique per vendor, enforced in the data layer. */
    sku: varchar("sku", { length: 120 }),
    title: varchar("title", { length: 255 }).notNull().default("Default"),
    price: numeric("price", { precision: 12, scale: 3 }).notNull(),
    /** The struck-through "was" price. Null when it is not on offer. */
    compareAtPrice: numeric("compare_at_price", { precision: 12, scale: 3 }),
    /** Units on hand. Never negative — the data layer refuses to go below zero. */
    stock: integer("stock").notNull().default(0),
    /** Warn the vendor at or below this. Null means never. */
    lowStockAt: integer("low_stock_at"),

    /**
     * How many of these the vendor will promise before any exist.
     *
     * A second pool, deliberately not a "sell anyway" flag: taking from it is
     * `preorder_stock = preorder_stock - n WHERE preorder_stock >= n`, exactly
     * the shape of the real stock take, so the property that stops two
     * shoppers being sold the same last item is not weakened by a pre-order —
     * it is applied twice. A vendor who promises 50 sells 50 and the
     * fifty-first is refused by the same mechanism.
     *
     * The allowance is also the flag. "May be pre-ordered" and "has allowance
     * left" are one question, and two columns that must agree eventually do
     * not. `Shared/commerce/preorder.ts` is the rule.
     */
    preorderStock: integer("preorder_stock").notNull().default(0),
    /** When it is expected. Null means the vendor has not committed to a date. */
    preorderReleaseAt: timestamp("preorder_release_at", { withTimezone: true }),
    /**
     * The NetLet fulfilment centre whose shelf `stock` counts (4.2), or null
     * for the seller's own. The column is the fact — there is no separate
     * "fulfilled by" flag to disagree with it. While set, only NetLet's counts
     * change the stock, and a sale off it is NetLet's to pick and pack.
     * `Shared/commerce/netletFulfilment.ts`.
     */
    centreId: integer("centre_id").references((): AnyPgColumn => fulfilmentCentres.id, { onDelete: "restrict" }),
    /**
     * What a member pays (4.1), set by the seller below the shelf. Null is no
     * member price. An advertised saving, so it reaches a member only while
     * the store's discount permit is valid. `Shared/commerce/membership.ts`.
     */
    memberPrice: numeric("member_price", { precision: 12, scale: 3 }),
    /*
     * Selling things that are not counted — the grocery shelf.
     *
     * `unit` is what the price is quoted against and `stepAmount` is how much
     * one `quantity` represents. A 500 g bag of rice is `("g", 500)` and one
     * quantity is one bag; loose tomatoes in quarter-kilos are `("g", 250)`
     * and six quantities is exactly 1.5 kg.
     *
     * **Quantity stays an integer, everywhere.** Making it fractional so a
     * shopper could buy 1.5 kg would put floating point into cart lines, order
     * lines, the stock take and the `stock >= n` predicate that stops two
     * people being sold the last item — and 0.1 + 0.2 is not 0.3 in any of
     * them. Counting steps keeps every existing query working unchanged and
     * the arithmetic exact, which is the same reason money is held in fils
     * rather than as a float.
     *
     * Defaults of `each` and 1 mean every product that exists today behaves
     * exactly as it did before this column landed.
     */
    unit: sellUnit("unit").notNull().default("each"),
    stepAmount: numeric("step_amount", { precision: 12, scale: 3 }).notNull().default("1"),
    options: jsonb("options").$type<Record<string, string>>().notNull().default({}),
    position: integer("position").notNull().default(0),
    createdAt: timestamp("created_at", { withTimezone: true }).notNull().defaultNow(),
    updatedAt: timestamp("updated_at", { withTimezone: true }).notNull().defaultNow().$onUpdate(() => new Date()),
  },
  table => [
    index("product_variants_product_id_idx").on(table.productId),
    /*
     * A SKU is unique **within its product**, not across the shop.
     *
     * It was global, which is the wrong grain for a marketplace: a SKU is a
     * seller's own code, "BATT-1" is the code two independent shops would both
     * reach for, and the second one to type it was refused — with a raw
     * Postgres sentence, because nothing translated the violation. A seller
     * reusing one across two of their *own* products is a real mistake and is
     * still caught, by `assertSkuFree` in `Backend/src/services/inventory.ts`, which is
     * where the vendor grain can be expressed; an index cannot reach through
     * `products` to `vendor_id`.
     *
     * NULLs stay distinct, which is Postgres's default and is what lets every
     * variant nobody gave a code to coexist.
     */
    uniqueIndex("product_variants_product_sku_unique").on(table.productId, table.sku),
  ]
);

/** Product photography, ordered. Files live in object storage; this is the URL. */
/**
 * What a product's gallery is made of.
 *
 * One kind column on one ordered table rather than a second table for video,
 * because a video belongs *between* the photographs — "alongside photos" is
 * what the requirement asks for — and two ordered lists would force an
 * interleave rule that has no right answer and would be re-invented at every
 * call site.
 */
export const mediaKind = pgEnum("media_kind", ["image", "video"]);

/**
 * The product gallery: photographs and video, in one order.
 *
 * The table is still called `product_images`, and that is a deliberate wart.
 * Renaming it would be a rename executed against a live database by pasting
 * `docs/supabase-bootstrap.sql`, which is the single riskiest migration shape
 * there is — and the file's whole value is that it can be re-run. A slightly
 * wrong table name costs less than that.
 */
export const productImages = pgTable(
  "product_images",
  {
    id: serial("id").primaryKey(),
    productId: integer("product_id").notNull().references(() => products.id, { onDelete: "cascade" }),
    url: text("url").notNull(),
    altText: varchar("alt_text", { length: 255 }),
    position: integer("position").notNull().default(0),
    /** Defaults to `image`, so every row that predates video stays a photograph. */
    kind: mediaKind("kind").notNull().default("image"),
    /**
     * The still shown before a video plays, and in the thumbnail strip.
     *
     * Null is allowed and ordinary: a vendor may have the clip and no poster.
     * The player then shows its own first frame, which is worse but not
     * broken — refusing the video over a missing poster would be refusing the
     * feature over its garnish.
     */
    posterUrl: text("poster_url"),
    createdAt: timestamp("created_at", { withTimezone: true }).notNull().defaultNow(),
  },
  table => [index("product_images_product_id_idx").on(table.productId)]
);

/**
 * Every change to a stock level, and who made it.
 *
 * Stock is the number a vendor and an admin will one day disagree about, so
 * the current figure is never the only record: `delta` and `reason` say how it
 * got there. This is also half of the audit trail the requirements ask for.
 */
export const stockMovements = pgTable(
  "stock_movements",
  {
    id: serial("id").primaryKey(),
    variantId: integer("variant_id").notNull().references(() => productVariants.id, { onDelete: "cascade" }),
    /** Signed: negative is stock leaving. */
    delta: integer("delta").notNull(),
    /** What the level became, so history reads without replaying every row. */
    resulting: integer("resulting").notNull(),
    reason: varchar("reason", { length: 64 }).notNull(),
    note: text("note"),
    /** Null when the platform moved it rather than a person. */
    actorId: integer("actor_id").references(() => users.id, { onDelete: "set null" }),
    createdAt: timestamp("created_at", { withTimezone: true }).notNull().defaultNow(),
  },
  table => [
    index("stock_movements_variant_id_idx").on(table.variantId),
    index("stock_movements_created_idx").on(table.createdAt),
  ]
);

/**
 * The bag, server-side.
 *
 * It lives in Postgres rather than the browser because a cart that only
 * exists in localStorage is gone the moment the shopper opens the site on
 * their phone, and NetLet promises a persistent cart on the home page. The id
 * is an unguessable token, not a serial: it is handed to an anonymous client
 * and is the only thing standing between one shopper's bag and another's.
 *
 * `userId` is null for a guest. Signing in attaches the guest cart to the
 * account rather than replacing it, so a bag filled before signing in
 * survives the sign-in.
 */
export const carts = pgTable(
  "carts",
  {
    id: varchar("id", { length: 64 }).primaryKey(),
    userId: integer("user_id").references(() => users.id, { onDelete: "cascade" }),
    createdAt: timestamp("created_at", { withTimezone: true }).notNull().defaultNow(),
    updatedAt: timestamp("updated_at", { withTimezone: true }).notNull().defaultNow().$onUpdate(() => new Date()),
  },
  table => [index("carts_user_id_idx").on(table.userId)]
);

/**
 * One line of the bag.
 *
 * Deliberately stores no price. A cart is a list of intentions, and the price
 * is whatever the variant costs when the shopper looks — quoting a stale
 * price back at them is how a cart total stops matching the checkout. The
 * price gets frozen at the order, which is a different table and a different
 * problem.
 *
 * The composite unique is what makes "add the same variant twice" increment a
 * line instead of growing a second one.
 */
export const cartItems = pgTable(
  "cart_items",
  {
    id: serial("id").primaryKey(),
    cartId: varchar("cart_id", { length: 64 }).notNull().references(() => carts.id, { onDelete: "cascade" }),
    variantId: integer("variant_id").notNull().references(() => productVariants.id, { onDelete: "cascade" }),
    quantity: integer("quantity").notNull().default(1),
    /**
     * The bundle this line came from (3.3.11), when one did.
     *
     * A column rather than a table, because a bundle becomes *ordinary lines*
     * the moment it reaches the basket — everything downstream already
     * understands those. `set null` so a bundle withdrawn from the shelf
     * leaves the goods in the basket at their own prices rather than emptying
     * it under somebody.
     */
    bundleId: integer("bundle_id").references(() => bundles.id, { onDelete: "set null" }),
    /**
     * Fast or regular (3.2.5), the shopper's choice for this line. Regular
     * unless they change it, so a shopper who never opens the control places
     * exactly the order they always did. An intention like the rest of the
     * line: what fast costs is the store's fee when the bag is read.
     */
    deliveryChoice: varchar("delivery_choice", { length: 8 }).notNull().default("regular"),
    /**
     * Where this line is going (3.2.6), when it is not going where the rest is.
     *
     * Null is the default rather than the unknown: it means "wherever this
     * order goes", which is the address typed at checkout. So a shopper who
     * never opens the control places exactly the order they always did, and a
     * guest — who has no account and therefore no book to keep an address in —
     * is untouched by the whole feature.
     *
     * `set null` for the same reason: deleting an address moves the line back
     * to the order's own door rather than stranding it at one that no longer
     * exists.
     */
    addressId: integer("address_id").references(() => customerAddresses.id, { onDelete: "set null" }),
    /**
     * A discount code on this line alone (migration 0074, on the owner's
     * word): a store's or a product's code, typed on the line at checkout.
     * The code is kept rather than what it took, so the discount follows the
     * quantity and is read again — still valid? still for this product? — on
     * every read of the bag, like the price. `set null`: a code deleted leaves
     * the line at its price.
     */
    discountCodeId: integer("discount_code_id").references(() => discountCodes.id, { onDelete: "set null" }),
    createdAt: timestamp("created_at", { withTimezone: true }).notNull().defaultNow(),
    updatedAt: timestamp("updated_at", { withTimezone: true }).notNull().defaultNow().$onUpdate(() => new Date()),
  },
  table => [
    index("cart_items_cart_id_idx").on(table.cartId),
    uniqueIndex("cart_items_cart_variant_unique").on(table.cartId, table.variantId),
  ]
);

/**
 * A delivery company.
 *
 * Requirement 2.2 names five parties and this is the fifth: the one that, until
 * this landed, had no interface anywhere in NetLet. A company is recorded so
 * its people can have logins and so a parcel can be assigned to it.
 *
 * **This does not replace `vendors.delivery_provider`, and the free-text rule
 * there still holds.** That field is the *seller's* declaration of who they
 * usually ship with, and a fixed list would be this codebase asserting which
 * companies exist in Kuwait. This table is the separate fact that NetLet has an
 * arrangement with a named company and has given its staff accounts — recorded
 * rather than inferred, the same distinction `under_platform_licence` draws
 * between "no paperwork yet" and "trading under ours".
 *
 * `status` suspends a company without deleting it, the way a vendor's does: a
 * suspended courier keeps its history and stops appearing in the assign list.
 */
export const couriers = pgTable(
  "couriers",
  {
    id: serial("id").primaryKey(),
    name: varchar("name", { length: 160 }).notNull(),
    nameAr: varchar("name_ar", { length: 160 }),
    /** Kept as typed, including the +965: formatting a phone number loses it. */
    contactPhone: varchar("contact_phone", { length: 40 }),
    contactEmail: varchar("contact_email", { length: 320 }),
    status: varchar("status", { length: 20 }).notNull().default("active"),
    /*
     * The company's details (migration 0097, on the owner's word: "expand the
     * options available for creating a delivery company"). All of them
     * optional, as a store's are: a company recorded today whose papers come
     * next week is a real case. `Shared/inventory/courierProfile.ts` is the rule.
     */
    /** The person NetLet deals with there. */
    contactName: varchar("contact_name", { length: 120 }),
    /** Its office or depot, and that office's governorate. */
    addressLine: varchar("address_line", { length: 300 }),
    governorate: varchar("governorate", { length: 40 }),
    commercialRegistration: varchar("commercial_registration", { length: 60 }),
    tradeLicence: varchar("trade_licence", { length: 60 }),
    /** A Kuwaiti calendar day; the page warns once it has passed. */
    licenceExpiresOn: date("licence_expires_on", { mode: "string" }),
    /** The governorates it covers; null or empty is all six. */
    areas: text("areas").array().$type<string[]>(),
    /** What it drives: `VEHICLES` in `Shared/commerce/vehicle.ts`. */
    vehicles: text("vehicles").array().$type<string[]>(),
    /** The days it works, `sun` to `sat`, and its hours on them. */
    workDays: text("work_days").array().$type<string[]>(),
    worksFrom: time("works_from"),
    worksUntil: time("works_until"),
    /** Whether its drivers take cash at the door, and the most for one order. */
    collectsCash: boolean("collects_cash").notNull().default(true),
    cashLimit: numeric("cash_limit", { precision: 12, scale: 3 }),
    /** Where NetLet would pay it, checked by mod-97 as a store's is. */
    payoutIban: varchar("payout_iban", { length: 34 }),
    payoutAccountName: varchar("payout_account_name", { length: 160 }),
    /** NetLet's own notes, never shown to the company. */
    notes: varchar("notes", { length: 1000 }),
    createdAt: timestamp("created_at", { withTimezone: true }).notNull().defaultNow(),
    updatedAt: timestamp("updated_at", { withTimezone: true }).notNull().defaultNow().$onUpdate(() => new Date()),
  },
  table => [
    index("couriers_status_idx").on(table.status),
    check("couriers_vehicles_known", sql`${table.vehicles} <@ ARRAY['bike','car','van','truck']::text[]`),
    check("couriers_areas_known", sql`${table.areas} <@ ARRAY['capital','hawalli','farwaniya','ahmadi','jahra','mubarak-al-kabeer']::text[]`),
    check("couriers_work_days_known", sql`${table.workDays} <@ ARRAY['sun','mon','tue','wed','thu','fri','sat']::text[]`),
  ]
);

/**
 * Somebody who works for a delivery company.
 *
 * The mirror of `vendor_members`, and deliberately without a `role`: a delivery
 * company's people all do the same job here — collect and hand over — and
 * inventing `driver` and `dispatcher` would be a permission model nobody asked
 * for. One row is one login attached to one company.
 */
export const courierMembers = pgTable(
  "courier_members",
  {
    id: serial("id").primaryKey(),
    courierId: integer("courier_id")
      .notNull()
      .references(() => couriers.id, { onDelete: "cascade" }),
    userId: integer("user_id")
      .notNull()
      .references(() => users.id, { onDelete: "cascade" }),
    createdAt: timestamp("created_at", { withTimezone: true }).notNull().defaultNow(),
  },
  table => [
    uniqueIndex("courier_members_unique").on(table.courierId, table.userId),
    index("courier_members_user_idx").on(table.userId),
  ]
);

/**
 * A conversation between a shopper and NetLet itself (3.5.1) — shoppers and
 * stores do not message each other. The rules are `Shared/commerce/support.ts`.
 * Read state is a timestamp per side, so unread is derived.
 */
export const supportConversations = pgTable(
  "support_conversations",
  {
    id: serial("id").primaryKey(),
    userId: integer("user_id").notNull().references(() => users.id, { onDelete: "cascade" }),
    topic: supportTopic("topic").notNull(),
    /** The shopper's own order it is about, checked when opened; null for none. */
    orderId: integer("order_id").references(() => orders.id, { onDelete: "set null" }),
    orderReference: varchar("order_reference", { length: 24 }),
    status: supportStatus("status").notNull().default("open"),
    lastMessageAt: timestamp("last_message_at", { withTimezone: true }).notNull().defaultNow(),
    shopperReadAt: timestamp("shopper_read_at", { withTimezone: true }),
    staffReadAt: timestamp("staff_read_at", { withTimezone: true }),
    createdAt: timestamp("created_at", { withTimezone: true }).notNull().defaultNow(),
  },
  table => [
    index("support_conversations_user_idx").on(table.userId, table.id),
    index("support_conversations_status_idx").on(table.status, table.lastMessageAt),
  ],
);

/**
 * One message. `body` is what a person typed; `answer` is the automatic first
 * answer, stored as message keys so it reads in whichever language the shopper
 * is using when they look. Exactly one of the two is set.
 */
export const supportMessages = pgTable(
  "support_messages",
  {
    id: serial("id").primaryKey(),
    conversationId: integer("conversation_id").notNull().references(() => supportConversations.id, { onDelete: "cascade" }),
    author: varchar("author", { length: 12 }).notNull(),
    authorId: integer("author_id").references(() => users.id, { onDelete: "set null" }),
    body: text("body"),
    answer: jsonb("answer").$type<AnswerPart[] | null>(),
    createdAt: timestamp("created_at", { withTimezone: true }).notNull().defaultNow(),
  },
  table => [index("support_messages_conversation_idx").on(table.conversationId, table.id)],
);

/**
 * A NetLet fulfilment centre (4.2): where sellers send stock for NetLet to hold.
 * Recording the first one is what activates the programme — with none, there
 * is nowhere to send anything, and the page says so.
 */
/**
 * A NetLet membership (4.1): one row per grant, queued end to end. `source`
 * is how it was got — `granted` by NetLet today; `paid` when payments exist.
 * The rules are `Shared/commerce/membership.ts`.
 */
export const memberships = pgTable(
  "memberships",
  {
    id: serial("id").primaryKey(),
    userId: integer("user_id").notNull().references(() => users.id, { onDelete: "cascade" }),
    startsAt: timestamp("starts_at", { withTimezone: true }).notNull(),
    endsAt: timestamp("ends_at", { withTimezone: true }).notNull(),
    source: varchar("source", { length: 12 }).notNull().default("granted"),
    grantedBy: integer("granted_by").references(() => users.id, { onDelete: "set null" }),
    note: text("note"),
    cancelledAt: timestamp("cancelled_at", { withTimezone: true }),
    createdAt: timestamp("created_at", { withTimezone: true }).notNull().defaultNow(),
  },
  table => [index("memberships_user_idx").on(table.userId, table.endsAt)],
);

/**
 * The programme's one setting (4.1): the basket a member's free delivery
 * starts at. One row, id 1; absent or null is every order.
 */
export const membershipTerms = pgTable("membership_terms", {
  id: integer("id").primaryKey(),
  freeDeliveryOver: numeric("free_delivery_over", { precision: 12, scale: 3 }),
  updatedBy: integer("updated_by").references(() => users.id, { onDelete: "set null" }),
  updatedAt: timestamp("updated_at", { withTimezone: true }).notNull().defaultNow(),
});

export const fulfilmentCentres = pgTable("fulfilment_centres", {
  id: serial("id").primaryKey(),
  name: varchar("name", { length: 120 }).notNull(),
  governorate: varchar("governorate", { length: 40 }).notNull(),
  addressLine: varchar("address_line", { length: 300 }).notNull(),
  /** Closed to new shipments; stock already there stays and still ships. */
  active: boolean("active").notNull().default(true),
  /**
   * What NetLet charges a seller per unit it picks and packs here (4.2). Null
   * is no charge — the rate is a contract, and until there is one nothing is
   * taken. Frozen onto each charge when the line is packed.
   */
  packFeePerUnit: numeric("pack_fee_per_unit", { precision: 12, scale: 3 }),
  createdAt: timestamp("created_at", { withTimezone: true }).notNull().defaultNow(),
});

/**
 * Stock a seller is sending to a centre. Announced by the seller, counted by
 * NetLet: the count is what is recorded, and the announcement stays beside it
 * so both sides see the gap.
 */
export const inboundShipments = pgTable(
  "inbound_shipments",
  {
    id: serial("id").primaryKey(),
    reference: varchar("reference", { length: 24 }).notNull().unique(),
    vendorId: integer("vendor_id").notNull().references(() => vendors.id, { onDelete: "cascade" }),
    centreId: integer("centre_id").notNull().references(() => fulfilmentCentres.id, { onDelete: "restrict" }),
    status: inboundStatus("status").notNull().default("announced"),
    note: text("note"),
    announcedBy: integer("announced_by").references(() => users.id, { onDelete: "set null" }),
    receivedBy: integer("received_by").references(() => users.id, { onDelete: "set null" }),
    receivedAt: timestamp("received_at", { withTimezone: true }),
    createdAt: timestamp("created_at", { withTimezone: true }).notNull().defaultNow(),
  },
  table => [
    index("inbound_shipments_vendor_idx").on(table.vendorId, table.id),
    index("inbound_shipments_status_idx").on(table.status, table.id),
  ],
);

/**
 * What NetLet charged a seller for packing one line (4.2), at the centre's rate
 * when it was packed. Whole the moment it is made, and taken off the seller's
 * next payout run as a fee line, the way a placement's fee is. One per line.
 */
export const fulfilmentCharges = pgTable(
  "fulfilment_charges",
  {
    id: serial("id").primaryKey(),
    vendorId: integer("vendor_id").notNull().references(() => vendors.id, { onDelete: "cascade" }),
    orderItemId: integer("order_item_id").references(() => orderItems.id, { onDelete: "set null" }),
    centreId: integer("centre_id").notNull().references(() => fulfilmentCentres.id, { onDelete: "restrict" }),
    orderReference: varchar("order_reference", { length: 24 }).notNull(),
    units: integer("units").notNull(),
    ratePerUnit: numeric("rate_per_unit", { precision: 12, scale: 3 }).notNull(),
    amount: numeric("amount", { precision: 12, scale: 3 }).notNull(),
    createdAt: timestamp("created_at", { withTimezone: true }).notNull().defaultNow(),
  },
  table => [
    uniqueIndex("fulfilment_charges_line_unique").on(table.orderItemId),
    index("fulfilment_charges_vendor_idx").on(table.vendorId, table.id),
  ],
);

/** One variant on a shipment. The titles are frozen so a renamed product still reads on an old receipt. */
export const inboundLines = pgTable(
  "inbound_lines",
  {
    id: serial("id").primaryKey(),
    shipmentId: integer("shipment_id").notNull().references(() => inboundShipments.id, { onDelete: "cascade" }),
    variantId: integer("variant_id").references(() => productVariants.id, { onDelete: "set null" }),
    productTitle: varchar("product_title", { length: 255 }).notNull(),
    variantTitle: varchar("variant_title", { length: 255 }).notNull(),
    sku: varchar("sku", { length: 120 }),
    expected: integer("expected").notNull(),
    /** What NetLet counted. Null until received. */
    received: integer("received"),
  },
  table => [index("inbound_lines_shipment_idx").on(table.shipmentId)],
);

/** Raw bytes. PGlite hands back a Uint8Array and postgres.js a Buffer; both are one. */
const bytea = customType<{ data: Uint8Array; driverData: Uint8Array }>({
  dataType() {
    return "bytea";
  },
});

/**
 * A product photo uploaded through NetLet (3.3.4), already fixed and shrunk in
 * the seller's browser and checked again here. Served from `/media/<id>` with
 * a year's cache, because a stored photo never changes — a new one is a new id.
 *
 * In Postgres rather than an object store so uploads work on the one service
 * NetLet already has; at 1200px a photo is a couple of hundred kilobytes. When
 * a CDN arrives, `MEDIA_HOST` is the switch and this table is what is copied.
 * The id is random rather than a serial, so the set of photos cannot be walked.
 */
export const mediaFiles = pgTable(
  "media_files",
  {
    id: varchar("id", { length: 64 }).primaryKey(),
    vendorId: integer("vendor_id").references(() => vendors.id, { onDelete: "set null" }),
    uploadedBy: integer("uploaded_by").references(() => users.id, { onDelete: "set null" }),
    contentType: varchar("content_type", { length: 32 }).notNull(),
    bytes: bytea("bytes").notNull(),
    width: integer("width").notNull(),
    height: integer("height").notNull(),
    byteSize: integer("byte_size").notNull(),
    /** Where the uploader says the picture came from (3.1.10): a manufacturer's image they pulled, or null for their own photo. */
    sourceUrl: varchar("source_url", { length: 2048 }),
    createdAt: timestamp("created_at", { withTimezone: true }).notNull().defaultNow(),
  },
  table => [index("media_files_uploader_idx").on(table.uploadedBy, table.createdAt)],
);

/**
 * A shopper's profile photo (`Shared/commerce/profilePhoto.ts`): one row per
 * account, overwritten when it changes and gone with the account. The bytes
 * live here rather than in `media_files`, because everything there is public
 * under a random id and this is shown to its owner alone; `updated_at` is the
 * version in the address it is read from.
 */
export const profilePhotos = pgTable("profile_photos", {
  userId: integer("user_id")
    .primaryKey()
    .references(() => users.id, { onDelete: "cascade" }),
  contentType: varchar("content_type", { length: 32 }).notNull(),
  bytes: bytea("bytes").notNull(),
  width: integer("width").notNull(),
  height: integer("height").notNull(),
  byteSize: integer("byte_size").notNull(),
  updatedAt: timestamp("updated_at", { withTimezone: true }).notNull().defaultNow(),
});

/**
 * Face ID sign-in keys (`Shared/auth/biometricKey.ts`): one row per iPhone a
 * shopper has set Face ID up on. The phone makes a P-256 key pair in its
 * Secure Enclave, usable only after Face ID; this is the public half, and the
 * private half never leaves the phone. `key_id` is random and names the key
 * on the phone, so knowing an email tells nobody whether it has one. Gone
 * with the account.
 */
export const biometricKeys = pgTable(
  "biometric_keys",
  {
    id: serial("id").primaryKey(),
    userId: integer("user_id")
      .notNull()
      .references(() => users.id, { onDelete: "cascade" }),
    keyId: varchar("key_id", { length: 64 }).notNull(),
    publicKey: text("public_key").notNull(),
    deviceName: varchar("device_name", { length: 80 }),
    createdAt: timestamp("created_at", { withTimezone: true }).notNull().defaultNow(),
    lastUsedAt: timestamp("last_used_at", { withTimezone: true }),
  },
  table => [
    uniqueIndex("biometric_keys_key_id_unique").on(table.keyId),
    index("biometric_keys_user_idx").on(table.userId),
  ],
);

/**
 * The devices allowed to use an administrator's rights (`Shared/auth/adminDevice.ts`),
 * on the owner's word: "only authorised devices get access to the admin panel
 * … I want it to be under my control". One row per account and device — a
 * browser on the admin portal or an install of the iPhone app — holding the
 * SHA-256 of a secret only that device keeps (an httpOnly cookie, or the
 * app's Keychain), so a stolen database row authorises nothing. A row is
 * `pending` until the owner decides; `approved` is the one state that carries
 * rights. Gone with the account.
 */
export const adminDevices = pgTable(
  "admin_devices",
  {
    id: serial("id").primaryKey(),
    userId: integer("user_id")
      .notNull()
      .references(() => users.id, { onDelete: "cascade" }),
    tokenHash: varchar("token_hash", { length: 64 }).notNull(),
    name: varchar("name", { length: 80 }),
    status: varchar("status", { length: 16 }).notNull().default("pending"),
    requestedIp: varchar("requested_ip", { length: 64 }),
    approvedBy: integer("approved_by").references(() => users.id, { onDelete: "set null" }),
    approvedHow: varchar("approved_how", { length: 16 }),
    createdAt: timestamp("created_at", { withTimezone: true }).notNull().defaultNow(),
    decidedAt: timestamp("decided_at", { withTimezone: true }),
    lastSignInAt: timestamp("last_sign_in_at", { withTimezone: true }),
    lastSeenAt: timestamp("last_seen_at", { withTimezone: true }),
    lastIp: varchar("last_ip", { length: 64 }),
  },
  table => [
    uniqueIndex("admin_devices_user_token_unique").on(table.userId, table.tokenHash),
    check("admin_devices_status_check", sql`${table.status} in ('pending', 'approved', 'denied', 'revoked')`),
  ],
);

export type AdminDevice = typeof adminDevices.$inferSelect;

/**
 * Where a driver is now (3.4.3) — one row per driver, overwritten, never a
 * trail. Written only while the driver has chosen to share from the dispatch
 * board, and deleted when they stop. The rules are `Shared/commerce/tracking.ts`.
 */
export const driverPositions = pgTable("driver_positions", {
  userId: integer("user_id").primaryKey().references(() => users.id, { onDelete: "cascade" }),
  courierId: integer("courier_id").notNull().references(() => couriers.id, { onDelete: "cascade" }),
  position: jsonb("position").$type<{ lat: number; lng: number }>().notNull(),
  accuracyM: integer("accuracy_m"),
  recordedAt: timestamp("recorded_at", { withTimezone: true }).notNull().defaultNow(),
});

/**
 * A shopper's address book.
 *
 * Requirement 3.2.6 asks for a different address per product, and that is only
 * usable if there is somewhere to keep the addresses: typing a full street
 * address per line at checkout is not a feature, it is a punishment.
 *
 * **It belongs to an account.** `user_id` is not null and cascades, because an
 * anonymous bag has no owner to keep a book for and nothing to attach a line
 * to — the same reason a price a seller agreed with one shopper is never
 * granted to a guest. Checkout's own typed address still serves a guest whole.
 *
 * Everything but the label and the line is nullable, and `addressProblems`
 * refuses only what is actively wrong rather than what is merely absent — the
 * direction `missingStoreDetails` and the seller application both take.
 *
 * There is no `is_default` column. The default is the one the shopper picks at
 * checkout, and a second notion of "default" stored here is a fact that must
 * agree with that one and eventually does not.
 */
export const customerAddresses = pgTable(
  "customer_addresses",
  {
    id: serial("id").primaryKey(),
    userId: integer("user_id")
      .notNull()
      .references(() => users.id, { onDelete: "cascade" }),
    /** What the shopper calls it — "Home", "المكتب". Their words, not a type. */
    label: varchar("label", { length: 40 }).notNull(),
    /** Who receives it there, which is not always the account holder. */
    contactName: varchar("contact_name", { length: 160 }),
    /** Kept as typed, including the +965: formatting a phone number loses it. */
    contactPhone: varchar("contact_phone", { length: 40 }),
    /** One of the six governorates, by the id in `Shared/customer.ts`. */
    governorate: varchar("governorate", { length: 32 }),
    addressLine: varchar("address_line", { length: 300 }).notNull(),
    addressNotes: varchar("address_notes", { length: 300 }),
    /*
     * The address as its parts (`Shared/commerce/kuwaitAddress.ts`): what a
     * driver finds a door by. Nullable, because every address saved before
     * them has only its line; when they are given, `address_line` is composed
     * from them, so every reader of the line keeps working.
     */
    area: varchar("area", { length: 60 }),
    block: varchar("block", { length: 10 }),
    street: varchar("street", { length: 120 }),
    avenue: varchar("avenue", { length: 60 }),
    building: varchar("building", { length: 60 }),
    floor: varchar("floor", { length: 10 }),
    apartment: varchar("apartment", { length: 20 }),
    paciNumber: varchar("paci_number", { length: 12 }),
    /**
     * Exactly where, if the shopper dropped a pin (3.2.7) — `{ lat, lng }` as
     * one value, because half a coordinate is not a place. Null is ordinary:
     * the typed line is what an address cannot exist without.
     */
    pin: jsonb("pin").$type<{ lat: number; lng: number } | null>(),
    createdAt: timestamp("created_at", { withTimezone: true }).notNull().defaultNow(),
    updatedAt: timestamp("updated_at", { withTimezone: true }).notNull().defaultNow().$onUpdate(() => new Date()),
  },
  table => [index("customer_addresses_user_idx").on(table.userId)]
);

/**
 * Who did what, and when.
 *
 * The requirements ask for an automatic background audit trail over sensitive
 * operations — commission edits, product approvals and rejections, permission
 * changes, vendor suspensions, admin sign-ins. "Automatic" is the load-bearing
 * word: a log somebody has to remember to write is a log with holes in it
 * exactly where it matters, so these rows are written by the data layer next
 * to the operation itself, the same place the permission guard lives.
 *
 * `before` and `after` hold the values either side of the change. Keeping both
 * is what makes the row answer "what actually changed" rather than only "a
 * change happened" — the difference between an audit trail and a list of
 * timestamps.
 *
 * `actorId` is nullable and `actorEmail` is copied rather than joined: an
 * account can be deleted, and an audit row that loses who performed the action
 * has lost the only thing it was for.
 */
export const auditLog = pgTable(
  "audit_log",
  {
    id: serial("id").primaryKey(),
    /** Dotted act, e.g. "vendor.setCommission" or "product.review". */
    action: varchar("action", { length: 64 }).notNull(),
    /** What it was done to: "vendor", "product", "user", "session". */
    subjectType: varchar("subject_type", { length: 32 }).notNull(),
    subjectId: integer("subject_id"),
    /** Human label for the subject, so a deleted row still reads. */
    subjectLabel: varchar("subject_label", { length: 255 }),
    actorId: integer("actor_id").references(() => users.id, { onDelete: "set null" }),
    actorEmail: varchar("actor_email", { length: 320 }),
    /**
     * What the actor was when they did it: `admin`, or a vendor rank.
     *
     * Frozen rather than joined, for the reason every other fact on this row
     * is: somebody promoted from `staff` to `manager` next week did not have
     * that rank when they changed the price, and a trail that answers with
     * today's rank is answering a different question. It is also what makes
     * "changes a seller made" a column filter rather than a join against a
     * membership table that has moved since.
     */
    actorRole: varchar("actor_role", { length: 20 }),
    /** Which vendor the action touched, when it was scoped to one. */
    vendorId: integer("vendor_id").references(() => vendors.id, { onDelete: "set null" }),
    /**
     * Who granted the actor the administrator rights they used.
     *
     * The requirement asks for "who changed it **and who authorised them**",
     * and the second half was missing: the trail knew that `alice@` set a
     * commission and, separately, that `bob@` made `alice@` an administrator,
     * with nothing joining the two. This resolves that chain at write time and
     * freezes it, because an audit row records what was true at the moment —
     * reading it back later against a permission table that has since changed
     * would answer a different question. The same instinct the order lines
     * follow.
     *
     * Null is ordinary and means one of two honest things: the actor is the
     * installation's first administrator, granted by whoever set the database
     * up, or the grant predates this column. Neither is a gap worth inventing
     * a name for.
     */
    authorisedById: integer("authorised_by_id").references(() => users.id, { onDelete: "set null" }),
    authorisedByEmail: varchar("authorised_by_email", { length: 320 }),
    before: jsonb("before").$type<Record<string, unknown> | null>(),
    after: jsonb("after").$type<Record<string, unknown> | null>(),
    createdAt: timestamp("created_at", { withTimezone: true }).notNull().defaultNow(),
  },
  table => [
    index("audit_log_created_idx").on(table.createdAt),
    index("audit_log_action_idx").on(table.action),
    index("audit_log_subject_idx").on(table.subjectType, table.subjectId),
    index("audit_log_actor_idx").on(table.actorId),
  ]
);

/**
 * Failed sign-ins and password-reset requests, for throttling.
 *
 * In Postgres rather than in the process's memory, and that is the whole
 * point. `express-rate-limit` keeps its counters in a `Map`, which is correct
 * for one long-lived server and close to useless on a platform that answers
 * requests from a pool of short-lived instances: each one starts with an empty
 * Map, so the ceiling is really the ceiling times however many instances are
 * warm, and it resets whenever one recycles. A table is the one piece of state
 * every instance already shares.
 *
 * `bucket` is the thing being limited — `account:<email>` or `address:<ip>` —
 * lower-cased and stored as written, never joined to `users`: an attempt
 * against an address that has no account still has to count, or the limiter
 * can be told which addresses exist by which ones it throttles.
 */
export const authAttempts = pgTable(
  "auth_attempts",
  {
    id: serial("id").primaryKey(),
    /** `account:<email>` or `address:<ip>`. */
    bucket: varchar("bucket", { length: 340 }).notNull(),
    /** Which door was being tried: "login" or "reset". */
    kind: varchar("kind", { length: 16 }).notNull(),
    createdAt: timestamp("created_at", { withTimezone: true }).notNull().defaultNow(),
  },
  table => [
    index("auth_attempts_bucket_idx").on(table.bucket, table.kind, table.createdAt),
    // Pruning walks by age alone, across every bucket.
    index("auth_attempts_created_idx").on(table.createdAt),
  ]
);


/* --------------------------------------------------------------- reviews --- */

/**
 * What a shopper thought of something they actually received.
 *
 * **Anchored to an order line, not to a person and a product.** The line is
 * the proof of purchase, so "verified" needs no separate flag and cannot be
 * forged by anything short of writing to `order_items`. It is also the right
 * uniqueness key: somebody who bought a kettle twice has two opinions worth
 * having, and somebody who bought it once cannot write ten. A
 * `(user_id, product_id)` key gets both of those wrong.
 *
 * `product_id` is carried beside it and is `set null` like every other
 * reference out of an order line — a product can be deleted and the review it
 * earned still has to render on the vendor's record. `product_title` is copied
 * for the same reason the order copies it.
 *
 * Nothing here is a rating a merchant typed. The star row on a product page
 * reads this table or shows nothing at all.
 */
export const reviews = pgTable(
  "reviews",
  {
    id: serial("id").primaryKey(),
    /*
     * The proof, and the uniqueness key. Cascade rather than set null: a
     * review whose order line has been erased can no longer be shown to be a
     * real purchase, and an unverifiable review is exactly what this table
     * exists to make impossible.
     */
    orderItemId: integer("order_item_id")
      .notNull()
      .references(() => orderItems.id, { onDelete: "cascade" }),
    userId: integer("user_id")
      .notNull()
      .references(() => users.id, { onDelete: "cascade" }),
    productId: integer("product_id").references(() => products.id, { onDelete: "set null" }),
    vendorId: integer("vendor_id").references(() => vendors.id, { onDelete: "set null" }),
    /** Copied, so an old review still names what it was about. */
    productTitle: varchar("product_title", { length: 255 }).notNull(),
    /** One to five whole stars. The floor and ceiling are in `Shared/`. */
    rating: integer("rating").notNull(),
    title: varchar("title", { length: 120 }),
    body: text("body"),
    /**
     * Hidden by an admin, rather than deleted.
     *
     * A removed review is a fact about moderation and the vendor's record
     * should keep it. Hiding takes it off the page; deleting would also delete
     * the evidence of why it was taken off.
     */
    hiddenAt: timestamp("hidden_at", { withTimezone: true }),
    hiddenReason: varchar("hidden_reason", { length: 200 }),
    /** The vendor's public answer, if they gave one. */
    vendorReply: text("vendor_reply"),
    vendorRepliedAt: timestamp("vendor_replied_at", { withTimezone: true }),
    createdAt: timestamp("created_at", { withTimezone: true }).notNull().defaultNow(),
    updatedAt: timestamp("updated_at", { withTimezone: true }).notNull().defaultNow().$onUpdate(() => new Date()),
  },
  table => [
    uniqueIndex("reviews_order_item_unique").on(table.orderItemId),
    index("reviews_product_idx").on(table.productId, table.createdAt),
    index("reviews_vendor_idx").on(table.vendorId, table.createdAt),
    index("reviews_user_idx").on(table.userId),
  ]
);

/**
 * The photos a shopper added to a review, in their order — at most
 * `MAX_REVIEW_PHOTOS`, each an upload of the reviewer's own in `media_files`.
 *
 * A table of its own rather than a column on `reviews`, for the minutes
 * between a deploy and the owner pasting the bootstrap: every read of
 * `reviews` names its columns, so a missing column would have taken every
 * star on the shop down with it, where a missing table reads as "no photos"
 * (`photosFor` catches `42P01`). Both references cascade: a photo outlives
 * neither its review nor its file.
 */
export const reviewPhotos = pgTable(
  "review_photos",
  {
    id: serial("id").primaryKey(),
    reviewId: integer("review_id")
      .notNull()
      .references(() => reviews.id, { onDelete: "cascade" }),
    mediaId: varchar("media_id", { length: 64 })
      .notNull()
      .references(() => mediaFiles.id, { onDelete: "cascade" }),
    position: integer("position").notNull().default(0),
    createdAt: timestamp("created_at", { withTimezone: true }).notNull().defaultNow(),
  },
  table => [index("review_photos_review_idx").on(table.reviewId, table.position)],
);

/**
 * A return or an exchange, asked for one order line (3.2.8, 3.5.2).
 *
 * The rules are `Shared/commerce/returnRequests.ts`. The row is the operation:
 * who asked, why, what was decided and by whom (`auto`, `seller` or `admin`),
 * when the item left the shopper, and — once it is back — what was refunded or
 * which replacement order went out. **The refund is frozen here** from the
 * line's own total at the moment of receipt, the rule every figure on an order
 * follows, and `refund_paid_at` is when the seller who took the cash handed it
 * back: NetLet has no payment rail, so "owed" and "paid" are both recorded
 * rather than one being assumed.
 *
 * **One open request per line**, by partial unique index: two taps on a phone
 * must not open two returns of the same sofa. A declined, withdrawn or finished
 * request falls out of it, so a line can be asked about again while the window
 * is open.
 */
export const returnRequests = pgTable(
  "return_requests",
  {
    id: serial("id").primaryKey(),
    orderId: integer("order_id").notNull().references(() => orders.id, { onDelete: "cascade" }),
    orderItemId: integer("order_item_id").notNull().references(() => orderItems.id, { onDelete: "cascade" }),
    userId: integer("user_id").references(() => users.id, { onDelete: "set null" }),
    vendorId: integer("vendor_id").references(() => vendors.id, { onDelete: "set null" }),
    /** `refund` or `exchange`. */
    kind: varchar("kind", { length: 10 }).notNull(),
    reason: varchar("reason", { length: 20 }).notNull(),
    note: text("note"),
    status: varchar("status", { length: 12 }).notNull().default("requested"),
    /** `auto`, `seller` or `admin` — who answered the request. */
    decidedBy: varchar("decided_by", { length: 10 }),
    decidedAt: timestamp("decided_at", { withTimezone: true }),
    declineReason: varchar("decline_reason", { length: 400 }),
    collectedAt: timestamp("collected_at", { withTimezone: true }),
    receivedAt: timestamp("received_at", { withTimezone: true }),
    /** Whether the item went back on the shelf when it arrived. */
    restocked: boolean("restocked").notNull().default(false),
    refundAmount: numeric("refund_amount", { precision: 12, scale: 3 }),
    refundPaidAt: timestamp("refund_paid_at", { withTimezone: true }),
    /** The zero-priced order that carried the replacement, for an exchange. */
    replacementOrderId: integer("replacement_order_id").references(() => orders.id, { onDelete: "set null" }),
    /**
     * What the model read in the shopper's own words (3.5.2: "understanding
     * the issue"), on a request no rule could decide: a short summary and a
     * suggested outcome. A suggestion and never a decision — the seller
     * answers and an administrator confirms.
     */
    aiSummary: varchar("ai_summary", { length: 600 }),
    aiSuggestion: varchar("ai_suggestion", { length: 12 }),
    /** The seller's answer — a proposed outcome on "other", or a dispute — and when. */
    vendorResponse: varchar("vendor_response", { length: 400 }),
    vendorRespondedAt: timestamp("vendor_responded_at", { withTimezone: true }),
    /** The administrator who confirmed the outcome (3.5.2: "a final confirmation from the admin"). */
    confirmedBy: integer("confirmed_by").references(() => users.id, { onDelete: "set null" }),
    confirmedAt: timestamp("confirmed_at", { withTimezone: true }),
    createdAt: timestamp("created_at", { withTimezone: true }).notNull().defaultNow(),
    updatedAt: timestamp("updated_at", { withTimezone: true }).notNull().defaultNow().$onUpdate(() => new Date()),
  },
  table => [
    uniqueIndex("return_requests_open_unique")
      .on(table.orderItemId)
      .where(sql`${table.status} in ('requested', 'review', 'approved', 'collected')`),
    index("return_requests_vendor_idx").on(table.vendorId, table.status),
    index("return_requests_user_idx").on(table.userId),
  ]
);

/* --------------------------------------------------------------- warranty --- */

/**
 * Where a warranty claim stands. `open` waits for the store (or NetLet); an
 * `accepted` repair waits for the store to say it is done, and an accepted
 * replacement or refund travels as a return request (`return_request_id`)
 * the returns desk already collects, receives and pays; `declined` says why.
 */
export const warrantyStatus = pgEnum("warranty_status", ["open", "accepted", "declined", "completed", "withdrawn"]);

/**
 * A shopper's warranty claim on something that arrived and has stopped
 * working (migration 0072, on the owner's word: "submit warranty claims and
 * track their progress").
 *
 * One table, the claim its own row: anchored to the order line it is about,
 * so a claim is only ever on something the shopper actually bought and was
 * delivered, and frozen to the store that sold it. The shopper's words and up
 * to four photos (`media_files` ids, uploaded the way a review's are); the
 * store's answer — a repair, a replacement or a refund, or a refusal with its
 * reason — in its own words. A replacement or refund is handed to the returns
 * desk as an approved return request, so the money and the stock move through
 * the one pipeline that already moves them, and the claim points at it.
 *
 * At most one open or accepted claim per line (the partial unique index), for
 * the reason a return has one: two tabs beat a read-then-insert check.
 */
export const warrantyClaims = pgTable(
  "warranty_claims",
  {
    id: serial("id").primaryKey(),
    orderId: integer("order_id").notNull().references(() => orders.id, { onDelete: "cascade" }),
    orderItemId: integer("order_item_id").notNull().references(() => orderItems.id, { onDelete: "cascade" }),
    userId: integer("user_id").references(() => users.id, { onDelete: "set null" }),
    vendorId: integer("vendor_id").references(() => vendors.id, { onDelete: "set null" }),
    status: warrantyStatus("status").notNull().default("open"),
    /** What stopped working, in the shopper's words. */
    problem: text("problem").notNull(),
    /** Up to four `media_files` ids, in the order given. */
    photos: jsonb("photos").$type<string[]>().notNull().default([]),
    /** What the store will do: `repair`, `replace` or `refund`. Null until it answers. */
    remedy: varchar("remedy", { length: 10 }),
    /** The store's or NetLet's words to the shopper: how the repair works, or why not. */
    response: text("response"),
    /** The return request a replacement or refund travels as. */
    returnRequestId: integer("return_request_id").references(() => returnRequests.id, { onDelete: "set null" }),
    decidedBy: integer("decided_by").references(() => users.id, { onDelete: "set null" }),
    decidedAt: timestamp("decided_at", { withTimezone: true }),
    completedAt: timestamp("completed_at", { withTimezone: true }),
    createdAt: timestamp("created_at", { withTimezone: true }).notNull().defaultNow(),
    updatedAt: timestamp("updated_at", { withTimezone: true }).notNull().defaultNow().$onUpdate(() => new Date()),
  },
  table => [
    uniqueIndex("warranty_claims_open_unique")
      .on(table.orderItemId)
      .where(sql`${table.status} in ('open', 'accepted')`),
    index("warranty_claims_vendor_idx").on(table.vendorId, table.status),
    index("warranty_claims_user_idx").on(table.userId),
  ]
);

/**
 * Frequently bought (migration 0073, on the owner's word): the products a
 * shopper buys again and again, each at the size or option they buy and the
 * amount they usually take, to put back in the bag in one press.
 *
 * Its own table, not a kind of wishlist or a flag on Saved: a wishlist is what
 * somebody would like, Saved is what they keep to come back to, and this is
 * what they already buy — three answers to three questions, and a list that
 * answered two of them would answer neither. Nothing here places an order;
 * every row only ever becomes a line in the bag, and checkout is still the
 * shopper's own press.
 *
 * `product_id` is written from the variant's own row by the server, never
 * taken from the request, so the two cannot disagree; a variant or a product
 * deleted takes its rows with it, and an account deleted takes them all.
 */
export const frequentItems = pgTable(
  "frequent_items",
  {
    id: serial("id").primaryKey(),
    userId: integer("user_id")
      .notNull()
      .references(() => users.id, { onDelete: "cascade" }),
    productId: integer("product_id")
      .notNull()
      .references(() => products.id, { onDelete: "cascade" }),
    variantId: integer("variant_id")
      .notNull()
      .references(() => productVariants.id, { onDelete: "cascade" }),
    /** The amount the shopper usually takes — what one press puts in the bag. */
    quantity: integer("quantity").notNull().default(1),
    createdAt: timestamp("created_at", { withTimezone: true }).notNull().defaultNow(),
  },
  table => [
    uniqueIndex("frequent_items_user_product_variant_unique").on(table.userId, table.productId, table.variantId),
    index("frequent_items_user_idx").on(table.userId),
    check("frequent_items_quantity_range", sql`${table.quantity} between 1 and 99`),
  ]
);

/**
 * What an account starts every order from (0088, on the owner's word): the
 * default delivery address and the default way to pay, chosen in Settings.
 * `Shared/commerce/customerDefaults.ts` is the rule.
 *
 * A table of its own rather than columns on `customer_preferences`, for the
 * minutes between a deploy and the paste: Drizzle names every column it knows,
 * so one missing column would fail every read of the preferences, and the
 * language, the area and the bag ride on those. A missing table reads as "no
 * default" instead. The address is `set null`, so deleting it leaves the
 * account with none rather than a dangling id.
 */
export const customerDefaults = pgTable(
  "customer_defaults",
  {
    userId: integer("user_id")
      .primaryKey()
      .references(() => users.id, { onDelete: "cascade" }),
    addressId: integer("address_id").references(() => customerAddresses.id, { onDelete: "set null" }),
    paymentMethod: varchar("payment_method", { length: 16 }).$type<PaymentMethod>().notNull().default("cod"),
    updatedAt: timestamp("updated_at", { withTimezone: true }).notNull().defaultNow().$onUpdate(() => new Date()),
  },
  table => [
    check("customer_defaults_payment_check", sql`${table.paymentMethod} in ('cod', 'knet', 'card', 'apple_pay')`),
  ]
);

/**
 * The online ways a store lets its shoppers pay (migration 0093, on the
 * owner's word): KNET, a card and Apple Pay, any of them. Cash is not here —
 * it is the store's own `vendors.accepts_cod` and `cod_ceiling`, as it always
 * was. **A store with no row takes all three**, so nothing changes for a
 * store until it chooses (`Shared/commerce/storePayments.ts`). A table of its
 * own rather than a column on `vendors`, for the paste window: every read of
 * a store names every column Drizzle knows.
 */
export const vendorPaymentMethods = pgTable(
  "vendor_payment_methods",
  {
    vendorId: integer("vendor_id").primaryKey().notNull(),
    onlineMethods: text("online_methods").array().$type<OnlineMethod[]>().notNull().default(sql`'{}'`),
    updatedAt: timestamp("updated_at", { withTimezone: true }).notNull().defaultNow().$onUpdate(() => new Date()),
  },
  table => [
    check("vendor_payment_methods_known", sql`${table.onlineMethods} <@ ARRAY['knet','card','apple_pay']::text[]`),
    foreignKey({ name: "vendor_payment_methods_vendor_id_fk", columns: [table.vendorId], foreignColumns: [vendors.id] }).onDelete("cascade"),
  ]
);

/**
 * The feature switchboard (2.3): one row per feature an administrator has
 * changed. A feature with no row is on — a fresh database behaves exactly as
 * it did before switches existed — so the table records decisions, not a
 * default copied into every installation.
 *
 * The key is text rather than an enum: the list of features lives in
 * `Shared/features.ts`, and a build that drops one should read past its row
 * rather than fail on a value its enum no longer has.
 */
export const featureSwitches = pgTable("feature_switches", {
  key: varchar("key", { length: 64 }).primaryKey(),
  enabled: boolean("enabled").notNull(),
  updatedBy: integer("updated_by").references(() => users.id, { onDelete: "set null" }),
  updatedAt: timestamp("updated_at", { withTimezone: true }).defaultNow().notNull(),
});

/**
 * Numbers an administrator sets without a deploy — the feature switches'
 * sibling (3.1.15: the product-link commission is "admin-configurable").
 * `Shared/settings.ts` names every key with its default and its bounds, so a
 * row that is absent reads as the default and a value out of bounds is
 * refused before it is written. Text, because a setting is a percentage today
 * and may be something else tomorrow, and the shared rule parses it.
 */
export const platformSettings = pgTable("platform_settings", {
  key: varchar("key", { length: 64 }).primaryKey(),
  value: varchar("value", { length: 200 }).notNull(),
  updatedBy: integer("updated_by").references(() => users.id, { onDelete: "set null" }),
  updatedAt: timestamp("updated_at", { withTimezone: true }).defaultNow().notNull(),
});

/**
 * Invoices and credit notes (3.6.6), one ledger.
 *
 * **Issued, never edited.** `document` is the whole invoice as it was issued —
 * issuer, sellers, buyer, lines, totals — frozen as JSON, because an invoice
 * is a statement made on a date and a re-render against today's store details
 * would be a different statement with the old number on it. A refund is a
 * credit note pointing at the invoice, never a change to it.
 *
 * **Kept.** The order reference is `restrict`, so an order that has been
 * invoiced cannot be deleted out from under its invoice; the snapshot means
 * nothing else needs keeping alongside it.
 *
 * One invoice per order (a partial unique index), one credit note per return
 * — the second press of either finds the first rather than minting another
 * number.
 */
export const invoices = pgTable(
  "invoices",
  {
    id: serial("id").primaryKey(),
    /** `INV-2026-000042` / `CRN-2026-000007`, gap-free within its series. */
    number: varchar("number", { length: 32 }).notNull(),
    /** `invoice` or `credit_note`. */
    kind: varchar("kind", { length: 16 }).notNull(),
    orderId: integer("order_id").notNull().references(() => orders.id, { onDelete: "restrict" }),
    /** The invoice a credit note reverses part of. Null on an invoice. */
    creditsInvoiceId: integer("credits_invoice_id").references((): AnyPgColumn => invoices.id, { onDelete: "restrict" }),
    /** The return a credit note settles, when it came from one. */
    returnRequestId: integer("return_request_id").references(() => returnRequests.id, { onDelete: "set null" }),
    /** The document's total, for listing without opening the JSON. */
    total: numeric("total", { precision: 12, scale: 3 }).notNull(),
    issuedAt: timestamp("issued_at", { withTimezone: true }).notNull().defaultNow(),
    document: jsonb("document").notNull(),
    /**
     * The random code printed on the document beside its QR, which lets anybody
     * holding the paper confirm it is genuine (3.6.6). Random rather than
     * derived from a secret, so rotating `JWT_SECRET` cannot invalidate every
     * invoice ever printed. Null only on a document issued before codes existed,
     * which gets one the first time it is read.
     */
    verifyCode: varchar("verify_code", { length: 16 }),
  },
  table => [
    uniqueIndex("invoices_number_unique").on(table.number),
    uniqueIndex("invoices_one_per_order").on(table.orderId).where(sql`${table.kind} = 'invoice'`),
    uniqueIndex("invoices_one_per_return").on(table.returnRequestId).where(sql`${table.returnRequestId} is not null`),
    index("invoices_issued_idx").on(table.issuedAt),
  ],
);

/**
 * The last number issued in each series.
 *
 * A counter rather than a Postgres sequence, because a sequence is not
 * transactional: a rolled-back insert burns its number and leaves a gap, and a
 * gap in an invoice series is exactly what an auditor asks about. Incremented
 * inside the transaction that writes the invoice, so the row lock is the
 * ordering and a rollback gives the number back.
 */
export const invoiceCounters = pgTable("invoice_counters", {
  series: varchar("series", { length: 16 }).primaryKey(),
  last: integer("last").notNull(),
});

/**
 * How the delivery went, rated apart from what was delivered (3.4.4).
 *
 * A product review is about the thing; this is about the van. Folding the two
 * into one star row is how a lamp gets one star because the driver was late,
 * and a seller is punished for a company they do not employ.
 *
 * **Anchored to a parcel, not to a line or an order.** A parcel — one seller's
 * goods to one door — is what one driver carried, so it is what one rating can
 * honestly be about. `parcel_key` is the same derived key the dispatch board
 * names a parcel by; there is still no `parcels` table.
 *
 * **The carrier is frozen at the moment of rating**, beside the seller, so a
 * company's score is about the parcels it actually carried and survives a
 * parcel being reassigned or a company being retired. `set null` everywhere but
 * the order: an order erased takes its ratings with it, the way a review goes
 * with its line.
 */
export const deliveryRatings = pgTable(
  "delivery_ratings",
  {
    id: serial("id").primaryKey(),
    orderId: integer("order_id")
      .notNull()
      .references(() => orders.id, { onDelete: "cascade" }),
    userId: integer("user_id")
      .notNull()
      .references(() => users.id, { onDelete: "cascade" }),
    parcelKey: varchar("parcel_key", { length: 600 }).notNull(),
    vendorId: integer("vendor_id").references(() => vendors.id, { onDelete: "set null" }),
    vendorName: varchar("vendor_name", { length: 255 }),
    /** Who carried it. Null is the seller delivering it themselves. */
    courierId: integer("courier_id").references(() => couriers.id, { onDelete: "set null" }),
    /**
     * One to five whole stars — the same scale as a product review. Since the
     * three parts below exist it is their average, rounded, so every report
     * that reads one figure goes on working; a rating given before them keeps
     * its one figure and none of the parts.
     */
    rating: integer("rating").notNull(),
    /** The three things the document names (3.4.4), one to five stars each. */
    speed: smallint("speed"),
    condition: smallint("condition"),
    conduct: smallint("conduct"),
    comment: varchar("comment", { length: 500 }),
    createdAt: timestamp("created_at", { withTimezone: true }).notNull().defaultNow(),
    updatedAt: timestamp("updated_at", { withTimezone: true }).notNull().defaultNow().$onUpdate(() => new Date()),
  },
  table => [
    check(
      "delivery_ratings_parts_range",
      sql`(${table.speed} is null or ${table.speed} between 1 and 5) and (${table.condition} is null or ${table.condition} between 1 and 5) and (${table.conduct} is null or ${table.conduct} between 1 and 5)`,
    ),
    uniqueIndex("delivery_ratings_parcel_unique").on(table.orderId, table.parcelKey),
    index("delivery_ratings_courier_idx").on(table.courierId, table.createdAt),
    index("delivery_ratings_vendor_idx").on(table.vendorId, table.createdAt),
  ]
);

/**
 * A parcel that arrived damaged, charged to whoever was carrying it (3.4.2).
 *
 * The requirement is that damage in transit is borne by the delivery company,
 * which makes this a ledger of what a company owes as much as a complaints box:
 * an accepted claim's `awarded_amount` is money the company is liable for, and
 * the dispatch page sums it per company.
 *
 * **The claim is capped by what was frozen**, not by what anybody types: the
 * lines named in `line_ids` are read back and their `line_total`s are the
 * ceiling, so a claim for a KWD 4.900 bottle of oil cannot be written for 400.
 *
 * **One open claim per parcel**, by partial unique index rather than a
 * read-then-insert two tabs can beat. A rejected or decided claim falls out of
 * it, so a parcel can be claimed again with better evidence.
 *
 * **The company has a say before NetLet decides.** `courier_response` is their
 * account of it, written from their own board — a liability assigned without
 * the liable party ever being asked is how a delivery company stops agreeing
 * to carry for a marketplace.
 */
export const damageClaims = pgTable(
  "damage_claims",
  {
    id: serial("id").primaryKey(),
    orderId: integer("order_id")
      .notNull()
      .references(() => orders.id, { onDelete: "cascade" }),
    parcelKey: varchar("parcel_key", { length: 600 }).notNull(),
    vendorId: integer("vendor_id").references(() => vendors.id, { onDelete: "set null" }),
    vendorName: varchar("vendor_name", { length: 255 }),
    /** Who was carrying it, frozen at filing: the party the claim is against. */
    courierId: integer("courier_id").references(() => couriers.id, { onDelete: "set null" }),
    filedBy: integer("filed_by").references(() => users.id, { onDelete: "set null" }),
    /** `shopper`, `seller` or `admin` — who saw the damage, which weighs on a decision. */
    filedAs: varchar("filed_as", { length: 20 }).notNull(),
    /** The damaged lines of the parcel, by `order_items.id`. */
    lineIds: jsonb("line_ids").$type<number[]>().notNull(),
    claimedAmount: numeric("claimed_amount", { precision: 12, scale: 3 }).notNull(),
    description: text("description").notNull(),
    /** A link to a photograph. NetLet has no upload pipeline, so it is a link. */
    evidenceUrl: varchar("evidence_url", { length: 2000 }),
    courierResponse: text("courier_response"),
    courierRespondedAt: timestamp("courier_responded_at", { withTimezone: true }),
    /** `open`, `accepted` or `rejected`. */
    status: varchar("status", { length: 20 }).notNull().default("open"),
    awardedAmount: numeric("awarded_amount", { precision: 12, scale: 3 }),
    decisionNote: varchar("decision_note", { length: 500 }),
    decidedBy: integer("decided_by").references(() => users.id, { onDelete: "set null" }),
    decidedAt: timestamp("decided_at", { withTimezone: true }),
    createdAt: timestamp("created_at", { withTimezone: true }).notNull().defaultNow(),
    updatedAt: timestamp("updated_at", { withTimezone: true }).notNull().defaultNow().$onUpdate(() => new Date()),
  },
  table => [
    uniqueIndex("damage_claims_open_unique").on(table.orderId, table.parcelKey).where(sql`${table.status} = 'open'`),
    index("damage_claims_courier_idx").on(table.courierId, table.status),
    index("damage_claims_order_idx").on(table.orderId),
  ]
);

/* --------------------------------------------------------- price offers --- */

/**
 * A shopper asking the seller for a better price, and the seller's answer.
 *
 * Requirement 3.1.13. The rules are in `Shared/commerce/priceOffers.ts` and are
 * pure; this is where the negotiation lives.
 *
 * **Four stored states, two derived.** `expired` comes from `expires_at` and
 * `used` from `used_on_order_id`, neither of them stored — a stored `expired`
 * needs a job to go round and write it, and until that job runs the row claims
 * a price is still good when it is not. The same decision the discount permit
 * makes, for the same reason.
 *
 * **The cart still stores no price.** A granted price is a fact about a shopper
 * and a variant, so the cart and the order look it up rather than carrying it:
 * `cart_items` is untouched, and "a cart is a list of intentions" survives
 * intact. The order freezes the resolved figure the way it freezes every other.
 */
export const priceOffers = pgTable(
  "price_offers",
  {
    id: serial("id").primaryKey(),
    /*
     * Signed in, always. A grant is attached to an account because a discount
     * somebody can collect again by clearing their cookies is not a discount,
     * and an anonymous cart token is not an identity.
     */
    userId: integer("user_id")
      .notNull()
      .references(() => users.id, { onDelete: "cascade" }),
    /*
     * The variant rather than the product: two sizes of the same thing are two
     * prices, and a discount agreed on the large one is not an answer about
     * the small one. Cascade, because a price for a variant that no longer
     * exists cannot be honoured.
     */
    variantId: integer("variant_id")
      .notNull()
      .references(() => productVariants.id, { onDelete: "cascade" }),
    productId: integer("product_id").references(() => products.id, { onDelete: "set null" }),
    vendorId: integer("vendor_id").references(() => vendors.id, { onDelete: "set null" }),
    /** Copied, so an answered request still names what it was about. */
    productTitle: varchar("product_title", { length: 255 }).notNull(),
    /**
     * What the shelf said when the shopper asked.
     *
     * Frozen for the reason an order line freezes its price: the seller is
     * answering a question about a number, and if the catalog moves underneath
     * them the inbox would quietly rewrite what they were asked.
     */
    listPrice: numeric("list_price", { precision: 12, scale: 3 }).notNull(),
    /** What the shopper asked to pay, per unit. */
    askedPrice: numeric("asked_price", { precision: 12, scale: 3 }).notNull(),
    /** How many they said they wanted — context for the seller, not a reservation. */
    quantity: integer("quantity").notNull().default(1),
    /** What the shopper wrote, and what the seller wrote back. */
    shopperNote: text("shopper_note"),
    vendorNote: text("vendor_note"),
    status: varchar("status", { length: 20 }).notNull().default("pending"),
    /** The seller's answer, per unit. Null until they give one. */
    offeredPrice: numeric("offered_price", { precision: 12, scale: 3 }),
    /**
     * When this stops meaning anything — the seller's deadline to reply while
     * it is pending, the shopper's deadline to buy once it is answered.
     */
    expiresAt: timestamp("expires_at", { withTimezone: true }),
    answeredAt: timestamp("answered_at", { withTimezone: true }),
    answeredBy: integer("answered_by").references(() => users.id, { onDelete: "set null" }),
    /** Set null rather than cascade: spending it is a fact even if the order goes. */
    usedOnOrderId: integer("used_on_order_id").references(() => orders.id, { onDelete: "set null" }),
    /**
     * Who began it (migration 0094, on the owner's word): the shopper asking,
     * or the store sending a price to a cart its product is in. A store's is
     * born `offered`, with what was asked the price it sent, and never names
     * the shopper to the store. **Read through `offerStarts.ts`**, never by a
     * plain `select()` of this table: Drizzle names every column it knows, so
     * a read that knows this one fails until 0094 is pasted.
     */
    startedBy: varchar("started_by", { length: 8 }).notNull().default("shopper"),
    createdAt: timestamp("created_at", { withTimezone: true }).notNull().defaultNow(),
    updatedAt: timestamp("updated_at", { withTimezone: true }).notNull().defaultNow().$onUpdate(() => new Date()),
  },
  table => [
    check("price_offers_started_by_check", sql`${table.startedBy} in ('shopper', 'store')`),
    /*
     * One live request per shopper per variant, enforced here rather than by a
     * check in application code: two browser tabs are enough to make a
     * read-then-insert race, and a seller looking at the same question twice
     * is the kind of noise that makes them stop reading the inbox.
     */
    uniqueIndex("price_offers_open_unique")
      .on(table.userId, table.variantId)
      .where(sql`${table.status} in ('pending', 'offered') and ${table.usedOnOrderId} is null`),
    index("price_offers_vendor_idx").on(table.vendorId, table.status, table.createdAt),
    index("price_offers_user_idx").on(table.userId, table.createdAt),
    index("price_offers_variant_idx").on(table.variantId),
  ]
);

/* ---------------------------------------------------------------- orders --- */

/**
 * A purchase, and the point at which intentions become obligations.
 *
 * `carts` holds no prices on purpose — a cart is a list of intentions, and the
 * price is whatever the variant costs when the shopper looks. Freezing it is
 * *this* table's job, and it happens once, here, at placement.
 *
 * Almost everything about the shopper is copied rather than joined. `userId`
 * is nullable because guest checkout is a real case, and `email` is stored
 * beside it because an account can be deleted and an order that has lost who
 * placed it has lost the thing it was for. The delivery address is copied for
 * the same reason in the other direction: somebody correcting a typo in their
 * address next March must not rewrite where a parcel was sent last September.
 */
export const orders = pgTable(
  "orders",
  {
    id: serial("id").primaryKey(),
    /**
     * What a shopper quotes on the phone.
     *
     * Not the serial id: that tells anyone who orders twice exactly how many
     * orders NetLet took in between, which is nobody's business and is the
     * first number a competitor would collect.
     */
    reference: varchar("reference", { length: 24 }).notNull(),
    userId: integer("user_id").references(() => users.id, { onDelete: "set null" }),
    /** Null for an order placed by an account made with a phone alone (0077). */
    email: varchar("email", { length: 320 }),
    status: orderStatus("status").notNull().default("pending_payment"),
    currency: varchar("currency", { length: 3 }).notNull().default("KWD"),

    /* Money, frozen. `grandTotal` is stored rather than derived because it is
       what was charged — a later change to how totals are computed must not
       silently restate an old invoice. */
    itemsTotal: numeric("items_total", { precision: 12, scale: 3 }).notNull(),
    deliveryTotal: numeric("delivery_total", { precision: 12, scale: 3 }).notNull().default("0.000"),
    grandTotal: numeric("grand_total", { precision: 12, scale: 3 }).notNull(),
    /** NetLet's cut across every line, for reporting without a re-sum. */
    commissionTotal: numeric("commission_total", { precision: 12, scale: 3 }).notNull().default("0.000"),
    /**
     * Loyalty points spent on this order, and what they took off (3.1.15).
     *
     * Frozen beside every other figure, for the reason the commission rate is:
     * an order is an obligation and what the shopper was charged is not
     * recomputed later. `grand_total` is already net of `points_value`, so the
     * column that says what is owed needs no arithmetic to read.
     *
     * **It comes out of NetLet's cut and never the seller's.** No line changes:
     * `line_total`, `commission_amount` and `vendor_net` are what they would
     * have been, so a seller is paid the same whether or not the shopper spent
     * points. A marketing scheme funded out of somebody else's revenue is one
     * they never agreed to.
     */
    pointsSpent: integer("points_spent").notNull().default(0),
    pointsValue: numeric("points_value", { precision: 12, scale: 3 }).notNull().default("0.000"),
    /**
     * The discount code and the gift card this order was settled with (3.2.3).
     *
     * The code is copied rather than joined, for the reason every other fact
     * on an order is: a code can be deleted or its terms changed, and an order
     * from last year still has to say what was taken off and why. `grand_total`
     * is already net of both.
     */
    discountCode: varchar("discount_code", { length: 40 }),
    discountValue: numeric("discount_value", { precision: 12, scale: 3 }).notNull().default("0.000"),
    giftCardCode: varchar("gift_card_code", { length: 40 }),
    giftCardValue: numeric("gift_card_value", { precision: 12, scale: 3 }).notNull().default("0.000"),
    /**
     * The affiliate whose link brought this order (3.7), and their rate at the
     * moment of sale — frozen beside it for the reason the commission rate is:
     * raising an affiliate's rate in October must not change what they earned
     * in September.
     */
    affiliateId: integer("affiliate_id").references((): AnyPgColumn => affiliates.id, { onDelete: "set null" }),
    affiliateRate: numeric("affiliate_rate", { precision: 5, scale: 2 }),
    /** The standing order this was placed by (3.1.19), so the seller can tell a repeat from a new customer. */
    subscriptionId: integer("subscription_id").references((): AnyPgColumn => subscriptions.id, { onDelete: "set null" }),
    /**
     * Placed by a member (4.1), frozen like every other fact about the sale:
     * the dispatch board puts these parcels first, and a membership ending
     * next month must not move a parcel already promised priority.
     */
    member: boolean("member").notNull().default(false),
    /**
     * The delivery a member did not pay (4.1). The sellers' fees stand in the
     * breakdown beside it, each with its own `waived`; this is the sum NetLet
     * carries, so the cost of the programme is one column to add up.
     */
    deliveryWaived: numeric("delivery_waived", { precision: 12, scale: 3 }).notNull().default("0.000"),
    /**
     * Who charged what to deliver, frozen beside the total.
     *
     * An order is an obligation, so the breakdown is copied the way the
     * commission rate is: recomputing last year's delivery against today's
     * fees is how a refund comes out at a different figure from the payment.
     * A list rather than a third table, for the reason the per-vendor view of
     * an order is derived from its lines rather than stored twice.
     */
    /**
     * How the shopper said they would pay.
     *
     * Only `cod` today, and the order stays `pending_payment` until somebody
     * records that the driver collected — nothing is authorised or captured,
     * so marking it paid at checkout would record a payment that has not
     * happened, which the finance panel would then report as revenue.
     */
    paymentMethod: varchar("payment_method", { length: 20 }),
    /** When the cash actually arrived, which is what makes the order paid. */
    paymentCollectedAt: timestamp("payment_collected_at", { withTimezone: true }),
    /**
     * What each parcel cost, frozen beside the total.
     *
     * A parcel is a seller *and a destination* (3.2.6), so one seller asked
     * for two doors appears twice. `destinationLabel` is optional rather than
     * required because every order placed before a basket could go to two
     * doors has a breakdown without one, and a row that reads as missing is
     * honest where a backfilled "Home" would be an invention.
     */
    deliveryBreakdown: jsonb("delivery_breakdown").$type<
      { vendorId: number | null; vendorName: string; destinationLabel?: string | null; fee: string }[] | null
    >(),

    /* Where it goes, as it was given. */
    contactName: varchar("contact_name", { length: 160 }),
    contactPhone: varchar("contact_phone", { length: 32 }),
    deliveryZoneId: varchar("delivery_zone_id", { length: 32 }),
    addressLine: text("address_line"),
    addressNotes: text("address_notes"),
    /** The pin the shopper dropped at checkout (3.2.7), copied like the rest. */
    deliveryPin: jsonb("delivery_pin").$type<{ lat: number; lng: number } | null>(),
    /**
     * The address's parts as given at checkout, frozen like the line beside
     * it — one document rather than eight columns, because an order keeps a
     * copy and never edits it. Null on every order placed before parts.
     */
    deliveryAddressParts: jsonb("delivery_address_parts").$type<AddressParts | null>(),

    placedAt: timestamp("placed_at", { withTimezone: true }).notNull().defaultNow(),
    updatedAt: timestamp("updated_at", { withTimezone: true }).notNull().defaultNow().$onUpdate(() => new Date()),
  },
  table => [
    uniqueIndex("orders_reference_unique").on(table.reference),
    index("orders_user_id_idx").on(table.userId),
    index("orders_status_idx").on(table.status),
    index("orders_placed_idx").on(table.placedAt),
  ]
);

/**
 * One line of an order, frozen at the moment of sale.
 *
 * Every reference out of this table is `set null`, and every fact that matters
 * is copied beside it. A product can be deleted, a variant renamed, a vendor
 * removed — and an order from last year still has to render, still has to be
 * refundable, and still has to say what was actually bought at what price. A
 * line that renders as "(deleted product) × 2" has lost the record.
 *
 * The commission rate is copied for the same reason and it matters more:
 * raising a vendor's rate in October must not change what they were owed in
 * September. `commissionAmount` is the money; the percent and fixed beside it
 * are so a statement can say *why* rather than only how much.
 */
export const orderItems = pgTable(
  "order_items",
  {
    id: serial("id").primaryKey(),
    orderId: integer("order_id").notNull().references(() => orders.id, { onDelete: "cascade" }),
    /** Denormalised: per-vendor views and payouts both need it, and the
        vendor row can go away while the obligation does not. */
    vendorId: integer("vendor_id").references(() => vendors.id, { onDelete: "set null" }),
    productId: integer("product_id").references(() => products.id, { onDelete: "set null" }),
    variantId: integer("variant_id").references(() => productVariants.id, { onDelete: "set null" }),

    /* What was bought, as it read on the day. */
    vendorName: varchar("vendor_name", { length: 160 }),
    productTitle: varchar("product_title", { length: 255 }).notNull(),
    variantTitle: varchar("variant_title", { length: 255 }),
    sku: varchar("sku", { length: 120 }),

    unitPrice: numeric("unit_price", { precision: 12, scale: 3 }).notNull(),
    quantity: integer("quantity").notNull(),
    lineTotal: numeric("line_total", { precision: 12, scale: 3 }).notNull(),

    /* The rate that was in force, and what it came to. */
    commissionPercent: numeric("commission_percent", { precision: 5, scale: 2 }).notNull().default("0.00"),
    commissionFixed: numeric("commission_fixed", { precision: 12, scale: 3 }).notNull().default("0.000"),
    commissionAmount: numeric("commission_amount", { precision: 12, scale: 3 }).notNull().default("0.000"),
    /** What the vendor is owed for this line: line total less commission. */
    vendorNet: numeric("vendor_net", { precision: 12, scale: 3 }).notNull().default("0.000"),

    /*
     * Whether this line was sold before the goods existed, and when it was
     * promised for.
     *
     * Frozen beside the price for the same reason the commission rate is: an
     * order is an obligation, and what the shopper was told at the moment of
     * sale is the fact a complaint or a refund is measured against. A vendor
     * moving the expected date in October must not rewrite what was promised
     * in September — they can still say so, but the order records what was
     * agreed.
     *
     * `fulfilment` stays the same lifecycle. A pre-ordered line sits at
     * `pending` for longer; it does not need a state of its own, and adding
     * one would put the same fact in two places.
     */
    preordered: boolean("preordered").notNull().default(false),
    preorderReleaseAt: timestamp("preorder_release_at", { withTimezone: true }),
    /**
     * The NetLet centre this line came off, frozen at the sale (4.2), or null
     * when the seller ships it: handing a variant back to its seller must not
     * move a parcel already sold from NetLet's warehouse.
     */
    centreId: integer("centre_id").references((): AnyPgColumn => fulfilmentCentres.id, { onDelete: "restrict" }),
    /**
     * The bundle this line was sold as part of (3.3.11).
     *
     * Copied beside the price for the reason everything else here is: a bundle
     * can be withdrawn or re-priced, and an order from last year still has to
     * say what was bought and why it cost what it did.
     */
    bundleId: integer("bundle_id").references(() => bundles.id, { onDelete: "set null" }),
    bundleName: varchar("bundle_name", { length: 200 }),
    /**
     * Where this line went, when it did not go where the order went (3.2.6).
     *
     * Copied rather than referenced, for the reason the price and the
     * commission rate are: an address edited in March must not rewrite where a
     * parcel was sent in September, and an address deleted must not leave an
     * order unable to say where it went.
     *
     * One jsonb column rather than six, because it is read as a whole and
     * never filtered on, and because it is null on nearly every line there
     * will ever be — the order's own address columns already say where the
     * rest went, and copying them onto every line would store one fact twice.
     */
    destination: jsonb("destination").$type<{
      label: string;
      contactName: string | null;
      contactPhone: string | null;
      governorate: string | null;
      addressLine: string | null;
      addressNotes: string | null;
      /* Absent on every line frozen before pins existed (3.2.7). */
      pin?: { lat: number; lng: number } | null;
    } | null>(),
    /**
     * Which delivery company was asked to carry this (2.2, 3.4.2).
     *
     * On the line rather than on the order, because a parcel is a seller and a
     * destination: one order can be three parcels leaving three warehouses for
     * two doors, and they are not all carried by the same van. Every line in
     * one parcel is written together, so a parcel is never half-assigned.
     *
     * `set null` — a delivery company NetLet stops working with leaves its
     * parcels unassigned rather than taking the order's history with it.
     */
    courierId: integer("courier_id").references(() => couriers.id, { onDelete: "set null" }),
    /**
     * Which of the company's people collected it (3.4.3), so the shopper can be
     * shown where *that* driver is while it is in transit. Set when a courier
     * marks the parcel collected; null when an administrator moved it, or
     * before anybody has.
     */
    carriedBy: integer("carried_by").references(() => users.id, { onDelete: "set null" }),
    /**
     * Who shared the link to this product that the sale came through, and
     * the product-link rate at that moment (3.1.14 track a) — frozen beside
     * the line for the reason its commission rate is. Null on a line nobody's
     * link brought. `set null`: an account closed later does not unwrite what
     * it earned.
     */
    referrerId: integer("referrer_id").references(() => users.id, { onDelete: "set null" }),
    referralRate: numeric("referral_rate", { precision: 5, scale: 2 }),
    /**
     * The store's affiliate rate on this line, frozen at the sale when an
     * affiliate's link brought the order and the product was offered to
     * affiliates (3.7.1). The share is part of `commission_amount` — the
     * store pays it the way it pays NetLet, and NetLet passes it on — so
     * `commission + vendor_net = line_total` still holds on every line.
     */
    affiliateVendorPercent: numeric("affiliate_vendor_percent", { precision: 5, scale: 2 }),
    /** Fast or regular, as chosen at the sale (3.2.5); a fast line is its own parcel. */
    deliveryChoice: varchar("delivery_choice", { length: 8 }).notNull().default("regular"),
    /**
     * The line's own discount code (migration 0074), frozen at the sale:
     * which, as typed, and what it took. `line_total` is already net of it —
     * what the shopper pays for this line — so a refund, the driver's figure
     * and the finance panel need nothing new; `discount_amount` is what it
     * says beside the line, and the reference is `set null` with the code's
     * words copied, for the reason every fact on a line is.
     */
    discountCodeId: integer("discount_code_id").references(() => discountCodes.id, { onDelete: "set null" }),
    discountCode: varchar("discount_code", { length: 40 }),
    discountAmount: numeric("discount_amount", { precision: 12, scale: 3 }).notNull().default("0"),
    /**
     * How big and how heavy, frozen at the sale.
     *
     * Copied for the reason the price is: the vehicle is decided from these,
     * and a dispatcher has to be able to ask what was agreed to be carried
     * even after the product has been deleted or the seller has re-measured
     * it. It also means dispatch needs no join to the catalog at all.
     *
     * Null on both is ordinary and is shown as "we do not know" rather than as
     * "small" — guessing small is how a sofa gets sent on a motorcycle.
     */
    sizeClass: varchar("size_class", { length: 20 }),
    weightGrams: integer("weight_grams"),

    fulfilment: fulfilmentStatus("fulfilment").notNull().default("pending"),
    /*
     * When the goods actually arrived.
     *
     * Two features were standing `updatedAt` in for this — the return window
     * and, later, review eligibility — and both carried a comment saying it
     * was one line to change when the column landed. This is that line.
     *
     * It is a *date*, not a restatement of `fulfilment`, and the two are
     * deliberately allowed to disagree: a line that was delivered and then
     * returned reads `returned` today while keeping the date it arrived. That
     * is what lets somebody review a product they sent back, which is the most
     * useful review on the shelf.
     */
    deliveredAt: timestamp("delivered_at", { withTimezone: true }),
    createdAt: timestamp("created_at", { withTimezone: true }).notNull().defaultNow(),
    updatedAt: timestamp("updated_at", { withTimezone: true }).notNull().defaultNow().$onUpdate(() => new Date()),
  },
  table => [
    index("order_items_order_id_idx").on(table.orderId),
    index("order_items_vendor_id_idx").on(table.vendorId),
    index("order_items_fulfilment_idx").on(table.fulfilment),
  ]
);

/* --------------------------------------------------------------- bundles --- */

/**
 * Several things sold together for less than the sum of them (3.3.11).
 *
 * **A bundle is not a product.** It has no stock, no variants and no page to
 * be bought from: buying one puts its members in the basket as ordinary lines,
 * so the stock take, the delivery split, the commission and the fulfilment
 * state all keep working with nothing new to understand.
 *
 * `vendor_id` is null for one NetLet put together, which is how a bundle spans
 * two shops. A seller's own bundle carries theirs — and that is also whose
 * Ministry discount permit governs it, because a bundle price is an advertised
 * saving and `Shared/commerce/bundles.ts` says so.
 */
export const bundles = pgTable(
  "bundles",
  {
    id: serial("id").primaryKey(),
    name: varchar("name", { length: 200 }).notNull(),
    nameAr: varchar("name_ar", { length: 200 }),
    /** Null means NetLet's own, which is the cross-vendor case. */
    vendorId: integer("vendor_id").references(() => vendors.id, { onDelete: "cascade" }),
    /** What the whole set costs together. The saving is this against the sum. */
    bundlePrice: numeric("bundle_price", { precision: 12, scale: 3 }).notNull(),
    /**
     * Whether it is on the shelf.
     *
     * A flag here rather than a window, unlike the discount permit: a bundle is
     * merchandising somebody turns on and off, and the *permit* is what carries
     * a date — which is checked on the read, so a lapsed one takes the bundle
     * down without anybody editing this.
     */
    active: boolean("active").notNull().default(true),
    createdAt: timestamp("created_at", { withTimezone: true }).notNull().defaultNow(),
    updatedAt: timestamp("updated_at", { withTimezone: true }).notNull().defaultNow().$onUpdate(() => new Date()),
  },
  table => [index("bundles_vendor_idx").on(table.vendorId, table.active)]
);

/**
 * What is in one.
 *
 * Cascade from the variant: a bundle naming something that no longer exists
 * cannot be priced, and leaving it would put a broken set on the shelf.
 */
export const bundleItems = pgTable(
  "bundle_items",
  {
    id: serial("id").primaryKey(),
    bundleId: integer("bundle_id").notNull().references(() => bundles.id, { onDelete: "cascade" }),
    variantId: integer("variant_id").notNull().references(() => productVariants.id, { onDelete: "cascade" }),
    quantity: integer("quantity").notNull().default(1),
    position: integer("position").notNull().default(0),
  },
  table => [uniqueIndex("bundle_items_unique").on(table.bundleId, table.variantId)]
);

/**
 * A store's answer to a set another store made with its products (3.3.11,
 * "with other sellers' products by arrangement"; migration 0091, approved by
 * the owner).
 *
 * **Waiting is the absence of a row.** Every store whose product is in a set
 * that another store owns is asked; the row is its answer, `agreed` or
 * `declined`. A set is on sale only while every store asked has agreed, and
 * the rows go when its price or items change, so a store is never held to a
 * set it did not see. Read through `Shared/commerce/bundles.ts`'s
 * `bundleAgreement`, which also covers a product moved to another store: that
 * store has no row, so the set waits for it.
 */
export const bundleAgreements = pgTable(
  "bundle_agreements",
  {
    id: serial("id").primaryKey(),
    bundleId: integer("bundle_id").notNull().references(() => bundles.id, { onDelete: "cascade" }),
    vendorId: integer("vendor_id").notNull().references(() => vendors.id, { onDelete: "cascade" }),
    /** `agreed` or `declined` (a check); waiting has no row. */
    state: varchar("state", { length: 10 }).notNull(),
    /** The store's words to the store that asked; needed to decline. */
    note: text("note"),
    decidedBy: integer("decided_by").references(() => users.id, { onDelete: "set null" }),
    decidedAt: timestamp("decided_at", { withTimezone: true }).notNull().defaultNow(),
  },
  table => [
    uniqueIndex("bundle_agreements_unique").on(table.bundleId, table.vendorId),
    index("bundle_agreements_vendor_idx").on(table.vendorId),
    check("bundle_agreements_state_check", sql`${table.state} in ('agreed', 'declined')`),
  ],
);

/* ---------------------------------------------------- seller applications --- */

/**
 * Somebody asking to sell on NetLet (3.3.1).
 *
 * A store could only exist because an administrator made one, so every seller
 * arrived through a conversation. This is the self-serve path: a shopper fills
 * this in, an administrator approves it, and approving is what creates the
 * vendor and the membership.
 *
 * **One open application per account**, enforced by a partial unique index
 * rather than a check in application code: two tabs beat a read-then-insert,
 * and a reviewer reading the same store twice is how they stop reading the
 * queue. Approved and rejected rows fall out of the index, so somebody whose
 * application was rejected can correct it and send another, and somebody who
 * already has a store can apply for a second one.
 *
 * Nothing here is a document. NetLet has no upload pipeline — a vendor types
 * an image URL for a product for the same reason — so these are links, and
 * `applicationProblems` refuses one that is not https.
 */
export const vendorApplications = pgTable(
  "vendor_applications",
  {
    id: serial("id").primaryKey(),
    /** Who is asking. Cascade: an account that goes takes its application. */
    userId: integer("user_id")
      .notNull()
      .references(() => users.id, { onDelete: "cascade" }),
    storeName: varchar("store_name", { length: 160 }).notNull(),
    storeNameAr: varchar("store_name_ar", { length: 160 }),
    contactEmail: varchar("contact_email", { length: 320 }),
    contactPhone: varchar("contact_phone", { length: 32 }),
    governorate: varchar("governorate", { length: 32 }),
    addressLine: varchar("address_line", { length: 300 }),
    licenceNumber: varchar("licence_number", { length: 64 }),
    licenceExpiresAt: timestamp("licence_expires_at", { withTimezone: true }),
    licenceDocUrl: varchar("licence_doc_url", { length: 2000 }),
    identityDocUrl: varchar("identity_doc_url", { length: 2000 }),
    payoutIban: varchar("payout_iban", { length: 42 }),
    /** Recorded, never inferred from a blank licence number. */
    underPlatformLicence: boolean("under_platform_licence").notNull().default(false),
    /*
     * A rate the applicant asked for instead of the standard one (3.3.2), and
     * why. A proposal only: the store's actual rate is set by an administrator
     * at approval and written to `vendors.commission_percent`, because
     * commission is outside a vendor's control entirely.
     */
    proposedCommissionPercent: numeric("proposed_commission_percent", { precision: 5, scale: 2 }),
    /** Or a fixed amount per sale instead of a percentage (3.3.2); never both. */
    proposedCommissionFixed: numeric("proposed_commission_fixed", { precision: 12, scale: 3 }),
    commissionNote: varchar("commission_note", { length: 500 }),
    /**
     * Which version of the seller agreement they accepted, and when.
     *
     * The version is frozen here for the reason an order freezes its
     * commission rate: a term added next year must not retroactively become
     * something last year's seller agreed to.
     */
    agreementVersion: varchar("agreement_version", { length: 20 }),
    agreedAt: timestamp("agreed_at", { withTimezone: true }),
    status: varchar("status", { length: 20 }).notNull().default("draft"),
    /** Why it was refused, written onto the row the applicant reads. */
    rejectionReason: varchar("rejection_reason", { length: 400 }),
    reviewedBy: integer("reviewed_by").references(() => users.id, { onDelete: "set null" }),
    reviewedAt: timestamp("reviewed_at", { withTimezone: true }),
    /** The store this became, once approved. */
    vendorId: integer("vendor_id").references(() => vendors.id, { onDelete: "set null" }),
    createdAt: timestamp("created_at", { withTimezone: true }).notNull().defaultNow(),
    updatedAt: timestamp("updated_at", { withTimezone: true }).notNull().defaultNow().$onUpdate(() => new Date()),
  },
  table => [
    uniqueIndex("vendor_applications_open_unique")
      .on(table.userId)
      .where(sql`${table.status} in ('draft', 'submitted')`),
    index("vendor_applications_status_idx").on(table.status, table.createdAt),
  ]
);

/**
 * A document an applicant uploaded with their application (3.3.1) — the trade
 * licence, the signatory's civil ID, the bank's IBAN letter — each decided on
 * by an administrator. `Shared/inventory/applicationDocuments.ts` is the rule.
 *
 * **Its own table, never `/media`.** Everything under `/media` is public under
 * a random id and is a JPEG or a WebP by design; a civil ID must not be public
 * at any address, and a licence is usually a PDF. These are served only to the
 * applicant and to administrators, through an authenticated route, as an
 * attachment and never inline.
 *
 * Every upload is a row; a kind's newest one is the one being decided on, and
 * an older accepted one stays until its replacement is accepted.
 */
export const applicationDocuments = pgTable(
  "application_documents",
  {
    id: serial("id").primaryKey(),
    applicationId: integer("application_id").notNull().references(() => vendorApplications.id, { onDelete: "cascade" }),
    kind: varchar("kind", { length: 24 }).notNull().$type<DocumentKind>(),
    fileName: varchar("file_name", { length: 200 }).notNull(),
    contentType: varchar("content_type", { length: 40 }).notNull().$type<DocumentType>(),
    byteSize: integer("byte_size").notNull(),
    sha256: char("sha256", { length: 64 }).notNull(),
    bytes: bytea("bytes").notNull(),
    status: varchar("status", { length: 12 }).notNull().default("pending").$type<DocumentStatus>(),
    reviewNote: varchar("review_note", { length: 400 }),
    reviewedBy: integer("reviewed_by").references(() => users.id, { onDelete: "set null" }),
    reviewedAt: timestamp("reviewed_at", { withTimezone: true }),
    uploadedBy: integer("uploaded_by").references(() => users.id, { onDelete: "set null" }),
    createdAt: timestamp("created_at", { withTimezone: true }).notNull().defaultNow(),
  },
  table => [index("application_documents_application_idx").on(table.applicationId, table.kind, table.createdAt)],
);

/**
 * A store's own papers, kept with the store (on the owner's word: "for the
 * vendors there should be a section that will allow to upload documents for
 * the vendor. Store documents"): the trade licence, the signatory's civil ID,
 * the bank's IBAN letter, the contract, the discount permit, anything else.
 * NetLet's administrators and the store's owner each upload and read them;
 * `Shared/inventory/storeDocuments.ts` is the rule.
 *
 * **Its own table, never `/media`**, for the application documents' reason:
 * a civil ID must not be public at any address and a licence is usually a
 * PDF. The bytes leave only through an authenticated route, as an attachment.
 * And not `application_documents`, whose rows belong to an application and go
 * with it — a store opened by an administrator never had one.
 *
 * `netlet_only` is a file NetLet keeps about a store that the store does not
 * see (a note from the bank, an internal check); only an administrator sets
 * it. `expires_on` is the paper's own last day, where it has one, as a
 * Kuwaiti calendar day.
 */
export const vendorDocuments = pgTable(
  "vendor_documents",
  {
    id: serial("id").primaryKey(),
    vendorId: integer("vendor_id").notNull().references(() => vendors.id, { onDelete: "cascade" }),
    kind: varchar("kind", { length: 24 }).notNull().$type<StoreDocumentKind>(),
    title: varchar("title", { length: 120 }),
    fileName: varchar("file_name", { length: 200 }).notNull(),
    contentType: varchar("content_type", { length: 40 }).notNull().$type<DocumentType>(),
    byteSize: integer("byte_size").notNull(),
    sha256: char("sha256", { length: 64 }).notNull(),
    bytes: bytea("bytes").notNull(),
    expiresOn: date("expires_on", { mode: "string" }),
    netletOnly: boolean("netlet_only").notNull().default(false),
    uploadedBy: integer("uploaded_by").references(() => users.id, { onDelete: "set null" }),
    createdAt: timestamp("created_at", { withTimezone: true }).notNull().defaultNow(),
  },
  table => [index("vendor_documents_vendor_idx").on(table.vendorId, table.createdAt)],
);

/**
 * A store asking for a commission of its own (3.3.2: "propose a custom rate
 * or fixed amount for specific products, subject to later admin approval").
 * For the whole store or one product, a percentage or a fixed amount — one
 * figure, never both — with the store's reason. Nothing is applied by the
 * row: an administrator accepting it sets the rate through the same audited
 * door as any commission edit, and declining says why.
 * `Shared/inventory/commissionProposals.ts` is the rule.
 */
export const commissionProposals = pgTable(
  "commission_proposals",
  {
    id: serial("id").primaryKey(),
    vendorId: integer("vendor_id").notNull().references(() => vendors.id, { onDelete: "cascade" }),
    /** Null is the whole store. */
    productId: integer("product_id").references(() => products.id, { onDelete: "cascade" }),
    percent: numeric("percent", { precision: 5, scale: 2 }),
    fixed: numeric("fixed", { precision: 12, scale: 3 }),
    reason: varchar("reason", { length: 500 }),
    /** pending | accepted | declined | withdrawn */
    status: varchar("status", { length: 12 }).notNull().default("pending"),
    decisionNote: varchar("decision_note", { length: 400 }),
    createdBy: integer("created_by").references(() => users.id, { onDelete: "set null" }),
    decidedBy: integer("decided_by").references(() => users.id, { onDelete: "set null" }),
    decidedAt: timestamp("decided_at", { withTimezone: true }),
    createdAt: timestamp("created_at", { withTimezone: true }).notNull().defaultNow(),
  },
  table => [
    check("commission_proposals_one_figure", sql`(${table.percent} is null) <> (${table.fixed} is null)`),
    /* One open proposal per store and product, the whole store counting as one. */
    uniqueIndex("commission_proposals_open_unique")
      .on(table.vendorId, sql`coalesce(${table.productId}, 0)`)
      .where(sql`${table.status} = 'pending'`),
    index("commission_proposals_status_idx").on(table.status, table.createdAt),
  ],
);

/**
 * One thing an account may do without being an administrator (3.3.9:
 * commission "can only be edited by the admin, or by an employee
 * specifically authorized to do so"), and who granted it — which is the
 * "which admin granted that employee this specific permission" the audit
 * row carries. `Shared/inventory/permissions.ts` names the capabilities a
 * grant may carry (`GRANTABLE`); today that is `vendor.setCommission`.
 */
export const staffGrants = pgTable(
  "staff_grants",
  {
    userId: integer("user_id").notNull().references(() => users.id, { onDelete: "cascade" }),
    capability: varchar("capability", { length: 48 }).notNull(),
    grantedBy: integer("granted_by").references(() => users.id, { onDelete: "set null" }),
    createdAt: timestamp("created_at", { withTimezone: true }).notNull().defaultNow(),
  },
  table => [primaryKey({ columns: [table.userId, table.capability] })],
);

/**
 * A warning NetLet gives a store (3.3.18: "automatic suspension of a
 * vendor's account after 3 violation warnings"). Issued on purpose by an
 * administrator with a reason the store reads, optionally about one product;
 * it lapses at `expires_at`, can be withdrawn, and the third one standing
 * suspends the store. `Shared/inventory/warnings.ts` is the rule.
 */
export const vendorWarnings = pgTable(
  "vendor_warnings",
  {
    id: serial("id").primaryKey(),
    vendorId: integer("vendor_id").notNull().references(() => vendors.id, { onDelete: "cascade" }),
    productId: integer("product_id").references(() => products.id, { onDelete: "set null" }),
    reason: varchar("reason", { length: 400 }).notNull(),
    issuedBy: integer("issued_by").references(() => users.id, { onDelete: "set null" }),
    expiresAt: timestamp("expires_at", { withTimezone: true }).notNull(),
    withdrawnAt: timestamp("withdrawn_at", { withTimezone: true }),
    withdrawnBy: integer("withdrawn_by").references(() => users.id, { onDelete: "set null" }),
    createdAt: timestamp("created_at", { withTimezone: true }).notNull().defaultNow(),
  },
  table => [index("vendor_warnings_vendor_idx").on(table.vendorId, table.createdAt)],
);

/* -------------------------------------------------------------- vouchers --- */

/**
 * A discount code (3.2.3).
 *
 * **Platform-wide, and that is a decision rather than a gap.** A code a
 * *vendor* offers reduces the vendor's own takings, which changes the
 * commission split on their lines; a code NetLet offers comes out of NetLet's
 * cut. Building the first without deciding who pays for it would put an
 * arbitrary answer into the money, so this is NetLet's own promotion and a
 * seller's is a separate question with a `vendor_id` waiting for it.
 *
 * **Nothing here is a stored state.** Expired is `ends_at` having passed, used
 * up is a count of redemptions — never a flag a job has to go round and write,
 * which is the decision the discount permit and the price offers both make.
 */
export const discountCodes = pgTable(
  "discount_codes",
  {
    id: serial("id").primaryKey(),
    /** Stored exactly as `normaliseCode` writes it, so the lookup is exact. */
    code: varchar("code", { length: 40 }).notNull(),
    /** `percent` or `fixed`, from `VOUCHER_KINDS`. */
    kind: varchar("kind", { length: 10 }).notNull().default("percent"),
    /** "10" for ten percent, or "5.000" for five dinars. */
    value: numeric("value", { precision: 12, scale: 3 }).notNull(),
    /** The basket has to be worth this much. Null means any basket. */
    minSpend: numeric("min_spend", { precision: 12, scale: 3 }),
    startsAt: timestamp("starts_at", { withTimezone: true }),
    /** Null is open-ended, which is a real case for a welcome code. */
    endsAt: timestamp("ends_at", { withTimezone: true }),
    /** Across everybody. Null is unlimited. */
    maxRedemptions: integer("max_redemptions"),
    /** How many times one shopper may use it. */
    perShopper: integer("per_shopper").notNull().default(1),
    /**
     * What it covers (migration 0074, on the owner's word): `order`, the
     * whole basket — every code before it; `store`, every product of
     * `vendor_id`; `products`, the ones in `discount_code_products`. A store
     * or product code is typed on its line at checkout and comes off that
     * line alone (`Shared/commerce/lineCodes.ts`).
     */
    scope: varchar("scope", { length: 10 }).notNull().default("order"),
    /** The store whose products it covers; null for an order code. */
    vendorId: integer("vendor_id").references(() => vendors.id, { onDelete: "cascade" }),
    /**
     * Who pays for it: `netlet`, out of NetLet's commission with the store
     * paid in full; or `store`, out of the store's own earnings. The owner's
     * rule is whoever made the code, so a store's own codes are `store`.
     */
    fundedBy: varchar("funded_by", { length: 10 }).notNull().default("netlet"),
    createdAt: timestamp("created_at", { withTimezone: true }).notNull().defaultNow(),
  },
  table => [uniqueIndex("discount_codes_code_unique").on(table.code)]
);

/** The products a `products` code covers (migration 0074). */
export const discountCodeProducts = pgTable(
  "discount_code_products",
  {
    codeId: integer("code_id").notNull().references(() => discountCodes.id, { onDelete: "cascade" }),
    productId: integer("product_id").notNull().references(() => products.id, { onDelete: "cascade" }),
  },
  table => [primaryKey({ columns: [table.codeId, table.productId] })]
);

/**
 * That a code was used, by whom, on what.
 *
 * The count is the evidence rather than a column on the code: two orders
 * placed at once would both read "4 used" and both write 5. A row per use
 * cannot double-count, and the unique index stops one order counting twice.
 */
export const discountRedemptions = pgTable(
  "discount_redemptions",
  {
    id: serial("id").primaryKey(),
    codeId: integer("code_id").notNull().references(() => discountCodes.id, { onDelete: "cascade" }),
    userId: integer("user_id").references(() => users.id, { onDelete: "set null" }),
    orderId: integer("order_id").references(() => orders.id, { onDelete: "set null" }),
    /** What it took off, frozen — the code's terms may change afterwards. */
    amount: numeric("amount", { precision: 12, scale: 3 }).notNull(),
    createdAt: timestamp("created_at", { withTimezone: true }).notNull().defaultNow(),
  },
  table => [
    uniqueIndex("discount_redemptions_order_unique").on(table.codeId, table.orderId),
    index("discount_redemptions_user_idx").on(table.codeId, table.userId),
  ]
);

/**
 * A gift card (3.2.3).
 *
 * **A balance, not a voucher**: partial use is the ordinary case, so the
 * remaining figure lives on the row and is taken with the predicate inside the
 * write — `remaining = remaining - n WHERE remaining >= n`, exactly the shape
 * of the stock take and of the pre-order allowance. Two tabs spending the last
 * dinar cannot both succeed.
 *
 * The code is the whole credential: anybody holding it can spend it, the way a
 * gift card in a wallet works, so it is generated rather than chosen and it is
 * long enough that guessing one is not a strategy.
 */
export const giftCards = pgTable(
  "gift_cards",
  {
    id: serial("id").primaryKey(),
    code: varchar("code", { length: 40 }).notNull(),
    /** What it was worth when it was made. Kept, so a card can be explained. */
    initialBalance: numeric("initial_balance", { precision: 12, scale: 3 }).notNull(),
    remaining: numeric("remaining", { precision: 12, scale: 3 }).notNull(),
    expiresAt: timestamp("expires_at", { withTimezone: true }),
    /** Free text an admin writes: who it was for, why it was issued. */
    note: varchar("note", { length: 200 }),
    createdAt: timestamp("created_at", { withTimezone: true }).notNull().defaultNow(),
  },
  table => [uniqueIndex("gift_cards_code_unique").on(table.code)]
);

/** What a card paid, on which order. Frozen, like every other figure there. */
export const giftCardUses = pgTable(
  "gift_card_uses",
  {
    id: serial("id").primaryKey(),
    giftCardId: integer("gift_card_id").notNull().references(() => giftCards.id, { onDelete: "cascade" }),
    orderId: integer("order_id").references(() => orders.id, { onDelete: "set null" }),
    amount: numeric("amount", { precision: 12, scale: 3 }).notNull(),
    createdAt: timestamp("created_at", { withTimezone: true }).notNull().defaultNow(),
  },
  table => [index("gift_card_uses_card_idx").on(table.giftCardId, table.createdAt)]
);

/* ---------------------------------------------------------------- extras --- */

/**
 * The optional extras a seller offers with a product (3.1.2).
 *
 * Installation and extended warranty are what the requirement names, and both
 * are **the seller's own service on the seller's own product** — so they hang
 * off the product rather than off a services catalog of their own. A separate
 * pot would need its own commission rate, its own report and its own refund
 * rule to describe the same transaction: the fitter and the fridge come from
 * one shop.
 *
 * On the product rather than the variant, because a fitting is the same visit
 * whichever colour was picked, and an extra per variant would ask a seller to
 * type it once per size.
 */
export const productAddons = pgTable(
  "product_addons",
  {
    id: serial("id").primaryKey(),
    productId: integer("product_id")
      .notNull()
      .references(() => products.id, { onDelete: "cascade" }),
    /** One of `ADDON_KINDS`. Text rather than an enum so a new kind is not a migration. */
    kind: varchar("kind", { length: 20 }).notNull().default("other"),
    /** The seller's own words, in whichever language they typed. */
    label: varchar("label", { length: 160 }).notNull(),
    labelAr: varchar("label_ar", { length: 160 }),
    /** Per unit: two fridges need two fittings. */
    price: numeric("price", { precision: 12, scale: 3 }).notNull(),
    /**
     * How long an extended warranty plan runs, in months (one of
     * `WARRANTY_MONTHS`); null for any other kind, and for a warranty written
     * before plans had a length, whose name says it. Migration 0083, on the
     * owner's word: "warranty plans, length such as 1 or 2 years, plus a price".
     */
    warrantyMonths: integer("warranty_months"),
    position: integer("position").notNull().default(0),
    createdAt: timestamp("created_at", { withTimezone: true }).notNull().defaultNow(),
  },
  table => [index("product_addons_product_idx").on(table.productId, table.position)]
);

/**
 * Which extras a shopper ticked, on one line of their basket.
 *
 * **No price here**, exactly as `cart_items` stores none: a basket is a list of
 * intentions and the fitting costs whatever the seller charges when the shopper
 * looks. Freezing it is the order's job, which is what `order_item_addons`
 * below is for.
 *
 * Cascade from the line, so emptying a basket takes the choices with it, and
 * from the add-on, because a withdrawn extra cannot be bought.
 */
export const cartItemAddons = pgTable(
  "cart_item_addons",
  {
    id: serial("id").primaryKey(),
    cartItemId: integer("cart_item_id")
      .notNull()
      .references(() => cartItems.id, { onDelete: "cascade" }),
    addonId: integer("addon_id")
      .notNull()
      .references(() => productAddons.id, { onDelete: "cascade" }),
  },
  table => [uniqueIndex("cart_item_addons_unique").on(table.cartItemId, table.addonId)]
);

/**
 * The extras as they were sold, frozen beside the price.
 *
 * Everything is copied and the reference is `set null`, for the reason every
 * other fact on an order line is: a seller may withdraw an extra, rename it or
 * change what it costs, and an order from last year still has to say what was
 * bought, at what price, and still has to be refundable at that figure.
 */
export const orderItemAddons = pgTable(
  "order_item_addons",
  {
    id: serial("id").primaryKey(),
    orderItemId: integer("order_item_id")
      .notNull()
      .references(() => orderItems.id, { onDelete: "cascade" }),
    addonId: integer("addon_id").references(() => productAddons.id, { onDelete: "set null" }),
    kind: varchar("kind", { length: 20 }).notNull(),
    label: varchar("label", { length: 160 }).notNull(),
    /** Per unit, as charged. The line's own quantity says how many. */
    price: numeric("price", { precision: 12, scale: 3 }).notNull(),
    /** A warranty plan's length as sold, frozen with the rest (migration 0083). */
    warrantyMonths: integer("warranty_months"),
  },
  table => [index("order_item_addons_line_idx").on(table.orderItemId)]
);

/* ------------------------------------------------------------- referrals --- */

/**
 * Who brought whom, and the points that came of it.
 *
 * Requirements 3.1.14 (two tracks) and 3.1.15 (spend the points or cash out at
 * a tenth). The arithmetic is in `Shared/commerce/referral.ts` and is pure;
 * these two tables are the record it sums.
 *
 * **A referral is a fact about the referred account, so the unique index is on
 * that column.** One shopper can bring a hundred friends; nobody can be
 * brought twice. Enforcing it here rather than by a read-then-insert is the
 * same argument the price-offer index makes — two tabs beat a check in
 * application code, and the second credit is money.
 *
 * No code is stored. It is derived from the account id, so one account has one
 * code for ever and there is no second copy to edit into a collision.
 */
export const referrals = pgTable(
  "referrals",
  {
    id: serial("id").primaryKey(),
    /** Who did the inviting. Cascade: their referrals go with the account. */
    referrerId: integer("referrer_id")
      .notNull()
      .references(() => users.id, { onDelete: "cascade" }),
    /** Who arrived. One row per person, for ever — see the index below. */
    referredId: integer("referred_id")
      .notNull()
      .references(() => users.id, { onDelete: "cascade" }),
    /**
     * The order that earned it, and null until one completes.
     *
     * Points are paid on a *sale*, never on a sign-up: a referral scheme that
     * pays for registrations pays for registrations, and the people who notice
     * that first are not the ones a shop wants. `set null`, because an order
     * that later disappears does not undo a payout that already happened.
     */
    qualifiedOrderId: integer("qualified_order_id").references(() => orders.id, { onDelete: "set null" }),
    qualifiedAt: timestamp("qualified_at", { withTimezone: true }),
    createdAt: timestamp("created_at", { withTimezone: true }).notNull().defaultNow(),
  },
  table => [
    uniqueIndex("referrals_referred_unique").on(table.referredId),
    index("referrals_referrer_idx").on(table.referrerId, table.createdAt),
  ]
);

/**
 * The points ledger. Every movement, with its reason.
 *
 * **There is no balance column anywhere**, and that is the design rather than
 * an omission. A stored balance beside a list of entries is two records of one
 * fact, and the first write that fails halfway makes them disagree — with the
 * shop's own answer being the one nobody can audit. `balanceOf` sums, which is
 * cheap and cannot drift.
 *
 * Every row carries why it exists, because "your balance went up" is not
 * something a shopper can check and "because Noura placed her first order" is.
 */
export const pointEntries = pgTable(
  "point_entries",
  {
    id: serial("id").primaryKey(),
    userId: integer("user_id")
      .notNull()
      .references(() => users.id, { onDelete: "cascade" }),
    /** Positive earns, negative spends. Never zero: an entry moving nothing is noise. */
    points: integer("points").notNull(),
    /** One of `POINT_REASONS`. Kept as text rather than an enum so a new reason is not a migration. */
    reason: varchar("reason", { length: 32 }).notNull(),
    /**
     * Which pot (3.7): `points` for referral points, spent at face value and
     * cashed out at a tenth; `affiliate` for an affiliate's commission, in
     * fils, cashed out at face value. One ledger, two balances.
     */
    pot: varchar("pot", { length: 16 }).notNull().default("points"),
    /** What it was about, when there is something: an order, a referral. */
    orderId: integer("order_id").references(() => orders.id, { onDelete: "set null" }),
    /** The line an affiliate reversal takes back (3.7). */
    orderItemId: integer("order_item_id").references(() => orderItems.id, { onDelete: "set null" }),
    referralId: integer("referral_id").references(() => referrals.id, { onDelete: "set null" }),
    /** An admin's own words on an adjustment, so the ledger explains itself. */
    note: varchar("note", { length: 200 }),
    /**
     * When NetLet actually paid a cash-out.
     *
     * Only ever set on a `cashed_out` row. The *entry* is written when the
     * shopper asks, because the balance has to fall then or the same points
     * get spent in another tab; this records when the money left, which is a
     * separate fact a human does by bank transfer — the same arrangement the
     * seller payout report already describes.
     */
    settledAt: timestamp("settled_at", { withTimezone: true }),
    /**
     * When a referral credit may be spent (3.1.14: "only paid out after the
     * legal return period has passed"). Written with the credit, at the end
     * of the line's return window; the balance counts it from then. Null is
     * spendable now, which is every row written before this and every
     * movement that is not a referral's.
     */
    availableAt: timestamp("available_at", { withTimezone: true }),
    createdAt: timestamp("created_at", { withTimezone: true }).notNull().defaultNow(),
  },
  table => [
    index("point_entries_user_idx").on(table.userId, table.createdAt),
    /*
     * One welcome credit and one referrer bonus per referral, whatever races.
     * The partial index is on the rows that name a referral; spends and
     * adjustments name none and are unconstrained.
     */
    uniqueIndex("point_entries_referral_reason_unique")
      .on(table.referralId, table.reason)
      .where(sql`${table.referralId} is not null`),
    /* An order earns its affiliate once, and a line is taken back once,
       however many times the collection or the refund is pressed. */
    uniqueIndex("point_entries_affiliate_order_unique")
      .on(table.orderId)
      .where(sql`${table.reason} = 'affiliate_commission'`),
    uniqueIndex("point_entries_affiliate_line_unique")
      .on(table.orderItemId)
      .where(sql`${table.reason} = 'affiliate_reversal'`),
    /* A line earns each referral commission once and gives it back once. */
    uniqueIndex("point_entries_product_referral_unique")
      .on(table.orderItemId)
      .where(sql`${table.reason} = 'product_referral'`),
    uniqueIndex("point_entries_invite_commission_unique")
      .on(table.orderItemId)
      .where(sql`${table.reason} = 'invite_commission'`),
    uniqueIndex("point_entries_referral_reversal_unique")
      .on(table.orderItemId, table.reason)
      .where(sql`${table.reason} in ('product_referral_reversal', 'invite_commission_reversal')`),
    index("point_entries_pot_idx").on(table.userId, table.pot),
  ]
);

/**
 * A standing order (3.1.19): this variant, this many, to this address, every
 * so many weeks. The rules are `Shared/commerce/subscriptions.ts`.
 *
 * `price_ceiling` is the per-unit price the shopper agreed to; a run never
 * charges above it and pauses instead. The address is a reference rather than
 * a copy, unlike an order's: a standing order goes wherever the shopper's
 * "Home" is *now*, and the order each run places freezes it like any other.
 * Cancelling keeps the row, so last month's orders still say what placed them.
 */
export const subscriptions = pgTable(
  "subscriptions",
  {
    id: serial("id").primaryKey(),
    userId: integer("user_id").notNull().references(() => users.id, { onDelete: "cascade" }),
    variantId: integer("variant_id").references(() => productVariants.id, { onDelete: "set null" }),
    productId: integer("product_id").references(() => products.id, { onDelete: "set null" }),
    vendorId: integer("vendor_id").references(() => vendors.id, { onDelete: "set null" }),
    productTitle: varchar("product_title", { length: 255 }).notNull(),
    variantTitle: varchar("variant_title", { length: 255 }),
    quantity: integer("quantity").notNull(),
    intervalWeeks: integer("interval_weeks").notNull(),
    addressId: integer("address_id").references(() => customerAddresses.id, { onDelete: "set null" }),
    priceCeiling: numeric("price_ceiling", { precision: 12, scale: 3 }).notNull(),
    nextRunOn: date("next_run_on", { mode: "string" }).notNull(),
    status: subscriptionStatus("status").notNull().default("active"),
    /** Why it is paused, from `PAUSE_REASONS`; null while active. */
    pausedReason: varchar("paused_reason", { length: 24 }),
    lastRunOn: date("last_run_on", { mode: "string" }),
    /** What the last run did, from `RUN_OUTCOMES`. */
    lastOutcome: varchar("last_outcome", { length: 24 }),
    lastOrderId: integer("last_order_id").references((): AnyPgColumn => orders.id, { onDelete: "set null" }),
    createdAt: timestamp("created_at", { withTimezone: true }).notNull().defaultNow(),
    updatedAt: timestamp("updated_at", { withTimezone: true }).notNull().defaultNow().$onUpdate(() => new Date()),
  },
  table => [
    index("subscriptions_due_idx").on(table.status, table.nextRunOn),
    index("subscriptions_user_idx").on(table.userId, table.id),
    /* One standing order per shopper per variant, for the reason the price-ask
       index exists: two tabs beat a read-then-insert check. */
    uniqueIndex("subscriptions_one_open").on(table.userId, table.variantId).where(sql`${table.status} <> 'cancelled'`),
  ],
);

/**
 * An auto purchase (migration 0095): products a shopper chose, ordered for
 * them at a Kuwaiti hour, once or repeating, paid the way the account pays
 * by default. The rules are `Shared/commerce/autoPurchase.ts`.
 *
 * `next_run_at` is the instant of the next hour it runs, null once a one-off
 * has run (`done`); `run_hour` and `anchor_day` are what the next is worked
 * out from — the hour in Kuwait and the day of the month a monthly plan keeps.
 * The address is a reference, the standing order's rule: a plan goes wherever
 * the shopper's "Home" is now, and each order it places freezes it.
 */
export const autoPurchases = pgTable(
  "auto_purchases",
  {
    id: serial("id").primaryKey(),
    userId: integer("user_id").notNull().references(() => users.id, { onDelete: "cascade" }),
    name: varchar("name", { length: 80 }),
    repeat: varchar("repeat", { length: 12 }).notNull(),
    runHour: smallint("run_hour").notNull(),
    anchorDay: smallint("anchor_day").notNull(),
    nextRunAt: timestamp("next_run_at", { withTimezone: true }),
    addressId: integer("address_id").references(() => customerAddresses.id, { onDelete: "set null" }),
    status: varchar("status", { length: 12 }).notNull().default("active"),
    /** Why it is paused, from `AUTO_PAUSE_REASONS`; null otherwise. */
    pausedReason: varchar("paused_reason", { length: 24 }),
    lastRunAt: timestamp("last_run_at", { withTimezone: true }),
    createdAt: timestamp("created_at", { withTimezone: true }).notNull().defaultNow(),
    updatedAt: timestamp("updated_at", { withTimezone: true }).notNull().defaultNow().$onUpdate(() => new Date()),
  },
  table => [
    check("auto_purchases_repeat_known", sql`${table.repeat} in ('once', 'daily', 'weekly', 'biweekly', 'monthly')`),
    check("auto_purchases_status_known", sql`${table.status} in ('active', 'paused', 'done')`),
    check("auto_purchases_hour", sql`${table.runHour} between 0 and 23`),
    check("auto_purchases_day", sql`${table.anchorDay} between 1 and 31`),
    index("auto_purchases_due_idx").on(table.nextRunAt).where(sql`${table.status} = 'active'`),
    index("auto_purchases_user_idx").on(table.userId, table.id),
  ],
);

/**
 * One product in an auto purchase. `price_ceiling` is the price of one the
 * shopper saw when they added it; a run never charges above it and leaves the
 * item out instead. The titles are copies, so a plan still says what it held
 * after the product has gone.
 */
export const autoPurchaseItems = pgTable(
  "auto_purchase_items",
  {
    id: serial("id").primaryKey(),
    planId: integer("plan_id").notNull().references(() => autoPurchases.id, { onDelete: "cascade" }),
    variantId: integer("variant_id").references(() => productVariants.id, { onDelete: "set null" }),
    productId: integer("product_id").references(() => products.id, { onDelete: "set null" }),
    productTitle: varchar("product_title", { length: 255 }).notNull(),
    variantTitle: varchar("variant_title", { length: 255 }),
    quantity: smallint("quantity").notNull(),
    priceCeiling: numeric("price_ceiling", { precision: 12, scale: 3 }).notNull(),
    position: smallint("position").notNull().default(0),
    createdAt: timestamp("created_at", { withTimezone: true }).notNull().defaultNow(),
  },
  table => [
    check("auto_purchase_items_quantity", sql`${table.quantity} between 1 and 20`),
    uniqueIndex("auto_purchase_items_one_variant").on(table.planId, table.variantId),
  ],
);

/**
 * What one run of an auto purchase did: the order it placed, and what it left
 * out and why (`skipped`, `[{ item, title, reason }]`). One row per plan and
 * hour, by the unique index — the second guard behind the claim on the plan.
 */
export const autoPurchaseRuns = pgTable(
  "auto_purchase_runs",
  {
    id: serial("id").primaryKey(),
    planId: integer("plan_id").notNull().references(() => autoPurchases.id, { onDelete: "cascade" }),
    dueAt: timestamp("due_at", { withTimezone: true }).notNull(),
    ranAt: timestamp("ran_at", { withTimezone: true }).notNull().defaultNow(),
    outcome: varchar("outcome", { length: 16 }).notNull(),
    orderId: integer("order_id").references((): AnyPgColumn => orders.id, { onDelete: "set null" }),
    skipped: jsonb("skipped").$type<{ item: number; title: string; reason: string }[]>().notNull().default(sql`'[]'::jsonb`),
  },
  table => [
    check("auto_purchase_runs_outcome_known", sql`${table.outcome} in ('placed', 'partial', 'skipped', 'refused')`),
    uniqueIndex("auto_purchase_runs_one_per_slot").on(table.planId, table.dueAt),
  ],
);

/**
 * A seller's booked placement (3.3.15): one product, one place, a run of
 * Kuwaiti days. The rules are `Shared/commerce/adBookings.ts`.
 *
 * The rate is frozen here for the reason an order's commission rate is, and
 * the product's title beside it so the booking still reads after the product
 * is renamed or deleted. Cancelling records the day rather than deleting the
 * row: a booking that ran three days and was then stopped still owes those
 * three days, and the payout run reads them from here.
 */
export const adBookings = pgTable(
  "ad_bookings",
  {
    id: serial("id").primaryKey(),
    vendorId: integer("vendor_id").notNull().references(() => vendors.id, { onDelete: "cascade" }),
    productId: integer("product_id").references(() => products.id, { onDelete: "set null" }),
    productTitle: varchar("product_title", { length: 255 }).notNull(),
    slot: adSlot("slot").notNull(),
    /** The department a `department` booking tops, frozen from the product at booking. */
    categoryId: integer("category_id").references(() => categories.id, { onDelete: "set null" }),
    startsOn: date("starts_on", { mode: "string" }).notNull(),
    endsOn: date("ends_on", { mode: "string" }).notNull(),
    dailyRate: numeric("daily_rate", { precision: 12, scale: 3 }).notNull(),
    /** The full price when booked, for the record; what is charged is what ran. */
    total: numeric("total", { precision: 12, scale: 3 }).notNull(),
    cancelledOn: date("cancelled_on", { mode: "string" }),
    cancelledBy: integer("cancelled_by").references(() => users.id, { onDelete: "set null" }),
    bookedBy: integer("booked_by").references(() => users.id, { onDelete: "set null" }),
    createdAt: timestamp("created_at", { withTimezone: true }).notNull().defaultNow(),
    /*
     * A `home_banner` booking's picture and words, and NetLet's review of them
     * (`Shared/commerce/adBookings.ts`). Null on a shelf placement. The status
     * is varchar rather than an enum because only a banner has one, and
     * `pending → approved | rejected` is the whole of it.
     */
    bannerMediaId: varchar("banner_media_id", { length: 64 }).references(() => mediaFiles.id, { onDelete: "set null" }),
    bannerHeadline: varchar("banner_headline", { length: 80 }),
    bannerHeadlineAr: varchar("banner_headline_ar", { length: 80 }),
    bannerStatus: varchar("banner_status", { length: 12 }).$type<BannerStatus>(),
    bannerNote: varchar("banner_note", { length: 400 }),
    bannerReviewedBy: integer("banner_reviewed_by").references(() => users.id, { onDelete: "set null" }),
    bannerReviewedAt: timestamp("banner_reviewed_at", { withTimezone: true }),
  },
  table => [
    index("ad_bookings_slot_idx").on(table.slot, table.startsOn, table.endsOn),
    index("ad_bookings_vendor_idx").on(table.vendorId, table.id),
  ],
);

/**
 * A store's request to sponsor one of its products among the home page's
 * first products, on the owner's word (migration 0089, approved as shown).
 * The rules are `Shared/commerce/sponsorRequests.ts`.
 *
 * A table of its own rather than columns on `ad_bookings`, so the code can
 * deploy before the paste: every read of `ad_bookings` selects the columns it
 * knows, and a missing table reads here as no requests. Once paid, a request
 * becomes a placement in `ad_bookings` (`booking_id`), which is what the
 * shelf draws and the payout run charges; the request keeps what was asked,
 * what NetLet said and how it was paid. The run and its rate are copied for
 * the reason an order's are: what NetLet asked for is a fact about that
 * moment.
 */
export const sponsorRequests = pgTable(
  "sponsor_requests",
  {
    id: serial("id").primaryKey(),
    vendorId: integer("vendor_id").notNull().references(() => vendors.id, { onDelete: "cascade" }),
    productId: integer("product_id").references(() => products.id, { onDelete: "set null" }),
    productTitle: varchar("product_title", { length: 255 }).notNull(),
    startsOn: date("starts_on", { mode: "string" }).notNull(),
    endsOn: date("ends_on", { mode: "string" }).notNull(),
    /** The rate card's when asked; NetLet's when approved. */
    dailyRate: numeric("daily_rate", { precision: 12, scale: 3 }).notNull(),
    total: numeric("total", { precision: 12, scale: 3 }).notNull(),
    status: varchar("status", { length: 12 }).$type<SponsorStatus>().notNull().default("review"),
    /** The store's words to NetLet. */
    note: varchar("note", { length: 400 }),
    /** NetLet's words back: what to know about paying, or why not. */
    reply: varchar("reply", { length: 400 }),
    /** The last Kuwaiti day to pay. */
    payBy: date("pay_by", { mode: "string" }),
    paidWith: varchar("paid_with", { length: 12 }).$type<SponsorPaidWith>(),
    /** The bank's reference the store gave for its transfer. */
    paymentReference: varchar("payment_reference", { length: 80 }),
    /** The placement it became once paid. */
    bookingId: integer("booking_id").references(() => adBookings.id, { onDelete: "set null" }),
    requestedBy: integer("requested_by").references(() => users.id, { onDelete: "set null" }),
    reviewedBy: integer("reviewed_by").references(() => users.id, { onDelete: "set null" }),
    confirmedBy: integer("confirmed_by").references(() => users.id, { onDelete: "set null" }),
    createdAt: timestamp("created_at", { withTimezone: true }).notNull().defaultNow(),
    reviewedAt: timestamp("reviewed_at", { withTimezone: true }),
    sentAt: timestamp("sent_at", { withTimezone: true }),
    paidAt: timestamp("paid_at", { withTimezone: true }),
  },
  table => [
    check("sponsor_requests_status_check", sql`${table.status} in ('review', 'payment', 'sent', 'paid', 'declined', 'withdrawn')`),
    check("sponsor_requests_paid_with_check", sql`${table.paidWith} is null or ${table.paidWith} in ('earnings', 'transfer')`),
    index("sponsor_requests_vendor_idx").on(table.vendorId, table.id),
    index("sponsor_requests_open_idx").on(table.status, table.startsOn, table.endsOn),
    uniqueIndex("sponsor_requests_booking_idx").on(table.bookingId).where(sql`${table.bookingId} is not null`),
  ],
);

/**
 * NetLet's team (migration 0090, approved as shown): the roles the admin panel
 * can be opened with, and who holds which. `Shared/inventory/team.ts` is the
 * rule — what each area opens, the seven ready-made roles, and who may move
 * whom.
 *
 * A role opens a list of **areas**, never a list of capabilities: an area is
 * a group of desks, and the capabilities inside it are the code's to keep in
 * step with the desks, so a role saved today opens tomorrow's desk of the same
 * kind. A ready-made role carries its key (`slug`) and may keep the
 * dictionary's name by leaving `name` null; one NetLet makes has none.
 */
export const teamRoles = pgTable("team_roles", {
  id: serial("id").primaryKey(),
  slug: text("slug").unique(),
  name: text("name"),
  nameAr: text("name_ar"),
  areas: text("areas").array().notNull().default(sql`'{}'`),
  createdBy: integer("created_by").references(() => users.id, { onDelete: "set null" }),
  createdAt: timestamp("created_at", { withTimezone: true }).notNull().defaultNow(),
  updatedAt: timestamp("updated_at", { withTimezone: true }).notNull().defaultNow(),
});

/**
 * Who on NetLet's team holds which role. The account is an administrator
 * (`users.role = 'admin'`), so the device rule, the admin portal's address and
 * everything else an administrator is held to apply to it; this row narrows
 * what it may do to its role's areas. No row is a full administrator. A role
 * somebody holds cannot be deleted under them (`restrict`); an account
 * deleted takes its row with it.
 */
export const teamMembers = pgTable("team_members", {
  userId: integer("user_id").primaryKey().references(() => users.id, { onDelete: "cascade" }),
  roleId: integer("role_id").notNull().references(() => teamRoles.id, { onDelete: "restrict" }),
  addedBy: integer("added_by").references(() => users.id, { onDelete: "set null" }),
  addedAt: timestamp("added_at", { withTimezone: true }).notNull().defaultNow(),
});

/**
 * Payout runs (3.3.21): money NetLet sent a seller, one row per transfer.
 *
 * What a seller is owed is always recomputed from the frozen order lines;
 * this records what was *paid*, so outstanding is earned minus paid and a
 * refund after a payout comes off the next one. The seller's name and the IBAN
 * the money went to are frozen, because a payout is a statement about one
 * transfer to one account, and the store editing its IBAN next month does not
 * change where last month's money went.
 */
/**
 * Where a payout run is (3.3.21). `prepared` is frozen and committed — its
 * lines count as paid, so nothing can be prepared twice — but no money has
 * left yet; `sent` carries the bank's reference; `cancelled` is a run the bank
 * refused or nobody sent, whose lines were removed so the money is owed again.
 * Every run recorded before preparing existed was sent, hence the default.
 */
export const payoutRunStatus = pgEnum("payout_run_status", ["prepared", "sent", "cancelled"]);

/**
 * A bank transfer file (3.3.21): a set of prepared runs uploaded together.
 * Its message id is derived from this row, so downloading it again produces
 * the same id and a bank refuses a second upload.
 */
export const payoutFiles = pgTable("payout_files", {
  id: serial("id").primaryKey(),
  createdBy: integer("created_by").references(() => users.id, { onDelete: "set null" }),
  createdAt: timestamp("created_at", { withTimezone: true }).notNull().defaultNow(),
});

export const payoutRuns = pgTable(
  "payout_runs",
  {
    id: serial("id").primaryKey(),
    vendorId: integer("vendor_id").references(() => vendors.id, { onDelete: "set null" }),
    vendorName: varchar("vendor_name", { length: 255 }).notNull(),
    total: numeric("total", { precision: 12, scale: 3 }).notNull(),
    status: payoutRunStatus("status").notNull().default("sent"),
    /** The bank's own reference for the transfer, as the person who sent it typed it. Null while prepared. */
    bankReference: varchar("bank_reference", { length: 80 }),
    ibanUsed: varchar("iban_used", { length: 34 }),
    /** The bank file this run went out in, if it went out in one. */
    fileId: integer("file_id").references(() => payoutFiles.id, { onDelete: "set null" }),
    /** Null on a run recorded before preparing existed. */
    preparedBy: integer("prepared_by").references(() => users.id, { onDelete: "set null" }),
    preparedAt: timestamp("prepared_at", { withTimezone: true }),
    paidBy: integer("paid_by").references(() => users.id, { onDelete: "set null" }),
    /** When it was marked sent. Null while prepared or once cancelled. */
    paidAt: timestamp("paid_at", { withTimezone: true }),
  },
  table => [
    index("payout_runs_vendor_idx").on(table.vendorId, table.paidAt),
    index("payout_runs_status_idx").on(table.status, table.fileId),
  ],
);

/** What one payout run paid, or took back, against each order. Signed. */
export const payoutRunItems = pgTable(
  "payout_run_items",
  {
    id: serial("id").primaryKey(),
    runId: integer("run_id").notNull().references(() => payoutRuns.id, { onDelete: "cascade" }),
    orderId: integer("order_id").references(() => orders.id, { onDelete: "set null" }),
    /** What the line was: an order's reference, or `AD-<id>` for a placement fee. */
    orderReference: varchar("order_reference", { length: 24 }).notNull(),
    vendorId: integer("vendor_id").references(() => vendors.id, { onDelete: "set null" }),
    /**
     * A placement fee taken off this run (3.3.15), as a negative amount, in
     * place of an order. Exactly one of this and `orderId` is set on a row
     * written after placements existed.
     */
    bookingId: integer("booking_id").references(() => adBookings.id, { onDelete: "set null" }),
    /** A packing charge taken off this run (4.2), as a negative amount. */
    chargeId: integer("charge_id").references((): AnyPgColumn => fulfilmentCharges.id, { onDelete: "set null" }),
    amount: numeric("amount", { precision: 12, scale: 3 }).notNull(),
  },
  table => [
    index("payout_run_items_order_idx").on(table.orderId, table.vendorId),
    uniqueIndex("payout_run_items_run_order_unique").on(table.runId, table.orderId),
    uniqueIndex("payout_run_items_run_booking_unique").on(table.runId, table.bookingId),
    uniqueIndex("payout_run_items_run_charge_unique").on(table.runId, table.chargeId),
  ],
);

/**
 * Affiliates (3.7): accounts approved to earn on the sales their links bring.
 *
 * One per account. The code is derived from the account id, never stored, so
 * there is nothing here to collide. `displayName` is what a shopper who
 * arrives through the link is told — chosen by the affiliate, because their
 * account name may be private and their audience knows them by another.
 */
export const affiliates = pgTable(
  "affiliates",
  {
    id: serial("id").primaryKey(),
    userId: integer("user_id").notNull().references(() => users.id, { onDelete: "cascade" }),
    displayName: varchar("display_name", { length: 80 }).notNull(),
    /** Where they publish, so an administrator approving them can look. */
    channel: varchar("channel", { length: 300 }),
    /** `pending`, `active` or `suspended`. Only `active` earns. */
    status: varchar("status", { length: 16 }).notNull().default("pending"),
    ratePercent: numeric("rate_percent", { precision: 5, scale: 2 }).notNull().default("3.00"),
    /** When they agreed to say their links are paid. Required to apply. */
    disclosureAcceptedAt: timestamp("disclosure_accepted_at", { withTimezone: true }).notNull(),
    decidedBy: integer("decided_by").references(() => users.id, { onDelete: "set null" }),
    decidedAt: timestamp("decided_at", { withTimezone: true }),
    createdAt: timestamp("created_at", { withTimezone: true }).notNull().defaultNow(),
  },
  table => [
    uniqueIndex("affiliates_user_unique").on(table.userId),
    index("affiliates_status_idx").on(table.status, table.createdAt),
  ],
);

/* --------------------------------------------------------- notifications --- */

export const notificationChannel = pgEnum("notification_channel", ["email", "whatsapp", "sms"]);
export const notificationDeliveryStatus = pgEnum("notification_delivery_status", ["pending", "sent", "failed", "skipped"]);

/**
 * One row per thing somebody should be told (`Shared/commerce/notices.ts`),
 * kept as a message key and its values rather than a sentence, so it reads in
 * whichever language its recipient uses the day they open it — the support
 * answer's rule. `dedupe_key` is what makes telling somebody twice
 * impossible rather than unlikely: every event names itself, and the unique
 * index refuses the second.
 */
export const notifications = pgTable(
  "notifications",
  {
    id: serial("id").primaryKey(),
    userId: integer("user_id").notNull().references(() => users.id, { onDelete: "cascade" }),
    kind: varchar("kind", { length: 48 }).notNull(),
    messageKey: varchar("message_key", { length: 120 }).notNull(),
    params: jsonb("params").$type<Record<string, string | number>>().notNull().default({}),
    link: varchar("link", { length: 500 }),
    dedupeKey: varchar("dedupe_key", { length: 191 }).notNull(),
    readAt: timestamp("read_at", { withTimezone: true }),
    createdAt: timestamp("created_at", { withTimezone: true }).notNull().defaultNow(),
  },
  table => [
    uniqueIndex("notifications_user_dedupe_idx").on(table.userId, table.dedupeKey),
    index("notifications_user_created_idx").on(table.userId, table.createdAt, table.id),
    index("notifications_unread_idx").on(table.userId).where(sql`${table.readAt} is null`),
  ],
);

/**
 * What is still to go out by email (and, once there are providers, WhatsApp
 * or SMS), and what happened to it. A row is written only while a channel is
 * configured, so connecting one later does not fire a backlog of old news.
 */
export const notificationDeliveries = pgTable(
  "notification_deliveries",
  {
    id: serial("id").primaryKey(),
    notificationId: integer("notification_id").notNull().references(() => notifications.id, { onDelete: "cascade" }),
    channel: notificationChannel("channel").notNull(),
    address: varchar("address", { length: 320 }).notNull(),
    status: notificationDeliveryStatus("status").notNull().default("pending"),
    attempts: integer("attempts").notNull().default(0),
    lastError: text("last_error"),
    nextAttemptAt: timestamp("next_attempt_at", { withTimezone: true }).notNull().defaultNow(),
    sentAt: timestamp("sent_at", { withTimezone: true }),
    createdAt: timestamp("created_at", { withTimezone: true }).notNull().defaultNow(),
  },
  table => [
    uniqueIndex("notification_deliveries_once_idx").on(table.notificationId, table.channel),
    index("notification_deliveries_due_idx").on(table.nextAttemptAt).where(sql`${table.status} = 'pending'`),
  ],
);

/* ---------------------------------------------------------------- guides --- */

/**
 * An illustrated guide (`Shared/commerce/guides.ts`): a model drafts it, a
 * person publishes it. The steps are one ordered jsonb list, never a second
 * table, because a step is meaningless outside its guide and is always read
 * and written with it. Pictures are ordinary uploads (`media_files`), so a
 * guide's picture is served, cached and deleted like any product photo.
 */
export const guides = pgTable(
  "guides",
  {
    id: serial("id").primaryKey(),
    slug: varchar("slug", { length: 120 }).notNull(),
    audience: varchar("audience", { length: 12 }).$type<GuideAudience>().notNull().default("shopper"),
    title: varchar("title", { length: 140 }).notNull(),
    titleAr: varchar("title_ar", { length: 140 }).notNull(),
    summary: varchar("summary", { length: 400 }),
    summaryAr: varchar("summary_ar", { length: 400 }),
    steps: jsonb("steps").$type<GuideStep[]>().notNull().default([]),
    status: varchar("status", { length: 12 }).$type<GuideStatus>().notNull().default("draft"),
    createdBy: integer("created_by").references(() => users.id, { onDelete: "set null" }),
    publishedAt: timestamp("published_at", { withTimezone: true }),
    createdAt: timestamp("created_at", { withTimezone: true }).notNull().defaultNow(),
    updatedAt: timestamp("updated_at", { withTimezone: true }).notNull().defaultNow().$onUpdate(() => new Date()),
  },
  table => [
    uniqueIndex("guides_slug_unique").on(table.slug),
    index("guides_published_idx").on(table.status, table.audience, table.publishedAt, table.id),
  ],
);

/* ------------------------------------------------------------- occasions --- */

/**
 * An occasion NetLet curates by hand (migration 0081,
 * `Shared/commerce/occasionDesk.ts`): its names, its address, an optional
 * banner picture and the days it runs. An address that is a calendar
 * occasion's takes that occasion over once published, and `hidden` switches
 * the calendar's off. The days are Kuwaiti calendar days, both inclusive;
 * both empty keeps the calendar's own window, which only a calendar
 * occasion has. Whether one is running is read from today's day, never
 * stored.
 */
export const occasions = pgTable(
  "occasions",
  {
    id: serial("id").primaryKey(),
    slug: varchar("slug", { length: 40 }).notNull(),
    title: varchar("title", { length: 80 }).notNull(),
    titleAr: varchar("title_ar", { length: 80 }).notNull(),
    /** One of NetLet's own uploads (`/media/...`), cropped to 3:1 in the browser. */
    imageUrl: varchar("image_url", { length: 200 }),
    startsOn: date("starts_on", { mode: "string" }),
    endsOn: date("ends_on", { mode: "string" }),
    includeTagged: boolean("include_tagged").notNull().default(true),
    status: varchar("status", { length: 12 }).$type<OccasionStatus>().notNull().default("draft"),
    createdBy: integer("created_by").references(() => users.id, { onDelete: "set null" }),
    createdAt: timestamp("created_at", { withTimezone: true }).notNull().defaultNow(),
    updatedAt: timestamp("updated_at", { withTimezone: true }).notNull().defaultNow().$onUpdate(() => new Date()),
  },
  table => [uniqueIndex("occasions_slug_unique").on(table.slug)],
);

/**
 * The products chosen for an occasion, in the order chosen. A table rather
 * than a list on the row so a product deleted from the shop leaves every
 * occasion by the cascade, and the index is what keeps that cascade from
 * reading the whole table.
 */
export const occasionProducts = pgTable(
  "occasion_products",
  {
    occasionId: integer("occasion_id").notNull().references(() => occasions.id, { onDelete: "cascade" }),
    productId: integer("product_id").notNull().references(() => products.id, { onDelete: "cascade" }),
    position: integer("position").notNull().default(0),
  },
  table => [
    primaryKey({ columns: [table.occasionId, table.productId] }),
    index("occasion_products_product_idx").on(table.productId),
  ],
);

/* ---------------------------------------------------- product catalogues --- */

/**
 * A product's catalogues (migration 0082, `Shared/inventory/productCatalogues.ts`):
 * PDFs a store or NetLet puts under a product — a brochure, a spec sheet, a
 * manual — listed on its page with their name and size, to view or keep.
 * The bytes are the file, at most 5 MB, joined from parts while `status` is
 * `uploading`; then `live` on the page, or `pending` while NetLet has not
 * looked at a store's that publishes under review, or `declined` with
 * NetLet's reason. Never under `/media`, whose files are images by design.
 */
export const productCatalogues = pgTable(
  "product_catalogues",
  {
    id: serial("id").primaryKey(),
    productId: integer("product_id").notNull().references(() => products.id, { onDelete: "cascade" }),
    title: varchar("title", { length: 120 }),
    titleAr: varchar("title_ar", { length: 120 }),
    fileName: varchar("file_name", { length: 160 }).notNull(),
    contentType: varchar("content_type", { length: 60 }).notNull(),
    sizeBytes: integer("size_bytes").notNull(),
    bytes: bytea("bytes").notNull(),
    position: integer("position").notNull().default(0),
    status: varchar("status", { length: 16 }).$type<CatalogueStatus>().notNull().default("live"),
    reviewNote: varchar("review_note", { length: 500 }),
    uploadedBy: integer("uploaded_by").references(() => users.id, { onDelete: "set null" }),
    createdAt: timestamp("created_at", { withTimezone: true }).notNull().defaultNow(),
  },
  table => [index("product_catalogues_product_idx").on(table.productId, table.position, table.id)],
);

/**
 * How often a product's page is opened, a Kuwaiti day, a channel and a source
 * to a row (`Shared/commerce/productViews.ts`, migration 0084). Two counts and
 * nothing about who: every opening, and every device opening it for the first
 * time that day — the device remembers that, not NetLet. Deleting a product
 * takes its counts with it.
 */
export const productViews = pgTable(
  "product_views",
  {
    productId: integer("product_id").notNull().references(() => products.id, { onDelete: "cascade" }),
    day: date("day", { mode: "string" }).notNull(),
    channel: varchar("channel", { length: 16 }).$type<ViewChannel>().notNull(),
    source: varchar("source", { length: 16 }).$type<ViewSource>().notNull(),
    views: integer("views").notNull().default(0),
    visitors: integer("visitors").notNull().default(0),
  },
  table => [
    primaryKey({ columns: [table.productId, table.day, table.channel, table.source] }),
    index("product_views_day_idx").on(table.day),
  ],
);

/**
 * The day and time of day a shopper would like each store's parcel (migration
 * 0085, on the owner's word). One row per bag and store, because a store's
 * parcels come together; the choice is a preference, never a booked slot, and
 * `Shared/commerce/deliverySlots.ts` is the rule for what may be chosen.
 * Cascades with the bag and the store, being of neither once they are gone.
 */
export const cartDeliverySlots = pgTable(
  "cart_delivery_slots",
  {
    cartId: varchar("cart_id", { length: 64 }).notNull().references(() => carts.id, { onDelete: "cascade" }),
    vendorId: integer("vendor_id").notNull().references(() => vendors.id, { onDelete: "cascade" }),
    deliveryDate: date("delivery_date", { mode: "string" }).notNull(),
    timeWindow: varchar("time_window", { length: 16 }).$type<DeliveryWindow>().notNull(),
    updatedAt: timestamp("updated_at", { withTimezone: true }).notNull().defaultNow().$onUpdate(() => new Date()),
  },
  table => [
    primaryKey({ columns: [table.cartId, table.vendorId] }),
    check("cart_delivery_slots_window_check", sql`${table.timeWindow} in ('morning', 'afternoon', 'evening')`),
  ],
);

/**
 * The day and time of day frozen on an order, per store, as the bag held it
 * when the order was placed — what the store and the driver are shown. The
 * store reference is `set null` like every reference out of an order, and
 * the unique index keeps one per store on an order.
 */
export const orderDeliverySlots = pgTable(
  "order_delivery_slots",
  {
    id: serial("id").primaryKey(),
    orderId: integer("order_id").notNull().references(() => orders.id, { onDelete: "cascade" }),
    vendorId: integer("vendor_id").references(() => vendors.id, { onDelete: "set null" }),
    deliveryDate: date("delivery_date", { mode: "string" }).notNull(),
    timeWindow: varchar("time_window", { length: 16 }).$type<DeliveryWindow>().notNull(),
    createdAt: timestamp("created_at", { withTimezone: true }).notNull().defaultNow(),
  },
  table => [
    uniqueIndex("order_delivery_slots_order_vendor_key").on(table.orderId, table.vendorId),
    check("order_delivery_slots_window_check", sql`${table.timeWindow} in ('morning', 'afternoon', 'evening')`),
  ],
);

/**
 * An order paid online after it was placed as cash on delivery (0086, on the
 * owner's word), one row per attempt: started on the press, then paid,
 * failed, or refunded after a cancel. `Shared/commerce/onlinePayment.ts` is
 * the rule. Only `test` takes payments today — NetLet's own page, no money —
 * and a test payment never marks the order `paid`; a gateway, when one is
 * connected, will. The amount is the figure the page showed, frozen, so a
 * refund later is that figure. At most one paid row per order, by the
 * partial unique index, so two tabs cannot both pay.
 */
export const orderPayments = pgTable(
  "order_payments",
  {
    id: serial("id").primaryKey(),
    orderId: integer("order_id").notNull().references(() => orders.id, { onDelete: "cascade" }),
    provider: varchar("provider", { length: 16 }).$type<PaymentProvider>().notNull(),
    method: varchar("method", { length: 16 }).$type<OnlineMethod>().notNull(),
    amount: numeric("amount", { precision: 12, scale: 3 }).notNull(),
    status: varchar("status", { length: 16 }).$type<PaymentAttemptState>().notNull().default("started"),
    /** The gateway's own id for it; a test payment's is its own token. */
    providerRef: varchar("provider_ref", { length: 128 }),
    createdAt: timestamp("created_at", { withTimezone: true }).notNull().defaultNow(),
    paidAt: timestamp("paid_at", { withTimezone: true }),
  },
  table => [
    index("order_payments_order_idx").on(table.orderId),
    uniqueIndex("order_payments_one_paid_key").on(table.orderId).where(sql`${table.status} = 'paid'`),
    check("order_payments_provider_check", sql`${table.provider} in ('test', 'myfatoorah', 'tap', 'tahseel')`),
    check("order_payments_method_check", sql`${table.method} in ('knet', 'card', 'apple_pay')`),
    check("order_payments_status_check", sql`${table.status} in ('started', 'paid', 'failed', 'refunded')`),
  ],
);

/**
 * Every word a payment gateway said about a payment (0099), each recorded
 * once by its own key: the notice it sent, what NetLet read back when the
 * shopper returned or a check asked, and a refund's answer. What settled a
 * payment, and what was refused and why, can be read here afterwards. Never
 * a card number and never the message itself.
 */
export const paymentEvents = pgTable(
  "payment_events",
  {
    id: serial("id").primaryKey(),
    provider: varchar("provider", { length: 16 }).$type<PaymentProvider>().notNull(),
    /** The gateway's own id for the message, or one made of what it said. */
    eventKey: varchar("event_key", { length: 128 }).notNull(),
    paymentId: integer("payment_id").references(() => orderPayments.id, { onDelete: "set null" }),
    kind: varchar("kind", { length: 16 }).$type<PaymentEventKind>().notNull(),
    status: varchar("status", { length: 16 }),
    /** What did not match, when NetLet refused it (`SettlementProblem`). */
    problem: varchar("problem", { length: 24 }),
    receivedAt: timestamp("received_at", { withTimezone: true }).notNull().defaultNow(),
  },
  table => [
    uniqueIndex("payment_events_provider_key").on(table.provider, table.eventKey),
    index("payment_events_payment_idx").on(table.paymentId),
    check("payment_events_kind_check", sql`${table.kind} in ('notice', 'return', 'check', 'refund')`),
  ],
);

/**
 * Money sent back through the gateway that took it (0099): an order cancelled
 * before a driver had it, by itself; a returned item, when NetLet presses
 * Refund. `asked` until the gateway answers. The key is what the refund is
 * for, unique, so the same refund is never sent twice.
 */
export const paymentRefunds = pgTable(
  "payment_refunds",
  {
    id: serial("id").primaryKey(),
    paymentId: integer("payment_id").notNull().references(() => orderPayments.id, { onDelete: "restrict" }),
    orderId: integer("order_id").notNull().references(() => orders.id, { onDelete: "cascade" }),
    orderItemId: integer("order_item_id").references(() => orderItems.id, { onDelete: "set null" }),
    returnRequestId: integer("return_request_id").references(() => returnRequests.id, { onDelete: "set null" }),
    amount: numeric("amount", { precision: 12, scale: 3 }).notNull(),
    reason: varchar("reason", { length: 16 }).$type<PaymentRefundReason>().notNull(),
    status: varchar("status", { length: 16 }).$type<PaymentRefundState>().notNull().default("asked"),
    refundKey: varchar("refund_key", { length: 64 }).notNull(),
    providerRef: varchar("provider_ref", { length: 128 }),
    requestedBy: integer("requested_by").references(() => users.id, { onDelete: "set null" }),
    problem: varchar("problem", { length: 200 }),
    createdAt: timestamp("created_at", { withTimezone: true }).notNull().defaultNow(),
    updatedAt: timestamp("updated_at", { withTimezone: true }).notNull().defaultNow(),
  },
  table => [
    uniqueIndex("payment_refunds_key").on(table.refundKey),
    index("payment_refunds_payment_idx").on(table.paymentId),
    index("payment_refunds_order_idx").on(table.orderId),
    check("payment_refunds_amount_check", sql`${table.amount} > 0`),
    check("payment_refunds_reason_check", sql`${table.reason} in ('cancelled', 'returned', 'changed', 'other')`),
    check("payment_refunds_status_check", sql`${table.status} in ('asked', 'sent', 'done', 'failed')`),
  ],
);

/**
 * A driver's scan of the shopper's QR at the door (0086, on the owner's
 * word): which box was handed over, by whom and when, and what the scan
 * showed them about the payment. One row per parcel handed over; the driver
 * reference is `set null` like every reference out of an order.
 */
export const orderHandovers = pgTable(
  "order_handovers",
  {
    id: serial("id").primaryKey(),
    orderId: integer("order_id").notNull().references(() => orders.id, { onDelete: "cascade" }),
    parcelKey: varchar("parcel_key", { length: 200 }).notNull(),
    scannedBy: integer("scanned_by").references(() => users.id, { onDelete: "set null" }),
    scannedAt: timestamp("scanned_at", { withTimezone: true }).notNull().defaultNow(),
    paidOnline: boolean("paid_online").notNull(),
  },
  table => [index("order_handovers_order_idx").on(table.orderId)],
);

/**
 * A delivery a driver could not make (0096, on the owner's word: "record it,
 * tell the shopper"): which parcel, which company and driver, why, and when.
 * The parcel stays with the driver for another try — nothing here moves it —
 * the shopper is told, and NetLet reads every attempt on the dispatch board.
 * One row per try, never updated: the record of a door knocked on is what it
 * was. The reasons are `Shared/commerce/deliveryAttempts.ts`; the check keeps
 * the column to them. The company and the driver are `set null` like every
 * reference out of an order, so a removed driver leaves the attempt standing.
 */
export const deliveryAttempts = pgTable(
  "delivery_attempts",
  {
    id: serial("id").primaryKey(),
    orderId: integer("order_id").notNull().references(() => orders.id, { onDelete: "cascade" }),
    parcelKey: varchar("parcel_key", { length: 600 }).notNull(),
    courierId: integer("courier_id").references(() => couriers.id, { onDelete: "set null" }),
    driverId: integer("driver_id").references(() => users.id, { onDelete: "set null" }),
    reason: varchar("reason", { length: 24 }).notNull(),
    note: varchar("note", { length: 300 }),
    createdAt: timestamp("created_at", { withTimezone: true }).notNull().defaultNow(),
  },
  table => [
    check("delivery_attempts_reason_known", sql`${table.reason} in ('no_answer', 'wrong_address', 'refused', 'later', 'no_cash', 'other')`),
    index("delivery_attempts_order_idx").on(table.orderId),
    index("delivery_attempts_courier_created_idx").on(table.courierId, table.createdAt),
  ],
);

/**
 * A product NetLet marked taxed or not taxed on its own (migration 0087, on
 * the owner's word; `Shared/commerce/tax.ts`). No row follows the shop's
 * default — every product, or only those marked — and a row wins over it.
 * One shop rate, so `rate` is null (taxed at the shop's rate) or nothing
 * (not taxed); the column could hold a product's own rate, and does not.
 *
 * A table of its own rather than a column on `products`, for the paste
 * window: Drizzle names every column it knows, so a column the database did
 * not have yet would fail every read of the catalogue. A missing table reads
 * as nothing marked, and tax as off.
 */
export const productTax = pgTable(
  "product_tax",
  {
    productId: integer("product_id").primaryKey().references(() => products.id, { onDelete: "cascade" }),
    rate: numeric("rate", { precision: 5, scale: 2 }),
    updatedAt: timestamp("updated_at", { withTimezone: true }).notNull().defaultNow(),
  },
  table => [check("product_tax_rate_check", sql`${table.rate} >= 0 AND ${table.rate} <= 100`)],
);

/**
 * The tax charged on an order line, frozen at the sale (migration 0087): the
 * rate and the amount, beside the price, for the reason everything on an
 * order is copied — a rate changed in October must not change what a
 * September order owed or refunds. `included` says whether it was in the
 * price or added on top; NetLet adds it on top, and the column keeps the
 * answer with the figure. An order's tax is the sum of its lines' rows.
 */
export const orderItemTaxes = pgTable(
  "order_item_taxes",
  {
    orderItemId: integer("order_item_id").primaryKey().references(() => orderItems.id, { onDelete: "cascade" }),
    orderId: integer("order_id").notNull().references(() => orders.id, { onDelete: "cascade" }),
    rate: numeric("rate", { precision: 5, scale: 2 }).notNull(),
    amount: numeric("amount", { precision: 12, scale: 3 }).notNull(),
    included: boolean("included").notNull(),
  },
  table => [index("order_item_taxes_order_idx").on(table.orderId)],
);

/**
 * Every signed-in device (migration 0098, on the owner's word: "sessions that
 * can be ended"). A session's cookie carries a random secret; this row keeps
 * only its SHA-256, so a copy of the table signs nobody in. A row ended —
 * signed out, the password changed, or ended from another device — is
 * refused on the next request (`Backend/src/services/sessions.ts`). Gone with
 * the account.
 */
export const userSessions = pgTable(
  "user_sessions",
  {
    id: varchar("id", { length: 64 }).primaryKey(),
    userId: integer("user_id").notNull().references(() => users.id, { onDelete: "cascade" }),
    side: varchar("side", { length: 16 }).notNull().default("shop"),
    device: varchar("device", { length: 120 }),
    address: varchar("address", { length: 64 }),
    remembered: boolean("remembered").notNull().default(true),
    createdAt: timestamp("created_at", { withTimezone: true }).notNull().defaultNow(),
    lastSeenAt: timestamp("last_seen_at", { withTimezone: true }).notNull().defaultNow(),
    expiresAt: timestamp("expires_at", { withTimezone: true }).notNull(),
    endedAt: timestamp("ended_at", { withTimezone: true }),
  },
  table => [
    check("user_sessions_side_known", sql`${table.side} in ('shop', 'app', 'admin', 'vendor', 'delivery')`),
    index("user_sessions_user_idx").on(table.userId, table.endedAt),
  ],
);

/**
 * "Sign out everywhere" (migration 0098): every sign-in of the account made
 * before `at` is refused, the ones from before 0098 included, which carry no
 * session of their own.
 */
export const sessionResets = pgTable("session_resets", {
  userId: integer("user_id").primaryKey().references(() => users.id, { onDelete: "cascade" }),
  at: timestamp("at", { withTimezone: true }).notNull().defaultNow(),
});

/**
 * Two-step sign-in with an authenticator app (migration 0098). `secret` is
 * the shared key, encrypted with a key derived from JWT_SECRET
 * (`Backend/src/core/twoFactor.ts`); `confirmedAt` is null until the first
 * code is typed back, and only then is the second step asked; `lastStep` is
 * the 30-second step of the last code accepted, so a code works once; the
 * backup codes are SHA-256 hashes, each struck off as it is used.
 */
export const twoFactor = pgTable("two_factor", {
  userId: integer("user_id").primaryKey().references(() => users.id, { onDelete: "cascade" }),
  secret: text("secret").notNull(),
  confirmedAt: timestamp("confirmed_at", { withTimezone: true }),
  lastStep: bigint("last_step", { mode: "number" }),
  recoveryCodes: text("recovery_codes").array().notNull().default(sql`'{}'::text[]`),
  createdAt: timestamp("created_at", { withTimezone: true }).notNull().defaultNow(),
});

/**
 * Each change of a store's payout account (migration 0098, on the owner's
 * word). The last four characters before and after, never the whole IBAN,
 * and who made it; a payout run waits `PAYOUT_HOLD_HOURS` after the newest
 * (`Shared/inventory/payoutAccount.ts`).
 */
export const payoutAccountChanges = pgTable(
  "payout_account_changes",
  {
    id: serial("id").primaryKey(),
    vendorId: integer("vendor_id").notNull().references(() => vendors.id, { onDelete: "cascade" }),
    changedBy: integer("changed_by").references(() => users.id, { onDelete: "set null" }),
    oldLast4: varchar("old_last4", { length: 4 }),
    newLast4: varchar("new_last4", { length: 4 }),
    changedAt: timestamp("changed_at", { withTimezone: true }).notNull().defaultNow(),
  },
  table => [index("payout_account_changes_vendor_idx").on(table.vendorId, table.changedAt)],
);

/* ------------------------------------------------------------- relations --- */

export const usersRelations = relations(users, ({ one, many }) => ({
  preferences: one(customerPreferences),
  savedProducts: many(savedProducts),
  followedProducts: many(followedProducts),
  notificationPreferences: many(customerNotificationPreferences),
  orderTrackingEvents: many(orderTrackingEvents),
}));

export const customerPreferencesRelations = relations(customerPreferences, ({ one }) => ({
  user: one(users, { fields: [customerPreferences.userId], references: [users.id] }),
}));

export const wishlistsRelations = relations(wishlists, ({ one, many }) => ({
  user: one(users, { fields: [wishlists.userId], references: [users.id] }),
  items: many(wishlistItems),
}));

export const wishlistItemsRelations = relations(wishlistItems, ({ one }) => ({
  wishlist: one(wishlists, { fields: [wishlistItems.wishlistId], references: [wishlists.id] }),
}));

export const savedProductsRelations = relations(savedProducts, ({ one }) => ({
  user: one(users, { fields: [savedProducts.userId], references: [users.id] }),
}));

export const followedProductsRelations = relations(followedProducts, ({ one }) => ({
  user: one(users, { fields: [followedProducts.userId], references: [users.id] }),
}));

export const customerNotificationPreferencesRelations = relations(
  customerNotificationPreferences,
  ({ one }) => ({
    user: one(users, { fields: [customerNotificationPreferences.userId], references: [users.id] }),
  })
);

export const orderTrackingEventsRelations = relations(orderTrackingEvents, ({ one }) => ({
  user: one(users, { fields: [orderTrackingEvents.userId], references: [users.id] }),
}));

export const vendorsRelations = relations(vendors, ({ many }) => ({
  members: many(vendorMembers),
  products: many(products),
}));

export const vendorMembersRelations = relations(vendorMembers, ({ one }) => ({
  vendor: one(vendors, { fields: [vendorMembers.vendorId], references: [vendors.id] }),
  user: one(users, { fields: [vendorMembers.userId], references: [users.id] }),
}));

export const categoriesRelations = relations(categories, ({ one, many }) => ({
  parent: one(categories, { fields: [categories.parentId], references: [categories.id], relationName: "categoryParent" }),
  children: many(categories, { relationName: "categoryParent" }),
  products: many(products),
}));

export const productsRelations = relations(products, ({ one, many }) => ({
  vendor: one(vendors, { fields: [products.vendorId], references: [vendors.id] }),
  category: one(categories, { fields: [products.categoryId], references: [categories.id] }),
  variants: many(productVariants),
  images: many(productImages),
}));

export const productVariantsRelations = relations(productVariants, ({ one, many }) => ({
  product: one(products, { fields: [productVariants.productId], references: [products.id] }),
  movements: many(stockMovements),
}));

export const productImagesRelations = relations(productImages, ({ one }) => ({
  product: one(products, { fields: [productImages.productId], references: [products.id] }),
}));

export const cartsRelations = relations(carts, ({ one, many }) => ({
  user: one(users, { fields: [carts.userId], references: [users.id] }),
  items: many(cartItems),
}));

export const cartItemsRelations = relations(cartItems, ({ one }) => ({
  cart: one(carts, { fields: [cartItems.cartId], references: [carts.id] }),
  variant: one(productVariants, { fields: [cartItems.variantId], references: [productVariants.id] }),
}));

export const stockMovementsRelations = relations(stockMovements, ({ one }) => ({
  variant: one(productVariants, { fields: [stockMovements.variantId], references: [productVariants.id] }),
  actor: one(users, { fields: [stockMovements.actorId], references: [users.id] }),
}));

/* ----------------------------------------------------------------- types --- */

export type User = typeof users.$inferSelect;
export type InsertUser = typeof users.$inferInsert;

export type CustomerPreference = typeof customerPreferences.$inferSelect;
export type InsertCustomerPreference = typeof customerPreferences.$inferInsert;

export type FrequentItem = typeof frequentItems.$inferSelect;
export type SavedProduct = typeof savedProducts.$inferSelect;
export type InsertSavedProduct = typeof savedProducts.$inferInsert;

export type Review = typeof reviews.$inferSelect;
export type InsertReview = typeof reviews.$inferInsert;

export type Wishlist = typeof wishlists.$inferSelect;
export type InsertWishlist = typeof wishlists.$inferInsert;

export type WishlistItem = typeof wishlistItems.$inferSelect;
export type InsertWishlistItem = typeof wishlistItems.$inferInsert;

export type FollowedProduct = typeof followedProducts.$inferSelect;
export type InsertFollowedProduct = typeof followedProducts.$inferInsert;

export type CustomerNotificationPreference = typeof customerNotificationPreferences.$inferSelect;
export type InsertCustomerNotificationPreference = typeof customerNotificationPreferences.$inferInsert;

export type OrderTrackingEvent = typeof orderTrackingEvents.$inferSelect;
export type InsertOrderTrackingEvent = typeof orderTrackingEvents.$inferInsert;

export type Vendor = typeof vendors.$inferSelect;
export type InsertVendor = typeof vendors.$inferInsert;

export type VendorMember = typeof vendorMembers.$inferSelect;
export type VendorRole = VendorMember["role"];

export type Category = typeof categories.$inferSelect;

export type InventoryProduct = typeof products.$inferSelect;
export type InsertInventoryProduct = typeof products.$inferInsert;

export type ProductVariantRow = typeof productVariants.$inferSelect;
export type ProductImageRow = typeof productImages.$inferSelect;
export type StockMovement = typeof stockMovements.$inferSelect;

export type CartRow = typeof carts.$inferSelect;
export type CartItemRow = typeof cartItems.$inferSelect;

export type AuditEntry = typeof auditLog.$inferSelect;

export type Referral = typeof referrals.$inferSelect;
export type PointEntryRow = typeof pointEntries.$inferSelect;

export type ProductAddon = typeof productAddons.$inferSelect;
export type OrderItemAddon = typeof orderItemAddons.$inferSelect;

export type DiscountCodeRow = typeof discountCodes.$inferSelect;
export type GiftCardRow = typeof giftCards.$inferSelect;

export type VendorApplication = typeof vendorApplications.$inferSelect;

export type BundleRow = typeof bundles.$inferSelect;

export type DeliveryRatingRow = typeof deliveryRatings.$inferSelect;
export type ReturnRequestRow = typeof returnRequests.$inferSelect;
export type FeatureSwitchRow = typeof featureSwitches.$inferSelect;
export type AffiliateRow = typeof affiliates.$inferSelect;
export type PayoutRunRow = typeof payoutRuns.$inferSelect;
export type InvoiceRow = typeof invoices.$inferSelect;
export type DamageClaimRow = typeof damageClaims.$inferSelect;
export type TeamRoleRow = typeof teamRoles.$inferSelect;
