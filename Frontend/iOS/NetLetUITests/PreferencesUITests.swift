import XCTest

/// Preferences, on the owner's word: no delivery area (where an order goes is
/// the cart's and the header's address book), and the options compact — two
/// cards of rows, each switch one row with its picture, name and a line, in
/// both languages.
final class PreferencesUITests: XCTestCase {
    override func setUp() {
        continueAfterFailure = false
    }

    func testPreferencesHasNoDeliveryAreaAndCompactRowsInEnglish() {
        check(language: "en", area: ["Delivery area", "Governorate"])
    }

    func testPreferencesHasNoDeliveryAreaAndCompactRowsInArabic() {
        check(language: "ar", area: ["منطقة التوصيل", "المحافظة"])
    }

    private func check(language: String, area: [String]) {
        let app = XCUIApplication()
        app.launchArguments = ["-NetLetDemo", "YES", "-netlet.language", language, "-NetLetUITest", "YES",
                               "-NetLetOpen", "section:preferences", "-NetLetDemoAs", "shopper"]
        app.launch()

        let orders = app.switches["notice-orders"]
        XCTAssertTrue(orders.waitForExistence(timeout: 20), "Preferences has no switch for orders and delivery.")
        for words in area {
            XCTAssertFalse(app.staticTexts[words].exists, "Preferences still shows \"\(words)\".")
        }
        XCTAssertFalse(app.buttons["preferences-zone-retry"].exists, "The delivery area's retry is still drawn.")

        // Four groups can be switched off; account and security cannot.
        for group in ["orders", "deals", "personal", "recommendations"] {
            XCTAssertTrue(app.switches["notice-\(group)"].exists, "No switch for \(group).")
        }
        XCTAssertFalse(app.switches["notice-account"].exists, "Account and security has a switch, though it is always on.")

        // Each settings row is one compact row, not a card of its own: haptics
        // is its name over one track of Off, Soft and Strong, on Strong until
        // the shopper chooses.
        var swipes = 0
        let haptics = app.buttons["haptics-soft"]
        while !(haptics.exists && haptics.isHittable) && swipes < 6 {
            app.swipeUp(velocity: .slow)
            swipes += 1
        }
        XCTAssertTrue(haptics.isHittable, "The haptics choices could not be reached.")
        XCTAssertLessThan(haptics.frame.height, 60, "The haptics choices are \(haptics.frame.height) points tall.")
        for other in ["haptics-off", "haptics-strong"] {
            XCTAssertTrue(app.buttons[other].exists, "No \(other) choice.")
        }
        haptics.tap()
        let chosen = NSPredicate(format: "isSelected == true")
        expectation(for: chosen, evaluatedWith: haptics)
        waitForExpectations(timeout: 20)
        XCTAssertFalse(app.buttons["haptics-strong"].isSelected, "Soft was chosen and Strong still is.")
        app.buttons["haptics-strong"].tap()
        let live = app.switches["live-tracking-switch"]
        XCTAssertTrue(live.exists, "No Lock Screen switch.")
        XCTAssertLessThan(live.frame.height, 90, "The Lock Screen row is \(live.frame.height) points tall.")
        XCTAssertTrue(app.buttons["storage-clear"].waitForExistence(timeout: 5), "No Clear cache in the storage row.")
        print("TEST-NOTE preferences \(language) haptics row \(haptics.frame.height) live row \(live.frame.height) orders row \(orders.frame.height)")
    }
}
