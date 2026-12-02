import Foundation

/// Which lines of the bag are chosen for checkout, on the owner's word — the
/// web's `Shared/commerce/cartChoice.ts`, rule for rule, tested on its cases
/// (`CartChoiceTests`).
///
/// The phone keeps what is *not* chosen, with the bag's id (`CartModel`), and
/// sends it with every read and write of the bag and with the order; the
/// server prices, delivers and places only what it leaves. A line added later
/// is chosen without anybody choosing it. **A set is chosen whole**: its lines
/// are priced as a set only while together. **A line unticked stays in the
/// bag, on the owner's word** — it is only left out of checkout, the total
/// counting what is ticked; it never moves to Saved for later.
enum CartChoice {
    /// A line as the rule needs it: its id, and the set it was added as.
    struct Line: Hashable, Sendable {
        let lineId: String
        var bundleId: String? = nil
    }

    static let maxSkipped = 100

    static func lines(_ items: [CartItem]) -> [Line] {
        items.map { Line(lineId: $0.lineId, bundleId: $0.bundleId) }
    }

    /// Whether a line is one of these sets'.
    private static func inSets(_ line: Line, _ sets: Set<String>) -> Bool {
        guard let set = line.bundleId else { return false }
        return sets.contains(set)
    }

    /// The lines a skip list leaves out, a set whole.
    static func skipped(_ lines: [Line], _ skip: [String]) -> Set<String> {
        let asked = Set(skip)
        let sets = Set(lines.filter { asked.contains($0.lineId) }.compactMap(\.bundleId))
        return Set(lines.filter { line in asked.contains(line.lineId) || inSets(line, sets) }.map(\.lineId))
    }

    static func chosenIds(_ lines: [Line], _ skip: [String]) -> [String] {
        let out = skipped(lines, skip)
        return lines.map(\.lineId).filter { id in !out.contains(id) }
    }

    /// The skip list with only ids the bag still has.
    static func prune(_ lines: [Line], _ skip: [String]) -> [String] {
        let out = skipped(lines, skip)
        return lines.map(\.lineId).filter { id in out.contains(id) }
    }

    /// Choose these lines, or leave them out: the new skip list, a set whole.
    static func choose(_ lines: [Line], _ skip: [String], _ lineIds: [String], chosen: Bool) -> [String] {
        let pressed = Set(lineIds)
        let sets = Set(lines.filter { pressed.contains($0.lineId) }.compactMap(\.bundleId))
        let touched = Set(lines.filter { line in pressed.contains(line.lineId) || inSets(line, sets) }.map(\.lineId))
        let before = skipped(lines, skip)
        return lines.map(\.lineId).filter { id in touched.contains(id) ? !chosen : before.contains(id) }
    }

    /// Only these lines chosen, their sets with them — what Buy now does.
    static func only(_ lines: [Line], _ lineIds: [String]) -> [String] {
        let wanted = Set(lineIds)
        let sets = Set(lines.filter { wanted.contains($0.lineId) }.compactMap(\.bundleId))
        let kept = Set(lines.filter { line in wanted.contains(line.lineId) || inSets(line, sets) }.map(\.lineId))
        return lines.map(\.lineId).filter { id in !kept.contains(id) }
    }

    /// A guest line and the line it became in the account's bag
    /// (`customer.profile.update`'s `merged`).
    struct MergedLine: Decodable, Hashable, Sendable {
        let from: String
        let to: String
    }

    /// What is left out once a guest's bag has joined the account's at sign-in
    /// — `skipAfterMerge`. The guest's lines keep their choice, and a line the
    /// account had alone stays out of a checkout in progress (signing in from
    /// checkout, or after Buy now chose one line); the Cart tab chooses
    /// everything again as it opens.
    static func afterMerge(lines: [MergedLine], all: [String], guestSkip: [String], atCheckout: Bool) -> [String] {
        let left = Set(guestSkip)
        let chosen = Set(lines.filter { !left.contains($0.from) }.map(\.to))
        let out = Set(lines.filter { left.contains($0.from) }.map(\.to))
        let aside = atCheckout || !out.isEmpty
        return Array(all.filter { id in !chosen.contains(id) && (out.contains(id) || aside) }.prefix(maxSkipped))
    }

    enum State: Sendable { case all, none, some }

    /// All, none or some of these lines chosen — a store's circle, or All.
    static func state(_ lines: [Line], _ skip: [String], of lineIds: [String]? = nil) -> State {
        let among = lineIds.map { ids in lines.filter { line in ids.contains(line.lineId) } } ?? lines
        guard !among.isEmpty else { return .none }
        let out = skipped(lines, skip)
        let left = among.filter { line in out.contains(line.lineId) }.count
        return left == 0 ? .all : left == among.count ? .none : .some
    }
}
