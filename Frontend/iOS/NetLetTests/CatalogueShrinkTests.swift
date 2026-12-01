import XCTest
import PDFKit
import UIKit
@testable import NetLet

/// The app's catalogue shrink, on the website's own cases (`shrinkPdf.test.ts`):
/// a file over 5 MB is made smaller until it fits, on the owner's word.
final class CatalogueShrinkTests: XCTestCase {
    private let limit = 5.0 * 1024 * 1024

    func testAShortCatalogueStartsSharperThanALongOne() {
        XCTAssertGreaterThan(CataloguePDF.pageEdge(budget: limit, pages: 8), CataloguePDF.pageEdge(budget: limit, pages: 60))
    }

    func testThePageSideStaysBetweenReadableAndUseful() {
        XCTAssertLessThanOrEqual(CataloguePDF.pageEdge(budget: limit, pages: 1), CataloguePDF.maxPageEdge)
        XCTAssertEqual(CataloguePDF.pageEdge(budget: limit, pages: 2000), CataloguePDF.minPageEdge)
    }

    func testAPassOverTheLimitIsFollowedByASmallerOne() {
        let next = CataloguePDF.pageEdge(budget: limit, pages: 40, last: (edge: 1600, bytes: Int(9.4 * 1024 * 1024)))
        XCTAssertLessThan(abs(next - 1167), 5)
    }

    func testASmallerPageIsStoredAtALowerQuality() {
        XCTAssertGreaterThan(CataloguePDF.pageQuality(2000), CataloguePDF.pageQuality(1300))
        XCTAssertGreaterThan(CataloguePDF.pageQuality(1300), CataloguePDF.pageQuality(800))
    }

    /// A catalogue heavy with drawings, which no picture pass can touch,
    /// comes out under the limit as pages of pictures.
    func testACatalogueOfDrawingsIsMadeToFit() async throws {
        let size = CGRect(x: 0, y: 0, width: 595, height: 842)
        let heavy = UIGraphicsPDFRenderer(bounds: size).pdfData { context in
            var seed: UInt64 = 7
            func next() -> CGFloat {
                seed = seed &* 6364136223846793005 &+ 1442695040888963407
                return CGFloat(seed >> 33) / CGFloat(UInt32.max >> 1)
            }
            for _ in 0..<6 {
                context.beginPage()
                let path = UIBezierPath()
                // Heavy as drawing data, light as a picture: forty thousand
                // strokes in one small square of an otherwise white page.
                for _ in 0..<40_000 {
                    path.move(to: CGPoint(x: 100 + next() * 60, y: 100 + next() * 60))
                    path.addLine(to: CGPoint(x: 100 + next() * 60, y: 100 + next() * 60))
                }
                path.lineWidth = 0.2
                UIColor.black.setStroke()
                path.stroke()
            }
        }
        // A limit the drawings are over, to make the test quick.
        let limit = max(200_000, heavy.count / 3)
        XCTAssertGreaterThan(heavy.count, limit)
        // Awaited first: an assertion's autoclosure cannot be async.
        let made = await CataloguePDF.shrink(heavy, limit: limit)
        let shrunk = try XCTUnwrap(made)
        XCTAssertLessThanOrEqual(shrunk.data.count, limit)
        XCTAssertTrue(shrunk.pages)
        XCTAssertEqual(PDFDocument(data: shrunk.data)?.pageCount, 6)
    }
}
