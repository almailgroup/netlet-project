import XCTest

/// The rows under a department's or a subcategory's title, on the owner's
/// word: a subcategory's own filters in one compact line, and always Store,
/// Brand and Price below them — even with nothing on the shelf yet, which is
/// how the owner found Mobile phones.
final class BrowseChipsUITests: XCTestCase {
    override func setUp() {
        continueAfterFailure = false
    }

    func testMobilePhonesShowsItsOwnFiltersAndTheThreeBelow() {
        check(language: "en", storage: "Storage", store: "Store")
    }

    func testMobilePhonesShowsItsOwnFiltersAndTheThreeBelowInArabic() {
        check(language: "ar", storage: "السعة التخزينية", store: "المتجر")
    }

    private func check(language: String, storage: String, store: String, file: StaticString = #filePath, line: UInt = #line) {
        let app = XCUIApplication()
        app.launchArguments = ["-NetLetDemo", "YES", "-netlet.language", language, "-NetLetUITest", "YES",
                               "-NetLetOpen", "subcategory:electronics/phones"]
        app.launch()
        let storageChip = app.buttons["filter-chip-spec:storage"]
        XCTAssertTrue(storageChip.waitForExistence(timeout: 20), "Mobile phones does not offer its Storage filter.", file: file, line: line)
        for key in ["spec:ram", "spec:screen", "spec:os"] {
            XCTAssertTrue(app.buttons["filter-chip-\(key)"].exists, "Mobile phones does not offer its \(key) filter.", file: file, line: line)
        }
        XCTAssertTrue(storageChip.label.contains(storage), "The Storage chip reads \"\(storageChip.label)\".", file: file, line: line)
        // The row opens on its first chip, at the right on the Arabic page:
        // it opened at its far end there, Storage and Memory past the screen's
        // edge (iOS run 47863517477).
        let screen = app.windows.firstMatch.frame
        XCTAssertTrue(screen.contains(storageChip.frame),
                      "Storage, the row's first filter, is off the screen at \(storageChip.frame) on a screen \(screen.width) wide.", file: file, line: line)

        let seller = app.buttons["filter-chip-seller"]
        let brand = app.buttons["filter-chip-brand"]
        let price = app.buttons["filter-chip-price"]
        XCTAssertTrue(seller.exists && brand.exists && price.exists, "Store, Brand and Price are not all there.", file: file, line: line)
        XCTAssertTrue(seller.label.contains(store), "The Store chip reads \"\(seller.label)\".", file: file, line: line)
        // One row, under the subcategory's own filters, and compact.
        XCTAssertEqual(seller.frame.minY, price.frame.minY, accuracy: 1, "Store, Brand and Price are not one row.", file: file, line: line)
        XCTAssertGreaterThan(seller.frame.minY, storageChip.frame.minY, "Store, Brand and Price are not below the subcategory's filters.", file: file, line: line)
        XCTAssertLessThanOrEqual(storageChip.frame.height, 46, "The subcategory's filters are not compact.", file: file, line: line)
        // The siblings are not drawn on a subcategory's own page.
        XCTAssertFalse(app.buttons.matching(NSPredicate(format: "label BEGINSWITH %@", language == "ar" ? "الكاميرات" : "Cameras")).firstMatch.exists,
                       "Mobile phones still draws the other subcategories.", file: file, line: line)

        // A chip opens its own group, saying there is nothing to choose yet.
        storageChip.tap()
        let close = app.buttons.matching(NSPredicate(format: "label == %@", language == "ar" ? "إغلاق التصفية" : "Close filters")).firstMatch
        XCTAssertTrue(close.waitForExistence(timeout: 10), "The Storage chip opened no sheet.", file: file, line: line)
        close.tap()
        price.tap()
        XCTAssertTrue(close.waitForExistence(timeout: 10), "The Price chip opened no sheet.", file: file, line: line)
        XCTAssertEqual(app.state, .runningForeground, file: file, line: line)
    }
}
