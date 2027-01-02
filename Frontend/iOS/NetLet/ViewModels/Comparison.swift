import Foundation
import Observation

/// The products being compared on this phone — the web's `lib/compareList.ts`.
/// Kept on the phone and never sent to be stored, the browsing history's rule.
@Observable
@MainActor
final class Comparison {
    nonisolated static let key = "netlet.compare"

    private(set) var entries: [CompareRules.Entry]
    private let defaults: UserDefaults

    init(defaults: UserDefaults = .standard) {
        self.defaults = defaults
        let stored = defaults.data(forKey: Self.key).flatMap { try? JSONDecoder().decode([CompareRules.Entry].self, from: $0) } ?? []
        entries = CompareRules.clean(stored)
    }

    var ids: [String] { entries.map(\.id) }

    func holds(_ id: String) -> Bool { entries.contains { $0.id == id } }

    /// Puts a product in; false when there are four already.
    func add(_ product: Product) -> Bool {
        let next = CompareRules.with(entries, CompareRules.entry(product))
        if !next.full { keep(next.list) }
        return !next.full
    }

    func keep(_ list: [CompareRules.Entry]) {
        entries = list
        if list.isEmpty {
            defaults.removeObject(forKey: Self.key)
        } else {
            defaults.set(try? JSONEncoder().encode(list), forKey: Self.key)
        }
    }
}
