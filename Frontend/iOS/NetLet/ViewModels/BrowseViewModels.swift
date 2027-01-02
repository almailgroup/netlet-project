import Foundation
import Observation

/// What a shelf page shows before the shopper narrows it: everything, what is
/// on offer (deepest first), the newest, or one brand — the web's
/// `/category/all?offer=1`, `?sort=newest` and `?brand=`.
enum ShelfView: Hashable {
    case all, deals, newest
    case brand(String)
    /// The refurbished section, on the owner's word ("completely separate
    /// from the new products") — the web's `/refurbished`, its own shelf
    /// from the server (`condition: "refurbished"`).
    case refurbished
}

/// How a shelf's products are ordered — the web's sort options, done on the
/// shelf the app holds rather than by asking again (`sortProducts`).
enum ProductSort: String, CaseIterable, Identifiable {
    case relevance, priceLow, priceHigh, discount, rating, newest

    var id: String { rawValue }

    var labelKey: String {
        switch self {
        case .relevance: return "browse.sort.relevance"
        case .priceLow: return "browse.sort.priceLow"
        case .priceHigh: return "browse.sort.priceHigh"
        case .discount: return "browse.sort.discount"
        case .rating: return "browse.sort.rating"
        case .newest: return "browse.sort.newest"
        }
    }

    /// A stable sort: products the order does not separate keep the server's order.
    func apply(to products: [Product]) -> [Product] {
        func price(_ product: Product) -> Int { product.priceRange.min.fils }
        func rating(_ product: Product) -> Double { product.rating?.value ?? 0 }
        let indexed = Array(products.enumerated())
        let sorted: [(offset: Int, element: Product)]
        switch self {
        case .relevance:
            return products
        case .newest:
            // By the day each last changed, which is the order the server
            // answers in already — so a list with no dates keeps the order it
            // came in. It was turned round here, and "Newest first" opened on
            // the oldest.
            guard products.allSatisfy({ $0.updatedAt != nil }) else { return products }
            sorted = indexed.sorted {
                let (left, right) = ($0.element.updatedAt ?? "", $1.element.updatedAt ?? "")
                return left != right ? left > right : $0.offset < $1.offset
            }
        case .priceLow:
            sorted = indexed.sorted { price($0.element) != price($1.element) ? price($0.element) < price($1.element) : $0.offset < $1.offset }
        case .priceHigh:
            sorted = indexed.sorted { price($0.element) != price($1.element) ? price($0.element) > price($1.element) : $0.offset < $1.offset }
        case .discount:
            return HomeShelf.byDiscount(products)
        case .rating:
            sorted = indexed.sorted {
                if rating($0.element) != rating($1.element) { return rating($0.element) > rating($1.element) }
                if price($0.element) != price($1.element) { return price($0.element) < price($1.element) }
                return $0.offset < $1.offset
            }
        }
        return sorted.map(\.element)
    }
}

/// The filters a shopper ticks, the web's `BrowseFilters` without the price
/// range — each a rule `applyFilters` already has.
struct BrowseFilters: Equatable {
    var brands: Set<String> = []
    var sellers: Set<String> = []
    /// The seller's shipping bands ticked (`speeds`).
    var speeds: Set<String> = []
    var options: [String: Set<String>] = [:]
    /// A subcategory page's own filters, by the filter's key (`specs`), each
    /// value one of `FilterTable`'s answers, matched against `Product.facts`.
    var specs: [String: Set<String>] = [:]
    /// A price range in dinars, either end open.
    var minPrice: Double?
    var maxPrice: Double?
    var minRating: Int?
    var inStock = false
    var onOffer = false
    var express = false
    /// One of the department's subcategories, by slug — the page it names
    /// rather than a filter, so it is not counted and clearing keeps it.
    var sub: String?
    /// An occasion's shelf, by slug (`?occasion=`): the products the stores
    /// tagged for it. The page, like a subcategory, so not counted either.
    var occasion: String?

    /// How many are on, for "Filters (3)" and the corner button's badge.
    var activeCount: Int {
        brands.count + sellers.count + speeds.count + options.values.reduce(0) { $0 + $1.count } + specs.values.reduce(0) { $0 + $1.count }
            + (minPrice == nil && maxPrice == nil ? 0 : 1)
            + (minRating == nil ? 0 : 1) + (inStock ? 1 : 0) + (onOffer ? 1 : 0) + (express ? 1 : 0)
    }

    func admits(_ product: Product) -> Bool {
        if !brands.isEmpty {
            guard let brand = product.brand, brands.contains(brand) else { return false }
        }
        if !sellers.isEmpty {
            guard let vendor = product.vendor, sellers.contains(vendor) else { return false }
        }
        for (name, wanted) in options where !wanted.isEmpty {
            let values = product.options.first { $0.name == name }?.values ?? []
            if !values.contains(where: { wanted.contains($0) }) { return false }
        }
        for (key, wanted) in specs where !wanted.isEmpty {
            // A key nothing answers narrows to nothing, never to everything.
            if !(product.facts?[key] ?? []).contains(where: { wanted.contains($0) }) { return false }
        }
        if !speeds.isEmpty {
            guard let speed = product.deliverySpeed, speeds.contains(speed) else { return false }
        }
        let price = Double(product.priceRange.min.fils) / 1000
        if let minPrice, price < minPrice { return false }
        if let maxPrice, price > maxPrice { return false }
        if let minRating, (product.rating?.value ?? 0) < Double(minRating) { return false }
        if inStock && !product.isAvailable { return false }
        if onOffer && !product.isOnOffer { return false }
        if express && !product.isExpress { return false }
        if let sub, product.subcategory != sub { return false }
        if let occasion {
            // A slug naming no occasion narrows to nothing, never to everything.
            guard let found = ReferenceData.shared.occasion(slug: occasion), found.matches(product) else { return false }
        }
        return true
    }
}

/// One value a filter can take and how many products carry it.
struct FacetValue: Hashable, Identifiable {
    let value: String
    let count: Int
    var id: String { value }
}

/// The filters worth drawing, derived from the products on the page rather
/// than declared (`facetsFor`): a group that cannot narrow anything is not drawn.
struct Facets {
    struct Option: Identifiable {
        let name: String
        let values: [FacetValue]
        var id: String { name }
    }

    /// One of a subcategory's own filters, with its answers and how many
    /// products have each.
    struct Spec: Identifiable {
        let field: FilterTable.Field
        let values: [FacetValue]
        /// Ticking something in it would change the page.
        let narrows: Bool
        var id: String { field.key }
    }

    let total: Int
    let brands: [FacetValue]
    let sellers: [FacetValue]
    /// The shipping bands on the page, fastest first.
    let speeds: [FacetValue]
    let options: [Option]
    /// A subcategory's own filters, every one whether or not anything on the
    /// page says it yet, the ones that can narrow it first and the table's
    /// own order otherwise. Empty outside a subcategory.
    let specs: [Spec]
    /// The page's cheapest and dearest, whole dinars, for the price range's hint.
    let priceBounds: (min: Int, max: Int)?
    let priceBands: [PriceBand]
    let ratings: [FacetValue]
    let inStock: Int
    let onOffer: Int
    let express: Int

    init(_ products: [Product], fields: [FilterTable.Field] = []) {
        total = products.count
        brands = Self.tally(products.compactMap(\.brand))
        sellers = Self.tally(products.compactMap { $0.vendor?.isEmpty == false ? $0.vendor : nil })
        speeds = Self.tally(products.compactMap(\.deliverySpeed)).sorted {
            (Self.speedOrder.firstIndex(of: $0.value) ?? .max) < (Self.speedOrder.firstIndex(of: $1.value) ?? .max)
        }
        let prices = products.map { Double($0.priceRange.min.fils) / 1000 }
        // One price is nothing to choose between, so the price is no filter there.
        if let low = prices.min(), let high = prices.max(), low < high {
            priceBounds = (Int(low.rounded(.down)), Int(high.rounded(.up)))
        } else {
            priceBounds = nil
        }
        priceBands = PriceBand.of(products)
        // An option one of the page's fields reads is that field's filter, not a second chip.
        let fieldNames = fields.reduce(into: Set<String>()) { $0.formUnion($1.names) }
        var names: [String] = []
        for product in products {
            for option in product.options where !option.name.isEmpty && !names.contains(option.name) && !fieldNames.contains(FilterTable.Field.fold(option.name)) {
                names.append(option.name)
            }
        }
        options = names.map { name in
            Option(name: name, values: Self.tally(products.flatMap { FacetCounts.values($0, .option(name)) }))
        }
        .filter { $0.values.count > 1 }
        .sorted { $0.name.localizedCompare($1.name) == .orderedAscending }
        let all = products.count
        let read = fields.map { field in
            let found = Self.tally(products.flatMap { $0.facts?[field.key] ?? [] })
            return Spec(field: field, values: Self.answers(field, found), narrows: found.count > 1 || (found.count == 1 && found[0].count < all))
        }
        specs = read.filter(\.narrows) + read.filter { !$0.narrows }
        let count = products.count
        ratings = [4, 3, 2, 1]
            .map { threshold in FacetValue(value: String(threshold), count: products.filter { ($0.rating?.value ?? 0) >= Double(threshold) }.count) }
            .filter { $0.count > 0 && $0.count < count }
        inStock = products.filter(\.isAvailable).count
        onOffer = products.filter(\.isOnOffer).count
        express = products.filter(\.isExpress).count
    }

    /// How many products have each value, the most common first.
    static func tally(_ values: [String]) -> [FacetValue] {
        var counts: [String: Int] = [:]
        for value in values { counts[value, default: 0] += 1 }
        return counts.map { FacetValue(value: $0.key, count: $0.value) }
            .sorted { $0.count != $1.count ? $0.count > $1.count : $0.value.localizedCompare($1.value) == .orderedAscending }
    }

    /// A filter's answers as its page lists them — `specAnswers`: the ones it
    /// always offers first, in their own order and with nothing where no
    /// product has them, so "512 GB" is there to look for on a day nobody
    /// sells one; then whatever else sellers wrote, numbers rising and words
    /// by how common they are.
    static func answers(_ field: FilterTable.Field, _ found: [FacetValue]) -> [FacetValue] {
        let standard = field.answers.map { answer in
            FacetValue(value: answer.value, count: found.first { $0.value == answer.value }?.count ?? 0)
        }
        let known = Set(field.answers.map(\.value))
        let own = found.filter { !known.contains($0.value) }
        guard !own.isEmpty, own.allSatisfy({ isNumber($0.value) }) else { return standard + own }
        return standard + own.sorted { (Double($0.value) ?? 0) < (Double($1.value) ?? 0) }
    }

    private static func isNumber(_ text: String) -> Bool {
        let parts = text.split(separator: ".", omittingEmptySubsequences: false)
        return (1...2).contains(parts.count) && parts.allSatisfy { part in
            !part.isEmpty && part.unicodeScalars.allSatisfy { (48...57).contains($0.value) }
        }
    }

    /// `DELIVERY_SPEEDS`, fastest first.
    static let speedOrder = ["same_day", "next_day", "two_to_four", "up_to_week", "made_to_order"]

    /// `facetNarrows`: two values, or one that not every product carries.
    func narrows(_ values: [FacetValue]) -> Bool {
        values.count > 1 || (values.count == 1 && values[0].count < total)
    }

    /// A tick that would change something: some carry it and some do not.
    func narrows(_ count: Int) -> Bool { count > 0 && count < total }
}

/// A stretch of prices, both ends in it; nil for an open end.
struct PriceBand: Hashable, Identifiable {
    let min: Double?
    let max: Double?

    /// How a count is asked for it (`priceBandValue`).
    var id: String { "\(min.map(UnitWording.number) ?? "")-\(max.map(UnitWording.number) ?? "")" }

    func holds(_ price: Double) -> Bool {
        if let min, price < min { return false }
        if let max, price > max { return false }
        return true
    }

    private static let ladder: [Double] = [1, 2, 3, 5, 10, 15, 20, 30, 50, 75, 100, 150, 200, 300, 500, 750, 1000, 1500, 2000, 3000, 5000]
    /// Fewer products than this are a list, not something to cut into bands.
    private static let floor = 5

    /// The price bands a page offers, from its own prices — `priceBandsOf`:
    /// round numbers near a fifth, two, three and four fifths of the way up
    /// the shelf, so each band holds something and none holds nearly
    /// everything. None for a handful of products or a shelf at one price.
    static func of(_ products: [Product]) -> [PriceBand] {
        let prices = products.map(\.lowestPrice).sorted()
        guard prices.count >= floor, let lowest = prices.first, let highest = prices.last else { return [] }
        var cuts: [Double] = []
        for share in [0.2, 0.4, 0.6, 0.8] {
            let price = prices[Swift.min(prices.count - 1, Int(share * Double(prices.count)))]
            // The first of two equally near, as the web's reduce keeps it.
            var nearest = ladder[0]
            for step in ladder where abs(step - price) < abs(nearest - price) { nearest = step }
            if nearest > lowest, nearest < highest, !cuts.contains(nearest) { cuts.append(nearest) }
        }
        guard let first = cuts.first, let last = cuts.last else { return [] }
        var bands = [PriceBand(min: nil, max: first)]
        for index in cuts.indices.dropLast() { bands.append(PriceBand(min: cuts[index], max: cuts[index + 1])) }
        bands.append(PriceBand(min: last, max: nil))
        return bands.filter { band in prices.contains(where: band.holds) }
    }
}

extension Product {
    /// The price a card says, in dinars.
    var lowestPrice: Double { Double(priceRange.min.fils) / 1000 }
}

/// How many products an answer would leave, given everything ticked in the
/// *other* groups — `facetCounts`, rule for rule: with Samsung ticked, "256 GB
/// (4)" is four Samsungs, and the brands' own counts are still every brand's.
/// The offers are asked together, "On offer" with "In stock" ticked being
/// what is both.
struct FacetCounts {
    /// What `Facets` was given.
    let products: [Product]
    let filters: BrowseFilters

    /// What a product answers for one group.
    static func values(_ product: Product, _ key: FilterGroupKey) -> [String] {
        switch key {
        case .brand: return product.brand.map { [$0] } ?? []
        case .seller: return product.vendor.map { [$0] } ?? []
        case .speed: return product.deliverySpeed.map { [$0] } ?? []
        case .rating:
            let score: Double = product.rating?.value ?? 0
            let stars: [Int] = [1, 2, 3, 4]
            return stars.filter { Double($0) <= score }.map { String($0) }
        case .offers, .price: return []
        case .spec(let key): return product.facts?[key] ?? []
        case .option(let name): return Array(Set(product.options.first { $0.name == name }?.values ?? []))
        }
    }

    /// One group's counts, by its answers' values — asked once for a group
    /// that is drawn. The offers are `stock`, `offer` and `express`, and a
    /// price band is its `id`.
    func of(_ key: FilterGroupKey, bands: [PriceBand] = []) -> [String: Int] {
        if key == .offers {
            func left(_ ask: (inout BrowseFilters) -> Void) -> Int {
                var asked = filters
                ask(&asked)
                return products.filter(asked.admits).count
            }
            return ["stock": left { $0.inStock = true }, "offer": left { $0.onOffer = true }, "express": left { $0.express = true }]
        }
        var others = filters
        FilterGroups.clear(key, in: &others)
        let shelf = products.filter(others.admits)
        var counts: [String: Int] = [:]
        if key == .price {
            for band in bands { counts[band.id] = shelf.filter { band.holds($0.lowestPrice) }.count }
            return counts
        }
        for product in shelf {
            for value in Self.values(product, key) { counts[value, default: 0] += 1 }
        }
        return counts
    }
}

/// A group of filters: what one chip in the phone's row names and its sheet
/// draws — the web's `FilterGroupKey`, less the department, which the app's
/// pages never narrow by.
enum FilterGroupKey: Hashable, Identifiable {
    case offers, brand, price, rating, seller, speed
    /// One of a subcategory's own rows, by its key.
    case spec(String)
    case option(String)

    /// A key from its `id`, the screenshots' hook names a group by.
    init?(id: String) {
        switch id {
        case "offers": self = .offers
        case "brand": self = .brand
        case "price": self = .price
        case "rating": self = .rating
        case "seller": self = .seller
        case "speed": self = .speed
        default:
            if id.hasPrefix("spec:") {
                self = .spec(String(id.dropFirst("spec:".count)))
                return
            }
            guard id.hasPrefix("option:") else { return nil }
            self = .option(String(id.dropFirst("option:".count)))
        }
    }

    var id: String {
        switch self {
        case .offers: return "offers"
        case .brand: return "brand"
        case .price: return "price"
        case .rating: return "rating"
        case .seller: return "seller"
        case .speed: return "speed"
        case .spec(let key): return "spec:" + key
        case .option(let name): return "option:" + name
        }
    }
}

/// The groups that can narrow a page, in the chip row's order, each with how
/// many of its values are ticked — the web's `filterGroups`, rule for rule:
/// a group is there when ticking it could change something, or when
/// something in it is already ticked, so a chip never vanishes from under a
/// shopper who has just used it.
enum FilterGroups {
    struct Group: Identifiable, Equatable {
        let key: FilterGroupKey
        let active: Int
        var id: String { key.id }
    }

    static func of(_ facets: Facets, _ filters: BrowseFilters) -> [Group] {
        var groups: [Group] = []
        let offers = (filters.inStock ? 1 : 0) + (filters.onOffer ? 1 : 0) + (filters.express ? 1 : 0)
        if offers > 0 || facets.narrows(facets.inStock) || facets.narrows(facets.onOffer) || facets.narrows(facets.express) {
            groups.append(Group(key: .offers, active: offers))
        }
        if !filters.brands.isEmpty || facets.narrows(facets.brands) {
            groups.append(Group(key: .brand, active: filters.brands.count))
        }
        let priced = filters.minPrice != nil || filters.maxPrice != nil
        if priced || facets.priceBounds != nil { groups.append(Group(key: .price, active: priced ? 1 : 0)) }
        if filters.minRating != nil || !facets.ratings.isEmpty {
            groups.append(Group(key: .rating, active: filters.minRating == nil ? 0 : 1))
        }
        if !filters.sellers.isEmpty || facets.narrows(facets.sellers) {
            groups.append(Group(key: .seller, active: filters.sellers.count))
        }
        if !filters.speeds.isEmpty || facets.narrows(facets.speeds) {
            groups.append(Group(key: .speed, active: filters.speeds.count))
        }
        // A subcategory's own filters, every one, so its page shows them all;
        // the ones that can narrow it, and any already ticked, first.
        let known: [String] = facets.specs.map(\.field.key)
        let narrowing = Set(facets.specs.filter(\.narrows).map(\.field.key))
        let first: [String] = known.filter { narrowing.contains($0) || filters.specs[$0]?.isEmpty == false }
        var keys: [String] = first + known.filter { !first.contains($0) }
        for (key, values) in filters.specs.sorted(by: { $0.key < $1.key }) where !values.isEmpty && !keys.contains(key) { keys.append(key) }
        for key in keys { groups.append(Group(key: .spec(key), active: filters.specs[key]?.count ?? 0)) }
        var names = facets.options.map(\.name)
        for (name, values) in filters.options.sorted(by: { $0.key < $1.key }) where !values.isEmpty && !names.contains(name) {
            names.append(name)
        }
        for name in names { groups.append(Group(key: .option(name), active: filters.options[name]?.count ?? 0)) }
        return groups
    }

    /// Every group in the order the Filter sheet lists them — `panelGroups`:
    /// the brand and the price most narrowing starts with, the subcategory's
    /// own filters that can change this page, then the store, the offers, the
    /// stars, the delivery and the sellers' own options, and last the filters
    /// nothing here answers yet, which are there to be found and not to be
    /// scrolled past.
    static func panel(_ groups: [Group], _ facets: Facets) -> [Group] {
        let silent = Set(facets.specs.filter { !$0.narrows }.map(\.field.key))
        func isQuiet(_ group: Group) -> Bool {
            guard case .spec(let key) = group.key else { return false }
            return group.active == 0 && silent.contains(key)
        }
        func named(_ key: FilterGroupKey) -> [Group] { groups.filter { $0.key == key } }
        var ordered = named(.brand) + named(.price)
        ordered += groups.filter { group in
            if case .spec = group.key { return !isQuiet(group) }
            return false
        }
        ordered += named(.seller) + named(.offers) + named(.rating) + named(.speed)
        ordered += groups.filter { group in
            if case .option = group.key { return true }
            return false
        }
        return ordered + groups.filter(isQuiet)
    }

    /// One group's values taken off — its sheet's Clear.
    static func clear(_ key: FilterGroupKey, in filters: inout BrowseFilters) {
        switch key {
        case .offers:
            filters.inStock = false
            filters.onOffer = false
            filters.express = false
        case .brand: filters.brands = []
        case .price:
            filters.minPrice = nil
            filters.maxPrice = nil
        case .rating: filters.minRating = nil
        case .seller: filters.sellers = []
        case .speed: filters.speeds = []
        case .spec(let key): filters.specs[key] = nil
        case .option(let name): filters.options[name] = nil
        }
    }

    /// How many of one of the three always-drawn groups are ticked, for one
    /// the shelf cannot narrow by yet.
    private static func ticked(_ key: FilterGroupKey, _ filters: BrowseFilters) -> Int {
        switch key {
        case .seller: return filters.sellers.count
        case .brand: return filters.brands.count
        case .price: return filters.minPrice == nil && filters.maxPrice == nil ? 0 : 1
        default: return 0
        }
    }

    /// Store, Brand and Price, always, in that order — `MAIN_FILTER_GROUPS`.
    static let main: [FilterGroupKey] = [.seller, .brand, .price]

    enum Page { case subcategory, department, other }

    /// The two rows of chips under a page's title — `chipRows`, rule for
    /// rule: `main` is always Store, Brand and Price, whether or not they can
    /// narrow yet; `top` is a subcategory's own filters and the sellers'
    /// options on its page, nothing on a department's (its subcategories are
    /// that row), and the other groups elsewhere.
    static func rows(_ groups: [Group], _ filters: BrowseFilters, page: Page) -> (top: [Group], main: [Group]) {
        var main: [Group] = []
        for key in Self.main {
            main.append(groups.first { $0.key == key } ?? Group(key: key, active: ticked(key, filters)))
        }
        let rest = groups.filter { !Self.main.contains($0.key) }
        switch page {
        case .department: return ([], main)
        case .subcategory:
            return (rest.filter { group in
                switch group.key {
                case .spec, .option: return true
                default: return false
                }
            }, main)
        case .other: return (rest, main)
        }
    }
}

/// The Deals page's shelves — the web's `dealShelves` (`Shared/commerce/deals.ts`),
/// rule for rule, tested on its cases: what is on offer, a shelf per kind of
/// thing (the product's subcategory within its department); a kind with a
/// single deal joins its department's own shelf, which follows the
/// department's kinds; the fullest shelves first, then the departments' and
/// their kinds' own order, products in no department last; the deepest saving
/// leading each shelf unless an order was chosen; `size` cards before View all.
enum DealShelves {
    struct Shelf: Identifiable {
        let key: String
        let department: String?
        let subcategory: String?
        let total: Int
        let products: [Product]
        var id: String { key }
    }

    nonisolated static let size = 12
    nonisolated static let minKind = 2

    nonisolated static func of(_ products: [Product], deepestFirst: Bool, departments: [Department] = ReferenceData.shared.shopDepartments) -> [Shelf] {
        func department(of product: Product) -> Department? { departments.first { $0.name == product.productType } }
        // Kinds, in the order first met, to see which can stand alone.
        var kinds: [(key: String, products: [Product])] = []
        func add(_ product: Product, to key: String, in list: inout [(key: String, products: [Product])]) {
            if let at = list.firstIndex(where: { $0.key == key }) { list[at].products.append(product) } else { list.append((key, [product])) }
        }
        for product in products {
            guard let home = department(of: product) else { add(product, to: "other", in: &kinds); continue }
            let kind = product.subcategory.flatMap { home.sub($0)?.slug }
            add(product, to: home.slug + "/" + (kind ?? ""), in: &kinds)
        }
        var shelves: [(key: String, products: [Product])] = []
        for entry in kinds {
            let parts = entry.key.split(separator: "/", omittingEmptySubsequences: false).map(String.init)
            let key = entry.key == "other" ? "other" : (parts[1].isEmpty || entry.products.count < minKind) ? parts[0] + "/" : entry.key
            for product in entry.products { add(product, to: key, in: &shelves) }
        }
        func rank(_ shelf: Shelf) -> (Int, Int) {
            guard let slug = shelf.department, let home = departments.first(where: { $0.slug == slug }) else { return (Int.max, Int.max) }
            let order = home.subs.map(\.slug)
            return (home.position, shelf.subcategory.flatMap { order.firstIndex(of: $0) } ?? order.count)
        }
        return shelves.map { entry in
            let parts = entry.key.split(separator: "/", omittingEmptySubsequences: false).map(String.init)
            let ordered = deepestFirst
                ? entry.products.enumerated()
                    .sorted { a, b in
                        let left = a.element.bestSaving, right = b.element.bestSaving
                        return left != right ? left > right : a.offset < b.offset
                    }
                    .map(\.element)
                : entry.products
            return Shelf(
                key: entry.key == "other" ? "other" : parts[1].isEmpty ? parts[0] : entry.key,
                department: entry.key == "other" ? nil : parts[0],
                subcategory: entry.key == "other" || parts[1].isEmpty ? nil : parts[1],
                total: entry.products.count,
                products: Array(ordered.prefix(size))
            )
        }
        .sorted { a, b in
            if a.total != b.total { return a.total > b.total }
            let left = rank(a), right = rank(b)
            return left.0 != right.0 ? left.0 < right.0 : left.1 < right.1
        }
    }
}

extension Product {
    /// The best live saving across the variants still for sale, in percent —
    /// `savingPercentOf`, which leads a Deals shelf.
    var bestSaving: Int {
        variants.filter(\.availableForSale).compactMap(\.savingPercent).max() ?? 0
    }
}

/// A shelf page — a department, the whole catalogue, a view of it, or a
/// search's results — with the filters and the sort a phone draws.
@Observable
@MainActor
final class BrowseModel {
    enum Source: Hashable {
        case shelf(slug: String?, view: ShelfView)
        case search(String, department: String? = nil)
    }

    let source: Source
    /// The words a search page is for, which its header's field shows.
    var searchTerm: String? {
        if case .search(let words, _) = source { return words }
        return nil
    }
    private(set) var products: LoadState<[Product]> = .idle
    /// One of NetLet's own occasions at this page's address (`occasions.bySlug`):
    /// its names and banner, with the products chosen for it in `chosen`.
    private(set) var curatedOccasion: CuratedOccasion?
    /// A calendar occasion NetLet switched off: its page shows nothing.
    private(set) var occasionHidden = false
    private var chosen: [Product] = []
    /// What the whole of the page's shelf holds of a brand ticked, or of what
    /// is on offer, beyond the hundred the page itself reads (`loadNarrowed`).
    private var extra: [Product] = []
    private var extraFor: Narrowing?
    /// That is still being asked: "nothing matches" may not be said yet.
    private(set) var looking = false
    /// Or could not be asked, which is not "nothing matches" either.
    private(set) var narrowFailure: APIError?
    /// The catalogue's own spelling, when a search found nothing as typed.
    private(set) var correctedTo: String?
    /// The stores that sell what the page shows, the one selling the most
    /// first — a search's answer, or a department's or a subcategory's
    /// (`loadStores`) — drawn over the products, on the owner's word.
    private(set) var stores: [StoreCard] = []
    /// The Deals page's own search (`PageSearchField`): the deals whose words
    /// hold every word typed, never the shop's.
    var pageTerm = ""
    var filters = BrowseFilters()
    var sort: ProductSort = .relevance

    private let catalog: CatalogServicing
    /// The most a shelf asks for — the server's own ceiling.
    static let pageSize = 100
    /// As many brands as the server takes at once.
    static let mostBrands = 20
    static let searchLimit = 60

    init(source: Source, catalog: CatalogServicing, sub: String? = nil, occasion: String? = nil) {
        self.source = source
        self.catalog = catalog
        filters.sub = sub
        filters.occasion = occasion
        if case .shelf(_, let view) = source {
            switch view {
            case .all: break
            case .deals:
                filters.onOffer = true
                sort = .discount
            case .newest:
                sort = .newest
            case .brand(let name):
                filters.brands = [name]
            case .refurbished:
                break
            }
        }
    }

    var department: Department? {
        if case .shelf(let slug, _) = source { return ReferenceData.shared.shopDepartment(slug: slug) }
        return nil
    }

    var query: String? {
        if case .search(let words, _) = source { return words }
        return nil
    }

    /// The occasion in the page's address, when it is a shelf and not a search.
    private var occasionSlug: String? {
        if case .shelf = source { return filters.occasion }
        return nil
    }

    /// The shelf the page is about, as the server is asked for it: a
    /// department or one of its subcategories, the refurbished section, the
    /// shop's savings on the Deals page, or what the stores tagged for an
    /// occasion on its page.
    private var pageAsk: ShelfAsk {
        let slug = department?.slug
        if isRefurbished { return ShelfAsk(department: slug, refurbished: true) }
        return ShelfAsk(department: slug, sub: slug == nil ? nil : filters.sub, onOffer: isDealsPage, occasion: occasionSlug)
    }

    /// The second question, for a brand or "On offer" ticked over a page that
    /// is not about them: what the whole of its shelf holds of them. Nil when
    /// nothing asks it — a search is answered over the whole shop already.
    var narrowedAsk: ShelfAsk? {
        guard case .shelf = source else { return nil }
        var ask = pageAsk
        let brands = Array(filters.brands.sorted().prefix(Self.mostBrands))
        guard !brands.isEmpty || (filters.onOffer && !ask.onOffer) else { return nil }
        ask.brands = brands
        ask.onOffer = filters.onOffer
        return ask
    }

    /// A page that came back short of its hundred holds everything there is.
    private var holdsAll: Bool { products.value.map { $0.count < Self.pageSize } ?? false }

    /// What `loadNarrowed` is asked again for: another question, another
    /// language, or the page having come back with everything there is.
    struct Narrowing: Hashable {
        let ask: ShelfAsk?
        let language: Language
        let holdsAll: Bool
    }

    func narrowing(_ language: Language) -> Narrowing {
        Narrowing(ask: narrowedAsk, language: language, holdsAll: holdsAll)
    }

    /// Asks the second question, beside the page's own read rather than after
    /// it, so a brand's page waits once; and not at all once that read has
    /// come back with everything there is.
    func loadNarrowed(language: Language) async {
        let asked = narrowing(language)
        narrowFailure = nil
        guard let ask = asked.ask, !asked.holdsAll, asked != extraFor else { looking = false; return }
        looking = true
        do {
            let found = try await catalog.shelf(ask, first: Self.pageSize, language: language)
            // The shopper ticked something else meanwhile: that question's
            // own answer is the one to wait for.
            guard !Task.isCancelled, narrowedAsk == ask else { return }
            extra = found
            extraFor = asked
        } catch {
            guard !Task.isCancelled, narrowedAsk == ask else { return }
            narrowFailure = APIError.from(error)
        }
        looking = false
    }

    func load(language: Language) async {
        // A department opened earlier today draws at once and is asked again
        // behind. Not an occasion's page: NetLet may have curated it, taken
        // one of the calendar's over or switched it off, so it waits for the
        // server rather than drawing the calendar's own for a moment.
        if products.value == nil, case .shelf = source, occasionSlug == nil, !isRefurbished {
            let ask = pageAsk
            // A subcategory's own shelf where it was read before, which
            // carries its filters' answers; else its department's. Never the
            // shop's newest for the Deals page, which would draw a few of its
            // savings as though they were all of them.
            var kept = catalog.rememberedShelf(ask, first: Self.pageSize, language: language)
            if kept == nil, !ask.onOffer {
                kept = catalog.rememberedProducts(first: Self.pageSize, department: ask.department, language: language)
            }
            if let kept { products = .loaded(kept) }
        }
        if products.value == nil { products = .loading }
        do {
            switch source {
            case .shelf:
                let ask = pageAsk
                if isRefurbished {
                    // Its own shelf, and its departments counted, from the server.
                    async let counted = try? catalog.refurbishedSummary()
                    let shelf = try await catalog.shelf(ask, first: Self.pageSize, language: language)
                    refurbishedSummary = await counted ?? refurbishedSummary
                    products = .loaded(shelf)
                } else if let occasionSlug {
                    // With no answer the calendar's own rule decides, as it did before there was a desk.
                    async let asked = try? catalog.occasionPage(slug: occasionSlug, language: language)
                    let all = try await catalog.shelf(ask, first: Self.pageSize, language: language)
                    let page = await asked
                    curatedOccasion = page?.occasion
                    occasionHidden = page?.hidden ?? false
                    chosen = page?.products ?? []
                    products = .loaded(all)
                } else {
                    // The server narrows by the category's slug, which is the
                    // department's, and looks over everything on sale for a
                    // subcategory's products and for the shop's savings.
                    products = .loaded(try await catalog.shelf(ask, first: Self.pageSize, language: language))
                }
            case .search(let words, let scope):
                let found = try await catalog.search(words, department: scope, limit: Self.searchLimit, language: language)
                correctedTo = found.correctedTo
                stores = found.stores ?? []
                products = .loaded(found.products)
            }
        } catch {
            let failure = APIError.from(error)
            if failure != .cancelled, products.value == nil { products = .failed(failure) }
        }
    }

    /// What the page's filters narrow: the shelf, or — on an occasion's page
    /// — the occasion's own products. One NetLet curated is what it chose, in
    /// its order, then what the stores tagged for it; the calendar's is what
    /// the stores tagged; an address naming no occasion, or one switched off,
    /// is nothing, never everything.
    private var pool: [Product] {
        let all = held
        guard let slug = occasionSlug else { return all }
        if let curatedOccasion { return curatedOccasion.products(chosen: chosen, catalogue: all) }
        guard !occasionHidden, let occasion = ReferenceData.shared.occasion(slug: slug) else { return [] }
        return all.filter { occasion.matches($0) }
    }

    /// The page's own products, then what the second question found beyond
    /// them, each once.
    private var held: [Product] {
        let own = products.value ?? []
        guard narrowedAsk != nil, !holdsAll, !extra.isEmpty else { return own }
        let here = Set(own.map(\.id))
        return own + extra.filter { !here.contains($0.id) }
    }

    /// The filters once the occasion has narrowed the page by itself.
    private var poolFilters: BrowseFilters {
        var narrowed = filters
        if occasionSlug != nil { narrowed.occasion = nil }
        return narrowed
    }

    /// The default order is the shelf's own, so a curated occasion keeps the
    /// order it was chosen in until the shopper picks another. On the Deals
    /// page its own search narrows the deals, keeping their order.
    var shown: [Product] {
        let narrowed = sort.apply(to: pool.filter(poolFilters.admits))
        let words = SearchRank.queryWords(pageTerm)
        guard isDealsPage || isRefurbished, !words.isEmpty else { return narrowed }
        return narrowed.filter { SearchRank.score(SearchRank.doc($0), words) > 0 }
    }

    /// The stores that sell what a department holds, or one subcategory of
    /// it, when the page is one — the web's rule: not the Deals page, nor an
    /// occasion's, nor everything. A search's come with its answer.
    func loadStores(language: Language) async {
        guard case .shelf(_, let view) = source else { return }
        guard let department, view == .all, filters.occasion == nil else { stores = []; return }
        stores = (try? await catalog.storesSelling(department: department.name, sub: filters.sub, language: language)) ?? []
    }

    /// The Deals page, on the owner's word: the whole shop narrowed to what
    /// is on offer — the Deals tab — drawn as a shelf per kind of thing. "On
    /// offer" is the page rather than a filter on it (`shownFilters`).
    var isDealsPage: Bool {
        if case .shelf(.none, .deals) = source, query == nil { return filters.onOffer }
        return false
    }

    /// The refurbished section, or one department of it: a shop of its own,
    /// which searches itself (`pageTerm`) as the Deals page does.
    var isRefurbished: Bool {
        if case .shelf(_, .refurbished) = source { return true }
        return false
    }

    /// How many refurbished products there are in each department — the
    /// section's department chips, read with its shelf.
    private(set) var refurbishedSummary = RefurbishedSummary.none

    /// The filters as the page shows and counts them: on the Deals page,
    /// without the "On offer" the page itself is — the web's `shownFilters`.
    var shownFilters: BrowseFilters {
        var shown = filters
        if isDealsPage { shown.onOffer = false }
        return shown
    }

    /// A subcategory is the page, so its facets are its own products'; on
    /// the Deals page they are what is on offer, so a brand ticked there has
    /// deals to show.
    var facets: Facets { Facets(shelf, fields: pageFields) }

    /// What each answer would leave with the other filters as they are.
    var counts: FacetCounts { FacetCounts(products: shelf, filters: poolFilters) }

    /// A page with nothing on it before anything is ticked has nothing to sort
    /// and nothing to filter by, so it draws neither (the web's `bare`): a pill
    /// and a row of chips stood over "nothing here yet".
    var bare: Bool {
        products.value != nil && !looking && narrowFailure == nil && shelf.isEmpty && shownFilters.activeCount == 0
    }

    /// The page's products before the shopper's own filters.
    private var shelf: [Product] {
        var all = pool
        if isDealsPage { all = all.filter(\.isOnOffer) }
        guard let sub = filters.sub else { return all }
        return all.filter { $0.subcategory == sub }
    }

    /// A subcategory's own filters, on the owner's word ("in any subcategory,
    /// it must show filter options specific to that category only"): every
    /// one of `FilterTable`'s for it — none outside a subcategory, nor in the
    /// refurbished section, whose shelf carries no answers for them.
    var pageFields: [FilterTable.Field] {
        guard query == nil, !isRefurbished, let sub = filters.sub else { return [] }
        return FilterTable.shared.page(department?.slug, sub)
    }

    /// How many of the shelf's products each subcategory holds — the chips under the title.
    var subcategoryCounts: [String: Int] {
        var counts: [String: Int] = [:]
        for product in products.value ?? [] {
            if let sub = product.subcategory { counts[sub, default: 0] += 1 }
        }
        return counts
    }

    /// The calendar's occasion the page is narrowed to, by its slug
    /// (`activeOccasion`) — unless NetLet's own stands in its place or
    /// switched it off.
    var activeOccasion: Occasion? {
        query == nil && curatedOccasion == nil && !occasionHidden ? ReferenceData.shared.occasion(slug: filters.occasion) : nil
    }

    func clearFilters() {
        // The subcategory or the occasion is the page, not a filter, so it
        // stays; so does "On offer" on the Deals page, which it is.
        let deals = isDealsPage
        filters = BrowseFilters(sub: filters.sub, occasion: filters.occasion)
        filters.onOffer = deals
    }
}

/// The search screen. It asks the server once typing pauses, over the whole
/// catalogue, and keeps the last answer on screen while the next arrives.
@Observable
@MainActor
final class SearchViewModel {
    /// What is in the box. The screen calls `queryChanged()` when it moves,
    /// which is what asks the server.
    var query = ""
    private var scheduledFor = ""

    private(set) var result: LoadState<SearchResult> = .idle
    /// The words the result on screen answers, so a stale answer is never
    /// drawn under newer words.
    private(set) var answered = ""
    private(set) var recent: [String]
    /// The products this app already holds that answer the words in the box,
    /// best first, while the server is asked for them — the web's
    /// `shelvedProducts`. Nil once the server has answered those words, or
    /// when nothing held matches: a misspelling is the server's to correct.
    private(set) var interim: [Product]?
    /// Where those come from: the home page's shelves, set by the screen.
    @ObservationIgnored var held: @MainActor () -> [Product] = { [] }
    /// Every answer the server gave this search, by its words, so going back
    /// to words already asked draws their answer at once.
    @ObservationIgnored private var earlier: [String: SearchResult] = [:]

    private let catalog: CatalogServicing
    private let defaults: UserDefaults
    private var pending: Task<Void, Never>?
    var language: Language = .en
    /// The pause after a key before the server is asked, the web's 120ms plus
    /// a little for a phone keyboard's autocorrect.
    var debounce: Duration = .milliseconds(250)
    static let recentKey = "netlet.recentSearches"
    static let resultLimit = 40

    init(catalog: CatalogServicing, defaults: UserDefaults = .standard) {
        self.catalog = catalog
        self.defaults = defaults
        recent = defaults.stringArray(forKey: Self.recentKey) ?? []
    }

    var trimmed: String { query.trimmingCharacters(in: .whitespacesAndNewlines) }

    /// The search the keyboard's Search key asks for: at once, and remembered.
    func submit() async {
        pending?.cancel()
        scheduledFor = trimmed
        remember(trimmed)
        await run(trimmed)
    }

    func clearRecent() {
        recent = []
        defaults.removeObject(forKey: Self.recentKey)
    }

    /// The box changed: ask once typing pauses.
    func queryChanged() {
        guard trimmed != scheduledFor else { return }
        scheduleSearch()
    }

    private func scheduleSearch() {
        pending?.cancel()
        let words = trimmed
        scheduledFor = words
        guard !words.isEmpty else {
            result = .idle
            answered = ""
            interim = nil
            return
        }
        if let known = earlier[words] {
            result = .loaded(known)
            answered = words
            interim = nil
        } else {
            interim = heldAnswer(words)
        }
        let pause = debounce
        pending = Task { [weak self] in
            try? await Task.sleep(for: pause)
            guard !Task.isCancelled else { return }
            await self?.run(words)
        }
    }

    /// The held products and earlier answers ranked for the words by the
    /// shop's own rule (`SearchRank`, the web's `rankBySearch`), or nil when
    /// none of them answers.
    private func heldAnswer(_ words: String) -> [Product]? {
        var seen = Set<String>()
        let pool = (held() + earlier.values.flatMap(\.products)).filter { seen.insert($0.id).inserted }
        let ranked = SearchRank.rank(pool, words)
        return ranked.isEmpty ? nil : Array(ranked.prefix(8))
    }

    func run(_ words: String) async {
        guard !words.isEmpty else { return }
        if result.value == nil { result = .loading }
        do {
            let found = try await catalog.search(words, department: nil, limit: Self.resultLimit, language: language)
            if earlier.count >= 40 { earlier.removeAll() }
            earlier[words] = found
            guard words == trimmed else { return }
            result = .loaded(found)
            answered = words
            interim = nil
        } catch {
            let failure = APIError.from(error)
            guard failure != .cancelled, words == trimmed else { return }
            result = .failed(failure)
        }
    }

    /// Recent searches stay on this device and are never sent anywhere.
    func remember(_ words: String) {
        guard !words.isEmpty else { return }
        recent = Array(([words] + recent.filter { $0.caseInsensitiveCompare(words) != .orderedSame }).prefix(6))
        defaults.set(recent, forKey: Self.recentKey)
    }
}

/// One product, the variant chosen and how many.
@Observable
@MainActor
final class ProductDetailViewModel {
    let handle: String
    private(set) var product: LoadState<Product?> = .idle
    private(set) var selection: [String: String] = [:]
    /// Set when the product has variants and none is chosen yet, or the
    /// options chosen name none — its first button then says "Choose an option".
    private(set) var variant: ProductVariant?
    var quantity = 1
    var imageIndex = 0
    /// The optional extras ticked for this line, by id.
    var addons: Set<String> = []
    private(set) var adding = false

    private let catalog: CatalogServicing
    /// Which part of the shop this product was opened from, for its store's
    /// view count (`ViewSources`), read as the model is made.
    let source: String
    /// Counted once a page, however often it loads again.
    var counted = false

    init(handle: String, catalog: CatalogServicing, source: String = "other") {
        self.handle = handle
        self.catalog = catalog
        self.source = source
    }

    func load(language: Language) async {
        if product.value == nil { product = .loading }
        do {
            let found = try await catalog.product(handle: handle, language: language)
            product = .loaded(found)
            if let found, variant == nil { choose(initialVariant(of: found)) }
        } catch {
            let failure = APIError.from(error)
            if failure != .cancelled, product.value == nil { product = .failed(failure) }
        }
    }

    /// Starts from a copy already on screen — a card's, for the preview a
    /// hold opens — so nothing waits on the network; `load` asks the server
    /// again behind it.
    func start(with shown: Product) {
        guard product.value == nil else { return }
        product = .loaded(shown)
        if variant == nil { choose(initialVariant(of: shown)) }
    }

    /// A product with one variant has it chosen; with several, nothing is
    /// chosen for the shopper — a size has to be picked before a number means anything.
    private func initialVariant(of product: Product) -> ProductVariant? {
        product.variants.count == 1 ? product.variants.first : nil
    }

    private func choose(_ chosen: ProductVariant?) {
        variant = chosen
        selection = Dictionary((chosen?.selectedOptions ?? []).map { ($0.name, $0.value) }, uniquingKeysWith: { first, _ in first })
        quantity = min(max(1, quantity), max(1, chosen?.maxQuantity ?? 1))
    }

    /// Whether options tell every variant apart; otherwise variants are chosen by name.
    func choosesByOption(_ product: Product) -> Bool {
        guard !product.options.isEmpty else { return false }
        let keys = product.variants.map { variant in product.options.map { variant.value(of: $0.name) ?? "" }.joined(separator: "\u{1F}") }
        return Set(keys).count == product.variants.count && !keys.contains { $0.replacingOccurrences(of: "\u{1F}", with: "").isEmpty }
    }

    func select(option name: String, value: String, in product: Product) {
        var next = selection
        next[name] = value
        selection = next
        let match = product.variants.first { variant in
            product.options.allSatisfy { option in next[option.name] == variant.value(of: option.name) }
        }
        variant = match
        if let match { quantity = min(quantity, max(1, match.maxQuantity)) }
        showPhoto(of: value, in: product)
    }

    func select(variant chosen: ProductVariant) {
        choose(chosen)
    }

    /// Whether picking `value` for `option` would name a variant that can be bought.
    func isAvailable(option name: String, value: String, in product: Product) -> Bool {
        product.variants.contains { variant in
            variant.availableForSale && variant.value(of: name) == value && product.options.allSatisfy { option in
                option.name == name || selection[option.name] == nil || selection[option.name] == variant.value(of: option.name)
            }
        }
    }

    /// Choosing a colour shows its photo, by the photo's description — the web's rule.
    private func showPhoto(of value: String, in product: Product) {
        if let index = GalleryRules.photoIndex(naming: value, in: product.gallery) {
            imageIndex = index
        }
    }

    /// Into the bag, drawn there at once from the product; true once the
    /// server has it. Only a line with extras waits with a spinner, since the
    /// server prices its extras and it appears with the answer.
    func add(to cart: CartModel, product: Product? = nil) async -> Bool {
        guard let variant, variant.availableForSale else { return false }
        if !addons.isEmpty {
            adding = true
            defer { adding = false }
            return await cart.add(lines: [API.CartLine(variantId: variant.id, quantity: quantity, addonIds: addons.sorted())])
        }
        return await cart.add(variantId: variant.id, quantity: quantity, product: product)
    }

    /// The size guide's answer, chosen: the variant whose size it names.
    func choose(size: String, axis: String, in product: Product) {
        if choosesByOption(product), product.options.contains(where: { $0.name == axis }) {
            select(option: axis, value: size, in: product)
        } else if let match = product.variants.first(where: { $0.title.caseInsensitiveCompare(size) == .orderedSame || $0.value(of: axis)?.caseInsensitiveCompare(size) == .orderedSame }) {
            choose(match)
        }
    }
}

/// What a shelf's count line says: a full department shelf says which
/// hundred it is and of how many (the departments' counts), everything that
/// it is the newest — "100 products" over a department of 143 was not so;
/// anything narrowed, searched or not full says how many it shows.
enum ShelfCount: Equatable {
    case plain(Int)
    case newestOf(Int, total: Int)
    case newest(Int)

    nonisolated static func line(shown: Int, whole: Bool, department: String?, totals: [String: Int]?, page: Int = 100) -> ShelfCount {
        guard whole, shown >= page else { return .plain(shown) }
        guard let department else { return .newest(shown) }
        if let total = totals?[department], total > shown { return .newestOf(shown, total: total) }
        return .plain(shown)
    }
}
