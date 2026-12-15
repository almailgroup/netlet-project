import XCTest
@testable import NetLet

/// The card sheet's boxes write a card's number in its groups, an expiry with
/// its slash and a security code at its length as each key is typed
/// (`FormattedTextField`). SwiftUI's own box kept what the keyboard typed, so
/// iOS run 49664520875 read "4242424242424242" from it; this is the rule the
/// UIKit box follows for each key.
final class FormattedEditTests: XCTestCase {
    private let number: (String) -> String = { CardNumber.formatted(CardNumber.digits($0)) }

    private func key(_ old: String, at location: Int, removing length: Int = 0, _ typed: String,
                     _ format: (String) -> String) -> (String, Int) {
        let edit = FormattedEdit.apply(old, range: NSRange(location: location, length: length), replacement: typed, format: format)
        return (edit.text, edit.caret)
    }

    func testTypingAtTheEndGroupsTheNumberAndKeepsTheCaretAtTheEnd() {
        var text = ""
        for digit in "4242424242424242" {
            let (shown, caret) = key(text, at: (text as NSString).length, String(digit), number)
            XCTAssertEqual(caret, (shown as NSString).length)
            text = shown
        }
        XCTAssertEqual(text, "4242 4242 4242 4242")
    }

    func testAnAmericanExpressIsGroupedFourSixFive() {
        XCTAssertEqual(key("", at: 0, "378282246310005", number).0, "3782 822463 10005")
        XCTAssertEqual(key("3782 822463 1000", at: 16, "5", number).0, "3782 822463 10005")
    }

    func testANumberTypedOnAnArabicKeyboardIsWrittenInDigits() {
        XCTAssertEqual(key("", at: 0, "٤٢٤٢٤", number).0, "4242 4")
    }

    func testABackspaceAtTheEndTakesTheLastDigit() {
        let (shown, caret) = key("4242 4", at: 5, removing: 1, "", number)
        XCTAssertEqual(shown, "4242")
        XCTAssertEqual(caret, 4)
    }

    func testABackspaceOverASpaceTakesTheDigitBeforeIt() {
        // The caret after "4242 ": deleting the space alone would put it back.
        let (shown, caret) = key("4242 4", at: 4, removing: 1, "", number)
        XCTAssertEqual(shown, "4244")
        XCTAssertEqual(caret, 3)
    }

    func testADigitTypedInTheMiddleKeepsTheCaretAfterIt() {
        let (shown, caret) = key("4242 4242", at: 2, "1", number)
        XCTAssertEqual(shown, "4214 2424 2")
        XCTAssertEqual(caret, 3)
    }

    func testAPastedNumberIsGroupedAndCutToItsNetworksLength() {
        XCTAssertEqual(key("", at: 0, "4242 4242-4242 4242 999", number).0, "4242 4242 4242 4242 999")
        XCTAssertEqual(key("", at: 0, "3782822463100059", number).0, "3782 822463 10005")
    }

    func testTheExpiryGetsItsSlashAfterTheMonth() {
        XCTAssertEqual(key("", at: 0, "1", CardNumber.formatExpiry).0, "1")
        XCTAssertEqual(key("1", at: 1, "1", CardNumber.formatExpiry).0, "11")
        let (shown, caret) = key("11", at: 2, "2", CardNumber.formatExpiry)
        XCTAssertEqual(shown, "11/2")
        XCTAssertEqual(caret, 4)
        XCTAssertEqual(key("11/2", at: 4, "9", CardNumber.formatExpiry).0, "11/29")
        // A single month digit above 1 is the month itself.
        let (month, at) = key("", at: 0, "4", CardNumber.formatExpiry)
        XCTAssertEqual(month, "04")
        XCTAssertEqual(at, 2)
    }

    func testABackspaceOverTheExpirysSlashTakesTheMonthsDigitToo() {
        XCTAssertEqual(key("11/2", at: 3, removing: 1, "", CardNumber.formatExpiry).0, "11/")
        XCTAssertEqual(key("11/", at: 2, removing: 1, "", CardNumber.formatExpiry).0, "1")
    }

    func testTheSecurityCodeIsHeldToItsNetworksLength() {
        let visa: (String) -> String = { CardNumber.cvcDigits($0, .visa) }
        let amex: (String) -> String = { CardNumber.cvcDigits($0, .amex) }
        XCTAssertEqual(key("123", at: 3, "4", visa).0, "123")
        XCTAssertEqual(key("123", at: 3, "4", amex).0, "1234")
    }

    func testARangeOutsideTheTextChangesNothing() {
        let edit = FormattedEdit.apply("42", range: NSRange(location: 5, length: 1), replacement: "", format: number)
        XCTAssertEqual(edit.text, "42")
        XCTAssertEqual(edit.caret, 2)
    }
}
