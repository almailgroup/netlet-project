import XCTest

/// "Where you're signed in" on Your profile, from the recorded answers: this
/// phone first and marked, each device by the name the server gave it, and
/// a device signed out only behind its question, Cancel keeping it.
final class SignedInDevicesUITests: XCTestCase {
    override func setUp() {
        continueAfterFailure = false
    }

    func testADeviceIsSignedOutBehindItsQuestion() {
        check(language: "en", title: "Where you're signed in", thisDevice: "This device",
              signOut: "Sign out", cancel: "Cancel", question: "Sign out that device?", ended: "That device is signed out")
    }

    func testADeviceIsSignedOutBehindItsQuestionInArabic() {
        check(language: "ar", title: "أين سجّلت الدخول", thisDevice: "هذا الجهاز",
              signOut: "تسجيل الخروج", cancel: "إلغاء", question: "تسجيل الخروج من ذلك الجهاز؟", ended: "سُجّل خروج ذلك الجهاز")
    }

    private func check(language: String, title: String, thisDevice: String, signOut: String, cancel: String, question: String, ended: String,
                       file: StaticString = #filePath, line: UInt = #line) {
        let app = XCUIApplication()
        app.launchArguments = ["-NetLetDemo", "YES", "-netlet.language", language, "-NetLetUITest", "YES",
                               "-NetLetDemoAs", "shopper", "-NetLetOpen", "signedInDevices"]
        app.launch()

        let card = app.descendants(matching: .any)["signed-in-devices"]
        XCTAssertTrue(card.waitForExistence(timeout: 20), "Your profile has no \"\(title)\" card.", file: file, line: line)
        XCTAssertTrue(app.staticTexts[title].waitForExistence(timeout: 5), "The card has no title.", file: file, line: line)
        XCTAssertTrue(app.staticTexts[thisDevice].exists, "This phone's session is not marked as this device.", file: file, line: line)

        // Chrome on Windows, the other device the recording signed in from.
        let row = app.buttons.matching(NSPredicate(format: "label BEGINSWITH %@ AND label CONTAINS %@", "\(signOut):", "Chrome on Windows")).firstMatch
        let screen = app.windows.firstMatch.frame
        var swipes = 0
        while !(row.exists && screen.intersects(row.frame) && row.isHittable), swipes < 6 {
            app.swipeUp(velocity: .slow)
            swipes += 1
        }
        XCTAssertTrue(row.exists, "Chrome on Windows has no Sign out. Its buttons read: \(named(app, "Chrome on Windows"))", file: file, line: line)
        row.tap()

        let asked = app.alerts[question]
        XCTAssertTrue(asked.waitForExistence(timeout: 6), "Sign out did not ask first.", file: file, line: line)
        XCTAssertTrue(asked.buttons[cancel].exists, "The question has no Cancel.", file: file, line: line)
        asked.buttons[cancel].tap()
        let gone = XCTNSPredicateExpectation(predicate: NSPredicate(format: "exists == false"), object: asked)
        XCTAssertEqual(XCTWaiter().wait(for: [gone], timeout: 6), .completed, "The question stayed up after Cancel.", file: file, line: line)

        // Asked again, and answered yes this time.
        row.tap()
        XCTAssertTrue(asked.waitForExistence(timeout: 6), "Sign out did not ask the second time.", file: file, line: line)
        asked.buttons[signOut].tap()
        XCTAssertTrue(app.staticTexts[ended].waitForExistence(timeout: 8), "Signing the device out did not say so.", file: file, line: line)
        XCTAssertEqual(app.state, .runningForeground, file: file, line: line)
    }

    /// Each button naming `device`, its invisible marks spelled out: an Arabic name built as a
    /// localized literal was wrapped in direction isolates, which a prefix match cannot see.
    private func named(_ app: XCUIApplication, _ device: String) -> String {
        let found = app.buttons.matching(NSPredicate(format: "label CONTAINS %@", device)).allElementsBoundByIndex
        return found.map { button in
            button.label.unicodeScalars.map { $0.properties.generalCategory == .format ? "<U+\(String($0.value, radix: 16, uppercase: true))>" : String($0) }.joined()
        }.joined(separator: " | ")
    }
}
