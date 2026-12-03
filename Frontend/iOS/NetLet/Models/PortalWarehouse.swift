import Foundation

/// What the warehouse, the spreadsheet import and the placements read from
/// `portal.json`: the import's columns and department words, NetLet's
/// inbound limits, and the placements' rates, room and banner shape.
struct WarehouseRules: Decodable, Sendable {
    struct Upload: Decodable, Sendable {
        let columns: [String: [String]]
        let departmentWords: [String: [String]]
        let limit: Int
        /// What one row's cells may hold before the server refuses the file (`BULK_LIMITS`).
        let limits: Limits
        /// How many unplaced rows the model files in one call (`MAX_CATEGORISE_ROWS`).
        let categoriseBatch: Int
        let template: String

        struct Limits: Decodable, Sendable {
            let title: Int
            let sku: Int
            let description: Int
            let imageUrl: Int
            let category: Int
            let stock: Int
        }
    }

    struct Inbound: Decodable, Sendable {
        let maxLines: Int
        let maxUnits: Int
    }

    struct Ads: Decodable, Sendable {
        let slots: [String]
        let rates: [String: String]
        let capacity: [String: Int]
        let maxDays: Int
        let maxLeadDays: Int
        let headlineMax: Int
        let noteMax: Int
        let bannerAspect: Double
        let bannerMinWidth: Int
        let bannerMaxWidth: Int
    }

    let upload: Upload
    let inbound: Inbound
    let maxClaimResponse: Int
    let ads: Ads

    static let shared: WarehouseRules = {
        let data = Bundle.main.resource("portal", "json")
        return (try? JSONDecoder().decode(WarehouseRules.self, from: data)) ?? .fallback
    }()

    static let fallback = WarehouseRules(
        upload: .init(columns: [:], departmentWords: [:], limit: 1000,
                      limits: .init(title: 255, sku: 64, description: 20_000, imageUrl: 2000, category: 120, stock: 1_000_000),
                      categoriseBatch: 100, template: ""),
        inbound: .init(maxLines: 50, maxUnits: 10_000),
        maxClaimResponse: 2000,
        ads: .init(slots: [], rates: [:], capacity: [:], maxDays: 30, maxLeadDays: 90, headlineMax: 80, noteMax: 400, bannerAspect: 3, bannerMinWidth: 900, bannerMaxWidth: 2400)
    )

    /// `inboundProblem`: a shipment names each variant once, in whole units.
    func inboundProblem(_ lines: [(variantId: Int, quantity: Int)]) -> String? {
        if lines.isEmpty { return "fulfilment.noLines" }
        if lines.count > inbound.maxLines { return "fulfilment.tooManyLines" }
        if lines.contains(where: { $0.quantity < 1 || $0.quantity > inbound.maxUnits }) { return "fulfilment.badQuantity" }
        if Set(lines.map(\.variantId)).count != lines.count { return "fulfilment.duplicateLine" }
        return nil
    }

    /// `headlineProblem`: the store's words on NetLet's front page, read by the
    /// contact filter.
    func headlineProblem(_ headline: String, required: Bool) -> String? {
        let text = headline.split(whereSeparator: \.isWhitespace).joined(separator: " ")
        if text.isEmpty { return required ? "ads.bannerNeedsHeadline" : nil }
        if text.count > ads.headlineMax { return "ads.bannerTooLong" }
        if !ContactFilter.findings(text).isEmpty { return "ads.bannerContact" }
        return nil
    }
}

// MARK: - The spreadsheet import (`bulkUpload.ts`)

/// A file read on the phone before anything is sent: the rows that become
/// drafts, each one refused with its line, and how many departments were
/// guessed — the server makes them only when Create is pressed.
struct UploadPlan: Sendable {
    struct Product: Sendable, Hashable {
        let line: Int
        let title: String
        let sku: String?
        let price: String
        let compareAtPrice: String?
        let stock: Int
        let category: String?
        let categoryGuessed: Bool
        let description: String
        let imageUrl: String?
    }

    struct Problem: Sendable, Hashable {
        let line: Int
        let reason: String
    }

    var products: [Product] = []
    var problems: [Problem] = []
    var guessed: Int { products.filter(\.categoryGuessed).count }

    /// The plan with the model's departments written into the rows it filed,
    /// each tagged as a guess like the words' own.
    func filing(_ filed: [Int: String]) -> UploadPlan {
        var next = self
        next.products = products.map { row in
            guard row.category == nil, let department = filed[row.line] else { return row }
            return Product(line: row.line, title: row.title, sku: row.sku, price: row.price, compareAtPrice: row.compareAtPrice, stock: row.stock,
                           category: department, categoryGuessed: true, description: row.description, imageUrl: row.imageUrl)
        }
        return next
    }

    /// Every record of a file, blank ones included, read with one separator.
    /// A quote opens a quoted field only where the field starts, after any
    /// spaces: one in the middle of a field — `Samsung 27" monitor` — is a
    /// quote (`bulkUpload.ts`'s rule; unquoted, it used to swallow every row
    /// after it).
    private static func records(_ characters: [Character], separator: Character, most: Int = .max) -> [[String]] {
        var rows: [[String]] = []
        var row: [String] = []
        var field = ""
        var quoted = false
        var index = 0
        while index < characters.count && rows.count < most {
            let character = characters[index]
            if quoted {
                if character != "\"" {
                    field.append(character)
                } else if index + 1 < characters.count && characters[index + 1] == "\"" {
                    field.append("\"")
                    index += 1
                } else {
                    quoted = false
                }
            } else if character == "\"" && field.trimmingCharacters(in: .whitespaces).isEmpty {
                field = ""
                quoted = true
            } else if character == separator {
                row.append(field)
                field = ""
            } else if character == "\n" {
                row.append(field)
                rows.append(row)
                row = []
                field = ""
            } else if character != "\r" {
                field.append(character)
            }
            index += 1
        }
        if rows.count < most {
            row.append(field)
            rows.append(row)
        }
        return rows
    }

    private static func characters(_ text: String) -> [Character] {
        let body = Array(text.hasPrefix("\u{FEFF}") ? String(text.dropFirst()) : text)
        // A Windows line end is one line end, whichever the file used.
        return body.flatMap { $0 == "\r\n" ? ["\n"] : [$0] }
    }

    /// The separator the header line uses (`csvSeparator`): whichever splits it
    /// into the most columns — a semicolon from Excel on a computer whose list
    /// separator is one, a tab from rows copied out of a sheet — else a comma.
    static func separator(_ text: String) -> Character {
        let body = characters(text)
        var best: Character = ","
        var most = 0
        for candidate in [",", ";", "\t"] as [Character] {
            let count = records(body, separator: candidate, most: 1).first?.count ?? 0
            if count > most { best = candidate; most = count }
        }
        return best
    }

    /// A spreadsheet's rows with the numbers the spreadsheet gives them, blank
    /// rows counted and then left out (`readCsv`).
    static func readCsv(_ text: String) -> [(line: Int, cells: [String])] {
        let body = characters(text)
        return records(body, separator: separator(text)).enumerated()
            .map { (line: $0.offset + 1, cells: $0.element) }
            .filter { $0.cells.contains { !$0.trimmingCharacters(in: .whitespaces).isEmpty } }
    }

    static func parseCsv(_ text: String) -> [[String]] {
        readCsv(text).map(\.cells)
    }

    /// A figure as a seller may type it: Arabic-Indic digits are digits and ٫ is the point.
    static func figure(_ text: String) -> String {
        PhoneNumber.foldDigits(text).replacingOccurrences(of: "\u{066B}", with: ".")
    }

    static func plan(_ text: String, rules: WarehouseRules.Upload = WarehouseRules.shared.upload,
                     departments: [Department] = ReferenceData.shared.departments) -> UploadPlan {
        let rows = readCsv(text)
        guard rows.count >= 2 else { return UploadPlan(problems: [Problem(line: 1, reason: "bulk.missingColumns")]) }
        let normalise = { (value: String) in value.trimmingCharacters(in: .whitespaces).lowercased().filter { !" _-".contains($0) } }
        let headers = rows[0].cells.map(normalise)
        func column(_ name: String) -> Int {
            let aliases = rules.columns[name] ?? []
            return headers.firstIndex { aliases.contains($0) } ?? -1
        }
        let title = column("title"), price = column("price"), stock = column("stock"), sku = column("sku")
        let compareAt = column("compareAtPrice"), category = column("category"), description = column("description"), image = column("imageUrl")
        guard title >= 0, price >= 0 else { return UploadPlan(problems: [Problem(line: rows[0].line, reason: "bulk.missingColumns")]) }
        func cell(_ row: [String], _ at: Int) -> String { at >= 0 && at < row.count ? row[at].trimmingCharacters(in: .whitespaces) : "" }
        // The server counts a cell's length in UTF-16 units, as zod does.
        func longer(_ text: String, than limit: Int) -> Bool { text.utf16.count > limit }
        let limits = rules.limits
        var plan = UploadPlan()
        var seen = Set<String>()
        for (line, row) in rows.dropFirst() {
            func refuse(_ reason: String) { plan.problems.append(Problem(line: line, reason: reason)) }
            let name = cell(row, title)
            guard !name.isEmpty else { refuse("bulk.noTitle"); continue }
            guard !longer(name, than: limits.title) else { refuse("bulk.longTitle"); continue }
            let amount = figure(cell(row, price))
            guard isAmount(amount) else { refuse("bulk.badPrice"); continue }
            let stockText = figure(cell(row, stock))
            guard let units = stockText.isEmpty ? 0 : Int(stockText), units >= 0 else { refuse("bulk.badStock"); continue }
            guard units <= limits.stock else { refuse("bulk.stockTooHigh"); continue }
            let code = cell(row, sku)
            guard !longer(code, than: limits.sku) else { refuse("bulk.longSku"); continue }
            // A file naming one code twice contradicts itself.
            guard code.isEmpty || !seen.contains(code.lowercased()) else { refuse("bulk.duplicateSku"); continue }
            let about = cell(row, description)
            guard !longer(about, than: limits.description) else { refuse("bulk.longDescription"); continue }
            let photo = cell(row, image)
            guard !longer(photo, than: limits.imageUrl) else { refuse("bulk.longImage"); continue }
            if !code.isEmpty { seen.insert(code.lowercased()) }
            // A department name too long to be one names nothing, so it is read as none typed.
            let written = cell(row, category)
            let typed = longer(written, than: limits.category) ? "" : written
            let guess = typed.isEmpty ? suggestDepartment("\(name) \(about)", rules: rules, departments: departments) : nil
            let was = figure(cell(row, compareAt))
            plan.products.append(Product(
                line: line, title: name, sku: code.isEmpty ? nil : code, price: amount, compareAtPrice: isAmount(was) ? was : nil, stock: units,
                category: typed.isEmpty ? guess : typed, categoryGuessed: typed.isEmpty && guess != nil, description: about,
                imageUrl: photo.isEmpty ? nil : photo
            ))
        }
        return plan
    }

    static func isAmount(_ text: String) -> Bool {
        text.range(of: #"^\d{1,9}(\.\d{1,3})?$"#, options: .regularExpression) != nil
    }

    /// A department from the words, only ever one the shop carries.
    static func suggestDepartment(_ text: String, rules: WarehouseRules.Upload, departments: [Department]) -> String? {
        let haystack = " \(text.lowercased()) "
        var best: (name: String, score: Int)?
        for department in departments {
            let score = (rules.departmentWords[department.slug] ?? []).filter { haystack.contains(" \($0)") }.count
            if score > 0, score > (best?.score ?? 0) { best = (department.name, score) }
        }
        return best?.name
    }
}

// MARK: - Bundles

struct BundleRow: Decodable, Identifiable, Hashable, Sendable {
    struct Member: Decodable, Hashable, Sendable {
        let productTitle: String
        /// The product's Arabic title, where it has one; absent from an older answer.
        var productTitleAr: String? = nil
        let vendorId: Int?
        /* Optional: a recording made before sets by arrangement carries none. */
        let variantId: Int?
        let quantity: Int?
        /// What one costs on its own, and inside the set.
        let unitPrice: Money?
        let bundleUnitPrice: Money?
    }

    /// Each store asked about a set made with its products (3.3.11), and its answer.
    struct Agreement: Decodable, Hashable, Sendable {
        struct Asked: Decodable, Hashable, Sendable {
            let vendorId: Int
            let vendorName: String?
            var vendorNameAr: String? = nil
            /// "waiting", "agreed" or "declined".
            let state: String
            let note: String?
        }

        let asked: [Asked]
        let agreed: Bool
        let declined: Bool
    }

    let id: Int
    let name: String
    var nameAr: String? = nil
    /// The store the set belongs to, or nil for one of NetLet's own.
    let vendorId: Int?
    let bundlePrice: Money
    let separately: Money
    let active: Bool
    let crossVendor: Bool
    let members: [Member]
    /// The store that made it, by name, and by its Arabic name where it has one.
    let ownerName: String?
    var ownerNameAr: String? = nil
    let agreement: Agreement?
    /// On `inventory.bundles.asked` alone: this store's own answer.
    let myState: String?
}

/// `bundleAnswerProblem` in Swift (3.3.11): declining needs words, because
/// the store that asked has to know what would change the answer; agreeing
/// needs none. The limit comes from `portal.json`.
struct BundleRules: Decodable, Sendable {
    let noteMax: Int

    static var shared: BundleRules { PortalRules.shared.bundles ?? BundleRules(noteMax: 500) }

    func answerProblem(_ state: String, _ note: String?) -> String? {
        let words = (note ?? "").trimmingCharacters(in: .whitespacesAndNewlines)
        if words.count > noteMax { return "bundle.noteTooLong" }
        if state == "declined" && words.isEmpty { return "bundle.declineNeedsNote" }
        return nil
    }
}

/// How many sets other stores made with this store's products wait on its answer.
struct BundlesWaiting: Decodable, Sendable {
    let count: Int
}

// MARK: - Dispatch

/// One seller's goods to one door on one order (`dispatch.board`).
struct BoardParcel: Decodable, Identifiable, Hashable, Sendable {
    struct Line: Decodable, Hashable, Sendable {
        let lineId: Int
        let productTitle: String
        let quantity: Int
    }

    struct Address: Decodable, Hashable, Sendable {
        let label: String?
        let contactName: String?
        let contactPhone: String?
        let addressLine: String?
        let pin: Pin?

        var line: String { [addressLine, contactName, contactPhone].compactMap { $0 }.filter { !$0.isEmpty }.joined(separator: " · ") }
    }

    struct CollectFrom: Decodable, Hashable, Sendable {
        let name: String
        let addressLine: String
    }

    let key: String
    let orderId: Int
    let reference: String
    let vendorName: String?
    let destination: Address?
    let orderAddress: Address
    let lines: [Line]
    let state: String
    let vehicle: String?
    let courierId: Int?
    let courierName: String?
    let items: Int
    let paymentMethod: String?
    let paymentCollectedAt: Date?
    let orderTotal: Money
    let collectFrom: CollectFrom?
    let member: Bool?
    /// A fast parcel (3.2.5): its own trip, and first in line.
    var fast: Bool? = nil
    /// The store carries this parcel itself (3.3.13): not NetLet's to give out.
    var selfDelivered: Bool? = nil
    /// Paid online instead (0086): nothing to collect. The board asks again
    /// while it is open, so a shopper paying on the driver's way shows here.
    var paidOnline: BoardPaidOnline? = nil

    var id: String { "\(orderId)-\(key)" }

    /// `courierMoves`: collected from preparing, handed over once collected.
    var courierMoves: [String] {
        switch state {
        case "preparing": return ["shipped"]
        case "shipped": return ["delivered"]
        default: return []
        }
    }
}

struct DispatchBoard: Decodable, Sendable {
    let parcels: [BoardParcel]
    let truncated: Bool
}

struct DeliveryCompany: Decodable, Identifiable, Hashable, Sendable {
    let id: Int
    let name: String
    var nameAr: String? = nil
    var contactPhone: String? = nil
    var contactEmail: String? = nil
    /// active or suspended.
    let status: String
}

struct DeliveryScores: Decodable, Sendable {
    /// Speed, package condition and courier conduct (3.4.4), each averaged
    /// over the ratings that gave them.
    struct Parts: Decodable, Hashable, Sendable {
        let speed: Double?
        let condition: Double?
        let conduct: Double?

        var any: Bool { speed != nil || condition != nil || conduct != nil }
    }

    struct Score: Decodable, Hashable, Sendable {
        let courierId: Int?
        let courierName: String?
        let count: Int
        let average: Double
        var parts: Parts? = nil
    }

    struct Recent: Decodable, Hashable, Sendable {
        let rating: Int
        let comment: String?
        let createdAt: Date
        let vendorName: String?
    }

    let scores: [Score]
    let recent: [Recent]
}

struct SharingState: Decodable, Sendable {
    let sharing: Bool
}

// MARK: - Claims

struct DamageClaim: Decodable, Identifiable, Hashable, Sendable {
    struct Line: Decodable, Hashable, Sendable {
        let lineId: Int
        let productTitle: String
        let lineTotal: Money
    }

    let id: Int
    let reference: String
    let vendorName: String?
    let courierName: String?
    let filedAs: String
    let lines: [Line]
    let claimedAmount: Money
    let description: String
    let evidenceUrl: String?
    let courierResponse: String?
    let status: String
    let awardedAmount: Money?
    let decisionNote: String?
    let createdAt: Date
}

struct ClaimLedgerRow: Decodable, Hashable, Sendable {
    let courierId: Int?
    let courierName: String?
    let owed: Money
    let accepted: Int
    let open: Int
    let rejected: Int
}

// MARK: - Fulfilled by NetLet

struct FulfilmentCentre: Decodable, Identifiable, Hashable, Sendable {
    let id: Int
    let name: String
    let governorate: String
    let addressLine: String
    let active: Bool
    let packFeePerUnit: String?
}

struct SendableVariant: Decodable, Identifiable, Hashable, Sendable {
    let variantId: Int
    let productTitle: String
    let variantTitle: String
    let sku: String?
    let stock: Int
    let centreId: Int?
    let preorderStock: Int

    var id: Int { variantId }
    var label: String { "\(productTitle) — \(variantTitle)" }
}

struct HeldVariant: Decodable, Identifiable, Hashable, Sendable {
    let variantId: Int
    let productTitle: String
    let variantTitle: String
    let sku: String?
    let stock: Int
    let vendorName: String?
    let centreName: String

    var id: Int { variantId }
}

struct InboundShipment: Decodable, Identifiable, Hashable, Sendable {
    struct Line: Decodable, Identifiable, Hashable, Sendable {
        let id: Int
        let productTitle: String
        let variantTitle: String
        let sku: String?
        let expected: Int
        let received: Int?
        let short: Int
        let over: Int
    }

    let id: Int
    let reference: String
    let vendorName: String?
    let centreName: String
    let status: String
    let note: String?
    let createdAt: Date
    let lines: [Line]
}

struct PackingCharge: Decodable, Identifiable, Hashable, Sendable {
    let id: Int
    let reference: String
    let orderReference: String
    let vendorName: String?
    let centreName: String
    let createdAt: Date
    let units: Int
    let ratePerUnit: Money
    let amount: Money
    let deducted: Bool
}

struct PickList: Decodable, Sendable {
    struct Order: Decodable, Hashable, Sendable {
        struct Line: Decodable, Hashable, Sendable {
            let lineId: Int
            let vendorName: String?
            let productTitle: String
            let variantTitle: String?
            let sku: String?
            let quantity: Int
        }

        let orderId: Int
        let reference: String
        let placedAt: Date
        let centreId: Int
        let centreName: String
        let lines: [Line]
    }

    let orders: [Order]
    let truncated: Bool
}

struct Announced: Decodable, Sendable {
    let reference: String
}

struct Received: Decodable, Sendable {
    let received: Int
}

struct Packed: Decodable, Sendable {
    let packed: Int
}

// MARK: - Placements

struct AdBooking: Decodable, Identifiable, Hashable, Sendable {
    struct Banner: Decodable, Hashable, Sendable {
        let status: String?
        let imageUrl: String?
        let headline: String
        let headlineAr: String?
        let note: String?
        let permit: String
    }

    let id: Int
    let vendorName: String?
    let productTitle: String
    let productHandle: String?
    let slot: String
    let departmentName: String?
    let departmentNameAr: String?
    let startsOn: String
    let endsOn: String
    let cancelledOn: String?
    let dailyRate: Money
    let total: Money
    let state: String
    let accrued: Money
    let deducted: Money
    let cancellable: Bool
    let banner: Banner?
}

struct AdQuote: Decodable, Sendable {
    let cost: Money
    let dailyRate: Money
    let room: Money
    let problem: String?
    let fullDays: [String]
}

/// Which days a place has room on (`ads.calendar`), the calendar a store books from.
struct PlacementCalendar: Decodable, Sendable {
    struct Day: Decodable, Hashable, Sendable {
        let date: String
        let taken: Int
        let free: Int
    }

    let today: String
    let dailyRate: Money
    let capacity: Int
    let days: [Day]
}

/// The model's departments for rows the words could not place
/// (`inventory.products.categorise`), by line; `available` false when no
/// model answered, which leaves the rows as they were.
struct CategoriseReply: Decodable, Sendable {
    let filed: [String: String]
    let available: Bool
}

struct AdBooked: Decodable, Sendable {
    let total: Money
}

struct BannerReviewed: Decodable, Sendable {
    let status: String
}

struct ImportDone: Decodable, Sendable {
    let created: Int
}

extension API {
    // Bundles
    struct BundleMemberInput: Encodable, Sendable {
        let variantId: Int
        let quantity: Int
    }

    struct BundleInput: Encodable, Sendable {
        let name: String
        let vendorId: OrNull<Int>
        let bundlePrice: String
        let members: [BundleMemberInput]
    }

    struct ActiveFlag: Encodable, Sendable {
        let id: Int
        let active: Bool
    }

    static let bundleRows = Procedure<NoInput, [BundleRow]>(query: "inventory.bundles.list")
    static let saveBundle = Procedure<BundleInput, Acknowledged>(mutation: "inventory.bundles.save")
    static let setBundleActive = Procedure<ActiveFlag, Acknowledged>(mutation: "inventory.bundles.setActive")
    /// Sets other stores made with this store's products, and its answer to each (3.3.11).
    static let bundlesAsked = Procedure<NoInput, [BundleRow]>(query: "inventory.bundles.asked")
    static let bundlesWaiting = Procedure<NoInput, BundlesWaiting>(query: "inventory.bundles.waiting")
    struct BundleAnswerInput: Encodable, Sendable {
        let bundleId: Int
        /// "agreed" or "declined".
        let state: String
        let note: String?
    }
    static let answerBundle = Procedure<BundleAnswerInput, Acknowledged>(mutation: "inventory.bundles.answer")

    // Import
    struct ImportRow: Encodable, Sendable {
        let title: String
        let sku: String?
        let price: String
        let compareAtPrice: String?
        let stock: Int
        let category: String?
        let description: String
        let imageUrl: String?

        func encode(to encoder: Encoder) throws {
            var container = encoder.container(keyedBy: CodingKeys.self)
            try container.encode(title, forKey: .title)
            try container.encode(sku, forKey: .sku)
            try container.encode(price, forKey: .price)
            try container.encode(compareAtPrice, forKey: .compareAtPrice)
            try container.encode(stock, forKey: .stock)
            try container.encode(category, forKey: .category)
            try container.encode(description, forKey: .description)
            try container.encode(imageUrl, forKey: .imageUrl)
        }

        private enum CodingKeys: String, CodingKey { case title, sku, price, compareAtPrice, stock, category, description, imageUrl }
    }

    struct ImportInput: Encodable, Sendable {
        let vendorId: Int
        let rows: [ImportRow]
    }

    static let importProducts = Procedure<ImportInput, ImportDone>(mutation: "inventory.products.bulkCreate")

    struct CategoriseRow: Encodable, Sendable {
        let line: Int
        let text: String
    }

    struct CategoriseInput: Encodable, Sendable {
        var vendorId: Int?
        let rows: [CategoriseRow]
    }

    static let categoriseImport = Procedure<CategoriseInput, CategoriseReply>(mutation: "inventory.products.categorise")

    // Dispatch
    struct BoardState: Encodable, Sendable {
        let state: String
    }

    struct ParcelMove: Encodable, Sendable {
        let orderId: Int
        let key: String
        let to: String
    }

    struct ParcelAssign: Encodable, Sendable {
        let orderId: Int
        let key: String
        let courierId: OrNull<Int>
    }

    struct Position: Encodable, Sendable {
        let lat: Double
        let lng: Double
        let accuracy: Double
    }

    static let dispatchBoard = Procedure<BoardState, DispatchBoard>(query: "dispatch.board")
    static let deliveryCompanies = Procedure<NoInput, [DeliveryCompany]>(query: "dispatch.couriers.list")
    static let deliveryScores = Procedure<NoInput, DeliveryScores>(query: "dispatch.scores")
    static let moveParcel = Procedure<ParcelMove, Acknowledged>(mutation: "dispatch.move")
    static let handOver = Procedure<HandoverAsk, HandoverAnswer>(mutation: "dispatch.handover")
    static let assignParcel = Procedure<ParcelAssign, Acknowledged>(mutation: "dispatch.assign")
    static let mySharing = Procedure<NoInput, SharingState>(query: "dispatch.mySharing")
    static let sharePosition = Procedure<Position, Acknowledged>(mutation: "dispatch.sharePosition")
    static let stopSharing = Procedure<NoInput, Acknowledged>(mutation: "dispatch.stopSharing")

    // Claims
    struct ClaimFilter: Encodable, Sendable {
        let status: String
    }

    struct ClaimResponse: Encodable, Sendable {
        let claimId: Int
        let response: String
    }

    struct ClaimDecision: Encodable, Sendable {
        let claimId: Int
        let outcome: String
        var awardedAmount: String?
        let note: OrNull<String>
    }

    static let damageClaims = Procedure<ClaimFilter, [DamageClaim]>(query: "dispatch.claims.list")
    static let claimLedger = Procedure<NoInput, [ClaimLedgerRow]>(query: "dispatch.claims.ledger")
    static let respondToClaim = Procedure<ClaimResponse, Acknowledged>(mutation: "dispatch.claims.respond")
    static let decideClaim = Procedure<ClaimDecision, Acknowledged>(mutation: "dispatch.claims.decide")

    // Fulfilled by NetLet
    struct VariantSearch: Encodable, Sendable {
        let query: String
    }

    struct InboundLine: Encodable, Sendable {
        let variantId: Int
        let quantity: Int
    }

    struct Announce: Encodable, Sendable {
        let centreId: Int
        let lines: [InboundLine]
        let note: OrNull<String>
    }

    struct ShipmentFilter: Encodable, Sendable {
        var status: String?
        let page: Int
    }

    struct Count: Encodable, Sendable {
        let lineId: Int
        let received: Int
    }

    struct Receipt: Encodable, Sendable {
        let id: Int
        let counts: [Count]
    }

    struct OrderCentre: Encodable, Sendable {
        let orderId: Int
        let centreId: Int
    }

    struct VariantRef: Encodable, Sendable {
        let variantId: Int
    }

    struct NewCentre: Encodable, Sendable {
        let name: String
        let governorate: String
        let addressLine: String
    }

    struct PackRate: Encodable, Sendable {
        let id: Int
        let rate: OrNull<String>
    }

    static let fulfilmentOpen = Procedure<NoInput, Bool>(query: "fulfilment.open")
    static let centres = Procedure<NoInput, [FulfilmentCentre]>(query: "fulfilment.centres")
    static let sendable = Procedure<VariantSearch, [SendableVariant]>(query: "fulfilment.sendable")
    static let heldStock = Procedure<PageOnly, PortalPageOf<HeldVariant>>(query: "fulfilment.held")
    static let shipments = Procedure<ShipmentFilter, PortalPageOf<InboundShipment>>(query: "fulfilment.shipments")
    static let packingCharges = Procedure<PageOnly, PortalPageOf<PackingCharge>>(query: "fulfilment.charges")
    static let pickList = Procedure<NoInput, PickList>(query: "fulfilment.pickList")
    static let announceShipment = Procedure<Announce, Announced>(mutation: "fulfilment.announce")
    static let cancelShipment = Procedure<RowId, Acknowledged>(mutation: "fulfilment.cancel")
    static let receiveShipment = Procedure<Receipt, Received>(mutation: "fulfilment.receive")
    static let markPacked = Procedure<OrderCentre, Packed>(mutation: "fulfilment.markPacked")
    static let returnToSeller = Procedure<VariantRef, Acknowledged>(mutation: "fulfilment.returnToSeller")
    static let createCentre = Procedure<NewCentre, Acknowledged>(mutation: "fulfilment.createCentre")
    static let setCentreActive = Procedure<ActiveFlag, Acknowledged>(mutation: "fulfilment.setCentreActive")
    static let setPackRate = Procedure<PackRate, Acknowledged>(mutation: "fulfilment.setPackRate")

    // Placements
    struct BookingPage: Encodable, Sendable {
        let page: Int
        var waiting: Bool?
    }

    struct AdAsk: Encodable, Sendable {
        let productId: Int
        let slot: String
        let startsOn: String
        let days: Int
    }

    struct BannerInput: Encodable, Sendable {
        let mediaId: String
        let headline: String
        let headlineAr: OrNull<String>
    }

    struct AdBook: Encodable, Sendable {
        let productId: Int
        let slot: String
        let startsOn: String
        let days: Int
        var banner: BannerInput?
    }

    struct BannerDecision: Encodable, Sendable {
        let id: Int
        let decision: String
        var note: String?
    }

    static let adBookings = Procedure<BookingPage, PortalPageOf<AdBooking>>(query: "ads.list")
    static let adQuote = Procedure<AdAsk, AdQuote>(query: "ads.quote")

    struct CalendarAsk: Encodable, Sendable {
        let productId: Int
        let slot: String
    }

    static let adCalendar = Procedure<CalendarAsk, PlacementCalendar>(query: "ads.calendar")
    static let bookAd = Procedure<AdBook, AdBooked>(mutation: "ads.book")
    static let cancelAd = Procedure<RowId, Acknowledged>(mutation: "ads.cancel")
    static let reviewBanner = Procedure<BannerDecision, BannerReviewed>(mutation: "ads.reviewBanner")
}

// MARK: - The driver's check at the door (0086)

/// How a parcel on the board was paid online.
struct BoardPaidOnline: Decodable, Hashable, Sendable {
    let method: String
    let test: Bool
}

/// A scanned QR (its token) or a typed code against an order; `cashReceived`
/// hands a cash order over once the money is in hand.
struct HandoverAsk: Encodable, Sendable {
    var token: String? = nil
    var orderId: Int? = nil
    var code: String? = nil
    var cashReceived: Bool? = nil

    private enum CodingKeys: String, CodingKey { case token, orderId, code, cashReceived }

    func encode(to encoder: Encoder) throws {
        var container = encoder.container(keyedBy: CodingKeys.self)
        try container.encodeIfPresent(token, forKey: .token)
        try container.encodeIfPresent(orderId, forKey: .orderId)
        try container.encodeIfPresent(code, forKey: .code)
        try container.encodeIfPresent(cashReceived, forKey: .cashReceived)
    }
}

/// What the scan answered (`handOver` on the server).
struct HandoverAnswer: Decodable, Hashable, Sendable {
    struct Payment: Decodable, Hashable, Sendable {
        /// online, cash or settled.
        let kind: String
        let method: String?
        let test: Bool?
        let collect: Money?
    }

    struct ParcelRef: Decodable, Hashable, Sendable {
        let key: String
        let vendorName: String?
        let items: Int
    }

    let orderId: Int
    let reference: String
    let contactName: String?
    let payment: Payment
    let parcels: [ParcelRef]
    /// Handed over by this call; false for cash until the driver says it is in hand.
    let done: Bool
}

/// The rule for what a driver typed, and for a scanned address — the
/// TypeScript's `normaliseHandoverCode` and `tokenFromScan`, on its cases.
enum HandoverRules {
    static let codeLength = 8
    static let alphabet = Set("ABCDEFGHJKMNPQRTUVWXYZ2346789")

    static func normalise(_ typed: String) -> String? {
        var folded = ""
        for scalar in typed.unicodeScalars {
            switch scalar.value {
            case 0x0660...0x0669: folded.append(Character(String(scalar.value - 0x0660)))
            case 0x06F0...0x06F9: folded.append(Character(String(scalar.value - 0x06F0)))
            default: folded.unicodeScalars.append(scalar)
            }
        }
        folded = folded.uppercased().filter { !" \t\n-–—.".contains($0) }
        guard folded.count == codeLength, folded.allSatisfy({ alphabet.contains($0) }) else { return nil }
        return folded
    }

    /// `parseHandoverToken`: h1, an order id a Postgres integer holds, a signature.
    static func isToken(_ text: String) -> Bool {
        let trimmed = text.trimmingCharacters(in: .whitespacesAndNewlines)
        guard trimmed.range(of: #"^h1\.\d{1,10}\.[A-Za-z0-9_-]{16,64}$"#, options: .regularExpression) != nil else { return false }
        let parts = trimmed.split(separator: ".")
        guard parts.count == 3, let id = Int(parts[1]) else { return false }
        return id >= 1 && id <= 2_147_483_647
    }

    static func token(fromScan scanned: String) -> String? {
        let text = scanned.trimmingCharacters(in: .whitespacesAndNewlines)
        if let range = text.range(of: "#h=") {
            let rest = text[range.upperBound...].prefix { !"& ".contains($0) }
            let candidate = String(rest).removingPercentEncoding ?? String(rest)
            return isToken(candidate) ? candidate : nil
        }
        return isToken(text) ? text : nil
    }
}
