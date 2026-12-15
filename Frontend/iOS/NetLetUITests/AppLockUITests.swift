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

        XCTAssertTrue(pressUnlock(app, unlock, title, when: "at launch"),
                      "Unlocking did not open NetLet. What the lock saw: \(lockTrace(app))")
        XCTAssertTrue(shopReachable(app, wait: 10), "The shop is not there once NetLet is unlocked.")

        // Away to the home screen and back: "Every time" asks again.
        XCUIDevice.shared.press(.home)
        _ = XCTWaiter.wait(for: [XCTestExpectation(description: "away")], timeout: 2)
        app.activate()
        XCTAssertTrue(unlock.waitForExistence(timeout: 15), "Coming back did not lock NetLet again.")
        settle()
        XCTAssertTrue(enabled(unlock))
        XCTAssertFalse(shopReachable(app), "The shop could be reached under the lock on coming back.")
        XCTAssertTrue(pressUnlock(app, unlock, title, when: "on coming back"),
                      "Unlocking again did not open NetLet. What the lock saw: \(lockTrace(app))")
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
        let hour = app.buttons["app-lock-oneHour"]
        XCTAssertTrue(pressOn(toggle, until: hour, in: app),
                      "Turning the lock on did not offer when to ask again (the switch reads \(toggle.value as? String ?? "?")). What the app saw: \(trace(app))")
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

    /// Presses the switch on and waits for `hour`. iOS run 49649023172 failed
    /// here once: the step log showed the press synthesized on the switch's
    /// knob, on a page still for most of a second, and the switch never moved
    /// — on a screen nothing in that build had touched. The step log cannot
    /// tell a touch the simulator never delivered from a switch that took it
    /// and stayed off, so the app notes each press of the switch and how
    /// turning it on ended (`AppLockRow`, under `-NetLetUITest`). A press it
    /// never saw is made once more, with a note on the run; one it saw that
    /// did not turn the lock on fails with what it saw.
    private func pressOn(_ toggle: XCUIElement, until hour: XCUIElement, in app: XCUIApplication) -> Bool {
        toggle.coordinate(withNormalizedOffset: CGVector(dx: 0.93, dy: 0.5)).tap()
        if hour.waitForExistence(timeout: 6) { return true }
        let seen = trace(app)
        guard !seen.contains("lock switch on") else { return false }
        print("TEST-NOTE app lock the app never saw the press on the switch; pressing again. Trace: \(seen)")
        settle()
        _ = untilStill(toggle, steady: 2)
        toggle.coordinate(withNormalizedOffset: CGVector(dx: 0.93, dy: 0.5)).tap()
        return hour.waitForExistence(timeout: 10)
    }

    /// What the app noted (`ScrollTrace`), in the pieces it hands over.
    private func trace(_ app: XCUIApplication) -> String {
        var whole = ""
        for index in 0..<8 {
            let name = index == 0 ? "scroll-trace" : "scroll-trace-\(index)"
            let piece = app.descendants(matching: .any).matching(identifier: name).firstMatch
            guard let value = (try? piece.snapshot())?.value as? String, !value.isEmpty else { break }
            whole += value
        }
        return whole.isEmpty ? "no trace" : whole
    }

    /// Presses Unlock and waits for the lock to go.
    ///
    /// iOS run 46506032367 failed here once, on a Mac slow enough to take 25
    /// seconds to launch the app. The test's own screen recording showed the
    /// press land on the button's centre (it dimmed) and then nothing: no ask,
    /// no redraw, the same pixels until the test gave up — and nothing in the
    /// lock ignores a finished press while it is locked and not asking. So the
    /// lock keeps its own account under a UI test (`LockTrace`: each touch
    /// down, up or lost, the button's action, each ask and answer), and a
    /// press that account shows never became an ask is made once more, with
    /// what the lock saw printed as a note on the run. A press that did ask
    /// and still left NetLet locked fails as before.
    private func pressUnlock(_ app: XCUIApplication, _ unlock: XCUIElement, _ title: XCUIElement, when: String) -> Bool {
        unlock.tap()
        if gone(title) { return true }
        let saw = lockTrace(app)
        guard !pressAsked(saw), unlock.exists else { return false }
        print("TEST-NOTE app lock \(when): the first press never asked, pressed again. The lock saw: \(saw)")
        unlock.tap()
        return gone(title)
    }

    /// Whether the last press the lock's window was sent went on to ask the
    /// phone, by the lock's own account: an "ask" after the last "down". No
    /// "down" at all is a press that never reached the lock's window.
    private func pressAsked(_ trace: String) -> Bool {
        let events = trace.components(separatedBy: " | ").map { entry -> String in
            guard let space = entry.firstIndex(of: " ") else { return entry }
            return String(entry[entry.index(after: space)...])
        }
        guard let down = events.lastIndex(of: "down") else { return false }
        return events[down...].contains("ask")
    }

    /// What the lock saw, in its own words (`LockTraceMarker`).
    private func lockTrace(_ app: XCUIApplication) -> String {
        let marker = app.descendants(matching: .any).matching(identifier: "app-lock-trace").firstMatch
        guard let value = (try? marker.snapshot())?.value as? String, !value.isEmpty else { return "no trace" }
        return value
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
