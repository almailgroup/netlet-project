import XCTest
@testable import NetLet

/// "Add a payment method" recognises a card as it is typed: the app's
/// `CardNumber` is `Shared/commerce/cardNumber.ts`, on `cardNumber.test.ts`'s
/// own cases.
final class CardNumberTests: XCTestCase {
    func testItKeepsTheDigitsArabicIndicOnesReadAsDigits() {
        XCTAssertEqual(CardNumber.digits("4242 4242-4242 4242"), "4242424242424242")
        XCTAssertEqual(CardNumber.digits("٤٢٤٢ ٤٢٤٢"), "42424242")
        XCTAssertEqual(CardNumber.digits(String(repeating: "1", count: 25)).count, 19)
    }

    func testItKnowsTheNetworkFromTheFirstDigits() {
        let cases: [(String, CardBrand?)] = [
            ("4", .visa), ("4111111111111111", .visa),
            ("51", .mastercard), ("5555555555554444", .mastercard), ("2221", .mastercard), ("2720", .mastercard), ("2223003122003222", .mastercard),
            ("34", .amex), ("378282246310005", .amex),
            ("5", nil), ("22", nil), ("2220", nil), ("2721", nil), ("3", nil), ("36", nil), ("6011", nil), ("", nil),
        ]
        for (digits, brand) in cases { XCTAssertEqual(CardNumber.brand(digits), brand, digits) }
    }

    func testItSaysANumberIsNoneOfTheThreeAsSoonAsItCannotBecomeOne() {
        let cases: [(String, Bool)] = [
            ("", false), ("4", false), ("5", false), ("50", true), ("56", true), ("2", false), ("27", false), ("272", false),
            ("2721", true), ("28", true), ("20", true), ("3", false), ("35", true), ("6", true), ("1", true),
        ]
        for (digits, unsupported) in cases { XCTAssertEqual(CardNumber.unsupported(digits), unsupported, digits) }
    }

    func testItGroupsTheDigitsAsTheCardPrintsThem() {
        XCTAssertEqual(CardNumber.formatted("4242424242424242"), "4242 4242 4242 4242")
        XCTAssertEqual(CardNumber.formatted("424242"), "4242 42")
        XCTAssertEqual(CardNumber.formatted("378282246310005"), "3782 822463 10005")
        XCTAssertEqual(CardNumber.formatted("3782822463100059"), "3782 822463 10005")
        XCTAssertEqual(CardNumber.formatted("4242424242424242424"), "4242 4242 4242 4242 424")
        XCTAssertEqual(CardNumber.maxDigits(.amex), 15)
        XCTAssertEqual(CardNumber.maxDigits(.mastercard), 16)
        XCTAssertEqual(CardNumber.maxDigits(.visa), 19)
    }

    func testTheFaceShowsWhatWasTypedAndDotsForTheRest() {
        XCTAssertEqual(CardNumber.face("", nil), "•••• •••• •••• ••••")
        XCTAssertEqual(CardNumber.face("424242", .visa), "4242 42•• •••• ••••")
        XCTAssertEqual(CardNumber.face("3782", .amex), "3782 •••••• •••••")
        XCTAssertEqual(CardNumber.face("4242424242424242424", .visa), "4242 4242 4242 4242 424")
    }

    func testItChecksTheCheckDigit() {
        XCTAssertTrue(CardNumber.luhnValid("4242424242424242"))
        XCTAssertFalse(CardNumber.luhnValid("4242424242424241"))
        XCTAssertTrue(CardNumber.luhnValid("378282246310005"))
        XCTAssertTrue(CardNumber.luhnValid("5555555555554444"))
        XCTAssertFalse(CardNumber.luhnValid(""))
    }

    func testItSaysWhatIsWrongOnlyWhenItIs() {
        let cases: [(String, CardNumber.NumberProblem?)] = [
            ("", nil), ("4242", nil), ("4242424242424242", nil), ("4242424242424241", .invalid),
            ("378282246310005", nil), ("378282246310006", .invalid), ("5555555555554444", nil), ("5555555555554445", .invalid),
            ("6011", .unsupported), ("99", .unsupported),
        ]
        for (digits, problem) in cases { XCTAssertEqual(CardNumber.problem(digits), problem, digits) }
    }

    func testItAsksFourSecurityDigitsOfAnAmericanExpressAndThreeOfTheRest() {
        XCTAssertEqual(CardNumber.cvcLength(.amex), 4)
        XCTAssertEqual(CardNumber.cvcLength(.visa), 3)
        XCTAssertEqual(CardNumber.cvcLength(nil), 3)
        XCTAssertEqual(CardNumber.cvcDigits("12345", .amex), "1234")
        XCTAssertEqual(CardNumber.cvcDigits("1a2٣4", .visa), "123")
    }

    func testItWritesTheExpiryAsMonthAndYear() {
        let cases: [(String, String)] = [
            ("", ""), ("1", "1"), ("4", "04"), ("12", "12"), ("12/", "12/"), ("123", "12/3"),
            ("1229", "12/29"), ("12/29", "12/29"), ("١٢٢٩", "12/29"), ("122930", "12/29"),
        ]
        for (typed, written) in cases { XCTAssertEqual(CardNumber.formatExpiry(typed), written, typed) }
    }

    func testItSaysAMonthThatIsNotOneAndACardThatHasExpired() {
        let cases: [(String, CardNumber.ExpiryProblem?)] = [
            ("", nil), ("1", nil), ("13", .month), ("00", .month), ("12/2", nil), ("12/26", nil),
            ("11/26", .past), ("01/27", nil), ("06/25", .past),
        ]
        for (expiry, problem) in cases { XCTAssertEqual(CardNumber.expiryProblem(expiry, year: 2026, month: 12), problem, expiry) }
    }

    func testEveryMarkIsInTheAppAndDraws() {
        for network in PaymentNetwork.allCases {
            let art = PaymentMarkArt.all[network.rawValue]
            XCTAssertNotNil(art, network.rawValue)
            for layer in art?.layers ?? [] {
                XCTAssertFalse(TabIcon.cgPath(layer.d).boundingBoxOfPath.isEmpty, network.rawValue)
            }
        }
    }
}
