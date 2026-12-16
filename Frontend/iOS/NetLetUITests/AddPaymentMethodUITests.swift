import XCTest

/// "Add a payment method", on the owner's word: the saved cards' Add opens a
/// preview of adding one — said to be coming first, a card or PayPal (never
/// KNET or Apple Pay), the card's network recognised as its number is typed
/// and its official mark shown, Save and Connect PayPal switched off.
final class AddPaymentMethodUITests: XCTestCase {
    override func setUp() {
        continueAfterFailure = false
    }

    func testAVisaIsRecognisedAsItIsTyped() {
        check(language: "en", add: "Add a payment method", card: "Credit or debit card", paypal: "PayPal",
              typed: "4242424242424242", written: "4242 4242 4242 4242", brand: "Visa", connect: "Connect PayPal", close: "Close")
    }

    func testAnAmericanExpressIsRecognisedInArabic() {
        check(language: "ar", add: "إضافة طريقة دفع", card: "بطاقة ائتمان أو خصم", paypal: "باي بال",
              typed: "378282246310005", written: "3782 822463 10005", brand: "أمريكان إكسبريس", connect: "اربط باي بال", close: "إغلاق")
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

    private func check(language: String, add: String, card: String, paypal: String, typed: String, written: String, brand: String,
                       connect: String, close: String, file: StaticString = #filePath, line: UInt = #line) {
        let app = openSheet(language: language, file: file, line: line)
        let open = app.buttons["add-payment-open"]
        XCTAssertTrue(open.label.contains(add), "Add says \(open.label).", file: file, line: line)

        XCTAssertFalse(app.buttons["add-payment-way-knet"].exists, "KNET is still a way to save.", file: file, line: line)
        XCTAssertFalse(app.buttons["add-payment-way-apple"].exists, "Apple Pay is still a way to save.", file: file, line: line)
        let cardWay = app.buttons["add-payment-way-card"]
        XCTAssertTrue(cardWay.exists && cardWay.label.contains(card), "There is no card to choose.", file: file, line: line)
        XCTAssertTrue(cardWay.isSelected, "The card is not chosen to start with.", file: file, line: line)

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
        let paypalWay = app.buttons["add-payment-way-paypal"]
        XCTAssertTrue(paypalWay.label.contains(paypal), "There is no PayPal to choose.", file: file, line: line)
        // Typing the number scrolled the sheet so the box sat above the
        // keyboard, and the choices went up under the sheet's title bar: a
        // tap on the sliver still showing landed above the sheet (iOS run
        // 49679137333's screen record: the tile at y −31…85 under a bar at
        // 78…132, and the card still chosen). Back down until the whole tile
        // is below the bar, a little at a time so the sheet is never dragged,
        // by the sheet's edge, clear of the boxes.
        let bar = app.otherElements["add-payment-method"].navigationBars.firstMatch
        for _ in 0..<5 where paypalWay.frame.minY < bar.frame.maxY + 4 {
            let from = app.coordinate(withNormalizedOffset: CGVector(dx: 0.03, dy: 0.45))
            let to = app.coordinate(withNormalizedOffset: CGVector(dx: 0.03, dy: 0.62))
            from.press(forDuration: 0.05, thenDragTo: to, withVelocity: .slow, thenHoldForDuration: 0.3)
        }
        XCTAssertGreaterThanOrEqual(paypalWay.frame.minY, bar.frame.maxY, "PayPal stayed under the sheet's title bar at \(paypalWay.frame).",
                                    file: file, line: line)
        // Pressed low on the tile: the card picture's circles, clipped away and
        // still pressable, reached over the lower half of it (run 49693519008).
        paypalWay.coordinate(withNormalizedOffset: CGVector(dx: 0.5, dy: 0.85)).tap()
        XCTAssertTrue(app.descendants(matching: .any)["add-payment-paypal"].waitForExistence(timeout: 5),
                      "PayPal says nothing (PayPal \(paypalWay.isSelected ? "is" : "is not") chosen, at \(paypalWay.frame)).", file: file, line: line)
        XCTAssertFalse(save.exists, "PayPal offers to save a card.", file: file, line: line)
        let connectButton = app.buttons["add-payment-paypal-connect"]
        XCTAssertTrue(connectButton.exists && connectButton.label.contains(connect), "PayPal has no Connect.", file: file, line: line)
        XCTAssertFalse(connectButton.isEnabled, "Connect PayPal can be pressed in a preview.", file: file, line: line)

        app.buttons[close].firstMatch.tap()
        XCTAssertTrue(open.waitForExistence(timeout: 10), "Close did not come back to the saved cards.", file: file, line: line)
        XCTAssertFalse(app.descendants(matching: .any)["add-payment-preview"].exists, "The preview is still up after Close.", file: file, line: line)
    }
}
