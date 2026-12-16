import SwiftUI

// The app's shared motion, on the owner's word ("enhance the animations across
// all the pages in the app"). Each piece answers something the shopper did or
// waited for — content arriving, a press, a heart, a number changing — and
// none moves by itself. Opacity, scale and the system's symbol effects only,
// never a layout that slides under a finger, and every one is still under
// Reduce Motion.

// MARK: Content that arrives

/// Whether what a page shows came after a wait, so it fades in as it
/// arrives — and holds still when it was there from the start (a page opened
/// on remembered shelves, a section scrolled back into view).
///
/// The fade is decided as the content is made, from what was true before:
/// the render that first draws the content is the one where the page has
/// stopped waiting and `note` has not yet heard so, which is why `fades`
/// reads `waited` and a time since rather than the change itself.
struct Arrival: Equatable {
    private var waited = false
    private var at: Date?

    /// How long after the wait ends a view made then still fades in. A row
    /// of a lazy stack made again later, scrolled back to, does not.
    static let window: TimeInterval = 0.6

    mutating func note(waiting: Bool, now: Date = .now) {
        if waiting {
            waited = true
            at = nil
        } else if waited, at == nil {
            at = now
        }
    }

    func fades(now: Date = .now) -> Bool {
        guard waited else { return false }
        guard let at else { return true }
        return now.timeIntervalSince(at) < Self.window
    }
}

/// Fades a view in as it first appears, when it arrived after a wait.
struct ArriveFade: ViewModifier {
    @State private var shown: Bool
    @Environment(\.accessibilityReduceMotion) private var still

    /// How long the fade takes: the web's page fade was 180ms over a whole
    /// page; content landing in a page that is already there takes a little
    /// longer to read as arriving rather than blinking.
    static let duration: Double = 0.28

    init(fades: Bool) {
        _shown = State(initialValue: !fades)
    }

    func body(content: Content) -> some View {
        content
            .opacity(shown ? 1 : 0)
            .onAppear {
                guard !shown else { return }
                if still {
                    shown = true
                } else {
                    withAnimation(.easeOut(duration: Self.duration)) { shown = true }
                }
            }
    }
}

extension View {
    /// Fades in as it appears when `fades` (an `Arrival`'s answer) says it
    /// came after a wait.
    func arrives(_ fades: Bool) -> some View {
        modifier(ArriveFade(fades: fades))
    }

    /// Keeps `arrival` told whether the page is waiting. Never on a `Group`,
    /// whose modifiers run once for each child (`swiftGroups.test.ts`).
    func notesArrival(waiting: Bool, into arrival: Binding<Arrival>) -> some View {
        onChange(of: waiting, initial: true) { _, stillWaiting in
            arrival.wrappedValue.note(waiting: stillWaiting)
        }
    }
}

// MARK: A press

/// How far a pressed tile gives: at most 4%, and never more than ten points
/// across, so a row the screen's width moves as much as a tile does and not
/// three times as far.
enum PressGive {
    static let most: CGFloat = 0.04
    static let points: CGFloat = 10

    static func scale(width: CGFloat) -> CGFloat {
        1 - min(most, points / max(width, 1))
    }
}

/// A tile or a row giving under a finger and springing back as it lifts.
struct GivesUnderFinger: ViewModifier {
    let pressed: Bool
    @Environment(\.accessibilityReduceMotion) private var still

    func body(content: Content) -> some View {
        let give = pressed && !still
        content
            .visualEffect { view, proxy in
                view.scaleEffect(give ? PressGive.scale(width: proxy.size.width) : 1)
            }
            .animation(still ? nil : .spring(duration: 0.3, bounce: 0.35), value: give)
    }
}

extension View {
    func givesUnderFinger(_ pressed: Bool) -> some View {
        modifier(GivesUnderFinger(pressed: pressed))
    }
}

// MARK: A heart

/// A heart that beats once when its own press fills or empties it — the
/// web's `[data-pop]`. Hearts a page draws already filled, or that fill
/// because the saved list arrived, hold still: the beat follows a press.
///
/// The press and the change are apart in time — a filled heart asks first,
/// an empty one asks Saved or a wishlist in a sheet — so the press is kept
/// as a time, and a change within `HeartBeat.window` of it beats. A question
/// put away with no answer leaves the press to lapse.
struct HeartBeat: ViewModifier {
    let saved: Bool
    /// Set by the heart's own button as it is pressed.
    @Binding var pressedAt: Date?
    @State private var beats = 0
    @Environment(\.accessibilityReduceMotion) private var still

    static let window: TimeInterval = 60

    static func beats(pressedAt: Date?, now: Date = .now) -> Bool {
        guard let pressedAt else { return false }
        return now.timeIntervalSince(pressedAt) < window
    }

    func body(content: Content) -> some View {
        content
            .symbolEffect(.bounce.up.byLayer, options: .speed(1.4), value: beats)
            .onChange(of: saved) { _, _ in
                guard Self.beats(pressedAt: pressedAt) else { return }
                pressedAt = nil
                if !still { beats += 1 }
            }
    }
}

extension View {
    func beatsWhenPressed(saved: Bool, pressedAt: Binding<Date?>) -> some View {
        modifier(HeartBeat(saved: saved, pressedAt: pressedAt))
    }
}

// MARK: A number

extension View {
    /// A count or an amount that rolls to its new digits as it changes —
    /// the cart's figures' way, for any number drawn as text.
    func rollsAs(_ value: Double) -> some View {
        modifier(RollingNumber(value: value))
    }
}

struct RollingNumber: ViewModifier {
    let value: Double
    @Environment(\.accessibilityReduceMotion) private var still

    func body(content: Content) -> some View {
        content
            .contentTransition(still ? .identity : .numericText(value: value))
            .animation(still ? nil : .snappy(duration: 0.3), value: value)
    }
}

// MARK: Rows that come and go

extension View {
    /// A list whose rows come and go — an address deleted, a product moved
    /// to the cart, a history cleared: the rows still there close up as one
    /// fades out, and room opens as one arrives. On the list's own block,
    /// never a page (`ToastLayer`'s lesson).
    func animatesRows<ID: Equatable>(_ ids: ID) -> some View {
        modifier(AnimatesRows(ids: ids))
    }
}

struct AnimatesRows<ID: Equatable>: ViewModifier {
    let ids: ID
    @Environment(\.accessibilityReduceMotion) private var still

    func body(content: Content) -> some View {
        content.animation(still ? nil : .smooth(duration: 0.32), value: ids)
    }
}
