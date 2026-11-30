import XCTest

/// Opening NetLet with Face ID, on the owner's word: with the lock on NetLet
/// opens on its own lock screen and nothing of the shop can be reached until
/// the phone says yes; coming back from another app asks again; and the switch
/// in the Face ID card on "Your profile" turns it on and offers when to ask
/// again. The phone is stood in for by `-NetLetLockAnswers`, one answer per
/// ask, since a simulator has no face to show.
final class AppLockUITests: XCTestCase {
    override func setUp() {
        continueAfterFailure = false
    }

    func testNetLetOpensLockedAndAsksAgainOnComingBack() {
        let app = XCUIApplication()
        app.launchArguments = ["-NetLetDemo", "YES", "-netlet.language", "en", "-NetLetUITest", "YES",
                               "-NetLetDemoAs", "shopper", "-NetLetAppLock", "everyTime",
                               "-NetLetLockAnswers", "cancel,pass,cancel,pass"]
        app.launch()

        let title = app.staticTexts["NetLet is locked"]
        let unlock = app.buttons["app-lock-unlock"]
        XCTAssertTrue(unlock.waitForExistence(timeout: 20), "NetLet did not open on its lock screen.")
        XCTAssertTrue(title.exists, "The lock screen does not say NetLet is locked.")
        XCTAssertEqual(unlock.label, "Unlock with Face ID")
        // The first ask, made by itself as NetLet comes in front, was closed
        // (the stand-in takes 0.3s to answer): the lock stays, and the shop
        // under it cannot be reached.
        settle()
        XCTAssertTrue(enabled(unlock), "The lock screen's button never came back after the first ask.")
        XCTAssertFalse(shopReachable(app), "The shop could be reached under the lock.")

        unlock.tap()
        XCTAssertTrue(gone(title), "Unlocking did not open NetLet.")
        XCTAssertTrue(shopReachable(app, wait: 10), "The shop is not there once NetLet is unlocked.")

        // Away to the home screen and back: "Every time" asks again.
        XCUIDevice.shared.press(.home)
        _ = XCTWaiter.wait(for: [XCTestExpectation(description: "away")], timeout: 2)
        app.activate()
        XCTAssertTrue(unlock.waitForExistence(timeout: 15), "Coming back did not lock NetLet again.")
        settle()
        XCTAssertTrue(enabled(unlock))
        XCTAssertFalse(shopReachable(app), "The shop could be reached under the lock on coming back.")
        unlock.tap()
        XCTAssertTrue(gone(title), "Unlocking again did not open NetLet.")
        XCTAssertTrue(shopReachable(app, wait: 10))
        XCTAssertEqual(app.state, .runningForeground)
    }

    func testTheLockScreenIsInArabic() {
        let app = XCUIApplication()
        app.launchArguments = ["-NetLetDemo", "YES", "-netlet.language", "ar", "-NetLetUITest", "YES",
                               "-NetLetDemoAs", "shopper", "-NetLetAppLock", "everyTime",
                               "-NetLetLockAnswers", "cancel"]
        app.launch()
        let unlock = app.buttons["app-lock-unlock"]
        XCTAssertTrue(unlock.waitForExistence(timeout: 20), "NetLet did not open on its lock screen in Arabic.")
        XCTAssertTrue(app.staticTexts["نت\u{2011}لت مقفل"].exists, "The lock screen does not say NetLet is locked in Arabic.")
        XCTAssertEqual(unlock.label, "الفتح باستخدام بصمة الوجه")
    }

    func testTheSwitchInTheFaceIDCardTurnsTheLockOn() {
        let app = XCUIApplication()
        app.launchArguments = ["-NetLetDemo", "YES", "-netlet.language", "en", "-NetLetUITest", "YES",
                               "-NetLetDemoAs", "shopper", "-NetLetOpen", "faceIdCard"]
        app.launch()

        let toggle = app.switches["app-lock-switch"]
        XCTAssertTrue(toggle.waitForExistence(timeout: 20), "The Face ID card has no switch to open NetLet with Face ID.")
        // Asked only once on the screen: XCTest raises for a switch wholly below it.
        let screen = app.windows.firstMatch.frame
        var swipes = 0
        while !(screen.intersects(toggle.frame) && toggle.isHittable) && swipes < 5 {
            app.swipeUp(velocity: .slow)
            swipes += 1
        }
        XCTAssertEqual(toggle.value as? String, "0", "The lock is on before anybody turned it on.")
        XCTAssertFalse(app.buttons["app-lock-everyTime"].exists, "When to ask again is offered with the lock off.")
        /* Run 354 failed here once: a tap on a page still gliding from the
           swipe only stops the glide, and the switch never flips. Pressed
           once the switch has stopped moving. Run 360 failed the same way
           with no swipe: `-NetLetOpen faceIdCard` scrolls the page to the
           card by itself 700ms after "Your profile" appears, and a quarter
           second of stillness could fall inside those 700ms, so the press
           landed as the page jumped. Past that scroll, and still for half a
           second. */
        settle()
        let still = untilStill(toggle, steady: 2)
        print("TEST-NOTE app lock switch: \(swipes) swipe(s), still after \(String(format: "%.1f", still))s at \(toggle.frame)")

        // The switch's own knob, at the row's end.
        toggle.coordinate(withNormalizedOffset: CGVector(dx: 0.93, dy: 0.5)).tap()
        let hour = app.buttons["app-lock-oneHour"]
        XCTAssertTrue(hour.waitForExistence(timeout: 10), "Turning the lock on did not offer when to ask again (the switch reads \(toggle.value as? String ?? "?")).")
        XCTAssertEqual(toggle.value as? String, "1", "The switch did not stay on once the phone said yes.")
        XCTAssertTrue(app.buttons["app-lock-everyTime"].isSelected, "Every time is not the choice to start with.")
        hour.tap()
        XCTAssertTrue(selected(hour), "After 1 hour was not chosen.")
        XCTAssertFalse(app.buttons["app-lock-everyTime"].isSelected)

        // Off again: the choice goes with it.
        toggle.coordinate(withNormalizedOffset: CGVector(dx: 0.93, dy: 0.5)).tap()
        XCTAssertTrue(gone(hour), "When to ask again stayed with the lock off.")
        XCTAssertEqual(toggle.value as? String, "0")
    }

    /// Long enough for the ask NetLet makes by itself to have come and gone,
    /// so a press on the button is the next ask and not lost under that one.
    private func settle() {
        _ = XCTWaiter.wait(for: [XCTestExpectation(description: "the first ask")], timeout: 1.5)
    }

    /// The tab bar is there and can be pressed.
    private func shopReachable(_ app: XCUIApplication, wait: TimeInterval = 0) -> Bool {
        let home = app.tabBars.buttons["Home"]
        if wait > 0 { _ = home.waitForExistence(timeout: wait) }
        return home.exists && home.isHittable
    }

    private func enabled(_ element: XCUIElement, timeout: TimeInterval = 10) -> Bool {
        let wait = XCTNSPredicateExpectation(predicate: NSPredicate(format: "isEnabled == true"), object: element)
        return XCTWaiter().wait(for: [wait], timeout: timeout) == .completed
    }

    private func selected(_ element: XCUIElement, timeout: TimeInterval = 5) -> Bool {
        let wait = XCTNSPredicateExpectation(predicate: NSPredicate(format: "isSelected == true"), object: element)
        return XCTWaiter().wait(for: [wait], timeout: timeout) == .completed
    }

    /// Waits until the element's frame reads the same twice, a quarter of a
    /// second apart — the page under it has stopped gliding — and says how long.
    /// Waits until the element's frame has held for `steady` quarter
    /// seconds in a row.
    private func untilStill(_ element: XCUIElement, steady: Int = 1, timeout: TimeInterval = 5) -> TimeInterval {
        let start = Date()
        var last = element.frame
        var held = 0
        while Date().timeIntervalSince(start) < timeout {
            _ = XCTWaiter.wait(for: [XCTestExpectation(description: "a quarter second")], timeout: 0.25)
            let now = element.frame
            if now == last { held += 1 } else { held = 0 }
            if held >= steady { break }
            last = now
        }
        return Date().timeIntervalSince(start)
    }

    private func gone(_ element: XCUIElement, timeout: TimeInterval = 10) -> Bool {
        let wait = XCTNSPredicateExpectation(predicate: NSPredicate(format: "exists == false"), object: element)
        return XCTWaiter().wait(for: [wait], timeout: timeout) == .completed
    }
}
