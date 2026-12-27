import AVFoundation
import SwiftUI
import XCTest
@testable import NetLet

/// The Deals tab's ribbon: the film has to be in the app whole, with a clear
/// background, empty where it begins and gone by the end; the frames have to be
/// ready in time and never pile up; the page has to dim and come back; and the
/// film's sound has to be in the app.
final class DealsUnwrapTests: XCTestCase {
    private func film() throws -> DealsClip {
        try XCTUnwrap(DealsClip.shared, "deals-unwrap.clip is not in the app.")
    }

    func testTheFilmIsInTheAppWholeAndAsLongAsItSays() throws {
        let clip = try film()
        XCTAssertEqual(clip.rate, 60)
        XCTAssertEqual(clip.size, CGSize(width: 780, height: 1692))
        XCTAssertEqual(Double(clip.frames.count - 1) / clip.rate, DealsFilm.length, accuracy: 0.001)
        // Nothing to draw as it begins and as it ends, and a ribbon in every frame between.
        XCTAssertNil(clip.frames.first?.ribbon)
        XCTAssertNil(clip.frames.last?.ribbon)
        XCTAssertFalse(clip.frames.dropFirst().dropLast().contains { $0.ribbon == nil })
        // Each picture inside the frame's sides; the shadow may be cast past its foot.
        for frame in clip.frames {
            guard let box = frame.ribbon?.box else { continue }
            XCTAssertTrue(CGRect(origin: .zero, size: clip.size).contains(box))
        }
    }

    /// The bow tied, half-way through: a picture of its box's size, clear at a
    /// corner of the frame and solid somewhere.
    func testAFrameIsAPictureWithAClearBackground() throws {
        let clip = try film()
        let frame = clip.frames[clip.index(at: 0.9)]
        let part = try XCTUnwrap(frame.ribbon)
        let ribbon = try XCTUnwrap(clip.picture(part))
        XCTAssertEqual(CGFloat(ribbon.width), part.box.width)
        XCTAssertEqual(CGFloat(ribbon.height), part.box.height)
        XCTAssertNotNil(frame.shadow.flatMap(clip.picture))
        let width = 60, height = 120
        var pixels = [UInt8](repeating: 0, count: width * height * 4)
        let drawn = pixels.withUnsafeMutableBytes { bytes -> Bool in
            guard let context = CGContext(data: bytes.baseAddress, width: width, height: height, bitsPerComponent: 8, bytesPerRow: width * 4, space: CGColorSpaceCreateDeviceRGB(), bitmapInfo: CGImageAlphaInfo.premultipliedLast.rawValue) else { return false }
            context.draw(ribbon, in: CGRect(x: 0, y: 0, width: width, height: height))
            return true
        }
        XCTAssertTrue(drawn)
        let alphas = stride(from: 3, to: pixels.count, by: 4).map { pixels[$0] }
        XCTAssertTrue(alphas.contains { $0 < 8 }, "The film has no clear background.")
        XCTAssertTrue(alphas.contains { $0 > 247 }, "The ribbon is not solid anywhere.")
    }

    func testAFileThatIsNotAFilmIsNone() {
        XCTAssertNil(DealsClip(Data()))
        XCTAssertNil(DealsClip(Data("NLC1".utf8)))
        XCTAssertNil(DealsClip(Data(repeating: 7, count: 4000)))
    }

    /// The film fills any screen and is centred on it.
    func testItFillsTheScreenWhateverItsShape() throws {
        let clip = try film()
        for screen in [CGSize(width: 390, height: 844), CGSize(width: 375, height: 667), CGSize(width: 1024, height: 1366), CGSize(width: 844, height: 390)] {
            let (scale, origin) = clip.placed(on: screen)
            XCTAssertLessThanOrEqual(origin.x, 0.001)
            XCTAssertLessThanOrEqual(origin.y, 0.001)
            XCTAssertGreaterThanOrEqual(origin.x + clip.size.width * scale, screen.width - 0.001)
            XCTAssertGreaterThanOrEqual(origin.y + clip.size.height * scale, screen.height - 0.001)
            XCTAssertEqual(origin.x + clip.size.width * scale / 2, screen.width / 2, accuracy: 0.001)
        }
    }

    /// The frames coming up are decoded ahead, and one whose moment has gone is
    /// never handed over later.
    func testTheReelKeepsAheadAndDropsWhatIsLate() throws {
        let reel = DealsReel(try film())
        XCTAssertNil(reel.take(20), "Nothing is decoded before it is asked for.")
        let ready = expectation(description: "a frame is decoded")
        DispatchQueue.global().async {
            for _ in 0..<400 {
                if reel.take(20) != nil { return ready.fulfill() }
                Thread.sleep(forTimeInterval: 0.02)
            }
        }
        wait(for: [ready], timeout: 20)
        XCTAssertNil(reel.take(20), "The frame on screen is not handed over again.")
        reel.stop()
    }

    func testThePageDimsAndComesBackAndItsShelvesRise() {
        XCTAssertLessThan(DealsFilm.dim(at: 0), 0.002)
        XCTAssertEqual(DealsFilm.dim(at: 0.9), 0.17, accuracy: 0.0001)
        XCTAssertEqual(DealsFilm.dim(at: DealsFilm.length), 0, accuracy: 0.0001)
        // The first shelf rises as the bow opens and each a little after the one above.
        XCTAssertEqual(DealsFilm.riseDelay(order: 0, since: 0) ?? 0, 1.42, accuracy: 0.0001)
        XCTAssertEqual(DealsFilm.riseDelay(order: 5, since: 0.4) ?? 0, 1.295, accuracy: 0.0001)
        // A page drawn after its moment is drawn as it is, and never waits.
        XCTAssertNil(DealsFilm.riseDelay(order: 0, since: 1.5))
        XCTAssertNil(DealsFilm.riseDelay(order: 0, since: 60))
        XCTAssertNil(DealsFilm.riseDelay(order: 0, since: -1))
    }

    /// The first press after the app is opened plays it, then every twentieth:
    /// the 21st and the 41st, and none between.
    func testItPlaysOnTheFirstPressAndEveryTwentiethAfter() {
        let played = (1...60).filter { DealsUnwrapRule.plays(press: $0) }
        XCTAssertEqual(played, [1, 21, 41])
        XCTAssertFalse(DealsUnwrapRule.plays(press: 0))
        XCTAssertFalse(DealsUnwrapRule.plays(press: 2))
        XCTAssertFalse(DealsUnwrapRule.plays(press: 20))
        XCTAssertEqual(DealsUnwrapRule.every, 20)
        // Half an hour away is the app opened again; a look at another app is not.
        XCTAssertFalse(DealsUnwrapRule.opensAfresh(awayFor: 60))
        XCTAssertFalse(DealsUnwrapRule.opensAfresh(awayFor: 29 * 60))
        XCTAssertTrue(DealsUnwrapRule.opensAfresh(awayFor: 30 * 60))
    }

    /// The app's own count: an unwrap on the first press, none on the next
    /// nineteen, one on the twenty-first; and again on the first press after
    /// a long time away, but not after a short one.
    @MainActor
    func testTheAppCountsItsDealsPresses() {
        let app = AppModel.live(arguments: ["-NetLetDemo"])
        XCTAssertEqual(app.dealsUnwrap, 0)
        app.select(.deals)
        XCTAssertEqual(app.dealsUnwrap, 1)
        for _ in 2...20 { app.select(.deals) }
        XCTAssertEqual(app.dealsUnwrap, 1)
        app.select(.deals)
        XCTAssertEqual(app.dealsUnwrap, 2)
        // Other tabs are not counted.
        app.select(.home)
        app.select(.cart)
        XCTAssertEqual(app.dealsUnwrap, 2)
        // A minute in another app changes nothing.
        let now = Date()
        app.appLeft(at: now)
        app.appReturned(at: now.addingTimeInterval(60))
        app.select(.deals)
        XCTAssertEqual(app.dealsUnwrap, 2)
        // An hour away is the app opened again.
        app.appLeft(at: now)
        app.appReturned(at: now.addingTimeInterval(3600))
        app.select(.deals)
        XCTAssertEqual(app.dealsUnwrap, 3)
        app.select(.deals)
        XCTAssertEqual(app.dealsUnwrap, 3)
    }

    /// The film's sound is in the app, and its chord rings on past the ribbon.
    func testTheSoundIsInTheApp() throws {
        let url = try XCTUnwrap(Bundle.main.url(forResource: "deals-unwrap", withExtension: "wav"), "deals-unwrap.wav is not in the app.")
        let sound = try AVAudioPlayer(contentsOf: url)
        XCTAssertGreaterThanOrEqual(sound.duration, DealsFilm.length)
        XCTAssertLessThan(sound.duration, DealsFilm.length + 2)
    }
}
