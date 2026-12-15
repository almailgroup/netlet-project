import Foundation

/// The networks NetLet takes for a saved card, in the order they are drawn.
enum CardBrand: String, CaseIterable, Sendable {
    case visa, mastercard, amex
}

/// A card number as it is typed into "Add a payment method" — the web's
/// `Shared/commerce/cardNumber.ts` rule for rule, tested on its own cases
/// (`CardNumberTests`), on the owner's word ("once you enter your card number
/// it should automatically detect what type of card it is. Visa, Mastercard
/// or American Express"). Nothing here keeps or sends a number: the sheet is
/// a preview, and these are what it says as somebody types.
enum CardNumber {
    /// The longest number any of the three has.
    static let maxDigits = 19

    enum NumberProblem: Equatable, Sendable { case unsupported, invalid }
    enum ExpiryProblem: Equatable, Sendable { case month, past }

    /// The digits of what was typed — spaces, dashes and Arabic-Indic digits allowed — at most `maxDigits`.
    static func digits(_ typed: String) -> String {
        String(latinDigits(typed).prefix(maxDigits))
    }

    /// Which network a number belongs to, as soon as its first digits say so:
    /// Visa starts with 4; Mastercard with 51 to 55 or 2221 to 2720; American
    /// Express with 34 or 37.
    static func brand(_ digits: String) -> CardBrand? {
        if digits.hasPrefix("4") { return .visa }
        if digits.hasPrefix("34") || digits.hasPrefix("37") { return .amex }
        if digits.hasPrefix("5"), let second = digits.dropFirst().first, ("1"..."5").contains(second) { return .mastercard }
        if digits.count >= 4, let first4 = Int(digits.prefix(4)), (2221...2720).contains(first4) { return .mastercard }
        return nil
    }

    /// Whether the digits so far can no longer become a number of any of the three.
    static func unsupported(_ digits: String) -> Bool {
        guard let first = digits.first, brand(digits) == nil else { return false }
        switch first {
        case "3", "5": return digits.count >= 2
        case "2":
            let head = String(digits.prefix(4))
            return !(2221...2720).contains { String($0).hasPrefix(head) }
        default: return true
        }
    }

    /// How long a number of this network is.
    static func lengths(_ brand: CardBrand?) -> [Int] {
        switch brand {
        case .amex: return [15]
        case .mastercard: return [16]
        case .visa: return [13, 16, 19]
        case nil: return [16]
        }
    }

    static func maxDigits(_ brand: CardBrand?) -> Int { lengths(brand).max() ?? 16 }

    /// How a network's numbers are grouped on the card: 4-6-5 for American Express, fours for the rest.
    static func groups(_ brand: CardBrand?) -> [Int] {
        brand == .amex ? [4, 6, 5] : [4, 4, 4, 4, 3]
    }

    /// The digits written as the card prints them.
    static func formatted(_ digits: String) -> String {
        let brand = brand(digits)
        let kept = Array(digits.prefix(maxDigits(brand)))
        var out: [String] = []
        var at = 0
        for size in groups(brand) {
            guard at < kept.count else { break }
            out.append(String(kept[at..<min(at + size, kept.count)]))
            at += size
        }
        return out.joined(separator: " ")
    }

    /// The number as the card's face shows it: what was typed, and dots for the rest.
    static func face(_ digits: String, _ brand: CardBrand?) -> String {
        let length = brand == .amex ? 15 : max(16, digits.count)
        let padded = Array((digits + String(repeating: "•", count: length)).prefix(length))
        var out: [String] = []
        var at = 0
        for size in groups(brand) {
            guard at < padded.count else { break }
            out.append(String(padded[at..<min(at + size, padded.count)]))
            at += size
        }
        return out.joined(separator: " ")
    }

    /// The check digit every card number carries (Luhn).
    static func luhnValid(_ digits: String) -> Bool {
        guard !digits.isEmpty, digits.allSatisfy({ ("0"..."9").contains($0) }) else { return false }
        var sum = 0
        for (index, character) in digits.reversed().enumerated() {
            var digit = Int(String(character)) ?? 0
            if index % 2 == 1 {
                digit *= 2
                if digit > 9 { digit -= 9 }
            }
            sum += digit
        }
        return sum % 10 == 0
    }

    /// What to say under the number: none of the three as soon as the first
    /// digits say so, a wrong check digit once the number is whole.
    static func problem(_ digits: String) -> NumberProblem? {
        if unsupported(digits) { return .unsupported }
        guard let brand = brand(digits) else { return nil }
        let whole = digits.count >= maxDigits(brand) || (brand == .visa && digits.count == 16)
        return whole && !luhnValid(digits) ? .invalid : nil
    }

    /// Four on the front of an American Express, three on the back of the rest.
    static func cvcLength(_ brand: CardBrand?) -> Int { brand == .amex ? 4 : 3 }

    static func cvcDigits(_ typed: String, _ brand: CardBrand?) -> String {
        String(latinDigits(typed).prefix(cvcLength(brand)))
    }

    /// An expiry as typed, written MM/YY: the slash comes by itself after the month.
    static func formatExpiry(_ typed: String) -> String {
        var digits = String(latinDigits(typed).prefix(4))
        if digits.count == 1, let month = Int(digits), month > 1 { digits = "0" + digits }
        if digits.count <= 2 { return digits.count == 2 && typed.contains("/") ? digits + "/" : digits }
        return String(digits.prefix(2)) + "/" + String(digits.dropFirst(2))
    }

    /// What to say under the expiry, against the shopper's own month.
    static func expiryProblem(_ expiry: String, year: Int, month: Int) -> ExpiryProblem? {
        let digits = expiry.filter { ("0"..."9").contains($0) }
        guard digits.count >= 2, let typedMonth = Int(digits.prefix(2)) else { return nil }
        if typedMonth < 1 || typedMonth > 12 { return .month }
        guard digits.count >= 4, let yy = Int(digits.dropFirst(2).prefix(2)) else { return nil }
        let typedYear = 2000 + yy
        return typedYear < year || (typedYear == year && typedMonth < month) ? .past : nil
    }

    /// The digits alone, Arabic-Indic ones read as Latin.
    private static func latinDigits(_ text: String) -> String {
        PhoneNumber.foldDigits(text).filter { ("0"..."9").contains($0) }
    }
}
