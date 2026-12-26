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

    /// Done sits directly above Send, on the owner's word, the questions to
    /// start from are put away while the keyboard is up, and both are as they
    /// were once Done is pressed.
    func testDoneIsAboveSendAndTheQuestionsStepAsideForTheKeyboard() {
        for language in ["en", "ar"] {
            let english = language == "en"
            let app = XCUIApplication()
            app.launchArguments = ["-NetLetDemo", "YES", "-netlet.language", language, "-NetLetUITest", "YES", "-NetLetOpen", "chat"]
            app.launch()

            let starter = app.buttons.matching(NSPredicate(format: "label == %@", english ? "Help me find a product" : "ساعدني في العثور على منتج")).firstMatch
            XCTAssertTrue(starter.waitForExistence(timeout: 20), "No questions to start from (\(language)).")
            let label = NSPredicate(format: "label == %@", english ? "Your message to the assistant" : "رسالتك إلى المساعد")
            var box = app.textViews.matching(label).firstMatch
            if !box.exists { box = app.textFields.matching(label).firstMatch }
            XCTAssertTrue(box.waitForExistence(timeout: 10), "No box to type a question in (\(language)).")
            box.tap()
            XCTAssertTrue(app.keyboards.firstMatch.waitForExistence(timeout: 20), "Pressing the box brought up no keyboard (\(language)).")

            let dones = app.buttons.matching(NSPredicate(format: "label == %@", english ? "Done" : "تم"))
            XCTAssertTrue(dones.firstMatch.waitForExistence(timeout: 20), "No Done above Send (\(language)).")
            // The keyboard's own return key can say Send too; ours is above the keys.
            let keys = app.keyboards.firstMatch.frame
            let sends = app.buttons.matching(NSPredicate(format: "label == %@", english ? "Send" : "أرسل")).allElementsBoundByIndex
            guard let send = sends.first(where: { $0.frame.midY < keys.minY + 20 }) else {
                XCTFail("No Send beside the box, only \(sends.map(\.frame)) with the keys at \(keys) (\(language)).")
                app.terminate()
                continue
            }
            let done = dones.firstMatch.frame
            XCTAssertLessThanOrEqual(done.maxY, send.frame.minY + 1, "Done \(done) is not above Send \(send.frame) (\(language)).")
            XCTAssertLessThan(send.frame.minY - done.maxY, 30, "Done \(done) is not directly above Send \(send.frame) (\(language)).")
            XCTAssertTrue(done.minX < send.frame.maxX && send.frame.minX < done.maxX, "Done \(done) is not over Send \(send.frame) (\(language)).")
            let away = XCTNSPredicateExpectation(predicate: NSPredicate(format: "exists == false"), object: starter)
            XCTAssertEqual(XCTWaiter().wait(for: [away], timeout: 20), .completed, "The questions stayed over the keyboard (\(language)).")
            XCTAssertEqual(dones.count, 1, "There is more than one Done with the keyboard up (\(language)).")

            dones.firstMatch.tap()
            let gone = XCTNSPredicateExpectation(predicate: NSPredicate(format: "exists == false"), object: app.keyboards.firstMatch)
            XCTAssertEqual(XCTWaiter().wait(for: [gone], timeout: 20), .completed, "Done did not put the keyboard away (\(language)).")
            XCTAssertTrue(starter.waitForExistence(timeout: 20), "The questions did not come back (\(language)).")
            app.terminate()
        }
    }
}
