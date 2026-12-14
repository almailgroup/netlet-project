import SwiftUI
import XCTest
@testable import NetLet

/// The home page's front door, the website's grid of three tiles
/// (`HomeHero.tsx`), on the owner's word: which picture stands in which tile
/// is the web's `heroLayout`, on its own cases, and the geometry is the web's
/// at a phone's width and a wide screen's.
final class HomeHeroTests: XCTestCase {
    func testTheSmallTilesTakeThePicturesNamedForThemAndTheStoryKeepsTheRest() {
        let layout = HeroLayout(slides: ["hero-street.webp", "hero-02-on-the-road.webp", "hero-03-one-cart.webp", "hero-04-unboxing.webp", "hero-05-delivery.webp"])
        XCTAssertEqual(layout.tiles, [
            HeroLayout.Tile(kind: .newArrivals, slide: "hero-03-one-cart.webp"),
            HeroLayout.Tile(kind: .deals, slide: "hero-04-unboxing.webp"),
        ])
        XCTAssertEqual(layout.story, ["hero-street.webp", "hero-02-on-the-road.webp", "hero-05-delivery.webp"])
    }

    func testAMissingPictureIsTheLastOneNotUsedNeverTheStreet() {
        let layout = HeroLayout(slides: ["hero-street.webp", "hero-a.webp", "hero-b.webp", "hero-c.webp"])
        XCTAssertEqual(layout.tiles.map(\.slide), ["hero-c.webp", "hero-b.webp"])
        XCTAssertEqual(layout.story, ["hero-street.webp", "hero-a.webp"])
    }

    func testFewerThanThreePicturesAreTheLargeTileAlone() {
        let layout = HeroLayout(slides: ["hero-street.webp", "hero-a.webp"])
        XCTAssertEqual(layout.tiles, [])
        XCTAssertEqual(layout.story, ["hero-street.webp", "hero-a.webp"])
    }

    func testTheAppsOwnPicturesMakeTheWebsitesGrid() {
        let layout = HeroLayout(slides: WebAssets.manifest.heroSlides)
        XCTAssertEqual(layout.tiles.map(\.kind), [.newArrivals, .deals])
        XCTAssertEqual(layout.tiles.map { HeroLayout.stem($0.slide) }, ["03-one-cart", "04-unboxing"])
        XCTAssertEqual(layout.story.first.map(HeroLayout.stem), "street")
        for name in layout.story + layout.tiles.map(\.slide) {
            XCTAssertNotNil(WebAssets.image(name), "\(name) is not in the app.")
        }
    }

    func testTheStreetIsFramedOnItsTowersAndItsVan() {
        XCTAssertEqual(HeroLayout.focus(of: "hero-street.webp"), UnitPoint(x: 0.5, y: 0.34))
        XCTAssertEqual(HeroLayout.focus(of: "hero-02-on-the-road.webp"), .center)
    }

    /// A phone 390 wide: the page's 16 each side, the large tile at 16:10,
    /// the small ones a row of two under it at 16:10, 10 between them.
    func testAPhonesGridIsTheWebsites() {
        let (frames, height) = HeroGrid.frames(width: 390, count: 3)
        XCTAssertEqual(frames.count, 3)
        XCTAssertEqual(frames[0], CGRect(x: 16, y: 12, width: 358, height: 223.75))
        XCTAssertEqual(frames[1], CGRect(x: 16, y: 245.75, width: 174, height: 108.75))
        XCTAssertEqual(frames[2], CGRect(x: 200, y: 245.75, width: 174, height: 108.75))
        XCTAssertEqual(height, 366.5, accuracy: 0.001)
    }

    /// From 640 the large tile is 2:1 under a 24 gutter.
    func testALandscapePhoneHasTheWiderLargeTile() {
        let (frames, _) = HeroGrid.frames(width: 800, count: 3)
        XCTAssertEqual(frames[0].width / frames[0].height, 2, accuracy: 0.001)
        XCTAssertEqual(frames[0].minX, 24)
        XCTAssertEqual(frames[1].minY, frames[0].maxY + 12)
    }

    /// From 1024 the small tiles stand beside the large one, one over the
    /// other, together its height; the large one two thirds at 19:10.
    func testAWideScreenStandsTheSmallTilesBesideTheLargeOne() {
        let (frames, height) = HeroGrid.frames(width: 1366, count: 3)
        let large = frames[0], first = frames[1], second = frames[2]
        XCTAssertEqual(large.minX, 32)
        XCTAssertEqual(large.width / large.height, 1.9, accuracy: 0.001)
        XCTAssertEqual(first.minX, large.maxX + 16, accuracy: 0.001)
        XCTAssertEqual(first.minY, large.minY)
        XCTAssertEqual(second.maxY, large.maxY, accuracy: 0.001)
        XCTAssertEqual(second.minY, first.maxY + 16, accuracy: 0.001)
        XCTAssertEqual(first.maxX, 1366 - 32, accuracy: 0.001)
        XCTAssertEqual(height, large.maxY + 20, accuracy: 0.001)
    }

    func testOneTileIsTheWholeWidth() {
        let (frames, _) = HeroGrid.frames(width: 390, count: 1)
        XCTAssertEqual(frames, [CGRect(x: 16, y: 12, width: 358, height: 223.75)])
    }
}
