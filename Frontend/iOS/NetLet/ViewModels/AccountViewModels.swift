import Foundation
import Observation

/// The account's own details: display name, sign-in email and password, each
/// its own small form with its own Save — one Save across all three would
/// change a password somebody opened the screen to fix a spelling in.
@Observable
@MainActor
final class ProfileViewModel {
    enum Form: Hashable {
        /// The gender and the birthday, one row with one Save, on the owner's word.
        case name, phone, about, password
    }

    var firstName = ""
    var lastName = ""
    /// The phone as typed; `+965` is drawn before the box.
    var phone = ""
    /// The gender being chosen, "male" or "female", or nil.
    var gender: String?
    /// The birthday being chosen, `yyyy-mm-dd`, or empty.
    var birthday = ""
    var currentPassword = ""
    var newPassword = ""
    /// The new password typed again, which must be the same.
    var newPasswordAgain = ""

    /// What the server holds, which the boxes are compared with.
    private(set) var details = ProfileDetails.none
    private(set) var loaded = false
    /// The details could not be read: the rows say so rather than "Not
    /// added" over a phone or a birthday the account holds.
    private(set) var detailsFailed = false
    private(set) var savedFirst = ""
    private(set) var savedLast = ""

    private(set) var saving: Form?
    private(set) var problems: [Form: String] = [:]
    /// The last form saved, for its confirmation line.
    private(set) var saved: Form?

    private let account: AccountServicing

    init(account: AccountServicing, user: User?) {
        self.account = account
        let guess = ProfileDetails.split(user?.name)
        firstName = guess.first
        lastName = guess.last
        savedFirst = guess.first
        savedLast = guess.last
    }

    /// The details, once; an account with no name parts keeps the split of its
    /// display name as the starting guess, never saved for it.
    func load() async {
        guard !loaded else { return }
        let answer: ProfileDetails
        do {
            answer = try await account.profileDetails()
        } catch {
            if APIError.from(error) != .cancelled { detailsFailed = true }
            return
        }
        detailsFailed = false
        loaded = true
        adopt(answer)
        if answer.firstName?.isEmpty == false || answer.lastName?.isEmpty == false {
            firstName = answer.firstName ?? ""
            lastName = answer.lastName ?? ""
            savedFirst = firstName
            savedLast = lastName
        }
    }

    var nameChanged: Bool {
        firstName.trimmingCharacters(in: .whitespacesAndNewlines) != savedFirst.trimmingCharacters(in: .whitespacesAndNewlines)
            || lastName.trimmingCharacters(in: .whitespacesAndNewlines) != savedLast.trimmingCharacters(in: .whitespacesAndNewlines)
    }

    var phoneChanged: Bool {
        phone.trimmingCharacters(in: .whitespacesAndNewlines) != storedPhone
    }

    var birthdayChanged: Bool { birthday != (details.birthday ?? "") }

    /// Whether the gender-and-birthday row holds anything not yet saved.
    var aboutChanged: Bool { gender != details.gender || birthdayChanged }

    private var storedPhone: String { details.phone.map(PhoneNumber.display) ?? "" }

    func saveName() async -> User? {
        if let problem = Validation.nameProblem(first: firstName, last: lastName) {
            problems[.name] = problem
            return nil
        }
        let first = firstName.trimmingCharacters(in: .whitespacesAndNewlines)
        let last = lastName.trimmingCharacters(in: .whitespacesAndNewlines)
        let user = await run(.name) { try await self.account.updateNameParts(first: first, last: last) }
        if user != nil {
            firstName = first
            lastName = last
            savedFirst = first
            savedLast = last
        }
        return user
    }

    func savePhone() async {
        if let problem = Validation.profilePhoneProblem(phone) {
            problems[.phone] = problem
            return
        }
        await save(.phone, API.DetailsPatch(phone: .text(phone)))
    }

    /// A gender pressed is a choice in the open row, not a save; pressing the
    /// chosen one again takes it away.
    func pick(gender next: String) {
        gender = gender == next ? nil : next
    }

    /// The gender and the birthday together, sending only what changed of them.
    func saveAbout() async {
        if !birthday.isEmpty, let problem = Validation.birthdayProblem(birthday, today: StoreRules.kuwaitDay(Date())) {
            problems[.about] = problem
            return
        }
        var patch = API.DetailsPatch()
        if gender != details.gender { patch.gender = OrNull(gender) }
        if birthdayChanged { patch.birthday = OrNull(birthday.isEmpty ? nil : birthday) }
        guard patch.gender != nil || patch.birthday != nil else { return }
        await save(.about, patch)
    }

    private func save(_ form: Form, _ patch: API.DetailsPatch) async {
        if let answer = await run(form, { try await self.account.saveProfileDetails(patch) }) { adopt(answer) }
    }

    private func adopt(_ answer: ProfileDetails) {
        details = answer
        phone = storedPhone
        gender = answer.gender
        birthday = answer.birthday ?? ""
    }

    /// The password asks again for the current one: an open session on a
    /// shared phone should not be enough to take the account over.
    func savePassword() async -> Bool {
        if currentPassword.isEmpty {
            problems[.password] = "auth.passwordRequired"
            return false
        }
        if let problem = Validation.newPasswordProblem(newPassword) {
            problems[.password] = problem
            return false
        }
        if let problem = Validation.passwordAgainProblem(newPassword, again: newPasswordAgain) {
            problems[.password] = problem
            return false
        }
        let done: Bool? = await run(.password) {
            try await self.account.changePassword(current: self.currentPassword, new: self.newPassword)
            return true
        }
        if done == true {
            currentPassword = ""
            newPassword = ""
            newPasswordAgain = ""
        }
        return done == true
    }

    /// A row closed without saving: its boxes go back to what is saved, and its refusal with it.
    func cancel(_ form: Form) {
        problems[form] = nil
        switch form {
        case .name: firstName = savedFirst; lastName = savedLast
        case .phone: phone = storedPhone
        case .about: gender = details.gender; birthday = details.birthday ?? ""
        case .password: currentPassword = ""; newPassword = ""; newPasswordAgain = ""
        }
    }

    private func run<Value>(_ form: Form, _ work: @escaping @MainActor () async throws -> Value) async -> Value? {
        problems[form] = nil
        saved = nil
        saving = form
        defer { saving = nil }
        do {
            let value = try await work()
            saved = form
            return value
        } catch {
            problems[form] = APIError.from(error).messageKey(knownKey: Phrasebook.shared.has)
            return nil
        }
    }
}

/// The shopper's orders, a page at a time, newest first.
@Observable
@MainActor
final class OrdersViewModel {
    private(set) var orders: LoadState<[OrderSummary]> = .idle
    private(set) var total = 0
    private(set) var loadingMore = false
    /// The next page could not be read: the list's foot says so with Try
    /// again. It ended the list instead, so a shopper with thirty orders saw
    /// twenty and took them for all.
    private(set) var moreFailed = false
    /// How many orders each view holds under the search and period (the chips).
    private(set) var counts: [String: Int]?
    private(set) var atCeiling = false
    /// The chips' choices — stores, years, the first day — over every order.
    private(set) var facets: OrderFacets?
    /// The chip pressed: a view of the orders, or "returns" or "reviews".
    private(set) var tab: String
    /// The search and the period, sent with every page.
    private(set) var filters = OrderFilters()
    /// The Returns and Reviews tabs' lists, read once the page appears for
    /// their chips' numbers too.
    let returns: Loader<[ShopperReturn]>
    let reviews: Loader<[ReviewableLine]>
    private var page = 1
    /// Which answer is the latest: a filter changed mid-flight leaves the
    /// answer to the old one unread rather than drawn over the new.
    private var asked = 0

    private let service: OrderServicing

    init(
        service: OrderServicing,
        tab: String = "all",
        returns: @escaping @MainActor () async throws -> [ShopperReturn],
        reviews: @escaping @MainActor () async throws -> [ReviewableLine]
    ) {
        self.service = service
        self.tab = tab
        self.returns = Loader(returns)
        self.reviews = Loader(reviews)
    }

    var canLoadMore: Bool { (orders.value?.count ?? 0) < total }
    /// Whether what is shown is the orders, which the search and the date narrow
    /// — not the returns or the reviews, the filter page's two lists.
    var onOrders: Bool { !["returns", "reviews"].contains(tab) }
    /// Whether anything narrows the list, so an empty answer is "nothing matches" rather than "no orders".
    var narrowed: Bool { filters.view != "all" || !filters.q.isEmpty || chipsNarrow }
    /// Whether any filter narrows the list (the order of it narrows nothing).
    var chipsNarrow: Bool { OrderFilterRules.narrowingCount(filters) > 0 }
    /// How many filters are on, for the filter button: the status or a list, and the date once.
    var filtersOn: Int {
        let dated = filters.period != "all" || filters.from != nil || filters.to != nil
        return (tab != "all" ? 1 : 0) + (dated ? 1 : 0)
    }
    /// The Returns chip's number: every return asked for.
    var returnsCount: Int? { returns.value?.count }
    /// The Reviews chip's number: what can still be rated.
    var reviewsCount: Int? { reviews.value.map { $0.filter { $0.eligibility.allowed && $0.review == nil }.count } }

    /// The tab pressed, drawn at once — `choose(tab:)` then asks for its list.
    func pick(tab next: String) { tab = next }

    func choose(tab next: String) async {
        tab = next
        if onOrders, filters.view != next {
            filters.view = next
            await load()
        }
    }

    func search(_ q: String) async {
        let typed = q.trimmingCharacters(in: .whitespacesAndNewlines)
        guard typed != filters.q else { return }
        filters.q = typed
        // A search is of the orders: from the returns or the reviews it goes back to them.
        if !onOrders, !typed.isEmpty {
            tab = "all"
            filters.view = "all"
        }
        await load()
    }

    /// The filter page's choices, applied together by Show orders: a status or
    /// one of the two lists (or every order), and the date.
    func apply(tab next: String, period: String, from: String?, to: String?) async {
        tab = next
        var changed = filters
        changed.view = ["returns", "reviews"].contains(next) ? "all" : next
        changed.period = from != nil || to != nil ? "all" : period
        changed.from = from
        changed.to = to
        // What the filter page no longer offers goes with any choice.
        changed.store = nil
        changed.payment = "all"
        changed.total = "all"
        changed.sort = "newest"
        filters = changed
        await load()
    }

    /// A chip's choice, then the list it leaves.
    func choose(_ change: (inout OrderFilters) -> Void) async {
        var next = filters
        change(&next)
        guard next != filters else { return }
        filters = next
        await load()
    }

    /// Every filter back as it was — the status or list and the date; the search stays.
    func clearChips() async {
        tab = "all"
        await choose { filters in
            filters.view = "all"
            filters.period = "all"
            filters.from = nil
            filters.to = nil
            filters.store = nil
            filters.payment = "all"
            filters.total = "all"
            filters.sort = "newest"
        }
    }

    /// The status or list chip's cross: every order again.
    func clearTab() async {
        tab = "all"
        filters.view = "all"
        await load()
    }

    /// The search row closed: its words go with it.
    func clearSearch() async {
        guard !filters.q.isEmpty else { return }
        filters.q = ""
        await load()
    }

    func clearFilters() async {
        tab = "all"
        filters = OrderFilters()
        await load()
    }

    func load() async {
        if tab != "all", onOrders { filters.view = tab }
        asked += 1
        let mine = asked
        if orders.value == nil { orders = .loading }
        do {
            let first = try await service.orders(page: 1, filters: filters)
            guard mine == asked else { return }
            page = 1
            moreFailed = false
            total = first.total
            counts = first.counts
            atCeiling = first.atCeiling ?? false
            if let found = first.facets { facets = found }
            orders = .loaded(first.rows)
        } catch {
            guard mine == asked else { return }
            let failure = APIError.from(error)
            if failure != .cancelled, orders.value == nil { orders = .failed(failure) }
        }
    }

    /// The orders, and the Returns and Reviews lists for their chips.
    func loadAll() async {
        async let lists: Void = loadLists()
        await load()
        await lists
    }

    func loadLists() async {
        async let returned: Void = returns.load()
        await reviews.load()
        await returned
    }

    /// Try again at the list's foot.
    func retryMore() async {
        moreFailed = false
        await loadMore()
    }

    func loadMore() async {
        guard canLoadMore, !loadingMore, !moreFailed, let shown = orders.value else { return }
        loadingMore = true
        defer { loadingMore = false }
        let mine = asked
        let next: OrderPage
        do {
            next = try await service.orders(page: page + 1, filters: filters)
        } catch {
            // Said at the list's foot, never taken for its end.
            if mine == asked, APIError.from(error) != .cancelled { moreFailed = true }
            return
        }
        guard mine == asked else { return }
        moreFailed = false
        page += 1
        let known = Set(shown.map(\.id))
        let fresh = next.rows.filter { !known.contains($0.id) }
        orders = .loaded(shown + fresh)
        // A page that adds nothing is the end, whatever the count said.
        total = fresh.isEmpty ? shown.count : next.total
    }
}

/// One order, opened.
@Observable
@MainActor
final class OrderDetailViewModel {
    let reference: String
    private(set) var detail: LoadState<OrderDetail> = .idle
    /// The server has no order by that reference for this account — a link
    /// from an email or a notice opened while signed in as somebody else. The
    /// web's `orders.detailMissing`, not a failure with Try again.
    private(set) var missing = false
    private let service: OrderServicing

    init(reference: String, service: OrderServicing) {
        self.reference = reference
        self.service = service
    }

    func load() async {
        if detail.value == nil { detail = .loading }
        do {
            guard let found = try await service.order(reference: reference) else {
                missing = true
                detail = .idle
                return
            }
            missing = false
            detail = .loaded(found)
        } catch {
            let failure = APIError.from(error)
            // A reload that failed — after an act, or a pull — keeps the order
            // on screen; only a first read that failed is drawn as a failure
            // (the web's `failedToLoad`).
            if failure != .cancelled, detail.value == nil { detail = .failed(failure) }
        }
    }
}

/// Where an order is, in the shop's words — the web's `AccountOrders` mapping.
@MainActor
enum OrderWording {
    static func progress(_ progress: OrderProgress, language: LanguageSettings) -> String {
        switch progress.kind {
        case "cancelled": return language.t("orders.progressCancelled")
        case "returned": return language.t("orders.progressReturned")
        case "delivered":
            if let at = progress.at, let date = ISO8601.withFraction.date(from: at) ?? ISO8601.plain.date(from: at) {
                return language.t("orders.progressDeliveredOn", ["date": OrderWording.date(date, language: language.current)])
            }
            return language.t("orders.progressDelivered")
        case "partlyDelivered":
            return language.t("orders.progressPartly", ["delivered": "\(progress.delivered ?? 0)", "of": "\(progress.of ?? 0)"])
        case "onTheWay": return language.t("orders.progressOnTheWay")
        case "preparing": return language.t("orders.progressPreparing")
        default:
            return progress.preordered == true ? language.t("orders.progressPreordered") : language.t("orders.progressReceived")
        }
    }

    /// How it is paid: cash on the door until a driver has collected it, or
    /// paid online instead (0086), when the driver collects nothing.
    static func payment(status: String, method: String? = nil, language: LanguageSettings) -> String {
        switch status {
        case "paid": return language.t("orders.statusPaid")
        case "refunded": return language.t("orders.statusRefunded")
        case "cancelled": return language.t("orders.statusCancelled")
        case "pending_payment" where method.map(OnlineMethodWords.online.contains) == true: return language.t("orders.paidOnline")
        default: return language.t("orders.payOnDelivery")
        }
    }

    static func line(_ fulfilment: String, language: LanguageSettings) -> String {
        switch fulfilment {
        case "preparing": return language.t("orders.linePreparing")
        case "shipped": return language.t("orders.lineShipped")
        case "delivered": return language.t("orders.lineDelivered")
        case "cancelled": return language.t("orders.lineCancelled")
        case "returned": return language.t("orders.lineReturned")
        default: return language.t("orders.linePending")
        }
    }

    /// A day and a time, in Kuwait's time — the web's `useDateTimeFormat`.
    static func dateTime(_ date: Date, language: Language) -> String {
        isolated(KeptFormatters.date(date, key: "dateTime|\(language.rawValue)") {
            let formatter = DateFormatter()
            formatter.locale = language.dateLocale
            formatter.timeZone = TimeZone(identifier: "Asia/Kuwait")
            formatter.dateStyle = .medium
            formatter.timeStyle = .short
            return formatter
        })
    }

    /// A day the server sends as `yyyy-mm-dd`, which is a Kuwaiti day already.
    static func day(_ text: String, language: Language) -> String {
        let parsed = KeptFormatters.date(from: String(text.prefix(10)), key: "day|read") {
            let reader = DateFormatter()
            reader.dateFormat = "yyyy-MM-dd"
            reader.locale = Locale(identifier: "en_US_POSIX")
            reader.timeZone = TimeZone(identifier: "Asia/Kuwait")
            return reader
        }
        guard let parsed else { return text }
        return date(parsed, language: language)
    }

    /// "November 2026" from a `yyyy-mm` key — the finance report's months,
    /// which are UTC buckets and say so, so it is read and written in UTC (the
    /// web's `monthLabel`). A key it cannot read is given back as it came.
    static func month(_ key: String, language: Language) -> String {
        let parsed = KeptFormatters.date(from: key, key: "month|read") {
            let reader = DateFormatter()
            reader.dateFormat = "yyyy-MM"
            reader.locale = Locale(identifier: "en_US_POSIX")
            reader.timeZone = TimeZone(identifier: "UTC")
            return reader
        }
        guard let parsed, key.count == 7 else { return key }
        return isolated(KeptFormatters.date(parsed, key: "month|\(language.rawValue)") {
            let formatter = DateFormatter()
            formatter.locale = language.dateLocale
            formatter.timeZone = TimeZone(identifier: "UTC")
            formatter.setLocalizedDateFormatFromTemplate("MMMMy")
            return formatter
        })
    }

    /// Every date in Kuwait's time, whoever is reading — the web's `SHOP_TIME_ZONE`.
    /// Written by formatters made once (`KeptFormatters`): a list of orders
    /// or notices writes one of these a row.
    static func date(_ date: Date, language: Language) -> String {
        isolated(KeptFormatters.date(date, key: "date|\(language.rawValue)") {
            let formatter = DateFormatter()
            formatter.locale = language.dateLocale
            formatter.timeZone = TimeZone(identifier: "Asia/Kuwait")
            formatter.dateStyle = .medium
            formatter.timeStyle = .none
            return formatter
        })
    }

    /// A date set apart from the line it sits in (first-strong isolate). An
    /// Arabic date carries right-to-left marks between its parts, so inside a
    /// line that reads left to right — a Latin reference and a centre's name
    /// before it — its parts were reordered, and "11/10/2026" was drawn
    /// "112026/10/". Isolated, it lays out as one piece wherever it lands.
    static func isolated(_ text: String) -> String { "\u{2068}\(text)\u{2069}" }
}

/// A store's own listings.
@Observable
@MainActor
final class SellerListingsViewModel {
    private(set) var listings: LoadState<[SellerProduct]> = .idle
    private(set) var total = 0
    private let service: SellerServicing

    init(service: SellerServicing) {
        self.service = service
    }

    func load(vendorId: Int?) async {
        if listings.value == nil { listings = .loading }
        do {
            let page = try await service.listings(vendorId: vendorId, page: 1)
            total = page.total
            listings = .loaded(page.rows)
        } catch {
            let failure = APIError.from(error)
            if failure != .cancelled, listings.value == nil { listings = .failed(failure) }
        }
    }
}
