import XCTest
@testable import NetLet

/// The app's shared motion (`Motion.swift`): what arrived after a wait fades
/// in and what was there holds still, a pressed tile gives the same few
/// points whatever its width, and a heart beats only for its own press.
@MainActor
final class MotionTests: XCTestCase {
    private let start = Date(timeIntervalSinceReferenceDate: 800_000_000)

    func testWhatWasThereFromTheStartHoldsStill() {
        var arrival = Arrival()
        // A page opened on remembered shelves: loaded from its first frame.
        arrival.note(waiting: false, now: start)
        XCTAssertFalse(arrival.fades(now: start))
        XCTAssertFalse(arrival.fades(now: start.addingTimeInterval(5)))
    }

    func testWhatArrivesAfterAWaitFadesIn() {
        var arrival = Arrival()
        arrival.note(waiting: true, now: start)
        // The render that first draws the content comes before the note
        // hears the wait is over, and it must already fade.
        XCTAssertTrue(arrival.fades(now: start.addingTimeInterval(1)))
        arrival.note(waiting: false, now: start.addingTimeInterval(1))
        XCTAssertTrue(arrival.fades(now: start.addingTimeInterval(1.2)))
    }

    func testARowMadeAgainLaterDoesNotFadeAgain() {
        var arrival = Arrival()
        arrival.note(waiting: true, now: start)
        arrival.note(waiting: false, now: start.addingTimeInterval(1))
        // Scrolled away and back: a lazy row made long after the arrival.
        XCTAssertFalse(arrival.fades(now: start.addingTimeInterval(1 + Arrival.window + 0.1)))
    }

    func testAnotherWaitFadesAgain() {
        var arrival = Arrival()
        arrival.note(waiting: true, now: start)
        arrival.note(waiting: false, now: start.addingTimeInterval(1))
        // Pulled to refresh, or another filter read the shelf again.
        arrival.note(waiting: true, now: start.addingTimeInterval(30))
        XCTAssertTrue(arrival.fades(now: start.addingTimeInterval(31)))
    }

    func testAPressedTileGivesAFewPointsWhateverItsWidth() {
        // A tile three to a row gives the most it may, 4%.
        XCTAssertEqual(PressGive.scale(width: 110), 1 - PressGive.most, accuracy: 0.0001)
        // A row the screen's width gives ten points across, not 4% of 390.
        let row = PressGive.scale(width: 390)
        XCTAssertEqual((1 - row) * 390, PressGive.points, accuracy: 0.01)
        XCTAssertGreaterThan(row, 1 - PressGive.most)
        // Nothing gives more than the most, however narrow, and nothing grows.
        for width in [0, 1, 20, 44, 120, 250, 600, 1024] as [CGFloat] {
            let scale = PressGive.scale(width: width)
            XCTAssertGreaterThanOrEqual(scale, 1 - PressGive.most)
            XCTAssertLessThan(scale, 1)
        }
    }

    func testAHeartBeatsOnlyForItsOwnPress() {
        // No press: the saved list arriving fills hearts without a beat.
        XCTAssertFalse(HeartBeat.beats(pressedAt: nil, now: start))
        // Pressed, and the answer lands — after the Saved-or-wishlist sheet.
        XCTAssertTrue(HeartBeat.beats(pressedAt: start, now: start.addingTimeInterval(8)))
        // A question put away with no answer lets the press lapse.
        XCTAssertFalse(HeartBeat.beats(pressedAt: start, now: start.addingTimeInterval(HeartBeat.window + 1)))
    }
}
