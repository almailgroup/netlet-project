import XCTest

/// A product's catalogue is shown open on its page, on the owner's word ("the
/// product catalogue … should show automatically. Should be opened and shown
/// to the user"): its pages drawn there, a swipe or the arrows to turn them,
/// the page's number between. The demo answers every catalogue with a
/// two-page manual (`demo.catalogue.pdf`).
final class CatalogueReaderUITests: XCTestCase {
    override func setUp() {
        continueAfterFailure = false
    }

    func testTheCatalogueIsOpenOnTheProductPageInEnglish() {
        turnsItsPages(language: "en", first: "Page 1 of 2", second: "Page 2 of 2", next: "Next page", previous: "Previous page")
    }

    func testTheCatalogueIsOpenOnTheProductPageInArabic() {
        turnsItsPages(language: "ar", first: "صفحة 1 من 2", second: "صفحة 2 من 2", next: "الصفحة التالية", previous: "الصفحة السابقة")
    }

    private func turnsItsPages(language: String, first: String, second: String, next: String, previous: String) {
        let app = XCUIApplication()
        app.launchArguments = ["-NetLetDemo", "YES", "-netlet.language", language, "-NetLetUITest", "YES", "-NetLetOpen", "product:wireless-earbuds"]
        app.launch()

        let number = app.staticTexts["catalogue-page-number"]
        for _ in 0..<16 where !number.exists || !number.isHittable { app.swipeUp(velocity: .slow) }
        XCTAssertTrue(number.waitForExistence(timeout: 20), "The product page shows no open catalogue.")
        XCTAssertEqual(number.label, first)
        let page = app.descendants(matching: .any)["catalogue-page-1"]
        XCTAssertTrue(page.exists, "The catalogue's first page is not drawn.")

        let shot = XCTAttachment(screenshot: app.screenshot())
        shot.name = "catalogue \(language)"
        shot.lifetime = .keepAlways
        add(shot)

        app.buttons[next].tap()
        XCTAssertTrue(NSPredicate(format: "label == %@", second).wait(for: number, timeout: 5), "Next page did not turn it: \(number.label)")
        app.buttons[previous].tap()
        XCTAssertTrue(NSPredicate(format: "label == %@", first).wait(for: number, timeout: 5), "Previous page did not turn it back: \(number.label)")

        // A swipe toward the start of the line turns to the next page, as the
        // system's own pages do: leftward in English, rightward in Arabic.
        if language == "ar" { page.swipeRight() } else { page.swipeLeft() }
        XCTAssertTrue(NSPredicate(format: "label == %@", second).wait(for: number, timeout: 5), "A swipe did not turn the page: \(number.label)")
    }
}

private extension NSPredicate {
    /// Waits until the element matches, answering whether it did.
    func wait(for element: XCUIElement, timeout: TimeInterval) -> Bool {
        XCTWaiter().wait(for: [XCTNSPredicateExpectation(predicate: self, object: element)], timeout: timeout) == .completed
    }
}
