import Foundation

/// What a conversation with NetLet AI is felt as, from the question to the end
/// of the answer, on the owner's word ("including the AI assistant"): the
/// question flies off, a heartbeat while it thinks, the first words arriving, a
/// tick as each few words land, a look round when it searches the shop's
/// shelves, and three rising taps when it is done. Stopped, it is one hard tap;
/// failed, the error.
///
/// The ticks are held to one in `tickGap` however fast the words come, each at
/// a random strength so they read as somebody writing and not as a motor. What
/// is felt goes with what is seen: with the conversation put away the thinking,
/// the ticks and the searching are not felt, and the end still is, since that
/// is when the button's dot says an answer is waiting.
@MainActor
final class ChatFeel {
    /// At most one tick in this long, and one heartbeat in this long.
    nonisolated static let tickGap: TimeInterval = 0.085
    nonisolated static let beatGap: TimeInterval = 1.5
    nonisolated static let beats = 6

    /// How strong the `index`th heartbeat is: each weaker than the last.
    nonisolated static func beat(_ index: Int) -> Float { 1 - Float(index) * 0.14 }

    /// Whether the conversation is on screen.
    var shown = false

    private let play: @MainActor (Haptic, Float) -> Void
    private let now: () -> TimeInterval
    private let strength: () -> Float
    private var thinking: Task<Void, Never>?
    private var started = false
    private var searches = 0
    private var lastTick: TimeInterval = 0

    init(
        play: (@MainActor (Haptic, Float) -> Void)? = nil,
        now: @escaping () -> TimeInterval = { ProcessInfo.processInfo.systemUptime },
        strength: @escaping () -> Float = { Float.random(in: 0.6...1) }
    ) {
        self.play = play ?? { haptic, scale in Haptics.play(haptic, scale: scale) }
        self.now = now
        self.strength = strength
    }

    /// A question on its way, or the same one asked for another answer.
    func asked(again: Bool, beatGap: TimeInterval = ChatFeel.beatGap) {
        started = false
        searches = 0
        play(again ? .think : .send, 1)
        thinking?.cancel()
        thinking = Task {
            for index in 0..<Self.beats {
                try? await Task.sleep(for: .seconds(beatGap))
                guard !Task.isCancelled else { return }
                if shown { play(.thinking, Self.beat(index)) }
            }
        }
    }

    /// Words arrived: `words` is what is new, `text` the answer so far.
    func wrote(_ words: String, text: String) {
        guard !words.isEmpty else { return }
        thinking?.cancel()
        guard shown else {
            started = true
            return
        }
        if !started {
            started = true
            play(.replyStarted, 1)
            // The arrival has its own length: the ticks start after it.
            lastTick = now() + 0.2
            return
        }
        let found = text.components(separatedBy: "[[search:").count - 1
        if found > searches {
            searches = found
            play(.searching, 1)
            lastTick = now() + 0.3
            return
        }
        // A marker still being written is not on the screen.
        if let open = text.range(of: "[[", options: .backwards),
           text.range(of: "]]", options: .backwards, range: open.upperBound..<text.endIndex) == nil { return }
        guard now() - lastTick >= Self.tickGap else { return }
        lastTick = now()
        play(words.contains("\n") ? .newLine : .typing, strength())
    }

    /// The answer over: "done", "stopped", "blocked" or "failed".
    func ended(_ how: String) {
        thinking?.cancel()
        thinking = nil
        switch how {
        case "stopped": play(.stop, 1)
        case "failed", "blocked": play(.error, 1)
        default: play(.replyEnded, 1)
        }
    }

    /// The conversation emptied: nothing more is felt of it.
    func dropped() {
        thinking?.cancel()
        thinking = nil
    }
}
