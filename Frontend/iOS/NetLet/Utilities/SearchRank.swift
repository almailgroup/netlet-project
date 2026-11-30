import Foundation

/// The shop's one search rule (`Shared/commerce/search.ts`), for the searches
/// the app answers from what it already holds — a store's own shelf. A word in
/// the title counts above the brand, the brand above the department (in both
/// languages), then tags, a variant's name and the description; a whole word
/// above a word it only starts; the shopper's own word for a thing
/// (`SYNONYM_GROUPS`) a little less than the word itself. Words are compared as
/// people mean them: Arabic's spellings folded, its article and sound plural
/// taken off, an English plural taken off. The folding table and the synonyms
/// come from the shared code (`search.json`), so the two cannot drift.
enum SearchRank {
    private struct Rules: Decodable {
        let foldFrom: String
        let foldTo: String
        let foldMarks: String
        let maxQueryWords: Int
        /// The longest term the server takes (`MAX_SEARCH_TERM`), in UTF-16 units as it counts them.
        let maxTerm: Int
        let synonymGroups: [[String]]
    }

    private static let rules: Rules = (try? JSONDecoder().decode(Rules.self, from: Bundle.main.resource("search", "json")))
        ?? Rules(foldFrom: "", foldTo: "", foldMarks: "[\u{064B}-\u{0670}]", maxQueryWords: 6, maxTerm: 120, synonymGroups: [])

    /// Each folded character to what it reads as; the tatweel to nothing.
    private static let foldMap: [Unicode.Scalar: String] = {
        let from = Array(rules.foldFrom.unicodeScalars)
        let to = Array(rules.foldTo.unicodeScalars)
        var map: [Unicode.Scalar: String] = [:]
        for (index, scalar) in from.enumerated() {
            map[scalar] = index < to.count ? String(to[index]) : ""
        }
        return map
    }()

    private static let marks = try? NSRegularExpression(pattern: rules.foldMarks)
    private static let wordPattern = try? NSRegularExpression(pattern: "[\\p{L}\\p{N}]+")

    // MARK: The term

    /// The term as the server takes it — the web's `cleanSearchTerm`: control
    /// characters read as spaces, trimmed, and cut to the server's length from
    /// its start, never through a character. A pasted link over that length
    /// was refused whole, and the page said its products could not be loaded.
    static func clean(_ term: String) -> String {
        let space: Unicode.Scalar = " "
        var scalars = String.UnicodeScalarView()
        for scalar in term.unicodeScalars {
            scalars.append(scalar.value < 0x20 || scalar.value == 0x7F ? space : scalar)
        }
        let plain = String(scalars).trimmingCharacters(in: .whitespacesAndNewlines)
        guard plain.utf16.count > rules.maxTerm else { return plain }
        var kept = ""
        var length = 0
        for character in plain {
            let next = String(character).utf16.count
            if length + next > rules.maxTerm { break }
            kept.append(character)
            length += next
        }
        return kept.trimmingCharacters(in: .whitespacesAndNewlines)
    }

    // MARK: Words

    /// Lower case, the spellings keyboards disagree on folded, digits read as
    /// digits, the vowel marks dropped (`foldText`).
    static func fold(_ text: String?) -> String {
        guard let text, !text.isEmpty else { return "" }
        var folded = ""
        for scalar in text.lowercased().unicodeScalars {
            if let replacement = foldMap[scalar] { folded += replacement } else { folded.unicodeScalars.append(scalar) }
        }
        guard let marks else { return folded }
        return marks.stringByReplacingMatches(in: folded, range: NSRange(folded.startIndex..., in: folded), withTemplate: "")
    }

    /// The words in a text, folded (`tokensOf`).
    static func tokens(_ text: String?) -> [String] {
        let folded = fold(text)
        guard let wordPattern, !folded.isEmpty else { return [] }
        return wordPattern.matches(in: folded, range: NSRange(folded.startIndex..., in: folded)).compactMap {
            Range($0.range, in: folded).map { String(folded[$0]) }
        }
    }

    private static func isArabic(_ word: String) -> Bool {
        word.unicodeScalars.contains { (0x0600...0x06FF).contains($0.value) }
    }

    /// A word without its article or plural (`stemWord`).
    static func stem(_ word: String) -> String {
        let length = word.unicodeScalars.count
        if isArabic(word) {
            var stem = word
            if ["وال", "بال", "فال", "كال"].contains(where: { stem.hasPrefix($0) }) && length - 3 >= 2 {
                stem = String(stem.unicodeScalars.dropFirst(3))
            } else if stem.hasPrefix("لل") && length - 2 >= 2 {
                stem = String(stem.unicodeScalars.dropFirst(2))
            } else if stem.hasPrefix("ال") && length - 2 >= 2 {
                stem = String(stem.unicodeScalars.dropFirst(2))
            }
            if stem.hasSuffix("ات") && stem.unicodeScalars.count - 2 >= 3 {
                stem = String(stem.unicodeScalars.dropLast(2))
            }
            return stem
        }
        if length <= 3 || word.unicodeScalars.contains(where: { (48...57).contains($0.value) }) { return word }
        var stem = word
        if stem.hasSuffix("ies") && stem.count > 4 {
            stem = String(stem.dropLast(3)) + "i"
        } else if stem.range(of: "(?:ss|x|z|ch|sh)es$", options: .regularExpression) != nil {
            stem = String(stem.dropLast(2))
        } else if stem.hasSuffix("s") && stem.range(of: "(?:ss|us|is)$", options: .regularExpression) == nil {
            stem = String(stem.dropLast())
        }
        if stem.count > 3 && stem.hasSuffix("y") {
            stem = String(stem.dropLast()) + "i"
        } else if stem.count > 3 && stem.hasSuffix("e") {
            stem = String(stem.dropLast())
        }
        return stem
    }

    /// The stems of a text's words (`searchWords`).
    static func words(_ text: String?) -> [String] {
        tokens(text).map(stem)
    }

    private static func unique(_ items: [String]) -> [String] {
        var seen = Set<String>()
        return items.filter { seen.insert($0).inserted }
    }

    private static let groupStems: [[String]] = rules.synonymGroups.map { group in unique(group.flatMap { words($0) }) }

    private static let groupsByStem: [String: [Int]] = {
        var map: [String: [Int]] = [:]
        for (index, stems) in groupStems.enumerated() {
            for stem in stems { map[stem, default: []].append(index) }
        }
        return map
    }()

    /// The other words for the same thing (`synonymsOf`).
    static func synonyms(of stem: String) -> [String] {
        unique((groupsByStem[stem] ?? []).flatMap { groupStems[$0] }).filter { $0 != stem }
    }

    struct QueryWord {
        let stem: String
        let synonyms: [String]
    }

    static func queryWords(_ term: String) -> [QueryWord] {
        unique(words(term)).prefix(rules.maxQueryWords).map { QueryWord(stem: $0, synonyms: synonyms(of: $0)) }
    }

    // MARK: Scoring

    /// What a search reads of a product (`SearchDoc`).
    struct Doc {
        var title: String
        var brand: String?
        var department: String?
        var tags: [String] = []
        var variants: [String] = []
        var description: String?
    }

    static func doc(_ product: Product) -> Doc {
        let brand = product.attributes.first { $0.key == "brand" && $0.namespace != "reviews" }?.value.trimmingCharacters(in: .whitespaces)
        return Doc(
            title: product.title,
            brand: brand?.isEmpty == false ? brand : nil,
            department: product.productType,
            tags: product.tags,
            variants: product.variants.map(\.title) + product.options.flatMap(\.values),
            description: product.description
        )
    }

    private struct Field {
        let weight: Double
        let tokens: [String]
    }

    private static func fields(_ doc: Doc) -> [Field] {
        let arabicDepartment = ReferenceData.shared.departments.first { $0.name == doc.department }?.nameAr
        let department: [String] = words(doc.department) + words(arabicDepartment)
        let tags: [String] = doc.tags.flatMap { words($0) }
        let variants: [String] = doc.variants.flatMap { words($0) }
        return [
            Field(weight: 10, tokens: words(doc.title)),
            Field(weight: 8, tokens: words(doc.brand)),
            Field(weight: 6, tokens: department),
            Field(weight: 4, tokens: tags),
            Field(weight: 3, tokens: variants),
            Field(weight: 1, tokens: words(doc.description)),
        ]
    }

    private static func match(_ token: String, _ word: QueryWord) -> Double {
        if token == word.stem { return 1 }
        if token.hasPrefix(word.stem) { return 0.5 }
        for synonym in word.synonyms {
            if token == synonym { return 0.8 }
            if synonym.unicodeScalars.count >= 4 && token.hasPrefix(synonym) { return 0.4 }
        }
        return 0
    }

    /// Whether every word of a search is somewhere in these texts — whole,
    /// begun or a synonym, folded and stemmed as the shop's search folds them
    /// (`textsMatch`). The rule a page's own search narrows its page by —
    /// Categories, Deals, the account and the cart, on the owner's word.
    /// Nothing typed is everything.
    static func textsMatch(_ texts: [String?], _ term: String) -> Bool {
        let wanted = queryWords(term)
        if wanted.isEmpty { return true }
        let tokens = texts.flatMap { words($0) }
        return wanted.allSatisfy { word in tokens.contains { match($0, word) > 0 } }
    }

    /// How well a product answers the words; nought when any word is nowhere
    /// in it, so every word must be somewhere (`scoreDoc`).
    static func score(_ doc: Doc, _ words: [QueryWord]) -> Double {
        if words.isEmpty { return 1 }
        let fields = fields(doc)
        var total = 0.0
        for word in words {
            var best = 0.0
            for field in fields {
                for token in field.tokens {
                    best = max(best, field.weight * match(token, word))
                }
            }
            if best == 0 { return 0 }
            total += best
        }
        return total
    }

    /// The products that answer the words, best first; ties keep their order
    /// (`rankBySearch`).
    static func rank(_ products: [Product], _ term: String) -> [Product] {
        let words = queryWords(term)
        var scored: [(offset: Int, score: Double)] = []
        for (offset, product) in products.enumerated() {
            let value = score(doc(product), words)
            if value > 0 { scored.append((offset, value)) }
        }
        scored.sort { left, right in
            left.score != right.score ? left.score > right.score : left.offset < right.offset
        }
        return scored.map { products[$0.offset] }
    }
}
