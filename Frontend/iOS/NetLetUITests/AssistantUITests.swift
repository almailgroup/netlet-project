import XCTest

/// The shop assistant's conversation: a greeting by the part of the day, the
/// questions to start from as cards, and the last question edited — put back
/// in the box with a line saying so, and Cancel taking it away. The demo has
/// no gateway, so the answer fails at once, which is when a question is edited
/// most: an answer that did not come.
final class AssistantUITests: XCTestCase {
    override func setUp() {
        continueAfterFailure = false
    }

    func testTheChatGreetsOffersCardsAndEditsTheLastQuestion() {
        for language in ["en", "ar"] {
            let english = language == "en"
            let app = XCUIApplication()
            app.launchArguments = ["-NetLetDemo", "YES", "-netlet.language", language, "-NetLetUITest", "YES", "-NetLetOpen", "chat"]
            app.launch()

            let greetings = english ? ["Good morning", "Good afternoon", "Good evening"] : ["صباح الخير", "طاب يومك", "مساء الخير"]
            let greeting = app.staticTexts.matching(NSPredicate(format: "label BEGINSWITH %@ OR label BEGINSWITH %@ OR label BEGINSWITH %@", greetings[0], greetings[1], greetings[2])).firstMatch
            XCTAssertTrue(greeting.waitForExistence(timeout: 20), "No greeting on the chat's welcome (\(language)).")

            let starter = english ? "Help me find a product" : "ساعدني في العثور على منتج"
            let card = app.buttons.matching(NSPredicate(format: "label == %@", starter)).firstMatch
            XCTAssertTrue(card.waitForExistence(timeout: 10), "No starter card \"\(starter)\" (\(language)).")
            let cards = (english ? ["When will my order arrive?", "How do returns work?", "How can I pay?"] : ["متى يصل طلبي؟", "كيف يعمل الإرجاع؟", "كيف أدفع؟"])
                .filter { app.buttons.matching(NSPredicate(format: "label == %@", $0)).firstMatch.exists }
            XCTAssertEqual(cards.count, 3, "The welcome is four cards (\(language)); found \(cards.count + 1).")
            card.tap()

            let edit = app.buttons.matching(NSPredicate(format: "label == %@", english ? "Edit question" : "عدّل السؤال")).firstMatch
            XCTAssertTrue(edit.waitForExistence(timeout: 20), "No Edit question under the last question (\(language)).")
            edit.tap()
            let editing = app.staticTexts.matching(NSPredicate(format: "label == %@", english ? "Editing your question" : "تعدّل سؤالك")).firstMatch
            XCTAssertTrue(editing.waitForExistence(timeout: 10), "Editing the question is not said above the box (\(language)).")
            XCTAssertFalse(edit.exists, "Edit question is still offered while the question is being edited (\(language)).")

            app.buttons.matching(NSPredicate(format: "label == %@", english ? "Cancel" : "إلغاء")).firstMatch.tap()
            let gone = XCTNSPredicateExpectation(predicate: NSPredicate(format: "exists == false"), object: editing)
            XCTAssertEqual(XCTWaiter().wait(for: [gone], timeout: 10), .completed, "Cancel did not stop editing (\(language)).")
            app.terminate()
        }
    }
}
