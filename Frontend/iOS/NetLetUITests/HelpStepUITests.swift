import XCTest

/// A press in the help centre brings the step it opens into view. On a phone
/// the eight issues fill the screen, so the orders a press opened were drawn
/// under them, behind the tab bar, and the press looked as though it had done
/// nothing (the web's walk at 390 found it; the other help tests swiped up to
/// reach the order). The orders' heading and the first order are on the screen
/// above the tab bar after the press, with no swipe.
final class HelpStepUITests: XCTestCase {
    override func setUp() {
        continueAfterFailure = false
    }

    func testChoosingAnIssueBringsTheOrdersIntoView() {
        check(language: "en", issue: "Damaged or defective", heading: "Which order?")
    }

    func testChoosingAnIssueBringsTheOrdersIntoViewInArabic() {
        check(language: "ar", issue: "تالف أو معيب", heading: "أي طلب؟")
    }

    private func check(language: String, issue: String, heading: String, file: StaticString = #filePath, line: UInt = #line) {
        let app = XCUIApplication()
        app.launchArguments = ["-NetLetDemo", "YES", "-netlet.language", language, "-NetLetUITest", "YES",
                               "-NetLetDemoAs", "shopper", "-NetLetOpen", "page:help"]
        app.launch()
        let tile = app.buttons.matching(NSPredicate(format: "label BEGINSWITH %@", issue)).firstMatch
        XCTAssertTrue(tile.waitForExistence(timeout: 15), "No issue tile on the help page.", file: file, line: line)
        tile.tap()
        let title = app.staticTexts[heading]
        XCTAssertTrue(title.waitForExistence(timeout: 10), "The orders' heading never came.", file: file, line: line)
        let order = app.buttons.matching(NSPredicate(format: "label CONTAINS %@", "NL-")).firstMatch
        XCTAssertTrue(order.waitForExistence(timeout: 10), "No order to choose.", file: file, line: line)
        // The glide is under half a second; give it a moment to settle.
        let settled = expectation(description: "settled")
        DispatchQueue.main.asyncAfter(deadline: .now() + 1.2) { settled.fulfill() }
        wait(for: [settled], timeout: 3)
        let window = app.windows.firstMatch.frame
        let tabBarTop = app.tabBars.firstMatch.exists ? app.tabBars.firstMatch.frame.minY : window.maxY
        print("TEST-NOTE help step \(language): heading \(title.frame), first order \(order.frame), tab bar at \(Int(tabBarTop))")
        XCTAssertGreaterThan(title.frame.minY, window.minY, "The orders' heading went above the screen.", file: file, line: line)
        XCTAssertLessThan(order.frame.maxY, tabBarTop, "The first order is still under the tab bar after the press.", file: file, line: line)
        XCTAssertTrue(order.isHittable, "The first order cannot be pressed where it is.", file: file, line: line)
        XCTAssertEqual(app.state, .runningForeground, file: file, line: line)
    }
}
