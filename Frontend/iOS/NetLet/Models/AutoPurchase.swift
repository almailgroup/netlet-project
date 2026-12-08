import Foundation

/// Auto purchase (migration 0095): products a shopper chose, ordered for them
/// at a Kuwaiti hour, once or repeating, paid the way the account pays by
/// default. The rule is `Shared/commerce/autoPurchase.ts`; this is the little
/// of it the app has to know before it asks — the hours, the first one
/// offered, what a schedule may not be — tested on the TypeScript's own cases.
enum AutoSchedule {
    /// The repeats offered, in order (`AUTO_REPEATS`).
    static var repeats: [String] {
        ReferenceData.shared.rules.accountRules.autoRepeats ?? ["once", "daily", "weekly", "biweekly", "monthly"]
    }
    static var maxQuantity: Int { ReferenceData.shared.rules.accountRules.maxAutoQuantity ?? 20 }
    static var maxAheadDays: Int { ReferenceData.shared.rules.accountRules.maxAutoAheadDays ?? 90 }
    static var nameMax: Int { ReferenceData.shared.rules.accountRules.autoNameMax ?? 80 }

    private static let kuwait = TimeZone(identifier: "Asia/Kuwait")!
    private static var calendar: Calendar {
        var calendar = Calendar(identifier: .gregorian)
        calendar.timeZone = kuwait
        return calendar
    }

    /// The instant a Kuwaiti day and hour begin: "2026-12-10", 9 → 06:00 UTC.
    static func slotAt(day: String, hour: Int) -> Date? {
        let parts = day.split(separator: "-").compactMap { Int($0) }
        guard parts.count == 3, (0...23).contains(hour) else { return nil }
        let components = DateComponents(year: parts[0], month: parts[1], day: parts[2], hour: hour)
        guard let date = calendar.date(from: components) else { return nil }
        // "2026-02-31" is not a day: the calendar would roll it into March.
        let back = calendar.dateComponents([.year, .month, .day], from: date)
        guard back.year == parts[0], back.month == parts[1], back.day == parts[2] else { return nil }
        return date
    }

    /// The Kuwaiti day (`yyyy-mm-dd`) and hour an instant falls in.
    static func slotOf(_ when: Date) -> (day: String, hour: Int) {
        let parts = calendar.dateComponents([.year, .month, .day, .hour], from: when)
        let day = String(format: "%04d-%02d-%02d", parts.year ?? 0, parts.month ?? 0, parts.day ?? 0)
        return (day, parts.hour ?? 0)
    }

    /// A Kuwaiti day as the server wants it.
    static func dayText(_ when: Date) -> String { slotOf(when).day }

    /// The first hour offered: the next whole hour, or 9 tomorrow when it is late (`suggestedSlot`).
    static func suggested(now: Date = Date()) -> (day: String, hour: Int) {
        let here = slotOf(now)
        if here.hour < 21 { return (here.day, here.hour + 1) }
        let tomorrow = now.addingTimeInterval(86_400)
        return (slotOf(tomorrow).day, 9)
    }

    /// What is wrong with a schedule, as the server's message key, or nil (`scheduleProblem`).
    static func problem(repeat cadence: String, day: String, hour: Int, now: Date = Date()) -> String? {
        guard repeats.contains(cadence) else { return "auto.badRepeat" }
        guard (0...23).contains(hour) else { return "auto.badHour" }
        guard let at = slotAt(day: day, hour: hour) else { return "auto.badDate" }
        if at <= now { return "auto.tooSoon" }
        if at.timeIntervalSince(now) > Double(maxAheadDays) * 86_400 { return "auto.tooFar" }
        return nil
    }

    /// A name as kept: trimmed, single-spaced, blank as none (`cleanPlanName`).
    static func cleanName(_ name: String) -> String? {
        let trimmed = name.split(whereSeparator: \.isWhitespace).joined(separator: " ")
        return trimmed.isEmpty ? nil : trimmed
    }

    static func nameProblem(_ name: String) -> String? {
        (cleanName(name)?.count ?? 0) > nameMax ? "auto.nameTooLong" : nil
    }

    /// What each repeat is called.
    static func repeatKey(_ cadence: String) -> String { "auto.repeat.\(cadence)" }
}

/// `autoPurchase.mine`.
struct AutoPlans: Decodable, Sendable {
    /// False until migration 0095 is pasted.
    let ready: Bool
    /// The way the account pays by default; nil while the shop takes none.
    let payment: String?
    let plans: [AutoPlan]
}

struct AutoPlan: Decodable, Identifiable, Hashable, Sendable {
    let id: Int
    let name: String?
    /// once, daily, weekly, biweekly or monthly (`repeat` on the wire, a word Swift keeps).
    let cadence: String
    let runHour: Int
    let anchorDay: Int
    let nextRunAt: Date?
    /// active, paused or done.
    let status: String
    let pausedReason: String?
    let address: PlanAddress?
    let items: [Item]
    let estimate: Money
    let runs: [Run]

    struct PlanAddress: Decodable, Hashable, Sendable {
        let id: Int
        let label: String
    }

    struct Item: Decodable, Identifiable, Hashable, Sendable {
        let id: Int
        let variantId: Int?
        let productHandle: String?
        let title: String
        let titleAr: String?
        let variantTitle: String?
        let image: String?
        let quantity: Int
        let priceCeiling: Money
        let priceNow: Money?
        /// Why the next run would leave it out, or nil when it goes in.
        let leftOut: String?

        /// Its title in the page's language, the English where there is no Arabic (`itemTitle`).
        func shownTitle(arabic: Bool) -> String {
            if arabic, let titleAr, !titleAr.trimmingCharacters(in: .whitespaces).isEmpty { return titleAr }
            return title
        }

        var variantLabel: String? {
            guard let variantTitle, variantTitle != "Default", !variantTitle.isEmpty else { return nil }
            return variantTitle
        }
    }

    struct Run: Decodable, Hashable, Sendable {
        let dueAt: Date
        let ranAt: Date
        /// placed, partial, skipped or refused.
        let outcome: String
        let orderReference: String?
        let skipped: [LeftOut]
    }

    struct LeftOut: Decodable, Hashable, Sendable {
        let item: Int
        let title: String
        /// A left-out reason (priceRose, soldOut…), or an order's refusal key.
        let reason: String
    }

    private enum CodingKeys: String, CodingKey {
        case id, name, cadence = "repeat", runHour, anchorDay, nextRunAt, status, pausedReason, address, items, estimate, runs
    }

    /// What a run left out, named as the plan's item is now, in the page's
    /// language; the run's own English title for an item since removed (`leftOutTitle`).
    func leftOutTitle(_ entry: LeftOut, arabic: Bool) -> String {
        items.first { $0.id == entry.item }?.shownTitle(arabic: arabic) ?? entry.title
    }

    /// Its name, else its product, else its first and "and more", in the page's language — the web's `planTitle`.
    @MainActor
    func title(_ language: LanguageSettings) -> String {
        if let name { return name }
        guard let first = items.first else { return language.t("auto.title") }
        let shown = first.shownTitle(arabic: language.current == .ar)
        return items.count == 1 ? shown : language.t("auto.untitled", ["product": shown])
    }
}

/// `autoPurchase.overview`, an administrator's.
struct AutoPurchaseOverview: Decodable, Sendable {
    let ready: Bool
    let active: Int
    let paused: Int
    let due: Int
    /// When the hourly scheduler last called, or nil.
    let lastTick: Date?
    let scheduled: Bool
}

/// `autoPurchase.runDue`.
struct AutoPurchaseRun: Decodable, Sendable {
    let due: Int
    let placed: Int
    let partial: Int
    let skipped: Int
    let refused: Int
    let paused: Int
}

struct CreatedAutoPurchase: Decodable, Sendable {
    let id: Int
    let nextRunAt: Date?
}

struct AddedToAutoPurchase: Decodable, Sendable {
    let itemId: Int
    let added: Bool
}

extension API {
    struct AutoItemRequest: Encodable, Sendable {
        let variantId: Int
        let quantity: Int
        /// The price of one the page showed: one that moved since is refused (`auto.priceMoved`).
        var expectPrice: String? = nil
    }

    struct NewAutoPurchase: Encodable, Sendable {
        var name: String?
        let cadence: String
        let day: String
        let hour: Int
        /// Nil takes the account's default address.
        var addressId: Int?
        let items: [AutoItemRequest]

        private enum CodingKeys: String, CodingKey {
            case name, cadence = "repeat", day, hour, addressId, items
        }
    }

    struct AddToAutoPurchase: Encodable, Sendable {
        let planId: Int
        let variantId: Int
        let quantity: Int
        var expectPrice: String? = nil
    }

    /// A change to a plan, the server's discriminated union.
    struct AutoPlanChange: Encodable, Sendable {
        enum Action: Sendable {
            case pause, resume, skip, delete
            case rename(String?)
            case address(Int)
            case schedule(cadence: String, day: String, hour: Int)
        }

        let id: Int
        let action: Action

        private enum CodingKeys: String, CodingKey { case id, change }
        private enum ChangeKeys: String, CodingKey { case action, name, addressId, cadence = "repeat", day, hour }

        func encode(to encoder: Encoder) throws {
            var container = encoder.container(keyedBy: CodingKeys.self)
            try container.encode(id, forKey: .id)
            var change = container.nestedContainer(keyedBy: ChangeKeys.self, forKey: .change)
            switch action {
            case .pause: try change.encode("pause", forKey: .action)
            case .resume: try change.encode("resume", forKey: .action)
            case .skip: try change.encode("skip", forKey: .action)
            case .delete: try change.encode("delete", forKey: .action)
            case .rename(let name):
                try change.encode("rename", forKey: .action)
                try change.encode(name, forKey: .name)
            case .address(let addressId):
                try change.encode("address", forKey: .action)
                try change.encode(addressId, forKey: .addressId)
            case .schedule(let cadence, let day, let hour):
                try change.encode("schedule", forKey: .action)
                try change.encode(cadence, forKey: .cadence)
                try change.encode(day, forKey: .day)
                try change.encode(hour, forKey: .hour)
            }
        }
    }

    /// A change to one item of a plan.
    struct AutoItemChange: Encodable, Sendable {
        enum Action: Sendable {
            case quantity(Int)
            /// The price the page showed, so one that moved again is not agreed to.
            case acceptPrice(String)
            case remove
        }

        let id: Int
        let action: Action

        private enum CodingKeys: String, CodingKey { case id, change }
        private enum ChangeKeys: String, CodingKey { case action, quantity, price }

        func encode(to encoder: Encoder) throws {
            var container = encoder.container(keyedBy: CodingKeys.self)
            try container.encode(id, forKey: .id)
            var change = container.nestedContainer(keyedBy: ChangeKeys.self, forKey: .change)
            switch action {
            case .quantity(let quantity):
                try change.encode("quantity", forKey: .action)
                try change.encode(quantity, forKey: .quantity)
            case .acceptPrice(let price):
                try change.encode("acceptPrice", forKey: .action)
                try change.encode(price, forKey: .price)
            case .remove: try change.encode("remove", forKey: .action)
            }
        }
    }

    static let autoPurchases = Procedure<NoInput, AutoPlans>(query: "autoPurchase.mine")
    static let createAutoPurchase = Procedure<NewAutoPurchase, CreatedAutoPurchase>(mutation: "autoPurchase.create")
    static let addToAutoPurchase = Procedure<AddToAutoPurchase, AddedToAutoPurchase>(mutation: "autoPurchase.add")
    static let changeAutoPurchase = Procedure<AutoPlanChange, Acknowledged>(mutation: "autoPurchase.change")
    static let changeAutoPurchaseItem = Procedure<AutoItemChange, Acknowledged>(mutation: "autoPurchase.changeItem")
    static let autoPurchaseOverview = Procedure<NoInput, AutoPurchaseOverview>(query: "autoPurchase.overview")
    static let runDueAutoPurchases = Procedure<NoInput, AutoPurchaseRun>(mutation: "autoPurchase.runDue")
}
