import Foundation

/// What waits, counted by the menu page that clears it — the web's
/// `menuBadges.ts`, rule for rule, tested on its cases.
///
/// The portal's front page lists each queue with something in it ("Orders to
/// pack", "Returns waiting"); the menu says the same beside the page's own
/// link. One list feeds both, so the two cannot disagree: this is only the
/// adding up. A queue's link may carry a view (`/admin/orders?view=toDo`) or
/// name one thing under its page (`/admin/vendors/3`), and each counts toward
/// the page the menu links to; a queue whose page is not in this person's
/// menu counts nowhere.
enum PortalMenuBadges {
    struct Queue: Equatable, Sendable {
        let href: String
        let value: Int
        /// False for a standing level rather than a queue (a shelf sold out):
        /// the front page lists it, the menu does not wear it for good.
        var menu = true
    }

    /// The overview's own link: every page is under its address, and none is its.
    static let front = "/admin"

    /// A link's page: its path, with no view and no place on the page.
    static func page(of href: String) -> String {
        var path = href
        if let cut = path.firstIndex(where: { $0 == "?" || $0 == "#" }) { path = String(path[..<cut]) }
        while path.hasSuffix("/") { path.removeLast() }
        return path.isEmpty ? "/" : path
    }

    /// The menu link a path belongs under: itself, or the longest one above
    /// it — never the overview for a page under it.
    static func menuPage(for path: String, pages: [String]) -> String? {
        var best: String?
        for page in pages {
            let under = path == page || (page != front && path.hasPrefix(page + "/"))
            if under, page.count > (best?.count ?? -1) { best = page }
        }
        return best
    }

    /// How much waits behind each menu page. Pages with nothing are left out.
    static func badges(_ queues: [Queue], pages: [String]) -> [String: Int] {
        var counts: [String: Int] = [:]
        for queue in queues where queue.menu && queue.value > 0 {
            guard let link = menuPage(for: page(of: queue.href), pages: pages) else { continue }
            counts[link, default: 0] += queue.value
        }
        return counts
    }

    /// A count as a badge draws it: past 99 it says "99+", so a badge stays a badge.
    static func text(_ count: Int) -> String { count > 99 ? "99+" : String(count) }

    /// The folded groups as the phone keeps them, and back.
    static func parseFolded(_ stored: String?) -> Set<String> {
        Set((stored ?? "").split(separator: ",").map { $0.trimmingCharacters(in: .whitespaces) }.filter { !$0.isEmpty })
    }

    static func serialiseFolded(_ folded: Set<String>) -> String { folded.sorted().joined(separator: ",") }
}
