import XCTest

/// The wishlists, on the owner's word: the number family find the public
/// lists by is drawn with a pencil that changes it and a bin that asks before
/// taking it off, and a private list has no name for visitors and no note for
/// whoever buys — nobody visits it. The recorded account holds one public list.
final class WishlistCardsUITests: XCTestCase {
    override func setUp() {
        continueAfterFailure = false
    }

    private func launch(_ language: String, as variant: String, open: String) -> XCUIApplication {
        let app = XCUIApplication()
        app.launchArguments = ["-NetLetDemo", "YES", "-netlet.language", language, "-NetLetUITest", "YES",
                               "-NetLetDemoAs", variant, "-NetLetOpen", open]
        app.launch()
        return app
    }

    func testTheNumberHasAPencilAndABinThatAsksFirst() {
        checkNumber(language: "en", ask: "Remove your wishlist number?", cancel: "Cancel")
    }

    func testTheNumberHasAPencilAndABinThatAsksFirstInArabic() {
        checkNumber(language: "ar", ask: "إزالة رقم قائمة أمنياتك؟", cancel: "إلغاء")
    }

    private func checkNumber(language: String, ask: String, cancel: String, file: StaticString = #filePath, line: UInt = #line) {
        let app = launch(language, as: "shopper", open: "section:wishlists")
        let publicTile = app.buttons["wish-tile-public"]
        XCTAssertTrue(publicTile.waitForExistence(timeout: 20), "The Public wishlists tile is not there.", file: file, line: line)
        publicTile.tap()

        let edit = app.buttons["wish-phone-edit"]
        let remove = app.buttons["wish-phone-remove"]
        XCTAssertTrue(edit.waitForExistence(timeout: 10), "The number has no pencil.", file: file, line: line)
        XCTAssertTrue(remove.exists, "The number has no bin.", file: file, line: line)
        let number = app.staticTexts.matching(NSPredicate(format: "label CONTAINS %@", "5500 1122")).firstMatch
        XCTAssertTrue(number.exists, "The number held is not shown.", file: file, line: line)

        // The bin asks first, and Cancel keeps the number.
        remove.tap()
        let question = app.alerts.firstMatch
        XCTAssertTrue(question.waitForExistence(timeout: 10), "The bin took the number off without asking.", file: file, line: line)
        XCTAssertTrue(question.staticTexts[ask].exists, "The question is not about the number.", file: file, line: line)
        question.buttons[cancel].tap()
        XCTAssertTrue(edit.waitForExistence(timeout: 10), "Cancel did not keep the number.", file: file, line: line)

        // The pencil opens the form on the number held, and Cancel closes it.
        // The number's own box by name: "Buy someone a gift" leads the tab,
        // so the first box on the page is the gift finder's.
        edit.tap()
        let field = app.textFields["wish-phone-field"]
        XCTAssertTrue(field.waitForExistence(timeout: 10), "The pencil did not open the number's form.", file: file, line: line)
        XCTAssertTrue((field.value as? String ?? "").contains("5500 1122"), "The form did not start from the number held.", file: file, line: line)
        let stop = app.buttons["wish-phone-cancel"]
        XCTAssertTrue(stop.exists, "The form has no Cancel.", file: file, line: line)
        stop.tap()
        XCTAssertTrue(edit.waitForExistence(timeout: 10), "Cancel did not put the number back.", file: file, line: line)
        XCTAssertEqual(app.state, .runningForeground, file: file, line: line)
    }

    func testAPrivateListAsksForNoVisitorNameOrNote() {
        let app = launch("en", as: "privatelist", open: "wishlist:24")
        let item = app.buttons.matching(NSPredicate(format: "label CONTAINS %@", "Linen shirt")).firstMatch
        XCTAssertTrue(item.waitForExistence(timeout: 20), "The private list's items are not there.")
        XCTAssertFalse(app.descendants(matching: .any)["wish-shown-as"].exists, "A private list asks for a name for visitors.")
        XCTAssertFalse(app.textFields["wish-note-field"].exists, "A private list asks for a note for whoever buys.")
        XCTAssertFalse(app.staticTexts["Size M please"].exists, "A private list shows a note meant for a buyer.")
    }

    func testAPublicListKeepsBoth() {
        let app = launch("en", as: "shopper", open: "wishlist:24")
        let item = app.buttons.matching(NSPredicate(format: "label CONTAINS %@", "Linen shirt")).firstMatch
        XCTAssertTrue(item.waitForExistence(timeout: 20), "The public list's items are not there.")
        XCTAssertTrue(app.descendants(matching: .any)["wish-shown-as"].exists, "A public list lost its name for visitors.")
        XCTAssertTrue(app.textFields["wish-note-field"].firstMatch.exists, "A public list lost its notes for whoever buys.")
    }
}
