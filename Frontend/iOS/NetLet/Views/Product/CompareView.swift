import SwiftUI

/// "Compare with similar products" under a product's buy buttons — the web's
/// `CompareButton`: the product joins this phone's comparison and the page
/// opens, where products like it are one press away. One already in it opens
/// the page as it stands and says how many are there. On the product page
/// alone, never on a card.
struct CompareButton: View {
    let product: Product
    @Environment(AppModel.self) private var app
    @Environment(LanguageSettings.self) private var l

    var body: some View {
        let list = app.comparison.entries
        let seeing = app.comparison.holds(product.id) && list.count > 1
        Button {
            if !app.comparison.add(product) { app.toast(l.t("compare.full", ["max": "\(CompareRules.most)"])) }
            app.push(.compare(ids: app.comparison.ids))
        } label: {
            Label(seeing ? l.t("compare.openCount", ["count": "\(list.count)"]) : l.t("compare.open"), systemImage: "rectangle.split.2x1")
                .font(.inter(14, .bold))
                .foregroundStyle(Brand.navy)
                .frame(maxWidth: .infinity, minHeight: 44)
                .background(RoundedRectangle(cornerRadius: 12, style: .continuous).fill(Brand.surface))
                .overlay(RoundedRectangle(cornerRadius: 12, style: .continuous).strokeBorder(Brand.line, lineWidth: 1))
        }
        .buttonStyle(.action)
        .pressFeels(.lift)
        .accessibilityIdentifier("compare-open")
    }
}

/// Up to four products of one kind, side by side — the web's `/compare`.
///
/// Opened with ids it shows those, as from somebody's link, and this phone's
/// own list is left alone until something here is changed; opened bare it is
/// this phone's. What is drawn is what the sellers recorded
/// (`CompareRules.rows`), a dash where one said nothing, and "Only show what
/// differs" leaves the rows worth reading. Each row's name stands over it, so
/// the products share the whole width: three fit a phone, and a fourth
/// scrolls in sideways inside the table.
struct CompareView: View {
    let asked: [String]
    @State private var ids: [String]
    @State private var products: LoadState<[Product]> = .idle
    @State private var related: [Product] = []
    @State private var viewed: [Product] = []
    @State private var onlyDiffers = false
    @Environment(AppModel.self) private var app
    @Environment(LanguageSettings.self) private var l

    init(asked: [String]) {
        self.asked = asked
        _ids = State(initialValue: asked)
    }

    /// The products in the order they were asked for, whatever the server's.
    private var shown: [Product] {
        let byId = Dictionary((products.value ?? []).map { ($0.id, $0) }, uniquingKeysWith: { first, _ in first })
        return ids.compactMap { byId[$0] }
    }

    var body: some View {
        let shown = self.shown
        ShopPage(refresh: { await load() }, viewSource: "browse") {
            VStack(alignment: .leading, spacing: 0) {
                Text(l.t("compare.title")).pageTitle()
                Text(l.t("compare.note", ["max": "\(CompareRules.most)"]))
                    .font(.inter(15))
                    .foregroundStyle(Brand.body)
                    .fixedSize(horizontal: false, vertical: true)
                    .padding(.top, 6)
                if !shown.isEmpty { tools(shown).padding(.top, 14) }
                content(shown).padding(.top, 16)
                CompareSuggestions(compared: shown, candidates: related + viewed, add: add)
                    .padding(.top, 28)
            }
            .padding(.horizontal, 16)
            .padding(.top, 24)
            .padding(.bottom, 48)
        }
        .task(id: l.current) { await load() }
    }

    private func tools(_ shown: [Product]) -> some View {
        FlowLayout(spacing: 8) {
            if shown.count > 1 {
                ShareLink(item: app.services.configuration.url(path: CompareRules.path(shown.map(\.id)))) {
                    pill(l.t("compare.share"), symbol: "square.and.arrow.up")
                }
                .buttonStyle(PressFillStyle(cornerRadius: 20))
            }
            Button {
                write([])
            } label: {
                pill(l.t("browse.clearAll"), symbol: "xmark")
            }
            .buttonStyle(PressFillStyle(cornerRadius: 20))
            .accessibilityIdentifier("compare-clear")
        }
    }

    private func pill(_ title: String, symbol: String) -> some View {
        Label(title, systemImage: symbol)
            .font(.inter(14, .semibold))
            .foregroundStyle(Brand.navy)
            .padding(.horizontal, 16)
            .frame(minHeight: 44)
            .liquidGlass(.clear)
    }

    @ViewBuilder
    private func content(_ shown: [Product]) -> some View {
        let gone = products.value == nil ? 0 : ids.count - shown.count
        VStack(alignment: .leading, spacing: 12) {
            if gone > 0 {
                Text(l.t("compare.gone", ["count": "\(gone)"])).font(.inter(14)).foregroundStyle(Brand.muted)
            }
            if shown.count > 1 {
                CompareTable(products: shown, onlyDiffers: $onlyDiffers, remove: remove)
            } else if let only = shown.first {
                CompareOne(product: only) { remove(only) }
            } else if products.isWaiting, !ids.isEmpty {
                RoundedRectangle(cornerRadius: 16, style: .continuous).fill(Brand.well).frame(height: 360).accessibilityHidden(true)
            } else if products.error != nil {
                EmptyStateView(systemImage: "rectangle.split.2x1", title: l.t("compare.loadFailed"), note: l.t("common.loadFailedNote"), actionTitle: l.t("home.refreshCatalog")) {
                    Task { await load() }
                }
                .card(padding: 0)
            } else {
                EmptyStateView(systemImage: "rectangle.split.2x1", title: l.t("compare.emptyTitle"), note: l.t("compare.emptyNote"), actionTitle: l.t("compare.browse")) {
                    app.open(.tab(.categories))
                }
                .card(padding: 0)
            }
        }
    }

    // MARK: What is compared

    /// What is compared is this page, and from now on this phone's own list.
    private func write(_ list: [CompareRules.Entry]) {
        ids = list.map(\.id)
        app.comparison.keep(list)
    }

    private func add(_ product: Product) {
        let first = shown.first?.id
        let next = CompareRules.with(shown.map(CompareRules.entry), CompareRules.entry(product))
        guard !next.full else { return }
        if !(products.value ?? []).contains(where: { $0.id == product.id }) {
            products = .loaded((products.value ?? []) + [product])
        }
        write(next.list)
        announce(l.t("compare.added", ["name": product.title]))
        if first != ids.first { Task { await loadRelated() } }
    }

    private func remove(_ product: Product) {
        let first = shown.first?.id
        write(shown.filter { $0.id != product.id }.map(CompareRules.entry))
        announce(l.t("compare.removed", ["name": product.title]))
        if first != ids.first { Task { await loadRelated() } }
    }

    // MARK: Reading

    private func load() async {
        if ids.isEmpty, asked.isEmpty { ids = app.comparison.ids }
        let locale = l.current.rawValue
        if ids.isEmpty {
            products = .loaded([])
        } else {
            if products.value == nil { products = .loading }
            do {
                products = .loaded(try await app.services.api.call(API.productsByIds, .init(ids: ids, locale: locale)))
            } catch {
                let failure = APIError.from(error)
                guard failure != .cancelled else { return }
                if products.value == nil { products = .failed(failure) }
            }
        }
        await loadRelated()
        let lately = app.viewed.ids
        guard !lately.isEmpty, let found = try? await app.services.api.call(API.productsByIds, .init(ids: lately, locale: locale)) else { return }
        let byId = Dictionary(found.map { ($0.id, $0) }, uniquingKeysWith: { first, _ in first })
        viewed = lately.compactMap { byId[$0] }
    }

    /// Products like the first: an offer, so a read that fails draws nothing.
    private func loadRelated() async {
        guard let first = shown.first else {
            related = []
            return
        }
        if let found = try? await app.services.catalog.related(id: first.id, language: l.current) { related = found }
    }
}

/// One product chosen so far: what it is, and that one more makes it a comparison.
private struct CompareOne: View {
    let product: Product
    let remove: () -> Void
    @Environment(AppModel.self) private var app
    @Environment(LanguageSettings.self) private var l

    var body: some View {
        HStack(alignment: .top, spacing: 12) {
            Color.clear
                .frame(width: 84, height: 84)
                .overlay { RemoteImage(reference: product.images.first?.url, label: product.title) }
                .background(Brand.photo)
                .clipShape(RoundedRectangle(cornerRadius: 12, style: .continuous))
                .accessibilityHidden(true)
            VStack(alignment: .leading, spacing: 4) {
                Button {
                    app.push(.product(handle: product.handle))
                } label: {
                    Text(product.title)
                        .font(.inter(15, .bold))
                        .foregroundStyle(Brand.navy)
                        .multilineTextAlignment(.leading)
                        .lineLimit(2)
                }
                .buttonStyle(.tap)
                Text(l.price(product.priceRange.min)).font(.inter(15, .heavy)).foregroundStyle(Brand.navy)
                Text(l.t("compare.oneMore"))
                    .font(.inter(14))
                    .foregroundStyle(Brand.body)
                    .fixedSize(horizontal: false, vertical: true)
            }
            .frame(maxWidth: .infinity, alignment: .leading)
            CompareRemove(title: product.title, remove: remove)
        }
        .card(padding: 12)
    }
}

/// The cross that takes a product out. Nothing is lost by it, so it asks nothing.
private struct CompareRemove: View {
    let title: String
    let remove: () -> Void
    @Environment(LanguageSettings.self) private var l

    var body: some View {
        Button(action: remove) {
            Image(systemName: "xmark")
                .font(.system(size: 11, weight: .bold))
                .foregroundStyle(Brand.navy)
                .frame(width: 28, height: 28)
                .background(Circle().fill(Brand.surface).shadow(color: Brand.shadow.opacity(0.18), radius: 2, y: 1))
                .frame(width: 44, height: 44)
                .contentShape(Rectangle())
        }
        .buttonStyle(.tap)
        .accessibilityLabel(Text(verbatim: l.t("compare.remove", ["name": title])))
    }
}

/// The table itself: a column a product, a row a fact, its name over it.
private struct CompareTable: View {
    let products: [Product]
    @Binding var onlyDiffers: Bool
    let remove: (Product) -> Void
    @Environment(LanguageSettings.self) private var l

    /// Narrower than this a price and its button no longer fit, so a fourth column scrolls.
    private static let narrowest: CGFloat = 116

    private enum Cell {
        case said(String?)
        case stars(Product.Rating?)
        case stock(Product)
    }

    private struct Row: Identifiable {
        let id: String
        let label: String
        let cells: [Cell]
        let differs: Bool
    }

    var body: some View {
        let specs = CompareRules.rows(products, l.current)
        let rows = facts + specs.map { row in
            Row(id: row.key, label: row.label, cells: row.values.map { Cell.said($0) }, differs: row.differs)
        }
        let drawn = onlyDiffers ? rows.filter(\.differs) : rows
        VStack(alignment: .leading, spacing: 12) {
            if rows.contains(where: { !$0.differs }) {
                Toggle(isOn: $onlyDiffers) {
                    Text(l.t("compare.onlyDiffers")).font(.inter(14, .semibold)).foregroundStyle(Brand.navy)
                }
                .frame(minHeight: 44)
                .accessibilityIdentifier("compare-only-differs")
            }
            ScrollView(.horizontal, showsIndicators: false) {
                VStack(alignment: .leading, spacing: 0) {
                    strip { index in
                        CompareHead(product: products[index], lowest: cheapest.contains(index)) { remove(products[index]) }
                    }
                    ForEach(drawn) { row in
                        Text(row.label)
                            .font(.inter(12, .semibold))
                            .foregroundStyle(Brand.muted)
                            .padding(.horizontal, 10)
                            .padding(.vertical, 7)
                            .containerRelativeFrame(.horizontal, alignment: .leading) { width, _ in
                                column(width) * CGFloat(products.count)
                            }
                            .background(Brand.well)
                            .accessibilityHidden(true)
                        strip { index in cell(row, index) }
                    }
                }
            }
            .background(RoundedRectangle(cornerRadius: 16, style: .continuous).fill(Brand.surface))
            .clipShape(RoundedRectangle(cornerRadius: 16, style: .continuous))
            .contentShape(RoundedRectangle(cornerRadius: 16, style: .continuous))
            .overlay(RoundedRectangle(cornerRadius: 16, style: .continuous).strokeBorder(Brand.cardLine, lineWidth: 1))
            .accessibilityElement(children: .contain)
            .accessibilityIdentifier("compare-table")
            if onlyDiffers, drawn.isEmpty {
                Text(l.t("compare.allSame")).font(.inter(14)).foregroundStyle(Brand.body)
            }
            if specs.isEmpty {
                Text(l.t("compare.noDetails")).font(.inter(14)).foregroundStyle(Brand.muted)
            }
        }
    }

    private func column(_ width: CGFloat) -> CGFloat {
        max(Self.narrowest, width / CGFloat(max(products.count, 1)))
    }

    private var cheapest: [Int] { CompareRules.cheapest(products) }

    /// One line of columns, each an even share of the table's width, all as tall as the tallest.
    private func strip<Content: View>(@ViewBuilder _ content: @escaping (Int) -> Content) -> some View {
        HStack(alignment: .top, spacing: 0) {
            ForEach(Array(products.indices), id: \.self) { index in
                content(index)
                    .padding(10)
                    .frame(maxHeight: .infinity, alignment: .top)
                    .containerRelativeFrame(.horizontal, alignment: .topLeading) { width, _ in column(width) }
                    .overlay(alignment: .leading) {
                        if index > 0 { Rectangle().fill(Brand.cardLine).frame(width: 1) }
                    }
            }
        }
        .fixedSize(horizontal: false, vertical: true)
    }

    // MARK: The rows the shop itself knows

    private var facts: [Row] {
        var rows: [Row] = []
        let stars = products.map(\.rating)
        if stars.contains(where: { $0 != nil }) {
            let said = stars.map { star in star.map { String(format: "%.1f", $0.value) } }
            rows.append(Row(id: "rating", label: l.t("browse.rating"), cells: stars.map { Cell.stars($0) }, differs: CompareRules.differs(said)))
        }
        let stock: [String?] = products.map { product in
            guard let variant = product.variants.first(where: \.availableForSale) else { return "no" }
            return variant.preorder == nil ? "yes" : "later"
        }
        rows.append(Row(id: "stock", label: l.t("compare.stock"), cells: products.map { Cell.stock($0) }, differs: CompareRules.differs(stock)))
        let speeds = products.map(\.deliverySpeed)
        if speeds.contains(where: { $0 != nil }) {
            let said = speeds.map { speed in speed.map { l.t("speed.\($0)") } }
            rows.append(Row(id: "speed", label: l.t("browse.deliverySpeed"), cells: said.map { Cell.said($0) }, differs: CompareRules.differs(speeds)))
        }
        let sellers: [String?] = products.map { product in product.vendor?.isEmpty == false ? product.vendor : nil }
        if sellers.contains(where: { $0 != nil }) {
            rows.append(Row(id: "seller", label: l.t("browse.seller"), cells: sellers.map { Cell.said($0) }, differs: CompareRules.differs(sellers)))
        }
        return rows
    }

    /// What one product says in one row, read out with whose it is and which row.
    private func cell(_ row: Row, _ index: Int) -> some View {
        VStack(alignment: .leading, spacing: 0) {
            switch row.cells[index] {
            case .said(let value):
                if let value {
                    Text(value).font(.inter(14)).foregroundStyle(Brand.ink).fixedSize(horizontal: false, vertical: true)
                } else {
                    Image(systemName: "minus").font(.system(size: 12, weight: .semibold)).foregroundStyle(Brand.muted).frame(height: 18)
                }
            case .stars(let star):
                if let star {
                    StarRow(value: star.value, scaleMax: star.scaleMax)
                    if let count = star.count {
                        Text(verbatim: "(\(count))").font(.inter(12)).foregroundStyle(Brand.muted).padding(.top, 2)
                    }
                } else {
                    Image(systemName: "minus").font(.system(size: 12, weight: .semibold)).foregroundStyle(Brand.muted).frame(height: 18)
                }
            case .stock(let product):
                let state = stockState(product)
                Text(state.words).font(.inter(13, .bold)).foregroundStyle(state.ink).fixedSize(horizontal: false, vertical: true)
            }
        }
        .frame(maxWidth: .infinity, alignment: .leading)
        .accessibilityElement(children: .ignore)
        .accessibilityLabel(Text(verbatim: "\(products[index].title). \(row.label): \(spoken(row.cells[index]))"))
    }

    private func spoken(_ cell: Cell) -> String {
        switch cell {
        case .said(let value): return value ?? l.t("compare.notSaid")
        case .stars(let star): return star.map { String(format: "%.1f", $0.value) } ?? l.t("compare.notSaid")
        case .stock(let product): return stockState(product).words
        }
    }

    private func stockState(_ product: Product) -> (words: String, ink: Color) {
        guard let variant = product.variants.first(where: \.availableForSale) else { return (l.t("product.soldOut"), Brand.danger) }
        guard let preorder = variant.preorder else { return (l.t("product.inStock"), Brand.success) }
        let words = preorder.releaseAt.map { l.t("product.preorderShips", ["date": OrderWording.day($0, language: l.current)]) }
        return (words ?? l.t("product.preorderShipsUnknown"), Brand.navy)
    }
}

/// A column's head: the photo, the name, what it costs, and the way to buy it.
private struct CompareHead: View {
    let product: Product
    let lowest: Bool
    let remove: () -> Void
    @Environment(AppModel.self) private var app
    @Environment(LanguageSettings.self) private var l
    @Namespace private var zoom

    var body: some View {
        let variant = product.variants.first(where: \.availableForSale)
        let was = product.variants.count == 1 ? product.variants.first?.compareAtPrice : nil
        VStack(alignment: .leading, spacing: 4) {
            ZStack(alignment: .topTrailing) {
                Button {
                    app.push(card: CardOpening(handle: product.handle, namespace: zoom))
                } label: {
                    Color.clear
                        .aspectRatio(1, contentMode: .fit)
                        .overlay { RemoteImage(reference: product.images.first?.url, label: product.title) }
                        .background(Brand.photo)
                        .clipShape(RoundedRectangle(cornerRadius: 12, style: .continuous))
                }
                .buttonStyle(.tap)
                .accessibilityHidden(true)
                .modifier(ZoomSource(namespace: zoom))
                CompareRemove(title: product.title, remove: remove).offset(x: 8, y: -8)
            }
            Button {
                app.push(card: CardOpening(handle: product.handle, namespace: zoom))
            } label: {
                Text(product.title)
                    .font(.inter(13, .bold))
                    .foregroundStyle(Brand.navy)
                    .multilineTextAlignment(.leading)
                    .lineLimit(3)
                    .frame(maxWidth: .infinity, minHeight: 52, alignment: .topLeading)
            }
            .buttonStyle(.tap)
            .padding(.top, 2)
            Text(l.price(product.priceRange.min))
                .font(.inter(15, .heavy))
                .foregroundStyle(Brand.navy)
                .lineLimit(1)
                // Three to a phone leave an Arabic price about two thirds of its size.
                .minimumScaleFactor(0.6)
            if let was {
                Text(l.price(was)).font(.inter(12)).strikethrough().foregroundStyle(Brand.muted)
            }
            if lowest {
                Text(l.t("compare.lowest"))
                    .font(.inter(11, .bold))
                    .foregroundStyle(Brand.success)
                    .padding(.horizontal, 6)
                    .padding(.vertical, 3)
                    .background(RoundedRectangle(cornerRadius: 6, style: .continuous).fill(Brand.successFill))
            }
            Spacer(minLength: 6)
            act(variant)
        }
        .frame(maxHeight: .infinity, alignment: .top)
    }

    @ViewBuilder
    private func act(_ variant: ProductVariant?) -> some View {
        if let variant {
            if product.variants.count > 1 {
                Button {
                    app.push(.product(handle: product.handle))
                } label: {
                    Text(l.t("product.chooseOption"))
                        .font(.inter(13, .bold))
                        .foregroundStyle(Brand.navy)
                        .lineLimit(2)
                        .minimumScaleFactor(0.85)
                        .multilineTextAlignment(.center)
                        .padding(.horizontal, 6)
                        .frame(maxWidth: .infinity, minHeight: 44)
                        .overlay(Capsule().strokeBorder(Brand.navy.opacity(0.25), lineWidth: 1))
                        .contentShape(Capsule())
                }
                .buttonStyle(PressFillStyle(cornerRadius: 22))
            } else {
                Button {
                    buy(variant)
                } label: {
                    Text(l.t("product.addToCart"))
                        .font(.inter(13, .bold))
                        .foregroundStyle(.white)
                        .lineLimit(1)
                        .minimumScaleFactor(0.8)
                        .padding(.horizontal, 6)
                        .frame(maxWidth: .infinity, minHeight: 44)
                        .liquidGlass(.navy)
                }
                .buttonStyle(.action)
                .pressFeels(.attach)
                .accessibilityLabel(Text(verbatim: "\(l.t("product.addToCart")): \(product.title)"))
            }
        } else {
            StockReminderButton(product: product)
        }
    }

    private func buy(_ variant: ProductVariant) {
        let app = self.app
        let product = self.product
        let added = l.t("cart.added", ["name": product.title])
        let failed = l.t("cart.addFailed")
        Task {
            if await app.cart.add(variantId: variant.id, quantity: 1, product: product) {
                announce(added)
            } else {
                Haptics.refused()
                app.toast(failed)
            }
        }
    }
}

/// What can be added: products like the first, then ones of its kind this phone looked at.
private struct CompareSuggestions: View {
    let compared: [Product]
    let candidates: [Product]
    let add: (Product) -> Void
    @Environment(AppModel.self) private var app
    @Environment(LanguageSettings.self) private var l

    var body: some View {
        let offered = CompareRules.suggestions(compared, from: candidates)
        VStack(alignment: .leading, spacing: 12) {
            if compared.count >= CompareRules.most {
                Text(l.t("compare.full", ["max": "\(CompareRules.most)"])).font(.inter(14)).foregroundStyle(Brand.muted)
            } else if !offered.isEmpty {
                Text(l.t(compared.isEmpty ? "compare.viewedTitle" : "compare.suggestTitle")).shelfTitle()
                ScrollView(.horizontal, showsIndicators: false) {
                    HStack(alignment: .top, spacing: 12) {
                        ForEach(offered) { product in card(product) }
                    }
                    .fixedSize(horizontal: false, vertical: true)
                    .padding(.horizontal, 16)
                }
                .padding(.horizontal, -16)
            }
        }
    }

    private func card(_ product: Product) -> some View {
        VStack(alignment: .leading, spacing: 6) {
            Button {
                app.push(.product(handle: product.handle))
            } label: {
                VStack(alignment: .leading, spacing: 6) {
                    Color.clear
                        .aspectRatio(1, contentMode: .fit)
                        .overlay { RemoteImage(reference: product.images.first?.url, label: product.title) }
                        .background(Brand.photo)
                        .clipShape(RoundedRectangle(cornerRadius: 12, style: .continuous))
                        .accessibilityHidden(true)
                    Text(product.title)
                        .font(.inter(13, .bold))
                        .foregroundStyle(Brand.navy)
                        .multilineTextAlignment(.leading)
                        .lineLimit(2)
                        .frame(maxWidth: .infinity, minHeight: 36, alignment: .topLeading)
                    Text(l.price(product.priceRange.min)).font(.inter(14, .heavy)).foregroundStyle(Brand.navy)
                }
            }
            .buttonStyle(.tap)
            Spacer(minLength: 0)
            Button {
                add(product)
            } label: {
                Label(l.t("compare.add"), systemImage: "plus")
                    .font(.inter(13, .bold))
                    .foregroundStyle(Brand.navy)
                    .frame(maxWidth: .infinity, minHeight: 44)
                    .overlay(Capsule().strokeBorder(Brand.navy.opacity(0.25), lineWidth: 1))
                    .contentShape(Capsule())
            }
            .buttonStyle(PressFillStyle(cornerRadius: 22))
            .pressFeels(.on)
            .accessibilityLabel(Text(verbatim: l.t("compare.addName", ["name": product.title])))
            .accessibilityIdentifier("compare-add-\(product.id)")
        }
        .padding(8)
        .frame(width: 152)
        .frame(maxHeight: .infinity, alignment: .top)
        .background(RoundedRectangle(cornerRadius: 16, style: .continuous).fill(Brand.surface))
        .overlay(RoundedRectangle(cornerRadius: 16, style: .continuous).strokeBorder(Brand.cardLine, lineWidth: 1))
    }
}
