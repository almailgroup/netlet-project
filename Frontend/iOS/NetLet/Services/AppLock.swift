import Foundation
import LocalAuthentication
import Observation
import SwiftUI
import UIKit

/// Opening NetLet with Face ID, on the owner's word ("add an option that lets
/// you choose if you want to open the app using your Face ID"): a switch in
/// the Face ID card on "Your profile", and while it is on NetLet opens on its
/// own locked screen and asks for Face ID (or Touch ID) before anything of the
/// account shows. **The iPhone's passcode always works too**
/// (`.deviceOwnerAuthentication`), so a face the phone does not recognise —
/// a mask, a cap, the dark — never locks anybody out of their own shop.
///
/// It is the phone's alone: NetLet keeps no record of it, the server is never
/// asked, and it is unrelated to signing in with Face ID (`FaceIDModel`) — a
/// phone can have either without the other. Signing out turns it off, so the
/// next person to sign in on the phone is not held to somebody else's lock.

/// How soon NetLet asks again once it has been left.
enum AppLockDelay: String, CaseIterable, Identifiable, Sendable {
    case everyTime, oneMinute, fifteenMinutes, oneHour

    var id: String { rawValue }

    var seconds: TimeInterval {
        switch self {
        case .everyTime: return 0
        case .oneMinute: return 60
        case .fifteenMinutes: return 15 * 60
        case .oneHour: return 60 * 60
        }
    }

    /// Its words in the choice, short enough for four in one track.
    var titleKey: String {
        switch self {
        case .everyTime: return "ios.appLock.everyTime"
        case .oneMinute: return "ios.appLock.oneMinute"
        case .fifteenMinutes: return "ios.appLock.fifteenMinutes"
        case .oneHour: return "ios.appLock.oneHour"
        }
    }
}

/// The rule, pure.
enum AppLockRule {
    /// Coming back after `away` seconds in the background locks NetLet again.
    /// A clock moved backwards reads as long enough: a change of the time is
    /// never a way in.
    static func locksOnReturn(awayFor away: TimeInterval, delay: AppLockDelay) -> Bool {
        away < 0 || away >= delay.seconds
    }
}

/// What asking came to.
enum AppLockAnswer: Equatable, Sendable {
    /// The face, the finger or the passcode: NetLet opens.
    case passed
    /// Closed, or the app went away mid-prompt: still locked, and the lock
    /// screen's button asks again.
    case cancelled
    /// The phone can no longer ask at all (its passcode was taken away): the
    /// lock cannot be kept, so it is turned off rather than shutting anybody out.
    case unavailable
}

/// Who asks, behind a protocol so a test or the recorded demo can stand in
/// for the phone.
@MainActor
protocol AppLockAuthenticating: AnyObject {
    func canAsk() -> Bool
    func ask(reason: String) async -> AppLockAnswer
}

/// The phone itself: Face ID or Touch ID, and the passcode when either fails.
@MainActor
final class DeviceOwnerLock: AppLockAuthenticating {
    func canAsk() -> Bool {
        LAContext().canEvaluatePolicy(.deviceOwnerAuthentication, error: nil)
    }

    func ask(reason: String) async -> AppLockAnswer {
        let context = LAContext()
        do {
            return try await context.evaluatePolicy(.deviceOwnerAuthentication, localizedReason: reason) ? .passed : .cancelled
        } catch {
            if let code = (error as? LAError)?.code,
               [.userCancel, .appCancel, .systemCancel, .notInteractive].contains(code) {
                return .cancelled
            }
            // Anything else is a retry while the phone can still ask, and the
            // lock's end only when it cannot.
            return canAsk() ? .cancelled : .unavailable
        }
    }
}

/// The recorded demo's and the UI tests' phone: it answers from
/// `-NetLetLockAnswers` ("cancel,pass,…", one per ask, in order), then passes.
@MainActor
final class StandInLock: AppLockAuthenticating {
    private var answers: [AppLockAnswer]
    private let pause: Duration
    private(set) var asked = 0

    init(answers: [AppLockAnswer] = [], pause: Duration = .zero) {
        self.answers = answers
        self.pause = pause
    }

    /// Read from the launch: the screenshots' `-NetLetOpen appLock` keeps the
    /// lock screen up by cancelling its first ask.
    static func fromLaunch() -> StandInLock {
        let defaults = UserDefaults.standard
        let given = defaults.string(forKey: "NetLetLockAnswers")
            ?? (defaults.string(forKey: "NetLetOpen") == "appLock" ? "cancel" : "")
        let answers: [AppLockAnswer] = given.split(separator: ",").compactMap {
            switch $0.trimmingCharacters(in: .whitespaces) {
            case "pass": return .passed
            case "cancel": return .cancelled
            case "unavailable": return .unavailable
            default: return nil
            }
        }
        // A moment, as a prompt takes, so a test can see the lock screen first.
        return StandInLock(answers: answers, pause: .milliseconds(300))
    }

    func canAsk() -> Bool { true }

    func ask(reason: String) async -> AppLockAnswer {
        asked += 1
        if pause > .zero { try? await Task.sleep(for: pause) }
        return answers.isEmpty ? .passed : answers.removeFirst()
    }
}

/// The lock's state: on or off, how soon it asks again, and whether NetLet is
/// locked now. The lock screen itself is drawn in a window of its own above
/// the app (`AppLockWindow`), because a sheet or a full-screen cover the app
/// has open is presented above anything the app's own views draw.
@Observable
@MainActor
final class AppLock {
    static let enabledKey = "netlet.appLock"
    static let delayKey = "netlet.appLockDelay"

    private let authenticator: AppLockAuthenticating
    private let defaults: UserDefaults
    private let reason: @MainActor () -> String

    /// The switch on "Your profile".
    private(set) var enabled: Bool
    private(set) var delay: AppLockDelay
    /// NetLet is locked: the lock screen is up and asks before anything shows.
    private(set) var locked: Bool
    /// In the background with the lock on: the app switcher's picture of
    /// NetLet is the cover, not the account.
    private(set) var covered = false
    /// A prompt is on screen.
    private(set) var asking = false
    /// It asked by itself once in this locking; after a cancel only the lock
    /// screen's button asks, or a prompt closed would open again at once.
    @ObservationIgnored private var askedBySelf = false
    @ObservationIgnored private var leftAt: Date?
    /// Told whenever the lock screen should come, go, or take the keyboard.
    @ObservationIgnored var onChange: (@MainActor () -> Void)?

    /// Whether anything of NetLet's own is hidden right now.
    var shows: Bool { locked || covered }

    init(authenticator: AppLockAuthenticating, defaults: UserDefaults = .standard, reason: @escaping @MainActor () -> String) {
        self.authenticator = authenticator
        self.defaults = defaults
        self.reason = reason
        let on = defaults.bool(forKey: Self.enabledKey)
        enabled = on
        delay = AppLockDelay(rawValue: defaults.string(forKey: Self.delayKey) ?? "") ?? .everyTime
        // A cold launch is opening the app.
        locked = on
    }

    /// Turned on only once the phone has answered yes, so the switch proves
    /// on the spot that it will open NetLet again.
    func turnOn(reason: String) async -> Bool {
        guard !asking else { return false }
        asking = true
        let answer = await authenticator.ask(reason: reason)
        asking = false
        guard answer == .passed else { return false }
        enabled = true
        defaults.set(true, forKey: Self.enabledKey)
        return true
    }

    /// Off: NetLet opens as it always did, now.
    func turnOff() {
        enabled = false
        defaults.removeObject(forKey: Self.enabledKey)
        open()
    }

    func setDelay(_ next: AppLockDelay) {
        delay = next
        defaults.set(next.rawValue, forKey: Self.delayKey)
    }

    /// NetLet went to the background: covered, so the app switcher shows the
    /// cover, and the clock starts for the next return.
    func left(at now: Date = Date()) {
        guard enabled else { return }
        if leftAt == nil { leftAt = now }
        askedBySelf = false
        covered = true
        LockTrace.note("left")
        onChange?()
    }

    /// NetLet came back: locked if it was away long enough, else uncovered.
    func returned(at now: Date = Date()) {
        defer { leftAt = nil }
        guard enabled else { return }
        if !locked, let leftAt, AppLockRule.locksOnReturn(awayFor: now.timeIntervalSince(leftAt), delay: delay) {
            locked = true
        }
        if !locked { covered = false }
        LockTrace.note(locked ? "returned locked" : "returned open")
        onChange?()
    }

    /// NetLet is in front and may show a prompt: it asks by itself, once.
    func becameActive() async {
        guard locked, !asking, !askedBySelf else { return }
        askedBySelf = true
        LockTrace.note("self-ask")
        await unlock()
    }

    /// The lock screen's button, and the ask on arriving.
    func unlock() async {
        guard locked, !asking else {
            LockTrace.note("ignored")
            return
        }
        guard authenticator.canAsk() else {
            turnOff()
            return
        }
        asking = true
        LockTrace.note("ask")
        onChange?()
        let answer = await authenticator.ask(reason: reason())
        asking = false
        LockTrace.note("\(answer)")
        switch answer {
        case .passed: open()
        case .unavailable: turnOff()
        case .cancelled: onChange?()
        }
    }

    private func open() {
        locked = false
        covered = false
        leftAt = nil
        onChange?()
    }

    /// Forgets the lock on this phone: a UI test or a screenshot starts
    /// without one unless it asks (`-NetLetAppLock`).
    static func forget(in defaults: UserDefaults = .standard) {
        defaults.removeObject(forKey: enabledKey)
        defaults.removeObject(forKey: delayKey)
    }

    static func store(delay: AppLockDelay, in defaults: UserDefaults = .standard) {
        defaults.set(true, forKey: enabledKey)
        defaults.set(delay.rawValue, forKey: delayKey)
    }

    /// The app's moves in and out of the background, and back in front.
    private static var observers: [NSObjectProtocol] = []

    static func watch(_ lock: AppLock) {
        guard observers.isEmpty else { return }
        let center = NotificationCenter.default
        observers.append(center.addObserver(forName: UIApplication.didEnterBackgroundNotification, object: nil, queue: .main) { [weak lock] _ in
            MainActor.assumeIsolated { lock?.left() }
        })
        observers.append(center.addObserver(forName: UIApplication.willEnterForegroundNotification, object: nil, queue: .main) { [weak lock] _ in
            MainActor.assumeIsolated { lock?.returned() }
        })
        observers.append(center.addObserver(forName: UIApplication.didBecomeActiveNotification, object: nil, queue: .main) { [weak lock] _ in
            LockTrace.note("active")
            MainActor.assumeIsolated {
                guard let lock else { return }
                Task { await lock.becameActive() }
            }
        })
        // Only for a UI test's account of a press (`LockTrace`): the system
        // takes back a touch in flight when the app stops being in front, and
        // a press that opened nothing is told apart by whether it did.
        observers.append(center.addObserver(forName: UIApplication.willResignActiveNotification, object: nil, queue: .main) { _ in
            LockTrace.note("inactive")
        })
    }
}

/// The lock screen's window: above every window of the app, its sheets and
/// its alerts included, and made the key window while locked so the keyboard
/// goes down and VoiceOver reads the lock screen alone. Shown in the same
/// pass as the app goes to the background, so the app switcher's picture is
/// the cover; a UIKit window rather than a SwiftUI overlay, which a sheet
/// would be drawn above.
@MainActor
final class AppLockWindow {
    private var window: UIWindow?
    private weak var shopWindow: UIWindow?
    private let content: @MainActor () -> AnyView
    /// The launch screen's white, so nothing flashes between them.
    private static let ground = UIColor.white

    init(content: @escaping @MainActor () -> AnyView) {
        self.content = content
    }

    func update(_ lock: AppLock) {
        if lock.shows {
            show(locked: lock.locked)
        } else {
            hide()
        }
    }

    private func show(locked: Bool) {
        if window == nil {
            guard let scene = Self.scene() else { return }
            let host = UIHostingController(rootView: content())
            host.view.backgroundColor = Self.ground
            // A UI test's window notes the touches it is sent (`LockTrace`).
            let made: UIWindow = UITestHooks.on ? TracedLockWindow(windowScene: scene) : LightLockWindow(windowScene: scene)
            made.windowLevel = .alert + 1
            made.backgroundColor = Self.ground
            made.rootViewController = host
            window = made
        }
        guard let window else { return }
        if shopWindow == nil {
            shopWindow = window.windowScene?.windows.first { $0 !== window && $0.windowLevel == .normal }
        }
        window.layer.removeAllAnimations()
        window.alpha = 1
        window.isHidden = false
        window.layoutIfNeeded()
        guard locked, !window.isKeyWindow else { return }
        shopWindow?.endEditing(true)
        shopWindow?.accessibilityElementsHidden = true
        window.makeKey()
        UIAccessibility.post(notification: .screenChanged, argument: nil)
    }

    private func hide() {
        guard let window, !window.isHidden else { return }
        let wasKey = window.isKeyWindow
        shopWindow?.accessibilityElementsHidden = false
        shopWindow?.makeKey()
        // Unlocked, the shop shows through as the lock fades; uncovered after
        // a short absence, it is simply there.
        guard wasKey, !UIAccessibility.isReduceMotionEnabled else {
            window.isHidden = true
            return
        }
        UIView.animate(withDuration: 0.25, animations: { window.alpha = 0 }, completion: { finished in
            if finished, window.alpha == 0 { window.isHidden = true }
        })
        UIAccessibility.post(notification: .screenChanged, argument: nil)
    }

    private static func scene() -> UIWindowScene? {
        let scenes = UIApplication.shared.connectedScenes.compactMap { $0 as? UIWindowScene }
        return scenes.first { $0.activationState == .foregroundActive }
            ?? scenes.first { $0.activationState == .foregroundInactive }
            ?? scenes.first
    }
}

/// The lock's window under a UI test: it notes each touch it is sent — down,
/// up, or lost when the system takes it back — before handing it on, so a
/// press that opened nothing says whether a finger's lift ever arrived
/// (`LockTrace`). A shopper's lock is a plain `UIWindow`.
private final class TracedLockWindow: LightLockWindow {
    override func sendEvent(_ event: UIEvent) {
        if event.type == .touches {
            for touch in event.touches(for: self) ?? [] {
                switch touch.phase {
                case .began: LockTrace.note("down")
                case .ended: LockTrace.note("up")
                case .cancelled: LockTrace.note("lost")
                default: break
                }
            }
        }
        super.sendEvent(event)
    }
}

/// The lock's window, always drawn light: the lock screen is the launch
/// screen's white whatever the app's appearance, and the appearance choice is
/// set on every window (`Appearance.applyToWindows`), which would put a white
/// clock on the white.
class LightLockWindow: UIWindow {
    override var overrideUserInterfaceStyle: UIUserInterfaceStyle {
        get { .light }
        set { super.overrideUserInterfaceStyle = .light }
    }
}

/// What the lock window draws: the launch screen's white and NetLet's logo,
/// the app icon's, and while locked the words and the button that asks
/// again. In the background it is the logo alone, the app switcher's picture.
/// It is always light, like the launch screen it follows, whatever the app's
/// appearance.
struct AppLockScreen: View {
    @Environment(AppModel.self) private var app
    @Environment(LanguageSettings.self) private var l

    var body: some View {
        let lock = app.lock
        let kind = app.faceID.kind
        let name = l.t(kind?.nameKey ?? "ios.biometric.faceId")
        ZStack {
            Color.white.ignoresSafeArea()
            VStack(spacing: 22) {
                Group {
                    if let logo = WebAssets.logo {
                        Image(uiImage: logo)
                            .resizable()
                            .interpolation(.high)
                            .aspectRatio(contentMode: .fit)
                    } else {
                        BrandLogoMark(height: 80)
                    }
                }
                .frame(width: 180, height: 80)
                .accessibilityHidden(true)
                if lock.locked {
                    VStack(spacing: 8) {
                        Text(l.t("ios.appLock.locked"))
                            .font(.inter(24, .heavy))
                            .foregroundStyle(Brand.deepNavy)
                            .multilineTextAlignment(.center)
                            .accessibilityAddTraits(.isHeader)
                        Text(l.t("ios.appLock.lockedBody", ["kind": name]))
                            .font(.inter(15))
                            .foregroundStyle(Brand.deepNavy.opacity(0.78))
                            .multilineTextAlignment(.center)
                            .fixedSize(horizontal: false, vertical: true)
                    }
                    Button {
                        LockTrace.note("button")
                        Task { await lock.unlock() }
                    } label: {
                        HStack(spacing: 8) {
                            if lock.asking {
                                ProgressView().tint(.white)
                            } else {
                                Image(systemName: kind?.symbol ?? "lock.open")
                                    .font(.system(size: 17, weight: .semibold))
                                    .accessibilityHidden(true)
                            }
                            Text(kind == nil ? l.t("ios.appLock.unlockPlain") : l.t("ios.appLock.unlock", ["kind": name]))
                        }
                        .font(.inter(16, .bold))
                        .foregroundStyle(.white)
                        .padding(.horizontal, 26)
                        .frame(minHeight: 52)
                        .background(Capsule().fill(Brand.deepNavy))
                        .contentShape(Capsule())
                    }
                    .buttonStyle(.tap)
                    .disabled(lock.asking)
                    .accessibilityIdentifier("app-lock-unlock")
                    .padding(.top, 6)
                }
            }
            .padding(32)
            .frame(maxWidth: 420)
            // A UI test reads what the lock saw from here; nothing is drawn
            // for a shopper.
            LockTraceMarker()
                .frame(maxWidth: .infinity, maxHeight: .infinity, alignment: .topLeading)
                .allowsHitTesting(false)
        }
        .environment(\.layoutDirection, l.layoutDirection)
        .environment(\.locale, l.current.locale)
    }
}
