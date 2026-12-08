import Foundation

/// The seller's daily desk — orders, stock, price requests, messages, returns,
/// the team and payouts — each the procedure the web's portal page calls.
/// Every refusal is the server's: a hidden button is a courtesy, never a control.
extension API {
    // MARK: Orders

    /// A page of a desk. The server scopes it to who is asking, so there is
    /// no store to name here (`iosRequests.test.ts` refused a `vendorId` the
    /// server dropped).
    /// The stock page's list: one state of it alone, nil for all three, and the words it is narrowed by.
    struct LowStockQuery: Encodable, Sendable {
        var page: Int?
        var state: String? = nil
        var query: String? = nil
    }

    struct DeskPage: Encodable, Sendable {
        var page: Int?
        /// A stage of the desk (`sellerDesk.ts`); nil is every order.
        var view: String? = nil
        /// What was typed into the desk's search.
        var q: String? = nil
        /// Kuwaiti days (`yyyy-MM-dd`) the order was placed between, either open.
        var from: String? = nil
        var to: String? = nil
    }

    struct OrderIds: Encodable, Sendable {
        let ids: [Int]
    }

    struct OrderId: Encodable, Sendable {
        let orderId: Int
    }

    struct LineMove: Encodable, Sendable {
        let lineId: Int
        let fulfilment: String
    }

    struct TransitClaim: Encodable, Sendable {
        let orderId: Int
        let lineIds: [Int]
        let amount: String
        let description: String
        let evidenceUrl: String?
    }

    /// Several orders moved along at once (`DESK_MOVES`): preparing, shipped or delivered.
    struct OrdersMove: Encodable, Sendable {
        let orderIds: [Int]
        let to: String
    }

    static let deskOrders = Procedure<DeskPage, DeskOrdersPage>(query: "orders.forSeller")
    static let moveOrders = Procedure<OrdersMove, DeskMoveResult>(mutation: "orders.moveMany")
    /// How many orders are in each stage of the reader's desk: the overview's tiles.
    static let deskCounts = Procedure<NoInput, [String: Int]>(query: "orders.deskCounts")
    static let orderRisk = Procedure<OrderIds, [OrderRisk]>(query: "orders.risk")
    static let deskOrder = Procedure<OrderId, DeskOrderDetail?>(query: "orders.forSellerDetail")
    static let moveLine = Procedure<LineMove, Acknowledged>(mutation: "orders.setFulfilment")
    static let recordCash = Procedure<OrderId, CashRecorded>(mutation: "orders.markCollected")
    static let fileTransitClaim = Procedure<TransitClaim, Acknowledged>(mutation: "dispatch.claims.file")

    // MARK: Stock

    static let lowStock = Procedure<LowStockQuery, LowStockPage>(query: "inventory.lowStock")
    static let stockHistory = Procedure<Limit, [StockMove]>(query: "inventory.stockHistory")

    // MARK: Price requests

    struct AskInbox: Encodable, Sendable {
        let page: Int
        let open: Bool
        /// Words in the product asked about (and the store, for NetLet).
        var query: String? = nil
    }

    struct CartInterestRequest: Encodable, Sendable {
        let page: Int
    }

    struct CartPriceSend: Encodable, Sendable {
        let lineId: Int
        let price: String
        let note: String?
        let vendorId: Int?
    }

    struct AskAnswer: Encodable, Sendable {
        let offerId: Int
        let offeredPrice: String
        let note: String?
        let vendorId: Int?
    }

    struct AskDecline: Encodable, Sendable {
        let offerId: Int
        let note: String?
        let vendorId: Int?
    }

    struct StoreAccepts: Encodable, Sendable {
        let vendorId: Int
        let accepts: Bool
    }

    static let askInbox = Procedure<AskInbox, PriceAskPage>(query: "offers.inbox")

    /// What was typed into the portal's search; the server cuts it to its length.
    struct PortalSearchQuery: Encodable, Sendable {
        let q: String
    }

    /// Every desk this person opens, searched at once (`portal.search`).
    static let portalSearch = Procedure<PortalSearchQuery, PortalSearchAnswer>(query: "portal.search")
    static let cartInterest = Procedure<CartInterestRequest, CartInterestPage>(query: "offers.cartInterest")
    static let cartInterestCount = Procedure<VendorScope, Int>(query: "offers.cartInterestCount")
    static let sendCartPrice = Procedure<CartPriceSend, SentCartPrice>(mutation: "offers.sendToCart")
    static let storeTakesAsks = Procedure<VendorScope, Bool>(query: "offers.storeOpen")
    static let answerAsk = Procedure<AskAnswer, Acknowledged>(mutation: "offers.answer")
    static let declineAsk = Procedure<AskDecline, Acknowledged>(mutation: "offers.decline")
    static let setStoreTakesAsks = Procedure<StoreAccepts, Acknowledged>(mutation: "offers.setStoreOpen")

    // MARK: Returns

    struct ReturnFilter: Encodable, Sendable {
        let open: Bool
        /// The order's number, the item, the shopper's name or the store (`listReturns`).
        var query: String? = nil
    }

    struct ReturnDecision: Encodable, Sendable {
        let requestId: Int
        let approve: Bool
        var reason: String?
    }

    struct ReturnReceipt: Encodable, Sendable {
        let requestId: Int
        let restock: Bool
    }

    static let deskReturns = Procedure<ReturnFilter, [ReturnCase]>(query: "returns.list")
    static let decideReturn = Procedure<ReturnDecision, Acknowledged>(mutation: "returns.decide")

    struct ReadingAnswer: Decodable, Sendable {
        let summary: String
        let suggestion: String
    }

    /// Whether "Read the note with NetLet AI" can be offered (3.5.2).
    static let returnReadAvailable = Procedure<NoInput, Bool>(query: "returns.readAvailable")
    /// A model's reading of an "other" note, asked again from the desk; nil when none came.
    static let readReturn = Procedure<ReturnId, ReadingAnswer?>(mutation: "returns.read")
    static let collectReturn = Procedure<ReturnId, Acknowledged>(mutation: "returns.collect")
    static let receiveReturn = Procedure<ReturnReceipt, ReturnReceived>(mutation: "returns.receive")
    static let refundPaid = Procedure<ReturnId, Acknowledged>(mutation: "returns.refundPaid")

    // MARK: Team

    struct StoreId: Encodable, Sendable {
        let vendorId: Int
    }

    struct MemberRole: Encodable, Sendable {
        let vendorId: Int
        let userId: Int
        let role: String
    }

    struct MemberRef: Encodable, Sendable {
        let vendorId: Int
        let userId: Int
    }

    static let storeMembers = Procedure<StoreId, [StoreMember]>(query: "inventory.vendors.members")
    static let setMemberRole = Procedure<MemberRole, Acknowledged>(mutation: "inventory.vendors.setMemberRole")
    static let removeMember = Procedure<MemberRef, Acknowledged>(mutation: "inventory.vendors.removeMember")

    // MARK: Payouts

    struct PageOnly: Encodable, Sendable {
        var page: Int?
    }

    struct RunId: Encodable, Sendable {
        let runId: Int
    }

    struct RunSent: Encodable, Sendable {
        var runId: Int?
        var fileId: Int?
        let bankReference: String
    }

    struct FileFormat: Encodable, Sendable {
        let fileId: Int
        let format: String
    }

    static let payoutBatches = Procedure<NoInput, [PayoutBatch]>(query: "finance.payoutBatches")
    static let preparedPayouts = Procedure<PageOnly, PreparedRuns>(query: "finance.preparedPayouts")
    static let payoutFiles = Procedure<PageOnly, BankFiles>(query: "finance.payoutFiles")
    static let payoutHistory = Procedure<PageOnly, PortalPageOf<PayoutRun>>(query: "finance.payoutHistory")
    static let payoutsDue = Procedure<PageOnly, [PayoutDue]>(query: "finance.payoutsDue")
    static let prepareAllPayouts = Procedure<NoInput, PreparedAll>(mutation: "finance.prepareAllPayouts")
    static let preparePayout = Procedure<StoreId, PreparedOne>(mutation: "finance.preparePayout")
    static let makePayoutFile = Procedure<NoInput, MadeFile>(mutation: "finance.makePayoutFile")
    static let cancelPayout = Procedure<RunId, Acknowledged>(mutation: "finance.cancelPayout")
    static let markPayoutSent = Procedure<RunSent, MarkedSent>(mutation: "finance.markPayoutSent")
    static let downloadPayoutFile = Procedure<FileFormat, PayoutFileContent>(mutation: "finance.downloadPayoutFile")
}
