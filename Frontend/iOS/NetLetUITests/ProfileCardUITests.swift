import XCTest

/// The account's name card is one press, on the owner's word ("when I tap
/// anywhere on this, it should open the your profile page"): its start, its
/// middle and its end each open "Your profile". Only the pencil and "Add a
/// phone number" did before, and a press on the photo or the name did nothing.
final class ProfileCardUITests: XCTestCase {
    override func setUp() {
        continueAfterFailure = false
    }

    func testAPressAnywhereOnTheNameCardOpensYourProfile() {
        check(language: "en", title: "Your profile", back: "Your account")
    }

    func testAPressAnywhereOnTheNameCardOpensYourProfileInArabic() {
        check(language: "ar", title: "ملفك الشخصي", back: "حسابك")
    }

    private func check(language: String, title: String, back: String, file: StaticString = #filePath, line: UInt = #line) {
        let app = XCUIApplication()
        app.launchArguments = ["-NetLetDemo", "YES", "-netlet.language", language, "-NetLetUITest", "YES",
                               "-NetLetDemoAs", "shopper", "-NetLetOpen", "account"]
        app.launch()

        let card = app.buttons["profile-card"]
        XCTAssertTrue(card.waitForExistence(timeout: 20), "The account's name card is not one button.", file: file, line: line)
        XCTAssertFalse(app.staticTexts[title].exists, "\"\(title)\" is on the account page before the card is pressed.", file: file, line: line)

        // The photo's side, the name and email, and the pencil's side (the
        // other way round on the Arabic page, which is the point: every part).
        for (place, x) in [("start", 0.08), ("middle", 0.45), ("end", 0.93)] {
            XCTAssertTrue(card.waitForExistence(timeout: 10) && card.isHittable, "The card is not there to press at its \(place).", file: file, line: line)
            card.coordinate(withNormalizedOffset: CGVector(dx: x, dy: 0.5)).tap()
            XCTAssertTrue(app.staticTexts[title].waitForExistence(timeout: 10),
                          "A press at the card's \(place) did not open \"\(title)\".", file: file, line: line)
            let way = app.buttons[back].firstMatch
            XCTAssertTrue(way.waitForExistence(timeout: 5), "\"\(title)\" has no way back.", file: file, line: line)
            way.tap()
            XCTAssertTrue(card.waitForExistence(timeout: 10), "Back from \"\(title)\" did not return to the account.", file: file, line: line)
        }
        XCTAssertEqual(app.state, .runningForeground, file: file, line: line)
    }
}
