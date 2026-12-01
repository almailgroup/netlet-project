import XCTest

/// An opened order draws the assistant as its mark alone, as the product page
/// does. At rest the whole "Need help?" pill sat on the code a shopper reads
/// out to the driver at the door (the CI's picture of an order on its way, in
/// English), and the order has its own "Get help with this order".
final class OrderAssistantUITests: XCTestCase {
    override func setUp() {
        continueAfterFailure = false
    }

    func testAnOpenedOrderHasTheAssistantsMarkAlone() {
        for language in ["en", "ar"] {
            let app = XCUIApplication()
            app.launchArguments = ["-NetLetDemo", "YES", "-netlet.language", language, "-NetLetUITest", "YES",
                                   "-NetLetOpen", "order:NL-20261104-HMGQQ", "-NetLetDemoAs", "ontheway"]
            app.launch()
            let name = language == "en" ? "Need help?" : "تحتاج مساعدة؟"
            let assistant = app.buttons.matching(NSPredicate(format: "label BEGINSWITH %@", name)).firstMatch
            XCTAssertTrue(assistant.waitForExistence(timeout: 20), "No assistant button on the opened order (\(language)).")
            // The pill folds by a width, so give it a moment to settle.
            let folded = XCTNSPredicateExpectation(predicate: NSPredicate(format: "frame.size.width < 80"), object: assistant)
            XCTAssertEqual(XCTWaiter().wait(for: [folded], timeout: 8), .completed,
                           "The assistant is the whole pill on the opened order (\(language)), \(assistant.frame.width) points wide.")
            app.terminate()
        }
    }
}
