import Foundation

/// Comparing products side by side — `Shared/commerce/compare.ts` rule for
/// rule, on its own test's cases (`CompareTests`).
///
/// At most four, of one department: a phone beside a sofa has no row in
/// common. What is compared is what the sellers recorded, lined up by the
/// schema's key, so "Ram Size: 12" and "12GB" are one row in one unit; a
/// product whose seller said nothing says nothing rather than leaving the row
/// out.
enum CompareRules {
    /// The most compared at once (`MAX_COMPARE`).
    static let most = 4
    /// Longer than any product id.
    static let longestId = 191

    /// One product being compared, with its department; "" for one in none.
    struct Entry: Codable, Equatable, Sendable {
        let id: String
        let kind: String
    }

    static func entry(_ product: Product) -> Entry { Entry(id: product.id, kind: product.productType ?? "") }

    /// What a stored list still says, each product once, one department alone (`cleanCompared`).
    static func clean(_ stored: [Entry]) -> [Entry] {
        var out: [Entry] = []
        for entry in stored where !entry.id.isEmpty && entry.id.count <= longestId {
            if out.contains(where: { $0.id == entry.id }) { continue }
            if let first = out.first, first.kind != entry.kind { continue }
            out.append(entry)
        }
        return Array(out.prefix(most))
    }

    /// The list with a product in it, and whether there was no room
    /// (`withCompared`). One of another department starts a new comparison.
    static func with(_ list: [Entry], _ next: Entry) -> (list: [Entry], full: Bool) {
        if list.contains(where: { $0.id == next.id }) { return (list, false) }
        if let first = list.first, first.kind != next.kind { return ([next], false) }
        if list.count >= most { return (list, true) }
        return (list + [next], false)
    }

    /// The ids a comparison's link names (`?ids=12,40`), each once (`comparedFromLink`).
    static func fromLink(_ value: String?) -> [String] {
        var seen = Set<String>()
        let ids = (value ?? "").split(separator: ",").map { $0.trimmingCharacters(in: .whitespaces) }
        return Array(ids.filter { isId($0) && seen.insert($0).inserted }.prefix(most))
    }

    private static func isId(_ text: String) -> Bool {
        !text.isEmpty && text.count <= longestId && text.allSatisfy { $0.isASCII && ($0.isLetter || $0.isNumber || "_.-".contains($0)) }
    }

    /// A comparison's address on the site (`comparePath`).
    static func path(_ ids: [String]) -> String {
        ids.isEmpty ? "/compare" : "/compare?ids=" + ids.joined(separator: ",")
    }

    /// What can be added: the same department, not in it already, each once,
    /// the first product's own subcategory leading (`compareSuggestions`).
    static func suggestions(_ compared: [Product], from candidates: [Product], limit: Int = 8) -> [Product] {
        let kind = compared.first.map { $0.productType ?? "" }
        var seen = Set(compared.map(\.id))
        let fits = candidates.filter { product in
            if let kind, (product.productType ?? "") != kind { return false }
            return seen.insert(product.id).inserted
        }
        guard let sub = compared.first?.subcategory, !sub.isEmpty else { return Array(fits.prefix(limit)) }
        return Array((fits.filter { $0.subcategory == sub } + fits.filter { $0.subcategory != sub }).prefix(limit))
    }

    /// One row: a value per product, in their order, nil where its seller recorded none.
    struct Row: Equatable, Sendable, Identifiable {
        let key: String
        let label: String
        let values: [String?]
        let differs: Bool
        var id: String { key }
    }

    /// "12 GB" and "12GB" are one answer, whoever typed them.
    private static func same(_ value: String) -> String {
        SearchRank.fold(value).filter { !$0.isWhitespace }
    }

    /// Whether the products answer a row differently, a missing answer being one of them (`rowDiffers`).
    static func differs(_ values: [String?]) -> Bool {
        Set(values.map { $0.map(same) }).count > 1
    }

    /// The options first, then every specification row in the order the
    /// products name them (`compareRows`).
    static func rows(_ products: [Product], _ language: Language) -> [Row] {
        var order: [String] = []
        var labels: [String: String] = [:]
        var values: [String: [String?]] = [:]
        func say(_ key: String, _ label: String, _ index: Int, _ value: String) {
            let text = value.trimmingCharacters(in: .whitespacesAndNewlines)
            guard !text.isEmpty else { return }
            var row = values[key] ?? [String?](repeating: nil, count: products.count)
            if values[key] == nil {
                order.append(key)
                labels[key] = label
            }
            if let held = row[index] {
                if !same(held).contains(same(text)) { row[index] = held + ", " + text }
            } else {
                row[index] = text
            }
            values[key] = row
        }
        for (index, product) in products.enumerated() {
            for option in product.options where !option.values.isEmpty {
                let name = SearchRank.fold(option.name).trimmingCharacters(in: .whitespaces)
                say("option:" + name, option.name, index, option.values.joined(separator: ", "))
            }
        }
        for (index, product) in products.enumerated() {
            for row in product.specificationRows(language) { say(row.key, row.label, index, row.value) }
        }
        return order.map { key in
            let said = values[key] ?? []
            return Row(key: key, label: labels[key] ?? "", values: said, differs: differs(said))
        }
    }

    /// Which products cost least, by position; empty when they all cost the same, or there is one (`cheapest`).
    static func cheapest(_ products: [Product]) -> [Int] {
        let prices = products.map(\.priceRange.min.fils)
        guard let least = prices.min() else { return [] }
        let at = prices.indices.filter { prices[$0] == least }
        return at.count == prices.count ? [] : at
    }
}
