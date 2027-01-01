import XCTest
@testable import NetLet

/// The bag's summary says Free for a delivery that costs nothing, on the
/// owner's word: drawn by store, it printed the sum as it was, and a whole
/// dinar loses its decimals, so free delivery read "KWD 0".
final class CartSummaryTests: XCTestCase {
    /// "Picked for you" says what it learned from by each department's or
    /// occasion's own name, the web's `shownTerm`, on its cases.
    func testATasteTermIsSaidByItsOwnName() {
        let departments = ReferenceData.shared.departments
        let occasions = ReferenceData.shared.occasions
        XCTAssertEqual(TasteWords.key(for: "home & kitchen", departments: departments, occasions: occasions), "category.homeKitchen")
        XCTAssertEqual(TasteWords.key(for: "Electronics", departments: departments, occasions: occasions), "category.electronics")
        XCTAssertEqual(TasteWords.key(for: "back to school", departments: departments, occasions: occasions), "occasion.backToSchool")
        XCTAssertEqual(TasteWords.key(for: "العودة إلى المدارس", departments: departments, occasions: occasions), "occasion.backToSchool")
        XCTAssertNil(TasteWords.key(for: "eid", departments: departments, occasions: occasions), "two occasions share it")
        XCTAssertNil(TasteWords.key(for: "handmade", departments: departments, occasions: occasions))
        // Each card's own reason: "Tools & Home Improvement" stood in English on the Arabic page.
        XCTAssertEqual(TasteWords.reasonKey("taste.becauseType", value: "Tools & Home Improvement", departments: departments, occasions: occasions), "category.tools")
        XCTAssertNil(TasteWords.reasonKey("taste.becauseVendor", value: "Baby", departments: departments, occasions: occasions), "a store's name is a name")
    }

    /// A list in a sentence takes the page's own comma, the web's
    /// `listText`: three sentences joined with ", " on the Arabic page.
    @MainActor
    func testAListTakesThePagesComma() {
        let english = LanguageSettings(defaults: UserDefaults(suiteName: "CartSummaryTests-list-en")!)
        english.set(.en)
        XCTAssertEqual(english.list(["Catalogue", "Orders"]), "Catalogue, Orders")
        let arabic = LanguageSettings(defaults: UserDefaults(suiteName: "CartSummaryTests-list-ar")!)
        arabic.set(.ar)
        XCTAssertEqual(arabic.list(["الكتالوج", "الطلبات"]), "الكتالوج، الطلبات")
        XCTAssertEqual(arabic.list(["Acme Home"]), "Acme Home")
    }

    @MainActor
    func testNothingToPayForDeliveryReadsFree() {
        let english = LanguageSettings(defaults: UserDefaults(suiteName: "CartSummaryTests-en")!)
        english.set(.en)
        let none = SummaryCard.deliveryValue(.zero, english)
        XCTAssertEqual(none.text, "Free")
        XCTAssertTrue(none.free)
        XCTAssertNotEqual(none.text, Money.zero.formatted(.en), "zero is never printed as a figure")
        // A store's own free delivery is Free whatever its fee says.
        let waived = SummaryCard.deliveryValue(Money(fils: 1_000), free: true, english)
        XCTAssertEqual(waived.text, "Free")
        XCTAssertTrue(waived.free)
    }

    @MainActor
    func testADeliveryThatCostsSomethingIsItsFigure() {
        let english = LanguageSettings(defaults: UserDefaults(suiteName: "CartSummaryTests-fee")!)
        english.set(.en)
        let fee = SummaryCard.deliveryValue(Money(fils: 750), english)
        XCTAssertFalse(fee.free)
        XCTAssertTrue(fee.text.contains("0.750"), fee.text)
    }

    /// The recorded bag: two of a rice at 4.750 with RICE10 taking 0.950 off,
    /// so it saves the code's figure and nothing else.
    func testABagSavesWhatItsCodesTakeOff() async throws {
        let read = try await Fixtures.client.call(API.cart, .init(cartId: "demo"))
        let cart = try XCTUnwrap(read)
        XCTAssertEqual(cart.codeDiscount?.fils, 950)
        XCTAssertEqual(cart.savings.fils, 950)
    }

    /// An agreed price below the shelf's saves the difference on every unit,
    /// a line left out of this checkout saves nothing, and a member's free
    /// delivery is counted with the rest.
    func testALinesOwnPriceCountsPerUnitAndOnlyWhileChosen() async throws {
        let read = try await Fixtures.client.call(API.cart, .init(cartId: "demo"))
        var cart = try XCTUnwrap(read)
        let line = try XCTUnwrap(cart.items.first)
        XCTAssertEqual(line.unitPrice.fils, 4_750)
        XCTAssertEqual(line.quantity, 2)
        cart.items[0].agreedFrom = Money(fils: 5_000)
        cart.items[0].priceReason = "agreed"
        XCTAssertEqual(cart.savings.fils, 950 + 250 * 2, "the code and 0.250 a unit on two")
        // A shelf price at or under what is charged is no saving.
        cart.items[0].agreedFrom = Money(fils: 4_750)
        XCTAssertEqual(cart.savings.fils, 950)
        cart.items[0].agreedFrom = Money(fils: 5_000)
        cart.items[0].chosen = false
        XCTAssertEqual(cart.savings.fils, 950, "a line left out saves nothing; the code's figure is the server's")
    }

    @MainActor
    func testFreeIsSaidInArabicToo() {
        let arabic = LanguageSettings(defaults: UserDefaults(suiteName: "CartSummaryTests-ar")!)
        arabic.set(.ar)
        let none = SummaryCard.deliveryValue(.zero, arabic)
        XCTAssertTrue(none.free)
        XCTAssertEqual(none.text, arabic.t("cart.deliveryFree"))
        XCTAssertNotEqual(none.text, "Free")
    }
}
