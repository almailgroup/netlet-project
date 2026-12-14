import XCTest

/// Auto purchase on the Profile tab, from the recording: a weekly plan whose
/// last run left the eggs out at a higher price, offering to accept it, and a
/// paused plan named by its one product — in Arabic by the product's Arabic
/// title, the page's language.
final class AutoPurchaseUITests: XCTestCase {
    override func setUp() {
        continueAfterFailure = false
    }

    private func launch(language: String) -> XCUIApplication {
        let app = XCUIApplication()
        app.launchArguments = ["-NetLetDemo", "YES", "-NetLetDemoAs", "shopper", "-netlet.language", language, "-NetLetUITest", "YES", "-NetLetOpen", "autoPurchase"]
        app.launch()
        return app
    }

    private func any(_ app: XCUIApplication, containing words: String) -> XCUIElement {
        app.descendants(matching: .any).matching(NSPredicate(format: "label CONTAINS[c] %@", words)).firstMatch
    }

    /// Whether something is on the page, scrolling down to it if it is below the screen.
    private func found(_ element: XCUIElement, in app: XCUIApplication) -> Bool {
        for _ in 0..<5 {
            if element.waitForExistence(timeout: 3) { return true }
            app.swipeUp()
        }
        return element.exists
    }

    func testThePlansSayWhatTheNextRunLeavesOut() {
        let app = launch(language: "en")
        XCTAssertTrue(any(app, containing: "Medjool dates 1kg").waitForExistence(timeout: 15), "The paused plan is not named by its product. The app noted: \(app.noted)")
        XCTAssertTrue(any(app, containing: "Paused").exists, "The paused plan does not say so.")
        XCTAssertTrue(found(any(app, containing: "Weekly groceries"), in: app), "The weekly plan is not drawn.")
        XCTAssertTrue(found(any(app, containing: "The price rose"), in: app), "The eggs' higher price is not said.")
        XCTAssertTrue(found(app.buttons.matching(NSPredicate(format: "label BEGINSWITH %@", "Accept")).firstMatch, in: app), "No way to accept the new price.")
    }

    func testTheArabicPageNamesProductsInArabic() {
        let app = launch(language: "ar")
        XCTAssertTrue(any(app, containing: "تمر مجدول").waitForExistence(timeout: 15), "The paused plan is not named by its Arabic title. The app noted: \(app.noted)")
        XCTAssertTrue(found(any(app, containing: "Weekly groceries"), in: app), "The weekly plan is not drawn in Arabic.")
        XCTAssertTrue(found(any(app, containing: "حليب كامل الدسم"), in: app), "An item is not named by its Arabic title.")
        XCTAssertFalse(any(app, containing: "Full cream milk").exists, "An item is named in English on the Arabic page.")
        XCTAssertFalse(any(app, containing: "Free-range eggs").exists, "A run names what it left out in English on the Arabic page.")
    }
}
