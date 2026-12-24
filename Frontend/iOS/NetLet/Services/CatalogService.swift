import Foundation

/// What a shelf is about — the web's `browseShelfInputs`: a department, one of
/// its subcategories, the refurbished section, the shop's savings, some brands
/// or an occasion. The server looks for it over everything on sale; narrowed
/// on the phone from the shop's newest hundred, a saving, a brand or a phone
/// older than that was on no page at all.
struct ShelfAsk: Hashable, Sendable {
    /// The department's slug; nil for the whole shop.
    var department: String?
    /// One of its subcategories.
    var sub: String?
    var refurbished = false
    var onOffer = false
    var brands: [String] = []
    /// An occasion's address: what the stores tagged for it.
    var occasion: String?

    /// The shop's savings, the deepest first.
    static let deals = ShelfAsk(onOffer: true)

    /// As the server is asked, saying nothing about what is not narrowed, so
    /// a plain department's address is the one it always had (`ShelfMemory`).
    func input(first: Int, language: Language) -> API.ProductList {
        API.ProductList(
            first: first, collectionHandle: department, locale: language.rawValue,
            condition: refurbished ? "refurbished" : nil, subcategory: sub,
            onOffer: onOffer ? true : nil, brands: brands.isEmpty ? nil : brands, occasions: occasion.map { [$0] }
        )
    }
}

/// The shop's shelves: products, one product, what each department holds, and search.
protocol CatalogServicing: Sendable {
    func products(first: Int, department: String?, language: Language) async throws -> [Product]
    /// A shelf looked for over everything on sale (`ShelfAsk`).
    func shelf(_ ask: ShelfAsk, first: Int, language: Language) async throws -> [Product]
    /// Others of a product's kind, for the foot of its page.
    func related(id: String, language: Language) async throws -> [Product]
    /// The refurbished section's shelf (`condition: "refurbished"`), apart from the new shop.
    func refurbished(first: Int, department: String?, language: Language) async throws -> [Product]
    /// How many refurbished products there are, and in each department.
    func refurbishedSummary() async throws -> RefurbishedSummary
    func product(handle: String, language: Language) async throws -> Product?
    func departmentCounts() async throws -> [String: Int]
    func search(_ query: String, department: String?, limit: Int, language: Language) async throws -> SearchResult
    func bestsellers(language: Language) async throws -> [Product]
    func trending(language: Language) async throws -> [Product]
    func stores(language: Language) async throws -> [StoreCard]
    func store(slug: String, language: Language) async throws -> StorePage?
    func brands() async throws -> [BrandCount]
    func contact() async throws -> ShopContact
    /// NetLet's own occasions running today, for the home page.
    func liveOccasions(language: Language) async throws -> LiveOccasions
    /// One occasion's page, by its address.
    func occasionPage(slug: String, language: Language) async throws -> OccasionPage
    /// The stores that sell in a department, or one of its subcategories, the
    /// one selling the most first (`commerce.storesSelling`).
    func storesSelling(department: String, sub: String?, language: Language) async throws -> [StoreCard]

    /// Today's answers to the same calls, kept on the phone (`ShelfMemory`):
    /// drawn at once while the calls are asked again. Nil when there is none.
    func rememberedProducts(first: Int, department: String?, language: Language) -> [Product]?
    /// A shelf as it was last asked for, a subcategory's filters' answers with it.
    func rememberedShelf(_ ask: ShelfAsk, first: Int, language: Language) -> [Product]?
    func rememberedBestsellers(language: Language) -> [Product]?
    func rememberedTrending(language: Language) -> [Product]?
    func rememberedDepartmentCounts() -> [String: Int]?
    func rememberedStores(language: Language) -> [StoreCard]?
    func rememberedBrands() -> [BrandCount]?
    func rememberedLiveOccasions(language: Language) -> LiveOccasions?
    /// The home page's big tile's pictures, as NetLet's administrator uploaded them.
    func frontBanners() async throws -> [FrontBanner]
    func rememberedFrontBanners() -> [FrontBanner]?
}

/// A stand-in remembers nothing, has curated no occasion and sells nothing refurbished.
extension CatalogServicing {
    func shelf(_ ask: ShelfAsk, first: Int, language: Language) async throws -> [Product] {
        try await products(first: first, department: ask.department, language: language)
    }
    func related(id: String, language: Language) async throws -> [Product] { [] }
    func refurbished(first: Int, department: String?, language: Language) async throws -> [Product] { [] }
    func refurbishedSummary() async throws -> RefurbishedSummary { .none }
    func liveOccasions(language: Language) async throws -> LiveOccasions { .empty }
    func occasionPage(slug: String, language: Language) async throws -> OccasionPage { .empty }
    func storesSelling(department: String, sub: String?, language: Language) async throws -> [StoreCard] { [] }
    func rememberedLiveOccasions(language: Language) -> LiveOccasions? { nil }
    func rememberedProducts(first: Int, department: String?, language: Language) -> [Product]? { nil }
    func rememberedShelf(_ ask: ShelfAsk, first: Int, language: Language) -> [Product]? { nil }
    func rememberedBestsellers(language: Language) -> [Product]? { nil }
    func rememberedTrending(language: Language) -> [Product]? { nil }
    func rememberedDepartmentCounts() -> [String: Int]? { nil }
    func rememberedStores(language: Language) -> [StoreCard]? { nil }
    func rememberedBrands() -> [BrandCount]? { nil }
    func frontBanners() async throws -> [FrontBanner] { [] }
    func rememberedFrontBanners() -> [FrontBanner]? { nil }
}

struct CatalogService: CatalogServicing {
    let client: TRPCClient

    func products(first: Int, department: String?, language: Language) async throws -> [Product] {
        try await client.call(API.products, .init(first: first, collectionHandle: department, locale: language.rawValue))
    }

    func refurbished(first: Int, department: String?, language: Language) async throws -> [Product] {
        try await client.call(API.products, .init(first: first, collectionHandle: department, locale: language.rawValue, condition: "refurbished"))
    }

    func shelf(_ ask: ShelfAsk, first: Int, language: Language) async throws -> [Product] {
        try await client.call(API.products, ask.input(first: first, language: language))
    }

    func related(id: String, language: Language) async throws -> [Product] {
        try await client.call(API.relatedProducts, .init(id: id, locale: language.rawValue))
    }

    func refurbishedSummary() async throws -> RefurbishedSummary {
        try await client.call(API.refurbishedSummary)
    }

    func product(handle: String, language: Language) async throws -> Product? {
        try await client.call(API.product, .init(handle: handle, locale: language.rawValue))
    }

    func departmentCounts() async throws -> [String: Int] {
        try await client.call(API.departmentCounts)
    }

    func search(_ query: String, department: String?, limit: Int, language: Language) async throws -> SearchResult {
        // With the stores that sell what matched: the results page and the
        // search sheet both draw them first, on the owner's word.
        try await client.call(API.search, .init(q: query, department: department, locale: language.rawValue, limit: limit, stores: true))
    }

    func bestsellers(language: Language) async throws -> [Product] {
        try await client.call(API.bestsellers, .init(locale: language.rawValue))
    }

    func trending(language: Language) async throws -> [Product] {
        try await client.call(API.trending, .init(locale: language.rawValue))
    }

    func stores(language: Language) async throws -> [StoreCard] {
        try await client.call(API.stores, .init(locale: language.rawValue))
    }

    func store(slug: String, language: Language) async throws -> StorePage? {
        try await client.call(API.store, .init(slug: slug, locale: language.rawValue))
    }

    func brands() async throws -> [BrandCount] {
        try await client.call(API.brands)
    }

    func storesSelling(department: String, sub: String?, language: Language) async throws -> [StoreCard] {
        try await client.call(API.storesSelling, .init(department: department, sub: sub, locale: language.rawValue))
    }

    func contact() async throws -> ShopContact {
        try await client.call(API.contact)
    }

    func liveOccasions(language: Language) async throws -> LiveOccasions {
        try await client.call(API.liveOccasions, .init(locale: language.rawValue))
    }

    func occasionPage(slug: String, language: Language) async throws -> OccasionPage {
        try await client.call(API.occasionPage, .init(slug: slug, locale: language.rawValue))
    }

    func rememberedLiveOccasions(language: Language) -> LiveOccasions? {
        client.remembered(API.liveOccasions, .init(locale: language.rawValue))
    }

    func rememberedProducts(first: Int, department: String?, language: Language) -> [Product]? {
        client.remembered(API.products, .init(first: first, collectionHandle: department, locale: language.rawValue))
    }

    func rememberedShelf(_ ask: ShelfAsk, first: Int, language: Language) -> [Product]? {
        client.remembered(API.products, ask.input(first: first, language: language))
    }

    func rememberedBestsellers(language: Language) -> [Product]? {
        client.remembered(API.bestsellers, .init(locale: language.rawValue))
    }

    func rememberedTrending(language: Language) -> [Product]? {
        client.remembered(API.trending, .init(locale: language.rawValue))
    }

    func rememberedDepartmentCounts() -> [String: Int]? {
        client.remembered(API.departmentCounts)
    }

    func rememberedStores(language: Language) -> [StoreCard]? {
        client.remembered(API.stores, .init(locale: language.rawValue))
    }

    func rememberedBrands() -> [BrandCount]? {
        client.remembered(API.brands)
    }

    func frontBanners() async throws -> [FrontBanner] {
        try await client.call(API.frontBanners)
    }

    func rememberedFrontBanners() -> [FrontBanner]? {
        client.remembered(API.frontBanners)
    }
}
