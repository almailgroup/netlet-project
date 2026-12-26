import XCTest
@testable import NetLet

/// The typing rule on `typewriter.test.ts`'s own cases, and the clock over it.
final class TypewriterTests: XCTestCase {
    private func typed(_ text: String, _ shown: Int, _ letters: Int, arriving: Bool = true) -> String {
        let all = Array(text)
        return String(all[..<Typewriter.on(all, shown: shown, letters: letters, arriving: arriving)])
    }

    func testTypesTheLettersItIsOwedAndNoMore() {
        XCTAssertEqual(typed("Hello there", 0, 0), "")
        XCTAssertEqual(typed("Hello there", 0, 3), "Hel")
        XCTAssertEqual(typed("Hello there", 3, 2), "Hello")
        XCTAssertEqual(typed("Hello", 0, 50), "Hello")
    }

    func testASpaceComesWithTheLetterAfterIt() {
        XCTAssertEqual(typed("Hello there", 5, 1), "Hello t")
        XCTAssertEqual(typed("One.\n\nTwo.", 4, 1), "One.\n\nT")
        XCTAssertEqual(typed("One.\n\n", 4, 5), "One.")
        XCTAssertEqual(typed("One.\n\n", 4, 5, arriving: false), "One.\n\n")
    }

    func testAMarkerIsSteppedOverWholeAndWaitedFor() {
        let whole = "Try these. [[search: wireless earbuds]] They last."
        XCTAssertEqual(typed(whole, 10, 0), "Try these. [[search: wireless earbuds]]")
        XCTAssertEqual(typed(whole, 10, 1), "Try these. [[search: wireless earbuds]] T")
        XCTAssertEqual(typed("Try these. [[search: wire", 10, 20), "Try these.")
        XCTAssertEqual(typed("Try these. [", 10, 20), "Try these.")
        XCTAssertEqual(typed("Try these. [[search: wire", 10, 99, arriving: false), "Try these. [[search: wire")
    }

    func testAListsDashIsNeverShownAlone() {
        XCTAssertEqual(typed("Look for:\n- battery", 9, 0), "Look for:")
        XCTAssertEqual(typed("Look for:\n- battery", 9, 1), "Look for:\n- b")
        XCTAssertEqual(typed("Look for:\n-", 9, 5), "Look for:")
        XCTAssertEqual(typed("Look for:\n- ", 9, 5), "Look for:")
        XCTAssertEqual(typed("- battery", 0, 1), "- b")
        XCTAssertEqual(typed("a well-made one", 6, 2), "a well-m")
    }

    func testALetterIsKeptWhole() {
        XCTAssertEqual(typed("كُتُب", 0, 1), "كُ")
        XCTAssertEqual(typed("👍🏽 yes", 0, 1), "👍🏽")
        XCTAssertEqual(typed("👨‍👩‍👧 family", 0, 1), "👨‍👩‍👧")
        XCTAssertEqual(typed("🇰🇼 Kuwait", 0, 1), "🇰🇼")
        XCTAssertEqual(typed("e\u{301}t", 0, 1), "e\u{301}")
    }

    func testItHurriesWhenALotIsWaiting() {
        XCTAssertEqual(Typewriter.rate(waiting: 40), Typewriter.rate)
        XCTAssertEqual(Typewriter.rate(waiting: 720), 300, accuracy: 0.01)
    }

    @MainActor
    func testTheClockTypesItAllOutInSteps() async {
        var steps: [String] = []
        var added = ""
        let typist = Typist(instant: false) { text, more in
            steps.append(text)
            added += more
        }
        typist.write("Good question. ")
        typist.write("Each store delivers its own parcels.")
        await typist.finish()
        XCTAssertEqual(steps.last, "Good question. Each store delivers its own parcels.")
        XCTAssertEqual(added, steps.last)
        XCTAssertGreaterThan(steps.count, 3, "The answer was not typed out: \(steps)")
    }

    @MainActor
    func testLessMotionShowsTheWordsAsTheyLandAndStopPutsDownTheRest() async {
        var steps: [String] = []
        let still = Typist(instant: true) { text, _ in steps.append(text) }
        still.write("Each store delivers")
        XCTAssertEqual(steps, ["Each store delivers"])
        await still.finish()

        var seen = ""
        let stopped = Typist(instant: false) { text, _ in seen = text }
        stopped.write("Each store delivers its own parcels.")
        stopped.flush()
        XCTAssertEqual(seen, "Each store delivers its own parcels.")
        XCTAssertTrue(stopped.arrived)
        await stopped.finish()
    }
}
