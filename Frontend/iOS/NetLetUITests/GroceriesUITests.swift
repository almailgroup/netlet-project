import XCTest

/// The grocery button, on the owner's word: on top of "Need help?" in the
/// home page's bottom end corner (the right in English, the left in Arabic),
/// gone while the page scrolls down and back on the way up, switching the
/// home tab to NetLet Groceries — grocery products alone — and back.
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

    /// Directly above the assistant's pill, its end edge level with the pill's.
    private func sitsOnTopOfTheAssistant(_ toggle: XCUIElement, app: XCUIApplication, name: String) {
        let assistant = app.buttons.matching(NSPredicate(format: "label BEGINSWITH %@", name)).firstMatch
        XCTAssertTrue(assistant.waitForExistence(timeout: 8), "No assistant button on the home page.")
        XCTAssertLessThan(toggle.frame.maxY, assistant.frame.minY + 1, "The grocery button is not above the assistant's.")
        XCTAssertLessThan(assistant.frame.minY - toggle.frame.maxY, 30, "The grocery button is not right on top of the assistant's.")
        let rightToLeft = toggle.frame.midX < app.windows.firstMatch.frame.midX
        let endGap = rightToLeft ? abs(toggle.frame.minX - assistant.frame.minX) : abs(toggle.frame.maxX - assistant.frame.maxX)
        XCTAssertLessThan(endGap, 4, "The grocery button's end edge is not level with the assistant's.")
    }

    /// A scroll down takes it away with the tab bar; a scroll up brings it back.
    func testItGoesWhileThePageScrollsDown() {
        let app = launch(language: "en")
        let toggle = app.buttons["groceries-switch"]
        XCTAssertTrue(toggle.waitForExistence(timeout: 12), "No grocery button on the home page.")
        app.swipeUp(velocity: .slow)
        XCTAssertTrue(gone(toggle, within: 5), "The grocery button stayed while the page scrolled down.")
        app.swipeDown(velocity: .slow)
        XCTAssertTrue(toggle.waitForExistence(timeout: 5), "The grocery button did not come back on the way up.")
    }

    func testTheGroceryButtonSwitchesToGroceriesAndBack() {
        let app = launch(language: "en")
        let toggle = app.buttons["groceries-switch"]
        XCTAssertTrue(toggle.waitForExistence(timeout: 12), "No grocery button on the home page.")
        XCTAssertEqual(toggle.label, "NetLet Groceries")
        let screen = app.windows.firstMatch.frame
        XCTAssertGreaterThan(toggle.frame.midX, screen.midX, "The grocery button is not at the right.")
        XCTAssertGreaterThan(toggle.frame.midY, screen.height * 0.6, "The grocery button is not at the bottom.")
        sitsOnTopOfTheAssistant(toggle, app: app, name: "Need help?")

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

    func testItSitsAtTheLeftOnTheArabicPage() {
        let app = launch(language: "ar")
        let toggle = app.buttons["groceries-switch"]
        XCTAssertTrue(toggle.waitForExistence(timeout: 12), "No grocery button on the Arabic home page.")
        XCTAssertEqual(toggle.label, "بقالة نت‑لت")
        XCTAssertLessThan(toggle.frame.midX, app.windows.firstMatch.frame.midX, "The grocery button is not at the left in Arabic.")
        sitsOnTopOfTheAssistant(toggle, app: app, name: "تحتاج مساعدة؟")
        toggle.tap()
        XCTAssertTrue(app.otherElements["groceries-home"].waitForExistence(timeout: 10), "The button did not switch to NetLet Groceries in Arabic.")
    }
}
