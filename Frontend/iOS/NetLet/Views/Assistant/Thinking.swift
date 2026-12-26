import SwiftUI
import UIKit

/// The assistant at work, on the owner's word ("a circular animation played
/// when thinking to give response"), after their own recording — the web's
/// `ThinkingBall`: a small glowing ball with a light running round it, or,
/// while a shelf it suggested is looked up, three dots going round it.
///
/// Drawn from the clock rather than by a repeating animation, so nothing else
/// that changes in the row is ever carried along by it; still under Reduce
/// Motion.
struct ThinkingBall: View {
    var size: CGFloat = 28
    var searching = false
    @Environment(\.accessibilityReduceMotion) private var still

    var body: some View {
        TimelineView(.animation(paused: still)) { line in
            face(still ? 0 : line.date.timeIntervalSinceReferenceDate)
        }
        .frame(width: size, height: size)
        .accessibilityHidden(true)
    }

    private func face(_ time: TimeInterval) -> some View {
        // One breath in 1.8 seconds, from 0 to 1 and back.
        let breath = still ? 0.5 : (1 - cos(time / 1.8 * 2 * .pi)) / 2
        return ZStack {
            Circle()
                .fill(RadialGradient(colors: [Brand.orange.opacity(0.5), Brand.orange.opacity(0)], center: .center, startRadius: 0, endRadius: size * 0.44))
                .scaleEffect(0.95 + 0.4 * breath)
                .opacity(0.45 + 0.55 * breath)
            Circle()
                .fill(RadialGradient(stops: [
                    .init(color: Color(light: 0xFFF3EA, dark: 0xFFF3EA), location: 0),
                    .init(color: Color(light: 0xFFB48F, dark: 0xFFB48F), location: 0.28),
                    .init(color: Brand.orange, location: 0.6),
                    .init(color: Color(light: 0x8A3F3E, dark: 0x8A3F3E), location: 1),
                ], center: UnitPoint(x: 0.34, y: 0.3), startRadius: 0, endRadius: size * 0.4))
                .frame(width: size * 0.52, height: size * 0.52)
                .scaleEffect(0.9 + 0.2 * breath)
            if searching {
                orbit.rotationEffect(.degrees(turn(time, every: 1.5)))
            } else {
                ThinkingRing.arc(width: 2.5).rotationEffect(.degrees(turn(time, every: 1.1)))
            }
        }
    }

    private func turn(_ time: TimeInterval, every seconds: Double) -> Double {
        (time / seconds).truncatingRemainder(dividingBy: 1) * 360
    }

    private var orbit: some View {
        ZStack {
            ForEach(0..<3, id: \.self) { dot in
                Circle()
                    .fill(Brand.navy)
                    .frame(width: size * 0.17, height: size * 0.17)
                    .offset(y: -size * 0.42)
                    .rotationEffect(.degrees(Double(dot) * 120))
            }
        }
    }
}

/// The same light on its own, round the button that stops the answer.
struct ThinkingRing: View {
    var size: CGFloat
    @Environment(\.accessibilityReduceMotion) private var still

    var body: some View {
        TimelineView(.animation(paused: still)) { line in
            let time = still ? 0 : line.date.timeIntervalSinceReferenceDate
            Self.arc(width: 2.5).rotationEffect(.degrees((time / 1.1).truncatingRemainder(dividingBy: 1) * 360))
        }
        .frame(width: size, height: size)
        .allowsHitTesting(false)
        .accessibilityHidden(true)
    }

    static func arc(width: CGFloat) -> some View {
        Circle().strokeBorder(
            AngularGradient(stops: [
                .init(color: Brand.navy.opacity(0), location: 0.3),
                .init(color: Brand.navy.opacity(0.55), location: 0.62),
                .init(color: Brand.orange, location: 0.88),
                .init(color: Color(light: 0xFFD9C6, dark: 0xFFD9C6), location: 0.97),
                .init(color: Color(light: 0xFFD9C6, dark: 0xFFD9C6).opacity(0), location: 1),
            ], center: .center),
            lineWidth: width
        )
    }
}

/// The word beside the ball: up out of a blur after a moment, so an answer
/// that comes at once never flashes a word nobody could read; a sheen passing
/// over it; and after four seconds, how long it has been.
struct ThinkingWord: View {
    let word: String
    /// Waits this long before it shows.
    var after: TimeInterval = 0.7
    @State private var shown = false
    @State private var since = Date()
    @Environment(LanguageSettings.self) private var l
    @Environment(\.accessibilityReduceMotion) private var still

    var body: some View {
        HStack(alignment: .firstTextBaseline, spacing: 8) {
            TimelineView(.animation(paused: still)) { line in
                Text(word)
                    .font(.inter(14, .semibold))
                    .foregroundStyle(sheen(line.date.timeIntervalSinceReferenceDate))
            }
            TimelineView(.periodic(from: since, by: 1)) { line in
                let seconds = Int(line.date.timeIntervalSince(since))
                if seconds >= 4 {
                    Text(l.t("shopChat.seconds", ["count": "\(seconds)"]))
                        .font(.inter(12, .medium))
                        .monospacedDigit()
                        .foregroundStyle(Brand.body)
                }
            }
            .accessibilityHidden(true)
        }
        .opacity(shown ? 1 : 0)
        .blur(radius: shown ? 0 : 6)
        .offset(y: shown ? 0 : 3)
        .task {
            if !still { try? await Task.sleep(for: .seconds(after)) }
            withAnimation(still ? nil : .easeOut(duration: 0.5)) { shown = true }
        }
    }

    private func sheen(_ time: TimeInterval) -> LinearGradient {
        // The light crosses the word from its start to its end in 2.2 seconds.
        let along = still ? -1 : (time / 2.2).truncatingRemainder(dividingBy: 1) * 2.4 - 0.7
        let across = l.current.isRightToLeft ? 1 - along : along
        return LinearGradient(
            colors: [Brand.body, Brand.accentInk, Brand.body],
            startPoint: UnitPoint(x: across - 0.35, y: 0.5),
            endPoint: UnitPoint(x: across + 0.35, y: 0.5)
        )
    }
}

/// The ball and its word in one line, for a conversation with no mark of its own.
struct ThinkingLine: View {
    let word: String

    var body: some View {
        HStack(spacing: 10) {
            ThinkingBall(size: 26)
            ThinkingWord(word: word)
        }
        .padding(.vertical, 4)
        .accessibilityElement(children: .combine)
    }
}

/// A run of an answer, with a round dot after its last letter while it is still
/// being written — the pen, for the eye alone.
struct WrittenText: View {
    let text: String
    let writing: Bool
    var ink: Color = Brand.ink
    var size: CGFloat = 15

    private var words: AttributedString {
        var words = AttributedString(text)
        guard writing else { return words }
        // Held to the last word, so the dot never starts a line alone.
        var dot = AttributedString(text.isEmpty ? "●" : "\u{00A0}●")
        dot.swiftUI.font = .system(size: size * 0.75)
        dot.swiftUI.foregroundColor = Brand.orange
        words.append(dot)
        return words
    }

    var body: some View {
        Text(words)
            .font(.inter(size))
            .foregroundStyle(ink)
            .fixedSize(horizontal: false, vertical: true)
            .accessibilityLabel(Text(verbatim: text))
    }
}

/// An answer's own piece of glass, on the owner's word ("it should use all
/// Liquid Glass design for the response"): clear enough that the page's colours
/// pass through it, a bright rim, a light pooled along its head and a touch of
/// depth at its foot.
///
/// Drawn rather than the system's `glassEffect`: that brings a shadow of its own,
/// which the scroll cut into hard grey bands beside a tall answer, and is
/// sampled again for every letter typed. And since it is not the system's glass,
/// the presses on an answer can be — glass discs on a pane of glass.
struct AnswerGlass: ViewModifier {
    var radius: CGFloat = 20
    /// On the page's own white, where there is nothing to see through it, a
    /// breath of blue takes the place of what would pass beneath.
    var onWhite = false

    func body(content: Content) -> some View {
        let shape = RoundedRectangle(cornerRadius: radius, style: .continuous)
        content
            .background {
                ZStack {
                    OuterShadow(shape: shape).opacity(0.55)
                    if onWhite { shape.fill(Color(light: 0xE4EDFB, dark: 0x2A3446).opacity(0.75)) }
                    shape.fill(LinearGradient(colors: [Brand.glassFace.opacity(0.62), Brand.glassFace.opacity(0.38)], startPoint: .top, endPoint: .bottom))
                    shape.fill(RadialGradient(colors: [Brand.glassRim.opacity(0.7), Brand.glassRim.opacity(0)], center: UnitPoint(x: 0.2, y: 0), startRadius: 0, endRadius: 150))
                    shape.strokeBorder(Brand.shadow.opacity(0.08), lineWidth: 1)
                    shape.inset(by: 1).strokeBorder(Brand.glassRim.opacity(0.55), lineWidth: 1)
                    shape.inset(by: 1).strokeBorder(LinearGradient(colors: [Brand.glassRim, Brand.glassRim.opacity(0)], startPoint: .topLeading, endPoint: .center), lineWidth: 1.5)
                    shape.inset(by: 1).strokeBorder(LinearGradient(colors: [Brand.glassRim.opacity(0), Brand.glassRim.opacity(0.8)], startPoint: .center, endPoint: .bottomTrailing), lineWidth: 1)
                }
                .allowsHitTesting(false)
            }
    }
}

/// Keeps a conversation's newest words in view while its reader is at the
/// foot, and lets go the moment they scroll up — typed a letter at a time, an
/// answer that always followed could never be scrolled back through.
final class FollowsFoot {
    /// Read by the page's scroll and never drawn from, so it is not observed.
    var on = true
}

extension View {
    func answerGlass(radius: CGFloat = 20, onWhite: Bool = false) -> some View {
        modifier(AnswerGlass(radius: radius, onWhite: onWhite))
    }

    /// Tells `foot` whether the reader is at the end. Before iOS 18 a scroll
    /// does not say who moved it, and the words are always followed.
    @ViewBuilder
    func watchesFoot(_ foot: FollowsFoot) -> some View {
        if #available(iOS 18.0, *) {
            onScrollPhaseChange { _, phase, scroll in
                if phase == .interacting {
                    foot.on = false
                } else if phase == .idle, scroll.geometry.contentSize.height - scroll.geometry.visibleRect.maxY < 60 {
                    foot.on = true
                }
            }
        } else {
            self
        }
    }
}

/// Whether an answer is shown as its words land rather than typed out: for
/// somebody who asked for less motion, or whom the phone is reading to.
@MainActor
var showsAnswersAtOnce: Bool {
    UIAccessibility.isReduceMotionEnabled || UIAccessibility.isVoiceOverRunning
}
