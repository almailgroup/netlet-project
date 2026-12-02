import XCTest

/// The grocery button, on the owner's word: in the home page's bottom start
/// corner (the left in English, the right in Arabic), switching the home tab
/// to NetLet Groceries — grocery products alone — and back.
final class GroceriesUITests: XCTestCase {
    override func setUp() {
        continueAfterFailure = false
    }

    private func launch(language: String) -> XCUIApplication {
        let app = XCUIApplication()
        app.launchArguments = ["-NetLetDemo", "YES", "-netlet.language", language, "-NetLetUITest", "YES", "-NetLetOpen", "home"]
        app.launch()
        return app
    }

    /// Waits for an element to go, the way the other UI tests do.
    private func gone(_ element: XCUIElement, within timeout: TimeInterval) -> Bool {
        let wait = XCTNSPredicateExpectation(predicate: NSPredicate(format: "exists == false"), object: element)
        return XCTWaiter().wait(for: [wait], timeout: timeout) == .completed
    }

    private func any(_ app: XCUIApplication, containing words: String) -> XCUIElement {
        app.descendants(matching: .any).matching(NSPredicate(format: "label CONTAINS[c] %@", words)).firstMatch
    }

    func testTheGroceryButtonSwitchesToGroceriesAndBack() {
        let app = launch(language: "en")
        let toggle = app.buttons["groceries-switch"]
        XCTAssertTrue(toggle.waitForExistence(timeout: 12), "No grocery button on the home page.")
        XCTAssertEqual(toggle.label, "NetLet Groceries")
        let screen = app.windows.firstMatch.frame
        XCTAssertLessThan(toggle.frame.midX, screen.midX, "The grocery button is not at the left.")
        XCTAssertGreaterThan(toggle.frame.midY, screen.height * 0.6, "The grocery button is not at the bottom.")

        toggle.tap()
        XCTAssertTrue(app.otherElements["groceries-home"].waitForExistence(timeout: 10), "The button did not switch to NetLet Groceries.")
        XCTAssertTrue(any(app, containing: "Full cream milk").waitForExistence(timeout: 10), "NetLet Groceries shows no groceries.")
        XCTAssertFalse(any(app, containing: "dishdasha").exists, "NetLet Groceries shows a product that is not a grocery.")
        XCTAssertEqual(app.buttons["groceries-switch"].label, "Back to NetLet")

        // An aisle narrows the page to what is in it.
        let dairy = app.buttons.matching(NSPredicate(format: "label BEGINSWITH %@", "Dairy & eggs")).firstMatch
        XCTAssertTrue(dairy.waitForExistence(timeout: 5), "No Dairy & eggs aisle.")
        dairy.tap()
        XCTAssertTrue(any(app, containing: "Full cream milk").waitForExistence(timeout: 5))
        XCTAssertTrue(gone(any(app, containing: "Bananas"), within: 5), "The aisle did not narrow the page.")

        app.buttons["groceries-switch"].tap()
        XCTAssertTrue(gone(app.otherElements["groceries-home"], within: 10), "The button did not switch back to NetLet.")
        XCTAssertEqual(app.buttons["groceries-switch"].label, "NetLet Groceries")
    }

    func testItSitsAtTheRightOnTheArabicPage() {
        let app = launch(language: "ar")
        let toggle = app.buttons["groceries-switch"]
        XCTAssertTrue(toggle.waitForExistence(timeout: 12), "No grocery button on the Arabic home page.")
        XCTAssertEqual(toggle.label, "بقالة نت‑لت")
        XCTAssertGreaterThan(toggle.frame.midX, app.windows.firstMatch.frame.midX, "The grocery button is not at the right in Arabic.")
        toggle.tap()
        XCTAssertTrue(app.otherElements["groceries-home"].waitForExistence(timeout: 10), "The button did not switch to NetLet Groceries in Arabic.")
    }
}
