import XCTest

/// The shop with nothing on sale yet (the `empty` recordings, made off a shop
/// holding nothing), and a new store's first look at its portal (`fresh`).
/// Every page used to end in a blank or point at another empty page, under
/// controls that sorted and filtered nothing.
final class ShopOpeningUITests: XCTestCase {
    override func setUp() {
        continueAfterFailure = false
    }

    private func launch(_ open: String?, as variant: String, language: String) -> XCUIApplication {
        let app = XCUIApplication()
        app.launchArguments = ["-NetLetUITest", "YES", "-NetLetDemo", "YES", "-NetLetDemoAs", variant, "-netlet.language", language]
        if let open { app.launchArguments += ["-NetLetOpen", open] }
        app.launch()
        return app
    }

    func testAnEmptyShopSaysItIsOpeningSoon() { opening(language: "en", sell: "Sell with us", sort: "Sort by") }
    func testAnEmptyShopSaysItIsOpeningSoonInArabic() { opening(language: "ar", sell: "بِع معنا", sort: "ترتيب حسب") }

    private func opening(language: String, sell: String, sort: String) {
        let app = launch("department:electronics", as: "empty", language: language)
        let title = app.staticTexts["shop-opening"]
        XCTAssertTrue(title.waitForExistence(timeout: 30), "A department of an empty shop does not say the shop is opening soon.")
        XCTAssertTrue(app.buttons[sell].exists, "No way on from the empty page.")
        // Nothing to sort by and nothing to filter by, so neither is offered.
        let pill = app.buttons.matching(NSPredicate(format: "label BEGINSWITH %@", sort)).firstMatch
        XCTAssertFalse(pill.exists, "Sort is offered over an empty shelf: \"\(pill.exists ? pill.label : "")\".")
    }

    func testANewStoreIsToldWhatToDoFirst() { firstSteps(language: "en", act: "launch-act-addProduct") }
    func testANewStoreIsToldWhatToDoFirstInArabic() { firstSteps(language: "ar", act: "launch-act-addProduct") }

    private func firstSteps(language: String, act: String) {
        let app = launch("portal:/admin", as: "fresh", language: language)
        XCTAssertTrue(app.staticTexts["launch-title"].waitForExistence(timeout: 30), "A new store's portal does not say what to do first (app state \(app.state.rawValue)).")
        XCTAssertEqual(app.state, .runningForeground, "The app stopped on a new store's portal.")
        // The recording's product waits on NetLet, so what is left is the documents.
        XCTAssertTrue(app.buttons["launch-act-documents"].exists, "The step to do next has no button.")
        XCTAssertFalse(app.buttons[act].exists, "A step already done still has its button.")
        app.buttons["launch-hide"].tap()
        let back = app.buttons["launch-show"]
        XCTAssertTrue(back.waitForExistence(timeout: 20), "Put away, the list leaves no way back.")
        // Brought back, which also leaves the phone as it was for the next test.
        back.tap()
        XCTAssertTrue(app.buttons["launch-act-documents"].waitForExistence(timeout: 20), "The list did not come back.")
    }
}
