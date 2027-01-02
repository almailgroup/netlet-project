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
    /// The shelves fade in as they arrive after their outline (`Arrival`);
    /// remembered shelves, there from the first frame, hold still.
    @State private var arrival = Arrival()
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
                    .notesArrival(waiting: shelf.catalogue.isWaiting, into: $arrival)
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
            loadedShelves(shelf, shelves: shelves)
        }
    }

    /// Everything under the departments once the catalogue is in — one block,
    /// so it fades in together as it arrives after the outline.
    private func loadedShelves(_ shelf: HomeShelf, shelves: HomeShelf.Shelves) -> some View {
        VStack(alignment: .leading, spacing: 0) {
            if shelf.showingEarlier {
                EarlierShelfNote { await shelf.load(language: l.current, force: true) }
                    .padding(.horizontal, 16)
                    .padding(.top, 16)
            }
            // Nothing on sale anywhere yet: said, with a way on, where the page
            // used to end in a blank under the departments.
            if shelf.shopEmpty {
                ShopOpening(onHome: true)
                    .padding(.horizontal, 16)
                    .padding(.vertical, 20)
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
        .arrives(arrival.fades())
    }
}

/// The front door, the website's `HomeHero`, on the owner's word ("I want the
/// banner in the homepage to be the same as the website for iOS and
/// Android"): a grid of three tiles, each a way into the shop.
///
/// **The large tile is NetLet's banner, with no words on it, on the owner's
/// word** ("remove the All departments text from the banner … instead let the
/// admin upload images or an image, customized banner"): the pictures NetLet's
/// administrator uploads on the portal's Home banner page (`homeBanner.list`,
/// read with the shelves and kept for the day), one staying still and several
/// changing every three seconds, each opening the page it was given — the
/// Categories page with none. Until something is uploaded it is the shop's
/// story — the street, the van on the road, a parcel at the door — opening
/// the Categories page. VoiceOver hears each picture's own name, else where it
/// opens. The small tiles are New arrivals and Deals, each named by a white
/// pill at its foot (`HeroTileName`). Which of NetLet's own pictures is which
/// tile is its file's name (`HeroLayout`, the web's `heroLayout`), and the
/// grid's geometry is the web's at the width it is given (`HeroGrid`): on a
/// phone the large tile is the column's width at 16:10 with the small ones a
/// row of two under it, from 640 points 2:1, and from 1024 the small ones
/// stand beside it at the page's end side.
///
/// The next picture fades in over the last, which stays whole underneath, and
/// is decoded before it is shown. Nobody who asked for less motion sees it move.
struct HomeHero: View {
    @Environment(AppModel.self) private var app
    @Environment(LanguageSettings.self) private var l
    @Environment(\.accessibilityReduceMotion) private var still
    @Environment(\.horizontalSizeClass) private var sizeClass
    @Environment(\.displayScale) private var scale
    @State private var current = 0
    @State private var previous: Int?
    /// The large tile's size, so an uploaded picture is fetched at the size it is drawn.
    @State private var tileSize = CGSize.zero

    /// How long each picture stays before the next fades in (`SLIDE_MS`).
    static let slideSeconds = 3.0
    private let layout = HeroLayout(slides: WebAssets.manifest.heroSlides)

    var body: some View {
        if !layout.story.isEmpty {
            HeroGrid {
                largeTile
                ForEach(layout.tiles, id: \.kind) { tile in
                    smallTile(tile)
                }
            }
            // The page's heading, for VoiceOver alone: the tiles show
            // pictures and their names.
            .overlay(alignment: .topLeading) {
                Text(l.t("home.heading"))
                    .font(.system(size: 1))
                    .foregroundStyle(.clear)
                    .frame(width: 1, height: 1)
                    .allowsHitTesting(false)
                    .accessibilityAddTraits(.isHeader)
            }
            .accessibilityElement(children: .contain)
            .task(id: Playing(still: still, banners: uploaded)) { await run() }
        }
    }

    /// What the slideshow runs for: started afresh when either changes.
    private struct Playing: Equatable {
        let still: Bool
        let banners: [FrontBanner]
    }

    /// NetLet's administrator's pictures, else none and the shop's story plays.
    private var uploaded: [FrontBanner] { app.shelf.frontBanners }
    private var slideCount: Int { uploaded.isEmpty ? layout.story.count : uploaded.count }

    private var wide: Bool { sizeClass == .regular }

    /// The large tile: NetLet's banner, or the shop's story, changing by itself.
    private var largeTile: some View {
        let corner: CGFloat = wide ? 28 : 18
        let banner = uploaded.isEmpty ? nil : uploaded[current % uploaded.count]
        return Button {
            if let banner, let link = banner.link, let route = Route.from(link: link) {
                app.open(route)
            } else {
                app.openCategories(nil)
            }
        } label: {
            ZStack {
                Brand.deepNavy
                if let previous { slide(previous).zIndex(1) }
                slide(current)
                    .id(current)
                    .transition(.opacity)
                    .zIndex(2)
            }
            .onGeometryChange(for: CGSize.self) { $0.size } action: { tileSize = $0 }
            .clipShape(RoundedRectangle(cornerRadius: corner, style: .continuous))
            .contentShape(RoundedRectangle(cornerRadius: corner, style: .continuous))
        }
        .buttonStyle(SpringPressStyle(cornerRadius: corner))
        // No words on the tile: its name is for VoiceOver — the picture's own,
        // else where it opens (`bannerName`, the web's tile).
        .accessibilityLabel(banner.map(bannerLabel) ?? l.t(HeroLayout.Kind.departments.label))
        .accessibilityIdentifier("hero-tile-departments")
    }

    private func bannerLabel(_ banner: FrontBanner) -> String {
        banner.name(l.current) ?? l.t(banner.link == nil ? "category.all" : "home.bannerFallback")
    }

    private func smallTile(_ tile: HeroLayout.Tile) -> some View {
        let corner: CGFloat = wide ? 22 : 14
        return Button {
            switch tile.kind {
            case .newArrivals: app.push(.newest)
            case .deals: app.select(.deals)
            case .departments: app.openCategories(nil)
            }
        } label: {
            ZStack {
                Brand.deepNavy
                HeroPicture(image: WebAssets.image(tile.slide), focus: HeroLayout.focus(of: tile.slide))
            }
            .overlay(alignment: .bottomLeading) {
                HeroTileName(label: l.t(tile.kind.label), large: false, wide: wide)
            }
            .clipShape(RoundedRectangle(cornerRadius: corner, style: .continuous))
            .contentShape(RoundedRectangle(cornerRadius: corner, style: .continuous))
        }
        .buttonStyle(SpringPressStyle(cornerRadius: corner))
        .accessibilityIdentifier("hero-tile-\(tile.kind.rawValue)")
    }

    @ViewBuilder
    private func slide(_ index: Int) -> some View {
        if uploaded.isEmpty {
            let name = layout.story[index % layout.story.count]
            HeroPicture(image: WebAssets.image(name), focus: HeroLayout.focus(of: name))
        } else {
            RemoteImage(reference: uploaded[index % uploaded.count].picture)
        }
    }

    /// Changes the large tile's picture every three seconds while it is on screen.
    private func run() async {
        // A new list starts from its first picture.
        current = 0
        previous = nil
        guard slideCount > 1, !still else { return }
        while !Task.isCancelled {
            try? await Task.sleep(for: .seconds(Self.slideSeconds))
            guard !Task.isCancelled else { return }
            let next = (current + 1) % slideCount
            // Decoded before it is shown, and off the main thread: its fade
            // has a picture to fade, and nothing on the page waits for it.
            await prepare(next)
            guard !Task.isCancelled else { return }
            previous = current
            ScrollTrace.note("slide \(next)")
            withAnimation(.easeInOut(duration: 1)) { current = next }
        }
    }

    /// The picture at `index` ready to draw: NetLet's own decoded, or an
    /// uploaded one fetched at the tile's size, which `RemoteImage` then
    /// draws on its first frame.
    private func prepare(_ index: Int) async {
        if uploaded.isEmpty {
            await WebAssets.prepare(layout.story[index % layout.story.count])
        } else if let url = app.services.configuration.resolve(uploaded[index % uploaded.count].picture),
                  tileSize.width >= 1, tileSize.height >= 1 {
            _ = await ImagePipeline.shared.image(url, pixels: ImagePipeline.pixels(for: tileSize, scale: scale))
        }
    }
}

/// Which picture is which tile — the web's `heroLayout`, by the file's name:
/// the small tiles take the pictures named for them (`TILE_FILES`), or the
/// last one not yet used, never the street; the story keeps the rest in the
/// slideshow's order. With fewer than three pictures there are no small tiles.
struct HeroLayout: Equatable {
    enum Kind: String, Equatable {
        case departments, newArrivals, deals

        /// What the tile is called, the web's `TILE_LINKS`.
        var label: String {
            switch self {
            case .departments: return "category.all"
            case .newArrivals: return "footer.newArrivals"
            case .deals: return "nav.deals"
            }
        }
    }

    struct Tile: Equatable {
        let kind: Kind
        let slide: String
    }

    /// The pictures that stand in the small tiles, by the web's file name.
    static let tileFiles: [(Kind, String)] = [(.newArrivals, "03-one-cart"), (.deals, "04-unboxing")]

    let story: [String]
    let tiles: [Tile]

    init(slides: [String]) {
        guard slides.count >= 3 else {
            story = slides
            tiles = []
            return
        }
        var used = Set<String>()
        var tiles: [Tile] = []
        for (kind, file) in Self.tileFiles {
            let named = slides.first { Self.stem($0) == file && !used.contains($0) }
            let fallback = slides.reversed().first { !used.contains($0) && $0 != slides[0] }
            if let chosen = named ?? fallback {
                used.insert(chosen)
                tiles.append(Tile(kind: kind, slide: chosen))
            }
        }
        self.tiles = tiles
        story = slides.filter { !used.contains($0) }
    }

    /// A bundled picture's web name: `hero-03-one-cart.webp` is `03-one-cart`.
    static func stem(_ file: String) -> String {
        var name = file
        if let dot = name.lastIndex(of: ".") { name = String(name[..<dot]) }
        if name.hasPrefix("hero-") { name = String(name.dropFirst(5)) }
        return name
    }

    /// Where a picture's subject sits (`Slide.focus`): the street's towers to
    /// the road under the van, `50% 34%`; the rest from their middle.
    static func focus(of file: String) -> UnitPoint {
        stem(file) == "street" ? UnitPoint(x: 0.5, y: 0.34) : .center
    }
}

/// The grid's geometry, the web's `.hero-grid` at the width it is given: the
/// container's gutter (16, 24 from 640, 32 from 1024 under a 1440 page), the
/// room above and below, the gap between tiles and each tile's shape. Its
/// first subview is the large tile, the rest the small ones. Placed from the
/// start side, so the Arabic page mirrors it, as the web's grid does.
struct HeroGrid: Layout {
    /// The tiles' frames at this width, and the grid's height with its room.
    nonisolated static func frames(width: CGFloat, count: Int) -> (frames: [CGRect], height: CGFloat) {
        guard count > 0, width.isFinite, width > 0 else { return ([], 0) }
        let small = count > 1
        if width >= 1024 {
            let gutter: CGFloat = 32, top: CGFloat = 24, bottom: CGFloat = 20, gap: CGFloat = 16
            let inner = min(width - gutter * 2, 1440 - gutter * 2)
            let start = (width - inner) / 2
            guard small else {
                let height = inner / 1.9
                return ([CGRect(x: start, y: top, width: inner, height: height)], top + height + bottom)
            }
            let column = (inner - gap * 2) / 3
            let largeWidth = column * 2 + gap
            let largeHeight = largeWidth / 1.9
            let smallHeight = (largeHeight - gap) / 2
            var frames = [CGRect(x: start, y: top, width: largeWidth, height: largeHeight)]
            for row in 0..<(count - 1) {
                frames.append(CGRect(x: start + largeWidth + gap, y: top + CGFloat(row) * (smallHeight + gap), width: column, height: smallHeight))
            }
            return (frames, top + largeHeight + bottom)
        }
        let roomy = width >= 640
        let gutter: CGFloat = roomy ? 24 : 16
        let top: CGFloat = roomy ? 20 : 12
        let bottom: CGFloat = roomy ? 16 : 12
        let gap: CGFloat = roomy ? 12 : 10
        let inner = width - gutter * 2
        let largeHeight = inner / (roomy ? 2 : 1.6)
        var frames = [CGRect(x: gutter, y: top, width: inner, height: largeHeight)]
        guard small else { return (frames, top + largeHeight + bottom) }
        let across = CGFloat(count - 1)
        let smallWidth = (inner - gap * (across - 1)) / across
        let smallHeight = smallWidth / 1.6
        for index in 0..<(count - 1) {
            frames.append(CGRect(x: gutter + CGFloat(index) * (smallWidth + gap), y: top + largeHeight + gap, width: smallWidth, height: smallHeight))
        }
        return (frames, top + largeHeight + gap + smallHeight + bottom)
    }

    func sizeThatFits(proposal: ProposedViewSize, subviews: Subviews, cache: inout ()) -> CGSize {
        let width = proposal.width ?? 390
        return CGSize(width: width, height: Self.frames(width: width, count: subviews.count).height)
    }

    func placeSubviews(in bounds: CGRect, proposal: ProposedViewSize, subviews: Subviews, cache: inout ()) {
        let frames = Self.frames(width: bounds.width, count: subviews.count).frames
        for (subview, frame) in zip(subviews, frames) {
            subview.place(at: CGPoint(x: bounds.minX + frame.minX, y: bounds.minY + frame.minY), proposal: ProposedViewSize(frame.size))
        }
    }
}

/// A tile's picture, filling it the way the web's `object-cover` does, with
/// its subject at `focus` (`object-position`). Drawn left to right whatever
/// the page's direction: a picture has none.
private struct HeroPicture: View {
    let image: UIImage?
    var focus: UnitPoint = .center

    var body: some View {
        GeometryReader { proxy in
            if let image, image.size.width > 0, image.size.height > 0 {
                let scale = max(proxy.size.width / image.size.width, proxy.size.height / image.size.height)
                let drawn = CGSize(width: image.size.width * scale, height: image.size.height * scale)
                Image(uiImage: image)
                    .resizable()
                    .frame(width: drawn.width, height: drawn.height)
                    .offset(x: (proxy.size.width - drawn.width) * focus.x, y: (proxy.size.height - drawn.height) * focus.y)
            }
        }
        .environment(\.layoutDirection, .leftToRight)
        .clipped()
        // A picture is wider than its tile, and the part a clip hides is still
        // pressable: without its own shape a tile took presses meant for the
        // one beside it.
        .contentShape(Rectangle())
        .accessibilityHidden(true)
    }
}

/// A tile's name, a white pill at its foot on the page's start side with the
/// chevron after it saying it opens — the web's `TileName`. Navy on white, so
/// it reads over any picture, the dark street and the bright room alike.
private struct HeroTileName: View {
    let label: String
    let large: Bool
    let wide: Bool

    var body: some View {
        let size: CGFloat = large ? (wide ? 16 : 14) : (wide ? 15 : 12)
        HStack(spacing: 4) {
            Text(label)
                .font(.inter(size, .semibold))
                .lineLimit(1)
            Image(systemName: "chevron.forward")
                .font(.system(size: large ? 13 : 11, weight: .bold))
                .accessibilityHidden(true)
        }
        .foregroundStyle(Brand.deepNavy)
        .padding(.horizontal, large ? (wide ? 16 : 14) : (wide ? 12 : 10))
        .padding(.vertical, large ? (wide ? 10 : 8) : (wide ? 8 : 6))
        .background(
            Capsule()
                .fill(Color.white.opacity(0.95))
                .shadow(color: Brand.deepNavy.opacity(0.3), radius: 6, y: 4)
        )
        .padding(large ? (wide ? 20 : 8) : (wide ? 16 : 8))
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
