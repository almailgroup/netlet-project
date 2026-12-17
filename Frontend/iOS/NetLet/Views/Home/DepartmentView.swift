import SwiftUI

/// A department's shelf — or the whole catalogue, or a view of it: what is
/// on offer, what is new, one brand. The web's `/category/<slug>`.
struct DepartmentView: View {
    let slug: String?
    var view: ShelfView = .all
    /// One of the department's subcategories to open on, the web's `?sub=`.
    var sub: String? = nil
    /// An occasion's shelf, the web's `?occasion=`: the products the stores tagged for it.
    var occasion: String? = nil
    /// A tab's first screen — the Deals tab's — with no way back to draw.
    var root = false
    @Environment(AppModel.self) private var app

    var body: some View {
        ModelHost(make: { BrowseModel(source: .shelf(slug: slug, view: view), catalog: app.services.catalog, sub: sub, occasion: occasion) }) { model in
            BrowsePage(model: model, root: root)
        }
    }
}

/// A search's results, the web's `/search?q=`: the same page as a department,
/// over what the server's search found in the whole catalogue.
struct SearchResultsView: View {
    let query: String
    /// One department to search within, or nil for the whole shop.
    var department: String? = nil
    @Environment(AppModel.self) private var app

    var body: some View {
        ModelHost(make: { BrowseModel(source: .search(query, department: department), catalog: app.services.catalog) }) { model in
            BrowsePage(model: model)
        }
    }
}

/// The Deals page's shelves, after the owner's picture: what is on offer, a
/// shelf per kind of thing (`DealShelves`), each its name, View all — that
/// kind's department narrowed to it and to what is on offer — and a sideways
/// row of cards (`ProductRail`). The web's `DealShelves`.
private struct DealShelvesView: View {
    let shelves: [DealShelves.Shelf]
    @Environment(AppModel.self) private var app
    @Environment(LanguageSettings.self) private var l

    var body: some View {
        VStack(alignment: .leading, spacing: 0) {
            ForEach(Array(shelves.enumerated()), id: \.element.id) { index, shelf in
                ProductRail(title: title(shelf), products: shelf.products, viewAll: viewAll(shelf))
                    // Rising in under the Deals tab's burst, one after another.
                    .modifier(DealRise(order: min(index, 5)))
            }
        }
        // The rails carry their own side room; the page's is given back.
        .padding(.horizontal, -16)
        .padding(.top, -24)
    }

    private func title(_ shelf: DealShelves.Shelf) -> String {
        let department = ReferenceData.shared.shopDepartment(slug: shelf.department)
        if let department, let kind = department.sub(shelf.subcategory) { return kind.shown(l.current) }
        if let department { return l.t(department.label) }
        return l.t("browse.moreDeals")
    }

    private func viewAll(_ shelf: DealShelves.Shelf) -> (() -> Void)? {
        guard let slug = shelf.department else { return nil }
        return { app.push(.dealsIn(department: slug, sub: shelf.subcategory)) }
    }
}

/// Which sheet the page has open: every filter, one group of them, or the sort.
private enum BrowseSheet: Identifiable {
    case filters(FilterGroupKey?)
    case sort

    var id: String {
        switch self {
        case .filters(let group): return "filters:" + (group?.id ?? "all")
        case .sort: return "sort"
        }
    }
}

/// The page both draw: where it sits, its name with how many products under
/// it, the subcategories, a row of filter chips, the stores that sell what it
/// holds ("Shop by store"), the chips of what is ticked, and the grid — with a
/// navy Sort | Filter pill at the end of the count's line. Each chip opens its
/// own group. The pill is at the top of the page, on the owner's word ("move
/// the sort and filter option to the top, not here at the bottom"): it floated
/// over the tab bar, where it covered the grid's foot and folded the
/// assistant to its mark.
private struct BrowsePage: View {
    @Bindable var model: BrowseModel
    var root = false
    @State private var sheet: BrowseSheet?
    /// The products fade in as they arrive after the outline (`Arrival`).
    @State private var arrival = Arrival()
    /// The subcategory pictures an administrator kept (`subcategoryPictures.list`),
    /// by `department/slug`; a chip with none draws its own file.
    @State private var keptPictures: [String: String] = [:]
    @Environment(AppModel.self) private var app
    @Environment(LanguageSettings.self) private var l
    @Environment(\.accessibilityReduceMotion) private var still

    var body: some View {
        // The Deals page searches its own deals, on the owner's word
        // ("the search bar should only search for what's in the specific page").
        ShopPage(root: root, logo: false, refresh: { await model.load(language: l.current) }, assistant: true, searchTerm: model.searchTerm,
                 pageSearch: pageSearch, viewSource: model.searchTerm == nil ? "browse" : "search") {
            VStack(alignment: .leading, spacing: 0) {
                // One of NetLet's occasions with a picture opens on it, over its name.
                if model.query == nil, let banner = model.curatedOccasion?.imageUrl {
                    OccasionBanner(reference: banner)
                        .padding(.bottom, 16)
                        .accessibilityHidden(true)
                }
                Text(title)
                    .pageTitle()
                    .fixedSize(horizontal: false, vertical: true)
                    // What the UI tests read the page by.
                    .accessibilityIdentifier("page-title")
                // The count, with Sort | Filter at the end of its line — or
                // under it, where a long count leaves the pill no room.
                ViewThatFits(in: .horizontal) {
                    HStack(alignment: .center, spacing: 12) {
                        countText
                        Spacer(minLength: 0)
                        sortFilterPill
                    }
                    VStack(alignment: .leading, spacing: 10) {
                        countText
                        sortFilterPill
                    }
                }
                .padding(.top, 8)
                if model.isRefurbished {
                    RefurbishedNote(text: l.t("refurbished.note"))
                        .padding(.top, 14)
                    refurbishedDepartments
                }
                subcategoryRow
                filterChips
                // The stores that sell it, over the products, on the owner's word.
                StoresSellingRow(stores: model.stores)
                    .padding(.top, 20)
                chips
                    .padding(.top, 12)
                results
                    .padding(.top, 16)
            }
            .padding(.horizontal, 16)
            .padding(.top, 24)
            .padding(.bottom, 48)
            .frame(maxWidth: .infinity, alignment: .leading)
            .notesArrival(waiting: model.products.isWaiting, into: $arrival)
        }
        .sheet(item: $sheet) { open in
            Group {
                switch open {
                case .filters(let group):
                    FilterSheet(model: model, only: group)
                        .presentationDetents(group == nil ? [.large] : [.medium, .large])
                case .sort:
                    SortSheet(model: model)
                        .presentationDetents([.medium])
                }
            }
            .environment(\.layoutDirection, l.layoutDirection)
            .buttonStyle(HapticDefaultStyle())
            .presentationDragIndicator(.visible)
        }
        .task(id: l.current) { await model.load(language: l.current) }
        .task(id: "\(l.current.rawValue)|\(model.filters.sub ?? "")") { await model.loadStores(language: l.current) }
        .task(id: model.department?.slug) {
            guard model.department != nil, keptPictures.isEmpty,
                  let kept = try? await app.services.api.call(API.subcategoryPictures) else { return }
            keptPictures = kept
        }
        .onAppear {
            // A screenshot's sheet (`browseSheet:` in `AppModel.openScreen`).
            guard let start = app.browseSheetStart else { return }
            app.browseSheetStart = nil
            sheet = start == "sort" ? .sort : .filters(start == "all" ? nil : FilterGroupKey(id: start))
        }
    }

    // MARK: Words

    private var departmentName: String {
        model.department.map { l.t($0.label) } ?? l.t("browse.allProducts")
    }

    /// The subcategory the page is narrowed to, by its department.
    private var activeSub: Department.Subcategory? {
        model.query == nil ? model.department?.sub(model.filters.sub) : nil
    }

    /// The Deals page and the refurbished section each search themselves.
    private var pageSearch: PageSearch? {
        if model.isDealsPage { return PageSearch(text: $model.pageTerm, placeholder: "search.inDeals") }
        if model.isRefurbished { return PageSearch(text: $model.pageTerm, placeholder: "search.inRefurbished") }
        return nil
    }

    private var title: String {
        if let query = model.query { return l.t("browse.searchTitle", ["query": query]) }
        if model.isRefurbished {
            if let activeSub { return l.t("refurbished.inDepartment", ["name": activeSub.shown(l.current)]) }
            return model.department.map { l.t("refurbished.inDepartment", ["name": l.t($0.label)]) } ?? l.t("refurbished.title")
        }
        if model.query == nil, let curated = model.curatedOccasion { return curated.name(l.current) }
        if let occasion = model.activeOccasion { return l.t(occasion.label) }
        if let activeSub { return activeSub.shown(l.current) }
        if model.isDealsPage { return l.t("nav.deals") }
        guard model.department == nil, case .shelf(_, let view) = model.source else { return departmentName }
        // The view's own name while it is exactly that view and nothing more.
        switch view {
        case .newest where model.filters.activeCount == 0 && model.sort == .newest: return l.t("footer.newArrivals")
        case .brand(let name) where model.filters.activeCount == 1 && model.filters.brands == [name]: return name
        default: return departmentName
        }
    }

    private var countLine: String {
        guard model.products.value != nil else { return " " }
        let term = model.pageTerm.trimmingCharacters(in: .whitespacesAndNewlines)
        if model.isDealsPage, !term.isEmpty {
            return l.t("deals.searchShown", ["term": "\u{2068}\(term)\u{2069}", "count": "\(model.shown.count)"])
        }
        if model.isRefurbished, !term.isEmpty {
            return l.t("refurbished.searchShown", ["term": "\u{2068}\(term)\u{2069}", "count": "\(model.shown.count)"])
        }
        // A full shelf says which hundred it is, the website's rule.
        let whole = model.query == nil && !model.isDealsPage && !model.isRefurbished && model.filters.activeCount == 0
            && model.filters.sub == nil && model.filters.occasion == nil && term.isEmpty
        switch ShelfCount.line(shown: model.shown.count, whole: whole, department: model.department?.slug, totals: app.shelf.counts) {
        case .newestOf(let count, let total): return l.t("browse.countNewestOf", ["count": "\(count)", "total": "\(total)"])
        case .newest(let count): return l.t("browse.countNewest", ["count": "\(count)"])
        case .plain(let count): return l.productCount(count)
        }
    }

    private var filtersLabel: String {
        let count = model.shownFilters.activeCount
        return count > 0 ? l.t("browse.filtersWithCount", ["count": "\(count)"]) : l.t("browse.filters")
    }

    // MARK: Sort and filter

    /// The two rows of chips under the title, on the owner's word ("compact,
    /// in one line, where you can scroll through them horizontally. And
    /// there should be 3 options below them. Store, Brand and price. And in
    /// any subcategory, it must show filter options specific to that
    /// category only"): above, a subcategory's own filters or elsewhere the
    /// other groups, compact in one sideways line (a department's
    /// subcategories are its row, `subcategoryRow`); below, always Store,
    /// Brand and Price, three equal chips — `FilterGroups.rows`.
    @ViewBuilder
    private var filterChips: some View {
        let groups = FilterGroups.of(model.facets, model.shownFilters)
        let page: FilterGroups.Page = !model.pageFields.isEmpty ? .subcategory
            : (model.query == nil && model.filters.sub == nil && !(model.department?.subs ?? []).isEmpty && !model.isRefurbished) ? .department : .other
        let rows = FilterGroups.rows(groups, model.shownFilters, page: page)
        VStack(alignment: .leading, spacing: 0) {
            if !rows.top.isEmpty {
                StartingRow(first: rows.top.first?.id, ids: rows.top.map(\.id)) {
                    GlassGroup {
                        HStack(spacing: 8) {
                            ForEach(rows.top) { group in topChip(group).id(group.id) }
                        }
                    }
                    .padding(.horizontal, 16)
                    .padding(.vertical, 2)
                }
                .glassRow()
                .padding(.horizontal, -16)
                .accessibilityElement(children: .contain)
                .accessibilityLabel(page == .subcategory ? l.t("browse.subFilters", ["name": title]) : l.t("browse.moreFilters"))
            }
            GlassGroup {
                HStack(spacing: 8) {
                    ForEach(rows.main) { group in mainChip(group) }
                }
            }
            .padding(.vertical, 2)
            .accessibilityElement(children: .contain)
            .accessibilityLabel(l.t("browse.filterBy"))
        }
        .padding(.top, 9)
    }

    /// A chip of the row above: compact, its name, how many are ticked and a
    /// chevron, opening its own group.
    private func topChip(_ group: FilterGroups.Group) -> some View {
        let on = group.active > 0
        let name = group.key.chipLabel(l, fields: model.pageFields)
        return Button {
            sheet = .filters(group.key)
        } label: {
            HStack(spacing: 6) {
                Text(name).lineLimit(1)
                if on { countDot(group.active) }
                Image(systemName: "chevron.down")
                    .font(.system(size: 10, weight: .bold))
                    .foregroundStyle(Brand.muted)
                    .accessibilityHidden(true)
            }
            .font(.inter(13, on ? .bold : .semibold))
            .foregroundStyle(Brand.navy)
            .padding(.leading, 12)
            .padding(.trailing, 10)
            .frame(minHeight: 34)
            .liquidGlass(.clear)
            .overlay(Capsule().strokeBorder(Brand.navy, lineWidth: 1.5).opacity(on ? 1 : 0))
            // Drawn 34 points tall, it answers a thumb over 44.
            .padding(.vertical, 5)
            .contentShape(Rectangle())
        }
        .buttonStyle(SpringPressStyle(cornerRadius: 17))
        .accessibilityLabel(on ? "\(name), \(group.active)" : name)
        .accessibilityIdentifier("filter-chip-\(group.key.id)")
    }

    /// Store, Brand or Price: a third of the row each, its picture where the
    /// row has room for it.
    private func mainChip(_ group: FilterGroups.Group) -> some View {
        let on = group.active > 0
        let name = group.key.chipLabel(l, fields: model.pageFields)
        return Button {
            sheet = .filters(group.key)
        } label: {
            ViewThatFits(in: .horizontal) {
                mainChipFace(group, name: name, icon: true)
                mainChipFace(group, name: name, icon: false)
            }
            .font(.inter(13, on ? .bold : .semibold))
            .foregroundStyle(Brand.navy)
            .padding(.horizontal, 10)
            .frame(maxWidth: .infinity, minHeight: 36)
            .liquidGlass(.clear)
            .overlay(Capsule().strokeBorder(Brand.navy, lineWidth: 1.5).opacity(on ? 1 : 0))
            .padding(.vertical, 4)
            .contentShape(Rectangle())
        }
        .buttonStyle(SpringPressStyle(cornerRadius: 18))
        .frame(maxWidth: .infinity)
        .accessibilityLabel(on ? "\(name), \(group.active)" : name)
        .accessibilityIdentifier("filter-chip-\(group.key.id)")
    }

    /// What a main chip says: its picture where the row has room, its name,
    /// and how many are ticked or a chevron.
    private func mainChipFace(_ group: FilterGroups.Group, name: String, icon: Bool) -> some View {
        HStack(spacing: 6) {
            if icon {
                Image(systemName: group.key.symbol)
                    .font(.system(size: 13, weight: .semibold))
                    .accessibilityHidden(true)
            }
            Text(name).lineLimit(1)
            if group.active > 0 {
                countDot(group.active)
            } else {
                Image(systemName: "chevron.down")
                    .font(.system(size: 10, weight: .bold))
                    .foregroundStyle(Brand.muted)
                    .accessibilityHidden(true)
            }
        }
    }

    private func countDot(_ count: Int) -> some View {
        Text("\(count)")
            .font(.inter(11, .bold))
            .foregroundStyle(.white)
            .padding(.horizontal, 5)
            .frame(minWidth: 18, minHeight: 18)
            .background(Capsule().fill(Brand.navyFill))
    }

    private var countText: some View {
        Text(countLine)
            .font(.inter(15))
            .foregroundStyle(Brand.body)
            .fixedSize(horizontal: false, vertical: true)
            .accessibilityAddTraits(.updatesFrequently)
    }

    /// Sort and Filter, one navy pill at the top of the page, with a dot on
    /// Filter while anything is ticked.
    private var sortFilterPill: some View {
        HStack(spacing: 0) {
            Button {
                sheet = .sort
            } label: {
                HStack(spacing: 6) {
                    Text(l.t("browse.sort"))
                    Image(systemName: "arrow.up.arrow.down").font(.system(size: 13, weight: .bold))
                }
                .padding(.leading, 16)
                .padding(.trailing, 14)
                .frame(maxHeight: .infinity)
                .contentShape(Rectangle())
            }
            .accessibilityLabel(l.t("browse.sortBy") + ": " + l.t(model.sort.labelKey))
            Rectangle()
                .fill(Color.white.opacity(0.3))
                .frame(width: 1, height: 24)
                .accessibilityHidden(true)
            Button {
                sheet = .filters(nil)
            } label: {
                HStack(spacing: 6) {
                    Text(l.t("browse.filter"))
                    Image(systemName: "line.3.horizontal.decrease").font(.system(size: 13, weight: .bold))
                }
                .padding(.leading, 14)
                .padding(.trailing, 16)
                .frame(maxHeight: .infinity)
                .overlay(alignment: .topTrailing) {
                    if model.shownFilters.activeCount > 0 {
                        NoticeDot()
                            .padding(.top, 7)
                            .padding(.trailing, 10)
                            .transition(.scale.combined(with: .opacity))
                    }
                }
                .contentShape(Rectangle())
            }
            .accessibilityLabel(filtersLabel)
        }
        .font(.inter(14, .bold))
        .foregroundStyle(.white)
        .frame(height: 44)
        .fixedSize(horizontal: true, vertical: false)
        // Navy Liquid Glass, as every main action wears it.
        .liquidGlass(.navy)
        .buttonStyle(.tap)
        .animation(still ? nil : .spring(response: 0.3, dampingFraction: 0.7), value: model.shownFilters.activeCount > 0)
        .accessibilityElement(children: .contain)
        .accessibilityIdentifier("sort-filter")
    }

    // MARK: What is ticked

    private struct Chip: Identifiable {
        let id: String
        let label: String
        let remove: (inout BrowseFilters) -> Void
    }

    private var activeChips: [Chip] {
        let filters = model.shownFilters
        var chips: [Chip] = []
        if filters.inStock { chips.append(Chip(id: "stock", label: l.t("browse.inStock")) { $0.inStock = false }) }
        if filters.onOffer { chips.append(Chip(id: "offer", label: l.t("browse.onOffer")) { $0.onOffer = false }) }
        if filters.express { chips.append(Chip(id: "express", label: l.t("browse.expressOnly")) { $0.express = false }) }
        for brand in filters.brands.sorted() {
            chips.append(Chip(id: "brand:" + brand, label: brand) { $0.brands.remove(brand) })
        }
        for seller in filters.sellers.sorted() {
            chips.append(Chip(id: "seller:" + seller, label: seller) { $0.sellers.remove(seller) })
        }
        for speed in Facets.speedOrder where filters.speeds.contains(speed) {
            chips.append(Chip(id: "speed:" + speed, label: l.t("speed.\(speed)")) { $0.speeds.remove(speed) })
        }
        if filters.minPrice != nil || filters.maxPrice != nil {
            chips.append(Chip(id: "price", label: priceLabel(filters)) {
                $0.minPrice = nil
                $0.maxPrice = nil
            })
        }
        for (name, values) in filters.options.sorted(by: { $0.key < $1.key }) {
            for value in values.sorted() {
                chips.append(Chip(id: "option:\(name):\(value)", label: value) { $0.options[name]?.remove(value) })
            }
        }
        for (key, values) in filters.specs.sorted(by: { $0.key < $1.key }) {
            let field = model.pageFields.first { $0.key == key }
            for value in values.sorted() {
                let label = field.map { "\($0.shown(l.current)): \(SpecShown.value($0, value, l.current))" } ?? value
                chips.append(Chip(id: "spec:\(key):\(value)", label: label) { $0.specs[key]?.remove(value) })
            }
        }
        if let stars = filters.minRating {
            chips.append(Chip(id: "rating", label: l.t("browse.ratingAndUp", ["stars": "\(stars)"])) { $0.minRating = nil })
        }
        return chips
    }

    /// "5 – 20", "From 5" or "Up to 20", the web's chip.
    private func priceLabel(_ filters: BrowseFilters) -> String {
        let low = filters.minPrice.map(UnitWording.number)
        let high = filters.maxPrice.map(UnitWording.number)
        if let low, let high { return "\(low) – \(high)" }
        if let low { return l.t("browse.priceFrom", ["min": low]) }
        return l.t("browse.priceUpTo", ["max": high ?? "0"])
    }

    /// The refurbished section's departments, each opening that department of
    /// it — chips from the server's own count, "All" first, like the web's.
    @ViewBuilder
    private var refurbishedDepartments: some View {
        let counts = model.refurbishedSummary.departments
        let departments = ReferenceData.shared.shopDepartments.filter { (counts[$0.slug] ?? 0) > 0 || $0.slug == model.department?.slug }
        if !departments.isEmpty {
            ScrollView(.horizontal, showsIndicators: false) {
                GlassGroup {
                    HStack(spacing: 8) {
                        refurbishedChip(title: l.t("categories.allSub"), count: model.refurbishedSummary.total, slug: nil)
                        ForEach(departments, id: \.slug) { department in
                            refurbishedChip(title: l.t(department.label), count: counts[department.slug] ?? 0, slug: department.slug)
                        }
                    }
                }
                .padding(.horizontal, 16)
                .padding(.vertical, 2)
            }
            .glassRow()
            .padding(.horizontal, -16)
            .padding(.top, 14)
            .accessibilityElement(children: .contain)
            .accessibilityLabel(l.t("refurbished.departments"))
        }
    }

    private func refurbishedChip(title: String, count: Int, slug: String?) -> some View {
        let here = model.department?.slug == slug
        return Button {
            guard !here else { return }
            app.push(.refurbished(department: slug))
        } label: {
            HStack(spacing: 6) {
                Text(title).lineLimit(1)
                Text("\(count)").foregroundStyle(here ? Color.white.opacity(0.8) : Brand.muted)
            }
            .font(.inter(14, .semibold))
            .foregroundStyle(here ? Color.white : Brand.navy)
            .padding(.horizontal, 16)
            .frame(minHeight: 40)
            .glassChip(chosen: here)
        }
        .buttonStyle(.tap)
        .accessibilityAddTraits(here ? .isSelected : [])
    }

    /// The department's subcategories, on the owner's word — the web's chips
    /// under the title: those with something on this shelf and the one the
    /// page is narrowed to; a press narrows it and "All" widens it again.
    @ViewBuilder
    private var subcategoryRow: some View {
        let counts = model.subcategoryCounts
        // On a subcategory's own page its row is its own filters (`filterChips`).
        let subs = (model.query == nil && (model.filters.sub == nil || model.isRefurbished) ? model.department?.subs ?? [] : [])
            .filter { (counts[$0.slug] ?? 0) > 0 || $0.slug == model.filters.sub }
        if !subs.isEmpty {
            StartingRow(first: "all", ids: ["all"] + subs.map(\.slug)) {
                GlassGroup {
                    HStack(spacing: 8) {
                        subChip(title: l.t("categories.allSub"), count: model.products.value?.count ?? 0, slug: nil) {
                            if let department = model.department?.slug { DepartmentArt(slug: department).padding(2) }
                        }
                        .id("all")
                        ForEach(subs) { entry in
                            subChip(title: entry.shown(l.current), count: counts[entry.slug] ?? 0, slug: entry.slug) {
                                chipPicture(entry)
                            }
                            .id(entry.slug)
                        }
                    }
                }
                .padding(.horizontal, 16)
                .padding(.vertical, 2)
            }
            .glassRow()
            .padding(.horizontal, -16)
            .padding(.top, 9)
            .accessibilityElement(children: .contain)
            .accessibilityLabel(l.t("categories.subcategories"))
        }
    }

    /// A subcategory's picture at its chip's start: the one kept from the
    /// portal, else its own file (`WebAssets.subcategory`), else its symbol.
    @ViewBuilder
    private func chipPicture(_ entry: Department.Subcategory) -> some View {
        let department = model.department?.slug ?? ""
        if let kept = keptPictures["\(department)/\(entry.slug)"] {
            RemoteImage(reference: kept, contentMode: .fit).padding(2)
        } else if let art = WebAssets.subcategory(department, entry.slug) {
            Image(uiImage: art).resizable().scaledToFit().padding(2)
        } else {
            Image(systemName: entry.symbol)
                .font(.system(size: 13, weight: .regular))
                .foregroundStyle(Brand.body)
        }
    }

    /// A subcategory, compact (on the owner's word: "compact, in one line,
    /// where you can scroll through them"), led by its picture (on the
    /// owner's word: "icons shown in the subcategories at the top"; All, the
    /// department's own): a press opens it as a page of its own, with its own
    /// filters, and Back comes back to the department.
    private func subChip<Picture: View>(title: String, count: Int, slug: String?, @ViewBuilder picture: () -> Picture) -> some View {
        let pressed = model.filters.sub == slug
        return Button {
            guard !pressed else { return }
            if model.isRefurbished || slug == nil {
                withAnimation(still ? nil : .snappy(duration: 0.2)) { model.filters.sub = slug }
            } else if let department = model.department?.slug, let slug {
                app.push(.subcategory(department: department, sub: slug))
            }
        } label: {
            HStack(spacing: 6) {
                picture()
                    .frame(width: 26, height: 26)
                    .background(Circle().fill(Brand.photoFrame))
                    .clipShape(Circle())
                    .overlay(Circle().strokeBorder(Brand.cardLine, lineWidth: 1))
                    .accessibilityHidden(true)
                Text(title).lineLimit(1)
                Text("\(count)").foregroundStyle(pressed ? Color.white.opacity(0.8) : Brand.muted)
            }
            .font(.inter(13, .semibold))
            .foregroundStyle(pressed ? Color.white : Brand.navy)
            .padding(.leading, 4)
            .padding(.trailing, 12)
            .frame(minHeight: 34)
            .glassChip(chosen: pressed)
            // Drawn 34 points tall, it answers a thumb over 44.
            .padding(.vertical, 5)
            .contentShape(Rectangle())
        }
        .buttonStyle(.tap)
        .accessibilityAddTraits(pressed ? .isSelected : [])
    }

    @ViewBuilder
    private var chips: some View {
        let ticked = activeChips
        if !ticked.isEmpty {
            FlowLayout(spacing: 8) {
                ForEach(ticked) { chip in
                    Button {
                        chip.remove(&model.filters)
                    } label: {
                        HStack(spacing: 6) {
                            Text(chip.label).lineLimit(1)
                            Image(systemName: "xmark").font(.system(size: 10, weight: .bold))
                        }
                        .font(.inter(13, .bold))
                        .foregroundStyle(Brand.navy)
                        .padding(.horizontal, 12)
                        .frame(minHeight: 36)
                        .background(Capsule().fill(Brand.tint))
                    }
                    .buttonStyle(.tap)
                    .accessibilityLabel(l.t("browse.remove", ["name": chip.label]))
                }
                Button(l.t("browse.clearAll")) { model.clearFilters() }
                    .font(.inter(13, .bold))
                    .foregroundStyle(Brand.accentInk)
                    .frame(minHeight: 36)
            }
        }
    }

    // MARK: The grid

    @ViewBuilder
    private var results: some View {
        switch model.products {
        case .idle, .loading:
            GridSkeleton()
        case .failed(let error):
            ErrorStateView(error: error) { await model.load(language: l.current) }
        case .loaded:
            arrived
        }
    }

    /// The grid and what leads it, once the products are in: one block, so
    /// it fades in together as it arrives after the outline.
    private var arrived: some View {
        VStack(alignment: .leading, spacing: 0) {
            let shown = model.shown
            if let corrected = model.correctedTo, !corrected.isEmpty, !shown.isEmpty {
                Text(l.t("browse.showingFor", ["term": corrected]))
                    .font(.inter(14))
                    .foregroundStyle(Brand.body)
                    .padding(.bottom, 12)
            }
            // Paid placements for this department: a strip of their own above
            // the grid, so the grid stays in the order the shopper chose.
            if case .shelf(let slug?, .all) = model.source, model.query == nil {
                SponsoredShelf(slot: "department", departmentSlug: slug)
            }
            if shown.isEmpty {
                empty
            } else if model.isDealsPage, SearchRank.queryWords(model.pageTerm).isEmpty {
                // Searched, the deals that answer are one grid, as on the web.
                DealShelvesView(shelves: DealShelves.of(shown, deepestFirst: model.sort == .relevance))
            } else {
                ProductGrid(products: shown)
            }
        }
        .arrives(arrival.fades())
    }

    @ViewBuilder
    private var empty: some View {
        let term = model.pageTerm.trimmingCharacters(in: .whitespacesAndNewlines)
        if model.isRefurbished, !term.isEmpty, model.shownFilters.activeCount == 0 {
            PageSearchMissed(term: term)
        } else if model.isRefurbished, model.shownFilters.activeCount == 0 {
            // Nothing refurbished yet: the section is not a filter the shopper set.
            EmptyStateView(systemImage: "arrow.3.trianglepath",
                           title: model.department.map { l.t("refurbished.emptyIn", ["name": l.t($0.label)]) } ?? l.t("refurbished.empty"),
                           note: l.t("refurbished.emptyNote"), actionTitle: l.t("refurbished.shopNew")) {
                app.push(.department(slug: model.department?.slug))
            }
        } else if model.isDealsPage, !term.isEmpty, model.shownFilters.activeCount == 0 {
            // The Deals page's own search found nothing on it.
            PageSearchMissed(term: term)
        } else if model.isDealsPage, model.shownFilters.activeCount == 0 {
            // The Deals tab with nothing on offer: not a filter the shopper set.
            EmptyStateView(systemImage: "tag", title: l.t("browse.noDeals"), note: l.t("browse.noDealsNote"), actionTitle: l.t("browse.browseEverything")) {
                app.push(.department(slug: nil))
            }
        } else if model.shownFilters.activeCount > 0 {
            EmptyStateView(systemImage: "line.3.horizontal.decrease.circle", title: l.t("browse.empty"), note: l.t("browse.emptyNote"), actionTitle: l.t("browse.clearAll")) {
                model.clearFilters()
            }
        } else if let query = model.query {
            EmptyStateView(systemImage: "magnifyingglass", title: l.t("browse.noneFor", ["term": query]), note: l.t("browse.emptySearchNote"))
        } else {
            EmptyStateView(systemImage: "shippingbox", title: l.t("browse.emptyCategory"), note: l.t("browse.emptyCategoryNote"), actionTitle: model.department == nil ? nil : l.t("nav.allDepartments")) {
                app.push(.department(slug: nil))
            }
        }
    }
}

extension FilterGroupKey {
    /// What its chip says — short where the group's own name is long; a
    /// subcategory's own row by its name in the page's language.
    @MainActor
    func chipLabel(_ l: LanguageSettings, fields: [ListingRules.Field] = []) -> String {
        switch self {
        case .offers: return l.t("browse.chipOffers")
        case .brand: return l.t("browse.chipBrand")
        case .price: return l.t("browse.price")
        case .rating: return l.t("browse.chipRating")
        case .seller: return l.t("browse.seller")
        case .speed: return l.t("browse.deliverySpeed")
        case .spec(let key): return fields.first { $0.key == key }?.shown(l.current) ?? key
        case .option(let name): return name
        }
    }

    /// Its full name, over its sheet and its part of every filter's sheet.
    @MainActor
    func title(_ l: LanguageSettings, fields: [ListingRules.Field] = []) -> String {
        switch self {
        case .offers: return l.t("browse.offers")
        case .rating: return l.t("browse.rating")
        case .brand: return l.t("browse.brand")
        default: return chipLabel(l, fields: fields)
        }
    }

    /// Its picture on the chip, after the owner's reference.
    var symbol: String {
        switch self {
        case .offers: return "percent"
        case .brand: return "tag"
        case .price: return "banknote"
        case .rating: return "star"
        case .seller: return "storefront"
        case .speed: return "box.truck"
        case .spec, .option: return "slider.horizontal.3"
        }
    }
}

/// A row's value as a page prints it — one of its answers in the page's
/// language, and its unit after a number (the web's `specShown`).
enum SpecShown {
    @MainActor
    static func value(_ field: ListingRules.Field, _ value: String, _ language: Language) -> String {
        let shown = field.shownOption(value, language)
        guard let unit = field.unit, value.last?.isNumber == true else { return shown }
        return "\(shown) \(unit)"
    }
}

/// The close button a browse sheet carries at its top end.
private struct SheetClose: View {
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

/// The orders a shelf can be put in, the chosen one ticked; a press puts it
/// in that order and puts the sheet away.
private struct SortSheet: View {
    @Bindable var model: BrowseModel
    @Environment(\.dismiss) private var dismiss
    @Environment(LanguageSettings.self) private var l

    var body: some View {
        VStack(spacing: 0) {
            HStack(spacing: 12) {
                Text(l.t("browse.sortBy"))
                    .font(.inter(17, .heavy))
                    .foregroundStyle(Brand.navy)
                    .accessibilityAddTraits(.isHeader)
                Spacer()
                SheetClose(label: l.t("common.close"))
            }
            .padding(.horizontal, 20)
            .padding(.top, 12)
            .padding(.bottom, 8)
            Divider()
            ScrollView {
                VStack(spacing: 0) {
                    ForEach(ProductSort.allCases) { sort in
                        let chosen = model.sort == sort
                        Button {
                            model.sort = sort
                            dismiss()
                        } label: {
                            HStack(spacing: 12) {
                                Text(l.t(sort.labelKey))
                                    .font(.inter(16, chosen ? .bold : .medium))
                                    .foregroundStyle(Brand.navy)
                                    .frame(maxWidth: .infinity, alignment: .leading)
                                if chosen {
                                    Image(systemName: "checkmark")
                                        .font(.system(size: 16, weight: .bold))
                                        .foregroundStyle(Brand.navy)
                                        .accessibilityHidden(true)
                                }
                            }
                            .padding(.horizontal, 20)
                            .frame(minHeight: 52)
                            .contentShape(Rectangle())
                        }
                        .buttonStyle(.tap)
                        .accessibilityAddTraits(chosen ? .isSelected : [])
                    }
                }
                .padding(.vertical, 8)
            }
        }
        .background(Brand.ground.ignoresSafeArea())
    }
}

/// The phone's filters: every group that can narrow this shelf, or — opened
/// from a chip — that one group alone, under its own name; a Clear for what
/// it shows, and a button saying how many results are left.
private struct FilterSheet: View {
    @Bindable var model: BrowseModel
    /// One group alone, from its chip; nil for every filter.
    var only: FilterGroupKey?
    @Environment(\.dismiss) private var dismiss
    @Environment(LanguageSettings.self) private var l

    var body: some View {
        let facets = model.facets
        let groups = FilterGroups.of(facets, model.shownFilters)
        let shown = Self.shown(groups, only: only)
        let ticked = shown.reduce(0) { $0 + $1.active }
        VStack(spacing: 0) {
            HStack(spacing: 12) {
                Text(only?.title(l, fields: model.pageFields) ?? l.t("browse.filters"))
                    .font(.inter(17, .heavy))
                    .foregroundStyle(Brand.navy)
                    .lineLimit(1)
                    .accessibilityAddTraits(.isHeader)
                Spacer()
                if ticked > 0 {
                    Button(l.t(only == nil ? "browse.clearAll" : "browse.clearGroup")) {
                        if let only {
                            // On the Deals page "On offer" is the page, not the group's to clear.
                            let deals = model.isDealsPage
                            FilterGroups.clear(only, in: &model.filters)
                            if deals { model.filters.onOffer = true }
                        } else {
                            model.clearFilters()
                        }
                    }
                    .font(.inter(14, .bold))
                    .foregroundStyle(Brand.accentInk)
                    .frame(minHeight: 44)
                }
                SheetClose(label: l.t("browse.closeFilters"))
            }
            .padding(.horizontal, 20)
            .padding(.top, 12)
            .padding(.bottom, 8)
            Divider()
            ScrollView {
                VStack(alignment: .leading, spacing: 0) {
                    if only != nil {
                        ForEach(shown) { group in
                            content(group.key, facets: facets)
                                .padding(.top, 12)
                        }
                    } else {
                        ForEach(shown) { group in
                            section(group.key.title(l, fields: model.pageFields)) { content(group.key, facets: facets) }
                        }
                    }
                }
                .padding(.horizontal, 20)
                .padding(.bottom, 16)
            }
            Divider()
            Button(l.t("browse.showResults", ["count": "\(model.shown.count)"])) { dismiss() }
                .buttonStyle(AccentButtonStyle())
                .padding(16)
        }
        .background(Brand.ground.ignoresSafeArea())
    }

    /// One group's controls, by its key.
    @ViewBuilder
    private func content(_ key: FilterGroupKey, facets: Facets) -> some View {
        switch key {
        case .offers:
            if facets.narrows(facets.inStock) || model.filters.inStock {
                tick(l.t("browse.inStock"), count: facets.inStock, on: $model.filters.inStock)
            }
            if !model.isDealsPage, facets.narrows(facets.onOffer) || model.filters.onOffer {
                tick(l.t("browse.onOffer"), count: facets.onOffer, on: $model.filters.onOffer)
            }
            if facets.narrows(facets.express) || model.filters.express {
                tick(l.t("browse.expressOnly"), count: facets.express, on: $model.filters.express)
            }
        case .brand:
            values(facets.brands, selected: $model.filters.brands)
            if facets.brands.isEmpty { nothing(l.t("browse.nothingToChoose")) }
        case .seller:
            values(facets.sellers, selected: $model.filters.sellers)
            if facets.sellers.isEmpty { nothing(l.t("browse.nothingToChoose")) }
        case .spec(let key):
            let spec = facets.specs.first { $0.field.key == key }
            let selected = model.filters.specs[key] ?? []
            let known = spec?.values ?? []
            if known.isEmpty && selected.isEmpty {
                let name = spec?.field.shown(l.current) ?? key
                nothing(l.t("browse.specNone", ["name": l.current == .ar ? name : name.lowercased()]))
            } else {
                values(known.isEmpty ? selected.sorted().map { FacetValue(value: $0, count: 0) } : known, selected: specBinding(key)) { value in
                    spec.map { SpecShown.value($0.field, value, l.current) } ?? value
                }
            }
        case .speed:
            values(facets.speeds, selected: $model.filters.speeds) { l.t("speed.\($0)") }
        case .price:
            PriceRangeFields(filters: $model.filters, bounds: facets.priceBounds)
        case .rating:
            ForEach(facets.ratings) { rating in
                let stars = Int(rating.value) ?? 0
                tick(l.t("browse.ratingAndUp", ["stars": rating.value]), count: rating.count, on: Binding(
                    get: { model.filters.minRating == stars },
                    set: { model.filters.minRating = $0 ? stars : nil }
                ))
            }
        case .option(let name):
            let known = facets.options.first { $0.name == name }?.values ?? []
            let selected = model.filters.options[name] ?? []
            values(known.isEmpty ? selected.sorted().map { FacetValue(value: $0, count: 0) } : known, selected: optionBinding(name))
        }
    }

    /// The groups the sheet draws: every one, or the one its chip opened.
    /// Store, Brand and Price are always offered, and a subcategory's own
    /// filters always drawn, so their sheets open on something to say.
    private static func shown(_ groups: [FilterGroups.Group], only: FilterGroupKey?) -> [FilterGroups.Group] {
        guard let key = only else { return groups }
        let found = groups.filter { $0.key == key }
        if !found.isEmpty { return found }
        switch key {
        case .seller, .brand, .price, .spec: return [FilterGroups.Group(key: key, active: 0)]
        default: return []
        }
    }

    private func specBinding(_ key: String) -> Binding<Set<String>> {
        Binding(
            get: { model.filters.specs[key] ?? [] },
            set: { model.filters.specs[key] = $0.isEmpty ? nil : $0 }
        )
    }

    /// A line saying a group has nothing to choose from yet.
    private func nothing(_ text: String) -> some View {
        Text(text)
            .font(.inter(14))
            .foregroundStyle(Brand.muted)
            .fixedSize(horizontal: false, vertical: true)
            .padding(.vertical, 8)
    }

    private func optionBinding(_ name: String) -> Binding<Set<String>> {
        Binding(
            get: { model.filters.options[name] ?? [] },
            set: { model.filters.options[name] = $0.isEmpty ? nil : $0 }
        )
    }

    private func values(_ values: [FacetValue], selected: Binding<Set<String>>, label: @escaping (String) -> String = { $0 }) -> some View {
        ForEach(values) { value in
            tick(label(value.value), count: value.count, on: Binding(
                get: { selected.wrappedValue.contains(value.value) },
                set: { on in
                    if on { selected.wrappedValue.insert(value.value) } else { selected.wrappedValue.remove(value.value) }
                }
            ))
        }
    }

    private func section<Content: View>(_ title: String, @ViewBuilder content: () -> Content) -> some View {
        VStack(alignment: .leading, spacing: 0) {
            Text(title)
                .font(.inter(15, .heavy))
                .foregroundStyle(Brand.navy)
                .accessibilityAddTraits(.isHeader)
                .padding(.top, 20)
                .padding(.bottom, 6)
            content()
        }
        .padding(.bottom, 12)
        .overlay(alignment: .bottom) { Rectangle().fill(Brand.cardLine).frame(height: 1) }
    }

    private func tick(_ label: String, count: Int, on: Binding<Bool>) -> some View {
        Button {
            on.wrappedValue.toggle()
        } label: {
            HStack(spacing: 12) {
                Image(systemName: on.wrappedValue ? "checkmark.square.fill" : "square")
                    .font(.system(size: 20))
                    .foregroundStyle(on.wrappedValue ? Brand.navy : Brand.muted)
                Text(label)
                    .font(.inter(15))
                    .foregroundStyle(Brand.ink)
                    .frame(maxWidth: .infinity, alignment: .leading)
                Text("\(count)")
                    .font(.inter(13))
                    .foregroundStyle(Brand.muted)
                    .monospacedDigit()
            }
            .frame(minHeight: 44)
            .contentShape(Rectangle())
        }
        .buttonStyle(.tap)
        .accessibilityAddTraits(on.wrappedValue ? [.isSelected] : [])
    }
}

/// The price range, the web's: the page's cheapest and dearest as a hint,
/// a lowest and a highest typed, and Apply — a range filtered as it is typed
/// would narrow the grid to nothing at the first digit. Ends given the wrong
/// way round are swapped rather than refused.
private struct PriceRangeFields: View {
    @Binding var filters: BrowseFilters
    /// The page's cheapest and dearest, for the hint; nil when only a range
    /// already chosen keeps the group on screen.
    let bounds: (min: Int, max: Int)?
    @State private var low = ""
    @State private var high = ""
    @Environment(LanguageSettings.self) private var l

    var body: some View {
        VStack(alignment: .leading, spacing: 10) {
            if let bounds {
                Text(l.t("browse.priceRange", ["min": Money(fils: bounds.min * 1000).formatted(l.current), "max": Money(fils: bounds.max * 1000).formatted(l.current)]))
                    .font(.inter(13))
                    .foregroundStyle(Brand.muted)
            }
            HStack(spacing: 8) {
                field(l.t("browse.priceMin"), text: $low)
                Text("–").foregroundStyle(Brand.muted).accessibilityHidden(true)
                field(l.t("browse.priceMax"), text: $high)
                Button(l.t("browse.priceApply")) { apply() }
                    .font(.inter(14, .bold))
                    .foregroundStyle(.white)
                    .padding(.horizontal, 14)
                    .frame(minHeight: 44)
                    .background(RoundedRectangle(cornerRadius: 10, style: .continuous).fill(Brand.navyFill))
                    .buttonStyle(.tap)
            }
        }
        .padding(.top, 4)
        .onAppear {
            low = filters.minPrice.map(UnitWording.number) ?? ""
            high = filters.maxPrice.map(UnitWording.number) ?? ""
        }
    }

    private func field(_ label: String, text: Binding<String>) -> some View {
        TextField(label, text: text)
            .keyboardType(.decimalPad)
            .font(.inter(16))
            .foregroundStyle(Brand.navy)
            .padding(.horizontal, 10)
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
        Haptics.tap()
    }
}

