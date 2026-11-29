import XCTest
@testable import NetLet

/// Opening NetLet with Face ID (`AppLock`): it turns on only once the phone
/// has said yes, a cold launch is opening the app, coming back asks again
/// after the chosen time away, a prompt closed is not asked again by itself,
/// and a phone that can no longer ask turns the lock off rather than shutting
/// anybody out.
@MainActor
final class AppLockTests: XCTestCase {
    private var defaults: UserDefaults!
    private let suite = "net.netlet.tests.app-lock"

    override func setUp() async throws {
        defaults = UserDefaults(suiteName: suite)
        defaults.removePersistentDomain(forName: suite)
    }

    override func tearDown() async throws {
        defaults.removePersistentDomain(forName: suite)
    }

    private func lock(_ answers: [AppLockAnswer] = [], canAsk: Bool = true) -> (AppLock, StandInLock) {
        let phone = StandInLock(answers: answers)
        let asked: AppLockAuthenticating = canAsk ? phone : NoPasscode()
        return (AppLock(authenticator: asked, defaults: defaults, reason: { "Unlock NetLet" }), phone)
    }

    func testTheRuleCountsTheTimeAway() {
        XCTAssertTrue(AppLockRule.locksOnReturn(awayFor: 0, delay: .everyTime))
        XCTAssertTrue(AppLockRule.locksOnReturn(awayFor: 0.5, delay: .everyTime))
        XCTAssertFalse(AppLockRule.locksOnReturn(awayFor: 59, delay: .oneMinute))
        XCTAssertTrue(AppLockRule.locksOnReturn(awayFor: 60, delay: .oneMinute))
        XCTAssertFalse(AppLockRule.locksOnReturn(awayFor: 899, delay: .fifteenMinutes))
        XCTAssertTrue(AppLockRule.locksOnReturn(awayFor: 3600, delay: .oneHour))
        // A clock moved backwards is never a way in.
        XCTAssertTrue(AppLockRule.locksOnReturn(awayFor: -5, delay: .oneHour))
    }

    func testOffByDefaultAndNothingIsLocked() {
        let (lock, _) = lock()
        XCTAssertFalse(lock.enabled)
        XCTAssertFalse(lock.locked)
        XCTAssertEqual(lock.delay, .everyTime)
        lock.left()
        XCTAssertFalse(lock.shows, "With the lock off, nothing covers NetLet in the background.")
    }

    func testItTurnsOnOnlyOnceThePhoneSaysYes() async {
        let (lock, phone) = lock([.cancelled, .passed])
        let first = await lock.turnOn(reason: "Use Face ID to open NetLet")
        XCTAssertFalse(first)
        XCTAssertFalse(lock.enabled, "A prompt closed left the lock on.")
        XCTAssertFalse(defaults.bool(forKey: AppLock.enabledKey))
        let second = await lock.turnOn(reason: "Use Face ID to open NetLet")
        XCTAssertTrue(second)
        XCTAssertTrue(lock.enabled)
        XCTAssertTrue(defaults.bool(forKey: AppLock.enabledKey))
        XCTAssertFalse(lock.locked, "Turning it on locked the app under the switch.")
        XCTAssertEqual(phone.asked, 2)
    }

    func testAColdLaunchWithTheLockOnIsLockedAndAsksOnce() async {
        AppLock.store(delay: .everyTime, in: defaults)
        let (lock, phone) = lock([.cancelled, .passed])
        XCTAssertTrue(lock.locked, "A cold launch did not open on the lock screen.")
        await lock.becameActive()
        XCTAssertTrue(lock.locked, "A prompt closed opened NetLet.")
        // The prompt going makes the app active again: it must not ask again by itself.
        await lock.becameActive()
        XCTAssertEqual(phone.asked, 1, "A prompt closed was asked again at once.")
        // The lock screen's button asks.
        await lock.unlock()
        XCTAssertFalse(lock.locked)
        XCTAssertFalse(lock.shows)
        XCTAssertEqual(phone.asked, 2)
    }

    func testComingBackAsksAfterTheChosenTimeAway() async {
        AppLock.store(delay: .oneMinute, in: defaults)
        let (lock, phone) = lock()
        await lock.becameActive()
        XCTAssertFalse(lock.locked)
        let left = Date(timeIntervalSince1970: 1_000)
        // Away for 30 seconds: covered in the app switcher, then simply back.
        lock.left(at: left)
        XCTAssertTrue(lock.shows, "The app switcher's picture was not covered.")
        XCTAssertFalse(lock.locked)
        lock.returned(at: left.addingTimeInterval(30))
        XCTAssertFalse(lock.locked, "Half a minute away locked a lock set to a minute.")
        XCTAssertFalse(lock.shows)
        // Away for two minutes: locked, and asked once it is in front.
        lock.left(at: left)
        lock.returned(at: left.addingTimeInterval(120))
        XCTAssertTrue(lock.locked)
        await lock.becameActive()
        XCTAssertFalse(lock.locked)
        XCTAssertEqual(phone.asked, 2)
    }

    func testEveryTimeAsksOnEveryReturn() async {
        AppLock.store(delay: .everyTime, in: defaults)
        let (lock, _) = lock()
        await lock.becameActive()
        let left = Date(timeIntervalSince1970: 5_000)
        lock.left(at: left)
        lock.returned(at: left.addingTimeInterval(1))
        XCTAssertTrue(lock.locked, "Every time did not ask on a return a second later.")
    }

    func testLeavingFromTheLockScreenAsksAgainOnReturn() async {
        AppLock.store(delay: .oneHour, in: defaults)
        let (lock, phone) = lock([.cancelled, .cancelled, .passed])
        await lock.becameActive()
        XCTAssertTrue(lock.locked)
        // Off to another app from the lock screen, back a moment later: still locked, asked by itself again.
        let left = Date(timeIntervalSince1970: 9_000)
        lock.left(at: left)
        lock.returned(at: left.addingTimeInterval(2))
        XCTAssertTrue(lock.locked, "A short absence from the lock screen opened NetLet.")
        await lock.becameActive()
        XCTAssertEqual(phone.asked, 2)
        await lock.unlock()
        XCTAssertFalse(lock.locked)
    }

    func testAPhoneThatCanNoLongerAskTurnsTheLockOff() async {
        AppLock.store(delay: .everyTime, in: defaults)
        let (lock, _) = lock(canAsk: false)
        XCTAssertTrue(lock.locked)
        await lock.becameActive()
        XCTAssertFalse(lock.locked, "A phone with no passcode was shut out of NetLet.")
        XCTAssertFalse(lock.enabled)
        XCTAssertFalse(defaults.bool(forKey: AppLock.enabledKey))
    }

    func testAnUnavailableAnswerTurnsTheLockOff() async {
        AppLock.store(delay: .everyTime, in: defaults)
        let (lock, _) = lock([.unavailable])
        await lock.becameActive()
        XCTAssertFalse(lock.locked)
        XCTAssertFalse(lock.enabled)
    }

    func testTurningOffOpensAndForgets() async {
        AppLock.store(delay: .fifteenMinutes, in: defaults)
        let (lock, _) = lock([.cancelled])
        await lock.becameActive()
        XCTAssertTrue(lock.locked)
        lock.turnOff()
        XCTAssertFalse(lock.locked)
        XCTAssertFalse(lock.enabled)
        XCTAssertFalse(defaults.bool(forKey: AppLock.enabledKey))
        // A new launch on this phone opens straight in.
        let (again, _) = self.lock()
        XCTAssertFalse(again.locked)
    }

    func testTheDelayIsKept() {
        let (lock, _) = lock()
        lock.setDelay(.oneHour)
        let (again, _) = self.lock()
        XCTAssertEqual(again.delay, .oneHour)
    }

    func testTheChoicesAreTheDictionarysWords() {
        for delay in AppLockDelay.allCases {
            XCTAssertTrue(Phrasebook.shared.has(delay.titleKey), "\(delay.titleKey) is not in the dictionary.")
        }
    }

    func testSigningOutTurnsTheLockOff() async {
        let app = AppModel.live(arguments: ["-NetLetDemo"])
        _ = await app.lock.turnOn(reason: "Use Face ID to open NetLet")
        XCTAssertTrue(app.lock.enabled)
        await app.signOut()
        XCTAssertFalse(app.lock.enabled, "Signing out left the next person on this phone behind somebody else's lock.")
        app.lock.turnOff()
    }
}

/// A phone with no passcode set: it can ask nothing.
@MainActor
private final class NoPasscode: AppLockAuthenticating {
    func canAsk() -> Bool { false }
    func ask(reason: String) async -> AppLockAnswer { .unavailable }
}
