import SwiftUI

/// Draws the portal page a web address names (`PortalPage`), the way the
/// web's route table does for `/admin/...`; an address the app has no page
/// for opens the overview, which offers only what it does draw.
struct PortalRouter: View {
    let path: String

    var body: some View {
        switch PortalPage(path) ?? .home {
        case .home: PortalHomeView()
        case .products(let vendorId): PortalProductsView(vendorId: vendorId)
        case .newProduct(let vendorId): NewListingView(vendorId: vendorId)
        case .product(let id): PortalProductEditorView(productId: id)
        case .orders(let view): PortalOrdersView(initialView: view)
        case .stock: PortalStockView()
        case .views: PortalViewsView()
        case .offers: PortalOffersView()
        case .returns: PortalReturnsView()
        case .warranty: PortalWarrantyView()
        case .team: PortalTeamView()
        case .payouts: PortalPayoutsView()
        case .bundles: PortalBundlesView()
        case .importProducts: PortalImportView()
        case .dispatch: PortalDispatchView()
        case .claims: PortalClaimsView()
        case .fulfilment: PortalFulfilmentView()
        case .ads: PortalAdsView()
        case .sponsored: PortalSponsoredView()
        case .review: PortalReviewView()
        case .applications: PortalApplicationsView()
        case .people: PortalPeopleView()
        case .audit(let vendorId): PortalAuditView(vendorId: vendorId)
        case .fraud: PortalFraudView()
        case .features: PortalFeaturesView()
        case .subscriptions: PortalSubscriptionsView()
        case .vendors: PortalStoresView()
        case .newVendor: PortalNewStoreView()
        case .vendor(let id): PortalStoreView(vendorId: id)
        case .finance: PortalFinanceView()
        case .invoices: PortalInvoicesView()
        case .promotions: PortalPromotionsView()
        case .affiliates: PortalAffiliatesView()
        case .commission: PortalCommissionView()
        case .devices: PortalDevicesView()
        case .staff: PortalStaffView()
        case .subcategoryPictures: PortalSubcategoryPicturesView()
        case .storeDocuments: PortalStoreDocumentsView()
        case .paymentMethods: PortalPaymentMethodsView()
        case .occasions: PortalOccasionsView()
        case .occasion(let id, let from): PortalOccasionEditorView(occasionId: id, from: from)
        case .membership: PortalMembershipView()
        case .support: PortalSupportView()
        case .supportThread(let id): PortalSupportThreadView(conversationId: id)
        case .guides: PortalGuidesView()
        case .guide(let id): PortalGuideEditorView(guideId: id)
        case .couriers: PortalCouriersView()
        }
    }
}
