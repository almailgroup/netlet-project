import XCTest
import UIKit
@testable import NetLet

/// Money is held in whole fils, so a total equals its parts to the fil.
final class MoneyTests: XCTestCase {
    func testReadsTheDecimalStringsTheServerSends() {
        XCTAssertEqual(Money(amount: "24.375")?.fils, 24_375)
        XCTAssertEqual(Money(amount: "72")?.fils, 72_000)
        XCTAssertEqual(Money(amount: "0.5")?.fils, 500)
        XCTAssertEqual(Money(amount: "-3.250")?.fils, -3_250)
        XCTAssertNil(Money(amount: "12.3456"))
        XCTAssertNil(Money(amount: "1e3"))
        XCTAssertNil(Money(amount: ""))
    }

    func testWritesThreeDecimalsBack() {
        XCTAssertEqual(Money(fils: 24_375).amount, "24.375")
        XCTAssertEqual(Money(fils: 5).amount, "0.005")
        XCTAssertEqual(Money(fils: -1_500).amount, "-1.500")
    }

    func testAddsInFilsWithoutDrift() {
        let tenth = Money(fils: 100)
        XCTAssertEqual((tenth + Money(fils: 200)).fils, 300)
        XCTAssertEqual((Money(fils: 1_250) * 3).fils, 3_750)
        XCTAssertTrue(Money(fils: 1) > .zero)
    }

    func testDrawsAWholeAmountCleanAndAFractionWithThreeDecimals() {
        let whole = Money(fils: 129_000).formatted(.en)
        XCTAssertTrue(whole.contains("129"))
        XCTAssertFalse(whole.contains("129.000"))
        XCTAssertTrue(Money(fils: 24_375).formatted(.en).contains("24.375"))
        // Latin digits on the Arabic page too, as the web writes prices.
        XCTAssertTrue(Money(fils: 24_375).formatted(.ar).contains("24"))
    }

    /// An invoice's amounts: its footnote says "to three decimal places".
    func testADocumentsAmountIsWrittenInFull() {
        XCTAssertTrue(Money(fils: 75_000).exact(.en).contains("75.000"))
        XCTAssertTrue(Money(fils: 129_000).exact(.ar).contains("129.000"))
        XCTAssertTrue(Money(fils: 24_375).exact(.en).contains("24.375"))
        XCTAssertTrue(Money.zero.exact(.en).contains("0.000"))
    }

    func testDecodesBothShapesTheAPIUses() throws {
        let decoder = JSONDecoder()
        let object = try decoder.decode(Money.self, from: Data(#"{"amount":"4.750","currencyCode":"KWD"}"#.utf8))
        XCTAssertEqual(object.fils, 4_750)
        let bare = try decoder.decode(Money.self, from: Data(#""72.000""#.utf8))
        XCTAssertEqual(bare.fils, 72_000)
    }
}

/// The dictionary the web uses, read by the app.
final class PhrasebookTests: XCTestCase {
    let book = Phrasebook.shared

    func testHasBothLanguagesFromTheBundle() {
        XCTAssertEqual(book.text("cart.title", language: .en), "Your cart")
        XCTAssertNotEqual(book.text("cart.title", language: .ar), "Your cart")
        XCTAssertTrue(book.has("checkout.doneView"))
    }

    func testFillsPlaceholders() {
        XCTAssertEqual(book.text("cart.added", language: .en, params: ["name": "Lamp"]), "Lamp added to your cart")
        XCTAssertEqual(book.text("cart.added", language: .en), "{name} added to your cart")
    }

    /// `translate()`'s rule: a value ending on its own dot (the Arabic dinar,
    /// "د.ك." and a direction mark) is not given the sentence's full stop too.
    func testGivesNoSecondFullStopToAValueEndingOnItsOwn() {
        let dinars = "1,110.877 د.ك.\u{200F}"
        let forecast = book.text("copilot.insight.forecast", language: .ar, params: ["amount": dinars])
        XCTAssertTrue(forecast.hasSuffix(dinars), forecast)
        XCTAssertFalse(forecast.contains(".."), forecast)
        XCTAssertTrue(book.text("copilot.insight.forecast", language: .ar, params: ["amount": "KWD 12.500"]).hasSuffix("KWD 12.500."))
        XCTAssertTrue(Phrasebook.endsOnDot("د.ك.\u{200F}"))
        XCTAssertFalse(Phrasebook.endsOnDot("KWD 12.500"))
    }

    func testFallsBackToTheKeyRatherThanNothing() {
        XCTAssertEqual(book.text("no.such.key", language: .ar), "no.such.key")
    }

    /// The forms `Intl.PluralRules` answers, which `plurals.ts` is written against.
    func testArabicCountsTakeTheFormTheirNumberNeeds() {
        XCTAssertEqual(Phrasebook.pluralCategory(0, language: .ar), "zero")
        XCTAssertEqual(Phrasebook.pluralCategory(2, language: .ar), "two")
        XCTAssertEqual(Phrasebook.pluralCategory(3, language: .ar), "few")
        XCTAssertEqual(Phrasebook.pluralCategory(11, language: .ar), "many")
        XCTAssertEqual(Phrasebook.pluralCategory(100, language: .ar), "other")
        XCTAssertEqual(Phrasebook.pluralCategory(103, language: .ar), "few")
        XCTAssertEqual(book.text("browse.countMany", language: .ar, params: ["count": "2"]), "منتجان")
        XCTAssertEqual(book.text("browse.countMany", language: .ar, params: ["count": "3"]), "3 منتجات")
        XCTAssertEqual(book.text("browse.countMany", language: .ar, params: ["count": "11"]), "11 منتجاً")
        XCTAssertEqual(book.text("browse.countMany", language: .en, params: ["count": "3"]), "3 products")
    }

    /// A count drawn with its thousands grouped is still that count, the web's
    /// `pluralForm` rule — and points read in the form their number needs.
    func testGroupedCountsKeepTheirForm() {
        XCTAssertEqual(PointsFormat.count(12500, .en), "12,500")
        XCTAssertEqual(PointsFormat.count(12500, .ar), "12,500")
        XCTAssertEqual(book.text("rewards.balance", language: .ar, params: ["points": "3"]), "3 نقاط")
        XCTAssertEqual(book.text("rewards.balance", language: .ar, params: ["points": "2"]), "نقطتان")
        XCTAssertEqual(book.text("rewards.balance", language: .ar, params: ["points": PointsFormat.count(1003, .ar)]), "1,003 نقاط")
        XCTAssertEqual(book.text("rewards.balance", language: .en, params: ["points": PointsFormat.count(7200, .en)]), "7,200 points")
        XCTAssertEqual(book.text("rewards.balance", language: .en, params: ["points": "1"]), "1 point")
    }
}

/// The rules exported from `Shared/`.
final class ReferenceDataTests: XCTestCase {
    let reference = ReferenceData.shared

    func testHasTheDepartmentsInTheirOrder() {
        XCTAssertEqual(reference.departments.first?.slug, "electronics")
        XCTAssertEqual(reference.departments.count, 13)
        // The portal keeps all thirteen; the shop shows twelve, Grocery
        // waiting for NetLet Groceries on the owner's word.
        XCTAssertEqual(reference.shopDepartments.count, 12)
        XCTAssertFalse(reference.shopDepartments.contains { $0.slug == "grocery" })
        XCTAssertNil(reference.shopDepartment(slug: "grocery"))
        XCTAssertTrue(reference.hiddenFromShop("grocery"))
        XCTAssertFalse(reference.hiddenFromShop("electronics"))
        XCTAssertEqual(reference.department(named: "electronics")?.slug, "electronics")
        XCTAssertEqual(reference.department(named: "Pet Supplies")?.slug, "pet-supplies")
    }

    /// Every department has an SF Symbol of its own this iOS draws, for the
    /// tile of one whose pictures have not arrived, and a tint behind it.
    func testEveryDepartmentHasASymbolAndATint() {
        for department in reference.departments {
            XCTAssertNotNil(UIImage(systemName: department.symbol), department.slug)
            XCTAssertNotEqual(department.symbol, "square.grid.2x2", "\(department.slug) fell back to the grid")
            XCTAssertNotNil(department.tint, department.slug)
        }
        XCTAssertEqual(Set(reference.departments.map(\.symbol)).count, reference.departments.count)
    }

    /// Each department carries its subcategories by name, exported from `subcategories.ts`.
    func testEveryDepartmentHasItsSubcategories() {
        for department in reference.departments {
            XCTAssertGreaterThanOrEqual(department.subs.count, 4, department.slug)
        }
        let electronics = reference.department(slug: "electronics")
        XCTAssertEqual(electronics?.sub("phones")?.shown(.ar), "الهواتف")
        XCTAssertNil(electronics?.sub("shoes"))
        // The editor's "Type" row offers them, in Arabic on the Arabic page.
        let type = ListingRules.shared.attributeSchema["electronics"]?.first
        XCTAssertEqual(type?.key, "type")
        XCTAssertEqual(type?.shownOption("Mobile phones", .ar), "الهواتف")
        XCTAssertEqual(type?.shownOption("Feature phone", .ar), "Feature phone")
    }

    /// Every subcategory's row on the Categories tab has a picture this iOS
    /// draws, and no two in a department share one — the web's
    /// `SubcategoryIcon` record, held by the type there and by this here.
    func testEverySubcategoryHasAPictureThisIOSDraws() {
        for department in reference.departments {
            for entry in department.subs {
                XCTAssertNotNil(entry.icon, "\(department.slug)/\(entry.slug) has no icon")
                XCTAssertFalse(entry.symbolCandidates.isEmpty, "\(department.slug)/\(entry.slug): no SF Symbol for \(entry.icon ?? "nil")")
                XCTAssertNotNil(UIImage(systemName: entry.symbol), "\(department.slug)/\(entry.slug)")
                XCTAssertNotEqual(entry.symbol, "square.grid.2x2", "\(department.slug)/\(entry.slug) fell back to the grid")
            }
            XCTAssertEqual(Set(department.subs.compactMap(\.icon)).count, department.subs.count, department.slug)
        }
        XCTAssertNotNil(UIImage(systemName: "line.3.horizontal"), "View all's picture")
    }

    /// Every subcategory of a department whose subcategories' pictures have
    /// arrived has its own picture in the app — the files the owner sent,
    /// copied from the web by `pnpm ios:resources` — and the square the web's
    /// is; one whose pictures are still to come has none, and its rows draw
    /// their symbols. A department's tile art is there exactly when it is
    /// marked as having it.
    func testEverySubcategoryHasItsOwnPictureInTheApp() {
        var count = 0
        for department in reference.departments {
            if department.hasArt {
                XCTAssertNotNil(WebAssets.department(department.slug), "\(department.slug) has no tile art in the app")
            } else {
                XCTAssertNil(WebAssets.department(department.slug), "\(department.slug) has art in the app but is not marked as having it")
            }
            guard department.hasSubcategoryArt else {
                for entry in department.subs { XCTAssertNil(WebAssets.subcategory(department.slug, entry.slug), "\(department.slug)/\(entry.slug)") }
                continue
            }
            for entry in department.subs {
                let picture = WebAssets.subcategory(department.slug, entry.slug)
                XCTAssertNotNil(picture, "\(department.slug)/\(entry.slug) has no picture in the app")
                if let picture {
                    XCTAssertEqual(picture.size.width * picture.scale, 384, accuracy: 0.5, "\(department.slug)/\(entry.slug)")
                    XCTAssertEqual(picture.size.height * picture.scale, 384, accuracy: 0.5, "\(department.slug)/\(entry.slug)")
                }
                count += 1
            }
        }
        XCTAssertEqual(WebAssets.manifest.subcategories.count, count)
        XCTAssertNil(WebAssets.subcategory("electronics", "shoes"))
    }

    /// The tab bar draws the web's own icons: every tab in both forms, each
    /// path read whole and inside the 24 grid.
    func testTheTabBarDrawsTheWebsIcons() throws {
        let file = try XCTUnwrap(TabIcon.file, "tabIcons.json is in the bundle")
        XCTAssertEqual(Set(file.icons.keys), Set(TabIcon.allCases.map(\.rawValue)))
        for icon in TabIcon.allCases {
            let drawing = try XCTUnwrap(file.icons[icon.rawValue])
            for paths in [drawing.outline, drawing.filled] {
                XCTAssertFalse(paths.isEmpty, icon.rawValue)
                for path in paths {
                    let box = TabIcon.cgPath(path.d).boundingBoxOfPath
                    XCTAssertGreaterThan(box.width + box.height, 0, "\(icon.rawValue): \(path.d)")
                    XCTAssertTrue(CGRect(x: 0, y: 0, width: 24, height: 24).contains(box), "\(icon.rawValue) leaves the grid: \(box)")
                }
            }
            let image = TabIcon.render(drawing.filled, stroke: file.strokeWidth)
            XCTAssertEqual(image.size, CGSize(width: TabIcon.side, height: TabIcon.side))
            XCTAssertEqual(image.renderingMode, .alwaysTemplate)
        }
        // Deals is the one with colours of its own: an original image the
        // tint leaves red, drawn larger than the rest.
        let deals = try XCTUnwrap(file.icons["deals"])
        let colors = try XCTUnwrap(deals.color, "Deals has its own red")
        XCTAssertNotNil(TabIcon.color(colors.ink))
        XCTAssertNotNil(TabIcon.color(colors.deep))
        let red = TabIcon.render(deals.filled, stroke: deals.stroke ?? file.strokeWidth, side: CGFloat(deals.size ?? 0), colors: colors)
        XCTAssertEqual(red.renderingMode, .alwaysOriginal)
        XCTAssertGreaterThan(red.size.width, TabIcon.side)
        XCTAssertNil(TabIcon.color("red"))
        // A circle's four quarters come back round: its box is its diameter.
        let ring = TabIcon.cgPath("M12 4 C14.209 4 16 5.791 16 8 C16 10.209 14.209 12 12 12 C9.791 12 8 10.209 8 8 C8 5.791 9.791 4 12 4 Z").boundingBoxOfPath
        XCTAssertEqual(ring.width, 8, accuracy: 0.01)
        XCTAssertEqual(ring.minY, 4, accuracy: 0.01)
    }

    func testKnowsEveryGovernorateAndItsAreas() {
        XCTAssertEqual(reference.governorates.count, 6)
        XCTAssertEqual(reference.governorate(ofArea: "Salmiya"), "hawalli")
        XCTAssertEqual(reference.requiredParts, ["area", "block", "street", "building"])
    }

    func testCarriesTheServersLimits() {
        XCTAssertEqual(reference.rules.sessionCookie, "app_session_id")
        XCTAssertEqual(reference.rules.listing.warrantyRequiredDepartments, ["electronics"])
        XCTAssertGreaterThan(reference.rules.media.maxUploadBytes, 0)
    }
}

final class ValidationTests: XCTestCase {
    func testEmail() {
        XCTAssertEqual(Validation.emailProblem(""), "auth.emailRequired")
        XCTAssertEqual(Validation.emailProblem("noura@"), "auth.emailInvalid")
        XCTAssertEqual(Validation.emailProblem("noura@shop"), "auth.emailInvalid")
        XCTAssertNil(Validation.emailProblem(" noura@shop.test "))
    }

    func testANewPasswordNeedsTenCharacters() {
        XCTAssertEqual(Validation.newPasswordProblem("short"), "auth.passwordNeedsRules")
        XCTAssertEqual(Validation.newPasswordProblem("Password123!"), "auth.passwordNeedsRules")
        XCTAssertEqual(Validation.newPasswordProblem(""), "auth.passwordRequired")
        XCTAssertNil(Validation.newPasswordProblem("long enough phrase"))
    }

    /// The new password typed again — `passwordAgainProblem`, on its test's cases.
    func testTheNewPasswordIsTypedTwice() {
        XCTAssertEqual(Validation.passwordAgainProblem("correct horse", again: ""), "auth.passwordAgainRequired")
        XCTAssertEqual(Validation.passwordAgainProblem("correct horse", again: "correct horse "), "auth.passwordsDiffer")
        XCTAssertEqual(Validation.passwordAgainProblem("correct horse", again: "Correct horse"), "auth.passwordsDiffer")
        XCTAssertNil(Validation.passwordAgainProblem("correct horse", again: "correct horse"))
    }

    /// The meter is `Shared/auth/passwordStrength.ts` in Swift, held to its
    /// own test's cases, with the common shapes read from the exported rules.
    func testThePasswordMeterAgreesWithTheWeb() {
        XCTAssertFalse(ReferenceData.shared.rules.commonPasswordList.isEmpty)
        let empty = Validation.checkPassword("")
        XCTAssertEqual(empty.score, 0)
        XCTAssertFalse(empty.acceptable)
        XCTAssertEqual(empty.unmet, ["length", "case", "number", "symbol"])

        XCTAssertTrue(Validation.checkPassword("Aa1!Aa1").unmet.contains("length"))
        XCTAssertFalse(Validation.checkPassword("Aa1!Aa1!").unmet.contains("length"))

        let passphrase = Validation.checkPassword("correct horse battery staple")
        XCTAssertGreaterThanOrEqual(passphrase.score, Validation.checkPassword("Xk9#mQ2$vZ").score)
        XCTAssertTrue(passphrase.acceptable)

        let common = Validation.checkPassword("Password123!")
        XCTAssertTrue(common.unmet.contains("notCommon"))
        XCTAssertLessThanOrEqual(common.score, 1)
        XCTAssertFalse(common.acceptable)

        XCTAssertTrue(Validation.checkPassword("correct horse password staple").acceptable)
        XCTAssertTrue(Validation.checkPassword("my-kuwait-harbour-walk").acceptable)
        XCTAssertTrue(Validation.checkPassword("passw0rd").unmet.contains("notCommon"))
        XCTAssertTrue(Validation.checkPassword("qwerty_1").unmet.contains("notCommon"))
        XCTAssertTrue(Validation.checkPassword("aaaaaaaaaaaa").unmet.contains("notCommon"))
        XCTAssertTrue(Validation.checkPassword("1234567890123").unmet.contains("notCommon"))

        let lower = Validation.checkPassword("lowercaseonly")
        XCTAssertEqual(lower.unmet, ["case", "number", "symbol"])
        XCTAssertTrue(lower.acceptable)

        XCTAssertEqual(Validation.checkPassword("sho1!Ab").band, .weak)
        XCTAssertEqual(Validation.checkPassword("ReasonablePassphrase1!").band, .strong)
        for candidate in ["", "a", "aB1!", String(repeating: "x", count: 200)] {
            XCTAssertTrue((0...4).contains(Validation.checkPassword(candidate).score))
        }
    }

    func testFoldsArabicIndicDigitsInACode() {
        XCTAssertEqual(Validation.normaliseCode("١٢٣ ٤٥٦"), "123456")
    }

    func testReadsAKuwaitiNumberTheWayPeopleTypeOne() {
        XCTAssertEqual(PhoneNumber.normalise("5000 0000"), "+96550000000")
        XCTAssertEqual(PhoneNumber.normalise("+965 5000 0000"), "+96550000000")
        XCTAssertEqual(PhoneNumber.normalise("00965 50000000"), "+96550000000")
        XCTAssertEqual(PhoneNumber.normalise("٥٠٠٠٠٠٠٠"), "+96550000000")
        XCTAssertNil(PhoneNumber.normalise("1234"))
    }

    /// `giftLookup`'s own cases in `wishlist.test.ts`.
    func testTheGiftLookupReadsANumberFirstThenAName() {
        XCTAssertEqual(GiftLookup.read("5012 3456"), .phone("+96550123456"))
        XCTAssertEqual(GiftLookup.read("٥٠١٢٣٤٥٦"), .phone("+96550123456"))
        XCTAssertEqual(GiftLookup.read("  Noura   Al-Sabah "), .name("Noura Al-Sabah"))
        XCTAssertEqual(GiftLookup.read("نورة"), .name("نورة"))
        XCTAssertEqual(GiftLookup.read("Noura2024"), .name("Noura2024"))
        XCTAssertNil(GiftLookup.read("N"))
        XCTAssertNil(GiftLookup.read("1234"))
        XCTAssertNil(GiftLookup.read("--"))
        XCTAssertNil(GiftLookup.read(String(repeating: "a", count: GiftLookup.nameMax + 1)))
    }

    func testAListingAsksForWhatTheServerRefuses() {
        let rules = ReferenceData.shared.rules.listing
        var draft = Validation.ListingDraft()
        var problems = Validation.listingProblems(draft, departmentSlug: "electronics", rules: rules)
        XCTAssertEqual(problems[.title], "admin.newTitleRequired")
        XCTAssertEqual(problems[.titleAr], "admin.newTitleArRequired")
        XCTAssertEqual(problems[.price], "admin.newPriceRequired")
        XCTAssertEqual(problems[.warranty], "admin.newWarrantyRequired")

        draft = Validation.ListingDraft(title: "Lamp", titleAr: "مصباح", price: "0", stock: "x", description: "", warranty: "")
        problems = Validation.listingProblems(draft, departmentSlug: "home-and-kitchen", rules: rules)
        XCTAssertEqual(problems[.price], "admin.newPricePositive")
        XCTAssertEqual(problems[.stock], "admin.newStockShape")
        XCTAssertNil(problems[.warranty])

        draft.price = "12.5005"
        XCTAssertEqual(Validation.listingProblems(draft, departmentSlug: nil, rules: rules)[.price], "admin.newPriceShape")
        draft.price = "12.500"
        draft.stock = "4"
        XCTAssertTrue(Validation.listingProblems(draft, departmentSlug: nil, rules: rules).isEmpty)

        draft.compareAtPrice = "12.500"
        XCTAssertEqual(Validation.listingProblems(draft, departmentSlug: nil, rules: rules)[.compareAtPrice], "admin.newWasHigher",
                       "a was-price no higher than the price is not a saving")
        draft.compareAtPrice = "15"
        XCTAssertNil(Validation.listingProblems(draft, departmentSlug: nil, rules: rules)[.compareAtPrice])
        draft.sku = String(repeating: "A", count: rules.maxSku + 1)
        XCTAssertEqual(Validation.listingProblems(draft, departmentSlug: nil, rules: rules)[.sku], "admin.newTooLong")
        XCTAssertEqual(Validation.ListingField.allCases.first, .title, "a refusal is pointed at the form's first box first")
        XCTAssertEqual(SearchPreview.handle("Brass Lamp — 40cm!"), "brass-lamp-40cm", "the address a draft's name makes")
        XCTAssertEqual(SearchPreview.text("- Warm light\n- Brass", limit: 160), "Warm light · Brass")
    }

    func testASavedAddressSaysTheFirstThingMissing() {
        let required = ReferenceData.shared.requiredParts
        func address(_ parts: AddressParts?, line: String? = nil) -> SavedAddress {
            SavedAddress(id: 1, label: "Home", contactName: nil, contactPhone: nil, governorate: "hawalli", addressLine: line, addressNotes: nil, parts: parts)
        }
        XCTAssertEqual(Validation.savedAddressProblem(address(nil), phone: "", requiredParts: required), "checkout.needAddress")
        XCTAssertEqual(Validation.savedAddressProblem(address(AddressParts(area: "Salmiya", block: "4")), phone: "", requiredParts: required), "address.needsParts")
        var parts = AddressParts(area: "Salmiya", block: "4", street: "12", building: "15", paciNumber: "123")
        XCTAssertEqual(Validation.savedAddressProblem(address(parts), phone: "", requiredParts: required), "address.badPaci")
        parts.paciNumber = "١٢٣٤٥٦٧٨"
        XCTAssertEqual(Validation.savedAddressProblem(address(parts), phone: "", requiredParts: required), "checkout.needPhone")
        XCTAssertEqual(Validation.savedAddressProblem(address(parts), phone: "123", requiredParts: required), "checkout.badPhone")
        XCTAssertNil(Validation.savedAddressProblem(address(parts), phone: "50000000", requiredParts: required))
        XCTAssertNil(Validation.savedAddressProblem(address(nil, line: "Block 4, Street 12, House 15"), phone: "50000000", requiredParts: required),
                     "an address kept as a line before the parts existed is still a door")
    }
}

final class DescriptionAndSortTests: XCTestCase {
    func testReadsListsAndParagraphsTheWayTheWebDoes() {
        let blocks = DescriptionBlock.parse("A lamp.\nWarm light.\n\n- Brass\n• Dimmable\n\nFor the bedside.")
        XCTAssertEqual(blocks, [.paragraph("A lamp. Warm light."), .list(["Brass", "Dimmable"]), .paragraph("For the bedside.")])
    }

    func testSortingByPriceKeepsTiesInTheServersOrder() async throws {
        let products = try await Fixtures.products()
        let low = ProductSort.priceLow.apply(to: products)
        let prices = low.compactMap { $0.leadVariant?.price.fils }
        XCTAssertEqual(prices, prices.sorted())
        XCTAssertEqual(ProductSort.relevance.apply(to: products).map(\.id), products.map(\.id))
    }
}

final class TillTests: XCTestCase {
    private func money(_ text: String) -> Money { Money(amount: text)! }

    func testEachReductionIsCappedAtWhatIsStillOwed() {
        // The web's `settle`: code, then points, then the card, none below zero.
        let bill = Till.settle(goods: money("20.000"), delivery: money("1.500"), discount: money("5.000"), points: money("30.000"), giftCard: money("4.000"))
        XCTAssertEqual(bill.discount, money("5.000"))
        XCTAssertEqual(bill.points, money("16.500"), "points pay at most what the code left")
        XCTAssertEqual(bill.giftCard, .zero)
        XCTAssertEqual(bill.payable, .zero)
        let card = Till.settle(goods: money("10.000"), delivery: .zero, giftCard: money("3.250"))
        XCTAssertEqual(card.payable, money("6.750"))
    }

    func testPointsAreADiscountNotADeposit() {
        XCTAssertEqual(Till.pointsSpendable(500, on: money("0.200")), 200)
        XCTAssertEqual(Till.pointsSpendable(150, on: money("10.000")), 150)
        XCTAssertEqual(Till.pointsSpendable(-5, on: money("10.000")), 0)
        XCTAssertEqual(Till.spendValue(150), money("0.150"))
        XCTAssertEqual(Till.giftCardPayment(remaining: money("2.000"), owed: money("5.000")), money("2.000"))
        XCTAssertEqual(Till.giftCardPayment(remaining: money("9.000"), owed: money("5.000")), money("5.000"))
    }

    /// The cart's two boxes (`useSavingsBill`): a discount and a card on one
    /// bag, the code first and the card paying what is left; a quote of the
    /// wrong kind, or a refused one, takes nothing off.
    func testADiscountAndAGiftCardComeOffOneBag() async throws {
        let cart = try await Fixtures.cart()
        let off = API.VoucherQuote(ok: true, kind: "discount", amount: money("1.000"), remaining: nil, reason: nil)
        let card = API.VoucherQuote(ok: true, kind: "gift", amount: nil, remaining: money("500.000"), reason: nil)
        let bill = Till.bill(for: cart, discount: off, gift: card, balance: 0, usePoints: false)
        XCTAssertEqual(bill.discount, money("1.000"))
        XCTAssertEqual(bill.giftCard, cart.total - money("1.000"), "the card pays what the code left")
        XCTAssertEqual(bill.payable, .zero)
        XCTAssertTrue(bill.reduced)
        let swapped = Till.bill(for: cart, discount: card, gift: off, balance: 0, usePoints: false)
        XCTAssertEqual(swapped.payable, cart.total, "each box takes only its own kind")
        XCTAssertFalse(swapped.reduced)
        let refused = API.VoucherQuote(ok: false, kind: nil, amount: nil, remaining: nil, reason: "voucher.expired")
        XCTAssertEqual(Till.bill(for: cart, discount: refused, gift: nil, balance: 0, usePoints: false).payable, cart.total)
        XCTAssertEqual(SavingsModel.normalise(" welcome-10 "), "WELCOME10")
    }
}

/// The web's `chatText.test.ts`, the parts the app draws from.
final class ChatTextTests: XCTestCase {
    func testAnAnswerSplitsIntoWordsSearchesAndQuestions() {
        let answer = "Here are some kettles.\n[[search: electric kettle]]\n[[ask: Which one boils fastest?]]"
        XCTAssertEqual(ChatText.pieces(answer), [.text("Here are some kettles."), .search("electric kettle"), .ask("Which one boils fastest?")])
    }

    func testAHalfWrittenMarkerIsHeldBackWhileItStreams() {
        XCTAssertEqual(ChatText.pieces("Try these [[sea", streaming: true), [.text("Try these")])
    }

    func testASuggestionCarryingContactDetailsIsDropped() {
        XCTAssertEqual(ChatText.pieces("[[search: call 99887766]]"), [])
        XCTAssertEqual(ChatText.pieces("[[search: kettle]] [[search: Kettle]]"), [.search("kettle")], "the same search twice is one")
    }

    func testTheRowOffersStartersThenFollowUpsThenWhatIsLeft() {
        let starters = ["How can I pay?", "How do returns work?"]
        XCTAssertEqual(ChatText.nextQuestions([], starters: starters).questions, starters)
        let asked = ChatText.Turn(fromShopper: true, text: "How can I pay?", state: "done")
        XCTAssertEqual(ChatText.nextQuestions([asked], starters: starters).questions, [], "nothing while an answer is coming")
        let answered = ChatText.Turn(fromShopper: false, text: "Cash at the door.\n[[ask: Can I pay by card?]]", state: "done")
        let offer = ChatText.nextQuestions([asked, answered], starters: starters)
        XCTAssertEqual(offer.questions, ["Can I pay by card?"])
        XCTAssertTrue(offer.followUps)
        let plain = ChatText.Turn(fromShopper: false, text: "Cash at the door.", state: "done")
        XCTAssertEqual(ChatText.nextQuestions([asked, plain], starters: starters).questions, ["How do returns work?"], "the starters not yet asked")
    }

    func testTheStreamIsReadLineByLine() {
        XCTAssertEqual(ChatEvent.parse(#"data: {"type":"delta","text":"Hi"}"#), .delta("Hi"))
        XCTAssertEqual(ChatEvent.parse(#"data: {"type":"done","finish":"blocked"}"#), .done(finish: "blocked"))
        XCTAssertEqual(ChatEvent.parse(#"data: {"type":"error","code":"rate_limited"}"#), .failed(code: "rate_limited"))
        XCTAssertNil(ChatEvent.parse(": keep-alive"))
        XCTAssertNil(ChatEvent.parse(#"data: {"type":"done","finish":"whatever"}"#))
        XCTAssertEqual(GatewayRefusal(code: "rate_limited").messageKey, "ai.error.tooMany")
        XCTAssertEqual(GatewayRefusal(code: "anything").messageKey, "ai.error.unavailable")
    }

    func testTheWelcomeGreetsByThePartOfTheDayAndTheFirstName() {
        let parts = [0, 4, 5, 11, 12, 16, 17, 23].map { ChatText.partOfDay(hour: $0) }
        XCTAssertEqual(parts, ["evening", "evening", "morning", "morning", "afternoon", "afternoon", "evening", "evening"])
        XCTAssertEqual(ChatText.greetingName("Noura Al-Sabah"), "Noura")
        XCTAssertEqual(ChatText.greetingName("  نورة الصباح "), "نورة")
        XCTAssertNil(ChatText.greetingName(nil))
        XCTAssertNil(ChatText.greetingName("   "))
        XCTAssertNil(ChatText.greetingName("noura@example.com"), "an address typed as a name is not a name")
        XCTAssertNil(ChatText.greetingName(String(repeating: "x", count: 41)))
    }

    func testAnAnswerIsReadAloudWithoutItsMarkersOrBullets() {
        let answer = "Two good options:\n- Wireless earbuds\n- A speaker\n\n[[search: wireless earbuds]]\n[[ask: Are they waterproof?]]"
        XCTAssertEqual(ChatText.spokenAnswer(answer), "Two good options:\nWireless earbuds\nA speaker")
        XCTAssertEqual(ChatText.spokenAnswer("[[search: lamps]]"), "")
    }

    func testADraftWithContactDetailsDoesNotGo() {
        XCTAssertEqual(ChatModel.draftProblem("   "), "empty")
        XCTAssertEqual(ChatModel.draftProblem("my number is 99887766"), "contact_details")
        XCTAssertNil(ChatModel.draftProblem("Is it dishwasher safe?"))
        XCTAssertEqual(ChatModel.draftProblem(String(repeating: "a", count: 1001)), "too_large")
    }
}

/// The product photos' arithmetic, held to the web's `gallery.ts` and the
/// numbers `ZoomViewer` zooms by.
final class GalleryRulesTests: XCTestCase {
    func testStepsRoundTheEndBothWays() {
        XCTAssertEqual(GalleryRules.step(0, by: 1, count: 3), 1)
        XCTAssertEqual(GalleryRules.step(2, by: 1, count: 3), 0)
        XCTAssertEqual(GalleryRules.step(0, by: -1, count: 3), 2)
        XCTAssertEqual(GalleryRules.step(4, by: 1, count: 1), 0, "one photo goes nowhere")
    }

    func testTheRailDrawsFourAndCountsTheRestOnce() {
        XCTAssertEqual(GalleryRules.rail(count: 3).shown, 3)
        XCTAssertEqual(GalleryRules.rail(count: 3).more, 0)
        XCTAssertEqual(GalleryRules.rail(count: 4).more, 0)
        XCTAssertEqual(GalleryRules.rail(count: 7).shown, 4)
        XCTAssertEqual(GalleryRules.rail(count: 7).more, 3)
    }

    func testTheButtonsZoomAsTheWebDoes() {
        XCTAssertEqual(GalleryRules.zoomedIn(from: 1), 2.5, "in from the photo's own size is a double tap's")
        XCTAssertEqual(GalleryRules.zoomedIn(from: 2.5), 3)
        XCTAssertEqual(GalleryRules.zoomedIn(from: 3.8), 4, "never past the most")
        XCTAssertEqual(GalleryRules.zoomedOut(from: 2.5), 2)
        XCTAssertEqual(GalleryRules.zoomedOut(from: 1.2), 1, "never under the photo's own size")
    }

    func testADoubleTapKeepsTheSpotUnderTheFinger() {
        let rect = GalleryRules.zoomRect(around: CGPoint(x: 100, y: 200), scale: 2.5, viewport: CGSize(width: 400, height: 800))
        XCTAssertEqual(rect.width, 160)
        XCTAssertEqual(rect.height, 320)
        XCTAssertEqual(rect.midX, 100)
        XCTAssertEqual(rect.midY, 200)
    }

    func testAPhotoFitsWholeAndAsLargeAsItCan() {
        XCTAssertEqual(GalleryRules.fitted(CGSize(width: 1000, height: 500), in: CGSize(width: 400, height: 800)), CGSize(width: 400, height: 200))
        XCTAssertEqual(GalleryRules.fitted(CGSize(width: 300, height: 600), in: CGSize(width: 400, height: 400)), CGSize(width: 200, height: 400))
    }

    func testAColourShowsItsPhotoByWholeWordAndNeverAVideo() {
        let gallery = [
            ProductMedia(kind: "image", url: "/a.webp", altText: "Smart watch, front", posterUrl: nil),
            ProductMedia(kind: "video", url: "/b.mp4", altText: "Black strap close up", posterUrl: nil),
            ProductMedia(kind: "image", url: "/c.webp", altText: "Smart watch in black", posterUrl: nil),
            ProductMedia(kind: "image", url: "/d.webp", altText: "ساعة باللون الأسود", posterUrl: nil),
        ]
        XCTAssertEqual(GalleryRules.photoIndex(naming: "Black", in: gallery), 2, "the video names it first and is skipped")
        XCTAssertNil(GalleryRules.photoIndex(naming: "S", in: gallery), "a size is not a letter inside a word")
        XCTAssertEqual(GalleryRules.photoIndex(naming: "أسود", in: gallery), 3, "the article comes off")
    }
}

/// The shop's search rule, ported from `Shared/commerce/search.ts` and held
/// to the same cases its own tests use.
final class SearchRankTests: XCTestCase {
    /// The term as the server takes it, on `browse.test.ts`'s cases
    /// (`cleanSearchTerm`): a pasted link over the server's 120 characters was
    /// refused whole, and the results page said it could not be loaded.
    func testATermIsCutToWhatTheServerTakes() {
        let link = "https://www.example.com/dp/B0CXXXXXXX/ref=sr_1_1_sspa?crid=2ABCDEFGHIJKL&keywords=lamp&qid=1700000000&sprefix=lamp%2Caps%2C200"
        XCTAssertGreaterThan(link.utf16.count, 120)
        let term = SearchRank.clean(link)
        XCTAssertEqual(term.utf16.count, 120)
        XCTAssertTrue(link.hasPrefix(term))
        XCTAssertEqual(SearchRank.clean("  desk lamp "), "desk lamp")
        // A control character reads as a space; the API refuses one whole.
        XCTAssertEqual(SearchRank.clean("\u{0}"), "")
        XCTAssertEqual(SearchRank.clean("desk\u{0}lamp\n"), "desk lamp")
        // Never through a character.
        let faces = SearchRank.clean(String(repeating: "😀", count: 100))
        XCTAssertLessThanOrEqual(faces.utf16.count, 120)
        XCTAssertFalse(faces.isEmpty)
        XCTAssertTrue(faces.allSatisfy { $0 == "😀" })
        // The request carries the cleaned term, whoever builds it.
        XCTAssertEqual(API.Search(q: link, locale: "en").q, term)
    }

    /// A page's own search, on `search.test.ts`'s cases (`textsMatch`).
    func testAPagesOwnSearchMatchesAsTheShopsSearchDoes() {
        XCTAssertTrue(SearchRank.textsMatch(["Mobile phones", "الهواتف"], "phone"))
        XCTAssertTrue(SearchRank.textsMatch(["Mobile phones"], "mob pho"))
        XCTAssertTrue(SearchRank.textsMatch(["Wallet", "NetLet points"], "points wallet"))
        XCTAssertFalse(SearchRank.textsMatch(["Mobile phones"], "phone case"))
        XCTAssertTrue(SearchRank.textsMatch(["Sofa"], "قنفة"))
        XCTAssertTrue(SearchRank.textsMatch(["ساعة ذكية"], "الساعات"))
        XCTAssertTrue(SearchRank.textsMatch(["ساعة ذكية"], "ساعه"))
        XCTAssertTrue(SearchRank.textsMatch([nil, "Smart watch", nil], "watches"))
        XCTAssertTrue(SearchRank.textsMatch(["إلكترونيات"], "الكترونيات"))
        XCTAssertTrue(SearchRank.textsMatch(["Anything"], "   "))
        XCTAssertFalse(SearchRank.textsMatch([], "phone"))
    }

    /// The Profile tab's search is `accountPlacesMatching` on its own cases
    /// (`accountSearch.test.ts`), over the list exported in `rules.json`.
    func testTheAccountsOwnSearchFindsWhatTheWebsiteFinds() throws {
        let places = try XCTUnwrap(ReferenceData.shared.rules.accountRules.accountPlaces)
        XCTAssertFalse(places.isEmpty)
        func ids(_ term: String, _ has: (String) -> Bool = { _ in true }) -> [String] {
            AccountSearch.matching(term, in: places, has: has).map(\.id)
        }
        XCTAssertEqual(ids("password"), ["password", "profile"])
        XCTAssertEqual(ids("كلمة المرور").first, "password")
        XCTAssertEqual(ids("birthday"), ["about"])
        XCTAssertEqual(ids("wallet"), ["wallet", "points"])
        XCTAssertEqual(ids("payment methods").first, "cards")
        XCTAssertTrue(ids("saved cards").contains("cards"))
        XCTAssertTrue(ids("track").contains("orders"))
        // The returns are "Returns and refunds" since the owner's "add return/refund up".
        XCTAssertTrue(ids("refund").contains("returns"))
        // The reviews left the search with the filter page ("cancel review").
        XCTAssertEqual(ids("reviews"), [])
        XCTAssertEqual(ids("price requests"), ["offers"])
        XCTAssertEqual(ids("price requests") { $0 != "offers" }, [])
        XCTAssertEqual(Set(places.map(\.id)).count, places.count)
        for place in places {
            for key in [place.label] + [place.within].compactMap({ $0 }) + place.words {
                XCTAssertTrue(Phrasebook.shared.has(key), key)
            }
        }
    }

    /// A subcategory is found by the words its products are called by, which
    /// travel with it in `departments.json` (the Categories tab's own search).
    func testASubcategoryIsFoundByWhatItsProductsAreCalled() throws {
        let electronics = try XCTUnwrap(ReferenceData.shared.departments.first { $0.slug == "electronics" })
        let wearables = try XCTUnwrap(electronics.sub("wearables"))
        XCTAssertFalse((wearables.words ?? []).isEmpty)
        XCTAssertTrue(SearchRank.textsMatch([wearables.name, wearables.nameAr] + (wearables.words ?? []), "smartwatch"))
        XCTAssertTrue(SearchRank.textsMatch([wearables.name, wearables.nameAr] + (wearables.words ?? []), "ساعة"))
        XCTAssertFalse(SearchRank.textsMatch([wearables.name, wearables.nameAr] + (wearables.words ?? []), "sofa"))
    }

    func testFoldsWhatKeyboardsAndSpellersDisagreeOn() {
        XCTAssertEqual(SearchRank.fold("أإآٱ"), "اااا")
        XCTAssertEqual(SearchRank.fold("ساعة"), "ساعه")
        XCTAssertEqual(SearchRank.fold("مستشفى"), "مستشفي")
        XCTAssertEqual(SearchRank.fold("مُكيّف"), "مكيف")
        XCTAssertEqual(SearchRank.fold("مـــكيف"), "مكيف")
        XCTAssertEqual(SearchRank.fold("S٢٦ ۱۲"), "s26 12")
    }

    func testTakesOffTheArticleAndThePlural() {
        XCTAssertEqual(SearchRank.words("الساعة"), ["ساعه"])
        XCTAssertEqual(SearchRank.words("والهواتف للبيع"), ["هواتف", "بيع"])
        XCTAssertEqual(SearchRank.stem("ساعات"), "ساع")
        XCTAssertEqual(SearchRank.stem("ال"), "ال")
        XCTAssertEqual(SearchRank.words("watches batteries battery cookies cookie phones glasses"), ["watch", "batteri", "batteri", "cooki", "cooki", "phon", "glass"])
        XCTAssertEqual(SearchRank.words("bus 65W S26"), ["bus", "65w", "s26"])
    }

    func testFindsAProductWhicheverWayItIsSpelt() {
        let watch = SearchRank.Doc(title: "ساعة ذكية", department: "Electronics")
        for term in ["ساعه", "الساعة", "ساعات", "الساعات"] {
            XCTAssertGreaterThan(SearchRank.score(watch, SearchRank.queryWords(term)), 0, term)
        }
        XCTAssertGreaterThan(SearchRank.score(SearchRank.Doc(title: "Three-seat sofas"), SearchRank.queryWords("sofa")), 0)
    }

    func testFindsTheSellersWordThroughASynonym() {
        let phone = SearchRank.Doc(title: "Galaxy phone")
        XCTAssertGreaterThan(SearchRank.score(phone, SearchRank.queryWords("جوال")), 0)
        XCTAssertGreaterThan(SearchRank.score(phone, SearchRank.queryWords("mobile")), 0)
        XCTAssertGreaterThan(SearchRank.score(SearchRank.Doc(title: "Basmati rice 5kg"), SearchRank.queryWords("عيش")), 0)
        XCTAssertEqual(SearchRank.queryWords("ph").first?.synonyms, [], "a fragment is never expanded")
    }

    func testRanksTheWordTypedAboveASynonymAndNeedsEveryWord() {
        let words = SearchRank.queryWords("mobile holder")
        XCTAssertGreaterThan(SearchRank.score(SearchRank.Doc(title: "Mobile holder"), words), SearchRank.score(SearchRank.Doc(title: "Phone holder"), words))
        XCTAssertEqual(SearchRank.score(SearchRank.Doc(title: "Mobile case"), words), 0, "every word, somewhere")
        let title = SearchRank.Doc(title: "Brass lamp")
        let described = SearchRank.Doc(title: "Desk light", description: "A brass lamp for reading")
        XCTAssertGreaterThan(SearchRank.score(title, SearchRank.queryWords("lamp")), SearchRank.score(described, SearchRank.queryWords("lamp")))
    }
}

/// The approved round's rules (A–H), each the Swift twin of a shared function,
/// held to that function's own cases.
final class ApprovedRoundRuleTests: XCTestCase {
    /// `referralCodeFor`: the values `Shared/commerce/referral.ts` gives.
    func testAReferralCodeIsTheWebsOwn() {
        XCTAssertEqual([1, 31, 900, 123_456].map(ReferralCode.code(for:)), ["NLAAAB", "NLAABB", "NLABAA", "NLEVFG"])
        XCTAssertEqual(ReferralCode.productPath(handle: "brass lamp", code: ReferralCode.code(for: 31)), "/products/brass%20lamp?ref=NLAABB")
        XCTAssertEqual(ReferralCode.productPath(handle: "lamp", code: nil), "/products/lamp")
        XCTAssertEqual(ReferralCode.productPath(handle: "lamp", code: ""), "/products/lamp", "no code is no ref")
    }

    /// `proposalFigureProblem`: one figure, a percentage or an amount.
    func testAProposalIsOneFigure() {
        XCTAssertNil(ProposalRules.problem(percent: "8", fixed: nil))
        XCTAssertNil(ProposalRules.problem(percent: nil, fixed: "0.500"))
        XCTAssertEqual(ProposalRules.problem(percent: "8", fixed: "1"), "commission.oneFigure")
        XCTAssertEqual(ProposalRules.problem(percent: " ", fixed: nil), "commission.oneFigure")
        XCTAssertEqual(ProposalRules.problem(percent: "101", fixed: nil), "commission.badPercent")
        XCTAssertEqual(ProposalRules.problem(percent: "8.123", fixed: nil), "commission.badPercent")
        XCTAssertEqual(ProposalRules.problem(percent: nil, fixed: "1.2345"), "commission.badFixed")
    }

    /// `storeAffiliateRate`: above nothing, at most the ceiling, two decimals.
    func testAStoresAffiliateRate() {
        XCTAssertEqual(AffiliateRules.storeRate("5", ceiling: 20), "5.00")
        XCTAssertEqual(AffiliateRules.storeRate("12.5", ceiling: 20), "12.50")
        XCTAssertNil(AffiliateRules.storeRate("0", ceiling: 20))
        XCTAssertNil(AffiliateRules.storeRate("21", ceiling: 20))
        XCTAssertNil(AffiliateRules.storeRate("5.123", ceiling: 20))
    }

    /// `overallOf`: the parts' average, half up.
    func testADeliverysOverallIsItsPartsAverage() {
        XCTAssertEqual(DeliveryRatingParts.overall(speed: 3, condition: 5, conduct: 5), 4)
        XCTAssertEqual(DeliveryRatingParts.overall(speed: 4, condition: 5, conduct: 5), 5)
        XCTAssertEqual(DeliveryRatingParts.overall(speed: 1, condition: 1, conduct: 2), 1)
    }

    /// `warningReasonProblem`.
    func testAWarningNeedsAReason() {
        let rules = WarningRules()
        XCTAssertEqual(rules.reasonProblem("  "), "warnings.needsReason")
        XCTAssertEqual(rules.reasonProblem(String(repeating: "x", count: 401)), "warnings.tooLong")
        XCTAssertNil(rules.reasonProblem("Listed a counterfeit"))
        XCTAssertEqual(rules.suspendAt, 3)
        XCTAssertEqual(rules.days, 365)
    }

    /// `normaliseSetting`.
    func testASettingIsAPercentageInsideItsRange() {
        let setting = PlatformSetting(key: "referral.productPercent", value: "20.00", defaultValue: "20.00", min: 0, max: 50)
        XCTAssertEqual(setting.normalise("15"), "15.00")
        XCTAssertEqual(setting.normalise("12.5"), "12.50")
        XCTAssertNil(setting.normalise("51"))
        XCTAssertNil(setting.normalise("-1"))
        XCTAssertNil(setting.normalise("abc"))
    }

    /// One capability granted on its own (3.3.9) reaches that and nothing else.
    func testAGrantReachesOneThing() {
        let clerk = SellerIdentity(kind: "customer", userId: 9, vendorId: nil, role: nil, grants: ["vendor.setCommission"])
        XCTAssertTrue(clerk.inPortal)
        XCTAssertTrue(clerk.can("vendor.setCommission"))
        XCTAssertFalse(clerk.can("finance.view"))
        XCTAssertFalse(SellerIdentity(kind: "customer", userId: 9, vendorId: nil, role: nil).inPortal)
        XCTAssertEqual(PortalPage("/admin/commission"), .commission)
    }
}

/// "Your profile"'s rules — `Shared/commerce/profileDetails.ts`, on its own test's cases.
final class ProfileRulesTests: XCTestCase {
    func testADisplayNameIsOfferedBackAsAFirstWordAndTheRest() {
        XCTAssertEqual(ProfileDetails.split("Noura Al-Sabah").first, "Noura")
        XCTAssertEqual(ProfileDetails.split("Noura Al-Sabah").last, "Al-Sabah")
        XCTAssertEqual(ProfileDetails.split("  Mohammed  Abdullah Al-Mutairi ").last, "Abdullah Al-Mutairi")
        XCTAssertEqual(ProfileDetails.split("Fahad").last, "")
        XCTAssertEqual(ProfileDetails.split(nil).first, "")
    }

    func testBothNamesAreNeededAndEachIsShort() {
        XCTAssertEqual(Validation.nameProblem(first: "Noura", last: ""), "profile.nameRequired")
        XCTAssertEqual(Validation.nameProblem(first: " ", last: "Al-Sabah"), "profile.nameRequired")
        XCTAssertEqual(Validation.nameProblem(first: String(repeating: "N", count: 61), last: "Al-Sabah"), "profile.nameTooLong")
        XCTAssertNil(Validation.nameProblem(first: "Noura", last: "Al-Sabah"))
    }

    func testAPhoneIsReadAsTheWishlistNumberIs() {
        XCTAssertNil(Validation.profilePhoneProblem("٥٠١٢ ٣٤٥٦"))
        XCTAssertNil(Validation.profilePhoneProblem(""), "an empty box clears it")
        XCTAssertEqual(Validation.profilePhoneProblem("123"), "wishlist.phoneInvalid")
    }

    func testABirthdayIsARealDateNoLaterThanToday() {
        XCTAssertNil(Validation.birthdayProblem("1990-05-17", today: "2026-10-27"))
        XCTAssertNil(Validation.birthdayProblem("2026-10-27", today: "2026-10-27"))
        XCTAssertEqual(Validation.birthdayProblem("2026-10-28", today: "2026-10-27"), "profile.birthdayInvalid")
        XCTAssertEqual(Validation.birthdayProblem("1899-12-31", today: "2026-10-27"), "profile.birthdayInvalid")
        XCTAssertEqual(Validation.birthdayProblem("2023-02-29", today: "2026-10-27"), "profile.birthdayInvalid")
        XCTAssertNil(Validation.birthdayProblem("2024-02-29", today: "2026-10-27"))
        XCTAssertEqual(Validation.birthdayProblem("17/05/1990", today: "2026-10-27"), "profile.birthdayInvalid")
    }

    func testACountryHasAName() {
        XCTAssertNotNil(ReferenceData.shared.rules.profile, "the export reached the app, not the fallback")
        XCTAssertEqual(ReferenceData.shared.rules.profileRules.namePartMax, 60)
        XCTAssertEqual(CountryNames.name("KW", language: .en), "Kuwait")
        XCTAssertNotEqual(CountryNames.name("KW", language: .ar), "KW", "the phone names it in Arabic too")
    }
}

/// The bag by store — `lib/bagGroups.ts`, on its own test's cases.
final class BagGroupTests: XCTestCase {
    func testTheRecordedBagIsOneStoreWithItsOwnParcel() async throws {
        let cart = try await Fixtures.cart()
        let groups = try XCTUnwrap(BagGroup.groups(cart))
        XCTAssertEqual(groups.map(\.store.slug), ["gulf-grocers"])
        XCTAssertEqual(groups.first?.items.count, cart.items.count)
        XCTAssertEqual(groups.first?.delivery.count, 1, "the store's own parcel is beside its lines")
    }

    func testTheWayToFreeDeliveryIsTheServersOwnFigures() throws {
        let json = #"""
        {"vendorId":4,"vendorName":"Acme","vendorNameAr":null,"goods":{"amount":"6.500","currencyCode":"KWD"},"fee":{"amount":"1.000","currencyCode":"KWD"},"free":false,"toFree":{"amount":"3.500","currencyCode":"KWD"}}
        """#
        let line = try JSONDecoder().decode(CartDeliveryLine.self, from: Data(json.utf8))
        XCTAssertEqual(try XCTUnwrap(BagGroup.freeProgress(line)), 0.65, accuracy: 0.0001)
        let none = try JSONDecoder().decode(CartDeliveryLine.self, from: Data(json.replacingOccurrences(of: #""toFree":{"amount":"3.500","currencyCode":"KWD"}"#, with: #""toFree":null"#).utf8))
        XCTAssertNil(BagGroup.freeProgress(none))
    }
}

/// `affiliates.code`: a code for a member whose links earn, none for a
/// suspended one — who has still joined, and must not be offered "Join".
final class MemberCodeTests: XCTestCase {
    func testJoinedIsSaidApartFromTheCode() throws {
        let member = try JSONDecoder().decode(MemberCode.self, from: Data(#"{"code":"NLAAAC","joined":true}"#.utf8))
        XCTAssertEqual(member.code, "NLAAAC")
        XCTAssertTrue(member.joined)
        let suspended = try JSONDecoder().decode(MemberCode.self, from: Data(#"{"code":null,"joined":true}"#.utf8))
        XCTAssertNil(suspended.code)
        XCTAssertTrue(suspended.joined)
        let outside = try JSONDecoder().decode(MemberCode.self, from: Data(#"{"code":null,"joined":false}"#.utf8))
        XCTAssertFalse(outside.joined)
        // A server from before `joined` sent the code alone, and only to a member.
        XCTAssertTrue(try JSONDecoder().decode(MemberCode.self, from: Data(#"{"code":"NLAAAC"}"#.utf8)).joined)
    }
}

/// The web's `tabBarScroll.test.ts`, case for case.
final class TabBarScrollTests: XCTestCase {
    private let viewport: CGFloat = 800
    private let height: CGFloat = 5000

    /// Rests at the first position, then scrolls through the rest a frame at a time.
    private func scroll(_ positions: [CGFloat]) -> TabBarScroll {
        positions.dropFirst().reduce(TabBarScroll(y: positions[0])) { state, y in
            state.next(y: y, viewport: viewport, height: height)
        }
    }

    func testItStaysWhileTheScrollDownIsStillShort() {
        let start = TabBarScroll.topZone + 100
        XCTAssertFalse(scroll([start, start + 20, start + 40, start + TabBarScroll.tuckAfter - 1]).away)
    }

    func testItSlidesAwayOnceTheScrollDownHasGoneFarEnough() {
        let start = TabBarScroll.topZone + 100
        XCTAssertTrue(scroll([start, start + 30, start + TabBarScroll.tuckAfter]).away)
    }

    func testOnlyTheDistanceSinceTheDirectionTurnedCounts() {
        let start = TabBarScroll.topZone + 200
        XCTAssertFalse(scroll([start, start + 50, start + 45, start + 95]).away)
    }

    func testItComesBackOnAScrollUpAndNotOnABounce() {
        let start = TabBarScroll.topZone + 400
        let away = scroll([start, start + 200])
        XCTAssertTrue(away.away)
        XCTAssertTrue(away.next(y: start + 200 - (TabBarScroll.showAfter - 1), viewport: viewport, height: height).away)
        XCTAssertFalse(away.next(y: start + 200 - TabBarScroll.showAfter, viewport: viewport, height: height).away)
    }

    func testItStartsCountingAtTheEdgeOfTheTopZone() {
        let steps = (0..<20).map { CGFloat($0 * 8) }
        XCTAssertFalse(scroll(steps).away)
        XCTAssertTrue(scroll(steps + [TabBarScroll.topZone + TabBarScroll.tuckAfter]).away)
    }

    func testItIsAlwaysThereNearTheTop() {
        let away = scroll([TabBarScroll.topZone + 300, TabBarScroll.topZone + 600])
        XCTAssertTrue(away.away)
        XCTAssertFalse(away.next(y: TabBarScroll.topZone, viewport: viewport, height: height).away)
    }

    func testItIsThereAtTheFootOfThePage() {
        let away = scroll([1000, 1400])
        XCTAssertTrue(away.away)
        XCTAssertFalse(away.next(y: height - viewport, viewport: viewport, height: height).away)
    }

    func testAJumpLongerThanAScreenIsNotAScroll() {
        let state = scroll([TabBarScroll.topZone + 10, 3000])
        XCTAssertFalse(state.away)
        XCTAssertFalse(state.next(y: 3000 + TabBarScroll.tuckAfter - 1, viewport: viewport, height: height).away)
    }

    func testNothingChangesWhenNothingMoved() {
        let away = scroll([500, 700])
        XCTAssertEqual(away.next(y: 700, viewport: viewport, height: height), away)
    }
}

/// What the bag looks like the moment a button is pressed — the web's
/// `bagOps.test.ts`, on the recorded bag: one line of rice, 2 × 4.750, with
/// 0.750 delivery and the store's own code RICE10 taking 0.950 off the line.
final class BagOpsTests: XCTestCase {
    func testAPlusOnACardDrawsTheLineFromTheCardsOwnProduct() async throws {
        let products = try await Fixtures.products()
        let rice = try await Fixtures.cart()
        let dates = try XCTUnwrap(products.first { $0.handle == "medjool-dates" })
        let ghost = BagOps.ghostLine(dates, variantId: "144", quantity: 2)
        let bag = try XCTUnwrap(BagOps.apply(rice, .add(variantId: "144", quantity: 2, ghost: ghost)))
        XCTAssertEqual(bag.items.count, 2)
        XCTAssertEqual(bag.items.last?.lineId, "pending:144")
        XCTAssertEqual(bag.items.last?.lineTotal.fils, 12_500)
        XCTAssertEqual(bag.items.last?.vendor?.slug, "gulf-grocers", "drawn under its store before the server says")
        XCTAssertEqual(bag.itemCount, 4)
        XCTAssertEqual(bag.subtotal.fils, 22_000)
        XCTAssertEqual(bag.total.fils, 21_800, "the delivery and the line's code stay the server's last until it answers")
    }

    /// A product's own code (migration 0074): the line says what it takes off,
    /// what the shopper pays for it, and the till starts from the goods after it.
    func testALinesOwnCodeComesOffThatLineAndTheTill() async throws {
        let rice = try await Fixtures.cart()
        let line = try XCTUnwrap(rice.items.first)
        XCTAssertEqual(line.code?.code, "RICE10")
        XCTAssertEqual(line.code?.fundedBy, "store")
        XCTAssertEqual(line.finalTotal.fils, 8_550)
        XCTAssertEqual(rice.codeDiscount?.fils, 950)
        let bill = Till.bill(for: rice, discount: nil, gift: nil, balance: 0, usePoints: false)
        XCTAssertEqual(bill.payable, rice.total, "subtotal less the line's code, plus delivery")
        XCTAssertEqual(bill.payable.fils, 9_300)
    }

    func testAnAddOntoALineAddsToItUpToTheCeiling() async throws {
        let rice = try await Fixtures.cart()
        let more = try XCTUnwrap(BagOps.apply(rice, .add(variantId: "145", quantity: 1, ghost: nil)))
        XCTAssertEqual(more.items.count, 1)
        XCTAssertEqual(more.items[0].quantity, 3)
        XCTAssertEqual(more.items[0].lineTotal.fils, 14_250)
        XCTAssertEqual(more.subtotal.fils, 14_250)
        let ceiling = ReferenceData.shared.rules.maxLineQuantity
        let full = BagOps.apply(rice, .add(variantId: "145", quantity: ceiling + 5, ghost: nil))
        XCTAssertEqual(full?.items[0].quantity, ceiling)
    }

    func testAnAddWithNothingToDrawMovesOnlyTheCount() async throws {
        let rice = try await Fixtures.cart()
        let bag = try XCTUnwrap(BagOps.apply(rice, .add(variantId: "999", quantity: 2, ghost: nil)))
        XCTAssertEqual(bag.items.count, 1)
        XCTAssertEqual(bag.itemCount, 4)
        // The count the lines do not explain is carried over while the line waits.
        let stepped = try XCTUnwrap(BagOps.apply(bag, .set(lineId: "115", quantity: 1)))
        XCTAssertEqual(stepped.itemCount, 3)
        XCTAssertNil(BagOps.apply(nil, .set(lineId: "115", quantity: 1)), "no bag, nothing to step")
    }

    func testAPressOnADrawnAheadLineFollowsItToTheRealOne() async throws {
        let rice = try await Fixtures.cart()
        XCTAssertEqual(BagOps.realLineId(rice, "pending:145"), "115")
        XCTAssertNil(BagOps.realLineId(rice, "pending:144"), "not made yet")
        XCTAssertEqual(BagOps.realLineId(rice, "115"), "115")
        let stepped = try XCTUnwrap(BagOps.apply(rice, .set(lineId: "pending:145", quantity: 5)))
        XCTAssertEqual(stepped.items[0].quantity, 5)
        let gone = try XCTUnwrap(BagOps.apply(rice, .remove(lineId: "115")))
        XCTAssertTrue(gone.items.isEmpty)
        XCTAssertEqual(gone.itemCount, 0)
        XCTAssertEqual(gone.subtotal.fils, 0)
    }

    /// A circle pressed (`CartChoice`): the line is drawn left out, and the
    /// subtotal and Checkout's count are of what is chosen; the header's count
    /// is still the whole bag — the web's `withChoice`.
    func testALineLeftOutIsDrawnOutAndCountsForNothing() async throws {
        let products = try await Fixtures.products()
        let rice = try await Fixtures.cart()
        let dates = try XCTUnwrap(products.first { $0.handle == "medjool-dates" })
        let two = try XCTUnwrap(BagOps.apply(rice, .add(variantId: "144", quantity: 2, ghost: BagOps.ghostLine(dates, variantId: "144", quantity: 2))))
        let out = try XCTUnwrap(BagOps.withChoice(two, ["115"]))
        XCTAssertEqual(out.items.map(\.chosen), [false, true])
        XCTAssertEqual(out.itemCount, 4)
        XCTAssertEqual(out.checkoutCount, 2)
        XCTAssertEqual(out.subtotal.fils, 12_500)
        XCTAssertEqual(out.forCheckout.items.map(\.lineId), ["pending:144"])
        // A press on a line left out does not move the subtotal.
        let stepped = try XCTUnwrap(BagOps.apply(out, .set(lineId: "115", quantity: 5)))
        XCTAssertEqual(stepped.subtotal.fils, 12_500)
    }
}

/// The pin filling the form — `fillFromPlace` and `whereChanged` in
/// `Shared/commerce`, on the TypeScript's own cases.
final class PinFillTests: XCTestCase {
    private let place = PlaceAnswer(parts: AddressParts(area: "Salmiya", block: "5", street: "52", building: "6A"), governorate: "hawalli", source: "osm")

    func testFillsAnEmptyFormAndItsGovernorate() {
        let fill = PinFill.apply(current: AddressParts(), governorate: nil, place: place, byPin: [])
        XCTAssertEqual(fill.parts.cleaned(), AddressParts(area: "Salmiya", block: "5", street: "52", building: "6A"))
        XCTAssertEqual(fill.governorate, "hawalli")
        XCTAssertEqual(fill.filled, ["area", "block", "street", "building"])
        XCTAssertEqual(fill.conflicts, [])
    }

    func testKeepsWhatWasTypedAndNamesWhereThePinDisagrees() {
        let fill = PinFill.apply(current: AddressParts(area: "Salmiya", block: "7", building: "12", floor: "2"), governorate: "hawalli", place: place, byPin: [])
        XCTAssertEqual(fill.parts.cleaned(), AddressParts(area: "Salmiya", block: "7", street: "52", building: "12", floor: "2"))
        XCTAssertEqual(fill.conflicts, ["block", "building"])
        XCTAssertEqual(fill.filled, ["area", "street"])
    }

    func testTakesThePinsOverWhatWasTypedWhenAsked() {
        let fill = PinFill.apply(current: AddressParts(block: "7"), governorate: "capital", place: place, byPin: [], force: true)
        XCTAssertEqual(fill.parts.block, "5")
        XCTAssertEqual(fill.governorate, "hawalli")
        XCTAssertEqual(fill.conflicts, [])
    }

    func testRewritesWhatAnEarlierPinWroteAndEmptiesWhatThisOneLacks() {
        let first = PinFill.apply(current: AddressParts(), governorate: nil, place: place, byPin: [])
        let jabriya = PlaceAnswer(parts: AddressParts(area: "Jabriya", block: "2", street: "Hamad Bin Mubarak Al-Mi'na'i"), governorate: "hawalli", source: "osm")
        let second = PinFill.apply(current: first.parts, governorate: first.governorate, place: jabriya, byPin: first.filled)
        XCTAssertEqual(second.parts.cleaned(), AddressParts(area: "Jabriya", block: "2", street: "Hamad Bin Mubarak Al-Mi'na'i"))
        XCTAssertEqual(second.conflicts, [])
    }

    func testLeavesAChosenGovernorateUnlessThePinWroteTheArea() {
        XCTAssertEqual(PinFill.apply(current: AddressParts(area: "Typed"), governorate: "capital", place: place, byPin: []).governorate, "capital")
        XCTAssertEqual(PinFill.apply(current: AddressParts(), governorate: "capital", place: place, byPin: []).governorate, "hawalli")
    }

    func testTheSameValueWrittenDifferentlyIsNoConflict() {
        let fill = PinFill.apply(current: AddressParts(block: " ٥ "), governorate: "hawalli", place: place, byPin: [])
        XCTAssertEqual(fill.conflicts, [])
        XCTAssertTrue(fill.filled.contains("block"))
    }

    private let home = SavedAddress(
        id: 1, label: "Home", contactName: "Noura", contactPhone: "99887766", governorate: "hawalli", addressLine: "Salmiya, Block 5, Street 52, House 6A", addressNotes: nil,
        parts: AddressParts(area: "Salmiya", block: "5", street: "52", building: "6A"), pin: Pin(lat: 29.3375, lng: 48.0763)
    )

    func testANewNameOrNumberMovesNothing() {
        XCTAssertFalse(AddressMove.moved(before: home, governorate: "hawalli", parts: AddressParts(area: "Salmiya", block: " ٥ ", street: "52", building: "6A"), line: nil, pin: Pin(lat: 29.337501, lng: 48.076299)))
    }

    func testAGovernoratePartOrPinMoves() {
        let parts = AddressParts(area: "Salmiya", block: "5", street: "52", building: "6A")
        XCTAssertTrue(AddressMove.moved(before: home, governorate: "capital", parts: parts, line: nil, pin: home.pin))
        XCTAssertTrue(AddressMove.moved(before: home, governorate: "hawalli", parts: AddressParts(area: "Salmiya", block: "5", street: "53", building: "6A"), line: nil, pin: home.pin))
        XCTAssertTrue(AddressMove.moved(before: home, governorate: "hawalli", parts: parts, line: nil, pin: nil))
    }

    func testThePlaceAnswerFixtureDecodes() async throws {
        let place = try await Fixtures.client.call(API.placeAt, .init(lat: 29.3115, lng: 48.0819, locale: "en"))
        XCTAssertEqual(place?.parts.area, "Rumaithiya")
        XCTAssertEqual(place?.parts.line(.en), "Rumaithiya, Block 5, Street 52, House 6A")
        XCTAssertEqual(place?.source, "osm")
    }
}

/// A quantity typed into a bag line — `typedQuantity.ts`, on its own cases.
/// `Shared/commerce/typedQuantity.test.ts`'s `lineCeiling`, `shortLines` and
/// `roomFor` cases, so the app's bag stops where the web's does.
final class BagStockTests: XCTestCase {
    private func line(_ id: String, _ variant: String, _ quantity: Int, _ most: Int?) -> CartItem {
        CartItem(lineId: id, variantId: variant, productHandle: "p", productTitle: "P", productTitleAr: nil, variantTitle: "Default",
                 image: nil, unitPrice: .zero, quantity: quantity, lineTotal: .zero, bundleName: nil, addons: nil, maxQuantity: most)
    }

    func testTheCeilingIsWhatTheShelfHolds() {
        let lamps = line("1", "v1", 2, 28)
        XCTAssertEqual(BagStock.lineCeiling(lamps, in: [lamps]), 28)
        let plenty = line("1", "v1", 2, 500)
        XCTAssertEqual(BagStock.lineCeiling(plenty, in: [plenty]), BagStock.ceiling)
    }

    func testOtherLinesOfTheVariantAreLeftOut() {
        let plain = line("1", "v1", 3, 10)
        let fitted = line("2", "v1", 4, 10)
        let other = line("3", "v2", 9, 10)
        XCTAssertEqual(BagStock.lineCeiling(plain, in: [plain, fitted, other]), 6)
        XCTAssertEqual(BagStock.lineCeiling(fitted, in: [plain, fitted, other]), 7)
    }

    func testNeverBelowOneAndTheCeilingAloneWithoutAFigure() {
        let gone = line("1", "v1", 2, 0)
        XCTAssertEqual(BagStock.lineCeiling(gone, in: [gone]), 1)
        let old = line("1", "v1", 2, nil)
        XCTAssertEqual(BagStock.lineCeiling(old, in: [old]), BagStock.ceiling)
    }

    func testShortLinesNameEachLineAskingTooMany() {
        let short = BagStock.shortLines([
            line("1", "v1", 20, 28), line("2", "v1", 10, 28), line("3", "v2", 3, 3), line("4", "v3", 1, 0), line("5", "v4", 50, nil),
        ])
        XCTAssertEqual(short, ["1": 28, "2": 28, "4": 0])
    }

    func testRoomLeavesWhatTheBagHolds() {
        XCTAssertEqual(BagStock.room(28, inBag: 0), 28)
        XCTAssertEqual(BagStock.room(28, inBag: 25), 3)
        XCTAssertEqual(BagStock.room(28, inBag: 28), 1)
        XCTAssertEqual(BagStock.room(500, inBag: 0), BagStock.ceiling)
    }
}

final class TypedQuantityTests: XCTestCase {
    func testReadsAWholeNumber() {
        XCTAssertEqual(TypedQuantity.read("9", ceiling: 99), .set(quantity: 9, capped: false))
        XCTAssertEqual(TypedQuantity.read(" 12 ", ceiling: 99), .set(quantity: 12, capped: false))
        XCTAssertEqual(TypedQuantity.read("007", ceiling: 99), .set(quantity: 7, capped: false))
    }

    func testFoldsArabicIndicDigits() {
        XCTAssertEqual(TypedQuantity.read("١٢", ceiling: 99), .set(quantity: 12, capped: false))
        XCTAssertEqual(TypedQuantity.read("۵", ceiling: 99), .set(quantity: 5, capped: false))
    }

    func testZeroTakesTheLineOut() {
        XCTAssertEqual(TypedQuantity.read("0", ceiling: 99), .remove)
        XCTAssertEqual(TypedQuantity.read("٠", ceiling: 99), .remove)
    }

    func testHoldsANumberOverTheCeiling() {
        XCTAssertEqual(TypedQuantity.read("100", ceiling: 99), .set(quantity: 99, capped: true))
        XCTAssertEqual(TypedQuantity.read("99", ceiling: 99), .set(quantity: 99, capped: false))
    }

    func testChangesNothingForWhatIsNotAWholeNumber() {
        for text in ["", "  ", "2.5", "-3", "two", "1e3", "12345", "3 4"] {
            XCTAssertNil(TypedQuantity.read(text, ceiling: 99), text)
        }
    }

    func testTheDraftKeepsOnlyDigits() {
        XCTAssertEqual(TypedQuantity.draft("1a2"), "12")
        XCTAssertEqual(TypedQuantity.draft("٣٤"), "34")
        XCTAssertEqual(TypedQuantity.draft("123456"), "1234")
    }
}

/// `StarFill.row` is `starFills` in `Shared/commerce/productDetail.ts`, on its own cases.
final class StarFillTests: XCTestCase {
    func testItRoundsToTheNearestHalfStar() {
        XCTAssertEqual(StarFill.row(4.6), [.full, .full, .full, .full, .half])
        XCTAssertEqual(StarFill.row(4.2), [.full, .full, .full, .full, .empty])
        XCTAssertEqual(StarFill.row(4.3), [.full, .full, .full, .full, .half])
        XCTAssertEqual(StarFill.row(4.8), [.full, .full, .full, .full, .full])
        XCTAssertEqual(StarFill.row(1), [.full, .empty, .empty, .empty, .empty])
    }

    func testItPutsAnotherScaleOutOfFiveAndHoldsTheRowToItsEnds() {
        XCTAssertEqual(StarFill.row(9, scaleMax: 10), [.full, .full, .full, .full, .half])
        XCTAssertEqual(StarFill.row(7, scaleMax: 5), [.full, .full, .full, .full, .full])
        XCTAssertEqual(StarFill.row(-1), [.empty, .empty, .empty, .empty, .empty])
        XCTAssertEqual(StarFill.row(3, scaleMax: 0), [.empty, .empty, .empty, .empty, .empty])
    }
}

/// `ReviewMath.percent` is `distributionPercent` in `Shared/commerce/reviews.ts`, on its own cases.
final class ReviewMathTests: XCTestCase {
    func testThePercentagesAreWholeAndAddUpToAHundred() {
        let percent = ReviewMath.percent(["1": 0, "2": 0, "3": 0, "4": 1, "5": 2], count: 3)
        XCTAssertEqual(percent, [1: 0, 2: 0, 3: 0, 4: 33, 5: 67])
    }

    func testAStarNobodyChoseGetsNothing() {
        let percent = ReviewMath.percent(["3": 1, "4": 1, "5": 1], count: 3)
        XCTAssertEqual(percent.values.reduce(0, +), 100)
        XCTAssertEqual(percent[1], 0)
        XCTAssertEqual(percent[2], 0)
    }

    func testOneRatingIsAllOfIt() {
        XCTAssertEqual(ReviewMath.percent(["2": 1], count: 1), [1: 0, 2: 100, 3: 0, 4: 0, 5: 0])
        XCTAssertEqual(ReviewMath.percent([:], count: 0), [1: 0, 2: 0, 3: 0, 4: 0, 5: 0])
    }
}

/// The profile photo (`Shared/commerce/profilePhoto.ts`): a square made on the
/// phone, shown once saved, forgotten at sign-out.
@MainActor
final class ProfilePhotoTests: XCTestCase {
    private func picture(_ width: CGFloat, _ height: CGFloat) -> UIImage {
        let format = UIGraphicsImageRendererFormat()
        format.scale = 1
        return UIGraphicsImageRenderer(size: CGSize(width: width, height: height), format: format).image { context in
            UIColor.orange.setFill()
            context.fill(CGRect(x: 0, y: 0, width: width, height: height))
        }
    }

    func testAPhotoIsMadeTheSquareTheServerTakes() throws {
        let wide = try ImagePreparation.squareJPEG(from: picture(800, 600), edge: 512, minEdge: 300, maxBytes: 400_000)
        let read = try XCTUnwrap(UIImage(data: wide.data))
        XCTAssertEqual(read.size.width * read.scale, 512)
        XCTAssertEqual(read.size.height * read.scale, 512)
        XCTAssertLessThanOrEqual(wide.data.count, 400_000)
        // A small picture is drawn up to the upload floor rather than refused.
        let small = try ImagePreparation.squareJPEG(from: picture(200, 120), edge: 512, minEdge: 300, maxBytes: 400_000)
        let smallRead = try XCTUnwrap(UIImage(data: small.data))
        XCTAssertEqual(smallRead.size.width * smallRead.scale, 300)
        XCTAssertEqual(smallRead.size.height * smallRead.scale, 300)
    }

    /// The three banner desks' crop, now one helper run off the main thread.
    func testABannerIsCutToItsShapeOffTheMainThread() async throws {
        let wide = try XCTUnwrap(picture(2000, 1000).jpegData(compressionQuality: 0.9))
        let cut = try await ImagePreparation.coverJPEGOffMain(from: wide, aspect: 1.6, minWidth: 960, maxWidth: 1600)
        let read = try XCTUnwrap(UIImage(data: cut))
        XCTAssertEqual(read.size.width * read.scale, 1600)
        XCTAssertEqual(read.size.height * read.scale, 1000)

        let narrow = try XCTUnwrap(picture(800, 600).jpegData(compressionQuality: 0.9))
        do {
            _ = try await ImagePreparation.coverJPEGOffMain(from: narrow, aspect: 1.6, minWidth: 960, maxWidth: 1600)
            XCTFail("a picture narrower than the floor is refused")
        } catch {
            XCTAssertEqual(error as? ImagePreparation.Problem, .tooSmall)
        }
        do {
            _ = try await ImagePreparation.coverJPEGOffMain(from: Data("not a picture".utf8), aspect: 3, minWidth: 960, maxWidth: 1600)
            XCTFail("bytes that are not a picture are refused")
        } catch {
            XCTAssertEqual(error as? ImagePreparation.Problem, .unreadable)
        }
    }

    func testThePhotoIsShownSavedRemovedAndForgottenAtSignOut() async throws {
        let account = FakeAccountService()
        account.photo = ProfilePhotoInfo(ready: true, url: "/api/profile/photo/2?v=1")
        account.photoBytes["/api/profile/photo/2?v=1"] = picture(512, 512).jpegData(compressionQuality: 0.8)
        let model = ProfilePhotoModel(account: account)
        await model.load()
        XCTAssertTrue(model.ready)
        XCTAssertTrue(model.hasPhoto)
        XCTAssertNotNil(model.image)

        let square = try ImagePreparation.squareJPEG(from: picture(640, 640), edge: 512, minEdge: 300, maxBytes: 400_000)
        try await model.save(square)
        XCTAssertEqual(account.photoUploads.count, 1)
        XCTAssertTrue(model.hasPhoto)
        XCTAssertNotNil(model.image, "shown at once, without asking for it back")

        try await model.remove()
        XCTAssertFalse(model.hasPhoto)
        XCTAssertNil(model.image)

        await model.load()
        model.signedOut()
        XCTAssertFalse(model.ready)
        XCTAssertNil(model.image)
    }

    func testNothingIsOfferedBeforeTheShopKeepsPhotos() async {
        let account = FakeAccountService()
        account.photo = ProfilePhotoInfo(ready: false, url: nil)
        let model = ProfilePhotoModel(account: account)
        await model.load()
        XCTAssertFalse(model.ready)
        XCTAssertFalse(model.hasPhoto)
    }
}
