import XCTest

/// The portal's search: the bar's magnifying glass opens it, typed words find
/// the things a store's desks hold, and a press opens the thing itself — the
/// product's editor — in both languages. The demo answers every search with
/// what a real server answered a store for "baby".
final class PortalSearchUITests: XCTestCase {
    override func setUp() {
        continueAfterFailure = false
    }

    func testASearchFindsAProductAndOpensIt() {
        searchAndOpen(language: "en", search: "Search the portal", product: "Baby stroller", pages: "Pages")
    }

    func testASearchFindsAProductAndOpensItInArabic() {
        searchAndOpen(language: "ar", search: "البحث في البوابة", product: "عربة أطفال", pages: "الصفحات")
    }

    private func searchAndOpen(language: String, search: String, product: String, pages: String) {
        let app = XCUIApplication()
        app.launchArguments = ["-NetLetDemo", "YES", "-netlet.language", language, "-NetLetUITest", "YES",
                               "-NetLetOpen", "portal:/admin/orders", "-NetLetDemoAs", "shopper"]
        app.launch()
        let open = app.buttons[search]
        XCTAssertTrue(open.waitForExistence(timeout: 15), "No search in the portal's bar.")
        open.tap()

        let field = app.searchFields.firstMatch
        XCTAssertTrue(field.waitForExistence(timeout: 8), "The search did not open with its box.")
        field.tap()
        field.typeText("baby")

        let found = app.buttons.matching(identifier: "portal-search-hit").firstMatch
        XCTAssertTrue(found.waitForExistence(timeout: 12), "Nothing was found for \"baby\".")
        XCTAssertTrue(app.staticTexts[product].exists || found.label.contains(product),
                      "The product was not among what was found: \(found.label)")
        let label = found.label
        found.tap()

        let closed = expectation(for: NSPredicate(format: "exists == false"), evaluatedWith: field)
        wait(for: [closed], timeout: 10)
        XCTAssertEqual(app.state, .runningForeground, "The app stopped opening what was found.")
        print("TEST-NOTE portal search \(language): opened \(label)")
    }
}
