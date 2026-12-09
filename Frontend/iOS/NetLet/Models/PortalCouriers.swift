import Foundation

/// A delivery company with everything it carries (migration 0097), the web's
/// `dispatch.couriers.details`: who NetLet deals with, its office, its papers,
/// where and when it delivers, what it drives, its cash, where NetLet would
/// pay it, NetLet's own notes, and how many drivers have a login.
struct CourierDetails: Decodable, Identifiable, Hashable, Sendable {
    let id: Int
    let name: String
    var nameAr: String? = nil
    var contactPhone: String? = nil
    var contactEmail: String? = nil
    /// active or suspended.
    let status: String
    var contactName: String? = nil
    var addressLine: String? = nil
    var governorate: String? = nil
    var commercialRegistration: String? = nil
    var tradeLicence: String? = nil
    /// `yyyy-mm-dd`, a Kuwaiti calendar day.
    var licenceExpiresOn: String? = nil
    var areas: [String]? = nil
    var vehicles: [String]? = nil
    var workDays: [String]? = nil
    /// `hh:mm` or `hh:mm:ss`, as Postgres keeps a time.
    var worksFrom: String? = nil
    var worksUntil: String? = nil
    var collectsCash = true
    var cashLimit: String? = nil
    var payoutIban: String? = nil
    var payoutAccountName: String? = nil
    var notes: String? = nil
    var drivers = 0

    private enum CodingKeys: String, CodingKey {
        case id, name, nameAr, contactPhone, contactEmail, status, contactName, addressLine, governorate, commercialRegistration
        case tradeLicence, licenceExpiresOn, areas, vehicles, workDays, worksFrom, worksUntil, collectsCash, cashLimit
        case payoutIban, payoutAccountName, notes, drivers
    }

    init(from decoder: Decoder) throws {
        let c = try decoder.container(keyedBy: CodingKeys.self)
        id = try c.decode(Int.self, forKey: .id)
        name = try c.decode(String.self, forKey: .name)
        nameAr = try c.decodeIfPresent(String.self, forKey: .nameAr)
        contactPhone = try c.decodeIfPresent(String.self, forKey: .contactPhone)
        contactEmail = try c.decodeIfPresent(String.self, forKey: .contactEmail)
        status = try c.decode(String.self, forKey: .status)
        contactName = try c.decodeIfPresent(String.self, forKey: .contactName)
        addressLine = try c.decodeIfPresent(String.self, forKey: .addressLine)
        governorate = try c.decodeIfPresent(String.self, forKey: .governorate)
        commercialRegistration = try c.decodeIfPresent(String.self, forKey: .commercialRegistration)
        tradeLicence = try c.decodeIfPresent(String.self, forKey: .tradeLicence)
        licenceExpiresOn = try c.decodeIfPresent(String.self, forKey: .licenceExpiresOn)
        areas = try c.decodeIfPresent([String].self, forKey: .areas)
        vehicles = try c.decodeIfPresent([String].self, forKey: .vehicles)
        workDays = try c.decodeIfPresent([String].self, forKey: .workDays)
        worksFrom = try c.decodeIfPresent(String.self, forKey: .worksFrom)
        worksUntil = try c.decodeIfPresent(String.self, forKey: .worksUntil)
        collectsCash = try c.decodeIfPresent(Bool.self, forKey: .collectsCash) ?? true
        cashLimit = try c.decodeIfPresent(String.self, forKey: .cashLimit)
        payoutIban = try c.decodeIfPresent(String.self, forKey: .payoutIban)
        payoutAccountName = try c.decodeIfPresent(String.self, forKey: .payoutAccountName)
        notes = try c.decodeIfPresent(String.self, forKey: .notes)
        drivers = try c.decodeIfPresent(Int.self, forKey: .drivers) ?? 0
    }

    init(id: Int, name: String, status: String) {
        self.id = id
        self.name = name
        self.status = status
    }
}

/// Every company, and whether 0097 is pasted (`ready`): before it, a company
/// keeps its name, phone and email and nothing more can be recorded.
struct CourierDetailsList: Decodable, Sendable {
    let ready: Bool
    let companies: [CourierDetails]
}

/// A driver's login, made (`dispatch.couriers.addNewDriver`).
struct DriverMade: Decodable, Sendable {
    let userId: Int
    let email: String
}

/// A company's form as typed — `CourierDraft` in
/// `Shared/inventory/courierProfile.ts`.
struct CourierDraft: Equatable, Sendable {
    var name = ""
    var nameAr = ""
    var contactName = ""
    var contactPhone = ""
    var contactEmail = ""
    var addressLine = ""
    var governorate = ""
    var commercialRegistration = ""
    var tradeLicence = ""
    /// `yyyy-mm-dd`, or empty.
    var licenceExpiresOn = ""
    var areas: [String] = []
    var vehicles: [String] = []
    var workDays: [String] = []
    /// `hh:mm`, or empty.
    var worksFrom = ""
    var worksUntil = ""
    var collectsCash = true
    var cashLimit = ""
    var payoutIban = ""
    var payoutAccountName = ""
    var notes = ""
}

/// The rule the website's form and the server ask
/// (`Shared/inventory/courierProfile.ts`), in Swift: every detail optional,
/// what is wrong refused. Tested on the TypeScript's own cases.
enum CourierRules {
    static let governorates = ["capital", "hawalli", "farwaniya", "ahmadi", "jahra", "mubarak-al-kabeer"]
    static let vehicles = ["bike", "car", "van", "truck"]
    static let weekDays = ["sun", "mon", "tue", "wed", "thu", "fri", "sat"]
    static let limits = (name: 160, nameAr: 160, contactName: 120, contactPhone: 40, contactEmail: 320, addressLine: 300,
                         commercialRegistration: 60, tradeLicence: 60, payoutAccountName: 160, notes: 1000)

    /// The fields a problem can be said under, in the form's order.
    enum Field: String, CaseIterable, Sendable {
        case name, contactPhone, contactEmail, licenceExpiresOn, worksFrom, worksUntil, cashLimit, payoutIban
    }

    /// The words for each problem, in the portal's dictionary.
    static func key(_ problem: String) -> String {
        switch problem {
        case "nameNeeded": return "courier.problem.nameNeeded"
        case "phoneShape": return "courier.problem.phoneShape"
        case "emailShape": return "courier.problem.emailShape"
        case "ibanInvalid": return "courier.problem.ibanInvalid"
        case "dayInvalid": return "courier.problem.dayInvalid"
        case "hoursBoth": return "courier.problem.hoursBoth"
        case "hoursOrder": return "courier.problem.hoursOrder"
        default: return "courier.problem.cashLimitShape"
        }
    }

    static func latinDigits(_ value: String) -> String {
        var out = ""
        for scalar in value.unicodeScalars {
            switch scalar.value {
            case 0x0660...0x0669: out.append(String(scalar.value - 0x0660))
            case 0x06F0...0x06F9: out.append(String(scalar.value - 0x06F0))
            case 0x066B: out.append(".")
            default: out.unicodeScalars.append(scalar)
            }
        }
        return out
    }

    /// A real calendar day written `yyyy-mm-dd`.
    static func isCalendarDay(_ value: String) -> Bool {
        let parts = value.split(separator: "-").map(String.init)
        guard parts.count == 3, parts[0].count == 4, parts[1].count == 2, parts[2].count == 2,
              let year = Int(parts[0]), let month = Int(parts[1]), let day = Int(parts[2]),
              (1900...2200).contains(year), (1...12).contains(month), day >= 1 else { return false }
        var calendar = Calendar(identifier: .gregorian)
        calendar.timeZone = TimeZone(secondsFromGMT: 0)!
        guard let date = calendar.date(from: DateComponents(year: year, month: month, day: day)) else { return false }
        return calendar.component(.month, from: date) == month && calendar.component(.day, from: date) == day
    }

    /// Minutes after midnight of `hh:mm`, or nil.
    static func minutes(_ value: String) -> Int? {
        let parts = value.split(separator: ":").map(String.init)
        guard parts.count >= 2, parts[0].count == 2, parts[1].count == 2, let hours = Int(parts[0]), let minutes = Int(parts[1]),
              (0...23).contains(hours), (0...59).contains(minutes) else { return nil }
        return hours * 60 + minutes
    }

    /// A cash limit as typed, or nil when it is not an amount above nothing.
    static func readCashLimit(_ value: String) -> String? {
        let typed = latinDigits(value.trimmingCharacters(in: .whitespaces))
        guard typed.range(of: "^\\d{1,9}(\\.\\d{1,3})?$", options: .regularExpression) != nil, let amount = Double(typed), amount > 0 else { return nil }
        return typed
    }

    private static func blank(_ value: String) -> Bool { value.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty }

    /// What is wrong, field by field (`courierProblems`).
    static func problems(_ draft: CourierDraft) -> [Field: String] {
        var problems: [Field: String] = [:]
        if blank(draft.name) { problems[.name] = "nameNeeded" }
        if !blank(draft.contactPhone) && !StoreRules.isValidKuwaitPhone(latinDigits(draft.contactPhone)) { problems[.contactPhone] = "phoneShape" }
        let email = draft.contactEmail.trimmingCharacters(in: .whitespaces)
        if !email.isEmpty && email.range(of: "^[^\\s@]+@[^\\s@]+\\.[^\\s@]+$", options: .regularExpression) == nil { problems[.contactEmail] = "emailShape" }
        if !draft.licenceExpiresOn.isEmpty && !isCalendarDay(draft.licenceExpiresOn) { problems[.licenceExpiresOn] = "dayInvalid" }
        let from = draft.worksFrom.isEmpty ? nil : minutes(draft.worksFrom)
        let until = draft.worksUntil.isEmpty ? nil : minutes(draft.worksUntil)
        if draft.worksFrom.isEmpty != draft.worksUntil.isEmpty || (!draft.worksFrom.isEmpty && from == nil) || (!draft.worksUntil.isEmpty && until == nil) {
            problems[.worksFrom] = "hoursBoth"
        } else if let from, let until, until <= from {
            problems[.worksUntil] = "hoursOrder"
        }
        if draft.collectsCash && !blank(draft.cashLimit) && readCashLimit(draft.cashLimit) == nil { problems[.cashLimit] = "cashLimitShape" }
        if !blank(draft.payoutIban) && !StoreRules.isValidIban(draft.payoutIban) { problems[.payoutIban] = "ibanInvalid" }
        return problems
    }

    /// "250.500" as a person types it, "250.5" — the web's `String(Number(…))`,
    /// written on the digits so a large amount never turns into "1.2e+06".
    static func plainAmount(_ stored: String) -> String {
        var text = stored.trimmingCharacters(in: .whitespaces)
        guard text.contains(".") else { return text }
        while text.hasSuffix("0") { text.removeLast() }
        if text.hasSuffix(".") { text.removeLast() }
        return text
    }

    /// A stored company back into the form (`courierDraftOf`).
    static func draft(of company: CourierDetails) -> CourierDraft {
        var draft = CourierDraft()
        draft.name = company.name
        draft.nameAr = company.nameAr ?? ""
        draft.contactName = company.contactName ?? ""
        draft.contactPhone = company.contactPhone ?? ""
        draft.contactEmail = company.contactEmail ?? ""
        draft.addressLine = company.addressLine ?? ""
        draft.governorate = governorates.contains(company.governorate ?? "") ? company.governorate ?? "" : ""
        draft.commercialRegistration = company.commercialRegistration ?? ""
        draft.tradeLicence = company.tradeLicence ?? ""
        draft.licenceExpiresOn = company.licenceExpiresOn ?? ""
        draft.areas = governorates.filter { company.areas?.contains($0) == true }
        draft.vehicles = vehicles.filter { company.vehicles?.contains($0) == true }
        draft.workDays = weekDays.filter { company.workDays?.contains($0) == true }
        draft.worksFrom = company.worksFrom.map { String($0.prefix(5)) } ?? ""
        draft.worksUntil = company.worksUntil.map { String($0.prefix(5)) } ?? ""
        draft.collectsCash = company.collectsCash
        draft.cashLimit = company.cashLimit.map(plainAmount) ?? ""
        draft.payoutIban = company.payoutIban ?? ""
        draft.payoutAccountName = company.payoutAccountName ?? ""
        draft.notes = company.notes ?? ""
        return draft
    }

    /// The form as the API takes it. Before 0097 only the four fields the
    /// table had are sent, so a company is never refused for a detail the
    /// database cannot hold yet.
    static func request(_ draft: CourierDraft, ready: Bool) -> API.CourierForm {
        func text(_ value: String) -> OrNull<String> { .text(value) }
        let none = OrNull<String>(nil)
        return API.CourierForm(
            name: draft.name.trimmingCharacters(in: .whitespacesAndNewlines),
            nameAr: text(draft.nameAr),
            contactPhone: text(draft.contactPhone),
            contactEmail: text(draft.contactEmail),
            contactName: ready ? text(draft.contactName) : none,
            addressLine: ready ? text(draft.addressLine) : none,
            governorate: ready ? text(draft.governorate) : none,
            commercialRegistration: ready ? text(draft.commercialRegistration) : none,
            tradeLicence: ready ? text(draft.tradeLicence) : none,
            licenceExpiresOn: ready ? text(draft.licenceExpiresOn) : none,
            areas: ready ? draft.areas : nil,
            vehicles: ready ? draft.vehicles : nil,
            workDays: ready ? draft.workDays : nil,
            worksFrom: ready ? text(draft.worksFrom) : none,
            worksUntil: ready ? text(draft.worksUntil) : none,
            collectsCash: ready ? draft.collectsCash : nil,
            cashLimit: ready && draft.collectsCash ? text(draft.cashLimit) : none,
            payoutIban: ready ? text(draft.payoutIban) : none,
            payoutAccountName: ready ? text(draft.payoutAccountName) : none,
            notes: ready ? text(draft.notes) : none
        )
    }

    /// Whether a licence's last day has passed on Kuwait's calendar, or ends
    /// within a month (`licenceState`).
    static func licenceState(_ expiresOn: String?, today: String) -> String {
        guard let expiresOn, !expiresOn.isEmpty else { return "none" }
        if expiresOn < today { return "expired" }
        var calendar = Calendar(identifier: .gregorian)
        calendar.timeZone = TimeZone(secondsFromGMT: 0)!
        let formatter = DateFormatter()
        formatter.calendar = calendar
        formatter.locale = Locale(identifier: "en_US_POSIX")
        formatter.timeZone = calendar.timeZone
        formatter.dateFormat = "yyyy-MM-dd"
        guard let start = formatter.date(from: today), let soon = calendar.date(byAdding: .day, value: 30, to: start) else { return "valid" }
        return expiresOn <= formatter.string(from: soon) ? "soon" : "valid"
    }

    /// A password NetLet suggests for a driver's new login: three groups of
    /// four from characters nobody mixes up (`makePassword` on the web), held
    /// to the shop's own floor like any typed one.
    static func makePassword() -> String {
        let letters = Array("abcdefghjkmnpqrtuvwxyzABCDEFGHJKLMNPQRTUVWXYZ")
        let digits = Array("23456789")
        let capitals = Array("ABCDEFGHJKLMNPQRTUVWXYZ")
        let alphabet = letters + digits
        while true {
            var characters = (0..<12).map { _ in alphabet.randomElement()! }
            characters[1] = digits.randomElement()!
            characters[4] = capitals.randomElement()!
            let password = String(characters[0..<4]) + "-" + String(characters[4..<8]) + "-" + String(characters[8..<12])
            if Validation.checkPassword(password).acceptable { return password }
        }
    }
}

extension API {
    /// A company's form as the API takes it (`courierInput` in the router):
    /// every detail optional, so the four fields of an older app still make one.
    struct CourierForm: Encodable, Sendable {
        let name: String
        let nameAr: OrNull<String>
        let contactPhone: OrNull<String>
        let contactEmail: OrNull<String>
        let contactName: OrNull<String>
        let addressLine: OrNull<String>
        let governorate: OrNull<String>
        let commercialRegistration: OrNull<String>
        let tradeLicence: OrNull<String>
        let licenceExpiresOn: OrNull<String>
        let areas: [String]?
        let vehicles: [String]?
        let workDays: [String]?
        let worksFrom: OrNull<String>
        let worksUntil: OrNull<String>
        let collectsCash: Bool?
        let cashLimit: OrNull<String>
        let payoutIban: OrNull<String>
        let payoutAccountName: OrNull<String>
        let notes: OrNull<String>
    }

    /// The same form, for one company already recorded: flat, as the router
    /// takes it, the company's id beside its fields.
    struct CourierUpdate: Encodable, Sendable {
        let courierId: Int
        let name: String
        let nameAr: OrNull<String>
        let contactPhone: OrNull<String>
        let contactEmail: OrNull<String>
        let contactName: OrNull<String>
        let addressLine: OrNull<String>
        let governorate: OrNull<String>
        let commercialRegistration: OrNull<String>
        let tradeLicence: OrNull<String>
        let licenceExpiresOn: OrNull<String>
        let areas: [String]?
        let vehicles: [String]?
        let workDays: [String]?
        let worksFrom: OrNull<String>
        let worksUntil: OrNull<String>
        let collectsCash: Bool?
        let cashLimit: OrNull<String>
        let payoutIban: OrNull<String>
        let payoutAccountName: OrNull<String>
        let notes: OrNull<String>

        init(courierId: Int, form: CourierForm) {
            self.courierId = courierId
            name = form.name
            nameAr = form.nameAr
            contactPhone = form.contactPhone
            contactEmail = form.contactEmail
            contactName = form.contactName
            addressLine = form.addressLine
            governorate = form.governorate
            commercialRegistration = form.commercialRegistration
            tradeLicence = form.tradeLicence
            licenceExpiresOn = form.licenceExpiresOn
            areas = form.areas
            vehicles = form.vehicles
            workDays = form.workDays
            worksFrom = form.worksFrom
            worksUntil = form.worksUntil
            collectsCash = form.collectsCash
            cashLimit = form.cashLimit
            payoutIban = form.payoutIban
            payoutAccountName = form.payoutAccountName
            notes = form.notes
        }
    }

    struct NewDriver: Encodable, Sendable {
        let courierId: Int
        let name: String
        let email: String
        let password: String
    }

    struct DriverReset: Encodable, Sendable {
        let courierId: Int
        let userId: Int
        let locale: String
    }

    static let courierDetails = Procedure<NoInput, CourierDetailsList>(query: "dispatch.couriers.details")
    static let updateCourier = Procedure<CourierUpdate, Acknowledged>(mutation: "dispatch.couriers.update")
    static let addNewDriver = Procedure<NewDriver, DriverMade>(mutation: "dispatch.couriers.addNewDriver")
    static let sendDriverReset = Procedure<DriverReset, ResetSent>(mutation: "dispatch.couriers.sendDriverReset")
}
