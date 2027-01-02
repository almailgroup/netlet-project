import XCTest

/// Two phones side by side, off the `compare` recordings: the rows lined up
/// in one unit, only what differs on request, a third added from what is
/// offered under them, and everything put away.
final class CompareUITests: XCTestCase {
    override func setUp() {
        continueAfterFailure = false
    }

    func testComparesTwoPhonesAndAddsAThird() { compares(language: "en", memory: "Memory") }
    func testComparesTwoPhonesAndAddsAThirdInArabic() { compares(language: "ar", memory: "الذاكرة") }

    private func compares(language: String, memory: String) {
        let app = XCUIApplication()
        app.launchArguments = ["-NetLetUITest", "YES", "-NetLetDemo", "YES", "-NetLetDemoAs", "compare", "-netlet.language", language, "-NetLetOpen", "compare:49,50"]
        app.launch()
        func cells(_ words: String) -> XCUIElementQuery {
            app.descendants(matching: .any).matching(NSPredicate(format: "label CONTAINS %@", words))
        }
        let same = cells("\(memory): 12 GB")
        XCTAssertTrue(same.firstMatch.waitForExistence(timeout: 30), "The two phones' memory is not in the table (app state \(app.state.rawValue)).")
        XCTAssertEqual(same.count, 2, "Each phone says its memory once.")

        // The same in both, so "Only show what differs" puts the row away.
        // Pressed at its end, where the switch is, whichever side that is.
        let toggle = app.switches["compare-only-differs"]
        XCTAssertTrue(toggle.exists, "No switch for what differs.")
        toggle.coordinate(withNormalizedOffset: CGVector(dx: language == "ar" ? 0.08 : 0.92, dy: 0.5)).tap()
        XCTAssertTrue(gone(same.firstMatch), "A row the two share is still drawn when only what differs is asked for.")
        toggle.coordinate(withNormalizedOffset: CGVector(dx: language == "ar" ? 0.08 : 0.92, dy: 0.5)).tap()
        XCTAssertTrue(same.firstMatch.waitForExistence(timeout: 20), "The row did not come back.")

        let add = app.buttons["compare-add-53"]
        var swipes = 0
        while !(add.exists && add.isHittable), swipes < 6 {
            app.swipeUp(velocity: .slow)
            swipes += 1
        }
        XCTAssertTrue(add.exists && add.isHittable, "Nothing like them is offered under the table.")
        add.tap()
        XCTAssertTrue(cells("\(memory): 16 GB").firstMatch.waitForExistence(timeout: 20), "The third product did not join the table.")
        XCTAssertFalse(add.exists, "A product in the table is still offered.")
    }

    private func gone(_ element: XCUIElement) -> Bool {
        let clock = Date()
        while element.exists, Date().timeIntervalSince(clock) < 20 { RunLoop.current.run(until: Date().addingTimeInterval(0.2)) }
        return !element.exists
    }
}
