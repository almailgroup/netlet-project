import XCTest

/// The rows under a department's or a subcategory's title, on the owner's
/// word: Sort and Filter at the top, a subcategory's own filters in one
/// compact line, and always Store, Brand and Price below them; a chip opens
/// its own group, and Filter every one of them down the side with the chosen
/// one's answers beside it, on the demo's ten phones.
final class BrowseChipsUITests: XCTestCase {
    override func setUp() {
        continueAfterFailure = false
    }

    func testMobilePhonesShowsItsOwnFiltersAndTheThreeBelow() {
        check(language: "en", storage: "Storage", store: "Store", eight: "8 GB")
    }

    func testMobilePhonesShowsItsOwnFiltersAndTheThreeBelowInArabic() {
        check(language: "ar", storage: "السعة التخزينية", store: "المتجر", eight: "8 جيجابايت")
    }

    private func check(language: String, storage: String, store: String, eight: String, file: StaticString = #filePath, line: UInt = #line) {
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

        // Sort and Filter are at the top of the page, over the chips, on the
        // owner's word — never a pill floating at the foot of the screen.
        let sort = app.buttons.matching(NSPredicate(format: "label BEGINSWITH %@", language == "ar" ? "ترتيب حسب" : "Sort by")).firstMatch
        let filter = app.buttons.matching(NSPredicate(format: "label == %@", language == "ar" ? "التصفية" : "Filters")).firstMatch
        XCTAssertTrue(sort.exists && filter.exists, "Sort and Filter are not on the page.", file: file, line: line)
        XCTAssertLessThan(sort.frame.maxY, storageChip.frame.minY, "Sort is not above the filters, at \(sort.frame).", file: file, line: line)
        XCTAssertLessThan(filter.frame.maxY, storageChip.frame.minY, "Filter is not above the filters, at \(filter.frame).", file: file, line: line)
        XCTAssertLessThan(sort.frame.maxY, screen.height / 2, "Sort is not at the top of the screen, at \(sort.frame).", file: file, line: line)
        sort.tap()
        let closeSort = app.buttons.matching(NSPredicate(format: "label == %@", language == "ar" ? "إغلاق" : "Close")).firstMatch
        XCTAssertTrue(closeSort.waitForExistence(timeout: 10), "Sort opened no sheet.", file: file, line: line)
        closeSort.tap()
        XCTAssertTrue(storageChip.waitForExistence(timeout: 10), file: file, line: line)

        // A chip opens its own group, with every size it comes in.
        storageChip.tap()
        let close = app.buttons.matching(NSPredicate(format: "label == %@", language == "ar" ? "إغلاق التصفية" : "Close filters")).firstMatch
        XCTAssertTrue(close.waitForExistence(timeout: 10), "The Storage chip opened no sheet.", file: file, line: line)
        XCTAssertTrue(app.buttons["filter-answer-256"].waitForExistence(timeout: 10), "Storage does not offer 256 GB.", file: file, line: line)
        // A size nobody here sells is there to be seen and not to be ticked.
        XCTAssertFalse(app.buttons["filter-answer-64"].isEnabled, "64 GB can be ticked, and would leave nothing.", file: file, line: line)
        close.tap()
        XCTAssertTrue(price.waitForExistence(timeout: 10), file: file, line: line)
        price.tap()
        XCTAssertTrue(close.waitForExistence(timeout: 10), "The Price chip opened no sheet.", file: file, line: line)
        close.tap()

        // Filter opens them all: the groups down the side, one press apart.
        XCTAssertTrue(filter.waitForExistence(timeout: 10), file: file, line: line)
        filter.tap()
        let memory = app.buttons["filter-side-spec:ram"]
        XCTAssertTrue(memory.waitForExistence(timeout: 10), "The Filter sheet does not list Memory down its side.", file: file, line: line)
        XCTAssertTrue(app.buttons["filter-side-brand"].exists && app.buttons["filter-side-price"].exists, "The Filter sheet does not list Brand and Price.", file: file, line: line)
        memory.tap()
        let answer = app.buttons["filter-answer-8"]
        XCTAssertTrue(answer.waitForExistence(timeout: 10), "Memory does not offer 8 GB beside the list.", file: file, line: line)
        // Down the start side: the left in English, the right in Arabic.
        if language == "ar" {
            XCTAssertGreaterThan(memory.frame.minX, answer.frame.minX, "The list is not at the start of the Arabic page.", file: file, line: line)
        } else {
            XCTAssertLessThan(memory.frame.minX, answer.frame.minX, "The list is not at the start of the page.", file: file, line: line)
        }
        answer.tap()
        close.tap()
        // The chip then says what it is narrowed to, rather than "1".
        let ram = app.buttons.matching(NSPredicate(format: "identifier == %@ AND label CONTAINS %@", "filter-chip-spec:ram", eight)).firstMatch
        XCTAssertTrue(ram.waitForExistence(timeout: 20), "Memory's chip does not say it is narrowed to \(eight).", file: file, line: line)
        XCTAssertEqual(app.state, .runningForeground, file: file, line: line)
    }
}
