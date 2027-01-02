import Foundation

/// What to do first, `inventory.launch` (`Shared/inventory/launch.ts`):
/// NetLet's own list before the shop opens, a store's before it sells. Every
/// step is read off what the shop holds, and only the ones this person can do
/// are sent, so the app decides nothing about it but which comes next.
struct LaunchList: Decodable, Sendable, Equatable {
    struct Step: Decodable, Sendable, Equatable, Identifiable {
        /// Which step, and the end of its words' keys (`launch.step.<key>`).
        let key: String
        let done: Bool
        /// The portal page that does it; nil for one done outside NetLet,
        /// whose note says how.
        let href: String?
        /// Done by this person and now NetLet's turn: a product being checked.
        let waiting: Bool

        var id: String { key }
        var opens: Bool { href.map(PortalPage.draws) ?? false }
    }

    /// "netlet" or "store", which is whose list it is.
    let audience: String
    let steps: [Step]

    /// The step to do next: the first neither done nor waiting on somebody
    /// else (`nextStep`).
    var next: Step? { steps.first { !$0.done && !$0.waiting } }
    /// Whether there is a list to draw at all (`launchLeft`).
    var isLeft: Bool { steps.contains { !$0.done } }
    var doneCount: Int { steps.filter(\.done).count }
}
