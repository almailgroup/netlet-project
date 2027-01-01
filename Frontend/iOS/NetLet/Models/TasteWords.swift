import Foundation

/// What "Picked for you" says it learned from, in the shop's language — the
/// web's `shownTerm` (`Shared/commerce/tasteWords.ts`).
///
/// The taste profile keeps a department and a tag as a lower-case key, and
/// the rail drew the key: the Arabic page read "… home & kitchen، baby، back
/// to school". A term that is a department, or a word that puts a product on
/// exactly one occasion, is said by that department's or occasion's own name;
/// anything else is a seller's own word and stays as they typed it.
enum TasteWords {
    /// The dictionary key to say a term by, or nil to keep it as typed.
    nonisolated static func key(for term: String, departments: [Department], occasions: [Occasion]) -> String? {
        let lowered = term.trimmingCharacters(in: .whitespacesAndNewlines).lowercased()
        if let department = departments.first(where: { $0.name.lowercased() == lowered }) { return department.label }
        let folded = Occasion.fold(term)
        let matches = occasions.filter { occasion in ([occasion.slug] + occasion.tags).map(Occasion.fold).contains(folded) }
        return matches.count == 1 ? matches[0].label : nil
    }

    /// What a card says it was picked for, named the same way (`shownReason`
    /// in tasteWords.ts). A store's name is never looked up: it is a name.
    nonisolated static func reasonKey(_ reason: String, value: String, departments: [Department], occasions: [Occasion]) -> String? {
        reason == "taste.becauseVendor" ? nil : key(for: value, departments: departments, occasions: occasions)
    }
}
