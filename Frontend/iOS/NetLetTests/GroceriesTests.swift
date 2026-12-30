import XCTest
import SwiftUI
import UIKit
@testable import NetLet

/// NetLet Groceries' shelf (`commerce.groceries`), recorded off a real server:
/// the grocery products alone, each with its aisle, and the rule that picks
/// what a page shows (`GroceryAisles`).
@MainActor
final class GroceriesTests: XCTestCase {
    private func shelf() async throws -> GroceryShelf {
        try await Fixtures.client.call(API.groceries, .init(locale: "en"))
    }

    func testTheRecordedShelfIsGroceriesWithTheirAisles() async throws {
        let shelf = try await shelf()
        XCTAssertFalse(shelf.products.isEmpty)
        let grocery = try XCTUnwrap(ReferenceData.shared.department(slug: "grocery"))
        XCTAssertTrue(Set(shelf.aisles.values).isSubset(of: Set(grocery.subs.map(\.slug))), "every aisle is one of the grocery department's own")
        XCTAssertTrue(shelf.products.allSatisfy { $0.productType == nil }, "a grocery product is on sale under no department")
    }

    func testEveryCategoryIsCountedInTheDepartmentsOrder() async throws {
        let shelf = try await shelf()
        let order = try XCTUnwrap(ReferenceData.shared.department(slug: "grocery")).subs.map(\.slug)
        let counted = GroceryAisles.counted(shelf, order: order)
        XCTAssertEqual(counted.map(\.slug), order, "every category is shown, one with nothing in it too")
        let empty = GroceryAisles.counted(GroceryShelf(products: [], aisles: [:]), order: order)
        XCTAssertEqual(empty.map(\.slug), order)
        XCTAssertTrue(empty.allSatisfy { $0.count == 0 })
        XCTAssertEqual(counted.reduce(0) { $0 + $1.count }, shelf.aisles.count)
    }

    func testAnAisleAndTheWordsTypedNarrowThePage() async throws {
        let shelf = try await shelf()
        XCTAssertEqual(GroceryAisles.products(shelf, aisle: nil, term: "").count, shelf.products.count)
        let dairy = GroceryAisles.products(shelf, aisle: "dairy", term: "")
        XCTAssertFalse(dairy.isEmpty)
        XCTAssertTrue(dairy.allSatisfy { shelf.aisles[$0.id] == "dairy" })
        let milk = GroceryAisles.products(shelf, aisle: nil, term: "milk")
        XCTAssertTrue(milk.contains { $0.title.localizedCaseInsensitiveContains("milk") })
        XCTAssertTrue(GroceryAisles.products(shelf, aisle: "fresh", term: "milk").isEmpty, "no milk among the fruit and vegetables")
    }

    /// The Categories tab in NetLet Groceries searches the grocery categories,
    /// by their names in either language and what their products are called.
    func testTheCategoriesAreFoundByTheirNamesAndWords() throws {
        let subs = try XCTUnwrap(ReferenceData.shared.department(slug: "grocery")).subs
        XCTAssertEqual(GroceryAisles.matching(subs, term: "").count, subs.count)
        XCTAssertEqual(GroceryAisles.matching(subs, term: "bakery").map(\.slug), ["bakery"])
        XCTAssertEqual(GroceryAisles.matching(subs, term: "المخبوزات").map(\.slug), ["bakery"])
        XCTAssertEqual(GroceryAisles.matching(subs, term: "chicken").map(\.slug), ["meat"])
        XCTAssertTrue(GroceryAisles.matching(subs, term: "laptop").isEmpty)
    }

    func testTheModelReadsTheShelfOnce() async throws {
        let model = GroceriesModel(api: Fixtures.client)
        await model.load(language: .en)
        XCTAssertNotNil(model.state.value)
        model.aisle = "dairy"
        await model.load(language: .en, force: true)
        XCTAssertEqual(model.aisle, "dairy", "the category chosen stays chosen")
    }

    /// The header's logo in NetLet Groceries, on the owner's word: the same
    /// logo with its orange made green, on a light page and a dark one, and
    /// its letters as they were.
    func testTheHeadersLogoTurnsItsOrangeGreen() throws {
        for scheme in [ColorScheme.light, .dark] {
            let plain = try shades(try XCTUnwrap(WebAssets.headerLogo(scheme)))
            let green = try shades(try XCTUnwrap(WebAssets.headerLogo(scheme, groceries: true), "no grocery logo for a \(scheme) page"))
            XCTAssertGreaterThan(plain.orange, 1_000)
            XCTAssertEqual(plain.green, 0)
            XCTAssertEqual(green.orange, 0, "orange is left in the grocery logo")
            XCTAssertEqual(Double(green.green), Double(plain.orange), accuracy: Double(plain.orange) * 0.1)
            XCTAssertEqual(Double(green.letters), Double(plain.letters), accuracy: Double(plain.letters) * 0.05)
        }
    }

    /// How many of a logo's solid pixels are orange, green, or its letters'.
    private func shades(_ image: UIImage) throws -> (orange: Int, green: Int, letters: Int) {
        let cg = try XCTUnwrap(image.cgImage)
        let width = cg.width, height = cg.height
        var pixels = [UInt8](repeating: 0, count: width * height * 4)
        let context = try XCTUnwrap(CGContext(data: &pixels, width: width, height: height, bitsPerComponent: 8, bytesPerRow: width * 4,
                                              space: CGColorSpaceCreateDeviceRGB(), bitmapInfo: CGImageAlphaInfo.premultipliedLast.rawValue))
        context.draw(cg, in: CGRect(x: 0, y: 0, width: width, height: height))
        var orange = 0, green = 0, letters = 0
        for index in stride(from: 0, to: pixels.count, by: 4) where pixels[index + 3] == 255 {
            let r = Int(pixels[index]), g = Int(pixels[index + 1]), b = Int(pixels[index + 2])
            if r > g + 60, r > b + 60 {
                orange += 1
            } else if g > r + 40, g > b + 30 {
                green += 1
            } else {
                letters += 1
            }
        }
        return (orange, green, letters)
    }

    /// The grocery button's logo is NetLet's own in green (on the owner's
    /// word): the file is in the app, the logo's own shape, and green — no
    /// navy and no orange left in it.
    func testTheGroceryButtonsLogoIsNetLetsInGreen() throws {
        let image = try XCTUnwrap(BrandLogo.image(white: false, green: true), "logo-small-green.png is not in the app")
        let cg = try XCTUnwrap(image.cgImage)
        XCTAssertEqual(CGFloat(cg.width) / CGFloat(cg.height), BrandLogo.aspect, accuracy: 0.02)
        let width = cg.width, height = cg.height
        var pixels = [UInt8](repeating: 0, count: width * height * 4)
        let context = try XCTUnwrap(CGContext(data: &pixels, width: width, height: height, bitsPerComponent: 8, bytesPerRow: width * 4,
                                              space: CGColorSpaceCreateDeviceRGB(), bitmapInfo: CGImageAlphaInfo.premultipliedLast.rawValue))
        context.draw(cg, in: CGRect(x: 0, y: 0, width: width, height: height))
        var solid = 0, green = 0
        for index in stride(from: 0, to: pixels.count, by: 4) where pixels[index + 3] == 255 {
            solid += 1
            if pixels[index + 1] > pixels[index] && pixels[index + 1] > pixels[index + 2] { green += 1 }
        }
        XCTAssertGreaterThan(solid, 1_000)
        XCTAssertEqual(Double(green) / Double(solid), 1, accuracy: 0.01, "the grocery logo has colours other than green")
    }
}
