import XCTest

/// The home page's front door is the website's grid of three tiles, on the
/// owner's word: a large one (All departments, the shop's story) and a row of
/// two under it (New arrivals and Deals), each named by its white pill, the
/// Arabic page mirroring it, and each opening where the website's does.
final class HomeHeroUITests: XCTestCase {
    override func setUp() {
        continueAfterFailure = false
    }

    private func launch(language: String) -> XCUIApplication {
        let app = XCUIApplication()
        app.launchArguments = ["-NetLetDemo", "YES", "-netlet.language", language, "-NetLetUITest", "YES", "-NetLetOpen", "home"]
        app.launch()
        return app
    }

    func testTheBannerIsTheWebsitesGrid() {
        let app = check(language: "en", names: ["All departments", "New arrivals", "Deals"], mirrored: false)

        // Deals opens the Deals page — known by its own heading, since
        // "Deals" is also the tab's name and the tile's.
        app.buttons["hero-tile-deals"].tap()
        XCTAssertTrue(pageTitle(app, "Deals").waitForExistence(timeout: 10), "The Deals tile did not open the Deals page.")
        home(app)

        // New arrivals opens the newest products over the home page.
        app.buttons["hero-tile-newArrivals"].tap()
        XCTAssertTrue(pageTitle(app, "New arrivals").waitForExistence(timeout: 10), "The New arrivals tile did not open the newest products.")
        home(app)

        // All departments opens Categories, known by its own search field.
        app.buttons["hero-tile-departments"].tap()
        let field = app.descendants(matching: .any).matching(NSPredicate(format: "label == %@", "Search categories and stores")).firstMatch
        XCTAssertTrue(field.waitForExistence(timeout: 10), "The All departments tile did not open Categories.")
    }

    /// A shelf page's own heading saying these words.
    private func pageTitle(_ app: XCUIApplication, _ words: String) -> XCUIElement {
        app.staticTexts.matching(NSPredicate(format: "identifier == %@ AND label == %@", "page-title", words)).firstMatch
    }

    /// Back to the home page's top by its tab, the tiles drawn again.
    private func home(_ app: XCUIApplication, file: StaticString = #filePath, line: UInt = #line) {
        app.tabBars.buttons["Home"].tap()
        XCTAssertTrue(app.buttons["hero-tile-departments"].waitForExistence(timeout: 10), "The Home tab did not bring the home page back.", file: file, line: line)
    }

    func testTheArabicBannerMirrorsIt() {
        _ = check(language: "ar", names: ["جميع الأقسام", "وصل حديثاً", "العروض"], mirrored: true)
    }

    @discardableResult
    private func check(language: String, names: [String], mirrored: Bool, file: StaticString = #filePath, line: UInt = #line) -> XCUIApplication {
        let app = launch(language: language)
        let large = app.buttons["hero-tile-departments"]
        let newest = app.buttons["hero-tile-newArrivals"]
        let deals = app.buttons["hero-tile-deals"]
        XCTAssertTrue(large.waitForExistence(timeout: 15), "No large tile on the home page.", file: file, line: line)
        XCTAssertTrue(newest.exists && deals.exists, "The small tiles are missing.", file: file, line: line)
        XCTAssertEqual([large.label, newest.label, deals.label], names, "A tile is not named by its pill.", file: file, line: line)

        let window = app.windows.firstMatch.frame
        print("TEST-NOTE hero \(language): window \(window), large \(large.frame), new \(newest.frame), deals \(deals.frame)")
        XCTAssertEqual(large.frame.width, window.width - 32, accuracy: 2, "The large tile is not the column's width.", file: file, line: line)
        XCTAssertEqual(large.frame.width / large.frame.height, 1.6, accuracy: 0.05, "The large tile is not 16:10.", file: file, line: line)
        XCTAssertGreaterThan(newest.frame.minY, large.frame.maxY, "The small tiles are not under the large one.", file: file, line: line)
        XCTAssertEqual(newest.frame.minY, deals.frame.minY, accuracy: 1, "The small tiles are not one row.", file: file, line: line)
        XCTAssertEqual(newest.frame.width, deals.frame.width, accuracy: 1, file: file, line: line)
        XCTAssertEqual(newest.frame.width / newest.frame.height, 1.6, accuracy: 0.05, "A small tile is not 16:10.", file: file, line: line)
        if mirrored {
            XCTAssertGreaterThan(newest.frame.midX, deals.frame.midX, "New arrivals is not at the start (the right) in Arabic.", file: file, line: line)
        } else {
            XCTAssertLessThan(newest.frame.midX, deals.frame.midX, "New arrivals is not at the start (the left).", file: file, line: line)
        }
        return app
    }
}
