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

    /// Presses the switch and waits for NetLet Groceries to open, or to close.
    /// iOS run 50045660168 failed here once: the recording showed the button
    /// dim under the press and nothing switch, the same press passing in the
    /// Arabic test beside it. The app notes each press of the switch (under
    /// `-NetLetUITest`), as the category tiles do, so a press it never saw is
    /// pressed once more and noted, and one it saw that switched nothing fails
    /// with what it saw.
    private func pressSwitches(_ app: XCUIApplication, toGroceries: Bool, file: StaticString = #filePath, line: UInt = #line) -> Bool {
        let toggle = app.buttons["groceries-switch"]
        let home = app.otherElements["groceries-home"]
        let arrived = { toGroceries ? home.waitForExistence(timeout: 10) : self.gone(home, within: 10) }
        toggle.tap()
        if arrived() { return true }
        let seen = app.noted
        guard !seen.contains("groceries switch \(toGroceries ? "on" : "off")") else {
            XCTFail("The button did not switch \(toGroceries ? "to NetLet Groceries" : "back to NetLet") though the app took the press. Trace: \(seen)", file: file, line: line)
            return false
        }
        print("TEST-NOTE groceries the app never saw the press on the switch; pressing again. Trace: \(seen)")
        toggle.tap()
        guard arrived() else {
            XCTFail("The button did not switch \(toGroceries ? "to NetLet Groceries" : "back to NetLet"), pressed twice. Trace: \(app.noted)", file: file, line: line)
            return false
        }
        return true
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

        guard pressSwitches(app, toGroceries: true) else { return }
        XCTAssertTrue(any(app, containing: "Full cream milk").waitForExistence(timeout: 10), "NetLet Groceries shows no groceries.")
        XCTAssertFalse(any(app, containing: "dishdasha").exists, "NetLet Groceries shows a product that is not a grocery.")
        XCTAssertEqual(app.buttons["groceries-switch"].label, "Back to NetLet")
        XCTAssertTrue(app.buttons["logo-groceries"].waitForExistence(timeout: 5), "The header's logo did not turn green.")
        XCTAssertFalse(app.buttons["logo-netlet"].exists, "NetLet's orange logo is still in the header.")

        // An aisle narrows the page to what is in it.
        let dairy = app.buttons.matching(NSPredicate(format: "label BEGINSWITH %@", "Dairy & eggs")).firstMatch
        XCTAssertTrue(dairy.waitForExistence(timeout: 5), "No Dairy & eggs aisle.")
        dairy.tap()
        XCTAssertTrue(any(app, containing: "Full cream milk").waitForExistence(timeout: 5))
        XCTAssertTrue(gone(any(app, containing: "Bananas"), within: 5), "The aisle did not narrow the page.")

        guard pressSwitches(app, toGroceries: false) else { return }
        XCTAssertEqual(app.buttons["groceries-switch"].label, "NetLet Groceries")
        XCTAssertTrue(app.buttons["logo-netlet"].waitForExistence(timeout: 5), "NetLet's own logo did not come back.")
    }

    /// The Categories tab shows the grocery categories while the app is
    /// switched to NetLet Groceries, on the owner's word, one opening NetLet
    /// Groceries narrowed to it, and the shop's departments once back.
    private func categoriesAreTheGroceries(language: String, dairy: String, electronics: String, back: String) {
        let app = launch(language: language)
        XCTAssertTrue(app.buttons["groceries-switch"].waitForExistence(timeout: 12), "No grocery button on the home page.")
        guard pressSwitches(app, toGroceries: true) else { return }
        XCTAssertTrue(any(app, containing: "Full cream milk").waitForExistence(timeout: 10), "NetLet Groceries shows no groceries.")

        let tab = app.tabBars.buttons.element(boundBy: 1)
        tab.tap()
        let page = app.otherElements["grocery-categories"]
        XCTAssertTrue(page.waitForExistence(timeout: 10), "The Categories tab does not show the grocery categories.")
        XCTAssertFalse(app.buttons.matching(NSPredicate(format: "label BEGINSWITH %@", electronics)).firstMatch.exists, "The shop's departments are still there.")
        let tile = page.buttons.matching(NSPredicate(format: "label BEGINSWITH %@", dairy)).firstMatch
        XCTAssertTrue(tile.waitForExistence(timeout: 5), "No \(dairy) among the grocery categories.")
        tile.tap()
        XCTAssertTrue(app.otherElements["groceries-home"].waitForExistence(timeout: 10), "The category did not open NetLet Groceries.")
        XCTAssertTrue(any(app, containing: "Full cream milk").waitForExistence(timeout: 5))
        XCTAssertTrue(gone(any(app, containing: "Bananas"), within: 5), "NetLet Groceries is not narrowed to the category.")

        tab.tap()
        let leave = page.buttons[back]
        XCTAssertTrue(leave.waitForExistence(timeout: 5), "No way back to NetLet's departments.")
        leave.tap()
        XCTAssertTrue(app.buttons.matching(NSPredicate(format: "label BEGINSWITH %@", electronics)).firstMatch.waitForExistence(timeout: 10), "The shop's departments did not come back.")
        XCTAssertFalse(page.exists)
    }

    func testTheCategoriesTabShowsTheGroceryCategories() {
        categoriesAreTheGroceries(language: "en", dairy: "Dairy & eggs", electronics: "Electronics", back: "Back to NetLet")
    }

    func testTheCategoriesTabShowsTheGroceryCategoriesInArabic() {
        categoriesAreTheGroceries(language: "ar", dairy: "الألبان والبيض", electronics: "الإلكترونيات", back: "العودة إلى نت‑لت")
    }

    func testItSitsAtTheLeftOnTheArabicPage() {
        let app = launch(language: "ar")
        let toggle = app.buttons["groceries-switch"]
        XCTAssertTrue(toggle.waitForExistence(timeout: 12), "No grocery button on the Arabic home page.")
        XCTAssertEqual(toggle.label, "بقالة نت‑لت")
        XCTAssertLessThan(toggle.frame.midX, app.windows.firstMatch.frame.midX, "The grocery button is not at the left in Arabic.")
        sitsOnTopOfTheAssistant(toggle, app: app, name: "تحتاج مساعدة؟")
        _ = pressSwitches(app, toGroceries: true)
    }
}
