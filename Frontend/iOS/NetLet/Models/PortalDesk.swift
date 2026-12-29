import Foundation

/// A page of rows, as every paged portal list answers (`Shared/pagination.ts`).
struct PortalPageOf<Row: Decodable & Sendable>: Decodable, Sendable {
    let rows: [Row]
    let total: Int
    let page: Int
    let pageSize: Int

    var pages: Int { max(1, (total + max(pageSize, 1) - 1) / max(pageSize, 1)) }
}

// MARK: Orders

/// An order on the seller's desk (`orders.forSeller`): the seller's own
/// figure, not the shopper's basket total, since a shared basket's covers a
/// rival's goods.
struct DeskOrder: Decodable, Identifiable, Hashable, Sendable {
    let id: Int
    let reference: String
    let status: String
    let paymentMethod: String?
    let placedAt: Date
    let vendorCount: Int
    let orderTotal: Money
    /// Where it stands on the reader's desk (`Shared/commerce/sellerDesk.ts`):
    /// toDo, onTheWay, toCollect, done or cancelled. Nil from a server before it.
    let stage: String?
    /// How many of the reader's lines are still to be packed.
    let toPack: Int?
    /// What the order was placed at for the reader, whatever became of it
    /// since (`placedTotal`). Nil from a server before it.
    let placedTotal: Money?
    /// The first few things in it the reader may see (`deskPreview`): a
    /// store its own goods alone, what is still to pack first. Nil from a
    /// server before it, when the row is the reference and the figure alone.
    let preview: [Item]?
    /// How many more items there are than `preview` names.
    let moreItems: Int?
    /// How many units the reader's items come to.
    let units: Int?
    /// The name it goes to.
    let deliverTo: String?

    /// One thing in the order, as the order froze its name.
    struct Item: Decodable, Hashable, Sendable {
        let title: String
        let quantity: Int
        /// Today's first photo of the product; nil when it has none or has gone.
        let photoUrl: String?
    }
}

/// A page of the desk, with how many orders are in each stage under the
/// search (`counts`, keyed by `DeskStages.views`; nil from a server before it).
struct DeskOrdersPage: Decodable, Sendable {
    let rows: [DeskOrder]
    let total: Int
    let page: Int
    let pageSize: Int
    let counts: [String: Int]?
}

/// What moving several orders along answered: how many items and orders
/// moved, and each refusal named by its order and its reason's key.
struct DeskMoveResult: Decodable, Sendable {
    struct Refusal: Decodable, Hashable, Sendable {
        let reference: String
        let reason: String
    }

    let lines: Int
    let orders: Int
    let refused: [Refusal]
}

/// The desk's stages in the web's order (`DESK_VIEWS`), and what each is called.
enum DeskStages {
    static let views = ["all", "toDo", "onTheWay", "toCollect", "done", "cancelled"]
    /// The steps several orders can be moved along to at once (`DESK_MOVES`).
    static let moves = ["preparing", "shipped", "delivered"]

    /// Whether an order on the desk has anything still to go along.
    static func movable(_ stage: String?) -> Bool { stage == "toDo" || stage == "onTheWay" }

    /// What a row says the order is worth (`deskTotal`): what is still the
    /// reader's while it is something; once it came to nothing — cancelled or
    /// sent back — what it was placed at, struck through, never "KWD 0"
    /// beside "Cancelled". An order placed at nothing says nothing.
    static func total(_ orderTotal: Money, placed: Money?) -> (amount: Money, struck: Bool) {
        if orderTotal.isZero, let placed, !placed.isZero { return (placed, true) }
        return (orderTotal, false)
    }

    static func label(_ view: String) -> String {
        switch view {
        case "toDo": return "admin.deskToDo"
        case "onTheWay": return "admin.deskOnTheWay"
        case "toCollect": return "admin.deskToCollect"
        case "done": return "admin.deskDone"
        case "cancelled": return "admin.deskCancelled"
        default: return "admin.deskAll"
        }
    }

    /// The number the shopper gave the driver, as a phone dials it: an order
    /// keeps a Kuwaiti number as its eight digits.
    static func dialable(_ phone: String?) -> String? {
        guard let phone else { return nil }
        let digits = phone.filter(\.isASCIIDigitCharacter)
        let full = digits.count == 8 ? "965" + digits : digits
        return (10...15).contains(full.count) && full.first != "0" ? full : nil
    }

    /// `+965 5000 1234`, the way a number is read out (`displayNumber`).
    static func shown(_ digits: String) -> String {
        guard digits.count == 11, digits.hasPrefix("965") else { return "+" + digits }
        let rest = Array(digits.dropFirst(3))
        return "+965 \(String(rest[0..<4])) \(String(rest[4..<8]))"
    }
}

private extension Character {
    var isASCIIDigitCharacter: Bool { isASCII && isNumber }
}

/// How much attention an order wants (3.6.5), and the evidence behind it.
struct OrderRisk: Decodable, Hashable, Sendable {
    struct Flag: Decodable, Hashable, Sendable {
        let signal: String
        let serious: Bool
        let detail: [String: Figure]
    }

    let orderId: Int
    let risk: String
    let flags: [Flag]
}

/// A figure in a signal's evidence: a count or an amount written as a decimal.
enum Figure: Decodable, Hashable, Sendable {
    case number(Double)
    case text(String)

    init(from decoder: Decoder) throws {
        let single = try decoder.singleValueContainer()
        if let number = try? single.decode(Double.self) { self = .number(number) } else { self = .text(try single.decode(String.self)) }
    }

    var written: String {
        switch self {
        case .number(let value): return value.rounded() == value ? String(Int(value)) : String(value)
        case .text(let value): return value
        }
    }
}

/// One order opened on the desk (`orders.forSellerDetail`): the delivery and
/// the lines this person may act on — a seller's own, an administrator's all.
struct DeskOrderDetail: Decodable, Sendable {
    struct Order: Decodable, Hashable, Sendable {
        let id: Int
        let reference: String
        let status: String
        let placedAt: Date
        let contactName: String?
        /// The shopper's number: NetLet's, and a store's that carries its own parcels.
        let contactPhone: String?
        /// Where the receipt went: NetLet's alone, a store is not given it.
        let email: String?
        let paymentMethod: String?
        let addressLine: String?
        let addressNotes: String?
        let deliveryPin: Pin?
        let subscriptionId: Int?

        /// `canRecordCollection`: cash is recorded once, for the basket, while it is still owed.
        var mayRecordCash: Bool { paymentMethod == "cod" && status == "pending_payment" }
    }

    struct Line: Decodable, Identifiable, Hashable, Sendable {
        struct Addon: Decodable, Hashable, Sendable {
            let id: Int
            let label: String
            let price: Money
        }

        struct Destination: Decodable, Hashable, Sendable {
            let label: String
            let addressLine: String?
            let pin: Pin?
        }

        let id: Int
        let productTitle: String
        let variantTitle: String?
        let quantity: Int
        let unitPrice: Money
        let lineTotal: Money
        let fulfilment: String
        let deliveredAt: Date?
        let centreId: Int?
        let addons: [Addon]
        let destination: Destination?

        var variantLabel: String? {
            guard let variantTitle, !variantTitle.isEmpty, variantTitle != "Default" else { return nil }
            return variantTitle
        }

        /// Left the shelf, so a delivery company may be asked to pay for damage.
        var mayClaim: Bool { fulfilment == "shipped" || fulfilment == "delivered" || (fulfilment == "returned" && deliveredAt != nil) }
    }

    let scope: String?
    let order: Order
    let lines: [Line]
}

struct CashRecorded: Decodable, Sendable {
    let recorded: Bool
}

// MARK: Stock

/// A variant at or under its own reorder point (`inventory.lowStock`).
struct LowStockRow: Decodable, Identifiable, Hashable, Sendable {
    let variantId: Int
    let variantTitle: String
    let stock: Int
    let lowStockAt: Int?
    let productId: Int
    let productTitle: String
    let vendorName: String?
    let waiting: Int
    /// How many the vendor will still promise ahead of stock.
    let preorderStock: Int?
    /// Units sold over the last four weeks, which gives the shelf its pace.
    let soldLately: Int?
    /// The product's first photograph, on the owner's word; absent from an older server.
    var photoUrl: String? = nil

    var id: Int { variantId }

    var state: ShelfState { ShelfState(stock: stock, reorderAt: lowStockAt, preorderStock: preorderStock ?? 0) }
    var daysOfCover: Int? { DashboardRules.daysOfCover(stock: stock, soldLast28: soldLately ?? 0) }
    var suggestedReorderAt: Int? { DashboardRules.reorderFor(soldLast28: soldLately ?? 0) }
}

/// The stock page's list (`inventory.lowStock`): a page of it, and how many
/// of its shelves are in each state over the words typed, so the filter's
/// counts add up to what "All" lists.
struct LowStockPage: Decodable, Sendable {
    let rows: [LowStockRow]
    let total: Int
    let page: Int
    let pageSize: Int
    /// Absent from an older server.
    let counts: AttentionCounts?
}

/// Each state the stock page's list holds, counted (`ATTENTION_STATES`).
struct AttentionCounts: Decodable, Hashable, Sendable {
    let out: Int
    let preorder: Int
    let low: Int

    var all: Int { out + preorder + low }

    func count(_ state: ShelfState) -> Int {
        switch state {
        case .out: return out
        case .preorder: return preorder
        case .low: return low
        case .healthy: return 0
        }
    }
}

/// One recorded change to a shelf, and why (`inventory.stockHistory`).
struct StockMove: Decodable, Identifiable, Hashable, Sendable {
    let id: Int
    let delta: Int
    let resulting: Int
    let reason: String
    let createdAt: Date
    let variantTitle: String
    let productId: Int
    let productTitle: String
    let actorEmail: String?
    let actorName: String?
    /// The product's first photograph; absent from an older server.
    var photoUrl: String? = nil
}

// MARK: Price requests

/// A page of the price requests inbox (`offers.inbox`), with how many are
/// open and how many in all over the words typed.
struct PriceAskPage: Decodable, Sendable {
    let rows: [PriceAsk]
    let total: Int
    let page: Int
    let pageSize: Int
    /// Absent from an older server.
    var counts: PriceAskCounts? = nil
}

struct PriceAskCounts: Decodable, Sendable {
    let open: Int
    let all: Int
}

/// A shopper's request for a special price, as the seller answers it (`offers.inbox`).
struct PriceAsk: Decodable, Identifiable, Hashable, Sendable {
    let id: Int
    let state: String
    let productTitle: String
    let variantTitle: String?
    let vendorName: String?
    let listPrice: Money
    let askedPrice: Money
    let offeredPrice: Money?
    let quantity: Int
    let shopperNote: String?
    let vendorNote: String?
    let createdAt: Date
    /// "store" for a price the store sent to a cart (migration 0094), which
    /// the inbox lists as sent rather than asked; nil from a server before it.
    var startedBy: String? = nil

    var sentByStore: Bool { startedBy == "store" }
}

/// One of the store's products in a signed-in shopper's cart
/// (`offers.cartInterest`), naming nobody, with what the store may do about it:
/// `send` a price, `answer` the shopper's own request in Price requests, or
/// say the price they already `held`.
struct CartInterest: Decodable, Identifiable, Hashable, Sendable {
    struct HeldPrice: Decodable, Hashable, Sendable {
        let state: String
        let price: Money?
        let expiresAt: Date?
        let startedBy: String
    }

    var id: Int { lineId }
    let lineId: Int
    let productTitle: String
    let productTitleAr: String?
    let variantTitle: String
    let image: String?
    let quantity: Int
    let listPrice: Money
    let addedAt: Date
    let offer: HeldPrice?
    let action: String

    func title(_ language: Language) -> String {
        if language == .ar, let arabic = productTitleAr, !arabic.isEmpty { return arabic }
        return productTitle
    }

    var variantLabel: String? {
        variantTitle == "Default" || variantTitle.isEmpty ? nil : variantTitle
    }
}

/// A page of them, and whether migration 0094 is pasted.
struct CartInterestPage: Decodable, Sendable {
    let rows: [CartInterest]
    let total: Int
    let page: Int
    let pageSize: Int
    let ready: Bool
}

/// What sending a price to a cart answers.
struct SentCartPrice: Decodable, Sendable {
    let offerId: Int
    let expiresAt: Date
}

// MARK: Returns

/// A return or exchange on the seller's desk (`returns.list`), with the acts
/// the server says it may take next — the page offers only those.
struct ReturnCase: Decodable, Identifiable, Hashable, Sendable {
    struct Destination: Decodable, Hashable, Sendable {
        let addressLine: String?
    }

    let id: Int
    let reference: String
    let productTitle: String
    let quantity: Int
    let lineTotal: Money
    let vendorName: String?
    let kind: String
    let reason: String
    let note: String?
    let status: String
    let decidedBy: String?
    let declineReason: String?
    let refundAmount: Money?
    /// What of it went back to the gift card and points by itself.
    var storedBack: Money? = nil
    /// What receiving it now gives back, while it is on its way to the store.
    var willRefund: ReturnBack? = nil
    let refundPaidAt: Date?
    let replacementReference: String?
    let destination: Destination?
    let contactName: String?
    let contactPhone: String?
    let addressLine: String?
    let createdAt: Date
    let actions: [String]
    /// What a model read in an "other" note, and its suggestion (3.5.2) — a reading, never a decision.
    var aiSummary: String? = nil
    var aiSuggestion: String? = nil
    /// The seller's answer while NetLet confirms it, or after.
    var vendorResponse: String? = nil

    /// In `review`, the decline reason is the seller's proposal (`sellerProposal`).
    var proposal: String? {
        status == "review" ? (declineReason == nil ? "approve" : "decline") : nil
    }

    /// Where to collect it from: a line sent elsewhere is collected from there.
    var collectFrom: String {
        ReceiptRules.door(name: contactName, phone: contactPhone, address: destination?.addressLine ?? addressLine, contactFirst: true)
    }
}

struct ReturnReceived: Decodable, Sendable {
    let outcome: String
    let replacementReference: String?
    let refundAmount: Money?
    var storedBack: Money? = nil
}

/// A returned item's share of what the shopper really paid: in money, and to the gift card and points.
struct ReturnBack: Decodable, Hashable, Sendable {
    let cash: Money
    let stored: Money
    var total: Money { cash + stored }
}

// MARK: Team

/// Somebody who can sign in to the store (`inventory.vendors.members`).
struct StoreMember: Decodable, Identifiable, Hashable, Sendable {
    let id: Int
    let userId: Int
    let role: String
    /// Nil for an account made with a phone alone (migration 0077).
    let email: String?
    let name: String?
    /// Who it is when there is no email; absent from an older server.
    var phone: String? = nil

    /// The name, else the email or the number, else the account's number in
    /// NetLet's records.
    var shownName: String { AccountNaming.name(name, email: email, phone: phone) ?? "#\(userId)" }
    /// How to reach it: the email, else the mobile number.
    var contact: String? { AccountNaming.contact(email: email, phone: phone) }
}

// MARK: Payouts

/// What a store is owed now, ready to go out (`finance.payoutBatches`).
struct PayoutBatch: Decodable, Identifiable, Hashable, Sendable {
    struct Line: Decodable, Hashable, Sendable {
        let orderId: Int?
        let reference: String
        let amount: Money
        let kind: String
    }

    let vendorId: Int
    let vendorName: String
    let iban: String?
    let total: Money
    let payable: Bool
    /// The payout account changed in the last 72 hours: nothing is paid out
    /// until then (`Shared/inventory/payoutHold.ts`). Absent from a server
    /// before 0098.
    let heldUntil: Date?
    let lines: [Line]

    var id: Int { vendorId }
    /// Ready to be prepared now: something to send and no hold on the account.
    var preparable: Bool { payable && heldUntil == nil }
}

/// A transfer frozen and waiting to be sent (`finance.preparedPayouts`).
struct PreparedRun: Decodable, Identifiable, Hashable, Sendable {
    let id: Int
    let vendorName: String
    let total: Money
    let iban: String?
    let preparedAt: Date?
    let fileReference: String?
}

struct PreparedRuns: Decodable, Sendable {
    let rows: [PreparedRun]
    let total: Int
    let page: Int
    let pageSize: Int
    let unfiled: Int
}

/// A bank file of prepared transfers (`finance.payoutFiles`).
struct BankFile: Decodable, Identifiable, Hashable, Sendable {
    let id: Int
    let reference: String
    let createdAt: Date
    let waiting: Int
    let sent: Int
    let cancelled: Int
    let total: Money
}

struct BankFiles: Decodable, Sendable {
    let rows: [BankFile]
    let total: Int
    let page: Int
    let pageSize: Int
    /// Why the ISO 20022 file cannot be made, when it cannot (a message key).
    let pain001: String?
}

/// A payout already sent or being sent (`finance.payoutHistory`).
struct PayoutRun: Decodable, Identifiable, Hashable, Sendable {
    struct Line: Decodable, Hashable, Sendable {
        let reference: String
        let amount: Money
    }

    let id: Int
    let vendorName: String
    let total: Money
    let status: String
    let bankReference: String?
    let iban: String?
    let preparedAt: Date?
    let paidAt: Date?
    let lines: [Line]
}

/// When each order's money comes due to its seller (`finance.payoutsDue`).
struct PayoutDue: Decodable, Hashable, Sendable {
    struct Due: Decodable, Hashable, Sendable {
        struct Window: Decodable, Hashable, Sendable {
            let from: Date
            let to: Date
        }

        let state: String
        let window: Window?
        let overdue: Bool?
        /// Paid online and not at the door yet (0099): the clock starts when it is.
        var delivery: Bool?
    }

    let orderId: Int
    let reference: String
    let vendorId: Int
    let vendorName: String
    let owed: Money
    let paid: Money
    let sending: Money
    let due: Due
}

struct PreparedAll: Decodable, Sendable {
    let prepared: Int
    let skipped: [String]
}

struct PreparedOne: Decodable, Sendable {
    let total: Money
}

struct MadeFile: Decodable, Sendable {
    let reference: String
    let transfers: Int
}

struct MarkedSent: Decodable, Sendable {
    let runs: Int
}

/// A bank file's contents, to hand to the bank (`finance.downloadPayoutFile`).
struct PayoutFileContent: Decodable, Sendable {
    let filename: String
    let mimeType: String
    let content: String
}
