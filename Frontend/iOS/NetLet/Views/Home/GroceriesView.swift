import SwiftUI

/// The grocery button, on top of "Need help?" in the home page's end corner,
/// gone while the page scrolls down. NetLet's logo in green with "Grocery"
/// under it, on the owner's word ("green NetLet logo for NetLet grocery,
/// Grocery text below the icon"; it was a green disc with a carrot), on a
/// white plate in frosted glass; inside NetLet Groceries, NetLet's own logo
/// and "Back", and a press switches back. It rides down with the tab bar and
/// steps aside for the keyboard, as everything floating over a page does
/// (`floatsAtFoot`).
struct GroceriesSwitch: View {
    @Environment(AppModel.self) private var app
    @Environment(LanguageSettings.self) private var l
    @Environment(\.accessibilityReduceMotion) private var still

    var body: some View {
        let on = app.inGroceries
        Button {
            // For `GroceriesUITests` to tell a press the app never received
            // from one it received and did not act on; a shopper's app
            // records nothing.
            ScrollTrace.note("groceries switch \(on ? "off" : "on")")
            withAnimation(still ? nil : .snappy(duration: 0.35)) { app.switchGroceries(!on) }
        } label: {
            // NetLet's logo in green with "Grocery" under it, on the owner's
            // word; inside NetLet Groceries, NetLet's own logo and "Back".
            VStack(spacing: 3) {
                ZStack {
                    if on {
                        BrandLogoMark(height: 16)
                            .transition(.scale(scale: 0.6).combined(with: .opacity))
                    } else {
                        BrandLogoMark(green: true, height: 16)
                            .transition(.scale(scale: 0.6).combined(with: .opacity))
                    }
                }
                .frame(height: 16)
                Text(l.t(on ? "nav.back" : "ios.groceries.button"))
                    .font(.inter(11, .bold))
                    // A white plate in either appearance: Brand.grocery is 5.4:1 on it.
                    .foregroundStyle(on ? Brand.deepNavy : Brand.grocery)
                    .lineLimit(1)
                    .minimumScaleFactor(0.8)
            }
            .frame(minWidth: 56)
            .padding(.horizontal, 9)
            .padding(.vertical, 6)
            .background(RoundedRectangle(cornerRadius: 14, style: .continuous).fill(Brand.photoFrame))
            .padding(4)
            .liquidGlass(.frost, in: RoundedRectangle(cornerRadius: 18, style: .continuous), lifted: true)
        }
        .buttonStyle(.action).pressFeels(.scene)
        .accessibilityLabel(l.t(on ? "ios.groceries.back" : "ios.groceries.title"))
        .accessibilityHint(on ? "" : l.t("ios.groceries.hint"))
        .accessibilityIdentifier("groceries-switch")
        .transition(.scale(scale: 0.8).combined(with: .opacity))
    }
}

/// NetLet Groceries: what the home tab shows once the grocery button is
/// pressed — grocery products alone (`commerce.groceries`), under a green band
/// naming it, a row of the grocery department's own categories ("All" first,
/// there before the products are read and when there are none) and the page's
/// own search, which the header's field becomes (`ios.groceries.search`).
struct GroceriesHome: View {
    /// The shelf fades in as it arrives after its outline (`Arrival`).
    @State private var arrival = Arrival()
    @Environment(AppModel.self) private var app
    @Environment(LanguageSettings.self) private var l

    var body: some View {
        let model = app.groceries
        VStack(alignment: .leading, spacing: 0) {
            band(count: model.state.value?.products.count)
            AisleRow(department: Self.department, shelf: model.state.value, chosen: model.aisle) { slug in
                withAnimation(.snappy(duration: 0.25)) { model.aisle = slug }
            }
            .padding(.top, 16)
            switch model.state {
            case .idle, .loading:
                GridSkeleton().padding(16)
            case .failed(let error):
                ErrorStateView(error: error) { await model.load(language: l.current, force: true) }
            case .loaded(let shelf):
                shelfView(shelf, model: model)
                    .arrives(arrival.fades())
            }
        }
        .notesArrival(waiting: model.state.isWaiting, into: $arrival)
        .task(id: l.current) { await model.load(language: l.current) }
        .accessibilityElement(children: .contain)
        .accessibilityIdentifier("groceries-home")
    }

    /// The grocery department, whose subcategories are NetLet Groceries' categories.
    static var department: Department? { ReferenceData.shared.department(slug: "grocery") }

    /// NetLet Groceries named, on its green, with how many products it holds.
    private func band(count: Int?) -> some View {
        HStack(spacing: 14) {
            Image(systemName: "carrot.fill")
                .font(.system(size: 22, weight: .semibold))
                .foregroundStyle(Brand.grocery)
                .frame(width: 48, height: 48)
                .background(Circle().fill(Color.white))
                .accessibilityHidden(true)
            VStack(alignment: .leading, spacing: 2) {
                Text(l.t("ios.groceries.title"))
                    .font(.inter(22, .heavy))
                    .foregroundStyle(Color.white)
                    .accessibilityAddTraits(.isHeader)
                if let count, count > 0 {
                    Text(l.productCount(count))
                        .font(.inter(14, .medium))
                        .foregroundStyle(Color.white.opacity(0.92))
                }
            }
            Spacer(minLength: 0)
        }
        .padding(16)
        .background(RoundedRectangle(cornerRadius: 20, style: .continuous).fill(Brand.grocery))
        .padding(.horizontal, 16)
        .padding(.top, 16)
        .accessibilityElement(children: .combine)
    }

    @ViewBuilder
    private func shelfView(_ shelf: GroceryShelf, model: GroceriesModel) -> some View {
        let shown = GroceryAisles.products(shelf, aisle: model.aisle, term: model.term)
        if shelf.products.isEmpty {
            EmptyStateView(systemImage: "carrot", title: l.t("ios.groceries.empty"), note: l.t("ios.groceries.emptyNote"), actionTitle: l.t("ios.groceries.back")) {
                withAnimation(.snappy(duration: 0.35)) { app.switchGroceries(false) }
            }
            .padding(.top, 24)
        } else if !shown.isEmpty {
            ProductGrid(products: shown)
                .padding(16)
        } else if model.term.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty {
            // A category nothing is in yet.
            let name = model.aisle.flatMap { Self.department?.sub($0)?.shown(l.current) } ?? l.t("ios.groceries.title")
            EmptyStateView(systemImage: "carrot", title: l.t("ios.groceries.categoryEmpty", ["category": name]), note: l.t("ios.groceries.emptyNote"), actionTitle: l.t("ios.groceries.all")) {
                withAnimation(.snappy(duration: 0.25)) { model.aisle = nil }
            }
            .padding(.top, 24)
        } else {
            PageSearchMissed(term: model.term)
                .padding(.top, 24)
        }
    }
}

/// NetLet Groceries' categories on the Categories tab, in place of the shop's
/// departments while the app is switched to it, on the owner's word ("the
/// categories shown should be different for NetLet groceries"): the grocery
/// department's own, each its picture, its name and how many products it
/// holds, a press opening NetLet Groceries narrowed to it; "All groceries"
/// last, and the way back to NetLet's own departments under them.
struct GroceryCategories: View {
    /// The words typed into the page's own search, which finds these alone.
    let term: String
    @Environment(AppModel.self) private var app
    @Environment(LanguageSettings.self) private var l
    @Environment(\.horizontalSizeClass) private var sizeClass
    @Environment(\.accessibilityReduceMotion) private var still

    var body: some View {
        let subs = GroceriesHome.department?.subs ?? []
        let found = GroceryAisles.matching(subs, term: term)
        let shelf = app.groceries.state.value
        let counted = shelf.map { GroceryAisles.counted($0, order: subs.map(\.slug)) } ?? []
        VStack(alignment: .leading, spacing: 24) {
            if found.isEmpty {
                PageSearchMissed(term: term, shopWide: false)
            } else {
                TileGrid(spacing: 12, columns: sizeClass == .regular ? 6 : 3, rowSpacing: 18) {
                    ForEach(found) { sub in
                        tile(sub.shown(l.current), count: counted.first { $0.slug == sub.slug }?.count, opens: sub.slug) {
                            if let art = WebAssets.subcategory("grocery", sub.slug) {
                                Image(uiImage: art).resizable().scaledToFit().padding(8)
                            } else {
                                Image(systemName: sub.symbol).font(.system(size: 30, weight: .semibold)).foregroundStyle(Brand.grocery)
                            }
                        }
                    }
                    if term.isEmpty {
                        tile(l.t("ios.groceries.all"), count: shelf?.products.count, opens: nil) {
                            DepartmentArt(slug: "grocery").padding(8)
                        }
                    }
                }
            }
            Button {
                withAnimation(still ? nil : .snappy(duration: 0.35)) { app.switchGroceries(false) }
            } label: {
                Text(l.t("ios.groceries.back"))
                    .font(.inter(14, .bold))
                    .foregroundStyle(Brand.navy)
                    .padding(.horizontal, 20)
                    .frame(minHeight: 44)
                    .background(Capsule().fill(Brand.surface))
                    .overlay(Capsule().strokeBorder(Brand.cardLine, lineWidth: 1))
            }
            .buttonStyle(.tap).pressFeels(.scene)
            .frame(maxWidth: .infinity)
        }
        .task(id: l.current) { await app.groceries.load(language: l.current) }
        .accessibilityElement(children: .contain)
        .accessibilityIdentifier("grocery-categories")
    }

    private func tile<Art: View>(_ title: String, count: Int?, opens slug: String?, @ViewBuilder art: () -> Art) -> some View {
        let shape = RoundedRectangle(cornerRadius: 22, style: .continuous)
        let picture = art()
        return Button {
            app.openGroceries(slug)
        } label: {
            VStack(alignment: .leading, spacing: 8) {
                Color.clear
                    .aspectRatio(1, contentMode: .fit)
                    .overlay { picture }
                    .background(shape.fill(slug == nil ? Brand.groceryWash : Brand.photoFrame))
                    .clipShape(shape)
                    .overlay(shape.strokeBorder(Brand.cardLine, lineWidth: 1))
                    .accessibilityHidden(true)
                VStack(alignment: .leading, spacing: 2) {
                    Text(title)
                        .font(.inter(14, .bold))
                        .foregroundStyle(Brand.groceryInk)
                        .multilineTextAlignment(.leading)
                        .lineLimit(3)
                        .fixedSize(horizontal: false, vertical: true)
                    if let count {
                        Text(l.productCount(count))
                            .font(.inter(12))
                            .foregroundStyle(Brand.muted)
                    }
                }
                .padding(.horizontal, 2)
            }
            .frame(maxWidth: .infinity, maxHeight: .infinity, alignment: .topLeading)
            .contentShape(Rectangle())
        }
        .buttonStyle(SpringPressStyle(cornerRadius: 22))
        .accessibilityElement(children: .combine)
    }
}

/// The categories as a sideways row of picture tiles — the grocery department's
/// own subcategory pictures (`WebAssets.subcategory`), "All" first on a pale
/// green — the one chosen rimmed in NetLet Groceries' green.
private struct AisleRow: View {
    let department: Department?
    /// What each holds, once the shelf has been read.
    let shelf: GroceryShelf?
    let chosen: String?
    let choose: (String?) -> Void
    private static let all = "all-groceries"
    @Environment(LanguageSettings.self) private var l

    var body: some View {
        let subs = department?.subs ?? []
        let counted = shelf.map { GroceryAisles.counted($0, order: subs.map(\.slug)) } ?? []
        ScrollViewReader { proxy in
            ScrollView(.horizontal, showsIndicators: false) {
                HStack(alignment: .top, spacing: 10) {
                    tile(slug: nil, title: l.t("categories.allSub"), count: shelf?.products.count)
                        .id(Self.all)
                    ForEach(subs) { sub in
                        tile(slug: sub.slug, title: sub.shown(l.current), count: counted.first { $0.slug == sub.slug }?.count)
                            .id(sub.slug)
                    }
                }
                .padding(.horizontal, 16)
                .padding(.vertical, 2)
            }
            // One chosen on the Categories tab may be past the row's edge.
            .onChange(of: chosen, initial: true) { _, slug in
                proxy.scrollTo(slug ?? Self.all, anchor: .center)
            }
        }
        .accessibilityElement(children: .contain)
        .accessibilityLabel(l.t("ios.groceries.categories"))
    }

    private func tile(slug: String?, title: String, count: Int?) -> some View {
        let picked = chosen == slug
        let shape = RoundedRectangle(cornerRadius: 18, style: .continuous)
        return Button { choose(slug) } label: {
            VStack(spacing: 6) {
                ZStack {
                    if let slug, let art = WebAssets.subcategory("grocery", slug) {
                        Image(uiImage: art).resizable().scaledToFit().padding(4)
                    } else {
                        Image(systemName: slug.flatMap { department?.sub($0)?.symbol } ?? "carrot.fill")
                            .font(.system(size: 24, weight: .semibold))
                            .foregroundStyle(Brand.grocery)
                    }
                }
                .frame(width: 68, height: 68)
                .background(shape.fill(slug == nil ? Brand.groceryWash : Brand.photoFrame))
                .clipShape(shape)
                .overlay(shape.strokeBorder(picked ? Brand.grocery : Brand.cardLine, lineWidth: picked ? 2.5 : 1))
                Text(title)
                    .font(.inter(12, picked ? .bold : .medium))
                    .foregroundStyle(picked ? Brand.groceryInk : Brand.navy)
                    .multilineTextAlignment(.center)
                    .lineLimit(2)
                    .fixedSize(horizontal: false, vertical: true)
                    .frame(width: 80)
            }
        }
        .buttonStyle(.tap)
        .accessibilityLabel(Text(verbatim: count.map { "\(title), \(l.productCount($0))" } ?? title))
        .accessibilityAddTraits(picked ? .isSelected : [])
    }
}
