import SwiftUI

/// The grocery button, in the home page's start corner — the left in English,
/// the right in Arabic, across from "Need help?" — on the owner's word ("add
/// a grocery icon to the bottom left of the app in the homepage; when you tap
/// on it, it would switch to NetLet Groceries"). Glass round a green disc with
/// a carrot, on the owner's word ("use an icon of a vegetable"; it was a
/// basket); in NetLet Groceries the disc is white with NetLet's logo, the
/// app icon's, and a press switches back. It rides down with the tab bar and steps aside for
/// the keyboard, as everything floating over a page does (`floatsAtFoot`).
struct GroceriesSwitch: View {
    @Environment(AppModel.self) private var app
    @Environment(LanguageSettings.self) private var l
    @Environment(\.accessibilityReduceMotion) private var still

    var body: some View {
        let on = app.inGroceries
        Button {
            withAnimation(still ? nil : .snappy(duration: 0.35)) { app.switchGroceries(!on) }
        } label: {
            ZStack {
                if on {
                    BrandLogoMark(height: 15)
                        .frame(width: 44, height: 44)
                        .background(Circle().fill(Color.white))
                        .overlay(Circle().strokeBorder(Brand.deepNavy.opacity(0.12), lineWidth: 1))
                        .transition(.scale(scale: 0.6).combined(with: .opacity))
                } else {
                    Image(systemName: "carrot.fill")
                        .font(.system(size: 19, weight: .semibold))
                        .foregroundStyle(.white)
                        .frame(width: 44, height: 44)
                        .background(Circle().fill(Brand.grocery))
                        .transition(.scale(scale: 0.6).combined(with: .opacity))
                }
            }
            .padding(5)
            .liquidGlass(.frost, lifted: true)
        }
        .buttonStyle(.action)
        .accessibilityLabel(l.t(on ? "ios.groceries.back" : "ios.groceries.title"))
        .accessibilityHint(on ? "" : l.t("ios.groceries.hint"))
        .accessibilityIdentifier("groceries-switch")
        .transition(.scale(scale: 0.8).combined(with: .opacity))
    }
}

/// NetLet Groceries: what the home tab shows once the grocery button is
/// pressed — grocery products alone (`commerce.groceries`), under a green band
/// naming it, a row of aisles (the grocery department's subcategories that
/// hold something, "All" first) and the page's own search, which the header's
/// field becomes (`ios.groceries.search`).
struct GroceriesHome: View {
    /// The shelf fades in as it arrives after its outline (`Arrival`).
    @State private var arrival = Arrival()
    @Environment(AppModel.self) private var app
    @Environment(LanguageSettings.self) private var l

    var body: some View {
        let model = app.groceries
        VStack(alignment: .leading, spacing: 0) {
            band(count: model.state.value?.products.count)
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
        let department = ReferenceData.shared.department(slug: "grocery")
        let aisles = GroceryAisles.counted(shelf, order: department?.subs.map(\.slug) ?? [])
        if shelf.products.isEmpty {
            EmptyStateView(systemImage: "carrot", title: l.t("ios.groceries.empty"), note: l.t("ios.groceries.emptyNote"), actionTitle: l.t("ios.groceries.back")) {
                withAnimation(.snappy(duration: 0.35)) { app.switchGroceries(false) }
            }
            .padding(.top, 24)
        } else {
            if aisles.count > 1 {
                AisleRow(department: department, aisles: aisles, total: shelf.products.count, chosen: model.aisle) { slug in
                    withAnimation(.snappy(duration: 0.25)) { model.aisle = slug }
                }
                .padding(.top, 16)
            }
            let shown = GroceryAisles.products(shelf, aisle: model.aisle, term: model.term)
            if shown.isEmpty {
                PageSearchMissed(term: model.term)
                    .padding(.top, 24)
            } else {
                ProductGrid(products: shown)
                    .padding(16)
            }
        }
    }
}

/// The aisles as a sideways row of picture tiles — the grocery department's
/// own subcategory pictures (`WebAssets.subcategory`), "All" first on a pale
/// green — the one chosen rimmed in NetLet Groceries' green.
private struct AisleRow: View {
    let department: Department?
    let aisles: [GroceryAisle]
    let total: Int
    let chosen: String?
    let choose: (String?) -> Void
    @Environment(LanguageSettings.self) private var l

    var body: some View {
        ScrollView(.horizontal, showsIndicators: false) {
            HStack(alignment: .top, spacing: 10) {
                tile(slug: nil, title: l.t("categories.allSub"), count: total)
                ForEach(aisles, id: \.slug) { aisle in
                    tile(slug: aisle.slug, title: department?.sub(aisle.slug)?.shown(l.current) ?? aisle.slug, count: aisle.count)
                }
            }
            .padding(.horizontal, 16)
            .padding(.vertical, 2)
        }
        .accessibilityElement(children: .contain)
        .accessibilityLabel(l.t("ios.groceries.aisles"))
    }

    private func tile(slug: String?, title: String, count: Int) -> some View {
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
        .accessibilityLabel("\(title), \(l.productCount(count))")
        .accessibilityAddTraits(picked ? .isSelected : [])
    }
}
