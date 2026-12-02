import SwiftUI

/// The home page, the web's `Home` as a phone draws it: the front door, the
/// departments as a sideways row, the paid banners and placements, and then
/// the shelves in the order the owner asked for — Mega deals as a navy band
/// led by the deepest saving, the deals picked for the shopper, the deals for
/// everybody, Picked for you, Trending, Bestsellers ranked, what this phone
/// looked at before, the new arrivals as a grid and the newest guides. Every
/// shelf after the departments is drawn only when it has something true to
/// show (`shelvesFor`, in `HomeShelf`), and most carry a row of department
/// tabs (`TabbedShelf`); the seasons and occasions whose shopping is on today
/// — NetLet's own first, then the calendar's — sit after Picked for you
/// (`OccasionBand`).
struct HomeView: View {
    @Environment(AppModel.self) private var app
    @Environment(LanguageSettings.self) private var l

    var body: some View {
        let shelf = app.shelf
        let groceryShelf = app.groceries
        @Bindable var groceries = app.groceries
        // NetLet Groceries, while the grocery button has switched to it: the
        // header's field searches the groceries alone (`GroceriesHome`).
        let inGroceries = app.inGroceries
        let language = l.current
        ShopPage(
            root: true,
            refresh: {
                if inGroceries { await groceryShelf.load(language: language, force: true) } else { await shelf.load(language: language, force: true) }
            },
            pageSearch: inGroceries ? PageSearch(text: $groceries.term, placeholder: "ios.groceries.search") : nil,
            viewSource: "home",
            groceriesSwitch: true
        ) {
            if inGroceries {
                GroceriesHome()
                    .transition(.opacity)
            } else {
                // **One block, not a row per shelf**, and that is the home page's
                // scrolling, on the owner's word ("I can't scroll, it stops"). In
                // the frame's lazy stack every shelf was a row of its own, made as
                // it neared the screen and thrown away once it was well past — and
                // the paid banners, the sponsored shelf, "Picked for you" and the
                // guides each start empty and fill from their own read, so every
                // one came back at no height and grew again under the finger,
                // over and over, and a flick never reached the foot of the page
                // (`ScrollingUITests`). Held as one, they are made once while the
                // page is open; the page is a couple of dozen cards, so there is
                // nothing to save by making them late. The search row still pins.
                VStack(alignment: .leading, spacing: 0) { homeShelves(shelf) }
                    .transition(.opacity)
            }
        }
        // When the shelves arrived, for a UI test's scroll trace alone.
        .onChange(of: Self.stage(of: shelf.catalogue), initial: true) { _, stage in
            ScrollTrace.note("shelves \(stage)")
        }
    }

    /// The catalogue's state in a word, for the scroll trace.
    private static func stage<Value>(of state: LoadState<Value>) -> String {
        switch state {
        case .idle: return "idle"
        case .loading: return "loading"
        case .loaded: return "loaded"
        case .failed: return "failed"
        }
    }

    @ViewBuilder
    private func homeShelves(_ shelf: HomeShelf) -> some View {
        let shelves = shelf.shelves
        HomeHero()
        VStack(alignment: .leading, spacing: 16) {
            Text(l.t("home.shopByCategory")).shelfTitle()
                .padding(.horizontal, 16)
            DepartmentCardGrid(row: true)
        }
        .padding(.top, 8)
        switch shelf.catalogue {
        case .idle, .loading:
            VStack(alignment: .leading, spacing: 16) {
                Text(l.t("rail.deals.title")).shelfTitle().padding(.horizontal, 16)
                ShelfSkeleton()
            }
            .padding(.vertical, 24)
        case .failed:
            Text(l.t("home.catalogSlow"))
                .font(.inter(14, .bold))
                .foregroundStyle(Brand.navy)
                .multilineTextAlignment(.center)
                .frame(maxWidth: .infinity)
                .padding(.horizontal, 24)
                .padding(.vertical, 40)
                .background(RoundedRectangle(cornerRadius: 16, style: .continuous).fill(Brand.surface))
                .overlay(RoundedRectangle(cornerRadius: 16, style: .continuous).strokeBorder(Color(red: 242 / 255, green: 182 / 255, blue: 158 / 255), lineWidth: 1))
                .padding(16)
        case .loaded:
            if shelf.showingEarlier {
                EarlierShelfNote { await shelf.load(language: l.current, force: true) }
                    .padding(.horizontal, 16)
                    .padding(.top, 16)
            }
            // The products stores sponsored lead the shelves, as the website's
            // do — the place a store asks and pays for (`PortalSponsoredView`) —
            // then the paid banners; each labelled, and absent when none runs today.
            SponsoredShelf(slot: "home")
            HomeBanners()
            // The shelves, in the owner's order: each computed one leaves out
            // what a shelf above shows, and the two personal rails and
            // Previously viewed keep their own rule. The brands and the stores
            // are on Categories now, on the owner's word.
            if !shelves.mega.isEmpty {
                DealsBand(titleKey: "rail.mega.title", products: shelves.mega)
            }
            RecommendedRail(quiet: true, deals: true)
            if !shelves.deals.isEmpty {
                TabbedShelf(title: l.t("rail.deals.title"), products: shelves.deals) { app.select(.deals) }
            }
            RecommendedRail(quiet: true)
            // The seasons and the occasions whose shopping is on today.
            ForEach(shelves.occasions) { entry in
                OccasionBand(shelf: entry)
            }
            if !shelves.trending.isEmpty {
                TabbedShelf(title: l.t("rail.trending.title"), products: shelves.trending)
            }
            if !shelves.bestsellers.isEmpty {
                TabbedShelf(title: l.t("rail.bestsellers.title"), products: shelves.bestsellers, ranked: true)
            }
            // The refurbished section's own shelf, never mixed into the new
            // shop's, from the shelves' floor up — the web's `RefurbishedShelf`.
            if shelf.refurbished.count >= HomeShelf.floor {
                TabbedShelf(title: l.t("refurbished.title"), products: shelf.refurbished, note: l.t("refurbished.shelfNote")) {
                    app.push(.refurbished())
                }
            }
            RecentlyViewedRail()
            if !shelves.newest.isEmpty {
                TabbedShelf(title: l.t("rail.newest.title"), products: shelves.newest) { app.push(.newest) }
            }
            GuideShelf()
        }
    }
}

/// The front door: NetLet's pictures the width of the screen (`HomeHero`).
/// **No words and no buttons, on the owner's word**: "Kuwait's stores, one
/// cart." and the sentence under it went ("remove the … text with the text
/// below it"), as the buttons had, which offered again what the departments'
/// row directly under the band offers. The pictures are the page's heading to
/// VoiceOver, the shop's name.
///
/// The pictures are a slideshow, on the owner's word: each stays three
/// seconds, the next fades in over the last, which stays whole underneath so
/// the navy never shows through mid-change. Nobody who asked for less motion
/// sees it move. The band ends in a fade into the page rather than a line —
/// **a short one, at the picture's very foot, on the owner's word** ("bring
/// down the fade for the banner; let the banner be visible clearly without
/// this fade being on it a lot"): the last 36 points, where it was the web's
/// 96 over a band of 240, two fifths of the picture washed toward the page.
struct HomeHero: View {
    @State private var current = 0
    @State private var previous: Int?
    @Environment(LanguageSettings.self) private var l
    @Environment(\.accessibilityReduceMotion) private var still

    /// How long each picture stays before the next fades in (`SLIDE_MS`).
    static let slideSeconds = 3.0
    /// How much of the picture's foot melts into the page: enough to end
    /// without a line, little enough that the picture is seen whole.
    static let footHeight: CGFloat = 36
    private let slides = WebAssets.manifest.heroSlides

    var body: some View {
        if !slides.isEmpty {
            pictures
                .overlay(alignment: .bottom) {
                    Self.foot.frame(height: Self.footHeight).allowsHitTesting(false)
                }
                .background(Brand.navyFill)
                .task(id: still) { await run() }
        }
    }

    private var pictures: some View {
        ZStack {
            if let previous { slide(previous).zIndex(1) }
            slide(current)
                .id(current)
                .transition(.opacity)
                .zIndex(2)
        }
        .frame(height: 240)
        .frame(maxWidth: .infinity)
        .clipped()
        // The page's heading: the shop's name, for VoiceOver alone.
        .accessibilityElement(children: .ignore)
        .accessibilityLabel(l.t("home.heading"))
        .accessibilityAddTraits(.isHeader)
    }

    private func slide(_ index: Int) -> some View {
        Color.clear
            .overlay {
                BundledImage(image: WebAssets.image(slides[index % slides.count]), contentMode: .fill)
            }
            .clipped()
    }

    /// Changes the picture every three seconds while the band is on screen.
    private func run() async {
        guard slides.count > 1, !still else { return }
        while !Task.isCancelled {
            try? await Task.sleep(for: .seconds(Self.slideSeconds))
            guard !Task.isCancelled else { return }
            let next = (current + 1) % slides.count
            // Decoded before it is shown, and off the main thread: its fade
            // has a picture to fade, and nothing on the page waits for it.
            await WebAssets.prepare(slides[next])
            guard !Task.isCancelled else { return }
            previous = current
            ScrollTrace.note("slide \(next)")
            withAnimation(.easeInOut(duration: 1)) { current = next }
        }
    }

    /// `.hero-foot`: the pictures into the page's own ground, eased.
    static let foot = LinearGradient(
        stops: easedStops(color: Brand.ground, reach: 1, fromBottom: true),
        startPoint: .bottom,
        endPoint: .top
    )

    /// A smoothstep fade as a stop every tenth: a straight gradient starts at
    /// a visible line and spends its middle in one flat grey.
    nonisolated static func easedStops(color: Color, reach: Double, fromBottom: Bool) -> [Gradient.Stop] {
        (0...10).map { step in
            let t = Double(step) / 10
            let eased = 1 - (t * t * (3 - 2 * t))
            return Gradient.Stop(color: color.opacity(eased), location: t * reach)
        }
    }
}

/// A season's or an occasion's shelf — Back to school, Ramadan, the New Year
/// — on the owner's word; the web's `OccasionBand`, on a panel of the brand's
/// pale orange. The calendar's is the products the stores tagged for it
/// (`Occasion.matches`), under the dictionary's name. One NetLet curated
/// (`CuratedOccasion`) is under its own name, with its banner across the top
/// when it has one and the products NetLet chose leading. "View all" is the
/// occasion's page.
struct OccasionBand: View {
    let shelf: HomeShelf.OccasionShelf
    @Environment(AppModel.self) private var app
    @Environment(LanguageSettings.self) private var l

    var body: some View {
        let name = shelf.curated?.name(l.current) ?? shelf.occasion.map { l.t($0.label) } ?? ""
        TabbedShelf(
            title: name,
            products: shelf.products,
            tabs: false,
            note: l.t(shelf.curated == nil ? "rail.occasion.note" : "rail.occasion.noteNetLet"),
            tinted: true,
            banner: shelf.curated?.imageUrl
        ) {
            app.push(.occasion(slug: shelf.slug))
        }
    }
}

/// The deepest savings, as a navy band across the page — Mega deals, on the
/// owner's word: the deepest saving leads a row scrolled sideways, as every
/// section of the home page is now. It was the lead card the whole row wide
/// with two more under it.
struct DealsBand: View {
    var titleKey = "rail.deals.title"
    let products: [Product]
    @Environment(AppModel.self) private var app
    @Environment(LanguageSettings.self) private var l

    var body: some View {
        VStack(alignment: .leading, spacing: 16) {
            // View all is the Deals tab, as the web's link lights it.
            ShelfHeading(title: l.t(titleKey), onDark: true) { app.select(.deals) }
                .padding(.horizontal, 16)
            ProductStrip(products: products)
        }
        .padding(.vertical, 32)
        .frame(maxWidth: .infinity, alignment: .leading)
        .background(Brand.navyFill)
        .padding(.top, 24)
    }
}

/// This morning's shelves are on screen and the server could not be asked
/// again: said in a line, with a way to try again.
private struct EarlierShelfNote: View {
    let retry: () async -> Void
    @Environment(LanguageSettings.self) private var l
    @State private var retrying = false

    var body: some View {
        HStack(alignment: .center, spacing: 10) {
            Image(systemName: "wifi.exclamationmark")
                .font(.system(size: 15, weight: .semibold))
                .foregroundStyle(Brand.navy)
                .accessibilityHidden(true)
            Text(l.t("ios.home.earlierShelf"))
                .font(.inter(13))
                .foregroundStyle(Brand.ink)
                .fixedSize(horizontal: false, vertical: true)
                .frame(maxWidth: .infinity, alignment: .leading)
            Button {
                Task {
                    retrying = true
                    await retry()
                    retrying = false
                }
            } label: {
                if retrying { ProgressView().tint(Brand.navy) } else { Text(l.t("home.refreshCatalog")).font(.inter(13, .semibold)) }
            }
            .buttonStyle(.tap)
            .foregroundStyle(Brand.navy)
            .disabled(retrying)
        }
        .padding(12)
        .background(RoundedRectangle(cornerRadius: 12, style: .continuous).fill(Brand.surface))
        .overlay(RoundedRectangle(cornerRadius: 12, style: .continuous).strokeBorder(Brand.cardLine, lineWidth: 1))
    }
}
