import Foundation

/// The portal's menu and the permission model it is filtered by — the web's
/// `ADMIN_MENU` and `Shared/inventory/permissions.ts`, written to
/// `portal.json` by `pnpm ios:resources`, so the app's portal offers exactly
/// the pages the web's does to the same person. A hidden link is a courtesy,
/// never a control: the server refuses whatever the person may not do.
struct PortalRules: Decodable, Sendable {
    struct Link: Decodable, Hashable, Sendable {
        let href: String
        let label: String
        /// Any one of these is enough.
        let need: [String]
        /// A page about one store, for its own people (`storeOnly`): an
        /// administrator works a store's team and papers on its page.
        let storeOnly: Bool

        private enum CodingKeys: String, CodingKey { case href, label, need, storeOnly }

        init(from decoder: Decoder) throws {
            let container = try decoder.container(keyedBy: CodingKeys.self)
            href = try container.decode(String.self, forKey: .href)
            label = try container.decode(String.self, forKey: .label)
            if let one = try? container.decode(String.self, forKey: .need) {
                need = [one]
            } else {
                need = try container.decode([String].self, forKey: .need)
            }
            storeOnly = (try container.decodeIfPresent(Bool.self, forKey: .storeOnly)) ?? false
        }
    }

    struct Group: Decodable, Hashable, Sendable {
        let label: String?
        let links: [Link]
    }

    /// What the products list may do to many at once (`productBulk.ts`).
    struct Bulk: Decodable, Sendable {
        let actions: [String]
        let limit: Int
        let minPercent: Double
        let maxPercent: Double
        let maxRestock: Int
        /// The longest brand "Set brand" takes (`BRAND_MAX`).
        let maxBrand: Int?

        func percentProblem(_ percent: Double) -> Bool { !(percent.isFinite && percent != 0 && percent >= minPercent && percent <= maxPercent) }
        func restockProblem(_ amount: Int) -> Bool { !(amount >= 1 && amount <= maxRestock) }
        /// `brandProblem`: a brand is shown to every shopper, so it is held to a
        /// length and the contact rule, as the server holds it.
        func brandProblem(_ brand: String) -> Bool {
            let name = brand.trimmingCharacters(in: .whitespacesAndNewlines)
            return name.isEmpty || name.count > (maxBrand ?? 60) || !ContactFilter.findings(name).isEmpty
        }
    }

    let menu: [Group]
    let ranks: [String: Int]
    let needs: [String: String]
    let adminOnly: [String]
    let courier: [String]
    /// What an administrator may grant one account on its own (`GRANTABLE`, 3.3.9).
    var grantable: [String]?
    var bulk: Bulk?
    /// Where a line may move from each state (`nextStates`).
    var fulfilment: [String: [String]]?
    var settlement: Settlement?
    var maxBankReference: Int?
    /// How long a store's payouts wait after its payout account changes (`PAYOUT_HOLD_HOURS`).
    var payoutHoldHours: Int?
    var badges: BadgeRules?
    var money: MoneyRules?
    var guides: GuideLimits?
    var occasions: OccasionLimits?
    /// NetLet's team: which capabilities each area opens and the ready-made roles.
    var team: TeamRules?
    /// A store's answer to a set made with its products (`bundleAnswerProblem`).
    var bundles: BundleRules?
    /// The kinds of act the audit trail is narrowed by (`AUDIT_AREAS`).
    var auditAreas: [String]?
    /// The orders the products list can be read in (`PRODUCT_SORTS`), the first its default.
    var productSorts: [String]?
    /// The portal's search: what it finds and what each kind's desk asks (`portalSearch.ts`).
    var search: SearchRules?

    struct SearchRules: Decodable, Sendable {
        let kinds: [String]
        let needs: [String: [String]]
        let minimum: Int
        let maximum: Int
    }
    /// How many requests the returns desk reads at once (`RETURN_DESK_PAGE`).
    var returnDeskPage: Int?
    /// How many claims the warranty desk reads at once (`WARRANTY_DESK_PAGE`).
    var warrantyDeskPage: Int?
    /// How many claims the damage desk reads at once (`CLAIM_PAGE`).
    var claimPage: Int?

    /// `Shared/inventory/team.ts`: the areas in their order, what each opens,
    /// the ready-made roles' areas and the limits a role is held to.
    struct TeamRules: Decodable, Sendable {
        let areas: [String]
        let capabilities: [String: [String]]
        let ready: [String: [String]]
        let readyOrder: [String]
        let nameMax: Int
        let maxRoles: Int
        /// The longest name a full administrator gives a team member (`TEAM_MEMBER_NAME_MAX`).
        let memberNameMax: Int?

        /// `areasAllow`: may a member holding these areas do this?
        func allows(_ areas: [String], _ capability: String) -> Bool {
            areas.contains { capabilities[$0]?.contains(capability) == true }
        }

        /// `roleProblems`: what is wrong with a role as typed, by field
        /// (`name`, `nameAr`, `areas`) — a role NetLet makes needs a name in one
        /// language at least, a ready-made one may keep its own, and every role
        /// opens one area at least.
        func problems(name: String, nameAr: String, areas chosen: [String], ready: Bool) -> [String: String] {
            let squash = { (text: String) in text.split(whereSeparator: \.isWhitespace).joined(separator: " ") }
            let english = squash(name), arabic = squash(nameAr)
            var found: [String: String] = [:]
            if !ready && english.isEmpty && arabic.isEmpty { found["name"] = "team.nameNeeded" }
            if english.count > nameMax { found["name"] = "team.nameTooLong" }
            if arabic.count > nameMax { found["nameAr"] = "team.nameArTooLong" }
            if !chosen.contains(where: { areas.contains($0) }) { found["areas"] = "team.areasNeeded" }
            return found
        }
    }

    /// How long after the sale a seller's money comes due (`SETTLEMENT_DAYS`).
    struct Settlement: Decodable, Sendable {
        let cod: Int
        let cardMin: Int
        let cardMax: Int
    }

    func nextStates(_ state: String) -> [String] { fulfilment?[state] ?? [] }

    static let shared: PortalRules = {
        let data = Bundle.main.resource("portal", "json")
        return (try? JSONDecoder().decode(PortalRules.self, from: data))
            ?? PortalRules(menu: [], ranks: ["staff": 0, "manager": 1, "owner": 2], needs: [:], adminOnly: [], courier: ["delivery.view", "delivery.move"])
    }()

    init(menu: [Group], ranks: [String: Int], needs: [String: String], adminOnly: [String], courier: [String]) {
        self.menu = menu
        self.ranks = ranks
        self.needs = needs
        self.adminOnly = adminOnly
        self.courier = courier
    }

    /// `can`: an administrator reaches everything, a delivery company's
    /// people their board, and a store's people their own store at their rank.
    func can(_ actor: SellerIdentity, _ capability: String, vendorId: Int? = nil) -> Bool {
        /* Which devices carry an administrator's rights is the owner's alone. */
        if capability == "platform.devices" { return actor.kind == "admin" && actor.owner == true && actor.team == nil }
        /* A full administrator may do anything; a member of NetLet's team what
           their role's areas open, across every store. A rules file without the
           team's areas opens nothing to a member rather than everything. */
        if actor.kind == "admin" {
            guard let seat = actor.team else { return true }
            return team?.allows(seat.areas, capability) ?? false
        }
        /* One capability an administrator granted on its own (3.3.9), and
           only one the rules let be granted. */
        if actor.grants?.contains(capability) == true, grantable?.contains(capability) == true { return true }
        switch actor.kind {
        case "courier": return courier.contains(capability)
        case "vendor":
            if adminOnly.contains(capability) { return false }
            if let vendorId, vendorId != actor.vendorId { return false }
            guard let needed = needs[capability], let role = actor.role else { return false }
            return (ranks[role] ?? -1) >= (ranks[needed] ?? Int.max)
        default: return false
        }
    }

    /// `searchableKinds`: what this person's search finds, in the order drawn.
    func searchableKinds(_ actor: SellerIdentity) -> [String] {
        guard let search else { return [] }
        return search.kinds.filter { canAny(actor, search.needs[$0] ?? []) }
    }

    func canAny(_ actor: SellerIdentity, _ capabilities: [String]) -> Bool {
        let own = actor.kind == "vendor" ? actor.vendorId : nil
        return capabilities.contains { can(actor, $0, vendorId: own) }
    }

    /// The menu this person may use, keeping only pages the app draws.
    func menu(for actor: SellerIdentity) -> [Group] {
        menu.map { group in
            Group(label: group.label, links: group.links.filter {
                PortalPage.draws($0.href) && !($0.storeOnly && actor.kind == "admin") && canAny(actor, $0.need)
            })
        }
        .filter { !$0.links.isEmpty }
    }
}

/// A page of the portal the app draws, read off the web address that names
/// it, so a link, a tile and the menu all agree on what opens natively. An
/// address the app does not draw is nil, and nothing offers it.
enum PortalPage: Hashable, Sendable {
    case home
    /// `query` is the words a search result brought (`?q=`), here and on the desks below.
    case products(vendorId: Int?, query: String? = nil)
    case newProduct(vendorId: Int?)
    case product(Int)
    /// The orders desk; `view` is a stage to open on (`?view=toDo`, `sellerDesk.ts`),
    /// and `open` an order to open on it (`?open=`, the portal search's press).
    case orders(view: String?, query: String? = nil, open: Int? = nil)
    case stock
    /// How many opened each product, in the app or on the website (migration 0084).
    case views
    case offers
    case returns(query: String? = nil)
    /// Warranty claims on things that stopped working (migration 0072).
    case warranty
    case team
    case payouts
    case bundles
    case importProducts
    case dispatch
    case claims
    case fulfilment
    case ads
    /// Stores asking to be among the home page's first products (`sponsorRequests.ts`).
    case sponsored
    case review
    case applications
    case people(query: String? = nil)
    /// The trail, narrowed to one store when a store's page opened it (`?vendor=`).
    case audit(vendorId: Int?)
    case fraud
    case features
    case subscriptions
    case vendors(query: String? = nil)
    case newVendor
    case vendor(Int)
    case finance
    case invoices
    case promotions(query: String? = nil)
    case affiliates
    /// Stores' rates and their proposals (3.3.2, 3.3.9).
    case commission
    case membership
    case support
    /// One conversation in NetLet's inbox — the app's own address for what
    /// the web opens beside the list.
    case supportThread(Int)
    case guides
    /// One guide; nil is a new one (`/admin/guides/new`).
    case guide(Int?)
    case couriers
    /// The owner's authorised devices (`Shared/auth/adminDevice.ts`).
    case devices
    /// NetLet's team: who on NetLet's side opens which part of the panel (`Shared/inventory/team.ts`).
    case staff
    /// The pictures beside the subcategories on Categories (`subcategoryPictures.ts`).
    case subcategoryPictures
    /// The home page's banner: the pictures in its big tile (`homeBanner.ts`).
    case homeBanner
    /// A store's own documents, for its owner (`Shared/inventory/storeDocuments.ts`);
    /// NetLet reads each store's on that store's page.
    case storeDocuments
    /// The ways a store lets its shoppers pay, for its owner and managers
    /// (`Shared/commerce/storePayments.ts`); NetLet keeps each store's on its page.
    case paymentMethods
    /// The seasons and occasions NetLet curates (`Shared/commerce/occasionDesk.ts`).
    case occasions
    /// One of them; nil is a new one, which may start from a calendar occasion (`?from=winter`).
    case occasion(Int?, from: String?)

    init?(_ href: String) {
        let parts = href.split(separator: "?", maxSplits: 1).map(String.init)
        let segments = parts[0].split(separator: "/").map(String.init)
        var query: [String: String] = [:]
        if parts.count > 1 {
            for pair in parts[1].split(separator: "&") {
                let kv = pair.split(separator: "=", maxSplits: 1).map(String.init)
                if kv.count == 2 { query[kv[0]] = kv[1].removingPercentEncoding ?? kv[1] }
            }
        }
        guard segments.first == "admin" else { return nil }
        let rest = Array(segments.dropFirst())
        let vendor = query["vendor"].flatMap(Int.init)
        /* Words a search result brought, trimmed; none is no search. */
        let words = query["q"].map { $0.replacingOccurrences(of: "+", with: " ").trimmingCharacters(in: .whitespaces) }.flatMap { $0.isEmpty ? nil : $0 }
        switch rest.count {
        case 0: self = .home
        case 1 where rest[0] == "products": self = .products(vendorId: vendor, query: words)
        case 2 where rest[0] == "products" && rest[1] == "new": self = .newProduct(vendorId: vendor)
        case 2 where rest[0] == "products":
            guard let id = Int(rest[1]) else { return nil }
            self = .product(id)
        case 2 where rest[0] == "vendors" && rest[1] == "new": self = .newVendor
        case 2 where rest[0] == "vendors":
            guard let id = Int(rest[1]) else { return nil }
            self = .vendor(id)
        case 2 where rest[0] == "support":
            guard let id = Int(rest[1]) else { return nil }
            self = .supportThread(id)
        case 2 where rest[0] == "occasions" && rest[1] == "new": self = .occasion(nil, from: query["from"])
        case 2 where rest[0] == "occasions":
            guard let id = Int(rest[1]) else { return nil }
            self = .occasion(id, from: nil)
        case 2 where rest[0] == "guides" && rest[1] == "new": self = .guide(nil)
        case 2 where rest[0] == "guides":
            guard let id = Int(rest[1]) else { return nil }
            self = .guide(id)
        case 1:
            switch rest[0] {
            case "orders": self = .orders(view: query["view"], query: words, open: query["open"].flatMap(Int.init))
            case "stock": self = .stock
            case "views": self = .views
            case "offers": self = .offers
            case "returns": self = .returns(query: words)
            case "warranty": self = .warranty
            case "team": self = .team
            case "payouts": self = .payouts
            case "bundles": self = .bundles
            case "import": self = .importProducts
            case "dispatch": self = .dispatch
            case "claims": self = .claims
            case "fulfilment": self = .fulfilment
            case "ads": self = .ads
            case "sponsored": self = .sponsored
            case "review": self = .review
            case "applications": self = .applications
            case "people": self = .people(query: words)
            case "audit": self = .audit(vendorId: vendor)
            case "fraud": self = .fraud
            case "features": self = .features
            case "subscriptions": self = .subscriptions
            case "vendors": self = .vendors(query: words)
            case "finance": self = .finance
            case "invoices": self = .invoices
            case "promotions": self = .promotions(query: words)
            case "affiliates": self = .affiliates
            case "commission": self = .commission
            case "membership": self = .membership
            case "support": self = .support
            case "guides": self = .guides
            case "couriers": self = .couriers
            case "devices": self = .devices
            case "staff": self = .staff
            case "subcategory-pictures": self = .subcategoryPictures
            case "home-banner": self = .homeBanner
            case "store-documents": self = .storeDocuments
            case "payment-methods": self = .paymentMethods
            case "occasions": self = .occasions
            default: return nil
            }
        default: return nil
        }
    }

    static func draws(_ href: String) -> Bool { PortalPage(href) != nil }
}

extension SellerIdentity {
    /// Whether this account has a portal at all: a store's people, a
    /// delivery company's, or an administrator.
    /// An employee granted one capability on its own (3.3.9) has a portal too.
    /// An administrator on an install the owner has not authorised still has
    /// one: it is where the install asks to be authorised.
    /// An account whose two-step sign-in is still to be set up has one too:
    /// it is where it is told to set it up.
    var inPortal: Bool { kind == "vendor" || kind == "courier" || kind == "admin" || !(grants ?? []).isEmpty || adminLocked == true || twoStepNeeded != nil }

    /// A portal drawn as nothing but where it stands: an install the owner
    /// has not authorised, or two-step sign-in still to be set up.
    var heldBack: Bool { adminLocked == true || twoStepNeeded != nil }

    func can(_ capability: String, vendorId: Int? = nil) -> Bool {
        PortalRules.shared.can(self, capability, vendorId: vendorId)
    }

    /// The store this person acts for, when they act for one.
    var ownVendor: Int? { kind == "vendor" ? vendorId : nil }
}
