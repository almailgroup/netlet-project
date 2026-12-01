import SwiftUI

/// What the UI tests (`NetLetUITests`) need from the app and nobody else does,
/// switched on by `-NetLetUITest YES` in a Debug build and never in a release.
enum UITestHooks {
    #if DEBUG
    static let on = UserDefaults.standard.bool(forKey: "NetLetUITest")

    /// How long a card's stepper waits before it folds under a UI test
    /// (`PhotoCartControl.settleSeconds`): 8 seconds, or what a test asks for
    /// with `-NetLetSettleSeconds`. The test that the stepper stays open asks
    /// for 30, because on a slow runner the time between the press and its
    /// check passed 8 seconds on its own (9.3 seconds, run 46582790168: five
    /// to find the button, two to synthesize the press, four to read the
    /// screen), and the stepper folding on its clock read as the bug.
    static let settleSeconds: Double = {
        let asked = UserDefaults.standard.double(forKey: "NetLetSettleSeconds")
        return asked > 0 ? asked : 8
    }()
    #else
    static let on = false
    static let settleSeconds: Double = 8
    #endif
}

/// A point at the top of a page's content that a UI test can find and follow
/// as the page scrolls ("page-top"). Drawn only under `UITestHooks.on`, so a
/// shopper's VoiceOver never meets an element that says nothing.
struct PageTopMarker: View {
    var body: some View {
        if UITestHooks.on {
            Color.clear
                .frame(width: 1, height: 1)
                .accessibilityElement()
                .accessibilityLabel("page top")
                .accessibilityIdentifier("page-top")
        }
    }
}

/// The foot of a page's content, for a UI test to scroll to ("page-foot").
struct PageFootMarker: View {
    var body: some View {
        if UITestHooks.on {
            Color.clear
                .frame(width: 1, height: 1)
                .accessibilityElement()
                .accessibilityLabel("page foot")
                .accessibilityIdentifier("page-foot")
        }
    }
}

/// What a page's scroll did, for a UI test that finds a page standing still
/// to say why (`ScrollingUITests`). The home page sometimes stands still
/// under three drags right after launch and moves under a fourth five seconds
/// later, and reading the code could not tell two causes apart: the drags
/// never reaching the scroll, or the scroll moving and being put back at its
/// top. So under `UITestHooks.on` this keeps the scroll's phases (a drag the
/// scroll took is "interacting"), when it left its top and when it came back
/// to it, when the home page's shelves arrived, and when the main thread was
/// held for more than a quarter of a second — and a shopper's app records
/// nothing. A lock rather than an actor: the scroll's callbacks, a background
/// watch and the accessibility read all write or read it.
enum ScrollTrace {
    private static let lock = NSLock()
    private static var events: [String] = []
    private static let began = Date()
    private static var lastY: CGFloat = 0
    private static var lastHeight: CGFloat = 0
    /// The height before the last big change, and how many big changes went
    /// straight back to it (`returnsTo`).
    private static var levelBefore: CGFloat = 0
    private static var flips = 0
    private static var furthest: CGFloat = 0
    /// The furthest the page has been since it last left its top, so a return
    /// that glides back in small steps is noted as well as a jump.
    private static var sinceLeft: CGFloat = 0
    private static var watching = false

    static func note(_ what: String) {
        guard UITestHooks.on else { return }
        let at = String(format: "%.2f", Date().timeIntervalSince(began))
        lock.lock()
        events.append("\(at) \(what)")
        if events.count > 80 { events.removeFirst(events.count - 80) }
        lock.unlock()
    }

    /// A scroll phase, with where the page was when it began.
    static func phase(_ name: String) {
        guard UITestHooks.on else { return }
        lock.lock()
        let y = lastY
        lock.unlock()
        note("\(name) y\(Int(y))")
    }

    /// The page's scroll is `y` from its top, in content `height` tall seen
    /// through a `viewport`.
    static func scrolled(to y: CGFloat, height: CGFloat, viewport: CGFloat) {
        guard UITestHooks.on else { return }
        lock.lock()
        let was = lastY
        let wasHeight = lastHeight
        let away = sinceLeft
        lastY = y
        lastHeight = height
        let big = wasHeight > 0 && abs(height - wasHeight) > Self.bigChange
        if big {
            if Self.returnsTo(levelBefore, height) { flips += 1 }
            levelBefore = wasHeight
        }
        furthest = max(furthest, y)
        if y > 1 { sinceLeft = max(sinceLeft, y) } else { sinceLeft = 0 }
        lock.unlock()
        if was <= 1, y > 1 { note("left top (h\(Int(height)) in \(Int(viewport)))") }
        if y <= 1, away > 20 { note("back at top from \(Int(away)) (last step from \(Int(was)))") }
        if big { note("height \(Int(wasHeight))→\(Int(height)) at y\(Int(y))") }
    }

    /// A change of the page's height worth noting.
    static let bigChange: CGFloat = 100

    /// A big change that lands back on the height before the last one — the
    /// page's height bouncing between two values, which is a lazy stack
    /// measuring a row and guessing it again, not anything arriving.
    nonisolated static func returnsTo(_ levelBefore: CGFloat, _ height: CGFloat) -> Bool {
        levelBefore > 0 && abs(height - levelBefore) <= 20
    }

    /// How many times `readings` bounced back, by `scrolled`'s own rule.
    nonisolated static func flips(in readings: [CGFloat]) -> Int {
        var count = 0
        var level: CGFloat = 0
        var was: CGFloat = 0
        for height in readings {
            if was > 0, abs(height - was) > bigChange {
                if returnsTo(level, height) { count += 1 }
                level = was
            }
            was = height
        }
        return count
    }

    static var summary: String {
        lock.lock()
        defer { lock.unlock() }
        return "flips \(flips), furthest \(Int(furthest)), now \(Int(lastY)); " + events.joined(separator: " · ")
    }

    /// How much of the summary one marker carries: XCTest cuts an element's
    /// value at 512 characters, which cut the first trace off just before
    /// the page went back to its top.
    static let chunkLength = 480
    static let chunks = 8

    /// The `index`th piece of the summary, or nothing past its end.
    static func chunk(_ index: Int) -> String {
        let whole = Array(summary)
        let start = index * chunkLength
        guard start < whole.count else { return "" }
        return String(whole[start..<min(start + chunkLength, whole.count)])
    }

    /// Notes each time, in the first half minute, that the main thread could
    /// not take a turn for more than a quarter of a second.
    static func watchMainThread() {
        guard UITestHooks.on else { return }
        lock.lock()
        let started = watching
        watching = true
        lock.unlock()
        guard !started else { return }
        Task.detached {
            for _ in 0..<120 {
                let sent = Date()
                await MainActor.run {
                    let held = Date().timeIntervalSince(sent)
                    if held > 0.25 { ScrollTrace.note("main thread held \(Int(held * 1000))ms") }
                }
                try? await Task.sleep(for: .milliseconds(250))
            }
        }
    }
}

/// The trace as an element a UI test reads ("scroll-trace"), its value read
/// live each time it is asked rather than drawn.
/// In pieces ("scroll-trace", "scroll-trace-1" …), since XCTest reads at most
/// 512 characters of one element's value.
struct ScrollTraceMarker: View {
    var body: some View {
        HStack(spacing: 0) {
            ForEach(0..<ScrollTrace.chunks, id: \.self) { index in
                ScrollTracePiece(index: index).frame(width: 1, height: 1)
            }
        }
    }
}

private struct ScrollTracePiece: UIViewRepresentable {
    let index: Int

    func makeUIView(context: Context) -> TraceView { TraceView(index: index) }
    func updateUIView(_ view: TraceView, context: Context) {}

    final class TraceView: UIView {
        let index: Int

        init(index: Int) {
            self.index = index
            super.init(frame: .zero)
            isAccessibilityElement = true
            accessibilityIdentifier = index == 0 ? "scroll-trace" : "scroll-trace-\(index)"
            accessibilityLabel = "scroll trace"
            isUserInteractionEnabled = false
        }

        required init?(coder: NSCoder) { nil }

        override var accessibilityValue: String? {
            get { ScrollTrace.chunk(index) }
            set {}
        }
    }
}

/// What the Face ID lock saw, for `AppLockUITests` to say why a press on
/// Unlock opened nothing. iOS run 46506032367 failed there once: the test's
/// own screen recording showed the app's first ask come and go, the press
/// land on the button's centre (it dimmed) and then nothing at all — no ask,
/// no redraw — until the test gave up, and nothing in the lock's code ignores
/// a finished press in that state. Reading could not tell a finger's lift the
/// simulator never delivered from a button that did not act on one. So under
/// `UITestHooks.on` the lock notes each touch its window is sent (down, up,
/// or lost when the system takes it back), the button's action, each ask and
/// its answer, leaving and returning, and the app going out of front and
/// coming back into it (which takes a touch in flight back); a shopper's app
/// records nothing.
enum LockTrace {
    private static let lock = NSLock()
    private static var events: [String] = []
    private static let began = Date()

    static func note(_ what: String) {
        guard UITestHooks.on else { return }
        let at = String(format: "%.1f", Date().timeIntervalSince(began))
        lock.lock()
        events.append("\(at) \(what)")
        if events.count > 40 { events.removeFirst(events.count - 40) }
        lock.unlock()
    }

    /// The newest entries that fit in what XCTest reads of one element's
    /// value (512 characters), oldest first, " | " between them.
    static var summary: String {
        lock.lock()
        defer { lock.unlock() }
        var kept: [String] = []
        var length = 0
        for event in events.reversed() {
            length += event.count + 3
            if length > 480 { break }
            kept.insert(event, at: 0)
        }
        return kept.joined(separator: " | ")
    }
}

/// The lock's trace as an element a UI test reads ("app-lock-trace"), its
/// value read live each time it is asked (`ScrollTraceMarker`'s way).
struct LockTraceMarker: View {
    var body: some View {
        if UITestHooks.on {
            LockTracePiece().frame(width: 1, height: 1)
        }
    }
}

private struct LockTracePiece: UIViewRepresentable {
    func makeUIView(context: Context) -> LockTraceView { LockTraceView(name: "app-lock-trace") }
    func updateUIView(_ view: LockTraceView, context: Context) {}

    final class LockTraceView: UIView {
        init(name: String) {
            super.init(frame: .zero)
            isAccessibilityElement = true
            accessibilityIdentifier = name
            accessibilityLabel = "app lock trace"
            isUserInteractionEnabled = false
        }

        required init?(coder: NSCoder) { nil }

        override var accessibilityValue: String? {
            get { LockTrace.summary }
            set {}
        }
    }
}

/// The scroll's phases into the trace, from iOS 18; nothing otherwise.
struct ScrollPhaseTrace: ViewModifier {
    func body(content: Content) -> some View {
        if #available(iOS 18, *) {
            if UITestHooks.on {
                content.onScrollPhaseChange { _, phase in ScrollTrace.phase("\(phase)") }
            } else {
                content
            }
        } else {
            content
        }
    }
}
