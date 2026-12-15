import SwiftUI
import XCTest
@testable import NetLet

/// The new logo's roof, drawn for the opening: the apex is inside it and the
/// notch above is not, the dots sit on its bars, the zoom's last frame is all
/// window on every screen, and zooming keeps the apex where it was. Android's
/// `LogoMarkTest` holds the same numbers, and also measures the roof against
/// the logo file's own pixels.
final class LogoMarkTests: XCTestCase {
    func testTheApexIsInsideAndTheNotchAboveIsNot() {
        let roof = LogoMark.roof
        XCTAssertTrue(roof.contains(LogoMark.apex))
        XCTAssertFalse(roof.contains(CGPoint(x: LogoMark.apex.x, y: LogoMark.apex.y - LogoMark.apexReach - 6)))
        XCTAssertFalse(roof.contains(CGPoint(x: LogoMark.apex.x, y: LogoMark.apex.y + LogoMark.apexReach + 6)))
        XCTAssertTrue(roof.contains(LogoMark.dotCentre))
        XCTAssertTrue(roof.contains(CGPoint(x: 2 * LogoMark.axis - LogoMark.dotCentre.x, y: LogoMark.dotCentre.y)))
    }

    func testTheLastFrameIsAllWindow() {
        for screen in [CGSize(width: 390, height: 844), CGSize(width: 430, height: 932), CGSize(width: 1024, height: 1366), CGSize(width: 375, height: 667)] {
            let rect = CGRect(origin: .zero, size: screen)
            let zoom = LogoMark.zoomToCover(screen, width: 230)
            let roof = LogoMark.roof.applying(LogoMark.placement(in: rect, width: 230, zoom: zoom))
            for x in [0, screen.width / 2, screen.width - 1] {
                for y in [0, screen.height / 2, screen.height - 1] {
                    XCTAssertTrue(roof.contains(CGPoint(x: x, y: y)), "(\(x), \(y)) on \(screen) is window at zoom \(zoom)")
                }
            }
        }
    }

    func testAtRestTheLogoIsCentredAndZoomKeepsTheApexStill() {
        let rect = CGRect(x: 0, y: 0, width: 390, height: 844)
        let rest = LogoMark.placement(in: rect, width: 230, zoom: 1)
        let picture = CGRect(origin: .zero, size: LogoMark.size).applying(rest)
        XCTAssertEqual(picture.width, 230, accuracy: 0.5)
        XCTAssertEqual(picture.midX, rect.midX, accuracy: 0.5)
        XCTAssertEqual(picture.midY, rect.midY, accuracy: 0.5)
        let still = LogoMark.apex.applying(rest)
        let zoomed = LogoMark.apex.applying(LogoMark.placement(in: rect, width: 230, zoom: 40))
        XCTAssertEqual(still.x, zoomed.x, accuracy: 0.5)
        XCTAssertEqual(still.y, zoomed.y, accuracy: 0.5)
    }
}
