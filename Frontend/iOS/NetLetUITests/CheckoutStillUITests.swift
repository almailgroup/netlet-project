import XCTest

/// Checkout never slides sideways under a finger ("the contents move around
/// with your finger"), and up and down it scrolls as the cart does, giving a
/// little at its top and foot ("it feels so stiff when scrolling up and down.
/// It should be like the cart page"). A rubber band springs back before a test
/// can look at the screen again, so the page keeps its own account of how far
/// it went (`StillScroll`, "still-scroll").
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
        // And to its foot, and past it.
        page.swipeUp()
        page.swipeUp()
        page.swipeUp()

        // From iOS 26 a sideways swipe anywhere on a pushed page goes back:
        // the first run of this test was taken out of checkout to the cart by
        // its first one, which is the page sliding with the finger.
        XCTAssertTrue(still.exists, "A sideways swipe took the shopper out of checkout.", file: file, line: line)
        let account = still.value as? String ?? ""
        print("TEST-NOTE checkout still \(language): \(account)")
        XCTAssertTrue(account.hasPrefix("scroll=found"), "The page's scroll was not found: \(account)", file: file, line: line)
        XCTAssertTrue(account.contains("bounces=true"), "The page is stiff at its ends: \(account)", file: file, line: line)
        XCTAssertTrue(account.contains(" sideways=0 "), "The page moved sideways under the finger: \(account)", file: file, line: line)
        XCTAssertFalse(account.contains(" pastTop=0 "), "The page did not give when pulled down at its top: \(account)", file: file, line: line)
        XCTAssertFalse(account.contains("contentPop=on"), "The swipe back from anywhere is still on over checkout: \(account)", file: file, line: line)
        XCTAssertEqual(app.state, .runningForeground, file: file, line: line)
    }
}
