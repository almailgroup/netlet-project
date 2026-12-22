import XCTest

/// The portal's front page draws its dashboard, for a store and for NetLet,
/// and the co-pilot opens over it. The CI's pictures of all three showed the
/// phone's home screen: the app had stopped on them, while every unit test
/// passed, because the tests decode the recordings and nothing drew them.
/// Each test opens the page from the recordings, scrolls it to its foot so
/// every card is drawn, and fails if the app is no longer running.
final class PortalUITests: XCTestCase {
    override func setUp() {
        continueAfterFailure = false
    }

    func testTheStoreDashboardDraws() {
        dashboardDraws(as: "shopper", language: "en")
    }

    func testTheStoreDashboardDrawsInArabic() {
        dashboardDraws(as: "shopper", language: "ar")
    }

    func testNetLetsDashboardDraws() {
        dashboardDraws(as: "admin", language: "en")
    }

    func testTheCopilotOpens() {
        let app = launch(open: "copilot", as: "shopper", language: "en")
        let title = app.staticTexts["NetLet Co-pilot"]
        XCTAssertTrue(title.waitForExistence(timeout: 12), "The co-pilot did not open (app state \(app.state.rawValue)).")
        XCTAssertEqual(app.state, .runningForeground, "The app stopped with the co-pilot open.")
    }

    /// A choice of two in a card is drawn whole. The portal's choices were a
    /// sideways scroll, so on a phone "Make a new account" on the NetLet team
    /// page ended at the card's edge as "Make a new accoun" (the CI's picture).
    func testAChoiceInACardIsDrawnWhole() {
        let app = launch(open: "portal:/admin/staff", as: "admin", language: "en")
        let fresh = app.buttons["Make a new account"]
        XCTAssertTrue(fresh.waitForExistence(timeout: 15), "No choice to make a new account on the team page.")
        let screen = app.windows.firstMatch.frame
        XCTAssertLessThanOrEqual(fresh.frame.maxX, screen.maxX - 16,
                                 "\"Make a new account\" runs past the card's edge: it ends at \(fresh.frame.maxX) of \(screen.width).")
    }

    /// The menu says what waits behind a page, and a group folds. The demo
    /// store has 17 orders to pack, so the Orders link says so in its name;
    /// folded, its group's heading carries the count instead.
    func testTheMenuSaysWhatWaitsAndFolds() {
        let app = launch(open: "portal:/admin", as: "shopper", language: "en")
        let orders = app.buttons["portal-menu-/admin/orders"]
        XCTAssertTrue(orders.waitForExistence(timeout: 25), "No Orders link in the portal's menu (app state \(app.state.rawValue)).")
        // The counts are read after the menu is drawn, so the link is waited for with its count
        // rather than read the moment it exists (run 51028353592 read "Orders" and then printed
        // "Orders, 17 waiting" in its own failure).
        let counted = app.buttons.matching(NSPredicate(format: "identifier == %@ AND label CONTAINS %@", "portal-menu-/admin/orders", "17")).firstMatch
        XCTAssertTrue(counted.waitForExistence(timeout: 25),
                      "The Orders link does not say what waits behind it: \"\(orders.label)\" (\(orders.label.unicodeScalars.map { String($0.value, radix: 16) }.joined(separator: " "))).")
        // A standing level is no badge: the shelf's counts are listed above and never worn here.
        let stock = app.buttons["portal-menu-/admin/stock"]
        XCTAssertTrue(stock.exists, "No Stock link in the menu.")
        XCTAssertFalse(stock.label.contains("waiting"), "The Stock link wears a count: \"\(stock.label)\".")

        let heading = app.buttons["portal-menu-group-admin.navOrders"]
        XCTAssertTrue(heading.exists, "No heading over the orders group.")
        heading.tap()
        if !gone(orders, within: 8) {
            // A press the simulator lost is pressed once more; the note says so.
            print("TEST-NOTE portal menu: the first press on the group's heading folded nothing; pressing again.")
            heading.tap()
        }
        XCTAssertTrue(gone(orders, within: 12), "The orders group did not fold.")
        // The group holds the orders to pack and whatever else waits in it (a warranty claim, say), so its sum is at least theirs.
        let inside = Int(heading.label.filter(\.isNumber)) ?? 0
        XCTAssertGreaterThanOrEqual(inside, 17, "Folded, the group does not say what waits inside it: \"\(heading.label)\".")
        XCTAssertEqual(app.state, .runningForeground, "The app stopped with a group folded.")
    }

    /// The bell in the portal's bar counts the unread notices and opens them.
    func testTheBellOpensTheNotices() {
        bellOpens(language: "en", close: "Close")
    }

    func testTheBellOpensTheNoticesInArabic() {
        bellOpens(language: "ar", close: "إغلاق")
    }

    private func bellOpens(language: String, close: String) {
        let app = launch(open: "portal:/admin", as: "shopper", language: language)
        let bell = app.buttons["portal-bell"]
        XCTAssertTrue(bell.waitForExistence(timeout: 25), "No bell in the portal's bar (app state \(app.state.rawValue)).")
        let notice = app.descendants(matching: .any).matching(identifier: "portal-notice").firstMatch
        bell.tap()
        if !notice.waitForExistence(timeout: 12) {
            print("TEST-NOTE portal bell \(language): the first press opened nothing; pressing again. Bell: \"\(bell.label)\"")
            if bell.isHittable { bell.tap() }
        }
        XCTAssertTrue(notice.waitForExistence(timeout: 15), "The bell did not open the notices (app state \(app.state.rawValue)).")
        XCTAssertTrue(app.buttons[close].exists, "The notices have no way to be put away.")
        XCTAssertEqual(app.state, .runningForeground, "The app stopped with the notices open.")
    }

    /// Whether an element has left the screen's tree within the time given.
    private func gone(_ element: XCUIElement, within seconds: TimeInterval) -> Bool {
        let leaves = XCTNSPredicateExpectation(predicate: NSPredicate(format: "exists == false"), object: element)
        return XCTWaiter().wait(for: [leaves], timeout: seconds) == .completed
    }

    private func dashboardDraws(as who: String, language: String) {
        let app = launch(open: "portal:/admin", as: who, language: language)
        let trend = app.staticTexts[language == "ar" ? "اتجاه المبيعات" : "Sales trend"]
        XCTAssertTrue(trend.waitForExistence(timeout: 12), "The dashboard did not draw (app state \(app.state.rawValue)).")
        for _ in 0..<8 {
            app.swipeUp()
            XCTAssertEqual(app.state, .runningForeground, "The app stopped while the dashboard scrolled.")
        }
        XCTAssertEqual(app.state, .runningForeground, "The app stopped on the dashboard.")
    }

    private func launch(open: String, as who: String, language: String) -> XCUIApplication {
        let app = XCUIApplication()
        app.launchArguments = ["-NetLetDemo", "YES", "-netlet.language", language, "-NetLetUITest", "YES",
                               "-NetLetOpen", open, "-NetLetDemoAs", who]
        app.launch()
        return app
    }
}
