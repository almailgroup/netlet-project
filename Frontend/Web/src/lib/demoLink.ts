/**
 * Terminating tRPC link for the static demo build (GitHub Pages).
 *
 * The real client posts every procedure call to `/api/trpc`, served by the
 * Express router in `Backend/src/core/index.ts`. A static host has no such endpoint,
 * so this link resolves the same procedures locally against `demoCatalog`.
 *
 * It is swapped in for `httpBatchLink` in main.tsx only when the build sets
 * VITE_DEMO_MODE, so the normal full-stack build is untouched. Because this link
 * terminates in the browser, no superjson serialization is involved — the values
 * returned here are handed straight to React Query.
 */
import { departmentsFound } from "@shared/commerce/searchDepartments";
import { isRefurbished } from "@shared/commerce/condition";
import { rankStores } from "@shared/commerce/storesSelling";
import { cleanOnline, ONLINE_CHECKOUT_LIVE, storeMethods } from "@shared/commerce/storePayments";
import { RETURN_WINDOW_DAYS } from "@shared/commerce/returns";
import { resolveIssue, type HelpIssue } from "@shared/commerce/selfService";
import { REFERENCE_RATES, RATES_AS_OF } from "@shared/commerce/currency";
import { SHOP_DEPARTMENTS } from "@shared/commerce/departments";
import { EMPTY_FILTERS, browse, correctionFor, productsInCategory, rankBySearch } from "@shared/commerce/browse";
import { relatedProducts } from "@shared/commerce/related";
import { readStored, writeStored } from "@/lib/browserStore";
import { MAX_LINE_QUANTITY, type Cart, type CartItem, type Money } from "@shared/commerce/types";
import { TRPCClientError, type TRPCLink } from "@trpc/client";
import { observable } from "@trpc/server/observable";
import type { AppRouter } from "../../../../Backend/src/routes";
import { summarise } from "@shared/commerce/salesSummary";
import { asksServer, hitPath, PORTAL_SEARCH_PER_KIND, portalSearchTerm, seeAllPath, type PortalHit } from "@shared/inventory/portalSearch";
import { demoCategories, demoHealth, demoInventoryActor, demoInventoryProducts, demoLowStock, demoOverview, demoStockHealth, demoStockHistory } from "@/lib/demoInventory";
import { buildDashboard, DEFAULT_DASHBOARD_RANGE, type DashboardRange } from "@shared/commerce/dashboard";
import { buildViewsReport, DEFAULT_VIEW_RANGE, type ViewRange } from "@shared/commerce/productViews";
import { briefFrom } from "@shared/ai/copilot";
import { demoCatalog, demoProductByHandle, demoVariant } from "./demoCatalog";
import { DEFAULT_PAGE_SIZE } from "@shared/pagination";
import { NETLET_CONTACT, contactEmail, visitDetails } from "@shared/commerce/contact";
import { supportNumber } from "@shared/commerce/support";
import { MIN_CASH_OUT_POINTS, referralCodeFor } from "@shared/commerce/referral";
import { defaultStates, FEATURE_KEYS } from "@shared/features";
import { SETTING_KEYS, SETTINGS } from "@shared/settings";

const CART_STORAGE_KEY = "netlet-demo-cart";
const CURRENCY = "KWD";

/* ------------------------------------------------------------------ cart --- */

/** Cart totals are summed in fils (integer minor units) to avoid float drift. */
function toFils(value: Money): number {
  return Math.round(Number.parseFloat(value.amount) * 1000);
}

function fromFils(fils: number): Money {
  return { amount: (fils / 1000).toFixed(3), currencyCode: CURRENCY };
}

function emptyCart(id: string): Cart {
  return {
    id,
    // The same path the server returns. It has to match: the bag's "continue"
    // button navigates to whatever this says, so an empty string here is a
    // button that silently does nothing.
    checkoutUrl: "/checkout",
    items: [],
    itemCount: 0,
    subtotal: fromFils(0),
    /* The demo catalogue's sellers charge nothing to deliver, which is the
       same branch a real store with no fee recorded takes — not a special
       case, so the empty state the bag draws is the honest one. */
    delivery: { perVendor: [], total: fromFils(0) },
    /* The demo's sellers take cash, which is the default a store that has
       recorded nothing gets — not a special case. */
    cod: { available: true as const },
    recovery: { remind: false as const },
    total: fromFils(0),
  };
}

function recalculate(cart: Cart): Cart {
  const items = cart.items.map(item => ({
    ...item,
    lineTotal: fromFils(toFils(item.unitPrice) * item.quantity),
  }));
  const subtotalFils = items.reduce(
    (sum, item) => sum + toFils(item.lineTotal),
    0
  );
  return {
    ...cart,
    items,
    itemCount: items.reduce((sum, item) => sum + item.quantity, 0),
    subtotal: fromFils(subtotalFils),
    delivery: { perVendor: [], total: fromFils(0) },
    cod: { available: true as const },
    recovery: { remind: false as const },
    total: fromFils(subtotalFils),
  };
}

function readCart(): Cart | null {
  const raw = readStored(CART_STORAGE_KEY);
  if (!raw) return null;
  try {
    return JSON.parse(raw) as Cart;
  } catch {
    return null;
  }
}

function writeCart(cart: Cart): Cart {
  // Storage unavailable (private mode / blocked site data) — the cart still
  // works for this page view, it just won't survive a reload.
  writeStored(CART_STORAGE_KEY, JSON.stringify(cart));
  return cart;
}

function requireCart(cartId: string): Cart {
  const stored = readCart();
  if (!stored || stored.id !== cartId) {
    throw new TRPCClientError("This demo cart is no longer available.");
  }
  return stored;
}

function buildLine(variantId: string, quantity: number): CartItem {
  const found = demoVariant(variantId);
  if (!found) throw new TRPCClientError(`Unknown demo variant: ${variantId}`);
  const { product, variant } = found;
  return {
    lineId: `demo-line-${variantId}`,
    variantId,
    productId: product.id,
    productHandle: product.handle,
    productTitle: product.title,
    variantTitle: variant.title,
    image: product.images[0] ?? null,
    unitPrice: variant.price,
    quantity,
    maxQuantity: Math.min(MAX_LINE_QUANTITY, variant.maxQuantity),
    // The demo catalog is counted throughout; see demoCatalog.ts.
    measure: { unit: "each" as const, stepAmount: 1 },
    lineTotal: fromFils(toFils(variant.price) * quantity),
  };
}

function addLines(
  cart: Cart,
  lines: Array<{ variantId: string; quantity: number }>
): Cart {
  const items = [...cart.items];
  for (const line of lines) {
    const existing = items.findIndex(item => item.variantId === line.variantId);
    if (existing >= 0) {
      items[existing] = {
        ...items[existing],
        quantity: items[existing].quantity + line.quantity,
      };
    } else {
      items.push(buildLine(line.variantId, line.quantity));
    }
  }
  return recalculate({ ...cart, items });
}

/* ------------------------------------------------------------ procedures --- */

type Input = Record<string, unknown> | undefined;

/**
 * A whole fixture list, in the paged shape the server now answers with.
 *
 * The demo never has enough rows to need a second page, but the *shape* has to
 * match or the portal reads `.rows` off an array and renders nothing — which
 * is exactly the drift this file exists to avoid.
 */
const onePage = <T>(rows: T[]) => ({ rows, total: rows.length, page: 1, pageSize: DEFAULT_PAGE_SIZE });

function resolve(path: string, rawInput: unknown): unknown {
  const input = (rawInput ?? {}) as Input & Record<string, any>;

  switch (path) {
    /* The demo is always a signed-out guest: there is no OAuth provider to
       return to, and CustomerContext/CartContext already have guest fallbacks
       backed by localStorage. Returning null keeps every `enabled:
       isAuthenticated` query switched off rather than failing. */
    case "auth.me":
      return null;
    case "auth.logout":
      return { success: true } as const;
    /* The demo is a guest, so there is no account to delete: nothing stands in
       the way, and pressing it is refused as a server with no account would. */
    case "auth.deletionCheck":
      return { blockers: [], points: 0 };
    case "auth.deleteAccount":
      throw new TRPCClientError("auth.noAccount");
    /* No Google box in the demo: there is no server to ask Google with. */
    case "auth.signupOptions":
      return { captchaSiteKey: null };
    /* Nor Apple: there is no Supabase to check Apple's token. */
    case "auth.providers":
      return { apple: { app: false, web: null }, google: { web: null, ios: null }, phone: false };
    case "auth.myProviders":
      return { password: true, apple: false, google: false };
    /* No database behind the demo: two-step sign-in and the list of signed-in
       devices read as not open yet, which draws neither card. */
    case "auth.twoStep":
      return { ready: false, enrolled: false, required: false, backupLeft: 0, pending: false, ruleOff: false };
    case "auth.sessions":
      return { ready: false, sessions: [] };
    case "auth.appleSignIn":
      throw new TRPCClientError("auth.appleUnavailable");
    case "auth.googleSignIn":
      throw new TRPCClientError("auth.googleUnavailable");
    case "auth.phoneStart":
    case "auth.phoneVerify":
    case "auth.addEmailStart":
    case "auth.addEmailVerify":
      throw new TRPCClientError("auth.phoneUnavailable");
    /* No keys in the demo, so the pin picker draws OpenStreetMap. */
    case "maps.providers":
      return { google: null, apple: false, drivingTimes: false };
    /* Wherever the pin lands, the demo reads one real Salmiya answer, so the
       boxes filling themselves can be seen without a service to ask. */
    case "maps.placeAt":
      return { parts: { area: "Salmiya", block: "5", street: "Hamad Al-Mubarak" }, governorate: "hawalli", source: "osm" as const };

    case "commerce.products.list": {
      const first =
        typeof input.first === "number" ? input.first : demoCatalog.length;
      /* Two shops, the server's rule: the refurbished section's shelf, or the new one's. */
      const refurbishedShelf = input.condition === "refurbished";
      /* And narrowed as the server narrows: the shop's savings, and a brand's. */
      const brands: string[] = Array.isArray(input.brands) ? input.brands.map(String) : [];
      const onOffer = input.onOffer === true;
      return browse(demoCatalog.filter(product => isRefurbished(product) === refurbishedShelf), { ...EMPTY_FILTERS, onOffer, brands, sort: onOffer ? "discount" : "relevance" }).slice(0, first);
    }
    case "commerce.products.related": {
      const beside = demoCatalog.find(product => product.id === String(input.id));
      return beside ? relatedProducts(beside, demoCatalog.filter(product => isRefurbished(product) === isRefurbished(beside))) : [];
    }
    case "commerce.refurbishedSummary": {
      const departments: Record<string, number> = {};
      const refurbishedOnes = demoCatalog.filter(isRefurbished);
      for (const product of refurbishedOnes) {
        const department = SHOP_DEPARTMENTS.find(entry => entry.name === product.productType);
        if (department) departments[department.slug] = (departments[department.slug] ?? 0) + 1;
      }
      return { total: refurbishedOnes.length, departments };
    }
    case "commerce.products.byHandle":
      return demoProductByHandle(String(input.handle ?? ""));
    case "commerce.products.byIds": {
      const ids: string[] = Array.isArray(input.ids) ? input.ids.map(String) : [];
      return ids.flatMap(id => demoCatalog.filter(product => product.id === id));
    }

    case "commerce.policy":
      /* The code's own window: nobody has changed it in a demo. */
      return { returnWindowDays: RETURN_WINDOW_DAYS, onlinePayments: false };

    case "commerce.currencyRates":
      /* The reference table: a demo build reaches no feed. */
      return { rates: { ...REFERENCE_RATES }, asOf: RATES_AS_OF, source: "reference" };

    /* Nothing is counted in the demo: its visitors are nobody's shop. */
    case "commerce.recordView":
      return { counted: false };
    case "commerce.departmentCounts": {
      /* Counted from the invented catalogue the same way the server counts its own. */
      const counts: Record<string, number> = {};
      for (const product of demoCatalog.filter(entry => !isRefurbished(entry))) {
        const department = SHOP_DEPARTMENTS.find(entry => entry.name === product.productType);
        if (department) counts[department.slug] = (counts[department.slug] ?? 0) + 1;
      }
      return counts;
    }
    /* No picture has been kept in the demo: the rows keep their outline icons. */
    case "subcategoryPictures.list":
      return {};
    /* Nobody has uploaded a home banner: the large tile is NetLet's own story. */
    case "homeBanner.list":
      return [];
    case "commerce.subcategoryCounts": {
      /* The same rule over the invented catalogue: each product's own filing. */
      const counts: Record<string, Record<string, number>> = {};
      for (const product of demoCatalog) {
        const department = SHOP_DEPARTMENTS.find(entry => entry.name === product.productType);
        if (!department || !product.subcategory) continue;
        const inDepartment = (counts[department.slug] ??= {});
        inDepartment[product.subcategory] = (inDepartment[product.subcategory] ?? 0) + 1;
      }
      return counts;
    }
    /* The invented catalogue has sold nothing, so the demo draws no
       Bestsellers shelf rather than inventing a ranking. */
    /* No orders and no model behind the demo: the lookup finds nothing and
       the assistant is not drawn, the branch a deployment with no key takes. */
    case "help.lookupOrder":
      return null;
    /* The AI gateway: absent in the demo, the branch a deployment that has not
       set AI_GATEWAY_URL takes — no backend, so nothing to sign a token. */
    case "ai.available":
      return { chat: false, catalog: false };
    case "ai.chatSession":
    case "ai.catalogSession":
      return { available: false };
    case "commerce.bestsellers":
    case "commerce.trending":
      return [];
    /* NetLet Groceries is the app's; the invented catalogue holds no groceries. */
    case "commerce.groceries":
      return { products: [], aisles: {} };
    case "commerce.brands": {
      const counts = new Map<string, number>();
      for (const product of demoCatalog) {
        const brand = product.attributes.find(attribute => attribute.key === "brand")?.value.trim();
        if (brand) counts.set(brand, (counts.get(brand) ?? 0) + 1);
      }
      return Array.from(counts, ([name, count]) => ({ name, count }));
    }
    /* The invented stores, counted off the invented shelf. No rating and no
       badge: nobody has reviewed them and nothing has been delivered. */
    case "commerce.stores": {
      const counts = new Map<string, number>();
      for (const { vendor } of demoCatalog) if (vendor) counts.set(vendor, (counts.get(vendor) ?? 0) + 1);
      return Array.from(counts, ([name, products]) => ({
        slug: name.toLowerCase().replace(/[^a-z0-9]+/g, "-"),
        name,
        otherName: null,
        logoUrl: null,
        products,
        rating: null,
        badges: [],
      })).sort((a, b) => b.products - a.products).slice(0, typeof input.limit === "number" ? input.limit : 10);
    }
    /* The invented stores selling in a department or one of its
       subcategories, counted off the invented shelf as the server counts. */
    case "commerce.storesSelling": {
      const department = String(input.department ?? "");
      const sub = typeof input.sub === "string" && input.sub ? input.sub : null;
      const inPage = productsInCategory(demoCatalog, department).filter(product => !sub || product.subcategory === sub);
      return demoSellingStores(inPage);
    }
    /* An invented store's page: its invented shelf, and nothing it never
       said — no description, rating, reviews or delivery terms. */
    case "commerce.store": {
      const slugOf = (name: string) => name.toLowerCase().replace(/[^a-z0-9]+/g, "-");
      const shelf = demoCatalog.filter(product => product.vendor && slugOf(product.vendor) === String(input.slug ?? ""));
      if (!shelf.length) return null;
      return {
        store: {
          slug: slugOf(shelf[0].vendor!),
          name: shelf[0].vendor!,
          description: null,
          logoUrl: null,
          governorate: null,
          since: new Date(Date.UTC(2026, 0, 1)).toISOString(),
          products: shelf.length,
          rating: null,
          badges: [],
          delivery: { flat: null, freeOver: null, speed: null, cashOnDelivery: true },
        },
        products: shelf,
        reviews: [],
      };
    }
    case "commerce.collections.list":
      return [];
    case "commerce.collections.byHandle":
      return null;

    case "commerce.cart.create": {
      const cart = emptyCart(`demo-cart-${Date.now()}`);
      const lines = (input.lines ?? []) as Array<{
        variantId: string;
        quantity: number;
      }>;
      return writeCart(addLines(cart, lines));
    }
    case "commerce.cart.get": {
      const stored = readCart();
      return stored && stored.id === input.cartId ? stored : null;
    }
    case "commerce.cart.addLines": {
      const cart = requireCart(String(input.cartId));
      const lines = (input.lines ?? []) as Array<{
        variantId: string;
        quantity: number;
      }>;
      return writeCart(addLines(cart, lines));
    }
    case "commerce.cart.updateLines": {
      const cart = requireCart(String(input.cartId));
      const updates = (input.lines ?? []) as Array<{
        lineId: string;
        quantity: number;
      }>;
      const items = cart.items
        .map(item => {
          const update = updates.find(
            candidate => candidate.lineId === item.lineId
          );
          return update ? { ...item, quantity: update.quantity } : item;
        })
        // A quantity of 0 removes the line, matching the cart contract.
        .filter(item => item.quantity > 0);
      return writeCart(recalculate({ ...cart, items }));
    }
    case "commerce.cart.removeLines": {
      const cart = requireCart(String(input.cartId));
      const lineIds = (input.lineIds ?? []) as string[];
      const items = cart.items.filter(item => !lineIds.includes(item.lineId));
      return writeCart(recalculate({ ...cart, items }));
    }
    /*
     * Sending a line to another door (3.2.6) needs an address book, and a book
     * needs an account. Nobody is signed in here, so the bag comes back
     * unchanged — which is exactly what a real deployment answers a guest, and
     * the control is never drawn to ask in the first place.
     */
    case "commerce.cart.setDestination":
      return requireCart(String(input.cartId));
    /* No demo store offers a fast trip (3.2.5), so every line rides regular. */
    case "commerce.cart.setDeliveryChoice":
      return requireCart(String(input.cartId));
    /* The demo's bag names no store, so it draws no store's delivery row (0085). */
    case "commerce.cart.setStoreDelivery":
      return requireCart(String(input.cartId));
    /* The demo has no codes, so a product's code is one nobody recognises (0074). */
    case "commerce.cart.setLineCode":
      return { ok: false, reason: "voucher.unknown" } as const;
    case "commerce.cart.clearLineCode":
      return requireCart(String(input.cartId));

    /* The live search ranks the whole catalogue on the server with the rules in
       `Shared/commerce/search.ts`; here the same rules rank the fixtures. */
    case "search.products": {
      const term = String(input.q ?? "").trim();
      const department = typeof input.department === "string" && input.department ? input.department : null;
      /* The shop searched is the new one unless the refurbished section asks. */
      const shop = demoCatalog.filter(product => isRefurbished(product) === (input.condition === "refurbished"));
      const shelf = department ? productsInCategory(shop, department) : shop;
      let found = rankBySearch(shelf, term);
      let correctedTo: string | null = null;
      if (!found.length) {
        const correction = correctionFor(term, shop);
        const corrected = correction ? rankBySearch(shelf, correction) : [];
        if (corrected.length) { found = corrected; correctedTo = correction; }
      }
      const elsewhere = !found.length && department ? rankBySearch(shop, correctedTo ?? term).length : 0;
      const limit = typeof input.limit === "number" ? input.limit : 24;
      return { products: found.slice(0, limit), total: found.length, correctedTo, elsewhere, capped: false, stores: input.stores ? demoSellingStores(found) : [], departments: department ? [] : departmentsFound(found.map(product => ({ department: product.productType, tags: product.tags }))) };
    }

    /* The live version asks Gemini to rewrite the query against the catalog.
       There is no API key in a static build, so fall back to the shopper's own
       words — LiveSearch already filters the catalog locally with them. */
    case "search.refine": {
      const query = String(input.query ?? "").trim();
      const terms = query.split(/\s+/).filter(Boolean).slice(0, 5);
      return { query, terms };
    }

    /* Guest mode means these never fire (they are gated on isAuthenticated),
       but answering with empty state keeps a stray call from surfacing an
       error toast in the demo. */
    case "customer.profile.get":
      return null;
    case "customer.saved.list":
    case "customer.notifications.list":
    case "customer.tracking.list":
    case "customer.follows.list":
    /* Nobody is signed in, so there is no address book to keep — which is the
       same answer a real deployment gives a guest, through the same branch
       rather than a special case. */
    case "customer.addresses.list":
      return [];
    /*
     * Nobody can buy anything in the demo — there is no payment anywhere yet,
     * and the demo catalog is invented besides — so the honest answer is an
     * empty page rather than a fabricated order history. A demo order would be
     * a receipt for a product that does not exist, at a price nobody paid.
     */
    /*
     * The demo has fixtures and no signals — nobody is signed in and no bag
     * survives a reload — so the honest answer is the shop's own shelf marked
     * `personalised: false`, which is exactly what the real server returns for
     * a shopper it knows nothing about. Inventing a taste profile to make the
     * demo look clever would be the invented catalog problem twice over.
     */
    case "recommendations.forMe":
      return {
        items: demoCatalog.slice(0, 8).map(product => ({ product, score: 0, reasons: [] })),
        personalised: false,
        terms: [],
        refinedByModel: false,
      };
    case "orders.list":
      return onePage([]);
    case "orders.get":
      return null;
    /* The demo holds no orders, so there is none to cancel, change or buy again. */
    case "orders.cancel":
    case "orders.changeQuote":
    case "orders.change":
    case "orders.changeAddress":
    case "orders.buyAgain":
    /* Nor any to pay online, or any payment to read. */
    case "orders.paymentStart":
    case "orders.paymentTest":
    case "orders.payOnline":
    case "orders.onlinePaymentCheck":
    case "orders.cancelUnpaid":
    case "finance.refundRetry":
    case "finance.refundMark":
    case "warranty.file":
    case "warranty.withdraw":
      throw new Error("orders.detailMissing");
    case "orders.paymentGet":
    case "orders.onlinePayment":
      return null;
    case "orders.awaitingPayment":
      return [];
    /* Nor any warranty claim for a store to answer. */
    case "warranty.list":
      return [];
    /* No model in a demo: "Get help" goes straight to a person. */
    case "support.orderHelpAvailable":
      return false;
    case "support.orderHelp":
      return { kind: "unavailable" };
    /* The demo holds no orders: only the account's own answer is there to give. */
    case "support.selfHelp": {
      if (input.reference) throw new Error("orders.detailMissing");
      return { ...resolveIssue((input.issue ?? "account") as HelpIssue, null, null, iso => iso.slice(0, 10)), items: [] };
    }
    case "warranty.waitingCount":
      return 0;
    case "warranty.decide":
    case "warranty.complete":
      throw new Error("warranty.notFound");
    case "orders.myReturns":
      return [];
    /*
     * Frequently bought keeps an account's own list, and the demo has no
     * account and no orders to suggest from — so it is empty and ready, and
     * the product page's button has nowhere to keep anything.
     */
    case "frequent.list":
      return { ready: true, items: [] };
    case "frequent.forProduct":
      return { ready: true, entries: [] };
    case "frequent.suggestions":
      return [];
    case "frequent.add":
    case "frequent.setQuantity":
    case "frequent.remove":
      throw new Error("frequent.unavailable");
    case "orders.onTheWay":
      return { count: 0, latest: null };

    /*
     * Wishlists in the demo are empty rather than invented, and that is the
     * one honest answer here. Every other fixture is a made-up product; a
     * made-up *gift list* would be a made-up person with a made-up phone
     * number, and the whole feature is about a real number resolving to a real
     * shopper. An empty state demonstrates the page; a fake Noura would
     * demonstrate a lie.
     */
    /*
     * Reviews in a demo are empty rather than invented, for the reason the
     * wishlists are: every review in this system is a verified purchase, and
     * a fixture full of made-up ones would be demonstrating the one thing the
     * table exists to make impossible.
     */
    /*
     * Empty in a demo, and honestly so: this rail is a claim about what real
     * shoppers did, and a fixture would be inventing that claim. The component
     * draws nothing when there is no evidence, which is exactly right here.
     */
    case "together.forProduct":
      return [];

    /*
     * Off in a demo, and the panel is absent rather than broken.
     *
     * There is no key in a static build and no server to hold one, so a panel
     * that rendered would be a box that answers nothing — the dead control
     * this codebase refuses everywhere else. `available: false` is the same
     * answer a real deployment with no key gives, so the demo exercises the
     * real branch rather than a special case.
     */
    /*
     * Empty in a demo, and honestly so: the demo portal signs in as a vendor
     * `manager`, who cannot reach `finance.view` — so the link is not in
     * the navigation and this is unreachable. Answered anyway, because a
     * procedure the demo cannot name throws the day the fixture's role
     * changes.
     */
    case "finance.online":
      return { ready: false, gateway: null, testPage: false, refunds: [], problems: [], payments: [] };
    case "finance.report":
      return { totals: { gross: "0.000", refunded: "0.000", net: "0.000", commission: "0.000", vendorNet: "0.000", paidLines: 0, refundedLines: 0 }, vendors: [], months: [], truncated: false };

    /*
     * Price requests (3.1.13) in a demo with no backend. `openOn` answers an
     * empty list, so the panel is absent on every product rather than drawn
     * over a button nothing can answer — the same call the assistant makes
     * below. The rest are answered anyway, because a procedure the demo cannot
     * name throws the day the fixture opts a product in.
     */
    /* Requirement 3.3.8's reads. The demo portal signs in as a vendor
       `manager`, who cannot reach `audit.view`, so neither is reachable
       — answered anyway, because a procedure the demo cannot name throws the
       day the fixture's role changes. */
    /* The demo portal signs in as a vendor `manager`, so the selling section
       on /account is genuinely reachable there and names the fixture's store. */
    case "inventory.products.setDeliverySpeed":
    case "inventory.products.setAttributes":
    case "inventory.products.setSizeClass":
    case "inventory.products.setSizeChart":
      return { ok: true };

    case "inventory.myStore":
      return { id: 1, name: "Demo Store", slug: "demo-store", autoPublish: false };

    case "inventory.sellerChanges":
      return { rows: [], unseen: 0, seenAt: null };
    case "inventory.markAuditSeen":
      return { ok: true };

    /* The demo has no server to place an order against, and saying it
       succeeded would be the dishonesty the Publish button avoids. */
    case "orders.place":
      throw new Error("checkout.placeFailed");

    /* Reading the file is pure and happens in the browser, so the demo's
       import page previews a real spreadsheet — only the write has nowhere to
       go, and saying it succeeded would be the lie the Publish button avoids. */
    /*
     * The review queue's own checks are pure and would run happily here, but
     * the demo's fixtures hold no pending products for them to run over — so
     * the honest answer is an empty list rather than invented findings.
     */
    case "inventory.products.flags":
      return [];
    /* No key in a demo build, which is the branch a real deployment without
       one takes too rather than a special case. */
    case "inventory.products.modelFlag":
      return { available: false, flag: null };
    case "inventory.products.modelReviewAvailable":
      return { available: false };

    /* The demo portal can draw the extras editor and cannot save it, the same
       branch every other write there takes. */
    case "inventory.products.setAddons":
      throw new Error("admin.saveFailed");

    case "inventory.products.bulkCreate":
      throw new Error("admin.saveFailed");

    /* No model in a demo: the rows the words could not place stay unplaced. */
    case "inventory.products.categorise":
      return { filed: {}, available: false };

    /* The check is answered so the dialog can be looked at; the delete is
       refused, because a demo row that vanished and came back on the next
       load would look like a delete that did not work. */
    case "inventory.products.deletionCheck": {
      const row = demoInventoryProducts.find(product => product.id === (input as { id: number })?.id);
      return {
        id: row?.id ?? 0, title: row?.title ?? "", variants: row?.variants.length ?? 0, images: row?.images.length ?? 0,
        unitsOnHand: (row?.variants ?? []).reduce((total, variant) => total + variant.stock, 0),
        inCarts: 0, savedBy: 0, openOrderLines: 0, bundles: 0, subscriptions: 0, blockers: [],
      };
    }
    case "inventory.products.delete":
    case "inventory.products.move":
    case "inventory.vendors.setAutoPublish":
    /* New or refurbished, and a photo put back from its square copy, are
       writes the demo has nowhere to keep, like every other write here. */
    case "inventory.products.setCondition":
    case "inventory.products.photoPutBack":
      throw new Error("admin.saveFailed");

    /* The demo's fixtures hold no bundles, and inventing one would put a set
       on the shelf that cannot be bought. */
    case "commerce.bundlesForVariant":
    case "inventory.bundles.list":
    case "inventory.bundles.asked":
      return [];
    case "inventory.bundles.waiting":
      return { count: 0 };
    case "inventory.bundles.save":
    case "inventory.bundles.setActive":
    case "inventory.bundles.answer":
      throw new Error("admin.saveFailed");

    /* The demo signs in as a vendor `manager` who already has a store, so the
       honest answer is that they have no application waiting. */
    case "inventory.applications.mine":
      return null;
    case "inventory.applications.list":
      return { rows: [], total: 0, page: 1, pageSize: DEFAULT_PAGE_SIZE };
    case "inventory.applications.waiting":
      return 0;
    case "inventory.applications.myDocuments":
    case "inventory.applications.documents":
      return [];
    case "inventory.applications.save":
    case "inventory.applications.submit":
    case "inventory.applications.approve":
    case "inventory.applications.reject":
    case "inventory.applications.requestMore":
    case "inventory.applications.removeDocument":
    case "inventory.applications.reviewDocument":
      throw new Error("admin.saveFailed");

    /* No codes and no cards in the fixtures, and inventing one would be a
       code somebody types into a real shop and finds does not exist. */
    case "orders.quoteVoucher":
      return { ok: false, reason: "voucher.unknown" };
    case "orders.vouchers":
      return { codes: [], cards: [], codeCount: 0, cardCount: 0 };
    case "orders.saveDiscountCode":
    case "orders.createGiftCard":
      throw new Error("admin.saveFailed");

    /* The demo signs in as a vendor, and the signals are admin-only — so the
       page never asks. Answered anyway, because a procedure the demo cannot
       name is one that throws the day somebody signs in as an admin. */
    case "orders.reviewWatch":
    case "orders.referralWatch":
    case "orders.risk":
      return [];
    case "orders.fraudUnseen":
      return { orders: 0, watch: 0 };
    case "orders.fraudSeen":
      return undefined;

    /* The demo signs in as a vendor `manager` and its fixtures hold no orders,
       so the seller's desk is reachable and honestly empty — which is also the
       only state it could have without an order to act on. */
    case "orders.forSeller":
      return { rows: [], total: 0, page: 1, pageSize: DEFAULT_PAGE_SIZE, counts: { all: 0, toDo: 0, onTheWay: 0, toCollect: 0, done: 0, cancelled: 0 } };
    case "orders.moveMany":
      return { lines: 0, orders: 0, refused: [] };
    case "orders.deskExport":
      return { orders: [], capped: false };
    case "orders.deskCounts":
      return { all: 0, toDo: 0, onTheWay: 0, toCollect: 0, done: 0, cancelled: 0 };
    case "orders.forSellerDetail":
      return null;
    case "orders.setFulfilment":
      throw new Error("orders.lineGone");
    case "orders.markCollected":
      return { recorded: false };
    /* A demo shopper has no orders, so there is no parcel to rate or claim
       on — the server's own answer to a reference it cannot find. */
    /* The switchboard (2.3): everything on, which is what a database nobody
       has touched means. The demo manager cannot reach the page, so the list
       and the setter are unreachable — answered anyway, as the others are. */
    case "features.states":
      return defaultStates();
    case "features.list":
      return FEATURE_KEYS.map(key => ({ key, enabled: true, updatedAt: null, updatedByEmail: null }));
    case "features.set":
      throw new Error("platform.configure");
    /* The referral rates at their defaults; setting them is NetLet's. */
    case "features.settings":
      return SETTING_KEYS.map(key => ({ key, value: SETTINGS[key].defaultValue, defaultValue: SETTINGS[key].defaultValue, min: SETTINGS[key].min, max: SETTINGS[key].max, unit: SETTINGS[key].unit, updatedAt: null, updatedByEmail: null }));
    case "features.setSetting":
      throw new Error("platform.configure");
    /* Payout runs (3.3.21): nothing is ever paid in the demo, so nothing is
       due and nothing has been sent. Recording is NetLet's and the demo
       manager is refused, as a real one would be. */
    case "finance.payoutBatches":
      return [];
    case "finance.payoutHistory":
      return { rows: [], total: 0, page: 1, pageSize: 20 };
    /* No server to fetch a manufacturer's page with; the upload panel is absent in the demo anyway. */
    case "media.scanPage":
      throw new Error("manufacturer.unreachable");
    /* Finding a page, drawing and drafting all need the model the demo has none of. */
    case "media.findPages":
      throw new Error("manufacturer.searchOff");
    case "tryOn.make":
    case "guides.draft":
    case "guides.picture":
    case "subcategoryPictures.draw":
      throw new Error("drawing.off");
    /* The pictures are NetLet's to keep, and the demo is a store's manager. */
    case "subcategoryPictures.set":
      throw new Error("FORBIDDEN:platform.configure");
    /* So is the home page's banner (`content.manage`). */
    case "homeBanner.set":
      throw new Error("FORBIDDEN:content.manage");
    /* The occasions desk is NetLet's too. */
    case "occasions.list":
    case "occasions.get":
    case "occasions.save":
    case "occasions.setStatus":
    case "occasions.hide":
    case "occasions.delete":
      throw new Error("FORBIDDEN:platform.configure");
    /* The guides desk is NetLet's, and the demo is a store's manager. */
    case "guides.get":
    case "guides.save":
    case "guides.setStatus":
    case "guides.delete":
      throw new Error("guides.notFound");
    /* Every step of sending money is NetLet's, and the demo is a store's manager. */
    case "finance.preparePayout":
    case "finance.prepareAllPayouts":
    case "finance.preparedPayouts":
    case "finance.makePayoutFile":
    case "finance.payoutFiles":
    case "finance.downloadPayoutFile":
    case "finance.markPayoutSent":
    case "finance.cancelPayout":
      throw new Error("payouts.record");
    /* Subscribe & Save (3.1.19): the demo shopper is a guest with no address
       book, and no demo seller offers standing orders. */
    /* No model in the demo: the photo panel says nothing is looking yet. */
    case "search.photoAvailable":
      return { available: false };
    case "search.photo":
      return { kind: "unavailable" };
    /* "Find similar" with no model is the department; the demo's whole
       catalogue stands in for it. */
    case "search.similar":
      return { kind: "department", department: null };
    /* Talking to NetLet (3.5.1): the demo shopper is a guest and the demo
       portal is a seller, so neither has conversations with NetLet. */
    case "support.mine":
      return [];
    case "support.channels":
      /* NetLet's own published details, the defaults a deployment starts from. */
      return {
        whatsapp: null,
        phone: supportNumber(NETLET_CONTACT.phone),
        email: contactEmail(NETLET_CONTACT.email),
        visit: visitDetails(NETLET_CONTACT.address, NETLET_CONTACT.addressAr),
        social: [],
        company: null,
      };
    case "support.unread":
    case "support.waiting":
    case "notifications.unread":
      return 0;
    /* The demo has nobody to tell anything. */
    case "notifications.list":
      return { entries: [], total: 0, unread: 0, page: 1, pageSize: 20 };
    case "notifications.email":
      return true;
    case "notifications.channels":
      return { email: false };
    /* Nothing draws in the demo. */
    case "tryOn.offered":
    case "media.aiAvailable":
    case "guides.aiAvailable":
    case "subcategoryPictures.drawable":
      return false;
    /* Nobody curated an occasion for an invented shop: the home page is the calendar's own. */
    case "occasions.live":
      return { ready: false, occasions: [], replaced: [] };
    case "occasions.bySlug":
      return { occasion: null, hidden: false, products: [] };
    /* No guide is written for an invented shop; the pages say there are none. */
    case "guides.published":
      return [];
    case "guides.bySlug":
      return null;
    case "guides.list":
      return { rows: [], total: 0, page: 1, pageSize: DEFAULT_PAGE_SIZE };
    case "notifications.markRead":
      return { ok: true } as const;
    case "notifications.setEmail":
      return Boolean((rawInput as { allows?: boolean } | undefined)?.allows);
    case "support.inbox":
      return { rows: [], total: 0, page: 1, pageSize: DEFAULT_PAGE_SIZE };
    case "support.open":
    case "support.thread":
    case "support.reply":
    case "support.resolve":
    case "support.staffThread":
    case "support.staffReply":
    case "support.staffResolve":
      throw new Error("support.notFound");
    /* Fulfilled by NetLet (4.2): built now, activated later — the demo has no
       centre open, so the seller's desk says the programme has not started. */
    case "fulfilment.open":
      return false;
    case "fulfilment.centres":
    case "fulfilment.sendable":
      return [];
    case "fulfilment.shipments":
    case "fulfilment.held":
    case "fulfilment.charges":
      return { rows: [], total: 0, page: 1, pageSize: DEFAULT_PAGE_SIZE };
    case "fulfilment.pickList":
      return { orders: [], truncated: false };
    case "fulfilment.waiting":
      return { toReceive: 0, toPick: 0 };
    case "fulfilment.announce":
      throw new Error("fulfilment.noCentre");
    case "fulfilment.createCentre":
    case "fulfilment.setCentreActive":
    case "fulfilment.receive":
    case "fulfilment.returnToSeller":
    case "fulfilment.markPacked":
    case "fulfilment.setPackRate":
    case "fulfilment.cancel":
      throw new Error("fulfilment.notFound");
    /* Membership (4.1): the demo shopper is a guest and the demo portal a seller. */
    case "membership.mine":
      return { member: false, until: null, freeDeliveryOver: null, pointsPerMonth: 0, points: 0 };
    case "membership.list":
      return { rows: [], total: 0, page: 1, pageSize: DEFAULT_PAGE_SIZE };
    case "membership.terms":
      return { freeDeliveryOver: null, pointsPerMonth: 0 };
    case "membership.report":
      return { members: 0, orders: 0, waived: "0.000" };
    case "membership.grant":
    case "membership.end":
    case "membership.setTerms":
    case "membership.setPointsPrice":
      throw new Error("membership.notFound");
    case "membership.buy":
      throw new Error("membership.notForSale");
    /* No model in the demo, through the branch a deployment with no key takes. */
    case "support.draftAvailable":
      return false;
    case "support.draft":
      return { kind: "unavailable" };
    /* Live tracking (3.4.3): nothing is ever on the road in the demo. */
    case "orders.tracking":
      return [];
    case "dispatch.mySharing":
      return { sharing: false, recordedAt: null };
    case "dispatch.sharePosition":
    case "dispatch.stopSharing":
      throw new Error("tracking.notDriver");
    case "autoPurchase.mine":
      return { ready: true, payment: "cod", plans: [] };
    case "autoPurchase.overview":
      return { ready: true, active: 0, paused: 0, due: 0, lastTick: null, scheduled: false };
    case "autoPurchase.create":
    case "autoPurchase.add":
    case "autoPurchase.change":
    case "autoPurchase.changeItem":
    case "autoPurchase.runDue":
      throw new Error("auto.notOpen");
    case "subscriptions.mine":
      return [];
    case "subscriptions.overview":
      return { active: 0, paused: 0, due: 0, scheduled: false };
    case "subscriptions.create":
    case "subscriptions.change":
    case "subscriptions.runDue":
      throw new Error("subscriptions.notOffered");
    /* Placements (3.3.15): nobody has paid for one in the demo, so the
       shelves are absent; booking is an owner's and the demo is a manager. */
    case "ads.sponsored":
    case "ads.banners":
      return [];
    case "ads.bannersWaiting":
      return 0;
    case "ads.reviewBanner":
      throw new Error("ads.notFound");
    case "ads.list":
      return { rows: [], total: 0, page: 1, pageSize: DEFAULT_PAGE_SIZE };
    case "ads.calendar":
    case "ads.quote":
    case "ads.book":
    case "ads.cancel":
      throw new Error("ads.notYours");
    /* Sponsored products are asked for and paid for by a store's owner, and
       the demo is a manager: nothing waits, and every act is refused as the
       server refuses it. */
    case "sponsor.waiting":
      return { forNetLet: 0, toPay: 0 };
    case "sponsor.quote":
    case "sponsor.request":
    case "sponsor.list":
    case "sponsor.approve":
    case "sponsor.decline":
    case "sponsor.payFromEarnings":
    case "sponsor.sendTransfer":
    case "sponsor.confirmPayment":
    case "sponsor.notReceived":
    case "sponsor.withdraw":
    case "sponsor.stop":
      throw new Error("sponsor.notYours");
    /* NetLet's team is a full administrator's or HR's, and the demo is a
       store's manager: the link is not in its menu, and the API refuses it. */
    case "team.desk":
    case "team.add":
    case "team.create":
    case "team.setRole":
    case "team.remove":
    case "team.setTwoStep":
    case "team.editMember":
    case "team.roles.create":
    case "team.roles.update":
    case "team.roles.delete":
      throw new Error("team.notAllowed");
    /* Affiliates (3.7): the demo shopper is a guest, so there is no account to
       join with and no link anybody arrived through. */
    case "affiliates.mine":
    case "affiliates.products":
      return null;
    case "affiliates.code":
      return { code: null, joined: false };
    case "affiliates.sharers":
      return [];
    case "affiliates.waiting":
      return 0;
    case "affiliates.list":
      return { rows: [], total: 0, page: 1, pageSize: DEFAULT_PAGE_SIZE };
    /* Commission proposals and the desk (3.3.2, 3.3.9): the demo manager has
       none, and deciding or granting is NetLet's. */
    case "commission.list":
    case "commission.stores":
      return { rows: [], total: 0, page: 1, pageSize: DEFAULT_PAGE_SIZE };
    case "commission.waiting":
      return 0;
    /* The demo store has no warnings (3.3.18), and issuing one is NetLet's. */
    case "warnings.list":
      return { rows: [], standing: 0, suspendAt: 3, since: null };
    case "warnings.issue":
    case "warnings.withdraw":
      throw new Error("vendor.approve");
    /* The demo's products carry no catalogues, and with no server there is
       nowhere for an upload to go, so the editor says the section is closed. */
    case "catalogues.forProduct":
      return [];
    case "catalogues.editor":
      return { ready: false, items: [], goesLive: false, room: 0 };
    case "catalogues.remove":
      throw new Error("catalogue.notFound");
    case "catalogues.waiting":
    case "catalogues.waitingCount":
    case "catalogues.decide":
      throw new Error("FORBIDDEN:product.review");
    /* The ways a store takes payment (0093): the demo's manager may choose
       them, and every store takes all four until it has. A save is answered
       as saved and kept nowhere, the demo's rule for a write. */
    case "storePayments.get":
      return demoStorePayments(true, null, ["knet", "card", "apple_pay"]);
    case "storePayments.set": {
      const online = Array.isArray(input.online) ? input.online.map(String) : [];
      if (!input.cod && !online.some((m: string) => ["knet", "card", "apple_pay"].includes(m))) throw new Error("storePay.needOne");
      return demoStorePayments(Boolean(input.cod), typeof input.codCeiling === "string" && input.codCeiling ? input.codCeiling : null, online);
    }
    /* A store's documents are its owner's and NetLet's; the demo's manager is neither. */
    case "storeDocuments.list":
    case "storeDocuments.remove":
      throw new Error("vendor.editProfile");
    case "commission.propose":
    case "commission.withdraw":
    case "commission.decide":
    case "inventory.people.setGrant":
      throw new Error("vendor.setCommission");
    case "affiliates.join":
    case "affiliates.payout":
    case "affiliates.update":
    case "affiliates.setProduct":
      throw new Error("affiliate.notFound");
    /* Invoices (3.6.6): nothing is ever paid in the demo, so nothing is
       invoiced — the server's own answer to a number it cannot find. */
    case "invoices.verify":
      return null;
    case "invoices.get":
      throw new Error("invoice.notFound");
    case "invoices.list":
      return { rows: [], total: 0, page: 1, pageSize: DEFAULT_PAGE_SIZE };
    /* Returns (3.2.8): no orders in the demo, so nothing to send back. */
    case "returns.fit":
      return { tooSmall: 0, tooLarge: 0 };
    /* The demo shopper is a guest with no orders, so no past sizes. */
    case "returns.mySizes":
      return [];
    case "returns.list":
      return [];
    case "returns.waiting":
      return 0;
    case "orders.requestReturn":
    case "orders.cancelReturn":
    /* No model reads notes in the demo. */
    case "returns.readAvailable":
      return false;
    case "returns.read":
      return null;
    case "returns.decide":
    case "returns.collect":
    case "returns.receive":
    case "returns.refundPaid":
      throw new Error("returns.notFound");
    case "orders.rateDelivery":
    case "orders.claimDamage":
      throw new Error("parcel.notFound");

    case "offers.openOn":
      return [];
    case "offers.mine":
      return null;
    case "offers.list":
      return [];
    case "offers.inbox":
      return { rows: [], total: 0, page: 1, pageSize: 50 };
    case "offers.waiting":
      return 0;
    case "offers.storeOpen":
      return false;
    case "offers.cartInterest":
      return { rows: [], total: 0, page: 1, pageSize: 50, ready: true };
    case "offers.cartInterestCount":
      return 0;
    case "offers.sendToCart":
      throw new Error("offers.lineGone");
    case "offers.request":
    case "offers.withdraw":
    case "offers.answer":
    case "offers.decline":
    case "offers.setStoreOpen":
    case "offers.setProductOpen":
      return { ok: true };

    /*
     * The demo has a shopper with no history, so the honest balance is zero —
     * and a demo that handed out points would be inventing a payout. The code
     * is real, because it is derived from an account id rather than stored.
     */
    case "rewards.mine":
      return {
        code: referralCodeFor(1),
        balance: 0,
        held: 0,
        nextRelease: null,
        spendValue: "0.000",
        cashOutValue: "0.000",
        cashOut: { ok: false, shortBy: MIN_CASH_OUT_POINTS },
        minimumCashOut: MIN_CASH_OUT_POINTS,
        invited: 0,
        qualified: 0,
        entries: [],
      };
    /* Nothing to cash out, and the page refuses before asking. */
    case "rewards.cashOut":
      throw new Error("rewards.cannotCashOut");
    case "rewards.pendingCashOuts":
      return [];
    case "rewards.settleCashOut":
      return { settled: false };

    /* The demo signs in as a vendor `manager`; the payouts read is scoped to
       their own store, so it is reachable and honestly empty. */
    case "finance.payouts":
      return { vendors: [], owed: "0.000", truncated: false };
    case "finance.payoutsDue":
      return [];
    case "finance.platformLicensed":
      return [];

    case "reviews.forProduct":
      return { items: [], summary: null, total: 0 };
    case "reviews.mine":
      return [];
    case "reviews.write":
      return { id: 1, state: "published" };
    case "reviews.edit":
      return { state: "published" };
    case "reviews.waiting":
      return { items: [], total: 0 };
    case "reviews.waitingCount":
      return 0;
    case "reviews.remove":
    case "reviews.reply":
    case "reviews.setHidden":
      return undefined;

    case "wishlists.mine":
      return [];
    case "wishlists.get":
      return { list: { id: 1, title: "", visibility: "private" as const, ownerName: null }, items: [] };
    case "wishlists.shareLink":
    case "wishlists.phone":
    case "wishlists.byToken":
      return null;
    case "wishlists.findByPhone":
    case "wishlists.findByName":
    case "wishlists.wishedIds":
      return [];
    case "wishlists.create":
      return 1;
    case "wishlists.wish":
      return { listId: 1, title: "", created: false };
    case "wishlists.unwish":
      return { lists: 0 };
    case "wishlists.moveItem":
      return { to: "saved", listId: null, title: null, created: false };
    case "wishlists.setPhone":
      return null;
    case "wishlists.update":
    case "wishlists.remove":
    case "wishlists.addItem":
    case "wishlists.removeItem":
    case "wishlists.claim":
    case "wishlists.release":
      return undefined;
    // Nobody is signed in to be waiting, so the demand line stays off.
    case "customer.follows.demand":
      return 0;
    // Nobody is signed in to be reached; nothing is sent from the demo.
    case "customer.follows.reach":
      return { email: false };
    case "customer.details.get":
    case "customer.details.save":
      return { firstName: null, lastName: null, phone: null, gender: null, birthday: null };
    /* No account, so no default to keep: cash on delivery, the one way the
       shop takes, and the device's own address key carries the rest. */
    case "customer.defaults.get":
      return { ready: false, addressId: null, governorate: null, payment: "cod", choosable: ["cod"] };
    case "customer.defaults.setAddress":
    case "customer.defaults.setPayment":
      return { saved: false };
    // Nowhere to keep a photo in the demo, so none is offered.
    case "customer.photo.get":
    case "customer.photo.remove":
      return { ready: false, url: null };
    case "customer.profile.update":
    case "customer.saved.set":
    case "customer.notifications.set":
    case "customer.follows.set":
    /* The book needs an account and the demo has none, so these are accepted
       and discarded like every other write here. */
    case "customer.addresses.add":
    case "customer.addresses.update":
    case "customer.addresses.remove":
      return { success: true } as const;

    /*
     * The dispatch board (2.2, 3.4.2). The demo signs in as a vendor manager,
     * and a seller reaches no part of dispatch at all — so the honest answer is
     * the one a real deployment gives them: not a courier, and an empty board.
     * The page then draws nothing, through the same branch rather than a
     * special case.
     */
    case "dispatch.me":
      return { kind: "vendor" as const };
    case "dispatch.board":
      return { parcels: [], truncated: false, attemptsOpen: false };
    case "dispatch.waiting":
      return 0;
    case "dispatch.couriers.list":
    case "dispatch.couriers.members":
      return [];
    /* The demo is a store's manager, who is not the delivery desk. */
    case "dispatch.couriers.details":
      return { ready: true, companies: [] };
    case "dispatch.couriers.addNewDriver":
    case "dispatch.couriers.sendDriverReset":
      throw new Error("error.invalidInput");
    /* Ratings and claims (3.4.2, 3.4.4): the demo's vendor manager files
       claims and reads its own, which in a demo with no orders is none. */
    case "dispatch.scores":
      return { scores: [], recent: [] };
    case "dispatch.claims.list":
    case "dispatch.claims.ledger":
      return [];
    case "dispatch.claims.openCount":
      return 0;
    case "dispatch.claims.file":
      throw new Error("parcel.notFound");
    /* No shopper holds a code in the demo, so nothing it is shown is one. */
    case "dispatch.handover":
      throw new Error("dispatch.scanUnknown");
    /* The demo is a store's manager, never a driver at a door (0096). */
    case "dispatch.attempt":
      throw new Error("attempt.driversOnly");
    case "dispatch.claims.respond":
    case "dispatch.claims.decide":
      return { success: true } as const;
    case "dispatch.assign":
    case "dispatch.move":
    case "dispatch.couriers.create":
    case "dispatch.couriers.update":
    case "dispatch.couriers.setStatus":
    case "dispatch.couriers.addMember":
    case "dispatch.couriers.removeMember":
      return { success: true } as const;

    /* The admin portal. The demo has no server, so it answers as a vendor manager
       against fixtures — see demoInventory.ts. Writes are accepted and
       discarded; nothing here is persisted. */
    case "inventory.me":
      return demoInventoryActor;
    case "inventory.categories":
      return demoCategories;
    /* The portal's search, over the invented shelf the demo store holds: its
       products by their names, the one desk it has records for. */
    case "portal.search": {
      const query = portalSearchTerm((input as { q?: string } | undefined)?.q);
      if (!asksServer(query)) return { query, sections: [] };
      const words = query.toLowerCase().split(" ");
      const found = demoInventoryProducts.filter(row => words.every(word => `${row.title} ${row.variants.map(variant => variant.sku ?? "").join(" ")}`.toLowerCase().includes(word)));
      const hits: PortalHit[] = found.slice(0, PORTAL_SEARCH_PER_KIND).map(row => ({
        kind: "product", id: row.id, path: hitPath("product", row.id, String(row.id)), title: row.title, titleAr: row.titleAr,
        detail: row.variants[0]?.sku ?? null, photoUrl: null, status: row.status, amount: row.variants[0]?.price ?? null, struck: false, date: null,
      }));
      return { query, sections: found.length ? [{ kind: "product", total: found.length, hits, seeAll: seeAllPath("product", query) }] : [] };
    }
    case "inventory.products.list":
      return onePage(demoInventoryProducts.filter(row =>
        !(input as { status?: string })?.status || row.status === (input as { status?: string }).status));
    case "inventory.products.get":
      return demoInventoryProducts.find(row => row.id === (input as { id: number })?.id) ?? null;
    /* Tax (0087) is off in the demo, as on a new shop, and deciding it is NetLet's. */
    case "inventory.products.tax":
      return { ready: true, on: false, ratePercent: "5.00", allProducts: true, choice: null, taxed: true, mayChange: false };
    case "inventory.products.setTax":
      throw new Error("platform.configure");
    case "inventory.vendors.list":
      return { ...onePage([]), counts: { all: 0, pending: 0, approved: 0, suspended: 0 } };
    case "inventory.vendors.members":
      return [];
    /* Admin-only, like the list above: the demo actor is a vendor manager and
       the route refuses before this is reached. */
    case "inventory.vendors.get":
      return null;
    /* The demo actor is a vendor manager, so the counts are that vendor's and
       the platform-wide vendor numbers are zero — the same shape the server
       returns for a vendor, rather than an admin's view a manager never has. */
    case "inventory.overview":
      return demoOverview;
    /* Nothing is written in the demo, so nothing is changed and nothing refused. */
    case "inventory.products.bulk":
      return { done: 0, refused: [] };
    /* The invented catalogue has sold nothing: the same empty summary a new
       shop gets, rather than invented takings. */
    case "inventory.sales":
      return summarise([], [], new Date());
    case "inventory.lowStock":
      return onePage(demoLowStock);
    /* The same empty takings as the sales summary, over the fixtures' shelf. */
    case "inventory.dashboard":
      return buildDashboard({
        lines: [],
        now: new Date(),
        range: ((input as { range?: DashboardRange } | undefined)?.range ?? DEFAULT_DASHBOARD_RANGE),
        stock: demoStockHealth,
        accountDays: null,
      });
    case "inventory.stockHealth":
      return demoStockHealth;
    /* Nobody has opened the invented catalogue: every product listed with
       no views, the honest answer for a shop on its first day. */
    case "inventory.views": {
      const asked = input as { range?: ViewRange; productId?: number } | undefined;
      const shelf = demoInventoryProducts.filter(product => product.status === "published" && (asked?.productId === undefined || product.id === asked.productId));
      return buildViewsReport({
        now: new Date(),
        range: asked?.range ?? DEFAULT_VIEW_RANGE,
        ready: true,
        dayChannels: [],
        sources: [],
        productChannels: [],
        productPrevious: [],
        products: shelf.map(product => ({
          productId: product.id,
          title: product.title,
          titleAr: product.titleAr,
          handle: product.handle,
          image: null,
          vendorName: null,
          published: true,
          inCarts: 0,
          units: 0,
          orders: 0,
        })),
        orders: { current: 0, previous: 0 },
        productCount: shelf.length,
      });
    }
    /* The brief is rules over the fixtures; with no model behind the demo,
       the question box is not drawn — the branch a shop with no gateway takes. */
    case "inventory.copilot.brief":
      return {
        insights: briefFrom({
          today: new Date().toISOString().slice(0, 10),
          stock: { ...demoStockHealth, lowest: [] },
          waiting: [],
          pages: ["/admin", "/admin/products", "/admin/stock", "/admin/orders"],
        }),
        ask: false,
        inquiries: 0,
      };
    case "inventory.copilot.ask":
      return { kind: "unavailable" };
    /* Nothing is written in the demo: the answer the server gives, discarded. */
    case "inventory.variants.setReorderPoint":
      return { variantId: (input as { variantId: number }).variantId, lowStockAt: (input as { lowStockAt: number | null }).lowStockAt };
    case "inventory.stockHistory":
      return demoStockHistory;
    /* Derived from the same fixtures the product list renders, so the panel
       and the table behind it cannot disagree. */
    case "inventory.health":
      return demoHealth;
    /* Admin-only, and the demo actor is a vendor manager — so an empty list is
       the honest answer rather than invented evidence. The route refuses
       before this is reached anyway. */
    case "inventory.audit":
      return [];
    case "inventory.auditPage":
      return onePage([]);
    /* People is admin-only. A demo vendor manager cannot reach the page at
       all, so the list is empty rather than invented. */
    case "inventory.people.list":
      return onePage([]);
    /*
     * Creating returns a row the editor can navigate to. The other writes are
     * accepted and discarded — but every one the portal can reach has to be
     * here, or a button in the demo throws instead of doing nothing, which is
     * worse than either.
     */
    /*
     * Creating hands back an id the editor can actually open. Inventing a new
     * one would navigate to a product no fixture has, so the demo's own
     * "New product" would land on "not found" — a dead end that looks like a
     * bug in the portal rather than a limit of the demo.
     */
    case "inventory.products.create":
      return { ...demoInventoryProducts[0], title: (input as { title?: string })?.title ?? "New product", status: "draft" };
    /* No model behind the demo, so the Arabic draft button is not drawn —
       the branch a deployment with no key takes. */
    case "inventory.products.arabicDraftAvailable":
      return false;
    case "inventory.products.draftArabicTitle":
      return { kind: "unavailable" };
    case "inventory.products.update":
    case "inventory.products.setImages":
    case "inventory.products.setStatus":
    case "inventory.products.review":
    /* What the shelf would read, as the server answers; nothing is kept. */
    case "inventory.variants.adjustStock": {
      const { variantId, delta } = input as { variantId: number; delta: number };
      const variant = demoInventoryProducts.flatMap(row => row.variants).find(entry => entry.id === variantId);
      return Math.max(0, (variant?.stock ?? 0) + delta);
    }
    case "inventory.variants.save":
    case "inventory.people.setAdmin":
    case "inventory.people.addToVendor":
    case "inventory.people.removeFromVendor":
    case "inventory.products.setCommission":
    case "inventory.vendors.create":
    case "inventory.vendors.updateProfile":
    case "auth.updateName":
    case "auth.updateNameParts":
    case "auth.changeEmail":
    case "auth.changePassword":
    case "inventory.vendors.addNewMember":
    case "inventory.vendors.sendPasswordReset":
    case "inventory.vendors.setBadges":
    case "inventory.vendors.setCommission":
    case "inventory.vendors.setStatus":
    case "inventory.vendors.setMemberRole":
    case "inventory.vendors.removeMember":
      return { success: true } as const;

    default:
      throw new TRPCClientError(`${path} is not available in the static demo.`);
  }
}

export const demoLink: TRPCLink<AppRouter> =
  () =>
  ({ op }) =>
    observable(observer => {
      try {
        observer.next({ result: { data: resolve(op.path, op.input) } });
        observer.complete();
      } catch (error) {
        observer.error(
          error instanceof TRPCClientError
            ? (error as TRPCClientError<AppRouter>)
            : (TRPCClientError.from(
                error as Error
              ) as TRPCClientError<AppRouter>)
        );
      }
      return () => {};
    });

/** The invented stores selling these products, the one selling the most first (`rankStores`). */
function demoSellingStores(found: { vendor?: string | null }[]) {
  const slugOf = (name: string) => name.toLowerCase().replace(/[^a-z0-9]+/g, "-");
  const names = [...new Set(found.map(product => product.vendor).filter((name): name is string => Boolean(name)))];
  const ids = new Map(names.map((name, index) => [name, index]));
  return rankStores(found.map(product => ({ vendorId: product.vendor ? ids.get(product.vendor) ?? null : null }))).map(tally => {
    const name = names[tally.vendorId];
    return {
      slug: slugOf(name),
      name,
      otherName: null,
      logoUrl: null,
      products: demoCatalog.filter(product => product.vendor === name).length,
      rating: null,
      badges: [],
      matching: tally.matching,
    };
  });
}

/** One store's ways to pay, as `storePayments.get` answers them. */
function demoStorePayments(cod: boolean, codCeiling: string | null, chosen: string[]) {
  const online = cleanOnline(chosen);
  return { vendorId: 1, name: "Demo Store", nameAr: null, ready: true, cod, codCeiling, online, methods: storeMethods(cod, online), live: ONLINE_CHECKOUT_LIVE };
}
