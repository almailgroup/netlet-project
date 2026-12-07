import XCTest

/// The Wishlists tab is two tiles, Public and Private, on the owner's word —
/// each opens its own lists and what can be done with them, and none is open
/// to start with. The recorded account holds one public list.
final class WishlistTilesUITests: XCTestCase {
    override func setUp() {
        continueAfterFailure = false
    }

    func testTheTwoTilesOpenTheirOwnLists() {
        check(language: "en", create: "Create list")
    }

    func testTheTwoTilesOpenTheirOwnListsInArabic() {
        check(language: "ar", create: "إنشاء القائمة")
    }

    private func check(language: String, create: String, file: StaticString = #filePath, line: UInt = #line) {
        let app = XCUIApplication()
        app.launchArguments = ["-NetLetDemo", "YES", "-netlet.language", language, "-NetLetUITest", "YES",
                               "-NetLetDemoAs", "shopper", "-NetLetOpen", "section:wishlists"]
        app.launch()
        let publicTile = app.buttons["wish-tile-public"]
        let privateTile = app.buttons["wish-tile-private"]
        XCTAssertTrue(publicTile.waitForExistence(timeout: 20), "The Public wishlists tile is not there.", file: file, line: line)
        XCTAssertTrue(privateTile.exists, "The Private wishlists tile is not there.", file: file, line: line)
        XCTAssertEqual(abs(publicTile.frame.minY - privateTile.frame.minY), 0, accuracy: 1, "The two tiles are not side by side.", file: file, line: line)

        // The list's name is its row's button, so it is found by its label whatever kind of element it is.
        let list = app.descendants(matching: .any).matching(NSPredicate(format: "label == %@", "Noura's birthday")).firstMatch
        XCTAssertFalse(list.exists, "A list was shown before its tile was pressed.", file: file, line: line)

        publicTile.tap()
        XCTAssertTrue(list.waitForExistence(timeout: 10), "The Public tile did not open its list.", file: file, line: line)
        let make = app.buttons.matching(NSPredicate(format: "label CONTAINS %@", create)).firstMatch
        XCTAssertTrue(make.exists, "The open tile offers no new list of its kind.", file: file, line: line)

        privateTile.tap()
        let gone = NSPredicate(format: "exists == false")
        expectation(for: gone, evaluatedWith: list)
        waitForExpectations(timeout: 10)

        privateTile.tap()
        XCTAssertFalse(app.buttons.matching(NSPredicate(format: "label CONTAINS %@", create)).firstMatch.waitForExistence(timeout: 2),
                       "Pressing an open tile again did not close it.", file: file, line: line)
        XCTAssertEqual(app.state, .runningForeground, file: file, line: line)
    }
}
