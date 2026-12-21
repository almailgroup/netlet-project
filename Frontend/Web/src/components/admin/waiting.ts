/**
 * What waits on whoever is signed in to the portal: one list, read once, for
 * the overview's "Waiting on you" and for the counts beside the menu's links.
 *
 * The overview asked these twenty-odd counts itself, and the menu said
 * nothing: forty-five links and no word on which of them had work behind it,
 * so the way to find out was to go back to the overview. Two readers of one
 * list cannot disagree, and React Query answers the second from the first's
 * cache, so on the overview the menu costs no request at all.
 *
 * **Each count is asked only of somebody who may read it** (`can()`), the
 * overview's rule: `enabled` is what stops a browser asking a question the
 * server would refuse.
 *
 * **The menu's reader is the patient one** (`background`): it asks once the
 * page has had its turn (`MENU_WAIT_MS`), keeps what it heard for two minutes,
 * and asks again on that clock while the tab is in front. A page's own reads
 * share an instance's five connections with it; a badge a second late costs
 * nothing, a page a second late does.
 */
import { trpc } from "@/lib/trpc";
import { can, type Actor, type Capability } from "@shared/inventory/permissions";
import type { MessageKey } from "@shared/i18n/dictionary";
import { useCallback, useEffect, useState } from "react";

export type WaitingTile = {
  label: MessageKey;
  value: number;
  href: string;
  tone?: "urgent" | "quiet";
  /** False for a standing level (a shelf sold out) rather than a queue. */
  menu?: boolean;
};

/** How long the menu lets a page read before asking for its counts. */
export const MENU_WAIT_MS = 1200;
/** How long the menu's counts stand, and how often they are asked again. */
export const MENU_FRESH_MS = 120_000;

export function useWaiting(actor: Actor | null | undefined, { background = false }: { background?: boolean } = {}) {
  const [ready, setReady] = useState(!background);
  useEffect(() => {
    if (!background) return;
    const timer = window.setTimeout(() => setReady(true), MENU_WAIT_MS);
    return () => window.clearTimeout(timer);
  }, [background]);

  const who = actor ?? null;
  const isCourier = who?.kind === "courier";
  const vendorScope = who?.kind === "vendor" ? who.vendorId : undefined;
  const may = (capability: Capability, vendorId?: number) => who !== null && can(who, capability, vendorId);
  const asked = (allowed: boolean) => ({
    enabled: ready && who !== null && allowed,
    ...(background ? { staleTime: MENU_FRESH_MS, refetchInterval: MENU_FRESH_MS } : {}),
  });

  /* A delivery company reaches no part of the catalog, so the inventory
     counts would be a question the server refuses. */
  const counts = trpc.inventory.overview.useQuery(undefined, asked(!isCourier));
  const waitingOffers = trpc.offers.waiting.useQuery({ vendorId: vendorScope }, asked(may("offer.answer", vendorScope)));
  /* Requirement 3.3.8: a seller's changes have always been logged, and a log
     nobody opens is not visibility. This is the count of what this
     administrator has not read. */
  const sellerChanges = trpc.inventory.sellerChanges.useQuery({ limit: 1 }, asked(may("audit.view")));
  /* Somebody waiting to be let in is the most time-sensitive thing in the
     portal: a seller who applied and heard nothing goes and sells elsewhere. */
  const waitingApplications = trpc.inventory.applications.waiting.useQuery(undefined, asked(may("stores.manage")));
  /* Parcels waiting for a driver (2.2, 3.4.2), counted through the same board
     the tile links to so the two cannot disagree. */
  const waitingParcels = trpc.dispatch.waiting.useQuery(undefined, asked(may("delivery.view")));
  /* Damage claims (3.4.2): for NetLet the ones to decide, for a company the
     ones against it still waiting on its answer. */
  const openClaims = trpc.dispatch.claims.openCount.useQuery(undefined, asked(may("delivery.view")));
  /* Returns waiting on this store (3.2.8): collecting, receiving, or cash still
     to hand back. */
  const waitingReturns = trpc.returns.waiting.useQuery(undefined, asked(may("returns.handle", vendorScope)));
  /* Warranty claims nobody has answered (migration 0072). */
  const waitingWarranty = trpc.warranty.waitingCount.useQuery(undefined, asked(may("returns.handle", vendorScope)));
  /* Stores' commission proposals waiting on whoever sets rates (3.3.2). */
  const waitingProposals = trpc.commission.waiting.useQuery(undefined, asked(may("vendor.setCommission")));
  /* Affiliate applications waiting on NetLet (3.7). */
  const waitingAffiliates = trpc.affiliates.waiting.useQuery(undefined, asked(may("affiliate.manage")));
  /* Catalogues a store put under a product, waiting on NetLet before they show. */
  const waitingCatalogues = trpc.catalogues.waitingCount.useQuery(undefined, asked(may("product.review")));
  /* Home banners a store has paid for, waiting on NetLet before they can run. */
  const waitingBanners = trpc.ads.bannersWaiting.useQuery(undefined, asked(may("ads.review")));
  /* Sponsored products: requests and transfers waiting on NetLet, or payments waiting on this store. */
  const waitingSponsors = trpc.sponsor.waiting.useQuery(undefined, asked(may("ads.book")));
  /* Sets other stores made with this store's products, waiting on its answer (3.3.11). */
  const askedBundles = trpc.inventory.bundles.waiting.useQuery(undefined, asked(who?.kind === "vendor" && may("product.edit", who.vendorId)));
  /* Shoppers waiting on NetLet itself (3.5.1). */
  const waitingSupport = trpc.support.waiting.useQuery(undefined, asked(may("support.answer")));
  const atCentres = trpc.fulfilment.waiting.useQuery(undefined, asked(may("fulfilment.operate")));
  /* The desk's own stages (`sellerDesk.ts`): what is to pack, and what has
     arrived with its cash not yet recorded, which holds up the payout. */
  const desk = trpc.orders.deskCounts.useQuery(undefined, asked(!isCourier && may("orders.view", vendorScope)));
  /* Fraud watch's alerts this administrator has not looked at (3.6.5). */
  const fraudAlerts = trpc.orders.fraudUnseen.useQuery(undefined, asked(may("fraud.view")));
  /* Product reviews the automatic check left for a person: the fraud desk's "Waiting" view. */
  const waitingReviews = trpc.reviews.waitingCount.useQuery(undefined, asked(who?.kind === "admin" && may("fraud.view")));
  /* Devices asking for an administrator's rights, waiting on the owner alone. */
  const waitingDevices = trpc.devices.waiting.useQuery(undefined, asked(may("platform.devices")));

  const data = counts.data;
  const mayReview = may("product.review");
  const maySeeVendors = may("stores.view");
  const zeroCommission = data?.zeroCommission ?? [];
  const urgent = "urgent" as const;

  /*
   * "Waiting on you" is only the things somebody has to act on. A count of
   * live products is reassuring; a count of products stuck in review is work.
   * Mixing the two teaches people to stop reading the row.
   */
  const every: WaitingTile[] = [
    { label: "devices.waitingTile", value: waitingDevices.data ?? 0, href: "/admin/devices", tone: urgent },
    { label: "admin.deskToDoTile", value: desk.data?.toDo ?? 0, href: "/admin/orders?view=toDo", tone: urgent },
    { label: "admin.deskToCollectTile", value: desk.data?.toCollect ?? 0, href: "/admin/orders?view=toCollect", tone: urgent },
    { label: "admin.applications", value: waitingApplications.data ?? 0, href: "/admin/applications", tone: urgent },
    ...(mayReview ? [{ label: "admin.countPendingReview" as const, value: data?.pendingReview ?? 0, href: "/admin/review", tone: urgent }] : []),
    ...(mayReview ? [{ label: "catalogue.waitingTile" as const, value: waitingCatalogues.data ?? 0, href: "/admin/review#catalogues", tone: urgent }] : []),
    ...(maySeeVendors ? [{ label: "admin.countVendorsPending" as const, value: data?.vendorsPending ?? 0, href: "/admin/vendors", tone: urgent }] : []),
    ...(may("vendor.setCommission") ? [{ label: "commission.waitingTile" as const, value: waitingProposals.data ?? 0, href: "/admin/commission", tone: urgent }] : []),
    /* A live store charging nothing: allowed, since zero is an instruction,
       but usually a rate nobody set — and it costs every sale until noticed.
       One store goes straight to its page, where the rate is set. */
    ...(maySeeVendors ? [{
      label: "admin.zeroCommissionTile" as const,
      value: zeroCommission.length,
      href: zeroCommission.length === 1 ? `/admin/vendors/${zeroCommission[0].id}` : "/admin/vendors",
      tone: urgent,
    }] : []),
    /* A level, not a queue: a store with forty things sold out would wear
       "42" beside Stock for good, so the overview lists these and the menu
       does not. */
    ...(may("product.view", vendorScope) ? [
      { label: "admin.countOutOfStock" as const, value: data?.outOfStock ?? 0, href: "/admin/stock", tone: urgent, menu: false },
      { label: "admin.countLowStock" as const, value: data?.lowStock ?? 0, href: "/admin/stock", tone: urgent, menu: false },
    ] : []),
    /* A shopper waiting on a price is work, and it runs out: a request nobody
       answers inside the week expires, so this belongs beside the review queue
       rather than among the standing totals. */
    { label: "admin.offersWaiting", value: waitingOffers.data ?? 0, href: "/admin/offers", tone: urgent },
    /* Unread rather than "this week": a rolling window never reaches zero and
       therefore never means anything, and the tile hides itself at zero like
       every other one here. */
    { label: "admin.sellerChanges", value: sellerChanges.data?.unseen ?? 0, href: "/admin/audit", tone: urgent },
    { label: "dispatch.waiting", value: waitingParcels.data ?? 0, href: "/admin/dispatch", tone: urgent },
    { label: "admin.claimsOpenTile", value: openClaims.data ?? 0, href: "/admin/claims", tone: urgent },
    { label: "admin.returnsWaiting", value: waitingReturns.data ?? 0, href: "/admin/returns", tone: urgent },
    { label: "warranty.waitingTile", value: waitingWarranty.data ?? 0, href: "/admin/warranty", tone: urgent },
    { label: "admin.affiliatesWaiting", value: waitingAffiliates.data ?? 0, href: "/admin/affiliates", tone: urgent },
    { label: "admin.bannersWaiting", value: waitingBanners.data ?? 0, href: "/admin/ads", tone: urgent },
    { label: "admin.sponsorsWaiting", value: waitingSponsors.data?.forNetLet ?? 0, href: "/admin/sponsored", tone: urgent },
    { label: "admin.sponsorsToPay", value: waitingSponsors.data?.toPay ?? 0, href: "/admin/sponsored", tone: urgent },
    { label: "admin.bundlesAskedTile", value: askedBundles.data?.count ?? 0, href: "/admin/bundles", tone: urgent },
    { label: "support.waitingTile", value: waitingSupport.data ?? 0, href: "/admin/support", tone: urgent },
    { label: "fraud.ordersTile", value: fraudAlerts.data?.orders ?? 0, href: "/admin/orders", tone: urgent },
    { label: "fraud.watchTile", value: fraudAlerts.data?.watch ?? 0, href: "/admin/fraud", tone: urgent },
    { label: "review.waitingTile", value: waitingReviews.data ?? 0, href: "/admin/fraud?view=waiting", tone: urgent },
    { label: "fulfilment.toReceiveTile", value: atCentres.data?.toReceive ?? 0, href: "/admin/fulfilment" },
    { label: "fulfilment.toPickTile", value: atCentres.data?.toPick ?? 0, href: "/admin/fulfilment", tone: urgent },
  ];
  const tiles = every.filter(tile => tile.value > 0);

  /* Asked again after somebody has done something: a queue just cleared
     should not go on wearing its count for two minutes. Invalidating reaches
     only the counts somebody is reading, so nothing refused is asked. */
  const utils = trpc.useUtils();
  const refresh = useCallback(() => {
    void utils.inventory.overview.invalidate();
    void utils.offers.waiting.invalidate();
    void utils.inventory.sellerChanges.invalidate();
    void utils.inventory.applications.waiting.invalidate();
    void utils.dispatch.waiting.invalidate();
    void utils.dispatch.claims.openCount.invalidate();
    void utils.returns.waiting.invalidate();
    void utils.warranty.waitingCount.invalidate();
    void utils.commission.waiting.invalidate();
    void utils.affiliates.waiting.invalidate();
    void utils.catalogues.waitingCount.invalidate();
    void utils.ads.bannersWaiting.invalidate();
    void utils.sponsor.waiting.invalidate();
    void utils.inventory.bundles.waiting.invalidate();
    void utils.support.waiting.invalidate();
    void utils.fulfilment.waiting.invalidate();
    void utils.orders.deskCounts.invalidate();
    void utils.orders.fraudUnseen.invalidate();
    void utils.reviews.waitingCount.invalidate();
    void utils.devices.waiting.invalidate();
  }, [utils]);

  return { tiles, counts, refresh };
}
