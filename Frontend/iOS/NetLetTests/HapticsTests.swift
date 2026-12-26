import XCTest
@testable import NetLet

/// The owner's patterns, how strongly they are played, and what a button plays.
@MainActor
final class HapticsTests: XCTestCase {
    private func store(_ name: String = #function) throws -> UserDefaults {
        let store = try XCTUnwrap(UserDefaults(suiteName: "haptics.\(name)"))
        store.removePersistentDomain(forName: "haptics.\(name)")
        return store
    }

    /// Core Haptics refuses a pattern it cannot play when it is made, on any
    /// device, so a wrong time or strength is found here.
    func testEveryPatternCanBePlayed() throws {
        XCTAssertEqual(Haptic.allCases.count, 29)
        for haptic in Haptic.allCases {
            for strength: Float in [0.5, 1] {
                let pattern = try haptic.pattern(strength: strength)
                XCTAssertGreaterThanOrEqual(pattern.duration, 0, "\(haptic)")
            }
            for beat in haptic.beats {
                for value in [beat.from, beat.to, beat.sharpness, beat.endSharpness] {
                    XCTAssertTrue((0...1).contains(value), "\(haptic) goes past what can be played.")
                }
            }
        }
    }

    /// Off, Soft and Strong, and a phone that had the old switch off is still off.
    func testTheStrengthIsTheShoppersChoice() throws {
        let store = try store()
        XCTAssertEqual(HapticStrength.read(store), .strong)
        store.set(false, forKey: HapticStrength.oldSwitch)
        XCTAssertEqual(HapticStrength.read(store), .off)
        store.set(HapticStrength.soft.rawValue, forKey: HapticStrength.key)
        XCTAssertEqual(HapticStrength.read(store), .soft)
        store.set("louder", forKey: HapticStrength.key)
        XCTAssertEqual(HapticStrength.read(store), .off)
        XCTAssertEqual(HapticStrength.allCases.map(\.level), [0, 0.5, 1])
    }

    func testAButtonPlaysItsStylesPatternUnlessItIsGivenOne() {
        XCTAssertEqual(PressFeel.ofItsStyle.playing(.tap), .tap)
        XCTAssertEqual(PressFeel.felt(.lift).playing(.tap), .lift)
        XCTAssertNil(PressFeel.silent.playing(.tap))
    }

    // MARK: The assistant

    private final class Felt {
        var played: [Haptic] = []
        var scales: [Float] = []
        var clock: TimeInterval = 100
    }

    private func conversation(_ felt: Felt, shown: Bool = true) -> ChatFeel {
        let feel = ChatFeel(play: { haptic, scale in felt.played.append(haptic); felt.scales.append(scale) }, now: { felt.clock }, strength: { 0.8 })
        feel.shown = shown
        return feel
    }

    /// The question flies off, the first words arrive, and the words after
    /// them tick at most once in 0.085 seconds, deeper on a new line.
    func testAnAnswerIsFeltAsItIsWritten() {
        let felt = Felt()
        let feel = conversation(felt)
        feel.asked(again: false)
        feel.wrote("Yes", text: "Yes")
        XCTAssertEqual(felt.played, [.send, .replyStarted])
        feel.wrote(", we", text: "Yes, we")
        XCTAssertEqual(felt.played.count, 2, "A tick landed on the arrival.")
        felt.clock += 0.3
        feel.wrote(" do", text: "Yes, we do")
        feel.wrote(".", text: "Yes, we do.")
        XCTAssertEqual(felt.played, [.send, .replyStarted, .typing])
        // Just under the gap, then just past it: exactly on it is a sum of
        // decimals, which comes out a hair short.
        felt.clock += 0.08
        feel.wrote(" So", text: "Yes, we do. So")
        XCTAssertEqual(felt.played.count, 3, "Two ticks in less than the gap.")
        felt.clock += 0.01
        feel.wrote("\n", text: "Yes, we do. So\n")
        XCTAssertEqual(felt.played.last, .newLine)
        XCTAssertEqual(felt.scales.last, 0.8)
        feel.ended("done")
        XCTAssertEqual(felt.played.last, .replyEnded)
    }

    /// A look round once for each search it makes, and nothing for a marker
    /// still being written, which is not on the screen.
    func testASearchIsFeltOnceAndAMarkerIsNot() {
        let felt = Felt()
        let feel = conversation(felt)
        feel.asked(again: true)
        XCTAssertEqual(felt.played, [.think])
        feel.wrote("Here:", text: "Here:")
        felt.clock += 1
        feel.wrote("\n[[search: la", text: "Here:\n[[search: la")
        felt.clock += 1
        feel.wrote("mps", text: "Here:\n[[search: lamps")
        XCTAssertEqual(felt.played, [.think, .replyStarted, .searching])
        felt.clock += 1
        feel.wrote("]] ok", text: "Here:\n[[search: lamps]] ok")
        XCTAssertEqual(felt.played.last, .typing)
    }

    func testEachEndHasItsOwnFeel() {
        for (how, haptic) in [("done", Haptic.replyEnded), ("stopped", .stop), ("failed", .error), ("blocked", .error)] {
            let felt = Felt()
            conversation(felt).ended(how)
            XCTAssertEqual(felt.played, [haptic], how)
        }
    }

    /// With the conversation put away its words are not felt; its end is.
    func testAConversationPutAwayIsFeltOnlyAsItEnds() {
        let felt = Felt()
        let feel = conversation(felt, shown: false)
        feel.asked(again: false)
        feel.wrote("Yes", text: "Yes")
        felt.clock += 1
        feel.wrote(" we do", text: "Yes we do")
        feel.ended("done")
        XCTAssertEqual(felt.played, [.send, .replyEnded])
    }

    /// A heartbeat while it thinks, each weaker, six at the most, and none once
    /// the first words are in.
    func testTheHeartbeatFadesAndStopsAtSix() async throws {
        let felt = Felt()
        let feel = conversation(felt)
        feel.asked(again: false, beatGap: 0.01)
        for _ in 0..<200 where felt.played.count < 1 + ChatFeel.beats { try await Task.sleep(for: .milliseconds(20)) }
        try await Task.sleep(for: .milliseconds(100))
        XCTAssertEqual(felt.played, [.send] + Array(repeating: .thinking, count: ChatFeel.beats))
        XCTAssertEqual(felt.scales.dropFirst().map { ($0 * 100).rounded() }, [100, 86, 72, 58, 44, 30])

        let quick = Felt()
        let answered = conversation(quick)
        answered.asked(again: false, beatGap: 0.2)
        answered.wrote("Yes", text: "Yes")
        try await Task.sleep(for: .milliseconds(500))
        XCTAssertEqual(quick.played, [.send, .replyStarted])
    }
}
