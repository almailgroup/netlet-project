import XCTest
@testable import NetLet

/// Where the opening's logo is, moment by moment, and the frames handed to the
/// system to draw. Android's `LaunchMotionTest` holds the same numbers.
@MainActor
final class LaunchMotionTests: XCTestCase {
    private let cover = 120.0

    func testTheLogoSpringsUpLandsAndDrawsBack() {
        XCTAssertEqual(LaunchMotion.zoom(at: 0, cover: cover), 0.7, accuracy: 0.001)
        XCTAssertEqual(LaunchMotion.zoom(at: LaunchMotion.landing, cover: cover), 1, accuracy: 0.05)
        XCTAssertEqual(LaunchMotion.zoom(at: LaunchMotion.breath - 0.001, cover: cover), 1, accuracy: 0.02)
        XCTAssertEqual(LaunchMotion.zoom(at: LaunchMotion.opens, cover: cover), LaunchMotion.drawnBack, accuracy: 0.001)
        XCTAssertEqual(LaunchMotion.zoom(at: LaunchMotion.ends, cover: cover), cover, accuracy: 0.1)
        XCTAssertEqual(LaunchMotion.zoom(at: 9, cover: cover), cover, accuracy: 0.1)
    }

    /// The owner asked for more frames in the zoom: the window has to be seen
    /// growing in most of them, never standing still and then crossing the
    /// screen at once. The old ease moved visibly in 44 of its 74 frames.
    func testTheZoomIsSeenGrowingInMostOfItsFrames() {
        let zoom = LaunchZoomView.frames(cover: cover).filter { $0.time >= LaunchMotion.opens }.map { $0.zoom }
        var most = 0.0
        for (earlier, later) in zip(zoom, zoom.dropFirst()) {
            XCTAssertGreaterThan(later, earlier)
            most = max(most, later / earlier - 1)
        }
        let seen = zoom.filter { $0 > 1.2 && $0 < 40 }.count
        XCTAssertGreaterThanOrEqual(seen, 54)
        XCTAssertLessThan(most, 0.09)
    }

    /// Laid out, every part has its whole animation, asks for 120 frames a
    /// second, and is left showing the shop when it is over.
    func testTheWholeOpeningIsHandedOverAtOnce() throws {
        let view = LaunchZoomView(frame: CGRect(x: 0, y: 0, width: 390, height: 844))
        view.layoutIfNeeded()
        let layers = try XCTUnwrap(view.layer.sublayers)
        XCTAssertEqual(layers.count, 4)
        let window = try XCTUnwrap(layers[0].animation(forKey: "path") as? CAKeyframeAnimation)
        XCTAssertEqual(window.values?.count, window.keyTimes?.count)
        XCTAssertGreaterThan(window.values?.count ?? 0, 75)
        XCTAssertEqual(window.preferredFrameRateRange.maximum, 120)
        let plug = try XCTUnwrap(layers[1].animation(forKey: "opacity") as? CAKeyframeAnimation)
        // A stepped animation has one more time than it has values.
        XCTAssertEqual(plug.keyTimes?.count, 3)
        XCTAssertEqual(plug.values?.count, 2)
        XCTAssertEqual(layers[1].opacity, 0)
        XCTAssertEqual(layers[3].opacity, 0)
        XCTAssertNotNil(layers[3].animation(forKey: "transform.scale"))
        let curtain = LaunchZoomView.curtain(CGRect(x: 0, y: 0, width: 390, height: 844), width: 230, zoom: LogoMark.zoomToCover(CGSize(width: 390, height: 844), width: 230))
        XCTAssertFalse(curtain.contains(CGPoint(x: 2, y: 842), using: .evenOdd), "the last frame is all window")
    }
}
