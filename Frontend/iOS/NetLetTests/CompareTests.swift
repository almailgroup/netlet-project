import XCTest
@testable import NetLet

/// Comparing products: `Shared/commerce/compare.ts` in Swift, on
/// `compare.test.ts`'s own cases, and the specification rows both the product
/// page and the comparison read (`specificationRows`).
final class CompareTests: XCTestCase {
    private func product(_ id: String, kind: String? = "Electronics", sub: String? = nil, price: String = "10.000",
                         options: [[String: Any]] = [], specs: [(String, String, String)] = []) throws -> Product {
        let money = ["amount": price, "currencyCode": "KWD"]
        var body: [String: Any] = [
            "id": id, "handle": "p-\(id)", "title": "Product \(id)", "description": "", "vendorBadges": [String](), "tags": [String](),
            "images": [Any](), "options": options, "variants": [Any](), "priceRange": ["min": money, "max": money],
            "attributes": specs.map { ["namespace": "spec", "key": $0.0, "label": $0.1, "value": $0.2] },
        ]
        if let kind { body["productType"] = kind }
        if let sub { body["subcategory"] = sub }
        return try JSONDecoder().decode(Product.self, from: JSONSerialization.data(withJSONObject: body))
    }

    private func ids(_ list: [CompareRules.Entry]) -> [String] { list.map(\.id) }

    // MARK: Which products are compared

    func testAddsOneAtTheEndAndOneAlreadyThereChangesNothing() throws {
        let one = CompareRules.with([], CompareRules.entry(try product("1"))).list
        XCTAssertEqual(ids(CompareRules.with(one, CompareRules.entry(try product("2"))).list), ["1", "2"])
        let again = CompareRules.with(one, CompareRules.entry(try product("1")))
        XCTAssertEqual(again.list, one)
        XCTAssertFalse(again.full)
    }

    func testAnotherKindOfThingStartsANewComparison() throws {
        let phones = CompareRules.with([CompareRules.entry(try product("1"))], CompareRules.entry(try product("2"))).list
        XCTAssertEqual(CompareRules.with(phones, CompareRules.entry(try product("9", kind: "Style"))).list, [.init(id: "9", kind: "Style")])
    }

    func testAFifthIsRefusedRatherThanDroppingOneTheShopperChose() {
        let four = ["1", "2", "3", "4"].map { CompareRules.Entry(id: $0, kind: "Electronics") }
        XCTAssertEqual(CompareRules.most, 4)
        let fifth = CompareRules.with(four, .init(id: "5", kind: "Electronics"))
        XCTAssertEqual(fifth.list, four)
        XCTAssertTrue(fifth.full)
    }

    func testReadsBackOnlyWhatIsWellFormedOnceEachOfOneKind() {
        let stored = [("1", "Electronics"), ("1", "Electronics"), ("2", "Style"), ("", "Electronics"), ("4", "Electronics")]
            .map { CompareRules.Entry(id: $0.0, kind: $0.1) }
        XCTAssertEqual(ids(CompareRules.clean(stored)), ["1", "4"])
    }

    func testWritesAndReadsItsLink() {
        XCTAssertEqual(CompareRules.path(["12", "40"]), "/compare?ids=12,40")
        XCTAssertEqual(CompareRules.path([]), "/compare")
        XCTAssertEqual(CompareRules.fromLink("12,40,12, 7 ,<b>,1,2,3"), ["12", "40", "7", "1"])
        XCTAssertEqual(CompareRules.fromLink(nil), [])
        XCTAssertEqual(Route.from(link: "https://netlet.net/compare?ids=12,40"), .compare(ids: ["12", "40"]))
        XCTAssertEqual(Route.from(link: "/compare"), .compare(ids: []))
    }

    func testOffersTheSameKindAloneNeverOneAlreadyThere() throws {
        let candidates = [try product("1"), try product("2"), try product("3", kind: "Style"), try product("2"), try product("4")]
        XCTAssertEqual(CompareRules.suggestions([try product("1")], from: candidates).map(\.id), ["2", "4"])
        // A phone beside a phone before a phone beside headphones.
        let mixed = [try product("2", sub: "audio"), try product("3", sub: "phones"), try product("4")]
        XCTAssertEqual(CompareRules.suggestions([try product("1", sub: "phones")], from: mixed).map(\.id), ["3", "2", "4"])
    }

    @MainActor
    func testThePhoneKeepsTheListAndRefusesAFifth() throws {
        let defaults = try XCTUnwrap(UserDefaults(suiteName: "compare-\(UUID().uuidString)"))
        let list = Comparison(defaults: defaults)
        for id in ["1", "2", "3", "4"] { XCTAssertTrue(list.add(try product(id))) }
        XCTAssertFalse(list.add(try product("5")))
        XCTAssertEqual(Comparison(defaults: defaults).ids, ["1", "2", "3", "4"])
        list.keep([])
        XCTAssertEqual(Comparison(defaults: defaults).ids, [])
    }

    // MARK: The rows

    /// Failed on the app's old rows: it knew only the department's own fields
    /// and never their unit, so "12" stood alone beside "12GB".
    func testPutsOneRowsAnswersSideBySideInTheFieldsOwnNameAndUnit() throws {
        let rows = CompareRules.rows([
            try product("1", specs: [("ram", "Ram Size", "12"), ("colour", "Colour", "Blue")]),
            try product("2", specs: [("ram", "Memory (GB)", "12GB")]),
        ], .en)
        let memory = try XCTUnwrap(rows.first { $0.key == "ram" })
        XCTAssertEqual(memory, .init(key: "ram", label: "Memory", values: ["12 GB", "12 GB"], differs: false))
        let colour = try XCTUnwrap(rows.first { $0.values.contains("Blue") })
        XCTAssertEqual(colour.values, ["Blue", nil])
        XCTAssertTrue(colour.differs)
        XCTAssertEqual(try product("1", specs: [("ram", "Ram Size", "12")]).specificationRows(.ar).first?.label, "الذاكرة")
    }

    /// A subcategory's own field is named and given its unit as the department's are.
    func testASubcategorysFieldIsKnownToo() throws {
        let field = try XCTUnwrap(ListingRules.shared.subcategorySchema?["electronics"]?["phones"]?.first { $0.unit != nil && $0.options == nil })
        let row = try XCTUnwrap(try product("1", specs: [(field.key, "As the seller wrote it", "5")]).specificationRows(.ar).first)
        XCTAssertEqual(row.label, field.labelAr)
        XCTAssertEqual(row.value, "5 \(field.unit ?? "")")
    }

    func testOnlyABareNumberTakesTheUnit() {
        XCTAssertEqual(ListingRules.Field.withUnit("12", "GB"), "12 GB")
        XCTAssertEqual(ListingRules.Field.withUnit("12gb", "GB"), "12 GB")
        XCTAssertEqual(ListingRules.Field.withUnit("1TB", "GB"), "1TB")
        XCTAssertEqual(ListingRules.Field.withUnit("about 12", "GB"), "about 12")
        XCTAssertEqual(ListingRules.Field.withUnit("Blue", nil), "Blue")
    }

    func testKeepsARowNoSchemaKnowsByTheSellersLabelWhateverItsCase() throws {
        let rows = CompareRules.rows([
            try product("1", specs: [("x1", "Box Contents", "Cable")]), try product("2", specs: [("y2", "box contents", "Case")]),
        ], .en)
        XCTAssertEqual(rows, [.init(key: "own:box contents", label: "Box Contents", values: ["Cable", "Case"], differs: true)])
    }

    func testLeadsWithTheOptionsAndJoinsAnAnswerGivenTwice() throws {
        let rows = CompareRules.rows([
            try product("1", options: [["name": "Size", "values": ["S", "M"]]], specs: [("x", "Fit", "Loose"), ("y", "Fit", "Long")]),
            try product("2", options: [["name": "size", "values": ["M"]]]),
        ], .en)
        XCTAssertEqual(rows.map(\.label), ["Size", "Fit"])
        XCTAssertEqual(rows[0].values, ["S, M", "M"])
        XCTAssertTrue(rows[0].differs)
        XCTAssertEqual(rows[1].values, ["Loose, Long", nil])
    }

    func testCountsAMissingAnswerAsADifferenceAndSpacingAndCaseAsNone() {
        XCTAssertFalse(CompareRules.differs(["12 GB", "12gb"]))
        XCTAssertTrue(CompareRules.differs(["12 GB", nil]))
    }

    func testNamesTheCheapestAndNobodyWhenTheyCostTheSame() throws {
        XCTAssertEqual(CompareRules.cheapest([try product("1", price: "30.000"), try product("2", price: "9.500"), try product("3", price: "9.500")]), [1, 2])
        XCTAssertEqual(CompareRules.cheapest([try product("1"), try product("2")]), [])
        XCTAssertEqual(CompareRules.cheapest([try product("1")]), [])
    }

    // MARK: The recorded comparison, and a page with one price

    func testTheRecordedComparisonDecodes() async throws {
        let demo = TRPCClient(configuration: Fixtures.client.configuration, transport: DemoTransport(variant: "compare"))
        let found = try await demo.call(API.productsByIds, .init(ids: ["49", "50", "53"], locale: "en"))
        XCTAssertEqual(found.map(\.id), ["49", "50", "53"])
        let rows = CompareRules.rows(Array(found.prefix(2)), .en)
        let memory = rows.first { $0.key == "ram" }
        XCTAssertEqual(memory?.values, ["12 GB", "12 GB"])
        let related = try await demo.call(API.relatedProducts, .init(id: "49", locale: "en"))
        XCTAssertFalse(CompareRules.suggestions(Array(found.prefix(1)), from: related).isEmpty)
    }

    /// Failed before: a page whose products all cost the same offered a price
    /// filter with nothing to choose between.
    func testOnePriceIsNoFilter() throws {
        XCTAssertNil(Facets([try product("1"), try product("2")]).priceBounds)
        let two = Facets([try product("1", price: "95.000"), try product("2", price: "120.000")]).priceBounds
        XCTAssertEqual(two?.min, 95)
        XCTAssertEqual(two?.max, 120)
    }
}
