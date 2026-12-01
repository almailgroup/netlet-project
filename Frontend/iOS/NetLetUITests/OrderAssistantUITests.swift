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
            // The pill folds by a width, so give it a moment to settle. Read
            // the frame afresh each time: a predicate on `frame.size.width`
            // never evaluates against an XCUIElement, so it timed out over a
            // mark 50 points wide (run 46629909497).
            let deadline = Date().addingTimeInterval(8)
            var width = assistant.frame.width
            while width >= 80, Date() < deadline {
                RunLoop.current.run(until: Date().addingTimeInterval(0.25))
                width = assistant.frame.width
            }
            XCTAssertLessThan(width, 80, "The assistant is the whole pill on the opened order (\(language)), \(width) points wide.")
            app.terminate()
        }
    }
}
