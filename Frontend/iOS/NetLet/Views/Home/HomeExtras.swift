import SwiftUI

/// The home page's shelves that depend on something besides the catalogue —
/// the web's `HomeBanners`, `SponsoredShelf`, `RecommendedRail` and
/// `GuideShelf`. Each asks for its own answer and is absent until it has
/// something true to show: no house banner standing in, no "picked for you"
/// over a list that is nobody's, no guides heading over none.

// MARK: - Paid banners

/// A store's 3:1 picture and headline, approved by NetLet (`ads.banners`).
struct HomeBanner: Decodable, Identifiable, Hashable, Sendable {
    let id: Int
    let imageUrl: String
    let headline: String
    let productHandle: String
    let storeName: String
}

extension API {
    struct SponsoredQuery: Encodable, Sendable {
        let slot: String
        var departmentSlug: String?
        let locale: String
    }

    struct ForMe: Encodable, Sendable {
        let cartId: String?
        let limit: Int
        let locale: String
        /// The phone's browsing history, newest first (`RecentlyViewed`); never stored.
        var viewed: [String]? = nil
        /// Only what is on offer: "Deals picked for you".
        var onOffer: Bool? = nil
    }

    static let homeBanners = Procedure<LocaleOnly, [HomeBanner]>(query: "ads.banners")
    static let sponsored = Procedure<SponsoredQuery, [Product]>(query: "ads.sponsored")
    static let forMe = Procedure<ForMe, Recommendations>(query: "recommendations.forMe")
}

/// The paid banners as a carousel that never moves on its own — a swipe, the
/// arrows, a count — with Sponsored and the store under every slide, and
/// absent when nothing approved runs today.
struct HomeBanners: View {
    @State private var banners: [HomeBanner] = []
    @State private var shown = 0
    @Environment(AppModel.self) private var app
    @Environment(LanguageSettings.self) private var l
    @Environment(\.accessibilityReduceMotion) private var still

    var body: some View {
        VStack(alignment: .leading, spacing: 0) {
            if !banners.isEmpty {
                VStack(alignment: .leading, spacing: 10) {
                    TabView(selection: $shown) {
                        ForEach(Array(banners.enumerated()), id: \.element.id) { index, banner in
                            slide(banner, index: index)
                                .tag(index)
                        }
                    }
                    .tabViewStyle(.page(indexDisplayMode: .never))
                    .turnsFelt(shown)
                    .aspectRatio(3, contentMode: .fit)
                    .clipShape(RoundedRectangle(cornerRadius: 20, style: .continuous))
                    .overlay {
                        if banners.count > 1 {
                            HStack {
                                arrow(previous: true)
                                Spacer()
                                arrow(previous: false)
                            }
                            .padding(.horizontal, 8)
                        }
                    }
                    .accessibilityElement(children: .contain)
                    .accessibilityLabel(l.t("ads.bannersTitle"))
                    if banners.count > 1 {
                        Text(l.t("ads.slideOf", ["index": "\(shown + 1)", "total": "\(banners.count)"]))
                            .font(.inter(12, .semibold))
                            .foregroundStyle(Brand.muted)
                            .frame(maxWidth: .infinity)
                    }
                }
                .padding(.horizontal, 16)
                .padding(.vertical, 16)
            }
        }
        .task(id: l.current) {
            banners = (try? await app.services.api.call(API.homeBanners, .init(locale: l.current.rawValue))) ?? []
            shown = min(shown, max(0, banners.count - 1))
        }
    }

    private func slide(_ banner: HomeBanner, index: Int) -> some View {
        Button {
            app.push(.product(handle: banner.productHandle))
        } label: {
            ZStack(alignment: .bottomLeading) {
                RemoteImage(reference: banner.imageUrl)
                LinearGradient(colors: [Color.black.opacity(0), Color.black.opacity(0.55)], startPoint: .center, endPoint: .bottom)
                VStack(alignment: .leading, spacing: 2) {
                    Text(banner.headline)
                        .font(.inter(15, .heavy))
                        .foregroundStyle(.white)
                        .lineLimit(2)
                        .multilineTextAlignment(.leading)
                    Text(l.t("ads.sponsored") + " · " + banner.storeName)
                        .font(.inter(11, .semibold))
                        .foregroundStyle(.white.opacity(0.9))
                        .lineLimit(1)
                }
                .padding(12)
            }
        }
        .buttonStyle(.tap)
        .accessibilityElement(children: .combine)
        .accessibilityLabel(banner.headline + ", " + l.t("ads.sponsored") + ", " + banner.storeName)
        .accessibilityValue(banners.count > 1 ? l.t("ads.slideOf", ["index": "\(index + 1)", "total": "\(banners.count)"]) : "")
    }

    private func arrow(previous: Bool) -> some View {
        let disabled = previous ? shown == 0 : shown >= banners.count - 1
        return Button {
            withAnimation(still ? nil : .easeOut(duration: 0.25)) {
                shown = max(0, min(banners.count - 1, shown + (previous ? -1 : 1)))
            }
        } label: {
            Image(systemName: previous ? "chevron.backward" : "chevron.forward")
                .font(.system(size: 15, weight: .semibold))
                .foregroundStyle(Brand.navy)
                .frame(width: 36, height: 36)
                .liquidGlass(.frost, in: Circle(), lifted: true)
                .frame(width: 44, height: 44)
                .contentShape(Rectangle())
        }
        .buttonStyle(.tap).pressFeels(nil)
        .opacity(disabled ? 0 : 1)
        .disabled(disabled)
        .accessibilityLabel(l.t(previous ? "ads.previousBanner" : "ads.nextBanner"))
    }
}

// MARK: - Sponsored products

/// Paid placements, on a shelf of their own and labelled — never folded into
/// a sort. On the home page a rail under its own heading; at the top of a
/// department a strip above the grid, which stays in the shopper's order.
struct SponsoredShelf: View {
    /// `home` or `department`.
    let slot: String
    var departmentSlug: String?
    @State private var products: [Product] = []
    @State private var rowHeight = RowHeight()
    @Environment(AppModel.self) private var app
    @Environment(LanguageSettings.self) private var l

    var body: some View {
        VStack(alignment: .leading, spacing: 0) {
            if !products.isEmpty {
                if slot == "home" {
                    VStack(alignment: .leading, spacing: 12) {
                        VStack(alignment: .leading, spacing: 6) {
                            HStack(spacing: 10) {
                                Text(l.t("ads.homeTitle")).shelfTitle()
                                Text(l.t("ads.sponsored"))
                                    .font(.inter(11, .bold))
                                    .foregroundStyle(Brand.navy)
                                    .padding(.horizontal, 8)
                                    .padding(.vertical, 3)
                                    .background(Capsule().fill(Brand.navy.opacity(0.08)))
                            }
                            disclosure
                        }
                        .padding(.horizontal, 16)
                        // Every card the row's height, the row its tallest card's (`RowHeight`).
                        ScrollView(.horizontal, showsIndicators: false) {
                            LazyHStack(alignment: .top, spacing: 12) {
                                ForEach(products) { product in
                                    ProductCard(product: product, note: note(product)).frame(width: 164)
                                        .evenCell($rowHeight, row: products.map(\.id))
                                }
                            }
                            .padding(.horizontal, 16)
                        }
                        .evenRow($rowHeight, row: products.map(\.id))
                    }
                    .padding(.vertical, 24)
                } else {
                    VStack(alignment: .leading, spacing: 8) {
                        Text(l.t("ads.sponsored"))
                            .font(.inter(15, .heavy))
                            .foregroundStyle(Brand.navy)
                            .accessibilityAddTraits(.isHeader)
                        disclosure
                        ProductGrid(products: products, note: note)
                            .padding(.top, 4)
                    }
                    .padding(.bottom, 24)
                }
            }
        }
        .task(id: "\(slot)|\(departmentSlug ?? "")|\(l.current.rawValue)") {
            guard slot == "home" || departmentSlug != nil else {
                products = []
                return
            }
            products = (try? await app.services.api.call(API.sponsored, .init(slot: slot, departmentSlug: departmentSlug, locale: l.current.rawValue))) ?? []
        }
    }

    private var disclosure: some View {
        Text(l.t("ads.disclosure"))
            .font(.inter(12))
            .foregroundStyle(Brand.muted)
            .fixedSize(horizontal: false, vertical: true)
    }

    private func note(_ product: Product) -> String? {
        l.t("ads.sponsored") + (product.vendor.map { " · " + $0 } ?? "")
    }
}

// MARK: - Picked for you

/// What the shop recommends, and why (`recommendations.forMe`).
struct Recommendations: Decodable, Sendable {
    struct Item: Decodable, Sendable {
        struct Reason: Decodable, Sendable {
            let key: String
            var value: String? = nil
        }

        let product: Product
        let reasons: [Reason]
    }

    let items: [Item]
    /// Whether this is about the shopper at all; otherwise nothing is drawn.
    let personalised: Bool
    let terms: [String]
    let refinedByModel: Bool
}

/// "Picked for you", drawn only when it is personal — a rail with that title
/// over a list that is nobody's is a claim checked once and never trusted
/// again — with each card's reason and the terms it learnt from. `quiet`, on
/// the home page, draws nothing while it loads and nothing under a full row.
///
/// **It is asked again when the page appears, never while somebody is on it**,
/// on the owner's word ("make sure the products stay in their place when
/// adding them to the cart"). It was asked again whenever the bag's id or the
/// hearts changed, and a shopper's first add gives the bag its id: the rail
/// turned personal and appeared above the brands, the stores and New arrivals,
/// pushing the card just pressed down the screen — and the server leaves out
/// what is in the bag, so a product added from the rail itself vanished from
/// it. The bag and the hearts are read when it is asked, which is each time
/// the page comes back into view.
///
/// **It carries the phone's browsing history** (`RecentlyViewed`), on the
/// owner's word ("based on each customer's interests, browsing history, and
/// purchase behavior"): the products opened lately, sent as ids and never
/// stored — the weakest signal, and the one a guest who has saved nothing
/// still has. **And `deals` is the same rail over the deals alone** — "Deals
/// picked for you", the owner's second shelf — the server narrowing its
/// candidates to what is on offer, under its own title and note.
struct RecommendedRail: View {
    var quiet = false
    var deals = false
    @State private var answer: Recommendations?
    @Environment(AppModel.self) private var app
    @Environment(LanguageSettings.self) private var l

    var body: some View {
        VStack(alignment: .leading, spacing: 0) {
            if let answer, answer.personalised, !answer.items.isEmpty, !quiet || answer.items.count >= HomeShelf.floor {
                VStack(alignment: .leading, spacing: 12) {
                    HStack(alignment: .top, spacing: 10) {
                        VStack(alignment: .leading, spacing: 4) {
                            Text(l.t(deals ? "rail.personalDeals.title" : "taste.railPersonal")).shelfTitle()
                            Text(l.t(deals ? "rail.personalDeals.note" : "taste.railNotePersonal", ["terms": l.list(answer.terms.prefix(4).map { term in TasteWords.key(for: term, departments: ReferenceData.shared.departments, occasions: ReferenceData.shared.occasions).map { l.t($0) } ?? term })]))
                                .font(.inter(13))
                                .foregroundStyle(Brand.muted)
                                .fixedSize(horizontal: false, vertical: true)
                        }
                        .frame(maxWidth: .infinity, alignment: .leading)
                        if answer.refinedByModel {
                            // One line: the heading beside it wraps instead.
                            Label(l.t("taste.refined"), systemImage: "sparkles")
                                .font(.inter(11, .bold))
                                .lineLimit(1)
                                .fixedSize(horizontal: true, vertical: false)
                                .foregroundStyle(Brand.navy)
                                .padding(.horizontal, 8)
                                .padding(.vertical, 4)
                                .background(Capsule().fill(Brand.navy.opacity(0.08)))
                        }
                    }
                    // The heading keeps the page's room; the row runs to the screen's edges.
                    .padding(.horizontal, quiet ? 16 : 0)
                    // On the home page a row scrolled sideways, as every section
                    // there is; under Saved, where it is the page's one shelf, a grid.
                    if quiet {
                        ProductStrip(products: answer.items.map(\.product)) { product in
                            answer.items.first { $0.product.id == product.id }?.reasons.first.map(reason)
                        }
                    } else {
                        let items = Array(answer.items.prefix(4))
                        ProductGrid(products: items.map(\.product)) { product in
                            items.first { $0.product.id == product.id }?.reasons.first.map(reason)
                        }
                    }
                }
                .padding(.vertical, 24)
            }
        }
        .task(id: l.current) {
            guard app.features.isOn("recommendations") else {
                answer = nil
                return
            }
            answer = try? await app.services.api.call(API.forMe, .init(cartId: app.cart.cartId, limit: 8, locale: l.current.rawValue, viewed: app.viewed.ids, onOffer: deals ? true : nil))
        }
    }

    private func reason(_ reason: Recommendations.Item.Reason) -> String {
        guard reason.key != "taste.becausePrice" else { return l.t(reason.key) }
        let value = reason.value ?? ""
        let named = TasteWords.reasonKey(reason.key, value: value, departments: ReferenceData.shared.departments, occasions: ReferenceData.shared.occasions)
        return l.t(reason.key, ["value": named.map { l.t($0) } ?? value])
    }
}

// MARK: - Previously viewed

/// "Previously viewed": what this phone opened lately, newest first, so a
/// shopper comes back to something without searching for it again — on the
/// owner's word; the web's `RecentlyViewedRail`. The list is the phone's own
/// (`RecentlyViewed`) and the products are read back by id, so the cards
/// carry today's price and photo and one no longer on the shelf is not drawn.
/// Drawn from one, being this shopper's own history; its heading opens
/// Browsing history, where it is managed. Read as the page appears, so a product opened from the shelf
/// joins it on the next visit and not under the finger.
struct RecentlyViewedRail: View {
    @State private var products: [Product] = []
    @Environment(AppModel.self) private var app
    @Environment(LanguageSettings.self) private var l

    var body: some View {
        VStack(alignment: .leading, spacing: 0) {
            if !products.isEmpty {
                // Managing it is the account's, on the owner's word: one product
                // off, or all of them, under Browsing history.
                TabbedShelf(title: l.t("rail.viewed.title"), products: products, tabs: false, viewAllKey: "history.manage", viewAllChevron: true) {
                    app.open(.history)
                }
            }
        }
        .task(id: l.current) {
            let wanted = app.viewed.ids
            guard !wanted.isEmpty else {
                products = []
                return
            }
            let found = (try? await app.services.api.call(API.productsByIds, .init(ids: wanted, locale: l.current.rawValue))) ?? []
            let byId = Dictionary(found.map { ($0.id, $0) }, uniquingKeysWith: { first, _ in first })
            products = wanted.compactMap { byId[$0] }
        }
    }
}

// MARK: - Guides

/// The newest three shoppers' guides, once one is published and while the
/// `articles` switch is on.
struct GuideShelf: View {
    @State private var guides: [GuideCard] = []
    @Environment(AppModel.self) private var app
    @Environment(LanguageSettings.self) private var l

    var body: some View {
        VStack(alignment: .leading, spacing: 0) {
            if !guides.isEmpty {
                VStack(alignment: .leading, spacing: 12) {
                    ShelfHeading(title: l.t("guides.homeTitle"), viewAllKey: "guides.all") { app.push(.guides) }
                        .padding(.horizontal, 16)
                    // A row scrolled sideways, as every section of the home page is.
                    ScrollView(.horizontal, showsIndicators: false) {
                        HStack(alignment: .top, spacing: 12) {
                            ForEach(guides) { guide in GuideCardView(guide: guide).frame(width: 264) }
                        }
                        .padding(.horizontal, 16)
                        .scrollTargetLayout()
                    }
                    .scrollTargetBehavior(.viewAligned)
                }
                .padding(.vertical, 24)
            }
        }
        .task {
            guard app.features.isOn("articles") else {
                guides = []
                return
            }
            let all = (try? await app.services.api.call(API.guides)) ?? []
            guides = Array(all.filter { $0.audience == "shopper" }.prefix(3))
        }
    }
}
