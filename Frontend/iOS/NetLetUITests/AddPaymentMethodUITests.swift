import XCTest

/// "Add a payment method", on the owner's word: the saved cards' Add opens a
/// preview of adding one — said to be coming first, the three ways as round
/// faces, the card's boxes and Save switched off, and KNET and Apple Pay each
/// saying why there is nothing to save.
final class AddPaymentMethodUITests: XCTestCase {
    override func setUp() {
        continueAfterFailure = false
    }

    func testAddOpensThePreview() {
        check(language: "en", add: "Add a payment method", knet: "KNET", apple: "Apple Pay", close: "Close")
    }

    func testAddOpensThePreviewInArabic() {
        check(language: "ar", add: "إضافة طريقة دفع", knet: "كي نت", apple: "أبل باي", close: "إغلاق")
    }

    private func check(language: String, add: String, knet: String, apple: String, close: String, file: StaticString = #filePath, line: UInt = #line) {
        let app = XCUIApplication()
        app.launchArguments = ["-NetLetDemo", "YES", "-netlet.language", language, "-NetLetUITest", "YES",
                               "-NetLetDemoAs", "shopper", "-NetLetOpen", "section:payments"]
        app.launch()

        let open = app.buttons["add-payment-open"]
        XCTAssertTrue(open.waitForExistence(timeout: 20), "The saved cards have no Add.", file: file, line: line)
        XCTAssertTrue(open.isEnabled, "Add cannot be pressed.", file: file, line: line)
        XCTAssertTrue(open.label.contains(add), "Add says \(open.label).", file: file, line: line)
        open.tap()

        let preview = app.descendants(matching: .any)["add-payment-preview"]
        XCTAssertTrue(preview.waitForExistence(timeout: 10), "Add opened no preview.", file: file, line: line)
        let save = app.buttons["add-payment-save"]
        XCTAssertTrue(save.waitForExistence(timeout: 5), "The card has no Save.", file: file, line: line)
        XCTAssertFalse(save.isEnabled, "Save can be pressed in a preview.", file: file, line: line)
        let fields = app.textFields.allElementsBoundByIndex.filter { $0.isHittable }
        XCTAssertFalse(fields.isEmpty, "The card has no boxes.", file: file, line: line)
        XCTAssertTrue(fields.allSatisfy { !$0.isEnabled }, "A card box takes typing in a preview.", file: file, line: line)

        let knetWay = app.buttons["add-payment-way-knet"]
        XCTAssertTrue(knetWay.exists && knetWay.label.contains(knet), "There is no KNET to choose.", file: file, line: line)
        knetWay.tap()
        XCTAssertTrue(app.descendants(matching: .any)["add-payment-knet"].waitForExistence(timeout: 5), "KNET says nothing.", file: file, line: line)
        XCTAssertFalse(save.exists, "KNET offers to save a card.", file: file, line: line)

        let appleWay = app.buttons["add-payment-way-apple"]
        XCTAssertTrue(appleWay.label.contains(apple), "There is no Apple Pay to choose.", file: file, line: line)
        appleWay.tap()
        XCTAssertTrue(app.descendants(matching: .any)["add-payment-apple"].waitForExistence(timeout: 5), "Apple Pay says nothing.", file: file, line: line)

        app.buttons[close].firstMatch.tap()
        XCTAssertTrue(open.waitForExistence(timeout: 10), "Close did not come back to the saved cards.", file: file, line: line)
        XCTAssertFalse(preview.exists, "The preview is still up after Close.", file: file, line: line)
    }
}
