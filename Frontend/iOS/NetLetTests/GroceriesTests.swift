import XCTest
@testable import NetLet

/// NetLet Groceries' shelf (`commerce.groceries`), recorded off a real server:
/// the grocery products alone, each with its aisle, and the rule that picks
/// what a page shows (`GroceryAisles`).
@MainActor
final class GroceriesTests: XCTestCase {
    private func shelf() async throws -> GroceryShelf {
        try await Fixtures.client.call(API.groceries, .init(locale: "en"))
    }

    func testTheRecordedShelfIsGroceriesWithTheirAisles() async throws {
        let shelf = try await shelf()
        XCTAssertFalse(shelf.products.isEmpty)
        let grocery = try XCTUnwrap(ReferenceData.shared.department(slug: "grocery"))
        XCTAssertTrue(Set(shelf.aisles.values).isSubset(of: Set(grocery.subs.map(\.slug))), "every aisle is one of the grocery department's own")
        XCTAssertTrue(shelf.products.allSatisfy { $0.productType == nil }, "a grocery product is on sale under no department")
    }

    func testTheAislesAreCountedInTheDepartmentsOrder() async throws {
        let shelf = try await shelf()
        let order = try XCTUnwrap(ReferenceData.shared.department(slug: "grocery")).subs.map(\.slug)
        let counted = GroceryAisles.counted(shelf, order: order)
        XCTAssertEqual(counted.map(\.slug), order.filter { slug in shelf.aisles.values.contains(slug) })
        XCTAssertEqual(counted.reduce(0) { $0 + $1.count }, shelf.aisles.count)
    }

    func testAnAisleAndTheWordsTypedNarrowThePage() async throws {
        let shelf = try await shelf()
        XCTAssertEqual(GroceryAisles.products(shelf, aisle: nil, term: "").count, shelf.products.count)
        let dairy = GroceryAisles.products(shelf, aisle: "dairy", term: "")
        XCTAssertFalse(dairy.isEmpty)
        XCTAssertTrue(dairy.allSatisfy { shelf.aisles[$0.id] == "dairy" })
        let milk = GroceryAisles.products(shelf, aisle: nil, term: "milk")
        XCTAssertTrue(milk.contains { $0.title.localizedCaseInsensitiveContains("milk") })
        XCTAssertTrue(GroceryAisles.products(shelf, aisle: "fresh", term: "milk").isEmpty, "no milk among the fruit and vegetables")
    }

    func testTheModelReadsTheShelfOnce() async throws {
        let model = GroceriesModel(api: Fixtures.client)
        await model.load(language: .en)
        XCTAssertNotNil(model.state.value)
        model.aisle = "dairy"
        await model.load(language: .en, force: true)
        XCTAssertEqual(model.aisle, "dairy", "an aisle that still holds something stays chosen")
    }
}
