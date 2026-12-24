import XCTest
@testable import NetLet

/// What a page is about is looked for over everything on sale, never among
/// the shop's newest hundred (`Backend/src/services/wholeShelf.test.ts` is
/// the server's half): a saving, a brand or a season's product older than
/// that was on no page at all, and "Newest first" was the oldest first.
@MainActor
final class WholeShopShelfTests: XCTestCase {
    private func hundred(brand: String? = nil) throws -> [Product] {
        try (1...BrowseModel.pageSize).map { try madeProduct("n\($0)", brand: brand) }
    }

    func testNewestFirstGoesByTheDayAListingChanged() throws {
        let older = try madeProduct("1", updatedAt: "2026-11-02T08:00:00.000Z")
        let newer = try madeProduct("2", updatedAt: "2026-12-01T08:00:00.000Z")
        let same = try madeProduct("3", updatedAt: "2026-12-01T08:00:00.000Z")
        XCTAssertEqual(ProductSort.newest.apply(to: [older, newer, same]).map(\.id), ["2", "3", "1"])
        // The server answers newest first, so a list with no dates is in that order already.
        let undated = [try madeProduct("a"), try madeProduct("b"), try madeProduct("c")]
        XCTAssertEqual(ProductSort.newest.apply(to: undated).map(\.id), ["a", "b", "c"])
    }

    func testNewArrivalsOpenOnTheNewest() throws {
        let catalogue = [try madeProduct("new"), try madeProduct("middle"), try madeProduct("old")]
        XCTAssertEqual(HomeShelf.shelves(catalogue, bestsellers: [], occasionsDrawn: false).newest.map(\.id), ["new", "middle", "old"])
    }

    /// A saving says nothing about when its listing last changed.
    func testTheDealsAreChosenFromTheWholeShop() throws {
        let catalogue = try (1...24).map { try madeProduct("n\($0)") }
        let savings = try (1...4).map { try madeProduct("s\($0)", was: "120.000") }
        XCTAssertEqual(HomeShelf.shelves(catalogue, bestsellers: [], occasionsDrawn: false).deals, [])
        let shelves = HomeShelf.shelves(catalogue, bestsellers: [], occasionsDrawn: false, savings: savings)
        XCTAssertEqual(shelves.deals.map(\.id), ["s1", "s2", "s3", "s4"])
        XCTAssertEqual(shelves.newest.map(\.id), catalogue.map(\.id), "New arrivals is still the newest alone")
        // A saving that is among the newest too is one product.
        let both = HomeShelf.shelves(savings + catalogue, bestsellers: [], occasionsDrawn: false, savings: savings)
        XCTAssertEqual(both.deals.map(\.id), ["s1", "s2", "s3", "s4"])
    }

    /// What a store tagged for a season may be older than the newest two dozen.
    func testASeasonIsChosenFromEverythingTagged() throws {
        let catalogue = try (1...24).map { try madeProduct("n\($0)") }
        let tagged = try (1...4).map { try madeProduct("w\($0)", tags: ["Winter"]) }
        let always = Occasion(slug: "winter", label: "occasion.winter", tags: ["winter"],
                              window: .init(calendar: "gregorian", from: [1, 1], to: [12, 31]))
        var live = LiveOccasions(ready: true, occasions: [], replaced: [])
        XCTAssertEqual(HomeShelf.shelves(catalogue, bestsellers: [], occasions: [always], curated: live).occasions, [])
        live.tagged = tagged
        let shelves = HomeShelf.shelves(catalogue, bestsellers: [], occasions: [always], curated: live)
        XCTAssertEqual(shelves.occasions.first?.products.map(\.id), ["w1", "w2", "w3", "w4"])
    }

    /// Nothing is said about what is not narrowed, so a department's address
    /// is the one it always had and the kept shelves (`ShelfMemory`) still answer.
    func testAShelfIsAskedForWithOnlyWhatItIsAbout() throws {
        let plain = try TRPCClient.encodeInput(ShelfAsk(department: "electronics").input(first: 100, language: .en))
        let before = try TRPCClient.encodeInput(API.ProductList(first: 100, collectionHandle: "electronics", locale: "en"))
        XCTAssertEqual(plain, before)
        let deals = try TRPCClient.encodeInput(ShelfAsk.deals.input(first: 36, language: .ar))
        XCTAssertTrue(deals.contains(#""onOffer":true"#), deals)
        XCTAssertFalse(deals.contains("brands"), deals)
        XCTAssertFalse(deals.contains("occasions"), deals)
        let brand = try TRPCClient.encodeInput(ShelfAsk(brands: ["Dolce, Co"], occasion: "winter").input(first: 100, language: .en))
        XCTAssertTrue(brand.contains(#""brands":["Dolce, Co"]"#), brand)
        XCTAssertTrue(brand.contains(#""occasions":["winter"]"#), brand)
    }

    func testEachPageAsksForWhatItIsAbout() async {
        let catalog = FakeCatalogService()
        await BrowseModel(source: .shelf(slug: nil, view: .deals), catalog: catalog).load(language: .en)
        await BrowseModel(source: .shelf(slug: nil, view: .all), catalog: catalog, occasion: "winter").load(language: .en)
        await BrowseModel(source: .shelf(slug: "style", view: .refurbished), catalog: catalog).load(language: .en)
        XCTAssertEqual(catalog.asks, [.deals, ShelfAsk(occasion: "winter"), ShelfAsk(department: "style", refurbished: true)])
    }

    /// A brand's page, and a brand ticked over a full page, are asked of the
    /// whole shop; what comes back joins the page, each product once.
    func testABrandOlderThanTheNewestHundredIsFound() async throws {
        let catalog = FakeCatalogService()
        let ours = try madeProduct("old", brand: "Nura")
        var page = try hundred()
        page[0] = try madeProduct("n1", brand: "Nura")
        catalog.answers[ShelfAsk()] = page
        catalog.answers[ShelfAsk(brands: ["Nura"])] = [page[0], ours]

        let model = BrowseModel(source: .shelf(slug: nil, view: .brand("Nura")), catalog: catalog)
        await model.load(language: .en)
        XCTAssertEqual(model.shown.map(\.id), ["n1"])
        await model.loadNarrowed(language: .en)
        XCTAssertEqual(model.shown.map(\.id), ["n1", "old"])
        XCTAssertFalse(model.looking)

        // Asked once for one question, and what it found goes with the tick.
        await model.loadNarrowed(language: .en)
        XCTAssertEqual(catalog.asks, [ShelfAsk(), ShelfAsk(brands: ["Nura"])])
        model.filters.brands = []
        XCTAssertEqual(model.shown.count, BrowseModel.pageSize)
        XCTAssertNil(model.narrowedAsk)
    }

    /// "On offer" ticked over a department asks for that department's savings.
    func testOnOfferOverADepartmentAsksForItsSavings() async throws {
        let catalog = FakeCatalogService()
        let ask = ShelfAsk(department: "electronics", onOffer: true)
        catalog.answers[ShelfAsk(department: "electronics")] = try hundred()
        catalog.answers[ask] = [try madeProduct("saving", was: "150.000")]
        let model = BrowseModel(source: .shelf(slug: "electronics", view: .all), catalog: catalog)
        await model.load(language: .en)
        model.filters.onOffer = true
        await model.loadNarrowed(language: .en)
        XCTAssertEqual(model.shown.map(\.id), ["saving"])
    }

    /// A page that came back short of its hundred holds everything there is.
    func testAShortPageAsksNothingMore() async throws {
        let catalog = FakeCatalogService()
        catalog.answers[ShelfAsk()] = [try madeProduct("1", brand: "Nura")]
        let model = BrowseModel(source: .shelf(slug: nil, view: .brand("Nura")), catalog: catalog)
        await model.load(language: .en)
        await model.loadNarrowed(language: .en)
        XCTAssertEqual(catalog.asks, [ShelfAsk()])
        XCTAssertEqual(model.shown.map(\.id), ["1"])
        XCTAssertFalse(model.looking)
    }

    /// A question that got no answer is not "no products match".
    func testABrandThatCouldNotBeLookedForSaysSo() async throws {
        let catalog = FakeCatalogService()
        catalog.answers[ShelfAsk()] = try hundred()
        catalog.failing = [ShelfAsk(brands: ["Nura"])]
        let model = BrowseModel(source: .shelf(slug: nil, view: .brand("Nura")), catalog: catalog)
        await model.load(language: .en)
        await model.loadNarrowed(language: .en)
        XCTAssertEqual(model.narrowFailure, .offline)
        XCTAssertFalse(model.looking)
        catalog.failing = []
        catalog.answers[ShelfAsk(brands: ["Nura"])] = [try madeProduct("old", brand: "Nura")]
        await model.loadNarrowed(language: .en)
        XCTAssertNil(model.narrowFailure)
        XCTAssertEqual(model.shown.map(\.id), ["old"])
    }

    func testAProductsRelatedOnesAreTheServersOwnAnswer() async throws {
        let related = try await Fixtures.client.call(API.relatedProducts, .init(id: "216", locale: "en"))
        XCTAssertEqual(related.map(\.id), ["342", "341", "348", "346"])
        XCTAssertTrue(related.allSatisfy { $0.subcategory == "phones" })
    }

    /// The website's own addresses: `Shared/commerce/browse.ts` writes a comma
    /// inside a name as `%2C`, and the address escapes that once more.
    func testAnAddressNamesOnePageOfTheShop() {
        XCTAssertEqual(Route.from(link: "/category/all?brand=Nura"), .brand(name: "Nura"))
        XCTAssertEqual(Route.from(link: "/category/all?brand=Dolce%252C+Co"), .brand(name: "Dolce, Co"))
        XCTAssertEqual(Route.from(link: "/category/all?brand=100%2525"), .brand(name: "100%"))
        XCTAssertEqual(Route.from(link: "/category/all?brand=Acme+Home"), .brand(name: "Acme Home"))
        XCTAssertEqual(Route.names(in: "Dolce%2C Co,Nura, ,"), ["Dolce, Co", "Nura"])
        XCTAssertEqual(Route.from(link: "/category/all?sort=newest"), .newest)
        XCTAssertEqual(Route.from(link: "/category/all?offer=1"), .tab(.deals))
        XCTAssertEqual(Route.from(link: "/category/electronics?offer=1"), .dealsIn(department: "electronics", sub: nil))
        XCTAssertEqual(Route.from(link: "/category/electronics?sub=phones&offer=1"), .dealsIn(department: "electronics", sub: "phones"))
        XCTAssertEqual(Route.from(link: "/category/all?q=smart+watch"), .search(query: "smart watch"))
    }
}
