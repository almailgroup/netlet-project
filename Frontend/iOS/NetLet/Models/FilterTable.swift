import Foundation

/// What every subcategory's page can be filtered by, from `filters.json` —
/// the website's `filterTable` (`Shared/commerce/filterFields.ts`): each
/// filter with the answers it always offers, the words both languages show
/// for them and how they are laid out. A band's edges, a size's unit and a
/// colour's swatch are worked out once there and read here; the app only
/// words a seller's own answer (`label`), by the same rule.
struct FilterTable: Decodable, Sendable {
    /// One answer a filter always offers. `value` is what a product's facts
    /// carry and is never shown.
    struct Answer: Decodable, Hashable, Sendable {
        let value: String
        let label: String
        let labelAr: String
        /// A colour's dot: a hex, `clear` or `multi`.
        let swatch: String?
    }

    struct Field: Decodable, Hashable, Sendable {
        /// Colour dots, a grid of short sizes, or a list.
        enum Look: String, Decodable, Sendable { case swatches, tiles, list }

        let key: String
        let label: String
        let labelAr: String
        let unit: String?
        /// Other names a seller gives the same thing as a variant's option.
        let aliases: [String]?
        let options: [String]?
        let optionsAr: [String]?
        let look: Look
        let answers: [Answer]

        func shown(_ language: Language) -> String { language == .ar ? labelAr : label }

        /// A filter with one answer, "Yes": a tick, so its chip is its own
        /// name — "Noise cancelling", never "Noise cancelling: Yes" (`isTick`).
        var isTick: Bool { answers.count == 1 && answers[0].value == "Yes" }

        func swatch(_ value: String) -> String? { answers.first { $0.value == value }?.swatch }

        /// Every name a variant's option may give this filter, folded.
        var names: Set<String> { Set(([key, label, labelAr] + (aliases ?? [])).map(Self.fold)) }

        /// A name compared as a seller might have spelled it: case and spaces aside.
        static func fold(_ name: String) -> String {
            name.lowercased().split(whereSeparator: \.isWhitespace).joined(separator: " ")
        }
    }

    /// The larger unit a number is said in once it reaches it: 1024 GB is 1 TB.
    struct Larger: Decodable, Hashable, Sendable {
        let unit: String
        let per: Double
    }

    let fields: [Field]
    /// Each page's filters, as places in `fields`, by department and subcategory slug.
    let pages: [String: [String: [Int]]]
    let unitsAr: [String: String]
    let larger: [String: Larger]

    static let shared: FilterTable = {
        let data = Bundle.main.resource("filters", "json")
        return (try? JSONDecoder().decode(FilterTable.self, from: data)) ?? FilterTable(fields: [], pages: [:], unitsAr: [:], larger: [:])
    }()

    /// The filters a subcategory's page offers, in its order — `filterFieldsFor`.
    func page(_ department: String?, _ sub: String?) -> [Field] {
        guard let department, let sub, let places = pages[department]?[sub] else { return [] }
        return places.compactMap { fields.indices.contains($0) ? fields[$0] : nil }
    }

    /// A filter's answer as a page says it — `answerLabel`: the table's own
    /// words, one of the row's options, or the seller's own with the row's
    /// unit after a number.
    func label(_ field: Field, _ value: String, _ language: Language) -> String {
        if let answer = field.answers.first(where: { $0.value == value }) { return language == .ar ? answer.labelAr : answer.label }
        if let option = field.options?.firstIndex(of: value) {
            guard language == .ar, let arabic = field.optionsAr, option < arabic.count else { return value }
            return arabic[option]
        }
        guard let unit = field.unit, let number = Double(value), number.isFinite else { return value }
        return amount(number, unit, language)
    }

    /// One number with its unit: "128 GB", "1 TB", "1 تيرابايت" — `amountLabel`.
    func amount(_ value: Double, _ unit: String, _ language: Language) -> String {
        var number = value
        var word = unit
        if let big = larger[unit], value >= big.per {
            number = value / big.per
            word = big.unit
        }
        return "\(Self.said(number)) \(language == .ar ? unitsAr[word] ?? word : word)"
    }

    /// Thousands grouped, and a decimal kept only when there is one.
    static func said(_ value: Double) -> String {
        let rounded = (value * 100).rounded() / 100
        let parts = String(rounded).split(separator: ".").map(String.init)
        var whole = ""
        for (index, digit) in parts[0].reversed().enumerated() {
            if index > 0, index % 3 == 0 { whole.append(",") }
            whole.append(digit)
        }
        let grouped = String(whole.reversed())
        guard parts.count > 1, parts[1] != "0" else { return grouped }
        return grouped + "." + parts[1]
    }
}
