import XCTest

/// "Add a payment method", on the owner's word: the saved cards' Add opens a
/// preview of adding one — said to be coming first, a card alone (never KNET,
/// Apple Pay or PayPal), the card's network recognised as its number is typed
/// and its official mark shown, Save switched off.
final class AddPaymentMethodUITests: XCTestCase {
    override func setUp() {
        continueAfterFailure = false
    }

    func testAVisaIsRecognisedAsItIsTyped() {
        check(language: "en", add: "Add a payment method", typed: "4242424242424242", written: "4242 4242 4242 4242", brand: "Visa", close: "Close")
    }

    func testAnAmericanExpressIsRecognisedInArabic() {
        check(language: "ar", add: "إضافة طريقة دفع", typed: "378282246310005", written: "3782 822463 10005", brand: "أمريكان إكسبريس", close: "إغلاق")
    }

    func testANumberThatDoesNotAddUpIsSaid() {
        let app = openSheet(language: "en")
        let number = app.textFields["add-payment-number"]
        XCTAssertTrue(number.waitForExistence(timeout: 10), "The card has no number box.")
        number.tap()
        number.typeText("4242424242424241")
        let problem = app.descendants(matching: .any)["add-payment-number-problem"]
        XCTAssertTrue(problem.waitForExistence(timeout: 5), "A number whose check digit is wrong says nothing.")
        XCTAssertTrue(problem.label.contains("doesn't add up"), "The number's problem says \(problem.label).")
    }

    private func openSheet(language: String, file: StaticString = #filePath, line: UInt = #line) -> XCUIApplication {
        let app = XCUIApplication()
        app.launchArguments = ["-NetLetDemo", "YES", "-netlet.language", language, "-NetLetUITest", "YES",
                               "-NetLetDemoAs", "shopper", "-NetLetOpen", "section:payments"]
        app.launch()
        let open = app.buttons["add-payment-open"]
        XCTAssertTrue(open.waitForExistence(timeout: 20), "The saved cards have no Add.", file: file, line: line)
        open.tap()
        XCTAssertTrue(app.descendants(matching: .any)["add-payment-preview"].waitForExistence(timeout: 10), "Add opened no preview.", file: file, line: line)
        return app
    }

    private func check(language: String, add: String, typed: String, written: String, brand: String,
                       close: String, file: StaticString = #filePath, line: UInt = #line) {
        let app = openSheet(language: language, file: file, line: line)
        let open = app.buttons["add-payment-open"]
        XCTAssertTrue(open.label.contains(add), "Add says \(open.label).", file: file, line: line)

        // A card alone: no choice of ways, and no PayPal ("remove PayPal").
        for way in ["card", "paypal", "knet", "apple"] {
            XCTAssertFalse(app.buttons["add-payment-way-\(way)"].exists, "The sheet still offers a choice (\(way)).", file: file, line: line)
        }
        XCTAssertFalse(app.descendants(matching: .any)["add-payment-paypal"].exists, "PayPal is still offered.", file: file, line: line)

        let save = app.buttons["add-payment-save"]
        XCTAssertTrue(save.waitForExistence(timeout: 5), "The card has no Save.", file: file, line: line)
        XCTAssertFalse(save.isEnabled, "Save can be pressed in a preview.", file: file, line: line)
        XCTAssertFalse(app.descendants(matching: .any)["add-payment-brand"].exists, "A network is shown before a number is typed.", file: file, line: line)

        let number = app.textFields["add-payment-number"]
        XCTAssertTrue(number.waitForExistence(timeout: 5) && number.isEnabled, "The card's number box takes no typing.", file: file, line: line)
        number.tap()
        number.typeText(typed)
        let mark = app.descendants(matching: .any)["add-payment-brand"]
        XCTAssertTrue(mark.waitForExistence(timeout: 5), "No network was recognised for \(typed).", file: file, line: line)
        XCTAssertEqual(mark.label, brand, "The box's mark says \(mark.label).", file: file, line: line)
        XCTAssertEqual(number.value as? String, written, "The number is not grouped as the card prints it.", file: file, line: line)
        XCTAssertFalse(app.descendants(matching: .any)["add-payment-number-problem"].exists, "A good number is said to be wrong.", file: file, line: line)

        let done = app.buttons.matching(NSPredicate(format: "label == %@ OR label == %@", "Done", "تم")).firstMatch
        if done.exists { done.tap() }
        app.buttons[close].firstMatch.tap()
        XCTAssertTrue(open.waitForExistence(timeout: 10), "Close did not come back to the saved cards.", file: file, line: line)
        XCTAssertFalse(app.descendants(matching: .any)["add-payment-preview"].exists, "The preview is still up after Close.", file: file, line: line)
    }
}
