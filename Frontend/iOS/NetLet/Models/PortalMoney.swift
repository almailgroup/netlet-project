import Foundation

/// NetLet's money desks — the finance panel, invoices, codes and gift cards,
/// affiliates and membership — as the web's admin pages read them. Every
/// figure is what the orders froze; nothing here recomputes a rate.

// MARK: - Finance

/// Gross, refunded and net are three figures, never one; commission and what
/// the sellers are owed add up to the net (`Shared/commerce/finance.ts`).
struct FinanceTotals: Decodable, Hashable, Sendable {
    let gross: Money
    let refunded: Money
    let net: Money
    let commission: Money
    let vendorNet: Money
    let paidLines: Int
    let refundedLines: Int

    /// NetLet's cut as a share of the net, to one decimal (`takeRate`).
    var takeRate: String? {
        guard net.fils > 0 else { return nil }
        let tenths = (commission.fils * 1000) / net.fils
        return tenths % 10 == 0 ? "\(tenths / 10)" : "\(Double(tenths) / 10)"
    }
}

struct SellerTotals: Decodable, Hashable, Sendable {
    var vendorId: Int? = nil
    let vendorName: String
    let gross: Money
    let refunded: Money
    let net: Money
    let commission: Money
    let vendorNet: Money
    let paidLines: Int
    let refundedLines: Int
}

struct MonthTotals: Decodable, Hashable, Sendable {
    /// "2026-10", in UTC, which the page says.
    let month: String
    let gross: Money
    let refunded: Money
    let net: Money
    let commission: Money
    let vendorNet: Money
    let paidLines: Int
    let refundedLines: Int
}

struct FinanceReport: Decodable, Sendable {
    let totals: FinanceTotals
    let vendors: [SellerTotals]
    let months: [MonthTotals]
    var truncated: Bool = false
}

/// What each seller is owed, week by week (Sunday to Saturday).
struct WeeklyPayouts: Decodable, Sendable {
    struct Seller: Decodable, Hashable, Sendable {
        struct Week: Decodable, Hashable, Sendable {
            let weekStart: String
            let gross: Money
            let refunded: Money
            let commission: Money
            let owed: Money
            let lines: Int
        }

        var vendorId: Int? = nil
        let vendorName: String
        let weeks: [Week]
        let owed: Money
    }

    let vendors: [Seller]
    let owed: Money
}

/// A shopper's points, or an affiliate's commission, waiting to be paid.
struct CashOut: Decodable, Identifiable, Hashable, Sendable {
    let id: Int
    var name: String? = nil
    /// Nil for an account made with a phone alone (migration 0077).
    let email: String?
    /// Who it is when there is no email; absent from an older server.
    var phone: String? = nil
    /// "points" or "affiliate", paid at different rates.
    let pot: String
    let points: Int
    let value: Money
    let requestedAt: Date
}

struct Settled: Decodable, Sendable {
    let settled: Bool
}

// MARK: - Invoices

struct InvoiceListRow: Decodable, Identifiable, Hashable, Sendable {
    let number: String
    /// "invoice" or "credit_note".
    let kind: String
    let total: Money
    let issuedAt: Date
    let orderReference: String

    var id: String { number }
}

struct InvoicePage: Decodable, Sendable {
    let rows: [InvoiceListRow]
    let total: Int
    let page: Int
    let pageSize: Int
}

// MARK: - Codes and gift cards

struct DiscountCode: Decodable, Identifiable, Hashable, Sendable {
    let id: Int
    let code: String
    /// "percent" or "fixed".
    let kind: String
    let value: String
    var minSpend: String? = nil
    var endsAt: Date? = nil
    var maxRedemptions: Int? = nil
    var perShopper: Int = 1
    var used: Int = 0
    /// What it covers and who pays (migration 0074): "order", "store" or
    /// "products"; the store; "netlet" or "store".
    var scope: String = "order"
    var vendorId: Int? = nil
    var vendorName: String? = nil
    var fundedBy: String = "netlet"
    var productIds: [Int] = []

    private enum CodingKeys: String, CodingKey {
        case id, code, kind, value, minSpend, endsAt, maxRedemptions, perShopper, used
        case scope, vendorId, vendorName, fundedBy, productIds
    }

    /// Written out because a synthesised decoder requires every non-optional
    /// key, default or not: a list from before 0074 carries no scope, and is an
    /// order-wide code NetLet pays for.
    init(from decoder: Decoder) throws {
        let c = try decoder.container(keyedBy: CodingKeys.self)
        id = try c.decode(Int.self, forKey: .id)
        code = try c.decode(String.self, forKey: .code)
        kind = try c.decode(String.self, forKey: .kind)
        value = try c.decode(String.self, forKey: .value)
        minSpend = try c.decodeIfPresent(String.self, forKey: .minSpend)
        endsAt = try c.decodeIfPresent(Date.self, forKey: .endsAt)
        maxRedemptions = try c.decodeIfPresent(Int.self, forKey: .maxRedemptions)
        perShopper = try c.decodeIfPresent(Int.self, forKey: .perShopper) ?? 1
        used = try c.decodeIfPresent(Int.self, forKey: .used) ?? 0
        scope = try c.decodeIfPresent(String.self, forKey: .scope) ?? "order"
        vendorId = try c.decodeIfPresent(Int.self, forKey: .vendorId)
        vendorName = try c.decodeIfPresent(String.self, forKey: .vendorName)
        fundedBy = try c.decodeIfPresent(String.self, forKey: .fundedBy) ?? "netlet"
        productIds = try c.decodeIfPresent([Int].self, forKey: .productIds) ?? []
    }
}

struct GiftCardRow: Decodable, Identifiable, Hashable, Sendable {
    let id: Int
    let code: String
    let initialBalance: Money
    let remaining: Money
    var expiresAt: Date? = nil
    var note: String? = nil
}

struct Vouchers: Decodable, Sendable {
    let codes: [DiscountCode]
    let cards: [GiftCardRow]
    /// How many there are, matching the search: each list is the newest
    /// hundred. Optional, for a recording from before they were sent.
    var codeCount: Int? = nil
    var cardCount: Int? = nil
}

struct MintedCard: Decodable, Sendable {
    let code: String
}

// MARK: - Affiliates

struct AffiliateRow: Decodable, Identifiable, Hashable, Sendable {
    let id: Int
    /// Nil for an account made with a phone alone (migration 0077).
    let email: String?
    var name: String? = nil
    /// Who it is when there is no email; absent from an older server.
    var phone: String? = nil
    let code: String
    let displayName: String
    var channel: String? = nil
    /// active or suspended — or pending, an application left from before joining was instant.
    let status: String
    let createdAt: Date
    var paidOrders: Int = 0
    /// Points a member's links earned, net of returns.
    var points: Int = 0
    /// The old programme's money, net of refunds.
    let earned: Money
}

struct AffiliatePage: Decodable, Sendable {
    let rows: [AffiliateRow]
    let total: Int
    let page: Int
    let pageSize: Int
    /// How many members are in each state ("pending", "active", "suspended")
    /// over the words typed; absent from an older server.
    var counts: [String: Int]? = nil
}

// MARK: - Membership

struct MembershipGrant: Decodable, Identifiable, Hashable, Sendable {
    let id: Int
    /// Nil for an account made with a phone alone (migration 0077).
    let email: String?
    /// Who it is for when there is no email to say it; absent from an older server.
    var name: String? = nil
    var phone: String? = nil
    let startsAt: Date
    let endsAt: Date
    var cancelledAt: Date? = nil
    var note: String? = nil
    let active: Bool

    /// How the desk names the account: its email, or else its number as
    /// people read one (`shownPhone`), or else its name.
    var who: String { AccountNaming.contact(email: email, phone: phone) ?? name ?? "" }

    /// ended, active, queued or over.
    func state(now: Date = Date()) -> String {
        if cancelledAt != nil { return "ended" }
        if active { return "active" }
        return startsAt > now ? "queued" : "over"
    }
}

struct MembershipPage: Decodable, Sendable {
    let rows: [MembershipGrant]
    let total: Int
    let page: Int
    let pageSize: Int
    /// How many grants each view holds over the words typed; absent from an older server.
    var counts: MembershipCounts? = nil
}

struct MembershipCounts: Decodable, Sendable {
    let current: Int
    let all: Int
}

struct MembershipTerms: Decodable, Sendable {
    var freeDeliveryOver: String? = nil
    /// The price of a month in NetLet points; 0 is not for sale. Absent from
    /// a recording made before membership could be bought.
    var pointsPerMonth: Int? = nil
}

struct MembershipReport: Decodable, Sendable {
    let members: Int
    let orders: Int
    let waived: Money
}

struct GrantedMembership: Decodable, Sendable {
    let endsAt: Date
}

extension PortalRules {
    /// The money desks' limits (`affiliate.ts`, `membership.ts`, `vouchers.ts`).
    struct MoneyRules: Decodable, Sendable {
        let maxAffiliatePercent: Double
        let maxGrantMonths: Int
        let maxGrantNote: Int
        let voucherKinds: [String]
    }
}

extension API {
    static let financeReport = Procedure<NoInput, FinanceReport>(query: "finance.report")
    static let weeklyPayouts = Procedure<NoInput, WeeklyPayouts>(query: "finance.payouts")
    static let pendingCashOuts = Procedure<NoInput, [CashOut]>(query: "rewards.pendingCashOuts")

    struct CashOutEntry: Encodable, Sendable {
        let entryId: Int
    }

    static let settleCashOut = Procedure<CashOutEntry, Settled>(mutation: "rewards.settleCashOut")

    struct InvoiceQuery: Encodable, Sendable {
        var page: Int?
        var query: String?
    }

    static let invoiceList = Procedure<InvoiceQuery, InvoicePage>(query: "invoices.list")

    /// `q` finds a code by its letters, or a gift card by its code or note.
    struct VoucherQuery: Encodable, Sendable {
        var q: String?
    }

    static let vouchers = Procedure<VoucherQuery, Vouchers>(query: "orders.vouchers")

    struct DiscountCodeInput: Encodable, Sendable {
        let code: String
        let kind: String
        let value: String
        let minSpend: OrNull<String>
        /// A bare day, the end of that Kuwaiti day.
        let endsAt: OrNull<String>
        let maxRedemptions: OrNull<Int>
        let perShopper: Int
        /// What it covers and who pays (0074). A store's own are always its own.
        let scope: String
        let vendorId: OrNull<Int>
        let fundedBy: String
        let productIds: [Int]
    }

    static let saveDiscountCode = Procedure<DiscountCodeInput, Acknowledged>(mutation: "orders.saveDiscountCode")

    struct GiftCardInput: Encodable, Sendable {
        let amount: String
        let note: OrNull<String>
        let expiresAt: OrNull<String>
    }

    static let createGiftCard = Procedure<GiftCardInput, MintedCard>(mutation: "orders.createGiftCard")

    /// The programme's members: one state of them, nil for all, and the
    /// words they are narrowed by — the name a member is shown by, the
    /// account's name or email, or a share code.
    struct AffiliateQuery: Encodable, Sendable {
        var page: Int?
        var status: String? = nil
        var query: String? = nil
    }

    static let affiliateList = Procedure<AffiliateQuery, AffiliatePage>(query: "affiliates.list")

    struct AffiliateUpdate: Encodable, Sendable {
        let affiliateId: Int
        var status: String?
    }

    static let updateAffiliate = Procedure<AffiliateUpdate, Acknowledged>(mutation: "affiliates.update")

    struct MembershipQuery: Encodable, Sendable {
        let current: Bool
        var query: String? = nil
        var page: Int?
    }

    static let membershipList = Procedure<MembershipQuery, MembershipPage>(query: "membership.list")
    static let membershipTerms = Procedure<NoInput, MembershipTerms>(query: "membership.terms")
    static let membershipReport = Procedure<NoInput, MembershipReport>(query: "membership.report")

    struct FreeOver: Encodable, Sendable {
        let freeDeliveryOver: OrNull<String>
    }

    static let setMembershipTerms = Procedure<FreeOver, Acknowledged>(mutation: "membership.setTerms")

    struct PointsPrice: Encodable, Sendable {
        let pointsPerMonth: String
    }

    struct PointsPriceSet: Decodable, Sendable {
        let pointsPerMonth: Int
    }

    static let setMembershipPointsPrice = Procedure<PointsPrice, PointsPriceSet>(mutation: "membership.setPointsPrice")

    struct Grant: Encodable, Sendable {
        /// An account's email, or its Kuwaiti mobile.
        let account: String
        let months: Int
        let note: String?
    }

    static let grantMembership = Procedure<Grant, GrantedMembership>(mutation: "membership.grant")
    static let endMembership = Procedure<RowId, Acknowledged>(mutation: "membership.end")
}
