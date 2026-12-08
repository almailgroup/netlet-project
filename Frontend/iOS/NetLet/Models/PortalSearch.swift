import Foundation

/// The portal's search (`portal.search`, `Shared/inventory/portalSearch.ts`):
/// every desk this person opens, searched at once, the first few of each with
/// how many there are. The server builds every address (`path`, `seeAll`),
/// which `PortalPage` reads, so a press opens what the website's would.
struct PortalSearchAnswer: Decodable, Sendable {
    let query: String
    let sections: [PortalSearchSection]
}

struct PortalSearchSection: Decodable, Sendable, Identifiable {
    /// `product`, `order`, `store`, `person`, `return` or `code`.
    let kind: String
    let total: Int
    let hits: [PortalHit]
    /// The desk with these words in its search.
    let seeAll: String
    var id: String { kind }
}

/// One thing found. Words are as written; `status` is the kind's own value.
struct PortalHit: Decodable, Sendable, Hashable {
    let kind: String
    let id: Int
    let path: String
    let title: String
    let titleAr: String?
    let detail: String?
    let photoUrl: String?
    let status: String?
    /// Money in dinars, as the server holds it.
    let amount: String?
    /// What a cancelled or sent-back order was for, drawn struck (`deskTotal`).
    let struck: Bool?
    let date: Date?

    /// One row's own key: a code and a gift card may share a number.
    var key: String { "\(kind)-\(status ?? "")-\(id)" }
}

/// What was typed, as the search reads it — `portalSearchTerm` and
/// `asksServer`, on the limits `portal.json` exports.
enum PortalSearchRules {
    static var minimum: Int { PortalRules.shared.search?.minimum ?? 2 }
    static var maximum: Int { PortalRules.shared.search?.maximum ?? 120 }

    static func term(_ typed: String) -> String {
        let plain = typed.split(whereSeparator: \.isWhitespace).joined(separator: " ")
        return String(plain.prefix(maximum)).trimmingCharacters(in: .whitespaces)
    }

    static func asksServer(_ typed: String) -> Bool { term(typed).count >= minimum }
}
