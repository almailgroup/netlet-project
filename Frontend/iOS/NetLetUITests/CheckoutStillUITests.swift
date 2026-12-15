import XCTest

/// Checkout holds still, on the owner's word ("the contents move around with
/// your finger. It shouldn't move at all. Should be intact"): a finger dragged
/// sideways, diagonally or down from the top moves nothing; the page scrolls
/// up and down to what is below, and that is all. A rubber band springs back
/// before a test can look at the screen again, so the page keeps its own
/// account of how far it went (`StillScroll`, "still-scroll").
final class CheckoutStillUITests: XCTestCase {
    override func setUp() {
        continueAfterFailure = false
    }

    func testCheckoutMovesOnlyUpAndDown() {
        check(language: "en")
    }

    func testCheckoutMovesOnlyUpAndDownInArabic() {
        check(language: "ar")
    }

    private func check(language: String, file: StaticString = #filePath, line: UInt = #line) {
        let app = XCUIApplication()
        app.launchArguments = ["-NetLetDemo", "YES", "-netlet.language", language, "-NetLetUITest", "YES",
                               "-NetLetDemoAs", "shopper", "-NetLetOpen", "checkout"]
        app.launch()

        let still = app.descendants(matching: .any)["still-scroll"]
        XCTAssertTrue(still.waitForExistence(timeout: 20), "Checkout did not open, or its page has no account of how it moved.", file: file, line: line)
        let page = app.scrollViews.firstMatch
        XCTAssertTrue(page.exists, "Checkout has no page to drag.", file: file, line: line)

        // A thumb's ways of moving a page it means to read: sideways both
        // ways, down from the top, and diagonally from the middle.
        page.swipeLeft()
        page.swipeRight()
        page.swipeDown()
        let middle = page.coordinate(withNormalizedOffset: CGVector(dx: 0.5, dy: 0.4))
        middle.press(forDuration: 0.05, thenDragTo: page.coordinate(withNormalizedOffset: CGVector(dx: 0.9, dy: 0.75)))
        middle.press(forDuration: 0.05, thenDragTo: page.coordinate(withNormalizedOffset: CGVector(dx: 0.1, dy: 0.75)))
        // And to its foot, which it may not be pulled past either.
        page.swipeUp()
        page.swipeUp()
        page.swipeUp()

        let account = still.value as? String ?? ""
        print("TEST-NOTE checkout still \(language): \(account)")
        XCTAssertTrue(account.hasPrefix("scroll=found"), "The page's scroll was not found: \(account)", file: file, line: line)
        XCTAssertTrue(account.contains("bounces=false"), "The page still bounces at its ends: \(account)", file: file, line: line)
        XCTAssertTrue(account.contains(" sideways=0 "), "The page moved sideways under the finger: \(account)", file: file, line: line)
        XCTAssertTrue(account.contains(" pastTop=0 "), "The page was pulled down past its top: \(account)", file: file, line: line)
        XCTAssertTrue(account.contains(" pastFoot=0 "), "The page was pulled up past its foot: \(account)", file: file, line: line)
        XCTAssertEqual(app.state, .runningForeground, file: file, line: line)
    }
}
