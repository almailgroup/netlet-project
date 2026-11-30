import XCTest

/// Face ID is the third way to sign in, and only for an address this phone
/// holds a key for: the recorded demo's phone has one for the demo shopper,
/// so typing that address draws the tile and the Face ID button, and another
/// address takes them away again.
final class FaceIDUITests: XCTestCase {
    override func setUp() {
        continueAfterFailure = false
    }

    func testTheTileShowsForTheAddressWithAKeyAndGoesForAnother() {
        let app = XCUIApplication()
        app.launchArguments = ["-NetLetDemo", "YES", "-netlet.language", "en", "-NetLetUITest", "YES", "-NetLetOpen", "faceId"]
        app.launch()

        let signIn = app.buttons["Sign in with Face ID"]
        XCTAssertTrue(signIn.waitForExistence(timeout: 20), "The Face ID button is not drawn for the address with a key.")
        XCTAssertTrue(app.buttons["Face ID"].exists, "The third tile is not drawn.")
        XCTAssertFalse(app.secureTextFields.firstMatch.exists, "Face ID asks for no password.")

        let email = app.textFields.firstMatch
        XCTAssertTrue(email.exists)
        email.tap()
        // Once (run 344) the tap left the field without the keyboard's focus
        // after the screen had taken 37 seconds to settle; say what the tap
        // left behind, so a second time says whether it is the screen.
        let focused = (email.value(forKey: "hasKeyboardFocus") as? Bool) ?? false
        print("TEST-NOTE faceid tap: field focused \(focused), keyboards \(app.keyboards.count)")
        let typed = (email.value as? String) ?? ""
        email.typeText(String(repeating: XCUIKeyboardKey.delete.rawValue, count: typed.count) + "someone@shop.test")
        // A second time (run 46474316548) the field was focused and the
        // keyboard up, and the tile was still read as drawn: with the
        // keyboard up every read of the screen took 4 to 6 seconds on that
        // Mac, so a wait of 5 held one read. The wait is the first one's 20
        // now, and a tile that stays says what the box holds — the old
        // address means the typing never arrived, the new one that the tile
        // stayed over it.
        if !gone(app.buttons["Face ID"]) {
            let holds = (email.value as? String) ?? "nothing readable"
            XCTFail("The tile stayed for an address this phone has no key for. The box holds \"\(holds)\", keyboards \(app.keyboards.count).")
        }
        XCTAssertFalse(signIn.exists)
        XCTAssertTrue(app.secureTextFields.firstMatch.waitForExistence(timeout: 10), "The password box is back.")
    }

    private func gone(_ element: XCUIElement, timeout: TimeInterval = 20) -> Bool {
        let wait = XCTNSPredicateExpectation(predicate: NSPredicate(format: "exists == false"), object: element)
        return XCTWaiter().wait(for: [wait], timeout: timeout) == .completed
    }
}
