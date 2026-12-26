import SwiftUI
import UIKit

/// How strongly the app is felt: Off, Soft or Strong, chosen in Preferences and
/// kept on this phone. Strong is the patterns as they were made; Soft is half
/// of them. It was one switch for a while, so a phone that turned that off is
/// still off.
enum HapticStrength: String, CaseIterable, Identifiable {
    case off, soft, strong

    var id: String { rawValue }
    var level: Float {
        switch self {
        case .off: 0
        case .soft: 0.5
        case .strong: 1
        }
    }

    var titleKey: String {
        switch self {
        case .off: "ios.haptics.off"
        case .soft: "ios.haptics.soft"
        case .strong: "ios.haptics.strong"
        }
    }

    static let key = "netlet.hapticStrength"
    /// The switch this replaced.
    static let oldSwitch = "netlet.haptics"
    static let fallback = HapticStrength.strong

    static func read(_ store: UserDefaults = .standard) -> HapticStrength {
        if let kept = store.string(forKey: key).flatMap(HapticStrength.init(rawValue:)) { return kept }
        return store.object(forKey: oldSwitch) as? Bool == false ? .off : fallback
    }
}

/// What the app plays when, on the owner's word: "use custom types of haptic
/// feedback for NetLet app. For every part of the application." The patterns
/// are the owner's own, copied whole from their Almail AI app (`Haptic`), and
/// this is the one door to them, so nothing in the app goes round the setting
/// (`swiftHaptics.test.ts` refuses the system's generators anywhere).
///
/// They replaced one medium tap at one strength for everything, two for a no.
/// The system's own "System Haptics" switch silences all of it, as it does
/// every app's.
@MainActor
enum Haptics {
    /// The app is on screen. Nothing plays, or wakes the engine, while it is
    /// not: an answer landing in the background is not felt in a pocket.
    private static var awake = false

    private static var observers: [NSObjectProtocol] = []

    /// Which pattern is being felt now, so the next waits its turn.
    private static var turn = HapticTurn()

    /// Follows the app on and off the screen, from launch: the engine is
    /// started as it comes on, so the first press lands on the finger, and let
    /// go of as it leaves.
    static func watch() {
        guard observers.isEmpty else { return }
        let center = NotificationCenter.default
        observers.append(center.addObserver(forName: UIApplication.didBecomeActiveNotification, object: nil, queue: .main) { _ in
            MainActor.assumeIsolated { wake() }
        })
        observers.append(center.addObserver(forName: UIApplication.didEnterBackgroundNotification, object: nil, queue: .main) { _ in
            MainActor.assumeIsolated { rest() }
        })
    }

    static func wake() {
        awake = true
        if HapticStrength.read() != .off { HapticPlayer.wake() }
    }

    static func rest() {
        awake = false
        HapticPlayer.rest()
    }

    /// Plays a pattern away from the main thread, at the chosen strength;
    /// `scale` is for one that fades, as the thinking heartbeat does.
    static func play(_ haptic: Haptic, scale: Float = 1) {
        let level = HapticStrength.read().level * min(max(scale, 0), 1)
        guard awake, level > 0, turn.takes(haptic, at: ProcessInfo.processInfo.systemUptime) else { return }
        Task.detached(priority: .userInitiated) { await HapticPlayer.shared.play(haptic, strength: level) }
    }

    static func tap() { play(.tap) }
    /// It took: a save, an answer sent back, something put right.
    static func succeeded() { play(.on) }
    /// The shop said no, beside the words that say so.
    static func refused() { play(.error) }
    /// A choice made or taken back: a switch, a heart, a circle, a filter.
    static func chose(_ on: Bool) { play(on ? .on : .off) }
    /// Something unfolding under a press, or folding away.
    static func unfolded(_ open: Bool) { play(open ? .sidebarOpened : .sidebarClosed) }
}

/// One pattern at a time. Two started a moment apart are played over each
/// other by the engine and felt as a buzz with no shape: a row's lift with the
/// page's own tick on top, or a quick run of presses. So while one is still
/// being felt, only one that matters more is let in — an error over a tap, an
/// answer's end over the words' ticks — and anything else is let go rather
/// than queued, since a pattern that comes late is about nothing.
struct HapticTurn {
    /// The breath between two patterns.
    static let gap: TimeInterval = 0.03

    private var playing: Haptic?
    private var since: TimeInterval = 0

    mutating func takes(_ next: Haptic, at now: TimeInterval) -> Bool {
        if let playing, now - since < playing.length + Self.gap, next.weight <= playing.weight { return false }
        playing = next
        since = now
        return true
    }
}

extension Haptic {
    /// How long it is felt for, in seconds.
    var length: Double { beats.map { $0.start + $0.length }.max() ?? 0 }

    /// How much it has to say: a tick that goes with something moving, a press
    /// and a choice, something that has happened, and how a thing ended.
    var weight: Int {
        switch self {
        case .notch, .typing, .newLine, .thinking, .searching: 0
        case .tap, .on, .off, .lift, .fresh, .halfway, .sidebarOpened, .sidebarClosed, .listening, .heard: 1
        case .error, .stop, .replyEnded: 3
        default: 2
        }
    }
}

/// What a button feels like when it is pressed: its style's own pattern, one
/// chosen for it, or nothing, for a press whose action plays its own.
enum PressFeel: Equatable {
    case ofItsStyle
    case silent
    case felt(Haptic)

    func playing(_ own: Haptic) -> Haptic? {
        switch self {
        case .ofItsStyle: own
        case .silent: nil
        case .felt(let haptic): haptic
        }
    }
}

private struct PressFeelKey: EnvironmentKey {
    static let defaultValue = PressFeel.ofItsStyle
}

extension EnvironmentValues {
    var pressFeel: PressFeel {
        get { self[PressFeelKey.self] }
        set { self[PressFeelKey.self] = newValue }
    }
}

extension View {
    /// Every button inside is felt as this, whatever style it wears; `nil` for
    /// one whose action plays a pattern of its own.
    func pressFeels(_ haptic: Haptic?) -> some View {
        environment(\.pressFeel, haptic.map(PressFeel.felt) ?? .silent)
    }

    /// A page turned under a finger — a photo, a banner, a catalogue's page —
    /// is felt as one small tick.
    func turnsFelt<Page: Equatable>(_ page: Page) -> some View {
        onChange(of: page) { Haptics.play(.notch) }
    }
}

/// A button wearing one of the app's looks, felt as it acts.
///
/// It was felt the moment a finger came down, as a key is, and on a page of
/// cards a finger comes down to scroll as often as to press: every drag that
/// began on a row played the pattern of opening it, and nothing opened. Now
/// the look answers the finger (the shade, the little give) and the pattern
/// comes with what the press does, so what is felt is what happened. Each
/// style is the pair: what it plays, and its `…Look`.
struct FeltButton<Look: ButtonStyle>: View {
    let configuration: PrimitiveButtonStyleConfiguration
    let haptic: Haptic
    let look: Look
    @Environment(\.pressFeel) private var feel

    var body: some View {
        Button(role: configuration.role) {
            if let playing = feel.playing(haptic) { Haptics.play(playing) }
            configuration.trigger()
        } label: {
            configuration.label
        }
        .buttonStyle(look)
    }
}

/// A button drawn as its label alone — what `.plain` was — with the tap.
struct TapStyle: PrimitiveButtonStyle {
    func makeBody(configuration: Configuration) -> some View {
        FeltButton(configuration: configuration, haptic: .tap, look: TapLook())
    }
}

struct TapLook: ButtonStyle {
    func makeBody(configuration: Configuration) -> some View {
        configuration.label
            .opacity(configuration.isPressed ? 0.7 : 1)
    }
}

extension PrimitiveButtonStyle where Self == TapStyle {
    /// The app's plain button: its label, a press that dims it, and the tap.
    static var tap: TapStyle { TapStyle() }
}

/// What every button with no style of its own wears, set once at the app's
/// root: the system's own look (borderless, in the tint), and the tap when it
/// is pressed. A button with a style of its own keeps it and is felt through it.
///
/// **Never in a bar** — see `BarButton`: wrapped like this, a word in a sheet's
/// bar is taken for an icon on iOS 26 and cut to fit an icon's bubble.
struct HapticDefaultStyle: PrimitiveButtonStyle {
    func makeBody(configuration: Configuration) -> some View {
        PlainFeltButton(configuration: configuration)
    }
}

private struct PlainFeltButton: View {
    let configuration: PrimitiveButtonStyleConfiguration
    @Environment(\.pressFeel) private var feel

    var body: some View {
        Button(role: configuration.role) {
            if let playing = feel.playing(.tap) { Haptics.play(playing) }
            configuration.trigger()
        } label: {
            configuration.label
        }
        .buttonStyle(.borderless)
    }
}

/// A product's plain button — a step of the quantity, the bin — in the
/// system's borderless look like every other plain button.
typealias ActionHapticStyle = HapticDefaultStyle

extension PrimitiveButtonStyle where Self == ActionHapticStyle {
    /// A press that does something to a product.
    static var action: ActionHapticStyle { ActionHapticStyle() }
}

/// A word in a sheet's bar — Close, Cancel, Decline — drawn by the system and
/// in full. Every button in the app inherits `HapticDefaultStyle`, which wraps
/// its label in a borderless button of its own; in a bar on iOS 26 the system
/// then takes the word for an icon and draws it in a round bubble an icon's
/// size, so "Close" read "Cl…" (the owner's screenshot of "Deliver to", and
/// "in many parts"). The system's own style draws it in a capsule that fits
/// the word; the tick moves into the action, so it is still felt.
struct BarButton: View {
    let title: String
    var role: ButtonRole?
    let action: @MainActor () -> Void
    @Environment(\.pressFeel) private var feel

    init(_ title: String, role: ButtonRole? = nil, action: @escaping @MainActor () -> Void) {
        self.title = title
        self.role = role
        self.action = action
    }

    var body: some View {
        Button(role: role) {
            if let playing = feel.playing(.tap) { Haptics.play(playing) }
            action()
        } label: {
            Text(title).fixedSize()
        }
        .buttonStyle(.automatic)
    }
}
