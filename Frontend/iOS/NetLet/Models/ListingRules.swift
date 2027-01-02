import Foundation

/// The product editor's vocabulary, from `portal.json`'s `editor` block, and
/// the small rules over it — each the shared function of the same name, so
/// the editor refuses exactly what the server would.
struct ListingRules: Decodable, Sendable {
    /// One row a department expects (`AttributeField`).
    struct Field: Decodable, Hashable, Sendable {
        let key: String
        let label: String
        let labelAr: String
        let unit: String?
        let options: [String]?
        /// The same answers in Arabic, in the same order; the English is stored.
        let optionsAr: [String]?
        /// Other names a seller gives the same thing as a variant's option —
        /// "Color" for Colour, "Capacity" for Storage — read as this row.
        var aliases: [String]? = nil

        func shown(_ language: Language) -> String { language == .ar ? labelAr : label }

        /// A recorded answer in the page's language — `shownOption`: the
        /// Arabic of one of the field's own options, else as it was written.
        func shownOption(_ value: String, _ language: Language) -> String {
            guard language == .ar, let options, let optionsAr,
                  let index = options.firstIndex(where: { $0.lowercased() == value.trimmingCharacters(in: .whitespaces).lowercased() }),
                  index < optionsAr.count else { return value }
            return optionsAr[index]
        }

        /// A value with its field's unit — `withUnit`: only a bare number
        /// takes it ("12" is "12 GB"), one that already ends on it is spaced
        /// ("12GB" is "12 GB"), and anything else says what it is already.
        static func withUnit(_ value: String, _ unit: String?) -> String {
            let trimmed = value.trimmingCharacters(in: .whitespacesAndNewlines)
            guard let unit, !unit.isEmpty, !trimmed.isEmpty else { return trimmed }
            if trimmed.allSatisfy({ isFigure($0) || $0.isWhitespace }) { return "\(trimmed) \(unit)" }
            guard trimmed.lowercased().hasSuffix(unit.lowercased()) else { return trimmed }
            let figure = trimmed.dropLast(unit.count).trimmingCharacters(in: .whitespaces)
            return !figure.isEmpty && figure.allSatisfy(isFigure) ? "\(figure) \(unit)" : trimmed
        }

        private static func isFigure(_ character: Character) -> Bool {
            "0123456789٠١٢٣٤٥٦٧٨٩.,".contains(character)
        }
    }

    struct Bounds: Decodable, Hashable, Sendable {
        let min: Double
        let max: Double
    }

    let attributeSchema: [String: [Field]]
    /// Each subcategory's own rows, by department and subcategory slug
    /// (`subcategoryFields.ts`): what the editor adds once the Type names it.
    /// What its page filters by is `FilterTable`. Optional, for an older `portal.json`.
    var subcategorySchema: [String: [String: [Field]]]? = nil
    let sellUnits: [String]
    let basePerUnit: [String: Int]
    let dimensionOf: [String: String]
    let canonical: [String: String]
    let stockReasons: [String]
    let sizeClasses: [String]
    let vehicleByClass: [String: String]
    let deliverySpeeds: [String]
    let addonKinds: [String]
    /// Warranty and installation: the lengths a plan is sold for, in months,
    /// and the ceilings (`WARRANTY_MONTHS`, `MAX_ADDONS`, `ADDON_NAME_MAX`).
    let warrantyMonths: [Int]
    let maxAddons: Int
    let addonNameMax: Int
    let optionNameMax: Int
    let optionValueMax: Int
    let measures: [String]
    let measureBounds: [String: Bounds]
    let maxSizes: Int
    let maxSizeLabel: Int

    static let shared: ListingRules = {
        struct File: Decodable { let editor: ListingRules }
        let data = Bundle.main.resource("portal", "json")
        return (try? JSONDecoder().decode(File.self, from: data))?.editor ?? .fallback
    }()

    static let fallback = ListingRules(
        attributeSchema: [:], sellUnits: ["each"], basePerUnit: ["each": 1], dimensionOf: ["each": "count"], canonical: ["count": "each"],
        stockReasons: ["received", "sold", "damaged", "correction", "returned"], sizeClasses: [], vehicleByClass: [:], deliverySpeeds: [],
        addonKinds: ["other"], warrantyMonths: [6, 12, 24, 36, 48, 60], maxAddons: 10, addonNameMax: 160, optionNameMax: 60, optionValueMax: 120, measures: [], measureBounds: [:], maxSizes: 20, maxSizeLabel: 20
    )

    // MARK: Specification rows (`attributeSchema.ts`)

    /// The department's rows, and with a subcategory that subcategory's own
    /// after them — `fieldsFor(department, sub)`.
    func fields(_ departmentSlug: String?, sub: String? = nil) -> [Field] {
        guard let departmentSlug else { return [] }
        let own = attributeSchema[departmentSlug] ?? []
        guard let sub, let extra = subcategorySchema?[departmentSlug]?[sub] else { return own }
        return own + extra.filter { field in !own.contains { $0.key == field.key } }
    }

    /// The department's field for a key, its own or one of its
    /// subcategories', the department's taking their other names — `fieldFor`.
    func field(_ departmentSlug: String?, key: String) -> Field? {
        guard let departmentSlug else { return nil }
        let own = (attributeSchema[departmentSlug] ?? []).first { $0.key == key }
        let sub = (subcategorySchema?[departmentSlug] ?? [:]).keys.sorted()
            .lazy.compactMap { self.subcategorySchema?[departmentSlug]?[$0]?.first { $0.key == key } }.first
        if var own, own.aliases == nil, let aliases = sub?.aliases {
            own.aliases = aliases
            return own
        }
        return own ?? sub
    }

    /// The subcategory a Type answer names, in either language — `subOfType`.
    func subOfType(_ departmentSlug: String?, _ type: String?) -> String? {
        let wanted = (type ?? "").trimmingCharacters(in: .whitespaces)
        guard !wanted.isEmpty, let department = ReferenceData.shared.department(slug: departmentSlug) else { return nil }
        return department.subs.first { $0.name.lowercased() == wanted.lowercased() || $0.nameAr == wanted }?.slug
    }

    /// Rows that are not part of this department's schema, kept and shown: a
    /// schema that deletes merchant data on first save is one nobody uses twice.
    func freeFormRows(_ attributes: [ProductAttribute], departmentSlug: String?, sub: String? = nil) -> [ProductAttribute] {
        let known = Set(fields(departmentSlug, sub: sub).map(\.key))
        return attributes.filter { $0.namespace != "reviews" && !$0.isConditionRow && !($0.namespace == "spec" && known.contains($0.key)) }
    }

    /// The schema values written back, everything else exactly as it was; a
    /// blank clears its row rather than storing "".
    func mergeAttributes(_ attributes: [ProductAttribute], departmentSlug: String?, values: [String: String], sub: String? = nil) -> [ProductAttribute] {
        let rest = freeFormRows(attributes, departmentSlug: departmentSlug, sub: sub)
        /* The review score and the condition are kept as they were: neither is
           the specification form's to write (the condition has its own control). */
        let reviews = attributes.filter { $0.namespace == "reviews" || $0.isConditionRow }
        let filled = fields(departmentSlug, sub: sub).compactMap { field -> ProductAttribute? in
            let value = (values[field.key] ?? "").trimmingCharacters(in: .whitespacesAndNewlines)
            return value.isEmpty ? nil : ProductAttribute(namespace: "spec", key: field.key, label: field.label, value: value)
        }
        return reviews + filled + rest
    }

    // MARK: Variant options (`variantOptions.ts`)

    struct OptionPair: Hashable, Sendable {
        var name: String
        var value: String
    }

    /// The pairs as saved: trimmed, a wholly blank row dropped. A half-filled
    /// row is `optionProblem`'s to refuse, never guessed at.
    func optionsRecord(_ pairs: [OptionPair]) -> [String: String] {
        var record: [String: String] = [:]
        for pair in pairs {
            let name = pair.name.trimmingCharacters(in: .whitespaces)
            let value = pair.value.trimmingCharacters(in: .whitespaces)
            if !name.isEmpty && !value.isEmpty { record[name] = value }
        }
        return record
    }

    func optionProblem(_ pairs: [OptionPair]) -> String? {
        var seen = Set<String>()
        for pair in pairs {
            let name = pair.name.trimmingCharacters(in: .whitespaces)
            let value = pair.value.trimmingCharacters(in: .whitespaces)
            if name.isEmpty && value.isEmpty { continue }
            if name.isEmpty || value.isEmpty { return "admin.optionHalf" }
            if name.count > optionNameMax || value.count > optionValueMax { return "admin.optionTooLong" }
            // "Colour" and "colour" would be two rows on the product page.
            if !seen.insert(name.lowercased()).inserted { return "admin.optionDuplicate" }
        }
        return nil
    }

    /// The names whose value differs between at least two variants.
    static func varyingOptionNames(_ variants: [[String: String]]) -> [String] {
        var order: [String] = []
        var values: [String: Set<String>] = [:]
        for options in variants {
            for (name, value) in options.sorted(by: { $0.key < $1.key }) {
                if values[name] == nil { order.append(name) }
                values[name, default: []].insert(value)
            }
        }
        return order.filter { (values[$0]?.count ?? 0) > 1 }
    }

    /// Whether the options tell every variant apart — the condition for
    /// shoppers choosing by option rather than by name.
    static func optionsDistinguish(_ variants: [[String: String]]) -> Bool {
        guard variants.count >= 2 else { return false }
        let varying = varyingOptionNames(variants)
        guard !varying.isEmpty, variants.allSatisfy({ options in varying.allSatisfy { options[$0] != nil } }) else { return false }
        let combos = Set(variants.map { options in varying.map { options[$0] ?? "" }.joined(separator: "\u{1f}") })
        return combos.count == variants.count
    }

    // MARK: The gallery (`galleryProblems` in `productDraft.ts`)

    /// An address a product's gallery can take: an absolute http(s) address,
    /// or one of NetLet's own uploaded photos, stored as its path.
    static func photoUrlProblem(_ url: String) -> String? {
        let value = url.trimmingCharacters(in: .whitespaces)
        if value.isEmpty { return nil }
        let web: Bool = value.range(of: "^https?://\\S+$", options: [.regularExpression, .caseInsensitive]) != nil
        let uploaded: Bool = value.range(of: "^/media/[A-Za-z0-9_-]{16,64}\\.(?:webp|jpg)$", options: .regularExpression) != nil
        if web || uploaded { return nil }
        return "admin.newPhotoUrl"
    }

    /// What the editor's gallery Save would be refused for, row by row: an
    /// address, a video's poster, and more than `maxPhotos` items. A blank row
    /// is left out by the save, so it is neither judged nor counted.
    static func galleryProblems(_ rows: [(url: String, kind: String, posterUrl: String)], maxPhotos: Int) -> (url: [String?], poster: [String?], count: String?) {
        let filled: Int = rows.filter { !$0.url.trimmingCharacters(in: .whitespaces).isEmpty }.count
        let url: [String?] = rows.map { row in photoUrlProblem(row.url) }
        let poster: [String?] = rows.map { row in
            guard row.kind == "video", !row.url.trimmingCharacters(in: .whitespaces).isEmpty else { return nil }
            return photoUrlProblem(row.posterUrl)
        }
        let count: String? = filled > maxPhotos ? "admin.galleryTooMany" : nil
        return (url: url, poster: poster, count: count)
    }

    // MARK: Tags (`tagsProblem` in `productDraft.ts`)

    static let maxTag = 60
    static let maxTags = 40

    /// What the tags box would be refused for, with the figure its sentence
    /// names: one box holds the list, so no length on it holds a tag to its own.
    static func tagsProblem(_ text: String) -> (key: String, max: Int)? {
        let tags: [String] = text.split(separator: ",").map { $0.trimmingCharacters(in: .whitespaces) }.filter { !$0.isEmpty }
        if tags.count > maxTags { return (key: "admin.tooManyTags", max: maxTags) }
        if tags.contains(where: { $0.count > maxTag }) { return (key: "admin.tagTooLong", max: maxTag) }
        return nil
    }

    // MARK: A variant (`variantProblems` in `productDraft.ts`)

    /// What a variant's Save would be refused for, box by box: the server's
    /// own lines, asked first. Keys: title, sku, price, compareAtPrice,
    /// preorderStock. Digits are the caller's to fold first, as the server
    /// reads Latin digits alone.
    static func variantProblems(title: String, sku: String, price: String, compareAt: String, preorder: String, held: Bool,
                                maxSku: Int = 120, maxStock: Int = 1_000_000) -> [String: String] {
        let money = "^[0-9]{1,9}(\\.[0-9]{1,3})?$"
        func isMoney(_ value: String) -> Bool { value.range(of: money, options: .regularExpression) != nil }
        var found: [String: String] = [:]
        if title.trimmingCharacters(in: .whitespaces).isEmpty { found["title"] = "admin.variantNeedName" }
        if sku.trimmingCharacters(in: .whitespaces).count > maxSku { found["sku"] = "admin.newTooLong" }
        let typed = price.trimmingCharacters(in: .whitespaces)
        if typed.isEmpty { found["price"] = "admin.newPriceRequired" } else if !isMoney(typed) { found["price"] = "admin.newPriceShape" }
        let was = compareAt.trimmingCharacters(in: .whitespaces)
        if !was.isEmpty && !isMoney(was) { found["compareAtPrice"] = "admin.newPriceShape" }
        let allowance = preorder.trimmingCharacters(in: .whitespaces)
        if allowance.range(of: "^[0-9]+$", options: .regularExpression) == nil || (Int(allowance) ?? Int.max) > maxStock {
            found["preorderStock"] = "admin.newStockShape"
        } else if held && (Int(allowance) ?? 0) > 0 {
            found["preorderStock"] = "fulfilment.noPreorder"
        }
        return found
    }

    // MARK: Stock (`stockMoves.ts`)

    /// Received and returned add, sold and damaged take away, a correction goes
    /// either way, and nothing is recorded for a change of nothing.
    static func stockMoveProblem(_ delta: Int, reason: String) -> String? {
        if delta == 0 { return "stock.zeroChange" }
        if (reason == "received" || reason == "returned") && delta < 0 { return "stock.wrongDirection" }
        if (reason == "sold" || reason == "damaged") && delta > 0 { return "stock.wrongDirection" }
        return nil
    }

    // MARK: Units (`units.ts`)

    /// A step the shop can sell: a counted product in ones, a measured one in
    /// a whole number of grams or millilitres, so the arithmetic stays exact.
    func isValidMeasure(unit: String, step: Double) -> Bool {
        guard sellUnits.contains(unit), step.isFinite, step > 0 else { return false }
        guard dimensionOf[unit] != "count" else { return step == 1 }
        let base = step * Double(basePerUnit[unit] ?? 1)
        return base.rounded() == base
    }

    /// The price per kilo or litre, computed in fils and rounded once; nil for
    /// a counted product, where it is just the price.
    func unitPrice(_ stepPrice: Money, unit: String, step: Double) -> (price: Money, unit: String)? {
        guard isValidMeasure(unit: unit, step: step), let dimension = dimensionOf[unit], dimension != "count",
              let canonical = canonical[dimension], let perCanonical = basePerUnit[canonical] else { return nil }
        let base = Int((step * Double(basePerUnit[unit] ?? 1)).rounded())
        guard base > 0 else { return nil }
        let scaled = stepPrice.fils * perCanonical * 1000 / base
        return (Money(fils: (scaled + 500) / 1000), canonical)
    }

    /// How much `quantity` steps come to, in the unit a grocer's label would
    /// use (`measureOf`): 800 g under a kilo, 1.5 kg from one up, three
    /// decimals at most. Nil for a counted product, where the count says it.
    func measureOf(unit: String, step: Double, quantity: Int) -> (value: Double, unit: String)? {
        guard let dimension = dimensionOf[unit], dimension != "count",
              let canonical = canonical[dimension], let perCanonical = basePerUnit[canonical], perCanonical > 0 else { return nil }
        let base = Int((step * Double(basePerUnit[unit] ?? 1)).rounded()) * quantity
        if base >= perCanonical {
            return ((Double(base) / Double(perCanonical) * 1000).rounded() / 1000, canonical)
        }
        return (Double(base), dimension == "mass" ? "g" : "ml")
    }

    // MARK: Delivery (`vehicle.ts`)

    func vehicle(forSizeClass sizeClass: String?) -> String? {
        sizeClass.flatMap { vehicleByClass[$0] }
    }

    // MARK: Size charts (`sizeGuide.ts`)

    func chartProblem(_ chart: SizeChart) -> String? {
        if chart.measures.isEmpty || Set(chart.measures).count != chart.measures.count || !chart.measures.allSatisfy(measures.contains) { return "sizeGuide.noMeasures" }
        if chart.rows.isEmpty { return "sizeGuide.noRows" }
        if chart.rows.count > maxSizes { return "sizeGuide.tooManyRows" }
        var seen = Set<String>()
        for row in chart.rows {
            let size = row.size.trimmingCharacters(in: .whitespaces)
            if size.isEmpty || size.count > maxSizeLabel { return "sizeGuide.badSize" }
            if !seen.insert(size.lowercased()).inserted { return "sizeGuide.duplicateSize" }
            for measure in chart.measures {
                guard let range = row.range(measure) else { return "sizeGuide.missingRange" }
                let bounds = measureBounds[measure] ?? Bounds(min: 0, max: .infinity)
                if !range.low.isFinite || !range.high.isFinite || range.low > range.high || range.low < bounds.min || range.high > bounds.max { return "sizeGuide.badRange" }
            }
        }
        return nil
    }
}

/// `memberPriceProblem`: a member price is below the shelf and above nothing.
func memberPriceProblem(list: Money?, member: String) -> String? {
    let typed = member.trimmingCharacters(in: .whitespaces)
    guard !typed.isEmpty else { return nil }
    guard let memberPrice = Money(amount: typed), let list else { return "membership.priceInvalid" }
    if memberPrice.fils <= 0 { return "membership.priceZero" }
    if memberPrice.fils >= list.fils { return "membership.priceNotBelow" }
    return nil
}

/// A measured amount written as the web writes a number: whole without a
/// point, otherwise up to three decimals with the trailing zeros dropped —
/// "1.5 kg", never "1.500 kg" — in Latin digits on either page.
enum UnitWording {
    static func number(_ value: Double) -> String {
        if value == value.rounded() { return String(Int(value)) }
        var text = String(format: "%.3f", value)
        while text.hasSuffix("0") { text.removeLast() }
        if text.hasSuffix(".") { text.removeLast() }
        return text
    }
}

