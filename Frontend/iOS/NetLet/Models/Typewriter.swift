import Foundation

/// How an answer is typed onto the page — `Shared/ai/typewriter.ts` in Swift,
/// on its own cases (`TypewriterTests`). A model's words arrive in lumps; what
/// has arrived is let out a letter at a time at a steady pace that hurries
/// when a lot is waiting. A Swift `Character` is already a whole letter — its
/// accents, a flag, an emoji and its skin — so the text is an array of them.
///
/// Never seen half-written: a marker (`[[search: …]]`), stepped over whole and
/// waited for while it is still arriving; a list's dash, which comes with the
/// letter after it; and spaces and line breaks, which do too.
enum Typewriter {
    /// Letters a second when nothing much is waiting.
    static let rate = 55.0
    /// The more is waiting the quicker it types.
    static let catchUp = 2.4

    /// How many letters a second to type with `waiting` of them still to come.
    static func rate(waiting: Int) -> Double {
        max(rate, Double(waiting) / catchUp)
    }

    /// Types up to `letters` more of `text`, of which `shown` are on the page,
    /// and answers how many are now. `arriving` while the model may still add
    /// to it.
    static func on(_ text: [Character], shown: Int, letters: Int, arriving: Bool) -> Int {
        var at = shown
        var left = letters
        while true {
            var next = at
            // Everything that comes free with the next letter.
            free: while true {
                if next >= text.count { return arriving ? at : text.count }
                if text[next].isWhitespace {
                    next += 1
                    continue
                }
                if text[next] == "[" {
                    if next + 1 < text.count, text[next + 1] == "[" {
                        if let close = closing(text, from: next + 2) {
                            next = close
                            at = next
                            continue
                        }
                        if arriving { return at }
                    } else if next == text.count - 1, arriving {
                        return at
                    }
                }
                if isDash(text[next]), startsLine(text, next) {
                    if next + 1 < text.count, text[next + 1].isWhitespace {
                        next += 2
                        continue
                    }
                    if arriving, next == text.count - 1 { return at }
                }
                break free
            }
            if left < 1 { return at }
            at = next + 1
            left -= 1
        }
    }

    private static func isDash(_ letter: Character) -> Bool {
        letter == "-" || letter == "•" || letter == "*"
    }

    /// Just past the `]]` that ends a marker, or nil while it has not arrived.
    private static func closing(_ text: [Character], from: Int) -> Int? {
        var at = from
        while at + 1 < text.count {
            if text[at] == "]", text[at + 1] == "]" { return at + 2 }
            at += 1
        }
        return nil
    }

    /// Whether only spaces stand between `at` and the start of its line.
    private static func startsLine(_ text: [Character], _ at: Int) -> Bool {
        var before = at - 1
        while before >= 0, text[before] == " " || text[before] == "\t" { before -= 1 }
        return before < 0 || text[before].isNewline
    }
}

/// The clock that types an answer out (`lib/typist.ts`): given words as they
/// arrive, it shows as much of them as has been typed, and what was just
/// added, so the ticks felt go with the letters seen (`ChatFeel`).
@MainActor
final class Typist {
    /// How often letters are put down.
    static let tick: TimeInterval = 0.032

    private let show: @MainActor (_ text: String, _ added: String) -> Void
    /// The words as they land: for somebody who asked for less motion, or is
    /// being read to.
    private let instant: Bool
    private let now: () -> TimeInterval
    private var letters: [Character] = []
    private var shown = 0
    private var owed = 0.0
    private var last: TimeInterval = 0
    private var clock: Task<Void, Never>?
    private var settled: CheckedContinuation<Void, Never>?
    /// The whole answer is here, only not all typed out yet.
    private(set) var arrived = false

    init(
        instant: Bool,
        show: @escaping @MainActor (_ text: String, _ added: String) -> Void,
        now: @escaping () -> TimeInterval = { ProcessInfo.processInfo.systemUptime }
    ) {
        self.instant = instant
        self.now = now
        self.show = show
    }

    /// More words have arrived.
    func write(_ more: String) {
        guard !more.isEmpty else { return }
        // Joined as text, so a mark that arrives after its letter joins it.
        letters = Array(String(letters) + more)
        start()
    }

    /// Everything has arrived; returns once it is all on the page.
    func finish() async {
        arrived = true
        await withCheckedContinuation { done in
            settled = done
            start()
        }
    }

    /// Puts down whatever has arrived at once: Stop, or an answer that broke off.
    func flush() {
        arrived = true
        put(letters.count)
        rest()
    }

    private func start() {
        if instant {
            put(arrived ? letters.count : Typewriter.on(letters, shown: shown, letters: letters.count, arriving: true))
            rest()
            return
        }
        guard shown < letters.count else {
            rest()
            return
        }
        guard clock == nil else { return }
        last = now()
        owed = max(owed, 1)
        clock = Task { [weak self] in
            while !Task.isCancelled {
                guard let self, self.step() else { return }
                try? await Task.sleep(for: .seconds(Typist.tick))
            }
        }
    }

    /// Puts down what is due, and says whether there is more to come.
    private func step() -> Bool {
        let time = now()
        owed += (time - last) * Typewriter.rate(waiting: letters.count - shown)
        last = time
        let due = Int(owed)
        owed -= Double(due)
        put(Typewriter.on(letters, shown: shown, letters: due, arriving: !arrived))
        // Nothing more to type until more arrives: the clock stops with it.
        if shown >= letters.count || Typewriter.on(letters, shown: shown, letters: 1, arriving: !arrived) == shown {
            rest()
            return false
        }
        return true
    }

    private func put(_ to: Int) {
        guard to > shown else { return }
        let added = String(letters[shown..<to])
        shown = to
        show(String(letters[..<to]), added)
    }

    private func rest() {
        clock?.cancel()
        clock = nil
        owed = 0
        guard arrived else { return }
        settled?.resume()
        settled = nil
    }
}
