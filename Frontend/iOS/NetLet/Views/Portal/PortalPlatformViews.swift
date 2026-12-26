import SwiftUI

// MARK: - Standing orders

/// Subscribe & Save on NetLet's desk — the web's `/admin/subscriptions`: how
/// many standing orders run, how many wait, and the run by hand for a shop
/// whose daily schedule is not set up.
struct PortalSubscriptionsView: View {
    @State private var overview: SubscriptionOverview?
    @State private var failed: APIError?
    @State private var running = false
    @Environment(AppModel.self) private var app
    @Environment(LanguageSettings.self) private var l

    var body: some View {
        PortalScreen(title: l.t("subscriptions.adminTitle"), intro: l.t("subscriptions.adminNote"), refresh: { await load() }) {
            if let overview {
                PortalNotice(text: l.t(overview.scheduled ? "subscriptions.scheduled" : "subscriptions.notScheduled"), tone: overview.scheduled ? .success : .warning)
                LazyVGrid(columns: [GridItem(.flexible(), spacing: 10), GridItem(.flexible(), spacing: 10)], spacing: 10) {
                    PortalStat(label: l.t("subscriptions.countActive"), value: "\(overview.active)")
                    PortalStat(label: l.t("subscriptions.countPaused"), value: "\(overview.paused)")
                    PortalStat(label: l.t("subscriptions.countDue"), value: "\(overview.due)")
                }
                Button {
                    Task { await run() }
                } label: {
                    HStack(spacing: 8) {
                        if running { ProgressView().tint(.white) }
                        Text(l.t("subscriptions.runNow"))
                    }
                }
                .buttonStyle(PrimaryButtonStyle())
                .disabled(running)
            } else if let failed {
                ErrorStateView(error: failed) { await load() }
            } else {
                ProgressView().tint(Brand.navy).frame(maxWidth: .infinity, minHeight: 120)
            }
            PortalAutoPurchaseOverview()
        }
        .task { await load() }
    }

    private func load() async {
        do {
            overview = try await app.services.api.call(API.subscriptionOverview)
            failed = nil
        } catch {
            let failure = APIError.from(error)
            if failure != .cancelled, overview == nil { failed = failure }
        }
    }

    private func run() async {
        running = true
        defer { running = false }
        var summary: SubscriptionRun?
        guard await app.attempt(fallback: "admin.saveFailed", {
            summary = try await app.services.api.call(API.runDueSubscriptions)
        }), let summary else { return }
        app.toast(l.t("subscriptions.ran", ["placed": "\(summary.placed)", "outOfStock": "\(summary.outOfStock)", "paused": "\(summary.paused)"]))
        await load()
    }
}

/// Auto purchase (0095) beside the standing orders — the web's
/// `AutoPurchaseOverview`: whether the hourly scheduler is calling, what is
/// on, paused and due, and the same "run now".
private struct PortalAutoPurchaseOverview: View {
    @State private var overview: AutoPurchaseOverview?
    @State private var failed: APIError?
    @State private var running = false
    @Environment(AppModel.self) private var app
    @Environment(LanguageSettings.self) private var l

    var body: some View {
        VStack(alignment: .leading, spacing: 12) {
            Text(l.t("auto.adminTitle")).font(.inter(17, .heavy)).foregroundStyle(Brand.navy).accessibilityAddTraits(.isHeader).padding(.top, 12)
            Text(l.t("auto.adminNote")).font(.inter(13)).foregroundStyle(Brand.muted).fixedSize(horizontal: false, vertical: true)
            if let overview {
                if !overview.ready {
                    PortalNotice(text: l.t("auto.adminNotOpen"), tone: .warning)
                } else {
                    let hourly = overview.lastTick.map { Date().timeIntervalSince($0) <= 2 * 3600 } ?? false
                    PortalNotice(text: hourly ? l.t("auto.adminHourly", ["when": OrderWording.dateTime(overview.lastTick ?? Date(), language: l.current)]) : l.t("auto.adminDaily"), tone: hourly ? .success : .warning)
                    LazyVGrid(columns: [GridItem(.flexible(), spacing: 10), GridItem(.flexible(), spacing: 10)], spacing: 10) {
                        PortalStat(label: l.t("auto.countActive"), value: "\(overview.active)")
                        PortalStat(label: l.t("auto.countPaused"), value: "\(overview.paused)")
                        PortalStat(label: l.t("auto.countDue"), value: "\(overview.due)")
                    }
                    Button {
                        Task { await run() }
                    } label: {
                        HStack(spacing: 8) {
                            if running { ProgressView().tint(Brand.navy) }
                            Text(l.t("auto.adminRunNow"))
                        }
                    }
                    .buttonStyle(SecondaryButtonStyle())
                    .disabled(running)
                }
            } else if let failed {
                ErrorStateView(error: failed) { await load() }
            }
        }
        .task { await load() }
    }

    private func load() async {
        do {
            overview = try await app.services.api.call(API.autoPurchaseOverview)
            failed = nil
        } catch {
            let failure = APIError.from(error)
            if failure != .cancelled, overview == nil { failed = failure }
        }
    }

    private func run() async {
        running = true
        defer { running = false }
        var summary: AutoPurchaseRun?
        guard await app.attempt(fallback: "admin.saveFailed", {
            summary = try await app.services.api.call(API.runDueAutoPurchases)
        }), let summary else { return }
        app.toast(l.t("auto.adminRan", ["due": "\(summary.due)", "placed": "\(summary.placed)", "partial": "\(summary.partial)", "skipped": "\(summary.skipped)", "paused": "\(summary.paused)"]))
        await load()
    }
}

// MARK: - The audit trail

/// Who did what, and who authorised them — the web's `/admin/audit`, with
/// "what the sellers changed" narrowed on the server and its unread count,
/// which only pressing the button clears.
struct PortalAuditView: View {
    /// A store's page opens its own history (`/admin/audit?vendor=`).
    var vendorId: Int? = nil

    @State private var sellersOnly = false
    /// The trail a page at a time, counted (`inventory.auditPage`): it was the
    /// newest hundred, which on a busy shop is the last afternoon, and said
    /// nothing about the rest.
    @State private var page: PortalPageOf<AuditEntry>?
    @State private var sellerRows: [AuditEntry]?
    @State private var pageNumber = 1
    @State private var area: String?
    @State private var store: Int?
    @State private var query = ""
    @State private var stores: [StoreRow] = []
    @State private var unseen: Int?
    @State private var failed: APIError?
    @State private var marking = false
    @Environment(AppModel.self) private var app
    @Environment(LanguageSettings.self) private var l

    private var rows: [AuditEntry]? { sellersOnly ? sellerRows : page?.rows }
    private var narrowed: Bool { area != nil || store != nil || !query.trimmingCharacters(in: .whitespaces).isEmpty }
    /// A role that reads the trail and not the stores (Settings alone) has no store to choose.
    private var seesStores: Bool { app.session.seller?.can("stores.view") == true }

    var body: some View {
        PortalScreen(title: l.t("admin.audit"), intro: l.t("admin.auditNote"), refresh: { await load() }) {
            PortalSegmented(label: l.t("admin.audit"), value: $sellersOnly, options: [
                (false, l.t("admin.auditEverything")),
                (true, (unseen ?? 0) > 0 ? "\(l.t("admin.sellerChanges")) (\(unseen ?? 0))" : l.t("admin.sellerChanges")),
            ])
            if let unseen {
                if unseen > 0 {
                    HStack(spacing: 10) {
                        Text(l.t("admin.auditUnseen", ["count": "\(unseen)"])).font(.inter(13, .semibold)).foregroundStyle(Brand.accentInk)
                        Spacer(minLength: 6)
                        Button(l.t("admin.auditMarkSeen")) { Task { await markSeen() } }
                            .buttonStyle(PortalSmallButtonStyle())
                            .disabled(marking)
                    }
                } else {
                    Text(l.t("admin.auditAllRead")).font(.inter(13)).foregroundStyle(Brand.muted)
                }
            }
            if !sellersOnly { filters }
            if let rows {
                if rows.isEmpty {
                    PortalEmpty(text: l.t(narrowed && !sellersOnly ? "admin.auditNoMatch" : "admin.noAudit"))
                } else {
                    VStack(spacing: 0) {
                        ForEach(rows) { entry in
                            AuditRow(entry: entry)
                            if entry.id != rows.last?.id { Divider() }
                        }
                    }
                    .padding(.horizontal, 14)
                    .background(RoundedRectangle(cornerRadius: 14, style: .continuous).fill(Brand.surface))
                    .overlay(RoundedRectangle(cornerRadius: 14, style: .continuous).strokeBorder(Brand.cardLine, lineWidth: 1))
                    if !sellersOnly, let page {
                        PortalPager(page: page.page, pageSize: page.pageSize, total: page.total) { next in
                            pageNumber = next
                            Task { await load() }
                        }
                    }
                }
            } else if let failed {
                ErrorStateView(error: failed) { await load() }
            } else {
                ProgressView().tint(Brand.navy).frame(maxWidth: .infinity, minHeight: 120)
            }
        }
        .task(id: query) {
            // The first load is at once; a search waits for typing to pause.
            if page != nil || sellerRows != nil {
                try? await Task.sleep(nanoseconds: 300_000_000)
                guard !Task.isCancelled else { return }
                pageNumber = 1
            } else {
                store = vendorId
            }
            await load()
        }
        .onChange(of: sellersOnly) {
            Task { await load() }
        }
    }

    /// The kind of act, the store and words in who did it or what it was done to.
    private var filters: some View {
        VStack(alignment: .leading, spacing: 8) {
            PortalSearchField(label: l.t("admin.auditSearch"), text: $query, hint: l.t("admin.auditSearchHint"))
            HStack(spacing: 8) {
                Menu {
                    Button(l.t("admin.auditAreaAll")) { choose(area: nil) }
                    ForEach(PortalRules.shared.auditAreas ?? [], id: \.self) { option in
                        Button(l.t("admin.auditArea.\(option)")) { choose(area: option) }
                    }
                } label: {
                    MenuField(text: area.map { l.t("admin.auditArea.\($0)") }, placeholder: l.t("admin.auditAreaAll"))
                }
                .accessibilityLabel(l.t("admin.auditAreaLabel"))
                if seesStores && stores.count > 1 {
                    Menu {
                        Button(l.t("admin.statusAllStores")) { choose(store: nil) }
                        ForEach(stores, id: \.id) { row in Button(row.name) { choose(store: row.id) } }
                    } label: {
                        MenuField(text: store.flatMap { id in stores.first { $0.id == id }?.name }, placeholder: l.t("admin.statusAllStores"))
                    }
                    .accessibilityLabel(l.t("admin.filterStore"))
                }
            }
        }
    }

    private func choose(area chosen: String?) {
        area = chosen
        pageNumber = 1
        Task { await load() }
    }

    private func choose(store chosen: Int?) {
        store = chosen
        pageNumber = 1
        Task { await load() }
    }

    private func load() async {
        do {
            let api = app.services.api
            let changes = try await api.call(API.sellerChanges, .init(limit: 100))
            unseen = changes.unseen
            if sellersOnly {
                sellerRows = changes.rows
            } else {
                let trimmed = query.trimmingCharacters(in: .whitespaces)
                page = try await api.call(API.auditPage, .init(area: area, vendorId: store, query: trimmed.isEmpty ? nil : trimmed, page: pageNumber))
            }
            failed = nil
            if seesStores && stores.isEmpty { stores = (try? await api.call(API.vendorRows, .init(pageSize: 200)))?.rows ?? [] }
        } catch {
            let failure = APIError.from(error)
            if failure != .cancelled, rows == nil { failed = failure }
        }
    }

    private func markSeen() async {
        marking = true
        defer { marking = false }
        if await app.attempt(fallback: "admin.saveFailed", { _ = try await app.services.api.call(API.markAuditSeen) }) {
            await load()
        }
    }
}

private struct AuditRow: View {
    let entry: AuditEntry
    @Environment(LanguageSettings.self) private var l

    var body: some View {
        VStack(alignment: .leading, spacing: 6) {
            HStack(alignment: .firstTextBaseline, spacing: 8) {
                VStack(alignment: .leading, spacing: 2) {
                    Text(actionLabel).font(.inter(14, .bold)).foregroundStyle(Brand.navy)
                    if let label = entry.subjectLabel, !label.isEmpty {
                        Text(label).font(.inter(13)).foregroundStyle(Brand.ink).lineLimit(2)
                    }
                }
                Spacer(minLength: 6)
                Text(OrderWording.dateTime(entry.createdAt, language: l.current)).font(.inter(12)).foregroundStyle(Brand.muted)
            }
            FlowLayout(spacing: 6) {
                if let change = entry.change {
                    // The two values in the page's words — a status by its
                    // name, money in full — each isolated, so a figure keeps
                    // its order on the Arabic page; the arrow points the way
                    // the page reads.
                    Text(changeLine(change.field, change.from, change.to))
                        .font(.inter(12))
                        .foregroundStyle(Brand.ink)
                        .padding(.horizontal, 6)
                        .padding(.vertical, 2)
                        .background(RoundedRectangle(cornerRadius: 6).fill(Brand.well))
                }
                Text(entry.automatic || entry.actorEmail == nil
                    ? l.t("admin.auditAutomatic")
                    : l.t("admin.auditBy", ["name": latin(entry.actorEmail ?? "")]))
                    .font(.inter(12)).foregroundStyle(Brand.body)
                if let role = entry.actorRole {
                    StatusPill(label: l.t(role == "admin" ? "admin.roleAdmin" : TeamWords.role(role)), tone: .waiting)
                }
                if let authorised = entry.authorisedByEmail {
                    Text(l.t("admin.auditAuthorisedBy", ["name": latin(authorised)])).font(.inter(12)).foregroundStyle(Brand.muted)
                }
            }
        }
        .padding(.vertical, 12)
        .accessibilityElement(children: .combine)
    }

    private func shown(_ field: String, _ value: AuditValue?) -> String {
        AuditWords.shown(field, value, action: entry.action, subjectType: entry.subjectType, language: l.current,
                         has: { Phrasebook.shared.has($0) }, t: { l.t($0) })
    }

    /// "Draft → Live", each value isolated so a Latin figure keeps its order
    /// inside an Arabic line, the line marked with the page's direction (the
    /// isolates leave it nothing strong to read one from) and the arrow
    /// pointing the way the page reads.
    private func changeLine(_ field: String, _ from: AuditValue?, _ to: AuditValue?) -> String {
        let arabic = l.current.isRightToLeft
        let isolate = { (text: String) in "\u{2068}\(text)\u{2069}" }
        return "\(arabic ? "\u{200F}" : "\u{200E}")\(isolate(shown(field, from))) \(arabic ? "←" : "→") \(isolate(shown(field, to)))"
    }

    /// The act's own words when the dictionary has them, its name otherwise.
    private var actionLabel: String {
        let key = "action.\(entry.action)"
        return Phrasebook.shared.has(key) ? l.t(key) : entry.action
    }
}

// MARK: - Fraud watch

/// Reviews and referrals that do not look like a shopper's own — the web's
/// `/admin/fraud` (3.6.5). Each row says what the shared rules noticed and
/// the counts behind it; nothing acts by itself. A review is hidden by a
/// person's press, with a reason, and shown again the same way.
struct PortalFraudView: View {
    /// `waiting` (the reviews the automatic check left for a person), `reviews` or `referrals`.
    @State private var view: String
    @State private var onlyFlagged = true
    @State private var reviews: [ReviewWatchRow]?
    @State private var referrals: [ReferralWatchRow]?
    @State private var waiting: WaitingReviews?
    @State private var failed: APIError?
    @Environment(AppModel.self) private var app
    @Environment(LanguageSettings.self) private var l

    init() {
        _view = State(initialValue: "reviews")
    }

    private var showReferrals: Bool { view == "referrals" }

    var body: some View {
        PortalScreen(title: l.t("fraud.title"), intro: l.t("fraud.intro"), refresh: { await load() }) {
            PortalSegmented(label: l.t("fraud.title"), value: $view, options: [
                ("waiting", l.t("review.waitingTile") + (waiting.map { $0.total > 0 ? " (\($0.total))" : "" } ?? "")),
                ("reviews", l.t("fraud.tabReviews")),
                ("referrals", l.t("fraud.tabReferrals")),
            ])
            if view != "waiting" {
                Toggle(l.t("fraud.onlyFlagged"), isOn: $onlyFlagged).font(.inter(14, .semibold)).foregroundStyle(Brand.navy).tint(Brand.navy)
            }
            if view == "waiting" {
                if let waiting {
                    if waiting.items.isEmpty {
                        PortalEmpty(text: l.t("review.waitingNone"))
                    } else {
                        Text(l.t("review.waitingIntro")).font(.inter(13)).foregroundStyle(Brand.muted).fixedSize(horizontal: false, vertical: true)
                        ForEach(waiting.items) { WaitingReviewCard(item: $0) { Task { await load() } } }
                    }
                } else { pending }
            } else if showReferrals {
                if let referrals {
                    let rows = onlyFlagged ? referrals.filter { !$0.flags.isEmpty } : referrals
                    if rows.isEmpty {
                        PortalEmpty(text: onlyFlagged ? l.t("fraud.noneFlagged", ["count": "\(referrals.count)"]) : l.t("fraud.noReferrals"))
                    } else {
                        ForEach(rows) { ReferralWatchCard(row: $0) }
                    }
                } else { pending }
            } else {
                if let reviews {
                    let rows = onlyFlagged ? reviews.filter { !$0.flags.isEmpty } : reviews
                    if rows.isEmpty {
                        PortalEmpty(text: onlyFlagged ? l.t("fraud.noneFlagged", ["count": "\(reviews.count)"]) : l.t("fraud.noReviews"))
                    } else {
                        ForEach(rows) { ReviewWatchCard(row: $0) { Task { await load() } } }
                    }
                } else { pending }
            }
        }
        .task {
            // Opening the desk reads the alerts that sent somebody here (3.6.5).
            _ = try? await app.services.api.call(API.fraudSeen, .init(desk: "watch"))
            // The reviews waiting for a person come first whenever any wait.
            if view == "reviews", let count = try? await app.services.api.call(API.waitingReviewCount), count > 0 {
                view = "waiting"
            } else {
                await load()
            }
        }
        .onChange(of: view) { Task { await load() } }
    }

    @ViewBuilder
    private var pending: some View {
        if let failed {
            ErrorStateView(error: failed) { await load() }
        } else {
            ProgressView().tint(Brand.navy).frame(maxWidth: .infinity, minHeight: 120)
        }
    }

    private func load() async {
        do {
            let api = app.services.api
            if view == "waiting" {
                waiting = try await api.call(API.waitingReviews)
            } else if showReferrals {
                referrals = try await api.call(API.referralWatch)
            } else {
                reviews = try await api.call(API.reviewWatch)
            }
            failed = nil
        } catch {
            let failure = APIError.from(error)
            if failure != .cancelled { failed = failure }
        }
    }
}

enum FraudWords {
    /// The words for a risk level, as the orders desk says them; low says nothing.
    static func risk(_ risk: String) -> String? {
        switch risk {
        case "high": return "admin.riskHigh"
        case "watch": return "admin.riskWatch"
        default: return nil
        }
    }

    static func flag(_ flag: OrderRisk.Flag, language: Language) -> String {
        let key = "fraud.\(flag.signal)"
        guard Phrasebook.shared.has(key) else { return flag.signal }
        return Phrasebook.shared.text(key, language: language, params: DeskWords.detail(flag.detail, language: language))
    }
}

private struct FraudFlags: View {
    let flags: [OrderRisk.Flag]
    @Environment(LanguageSettings.self) private var l

    var body: some View {
        if !flags.isEmpty {
            VStack(alignment: .leading, spacing: 4) {
                ForEach(flags, id: \.signal) { flag in
                    Text("· " + FraudWords.flag(flag, language: l.current))
                        .font(.inter(13, flag.serious ? .semibold : .regular))
                        .foregroundStyle(flag.serious ? Brand.danger : Brand.body)
                        .fixedSize(horizontal: false, vertical: true)
                }
            }
        }
    }
}

private struct ReviewWatchCard: View {
    let row: ReviewWatchRow
    let changed: () -> Void
    @State private var hiding = false
    @State private var reason = ""
    @State private var busy = false
    @Environment(AppModel.self) private var app
    @Environment(LanguageSettings.self) private var l

    var body: some View {
        PortalCard {
            HStack(alignment: .top, spacing: 8) {
                VStack(alignment: .leading, spacing: 3) {
                    (Text(row.productTitle) + Text(" · " + l.t("fraud.stars", ["rating": "\(row.rating)"])))
                        .font(.inter(14, .bold)).foregroundStyle(Brand.navy).fixedSize(horizontal: false, vertical: true)
                    Text(l.t("fraud.reviewBy", ["email": latin(row.reviewerEmail ?? "")]) + " · " + OrderWording.dateTime(row.createdAt, language: l.current))
                        .font(.inter(12)).foregroundStyle(Brand.muted).fixedSize(horizontal: false, vertical: true)
                }
                Spacer(minLength: 6)
                VStack(alignment: .trailing, spacing: 4) {
                    if row.hidden { StatusPill(label: l.t("fraud.hiddenPill"), tone: .waiting) }
                    if let risk = FraudWords.risk(row.risk) {
                        StatusPill(label: l.t(risk), tone: .portal(row.risk == "high" ? "danger" : "warning"))
                    }
                }
            }
            if (row.title ?? "").isEmpty == false || (row.body ?? "").isEmpty == false {
                (Text(row.title.map { $0 + " " } ?? "").fontWeight(.bold) + Text(row.body ?? ""))
                    .font(.inter(13)).foregroundStyle(Brand.ink).lineLimit(3)
            }
            FraudFlags(flags: row.flags)
            if row.hidden, let why = row.hiddenReason, !why.isEmpty {
                // A review waiting for its check carries `held:<reason>`; said in words.
                let held = why.hasPrefix("held:") ? l.t(WaitingReview.reasonKey(String(why.dropFirst(5).split(separator: " ").first ?? ""))) : why
                Text(l.t("fraud.hiddenBecause", ["reason": held])).font(.inter(13)).foregroundStyle(Brand.muted)
            }
            if row.hidden {
                Button(l.t("fraud.show")) { Task { await setHidden(false) } }
                    .buttonStyle(PortalSmallButtonStyle())
                    .disabled(busy)
            } else if hiding {
                // The web asks in a dialog with the reason under its sentence;
                // here the same question opens under the review it is about.
                VStack(alignment: .leading, spacing: 8) {
                    Divider()
                    Text(l.t("fraud.hideTitle")).font(.inter(14, .bold)).foregroundStyle(Brand.navy)
                    Text(l.t("fraud.hideBody")).font(.inter(13)).foregroundStyle(Brand.body).fixedSize(horizontal: false, vertical: true)
                    LabeledField(label: l.t("fraud.hideReason"), text: Binding(get: { reason }, set: { reason = String($0.prefix(200)) }))
                    HStack(spacing: 8) {
                        Spacer()
                        Button(l.t("common.cancel")) { hiding = false; reason = "" }.buttonStyle(PortalSmallButtonStyle())
                        Button(l.t("fraud.hide")) { Task { await setHidden(true) } }
                            .buttonStyle(PortalSmallButtonStyle(kind: .danger))
                            .disabled(busy)
                    }
                }
            } else {
                Button(l.t("fraud.hide")) { hiding = true }.buttonStyle(PortalSmallButtonStyle(kind: .danger))
            }
        }
    }

    private func setHidden(_ hidden: Bool) async {
        busy = true
        defer { busy = false }
        let why = reason.trimmingCharacters(in: .whitespaces)
        let input = API.HideReview(reviewId: row.id, hidden: hidden, reason: hidden && !why.isEmpty ? why : nil)
        if await app.attempt(done: hidden ? "fraud.hiddenDone" : "fraud.shownDone", feel: hidden ? .off : .on, fallback: "admin.saveFailed", {
            _ = try await app.services.api.call(API.setReviewHidden, input)
        }) {
            hiding = false
            reason = ""
            changed()
        }
    }
}

/// One review waiting for a person: Publish puts it on the product page, Keep
/// it off takes it down with a reason, like Hide — the web's "Waiting" view.
private struct WaitingReviewCard: View {
    let item: WaitingReview
    let changed: () -> Void
    @State private var keeping = false
    @State private var reason = ""
    @State private var busy = false
    @Environment(AppModel.self) private var app
    @Environment(LanguageSettings.self) private var l

    var body: some View {
        PortalCard {
            HStack(alignment: .top, spacing: 8) {
                VStack(alignment: .leading, spacing: 3) {
                    Text(item.productTitle).font(.inter(14, .bold)).foregroundStyle(Brand.navy).fixedSize(horizontal: false, vertical: true)
                    Text(l.t("review.byReviewer", ["email": latin(item.reviewerEmail ?? "")]) + " · " + OrderWording.dateTime(item.createdAt, language: l.current))
                        .font(.inter(12)).foregroundStyle(Brand.muted).fixedSize(horizontal: false, vertical: true)
                }
                Spacer(minLength: 6)
                StatusPill(label: l.t(WaitingReview.reasonKey(item.reason)), tone: .portal("warning"))
            }
            StarsView(rating: item.rating)
            if let concern = item.concern, !concern.isEmpty {
                Text(concern).font(.inter(13, .semibold)).foregroundStyle(Brand.danger).fixedSize(horizontal: false, vertical: true)
            }
            if (item.title ?? "").isEmpty == false || (item.body ?? "").isEmpty == false {
                (Text(item.title.map { $0 + " " } ?? "").fontWeight(.bold) + Text(item.body ?? ""))
                    .font(.inter(13)).foregroundStyle(Brand.ink).fixedSize(horizontal: false, vertical: true)
            }
            if !item.photos.isEmpty {
                ScrollView(.horizontal, showsIndicators: false) {
                    HStack(spacing: 8) {
                        ForEach(Array(item.photos.enumerated()), id: \.element) { index, photo in
                            RemoteImage(reference: photo, label: l.t("review.photoOf", ["index": "\(index + 1)", "count": "\(item.photos.count)", "author": item.reviewerEmail ?? ""]))
                                .frame(width: 96, height: 96)
                                .clipShape(RoundedRectangle(cornerRadius: 10, style: .continuous))
                        }
                    }
                }
            }
            if keeping {
                VStack(alignment: .leading, spacing: 8) {
                    Divider()
                    Text(l.t("fraud.hideTitle")).font(.inter(14, .bold)).foregroundStyle(Brand.navy)
                    Text(l.t("fraud.hideBody")).font(.inter(13)).foregroundStyle(Brand.body).fixedSize(horizontal: false, vertical: true)
                    LabeledField(label: l.t("fraud.hideReason"), text: Binding(get: { reason }, set: { reason = String($0.prefix(200)) }))
                    HStack(spacing: 8) {
                        Spacer()
                        Button(l.t("common.cancel")) { keeping = false; reason = "" }.buttonStyle(PortalSmallButtonStyle())
                        Button(l.t("review.keepOff")) { Task { await decide(publish: false) } }
                            .buttonStyle(PortalSmallButtonStyle(kind: .danger))
                            .disabled(busy)
                    }
                }
            } else {
                HStack(spacing: 8) {
                    Button(l.t("review.publish")) { Task { await decide(publish: true) } }
                        .buttonStyle(PortalSmallButtonStyle(kind: .primary))
                        .disabled(busy)
                    Button(l.t("review.keepOff")) { keeping = true }.buttonStyle(PortalSmallButtonStyle(kind: .danger))
                }
            }
        }
    }

    private func decide(publish: Bool) async {
        busy = true
        defer { busy = false }
        let why = reason.trimmingCharacters(in: .whitespaces)
        let input = API.HideReview(reviewId: item.id, hidden: !publish, reason: !publish && !why.isEmpty ? why : nil)
        if await app.attempt(done: publish ? "review.publishedToast" : "review.keptOffToast", feel: publish ? .on : .off, fallback: "admin.saveFailed", {
            _ = try await app.services.api.call(API.setReviewHidden, input)
        }) {
            keeping = false
            reason = ""
            changed()
        }
    }
}

private struct ReferralWatchCard: View {
    let row: ReferralWatchRow
    @Environment(LanguageSettings.self) private var l

    var body: some View {
        PortalCard {
            HStack(alignment: .top, spacing: 8) {
                VStack(alignment: .leading, spacing: 3) {
                    Text(l.t("fraud.referralLine", ["referrer": latin(row.referrerEmail ?? ""), "referred": latin(row.referredEmail ?? "")]))
                        .font(.inter(14, .bold)).foregroundStyle(Brand.navy).fixedSize(horizontal: false, vertical: true)
                    Text(OrderWording.dateTime(row.createdAt, language: l.current) + " · "
                        + (row.qualifiedAt.map { l.t("fraud.qualifiedOn", ["date": OrderWording.dateTime($0, language: l.current)]) } ?? l.t("fraud.notQualified")))
                        .font(.inter(12)).foregroundStyle(Brand.muted).fixedSize(horizontal: false, vertical: true)
                }
                Spacer(minLength: 6)
                if let risk = FraudWords.risk(row.risk) {
                    StatusPill(label: l.t(risk), tone: .portal(row.risk == "high" ? "danger" : "warning"))
                }
            }
            FraudFlags(flags: row.flags)
        }
    }
}

// MARK: - The switchboard

/// Every advanced feature, on or off for the whole shop — the web's
/// `/admin/features`. Turning one off asks first, since it closes a door for
/// every shopper at once; turning one on does not.
struct PortalFeaturesView: View {
    @State private var rows: [FeatureSwitch]?
    @State private var failed: APIError?
    @State private var confirming: String?
    /// Turning tax on changes what every order costs, so it asks first, saying the rate (0087).
    @State private var confirmingTax = false
    @State private var taxRate = "5.00"
    @State private var busy = false
    @Environment(AppModel.self) private var app
    @Environment(LanguageSettings.self) private var l

    var body: some View {
        PortalScreen(title: l.t("admin.features"), intro: l.t("features.note"), refresh: { await load() }) {
            if let rows {
                Text(l.t("features.summary", ["on": "\(rows.filter(\.enabled).count)", "total": "\(rows.count)"]))
                    .font(.inter(13, .semibold)).foregroundStyle(Brand.muted)
                ForEach(FeatureWords.groups, id: \.key) { group in
                    let members = rows.filter { FeatureWords.group($0.key) == group.key }
                    if !members.isEmpty {
                        PortalCard {
                            Text(l.t(group.title)).font(.inter(16, .bold)).foregroundStyle(Brand.navy).accessibilityAddTraits(.isHeader)
                            ForEach(members) { row in
                                Divider()
                                FeatureRow(row: row, busy: busy) { on in
                                    if !on { confirming = row.key } else if row.key == "tax" { confirmingTax = true } else { Task { await set(row.key, true) } }
                                }
                            }
                        }
                    }
                }
                // The return window (on the owner's word, "controlled by super admin, like
                // 14 days") and the referral programme's two rates — the web's two cards.
                SettingsCard(title: "tax.settingsTitle", intro: "tax.settingsIntro", keys: ["tax.ratePercent"])
                SettingsCard(title: "returns.settingsTitle", intro: "returns.settingsIntro", keys: ["returns.windowDays"])
                SettingsCard(title: "settings.title", intro: "settings.intro", keys: ["referral.productPercent", "referral.invitePercent"])
            } else if let failed {
                ErrorStateView(error: failed) { await load() }
            } else {
                ProgressView().tint(Brand.navy).frame(maxWidth: .infinity, minHeight: 120)
            }
        }
        .task { await load() }
        .confirmationDialog(confirming.map { l.t("features.confirmTitle", ["name": l.t(FeatureWords.name($0))]) } ?? "",
                            isPresented: Binding(get: { confirming != nil }, set: { if !$0 { confirming = nil } }),
                            titleVisibility: .visible) {
            Button(l.t("features.turnOff"), role: .destructive) {
                if let key = confirming { Task { await set(key, false) } }
            }
            Button(l.t("common.cancel"), role: .cancel) { confirming = nil }
        } message: {
            if let key = confirming { Text(l.t(FeatureWords.whenOff(key))) }
        }
        .alert(l.t("features.taxConfirmOnTitle"), isPresented: $confirmingTax) {
            Button(l.t("features.turnOn")) { Task { await set("tax", true) } }
            Button(l.t("common.cancel"), role: .cancel) {}
        } message: {
            Text(l.t("features.taxConfirmOnBody", ["rate": TaxWording.rateLabel(taxRate)]))
        }
    }

    private func load() async {
        do {
            rows = try await app.services.api.call(API.featureSwitches)
            failed = nil
            if let rate = (try? await app.services.api.call(API.platformSettings))?.first(where: { $0.key == "tax.ratePercent" }) { taxRate = rate.value }
        } catch {
            let failure = APIError.from(error)
            if failure != .cancelled, rows == nil { failed = failure }
        }
    }

    private func set(_ key: String, _ enabled: Bool) async {
        busy = true
        defer { busy = false }
        confirming = nil
        let name = l.t(FeatureWords.name(key))
        if await app.attempt(done: enabled ? "features.turnedOn" : "features.turnedOff", feel: nil, fallback: "admin.saveFailed", params: ["name": name], {
            _ = try await app.services.api.call(API.setFeature, .init(key: key, enabled: enabled))
        }) {
            await load()
        }
    }
}

/// The numbers beside the switches, each saved on its own, set without a
/// deploy and recorded on the trail — the web's `SettingsCard`: the return
/// window, and the referral programme's two rates (3.1.15). The box says what
/// the server would refuse before Save is pressed.
private struct SettingsCard: View {
    let title: String
    let intro: String
    let keys: [String]
    @State private var rows: [PlatformSetting] = []
    @State private var drafts: [String: String] = [:]
    @State private var saving: String?
    @Environment(AppModel.self) private var app
    @Environment(LanguageSettings.self) private var l

    var body: some View {
        PortalCard {
            Text(l.t(title)).font(.inter(16, .bold)).foregroundStyle(Brand.navy).accessibilityAddTraits(.isHeader)
            Text(l.t(intro)).font(.inter(13)).foregroundStyle(Brand.muted).fixedSize(horizontal: false, vertical: true)
            ForEach(rows.filter { keys.contains($0.key) }, id: \.key) { row in
                Divider()
                let draft = drafts[row.key] ?? row.value
                let normalised = row.normalise(draft)
                HStack(alignment: .bottom, spacing: 8) {
                    LabeledField(label: l.t(SettingWords.label(row.key)), text: Binding(get: { draft }, set: { drafts[row.key] = $0 }),
                                 hint: l.t(row.isDays ? "settings.rangeDays" : "settings.range", ["min": row.minText, "max": row.maxText, "default": row.defaultValue]),
                                 problem: normalised == nil ? l.t(row.isDays ? "settings.badDays" : "settings.badValue") : nil,
                                 keyboard: row.isDays ? .numberPad : .decimalPad, leftToRight: true)
                    SectionSave(pending: saving == row.key, disabled: normalised == nil || normalised == row.value || saving != nil) {
                        Task { await save(row.key, draft, days: row.isDays) }
                    }
                    .padding(.bottom, 26)
                }
                Text(l.t(SettingWords.hint(row.key))).font(.inter(12)).foregroundStyle(Brand.muted).fixedSize(horizontal: false, vertical: true)
                if let updated = row.updatedAt {
                    Text("\(l.t("features.changedBy", ["date": OrderWording.date(updated, language: l.current)])) \(row.updatedByEmail.map(latin) ?? l.t("features.someone"))")
                        .font(.inter(12)).foregroundStyle(Brand.muted)
                }
            }
        }
        .task { await load() }
    }

    private func load() async {
        rows = (try? await app.services.api.call(API.platformSettings)) ?? rows
    }

    private func save(_ key: String, _ value: String, days: Bool) async {
        saving = key
        defer { saving = nil }
        if await app.attempt(done: days ? "settings.savedDays" : "settings.saved", fallback: "admin.saveFailed", {
            _ = try await app.services.api.call(API.setPlatformSetting, .init(key: key, value: value.trimmingCharacters(in: .whitespaces)))
        }) {
            drafts[key] = nil
            await load()
        }
    }
}

enum SettingWords {
    static func label(_ key: String) -> String {
        switch key {
        case "returns.windowDays": return "returns.windowDaysLabel"
        case "tax.ratePercent": return "tax.rateLabel"
        case "referral.invitePercent": return "settings.invitePercent"
        default: return "settings.productPercent"
        }
    }

    static func hint(_ key: String) -> String {
        switch key {
        case "returns.windowDays": return "returns.windowDaysHint"
        case "tax.ratePercent": return "tax.rateHint"
        case "referral.invitePercent": return "settings.invitePercentHint"
        default: return "settings.productPercentHint"
        }
    }
}

private struct FeatureRow: View {
    let row: FeatureSwitch
    let busy: Bool
    let change: (Bool) -> Void
    @Environment(LanguageSettings.self) private var l

    var body: some View {
        VStack(alignment: .leading, spacing: 6) {
            Toggle(isOn: Binding(get: { row.enabled }, set: { change($0) })) {
                VStack(alignment: .leading, spacing: 3) {
                    Text(l.t(FeatureWords.name(row.key))).font(.inter(14, .bold)).foregroundStyle(Brand.ink)
                    Text(l.t(FeatureWords.whenOff(row.key))).font(.inter(12)).foregroundStyle(Brand.muted).fixedSize(horizontal: false, vertical: true)
                }
            }
            .tint(Brand.navy)
            .disabled(busy)
            if row.enabled, let why = row.why {
                Label(l.t(why.reason), systemImage: why.kind == "blocked" ? "exclamationmark.triangle.fill" : "info.circle")
                    .font(.inter(12, .semibold))
                    .foregroundStyle(why.kind == "blocked" ? Brand.accentInk : Brand.navy)
                    .fixedSize(horizontal: false, vertical: true)
            }
            if let updated = row.updatedAt {
                Text("\(l.t("features.changedBy", ["date": OrderWording.date(updated, language: l.current)])) \(row.updatedByEmail.map(latin) ?? l.t("features.someone"))")
                    .font(.inter(12)).foregroundStyle(Brand.muted)
            }
        }
        .padding(.vertical, 4)
    }
}

/// Each switch's name, what turning it off does, and where it is listed —
/// the web page's own tables.
enum FeatureWords {
    static let groups: [(key: String, title: String)] = [
        ("search", "features.groupSearch"),
        ("shopping", "features.groupShopping"),
        ("tax", "features.groupTax"),
        ("afterSale", "features.groupAfterSale"),
        ("selling", "features.groupSelling"),
        ("content", "features.groupContent"),
    ]

    static func group(_ key: String) -> String {
        switch key {
        case "ai", "assistant", "recommendations", "boughtTogether", "voiceSearch", "photoSearch": return "search"
        case "priceOffers", "wishlists", "giftCards", "subscriptions", "membership", "tryOn", "cashOnDelivery", "testPayments": return "shopping"
        case "tax", "taxAllProducts": return "tax"
        case "returns", "deliveryRatings", "damageClaims": return "afterSale"
        case "ads", "affiliates", "fulfilment": return "selling"
        default: return "content"
        }
    }

    static func name(_ key: String) -> String {
        switch key {
        case "ai": return "features.ai"
        case "assistant": return "features.assistant"
        case "recommendations": return "features.recommendations"
        case "boughtTogether": return "features.boughtTogether"
        case "priceOffers": return "features.priceOffers"
        case "returns": return "features.returns"
        case "deliveryRatings": return "features.deliveryRatings"
        case "damageClaims": return "features.damageClaims"
        case "wishlists": return "features.wishlists"
        case "giftCards": return "features.giftCards"
        case "affiliates": return "features.affiliates"
        case "ads": return "features.ads"
        case "subscriptions": return "features.subscriptions"
        case "autoPurchase": return "features.autoPurchase"
        case "testPayments": return "features.testPayments"
        case "tax": return "features.tax"
        case "taxAllProducts": return "features.taxAllProducts"
        case "fulfilment": return "features.fulfilment"
        case "membership": return "features.membership"
        case "voiceSearch": return "features.voiceSearch"
        case "photoSearch": return "features.photoSearch"
        case "appBanner": return "features.appBanner"
        case "articles": return "features.articles"
        case "cashOnDelivery": return "features.cashOnDelivery"
        default: return "features.tryOn"
        }
    }

    static func whenOff(_ key: String) -> String {
        switch key {
        case "ai": return "features.aiOff"
        case "assistant": return "features.assistantOff"
        case "recommendations": return "features.recommendationsOff"
        case "boughtTogether": return "features.boughtTogetherOff"
        case "priceOffers": return "features.priceOffersOff"
        case "returns": return "features.returnsOff"
        case "deliveryRatings": return "features.deliveryRatingsOff"
        case "damageClaims": return "features.damageClaimsOff"
        case "wishlists": return "features.wishlistsOff"
        case "giftCards": return "features.giftCardsOff"
        case "affiliates": return "features.affiliatesOff"
        case "ads": return "features.adsOff"
        case "subscriptions": return "features.subscriptionsOff"
        case "autoPurchase": return "features.autoPurchaseOff"
        case "testPayments": return "features.testPaymentsOff"
        case "tax": return "features.taxOff"
        case "taxAllProducts": return "features.taxAllProductsOff"
        case "fulfilment": return "features.fulfilmentOff"
        case "membership": return "features.membershipOff"
        case "voiceSearch": return "features.voiceSearchOff"
        case "photoSearch": return "features.photoSearchOff"
        case "appBanner": return "features.appBannerOff"
        case "cashOnDelivery": return "features.cashOnDeliveryOff"
        case "articles": return "features.articlesOff"
        default: return "features.tryOnOff"
        }
    }
}

// MARK: - People

/// Everybody with an account — the web's `/admin/people`: who administers
/// NetLet, and which stores each person belongs to. Granting or revoking the
/// administrator's rights and taking somebody out of a store all ask first;
/// the server refuses revoking your own and removing the last one.
struct PortalPeopleView: View {
    private enum Asking: Identifiable {
        case grant(PortalPerson)
        case revoke(PortalPerson)
        case remove(PortalPerson, PortalPerson.Membership)

        var id: String {
            switch self {
            case .grant(let person): return "grant-\(person.id)"
            case .revoke(let person): return "revoke-\(person.id)"
            case .remove(let person, let membership): return "remove-\(person.id)-\(membership.vendorId)"
            }
        }
    }

    @State private var query: String
    @State private var page = 1
    @State private var people: PeoplePage?
    @State private var stores: [StoreRow] = []
    @State private var failed: APIError?
    @State private var asking: Asking?
    @State private var busy = false
    @Environment(AppModel.self) private var app
    @Environment(LanguageSettings.self) private var l

    /// `?q=` — the account a press in the portal's search pointed at.
    init(initialQuery: String? = nil) {
        _query = State(initialValue: initialQuery ?? "")
    }

    var body: some View {
        PortalScreen(title: l.t("admin.people"), intro: l.t("admin.adminNote"), refresh: { await load() }) {
            if let people {
                Text(l.t("admin.peopleCount", ["count": "\(people.total)"])).font(.inter(13, .semibold)).foregroundStyle(Brand.muted)
            }
            if !stores.isEmpty {
                AddToStoreForm(stores: stores) { await load() }
            }
            HStack(spacing: 8) {
                Image(systemName: "magnifyingglass").foregroundStyle(Brand.muted)
                TextField(l.t("admin.searchPeopleNumber"), text: $query)
                    .textInputAutocapitalization(.never)
                    .autocorrectionDisabled()
                    .submitLabel(.search)
                    .font(.inter(15))
            }
            .padding(.horizontal, 12)
            .frame(minHeight: 44)
            .background(RoundedRectangle(cornerRadius: 12, style: .continuous).fill(Brand.surface))
            .overlay(RoundedRectangle(cornerRadius: 12, style: .continuous).strokeBorder(Brand.line, lineWidth: 1))
            if let people {
                if people.rows.isEmpty {
                    PortalEmpty(text: l.t("admin.noPeople"))
                } else {
                    ForEach(people.rows) { person in personCard(person) }
                    PortalPager(page: people.page, pageSize: people.pageSize, total: people.total) { next in
                        page = next
                        Task { await load() }
                    }
                }
            } else if let failed {
                ErrorStateView(error: failed) { await load() }
            } else {
                ProgressView().tint(Brand.navy).frame(maxWidth: .infinity, minHeight: 120)
            }
        }
        .task(id: query) {
            // The first load is at once; a search waits for typing to pause.
            if people != nil {
                try? await Task.sleep(nanoseconds: 300_000_000)
                guard !Task.isCancelled else { return }
                page = 1
            }
            await load()
        }
        .confirmationDialog(title, isPresented: Binding(get: { asking != nil }, set: { if !$0 { asking = nil } }), titleVisibility: .visible) {
            Button(confirmLabel, role: isGrant ? nil : ButtonRole.destructive) { Task { await confirm() } }
            Button(l.t("common.cancel"), role: .cancel) { asking = nil }
        } message: {
            Text(bodyText)
        }
    }

    /// A full administrator, who alone makes or revokes one (`platform.manageUsers`).
    private var full: Bool { app.session.seller?.can("platform.manageUsers") == true }

    private func personCard(_ person: PortalPerson) -> some View {
        let isSelf = person.id == app.session.user?.id
        return PortalCard {
            HStack(alignment: .top, spacing: 10) {
                VStack(alignment: .leading, spacing: 3) {
                    FlowLayout(spacing: 6) {
                        Text(person.shownName).font(.inter(15, .bold)).foregroundStyle(Brand.navy)
                        if person.role == "admin" { StatusPill(label: l.t("admin.isAdmin"), tone: .shipped) }
                        if person.owner == true { StatusPill(label: l.t("admin.ownerBadge"), tone: .shipped) }
                        if isSelf { Text(l.t("admin.you")).font(.inter(12, .semibold)).foregroundStyle(Brand.muted) }
                    }
                    if let contact = person.contact {
                        Text(latin(contact)).font(.inter(13)).foregroundStyle(Brand.body).lineLimit(1).truncationMode(.middle)
                    }
                    Text([
                        "\(l.t("admin.joined")) \(OrderWording.date(person.createdAt, language: l.current))",
                        person.lastSignedIn.map { "\(l.t("admin.lastSeen")) \(OrderWording.date($0, language: l.current))" },
                    ].compactMap { $0 }.joined(separator: " · "))
                    .font(.inter(12)).foregroundStyle(Brand.muted)
                }
                Spacer(minLength: 0)
            }
            if person.owner == true {
                // The shop's owner stays an administrator: a line saying so,
                // never a button the server would refuse.
                Text(l.t("admin.ownerStays"))
                    .font(.inter(13))
                    .foregroundStyle(Brand.muted)
                    .fixedSize(horizontal: false, vertical: true)
            } else if !full {
                /* Who administers NetLet, and with which role, is NetLet team's
                   page; only a full administrator makes or revokes one here. */
                if person.role == "admin", app.session.seller?.can("team.manage") == true {
                    Button { app.open(.portal("/admin/staff")) } label: { Label(l.t("team.manageLink"), systemImage: "person.badge.key") }
                        .buttonStyle(PortalSmallButtonStyle())
                }
            } else if person.role == "admin" {
                Button { asking = .revoke(person) } label: { Label(l.t("admin.revokeAdmin"), systemImage: "shield.slash") }
                    .buttonStyle(PortalSmallButtonStyle(kind: .danger))
                    .disabled(busy)
            } else {
                Button { asking = .grant(person) } label: { Label(l.t("admin.makeAdmin"), systemImage: "checkmark.shield") }
                    .buttonStyle(PortalSmallButtonStyle())
                    .disabled(busy)
                /* One permission on its own (3.3.9): setting commission, without
                   being an administrator. The trail names who granted it beside
                   every rate this person sets. */
                Toggle(isOn: Binding(get: { (person.grants ?? []).contains("vendor.setCommission") }, set: { on in
                    Task {
                        /* Giving it is one press; taking it back asks first. */
                        if !on {
                            guard await RemovalQuestion.ask(l, title: l.t("remove.grantTitle", ["name": "\u{2068}\(person.shownName)\u{2069}"]),
                                                            message: l.t("remove.grantBody"), confirm: l.t("remove.grantConfirm"), feel: .off) else { return }
                        }
                        await setGrant(person, on)
                    }
                })) {
                    VStack(alignment: .leading, spacing: 2) {
                        Text(l.t("grants.setCommission")).font(.inter(13, .semibold)).foregroundStyle(Brand.navy)
                        Text(l.t("grants.setCommissionNote")).font(.inter(12)).foregroundStyle(Brand.muted).fixedSize(horizontal: false, vertical: true)
                    }
                }
                .tint(Brand.navy)
                .disabled(busy)
            }
            Divider()
            Text(l.t("admin.memberOf")).font(.inter(12, .semibold)).foregroundStyle(Brand.muted)
            if person.vendors.isEmpty {
                Text(l.t("admin.noVendorMemberships")).font(.inter(13)).foregroundStyle(Brand.body)
            } else {
                FlowLayout(spacing: 6) {
                    ForEach(person.vendors, id: \.vendorId) { membership in
                        HStack(spacing: 6) {
                            Text(membership.vendorName).font(.inter(13, .semibold)).foregroundStyle(Brand.ink)
                            Text("· \(l.t(TeamWords.role(membership.role)))").font(.inter(12)).foregroundStyle(Brand.muted)
                            Button { asking = .remove(person, membership) } label: {
                                Image(systemName: "xmark").font(.system(size: 11, weight: .bold)).foregroundStyle(Brand.danger).frame(width: 32, height: 32)
                            }
                            .buttonStyle(.tap)
                            .disabled(busy)
                            .accessibilityLabel(l.t("admin.removeFrom", ["vendor": membership.vendorName]))
                        }
                        .padding(.leading, 10)
                        .background(Capsule().fill(Brand.tint))
                    }
                }
            }
        }
    }

    private var isGrant: Bool {
        if case .grant = asking { return true }
        return false
    }

    private var title: String {
        switch asking {
        case .grant(let person): return l.t("admin.makeAdminTitle", ["name": person.shownName])
        case .revoke(let person): return l.t("admin.revokeAdminTitle", ["name": person.shownName])
        case .remove(let person, let membership): return l.t("admin.removeFromTitle", ["name": person.shownName, "vendor": membership.vendorName])
        case nil: return ""
        }
    }

    private var bodyText: String {
        switch asking {
        case .grant: return l.t("admin.makeAdminBody")
        case .revoke: return l.t("admin.revokeAdminBody")
        default: return l.t("admin.removeMemberBody")
        }
    }

    private var confirmLabel: String {
        switch asking {
        case .grant: return l.t("admin.makeAdmin")
        case .revoke: return l.t("admin.revokeAdmin")
        default: return l.t("admin.removeMember")
        }
    }

    private func load() async {
        do {
            let api = app.services.api
            let trimmed = query.trimmingCharacters(in: .whitespaces)
            people = try await api.call(API.people, .init(query: trimmed.isEmpty ? nil : trimmed, page: page))
            failed = nil
            if stores.isEmpty { stores = (try? await api.call(API.vendorRows, .init(pageSize: 200)))?.rows ?? [] }
        } catch {
            let failure = APIError.from(error)
            if failure != .cancelled, people == nil { failed = failure }
        }
    }

    private func setGrant(_ person: PortalPerson, _ granted: Bool) async {
        busy = true
        defer { busy = false }
        if await app.attempt(done: granted ? "grants.granted" : "grants.revoked", feel: granted ? .on : nil, fallback: "admin.saveFailed", {
            _ = try await app.services.api.call(API.setGrant, .init(userId: person.id, capability: "vendor.setCommission", granted: granted))
        }) { await load() }
    }

    private func confirm() async {
        guard let asking else { return }
        self.asking = nil
        busy = true
        defer { busy = false }
        let api = app.services.api
        let done = await app.attempt(done: "admin.saved", fallback: "admin.saveFailed") {
            switch asking {
            case .grant(let person): _ = try await api.call(API.setAdmin, .init(userId: person.id, isAdmin: true))
            case .revoke(let person): _ = try await api.call(API.setAdmin, .init(userId: person.id, isAdmin: false))
            case .remove(let person, let membership): _ = try await api.call(API.removeFromVendor, .init(vendorId: membership.vendorId, userId: person.id))
            }
        }
        if done { await load() }
    }
}

/// Adding somebody who already has an account to a store, at a rank.
private struct AddToStoreForm: View {
    let stores: [StoreRow]
    let added: () async -> Void
    @State private var email = ""
    @State private var vendorId: Int?
    @State private var role = "staff"
    @State private var busy = false
    /// Add was pressed: what is missing is said under its box.
    @State private var tried = false
    @Environment(AppModel.self) private var app
    @Environment(LanguageSettings.self) private var l

    var body: some View {
        PortalCard {
            Text(l.t("admin.addToVendor")).font(.inter(16, .bold)).foregroundStyle(Brand.navy).accessibilityAddTraits(.isHeader)
            // An email, or the number of an account made with a phone.
            LabeledField(label: l.t("admin.accountField"), text: $email,
                         problem: tried ? Validation.accountProblem(email).map { l.t($0) } : nil,
                         keyboard: .emailAddress, leftToRight: true)
            VStack(alignment: .leading, spacing: 6) {
                Text(l.t("admin.newStore")).font(.subheadline.weight(.semibold))
                Menu {
                    ForEach(stores, id: \.id) { store in
                        Button(store.name) {
                            Haptics.chose(true)
                            vendorId = store.id
                        }
                    }
                } label: {
                    MenuField(text: stores.first { $0.id == vendorId }?.name, placeholder: l.t("admin.chooseStore"))
                }
                if tried && vendorId == nil {
                    Text(l.t("admin.formNeedStore")).font(.inter(13, .semibold)).foregroundStyle(Brand.danger).fixedSize(horizontal: false, vertical: true)
                }
            }
            VStack(alignment: .leading, spacing: 6) {
                Text(l.t("admin.memberRole")).font(.subheadline.weight(.semibold))
                Menu {
                    ForEach(["staff", "manager", "owner"], id: \.self) { rank in
                        Button(l.t(TeamWords.role(rank))) {
                            Haptics.chose(true)
                            role = rank
                        }
                    }
                } label: {
                    MenuField(text: l.t(TeamWords.role(role)), placeholder: l.t("admin.memberRole"))
                }
            }
            Button {
                tried = true
                guard Validation.accountProblem(email) == nil, vendorId != nil else { return }
                Task { await add() }
            } label: {
                HStack(spacing: 8) {
                    if busy { ProgressView().tint(.white) } else { Image(systemName: "person.badge.plus") }
                    Text(l.t("admin.addMember"))
                }
            }
            .buttonStyle(PrimaryButtonStyle())
            .disabled(busy)
        }
    }

    private func add() async {
        guard let vendorId else { return }
        busy = true
        defer { busy = false }
        let address = email.trimmingCharacters(in: .whitespaces)
        if await app.attempt(done: "admin.saved", fallback: "admin.saveFailed", {
            _ = try await app.services.api.call(API.addToVendor, .init(vendorId: vendorId, account: address, role: role))
        }) {
            email = ""
            tried = false
            await added()
        }
    }
}
