import SwiftUI

/// What the filters are called and what their answers say, in the page's
/// language — the web's `useFilterWords`: one reader for the chips, the
/// sheets and the row of filters that are on, so they cannot name one filter
/// two ways.
@MainActor
struct FilterWords {
    let l: LanguageSettings
    /// A subcategory's own filters, empty anywhere else.
    let fields: [FilterTable.Field]

    func field(_ key: FilterGroupKey) -> FilterTable.Field? {
        guard case .spec(let name) = key else { return nil }
        return fields.first { $0.key == name }
    }

    /// What its chip says, short where the group's own name is long.
    func chip(_ key: FilterGroupKey) -> String {
        switch key {
        case .offers: return l.t("browse.chipOffers")
        case .brand: return l.t("browse.chipBrand")
        case .price: return l.t("browse.price")
        case .rating: return l.t("browse.chipRating")
        case .seller: return l.t("browse.seller")
        case .speed: return l.t("browse.deliverySpeed")
        case .spec(let name): return field(key)?.shown(l.current) ?? name
        case .option(let name): return name
        }
    }

    /// Its full name, over its sheet and down the side of every filter's.
    func title(_ key: FilterGroupKey) -> String {
        switch key {
        case .offers: return l.t("browse.offers")
        case .rating: return l.t("browse.rating")
        case .brand: return l.t("browse.brand")
        default: return chip(key)
        }
    }

    func answer(_ key: FilterGroupKey, _ value: String) -> String {
        switch key {
        case .speed: return l.t("speed.\(value)")
        case .rating: return l.t("browse.ratingAndUp", ["stars": value])
        case .offers: return l.t(value == "stock" ? "browse.inStock" : value == "offer" ? "browse.onOffer" : "browse.expressOnly")
        case .spec:
            guard let field = field(key) else { return value }
            return FilterTable.shared.label(field, value, l.current)
        default: return value
        }
    }

    /// A stretch of prices, in dinars whatever the shopper reads prices in: a
    /// band is what the two boxes under it hold, and the shop charges dinars.
    func band(_ min: Double?, _ max: Double?) -> String {
        func dinars(_ value: Double) -> String { Money(fils: Int((value * 1000).rounded())).formatted(l.current) }
        if let min, let max { return l.t("browse.priceRange", ["min": dinars(min), "max": dinars(max)]) }
        if let min { return l.t("browse.priceFrom", ["min": dinars(min)]) }
        return l.t("browse.priceUpTo", ["max": dinars(max ?? 0)])
    }

    /// The one answer a chip is narrowed to — empty for a filter that is one
    /// tick, whose chip is its own name — or nil for none or several, which
    /// are counted.
    func oneAnswer(_ group: FilterGroups.Group, _ filters: BrowseFilters) -> String? {
        guard group.active == 1 else { return nil }
        switch group.key {
        case .spec(let name):
            if field(group.key)?.isTick == true { return "" }
            return filters.specs[name]?.first.map { answer(group.key, $0) }
        case .option(let name): return filters.options[name]?.first
        default: return nil
        }
    }

    /// A seller may have written a sentence for an answer; a chip says its start.
    static func short(_ text: String) -> String {
        text.count > 38 ? text.prefix(36).trimmingCharacters(in: .whitespaces) + "…" : text
    }
}

/// The close button a browse sheet carries at its top end — the filters' and
/// the sort's.
struct SheetClose: View {
    let label: String
    @Environment(\.dismiss) private var dismiss

    var body: some View {
        Button {
            dismiss()
        } label: {
            Image(systemName: "xmark")
                .font(.system(size: 14, weight: .bold))
                .foregroundStyle(Brand.navy)
                .frame(width: 36, height: 36)
                .liquidGlass(.frost, in: Circle())
                .frame(width: 44, height: 44)
        }
        .buttonStyle(.tap)
        .accessibilityLabel(label)
    }
}

/// The phone's filters: every group down the side with the chosen one's
/// answers beside it, or — opened from a chip — that one group alone, under
/// its own name; a Clear for what it shows, and a button saying how many
/// results are left.
struct FilterSheet: View {
    @Bindable var model: BrowseModel
    /// One group alone, from its chip; nil for every filter.
    var only: FilterGroupKey?
    @Environment(\.dismiss) private var dismiss
    @Environment(LanguageSettings.self) private var l

    var body: some View {
        let facets = model.facets
        let groups = FilterGroups.of(facets, model.shownFilters)
        VStack(spacing: 0) {
            header(groups)
            Divider()
            if let only {
                ScrollView {
                    GroupAnswers(model: model, facets: facets, key: only)
                        .padding(.horizontal, 20)
                        .padding(.vertical, 12)
                }
            } else {
                FilterPanes(model: model, facets: facets, groups: groups)
            }
            Divider()
            Button(l.t("browse.showResults", ["count": "\(model.shown.count)"])) { dismiss() }
                .buttonStyle(AccentButtonStyle())
                .padding(16)
        }
        .background(Brand.ground.ignoresSafeArea())
    }

    private func header(_ groups: [FilterGroups.Group]) -> some View {
        let words = FilterWords(l: l, fields: model.pageFields)
        let ticked = groups.filter { only == nil || $0.key == only }.reduce(0) { $0 + $1.active }
        return HStack(spacing: 12) {
            Text(only.map { words.title($0) } ?? l.t("browse.filters"))
                .font(.inter(17, .heavy))
                .foregroundStyle(Brand.navy)
                .lineLimit(1)
                .accessibilityAddTraits(.isHeader)
            Spacer()
            if ticked > 0 {
                Button { clear() } label: {
                    Text(l.t(only == nil ? "browse.clearAll" : "browse.clearGroup"))
                        .font(.inter(14, .bold))
                        .foregroundStyle(Brand.accentInk)
                        .frame(minHeight: 44)
                        .contentShape(Rectangle())
                }
                .buttonStyle(.tap).pressFeels(.fresh)
            }
            SheetClose(label: l.t("browse.closeFilters"))
        }
        .padding(.horizontal, 20)
        .padding(.top, 12)
        .padding(.bottom, 8)
    }

    private func clear() {
        guard let only else {
            model.clearFilters()
            return
        }
        // On the Deals page "On offer" is the page, not the group's to clear.
        let deals = model.isDealsPage
        FilterGroups.clear(only, in: &model.filters)
        if deals { model.filters.onOffer = true }
    }
}

/// Every filter at once: the groups down the side and the chosen one's
/// answers beside them, so moving from storage to colour is one press and
/// never a scroll past everything between — the web's `FilterPanes`.
private struct FilterPanes: View {
    @Bindable var model: BrowseModel
    let facets: Facets
    let groups: [FilterGroups.Group]
    @State private var at: FilterGroupKey?
    @Environment(LanguageSettings.self) private var l

    var body: some View {
        let ordered = FilterGroups.panel(groups, facets)
        // It opens on what is already narrowed, else on the first.
        let current: FilterGroups.Group? = opened(ordered)
        GeometryReader { space in
            HStack(spacing: 0) {
                side(ordered, current: current?.key)
                    .frame(width: min(240, max(112, space.size.width * 0.36)))
                answers(current?.key)
                    .frame(maxWidth: .infinity, maxHeight: .infinity, alignment: .topLeading)
            }
        }
        .onAppear { if at == nil { at = current?.key } }
    }

    private func opened(_ ordered: [FilterGroups.Group]) -> FilterGroups.Group? {
        if let chosen = ordered.first(where: { $0.key == at }) { return chosen }
        if let ticked = ordered.first(where: { $0.active > 0 }) { return ticked }
        return ordered.first
    }

    private func side(_ ordered: [FilterGroups.Group], current: FilterGroupKey?) -> some View {
        let words = FilterWords(l: l, fields: model.pageFields)
        return ScrollView {
            VStack(spacing: 0) {
                ForEach(ordered) { group in
                    row(group, title: words.title(group.key), chosen: group.key == current)
                }
            }
        }
        .background(Brand.tileField.ignoresSafeArea(edges: .bottom))
        .accessibilityElement(children: .contain)
        .accessibilityLabel(l.t("browse.filterGroups"))
    }

    private func row(_ group: FilterGroups.Group, title: String, chosen: Bool) -> some View {
        Button {
            at = group.key
        } label: {
            HStack(spacing: 6) {
                Text(title)
                    .font(.inter(14, chosen ? .bold : .medium))
                    .foregroundStyle(Brand.navy)
                    .multilineTextAlignment(.leading)
                    .fixedSize(horizontal: false, vertical: true)
                    .frame(maxWidth: .infinity, alignment: .leading)
                if group.active > 0 {
                    Text(verbatim: "\(group.active)")
                        .font(.inter(12, .bold))
                        .foregroundStyle(.white)
                        .padding(.horizontal, 6)
                        .frame(minWidth: 20, minHeight: 20)
                        .background(Capsule().fill(Brand.navyFill))
                }
            }
            .padding(.leading, 16)
            .padding(.trailing, 10)
            .padding(.vertical, 8)
            .frame(minHeight: 52)
            .background(chosen ? Brand.ground : Color.clear)
            .overlay(alignment: .leading) {
                if chosen {
                    Capsule().fill(Brand.navy).frame(width: 4).padding(.vertical, 10)
                }
            }
            .contentShape(Rectangle())
        }
        .buttonStyle(.tap)
        .accessibilityLabel(Text(verbatim: group.active > 0 ? "\(title), \(group.active)" : title))
        .accessibilityAddTraits(chosen ? .isSelected : [])
        .accessibilityIdentifier("filter-side-\(group.id)")
    }

    @ViewBuilder
    private func answers(_ key: FilterGroupKey?) -> some View {
        if let key {
            ScrollView {
                GroupAnswers(model: model, facets: facets, key: key)
                    .padding(.horizontal, 16)
                    .padding(.vertical, 10)
            }
            // Each group starts at its own top, its search box empty.
            .id(key)
        } else {
            Text(l.t("browse.nothingToChoose"))
                .font(.inter(14))
                .foregroundStyle(Brand.muted)
                .padding(20)
        }
    }
}

/// One group's controls: its answers with how many each would leave.
private struct GroupAnswers: View {
    @Bindable var model: BrowseModel
    let facets: Facets
    let key: FilterGroupKey
    @Environment(LanguageSettings.self) private var l

    var body: some View {
        let words = FilterWords(l: l, fields: model.pageFields)
        let counts = model.counts.of(key, bands: facets.priceBands)
        VStack(alignment: .leading, spacing: 0) {
            switch key {
            case .offers: offers(words, counts)
            case .brand: choices(words, counts, facets.brands, $model.filters.brands)
            case .seller: choices(words, counts, facets.sellers, $model.filters.sellers)
            case .speed: choices(words, counts, facets.speeds, $model.filters.speeds)
            case .price: price(words, counts)
            case .rating: rating(words, counts)
            case .spec(let name): spec(name, words, counts)
            case .option(let name): choices(words, counts, facets.options.first { $0.name == name }?.values ?? [], option(name))
            }
        }
        .frame(maxWidth: .infinity, alignment: .leading)
    }

    /// Each row where it can narrow the page or is ticked. On the Deals page
    /// "On offer" is the page, so it is not among them.
    @ViewBuilder
    private func offers(_ words: FilterWords, _ counts: [String: Int]) -> some View {
        let filters = model.filters
        if facets.narrows(facets.inStock) || filters.inStock {
            AnswerRow(label: words.answer(.offers, "stock"), count: counts["stock"] ?? 0, on: filters.inStock) { model.filters.inStock.toggle() }
        }
        if !model.isDealsPage, facets.narrows(facets.onOffer) || filters.onOffer {
            AnswerRow(label: words.answer(.offers, "offer"), count: counts["offer"] ?? 0, on: filters.onOffer) { model.filters.onOffer.toggle() }
        }
        if facets.narrows(facets.express) || filters.express {
            AnswerRow(label: words.answer(.offers, "express"), count: counts["express"] ?? 0, on: filters.express) { model.filters.express.toggle() }
        }
    }

    @ViewBuilder
    private func rating(_ words: FilterWords, _ counts: [String: Int]) -> some View {
        let ticked = model.filters.minRating
        let rows: [String] = starRows(ticked)
        if rows.isEmpty { nothing(l.t("browse.nothingToChoose")) }
        ForEach(rows, id: \.self) { value in
            let stars = Int(value) ?? 0
            AnswerRow(label: words.answer(.rating, value), stars: stars, count: counts[value] ?? 0, on: ticked == stars) {
                model.filters.minRating = ticked == stars ? nil : stars
            }
        }
    }

    /// The page's scores, or the one ticked where the page has none any more.
    private func starRows(_ ticked: Int?) -> [String] {
        if !facets.ratings.isEmpty { return facets.ratings.map(\.value) }
        if let ticked { return [String(ticked)] }
        return []
    }

    /// Bands cut from the page's own prices, and two boxes for a range of the
    /// shopper's own. Pressing a chosen band again takes it off.
    @ViewBuilder
    private func price(_ words: FilterWords, _ counts: [String: Int]) -> some View {
        ForEach(facets.priceBands) { band in
            let on = model.filters.minPrice == band.min && model.filters.maxPrice == band.max
            AnswerRow(label: words.band(band.min, band.max), count: counts[band.id] ?? 0, on: on) {
                model.filters.minPrice = on ? nil : band.min
                model.filters.maxPrice = on ? nil : band.max
            }
        }
        PriceRangeFields(filters: $model.filters, bounds: facets.priceBands.isEmpty ? facets.priceBounds : nil)
            .padding(.top, facets.priceBands.isEmpty ? 4 : 12)
    }

    @ViewBuilder
    private func spec(_ name: String, _ words: FilterWords, _ counts: [String: Int]) -> some View {
        let found = facets.specs.first { $0.field.key == name }
        let title = words.title(key)
        if let found, found.values.allSatisfy({ $0.count == 0 }) {
            nothing(l.t("browse.specNone", ["name": title]))
        }
        choices(words, counts, found?.values ?? [], picked(name), look: found?.field.look ?? .list)
    }

    /// A group of plain values: the page's, or the ones ticked where the page
    /// has none any more.
    @ViewBuilder
    private func choices(_ words: FilterWords, _ counts: [String: Int], _ values: [FacetValue], _ ticked: Binding<Set<String>>,
                         look: FilterTable.Field.Look = .list) -> some View {
        let drawn = values.isEmpty ? ticked.wrappedValue.sorted() : values.map(\.value)
        let field = words.field(key)
        if drawn.isEmpty {
            nothing(l.t("browse.nothingToChoose"))
        } else {
            AnswerList(
                title: words.title(key),
                answers: drawn.map { FilterAnswer(value: $0, label: words.answer(key, $0), count: counts[$0] ?? 0, swatch: field?.swatch($0)) },
                ticked: ticked, look: look
            )
        }
    }

    private func picked(_ name: String) -> Binding<Set<String>> {
        Binding(
            get: { model.filters.specs[name] ?? [] },
            set: { model.filters.specs[name] = $0.isEmpty ? nil : $0 }
        )
    }

    private func option(_ name: String) -> Binding<Set<String>> {
        Binding(
            get: { model.filters.options[name] ?? [] },
            set: { model.filters.options[name] = $0.isEmpty ? nil : $0 }
        )
    }

    /// A line saying a group has nothing to choose from, or nothing yet.
    private func nothing(_ text: String) -> some View {
        Text(text)
            .font(.inter(13))
            .foregroundStyle(Brand.muted)
            .fixedSize(horizontal: false, vertical: true)
            .padding(.top, 4)
            .padding(.bottom, 10)
    }
}

/// An answer a list draws: what it says and how many it would leave.
struct FilterAnswer: Identifiable, Hashable {
    let value: String
    let label: String
    let count: Int
    let swatch: String?
    var id: String { value }
}

/// A group's answers, laid out as they are best compared — colour dots, a
/// grid of sizes or a list. **The number beside one is what ticking it would
/// leave**, so an answer that would leave nothing is drawn faint and cannot
/// be ticked: it is still there, because "512 GB: none today" is an answer to
/// somebody looking for one. One already ticked can always be unticked. A
/// list long enough to hunt through has a box that narrows it as it is typed.
private struct AnswerList: View {
    let title: String
    let answers: [FilterAnswer]
    @Binding var ticked: Set<String>
    let look: FilterTable.Field.Look
    @State private var typed = ""
    @Environment(LanguageSettings.self) private var l

    /// Longer than this and a list has a box to find an answer by typing.
    static let searchFrom = 9

    private var matching: [FilterAnswer] {
        let term = SearchRank.fold(typed).trimmingCharacters(in: .whitespaces)
        guard !term.isEmpty else { return answers }
        return answers.filter { SearchRank.fold($0.label).contains(term) }
    }

    var body: some View {
        switch look {
        case .tiles:
            LazyVGrid(columns: [GridItem(.adaptive(minimum: tileWidth), spacing: 8)], spacing: 8) {
                ForEach(answers) { answer in
                    AnswerTile(answer: answer, on: ticked.contains(answer.value)) { toggle(answer) }
                        .accessibilityIdentifier("filter-answer-\(answer.value)")
                }
            }
            .padding(.vertical, 4)
        case .swatches:
            LazyVGrid(columns: [GridItem(.adaptive(minimum: 64), spacing: 4, alignment: .top)], spacing: 6) {
                ForEach(answers) { answer in
                    AnswerSwatch(answer: answer, on: ticked.contains(answer.value)) { toggle(answer) }
                        .accessibilityIdentifier("filter-answer-\(answer.value)")
                }
            }
        case .list:
            list
        }
    }

    /// Short sizes stand closer than the longer ones, "3 seats".
    private var tileWidth: CGFloat { answers.contains { $0.label.count > 7 } ? 82 : 66 }

    @ViewBuilder
    private var list: some View {
        let found = matching
        if answers.count >= Self.searchFrom { finder }
        ForEach(found) { answer in
            AnswerRow(label: answer.label, count: answer.count, on: ticked.contains(answer.value)) { toggle(answer) }
                .accessibilityIdentifier("filter-answer-\(answer.value)")
        }
        if found.isEmpty {
            Text(l.t("browse.findNone"))
                .font(.inter(13))
                .foregroundStyle(Brand.muted)
                .padding(.vertical, 8)
        }
    }

    private var finder: some View {
        HStack(spacing: 8) {
            Image(systemName: "magnifyingglass")
                .font(.system(size: 14, weight: .semibold))
                .foregroundStyle(Brand.muted)
                .accessibilityHidden(true)
            TextField(l.t("browse.findPlaceholder"), text: $typed)
                .font(.inter(15))
                .foregroundStyle(Brand.navy)
                .autocorrectionDisabled()
                .textInputAutocapitalization(.never)
                .submitLabel(.done)
                .accessibilityLabel(l.t("browse.findIn", ["name": title]))
        }
        .padding(.horizontal, 12)
        .frame(minHeight: 44)
        .background(RoundedRectangle(cornerRadius: 10, style: .continuous).fill(Brand.surface))
        .overlay(RoundedRectangle(cornerRadius: 10, style: .continuous).strokeBorder(Brand.line, lineWidth: 1))
        .padding(.bottom, 6)
    }

    private func toggle(_ answer: FilterAnswer) {
        ticked = ticked.symmetricDifference([answer.value])
    }
}

/// One answer in a list: its box, its words and how many it leaves.
private struct AnswerRow: View {
    let label: String
    /// The stars before a rating's words.
    var stars: Int? = nil
    let count: Int
    let on: Bool
    let act: () -> Void

    private var off: Bool { count == 0 && !on }
    private var ink: Color { off ? Brand.faint : on ? Brand.navy : Brand.body }
    private var fill: Color { on ? Brand.navyFill : off ? Brand.well : Brand.surface }
    private var edge: Color { on ? Brand.navyFill : off ? Brand.line : Brand.chevron }

    var body: some View {
        Button(action: act) {
            HStack(spacing: 11) {
                box
                if let stars { StarRow(value: Double(stars), size: 15) }
                Text(label)
                    .font(.inter(15, on ? .semibold : .regular))
                    .foregroundStyle(ink)
                    .multilineTextAlignment(.leading)
                    .fixedSize(horizontal: false, vertical: true)
                    .frame(maxWidth: .infinity, alignment: .leading)
                Text(verbatim: "\(count)")
                    .font(.inter(12))
                    .foregroundStyle(off ? Brand.faint : Brand.muted)
                    .monospacedDigit()
            }
            .padding(.vertical, 6)
            .frame(minHeight: 48)
            .contentShape(Rectangle())
        }
        .buttonStyle(.tap).pressFeels(on ? .off : .on)
        .disabled(off)
        .accessibilityLabel(Text(verbatim: "\(label), \(count)"))
        .accessibilityAddTraits(on ? .isSelected : [])
    }

    private var box: some View {
        ZStack {
            RoundedRectangle(cornerRadius: 5, style: .continuous)
                .fill(fill)
            RoundedRectangle(cornerRadius: 5, style: .continuous)
                .strokeBorder(edge, lineWidth: 1.5)
            if on {
                Image(systemName: "checkmark")
                    .font(.system(size: 11, weight: .heavy))
                    .foregroundStyle(.white)
            }
        }
        .frame(width: 21, height: 21)
        .accessibilityHidden(true)
    }
}

/// One size in a grid: "128 GB", "XL", "42".
private struct AnswerTile: View {
    let answer: FilterAnswer
    let on: Bool
    let act: () -> Void

    private var off: Bool { answer.count == 0 && !on }
    private var size: CGFloat { answer.label.count < 8 ? 14 : 13 }
    private var weight: Inter.Weight { on ? .bold : off ? .regular : .semibold }
    private var fill: Color { on ? Brand.tint : off ? Color.clear : Brand.surface }

    var body: some View {
        Button(action: act) {
            VStack(spacing: 2) {
                Text(answer.label)
                    .font(.inter(size, weight))
                    .foregroundStyle(off ? Brand.faint : Brand.navy)
                    .multilineTextAlignment(.center)
                    .lineLimit(2)
                    .minimumScaleFactor(0.85)
                Text(verbatim: "\(answer.count)")
                    .font(.inter(12))
                    .foregroundStyle(off ? Brand.faint : Brand.muted)
                    .monospacedDigit()
            }
            .padding(.horizontal, 4)
            .padding(.vertical, 6)
            .frame(maxWidth: .infinity, minHeight: 56)
            .background(RoundedRectangle(cornerRadius: 10, style: .continuous).fill(fill))
            .overlay(rim)
            .contentShape(Rectangle())
        }
        .buttonStyle(.tap).pressFeels(on ? .off : .on)
        .disabled(off)
        .accessibilityLabel(Text(verbatim: "\(answer.label), \(answer.count)"))
        .accessibilityAddTraits(on ? .isSelected : [])
    }

    /// Navy once chosen, dashed where nothing would be left.
    private var rim: some View {
        let width: CGFloat = on ? 2 : 1
        let dash: [CGFloat] = off ? [4, 3] : []
        return RoundedRectangle(cornerRadius: 10, style: .continuous)
            .strokeBorder(on ? Brand.navy : Brand.line, style: StrokeStyle(lineWidth: width, dash: dash))
    }
}

/// One colour: its dot with its name under it, a ring and a tick once chosen.
private struct AnswerSwatch: View {
    let answer: FilterAnswer
    let on: Bool
    let act: () -> Void

    private var off: Bool { answer.count == 0 && !on }
    private var ink: Color { off ? Brand.faint : on ? Brand.navy : Brand.body }

    var body: some View {
        Button(action: act) {
            VStack(spacing: 3) {
                dot
                Text(answer.label)
                    .font(.inter(12, on ? .bold : .regular))
                    .foregroundStyle(ink)
                    .multilineTextAlignment(.center)
                    .lineLimit(2)
                    .minimumScaleFactor(0.85)
                if !off {
                    Text(verbatim: "\(answer.count)")
                        .font(.inter(12))
                        .foregroundStyle(Brand.muted)
                        .monospacedDigit()
                }
            }
            .padding(.vertical, 6)
            .frame(maxWidth: .infinity, alignment: .top)
            .contentShape(Rectangle())
        }
        .buttonStyle(.tap).pressFeels(on ? .off : .on)
        .disabled(off)
        .accessibilityLabel(Text(verbatim: "\(answer.label), \(answer.count)"))
        .accessibilityAddTraits(on ? .isSelected : [])
    }

    private var dot: some View {
        SwatchDot(swatch: answer.swatch)
            .frame(width: 36, height: 36)
            .padding(4)
            .overlay { if on { Circle().strokeBorder(Brand.navy, lineWidth: 2) } }
            .opacity(off ? 0.35 : 1)
            .overlay(alignment: .topTrailing) {
                if on {
                    Image(systemName: "checkmark")
                        .font(.system(size: 8, weight: .heavy))
                        .foregroundStyle(.white)
                        .frame(width: 16, height: 16)
                        .background(Circle().fill(Brand.navyFill))
                        .overlay(Circle().strokeBorder(Brand.ground, lineWidth: 1.5))
                        .offset(x: 2, y: -2)
                }
            }
            .accessibilityHidden(true)
    }
}

/// A colour's dot: its own hex, a chequer for clear, every colour for a mix.
private struct SwatchDot: View {
    let swatch: String?

    private static let mix: [Color] = ["#d6201f", "#f2a93b", "#f4dc3f", "#3f9b52", "#2f6fd0", "#7a3fb0", "#d6201f"]
        .compactMap { WebAssets.colour($0) }

    var body: some View {
        fill
            .overlay(Circle().strokeBorder(Brand.ink.opacity(0.22), lineWidth: 1))
            .allowsHitTesting(false)
    }

    @ViewBuilder
    private var fill: some View {
        if swatch == "clear" {
            Canvas { context, size in
                context.fill(Path(CGRect(origin: .zero, size: size)), with: .color(.white))
                let side: CGFloat = 5
                let across = Int((size.width / side).rounded(.up)), down = Int((size.height / side).rounded(.up))
                for row in 0..<down {
                    for column in 0..<across where (row + column).isMultiple(of: 2) {
                        context.fill(Path(CGRect(x: CGFloat(column) * side, y: CGFloat(row) * side, width: side, height: side)),
                                     with: .color(Color(red: 213 / 255, green: 219 / 255, blue: 228 / 255)))
                    }
                }
            }
            .clipShape(Circle())
        } else if swatch == "multi" {
            Circle().fill(AngularGradient(colors: Self.mix, center: .center, startAngle: .degrees(-90), endAngle: .degrees(270)))
        } else {
            Circle().fill(WebAssets.colour(swatch) ?? Brand.line)
        }
    }
}

/// A price range of the shopper's own: a lowest and a highest typed, and
/// Apply — a range filtered as it is typed would narrow the grid to nothing
/// at the first digit. Ends given the wrong way round are swapped rather than
/// refused. In dinars throughout, what the boxes take and the shop charges.
private struct PriceRangeFields: View {
    @Binding var filters: BrowseFilters
    /// The page's cheapest and dearest, said where the page has no bands.
    let bounds: (min: Int, max: Int)?
    @State private var low = ""
    @State private var high = ""
    @Environment(LanguageSettings.self) private var l

    var body: some View {
        VStack(alignment: .leading, spacing: 10) {
            if let bounds {
                Text(FilterWords(l: l, fields: []).band(Double(bounds.min), Double(bounds.max)))
                    .font(.inter(13))
                    .foregroundStyle(Brand.muted)
            }
            HStack(spacing: 6) {
                field(l.t("browse.priceMin"), text: $low)
                Text("–").foregroundStyle(Brand.muted).accessibilityHidden(true)
                field(l.t("browse.priceMax"), text: $high)
                Button { apply() } label: {
                    Text(l.t("browse.priceApply"))
                        .font(.inter(13, .bold))
                        .foregroundStyle(Brand.navy)
                        .fixedSize()
                        .padding(.horizontal, 10)
                        .frame(minHeight: 44)
                        .background(RoundedRectangle(cornerRadius: 10, style: .continuous).fill(Brand.surface))
                        .overlay(RoundedRectangle(cornerRadius: 10, style: .continuous).strokeBorder(Brand.navy, lineWidth: 1))
                        .contentShape(Rectangle())
                }
                .buttonStyle(.tap).pressFeels(.land)
            }
        }
        .onAppear { fill() }
        // A band pressed over the boxes is what they hold.
        .onChange(of: filters.minPrice) { fill() }
        .onChange(of: filters.maxPrice) { fill() }
    }

    private func fill() {
        low = filters.minPrice.map(UnitWording.number) ?? ""
        high = filters.maxPrice.map(UnitWording.number) ?? ""
    }

    private func field(_ label: String, text: Binding<String>) -> some View {
        TextField(label, text: text)
            .keyboardType(.decimalPad)
            .font(.inter(15))
            .foregroundStyle(Brand.navy)
            .padding(.horizontal, 8)
            .frame(minHeight: 44)
            .background(RoundedRectangle(cornerRadius: 10, style: .continuous).fill(Brand.surface))
            .overlay(RoundedRectangle(cornerRadius: 10, style: .continuous).strokeBorder(Brand.line, lineWidth: 1))
            .accessibilityLabel(label)
    }

    private func apply() {
        func read(_ text: String) -> Double? {
            let value = Double(PhoneNumber.foldDigits(text).trimmingCharacters(in: .whitespaces).replacingOccurrences(of: "٫", with: "."))
            guard let value, value.isFinite, value >= 0 else { return nil }
            return value
        }
        var min = read(low)
        var max = read(high)
        if let lower = min, let upper = max, lower > upper { (min, max) = (upper, lower) }
        filters.minPrice = min
        filters.maxPrice = max
        Haptics.play(.on)
    }
}
