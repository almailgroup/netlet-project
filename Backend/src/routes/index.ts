import { adsRouter } from "./ads.js";
import { sponsorRouter } from "./sponsor.js";
import { mediaRouter } from "./media.js";
import { subscriptionsRouter } from "./subscriptions.js";
import { autoPurchaseRouter } from "./autoPurchase.js";
import { supportRouter } from "./support.js";
import { notificationsRouter } from "./notifications.js";
import { devicesRouter } from "./devices.js";
import { teamRouter } from "./team.js";
import { tryOnRouter } from "./tryOn.js";
import { guidesRouter } from "./guides.js";
import { occasionsRouter } from "./occasions.js";
import { subcategoryPicturesRouter } from "./subcategoryPictures.js";
import { homeBannerRouter } from "./homeBanner.js";
import { fulfilmentRouter } from "./fulfilment.js";
import { membershipRouter } from "./membership.js";
import { affiliatesRouter } from "./affiliates.js";
import { commissionRouter } from "./commission.js";
import { warningsRouter } from "./warnings.js";
import { storeDocumentsRouter } from "./storeDocuments.js";
import { storePaymentsRouter } from "./storePayments.js";
import { cataloguesRouter } from "./catalogues.js";
import { authRouter } from "./auth.js";
import { router } from "../core/trpc.js";
import { commerceRouter } from "./commerce.js";
import { customerRouter } from "./customer.js";
import { dispatchRouter } from "./dispatch.js";
import { featuresRouter } from "./features.js";
import { invoicesRouter } from "./invoices.js";
import { returnsRouter } from "./returns.js";
import { inventoryRouter } from "./inventory.js";
import { offersRouter } from "./offers.js";
import { ordersRouter } from "./orders.js";
import { recommendationsRouter } from "./recommendations.js";
import { rewardsRouter } from "./rewards.js";
import { helpRouter } from "./help.js";
import { financeRouter } from "./finance.js";
import { reviewsRouter } from "./reviews.js";
import { warrantyRouter } from "./warranty.js";
import { frequentRouter } from "./frequent.js";
import { searchRouter } from "./search.js";
import { togetherRouter } from "./together.js";
import { wishlistsRouter } from "./wishlists.js";
import { mapsRouter } from "./maps.js";
import { aiRouter } from "./ai.js";
import { portalRouter } from "./portal.js";

export const appRouter = router({
  ads: adsRouter,
  portal: portalRouter,
  sponsor: sponsorRouter,
  media: mediaRouter,
  subscriptions: subscriptionsRouter,
  autoPurchase: autoPurchaseRouter,
  support: supportRouter,
  notifications: notificationsRouter,
  devices: devicesRouter,
  team: teamRouter,
  tryOn: tryOnRouter,
  guides: guidesRouter,
  occasions: occasionsRouter,
  subcategoryPictures: subcategoryPicturesRouter,
  homeBanner: homeBannerRouter,
  fulfilment: fulfilmentRouter,
  membership: membershipRouter,
  affiliates: affiliatesRouter,
  commission: commissionRouter,
  warnings: warningsRouter,
  storeDocuments: storeDocumentsRouter,
  storePayments: storePaymentsRouter,
  catalogues: cataloguesRouter,
  auth: authRouter,
  commerce: commerceRouter,
  customer: customerRouter,
  dispatch: dispatchRouter,
  features: featuresRouter,
  invoices: invoicesRouter,
  returns: returnsRouter,
  inventory: inventoryRouter,
  offers: offersRouter,
  orders: ordersRouter,
  recommendations: recommendationsRouter,
  rewards: rewardsRouter,
  help: helpRouter,
  finance: financeRouter,
  reviews: reviewsRouter,
  warranty: warrantyRouter,
  frequent: frequentRouter,
  search: searchRouter,
  together: togetherRouter,
  wishlists: wishlistsRouter,
  maps: mapsRouter,
  ai: aiRouter,
});

export type AppRouter = typeof appRouter;
