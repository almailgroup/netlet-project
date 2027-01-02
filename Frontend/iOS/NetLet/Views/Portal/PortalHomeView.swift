import SwiftUI

/// The portal's front page — the web's `/admin` overview, with the grouped
/// menu under it, since a phone has no side column. For a rank that reads the
/// money it is the dashboard (`PortalDashboardViews`): four figures, the sales
/// line with its estimate, what waits, the shelf, the departments, the
/// activity and the best sellers, over 7, 30 or 90 days, the choice kept on the
/// phone. A rank that reads only the shelf gets what waits and the shelf. "What
/// waits" carries only what somebody must act on and hides a zero; the standing
/// totals sit below it.
struct PortalHomeView: View {
    @State private var actor: SellerIdentity?
    @State private var counts: PortalCounts?
    /// What to do first, until it is done (`LaunchCard`).
    @State private var launch: LaunchList?
    @State private var health: StoreHealth?
    /// The store's own warnings (3.3.18), read with the rest of the front page,
    /// so the card is drawn only for a store that has some.
    @State private var warnings: StoreWarnings?
    @State private var board: PortalDashboard?
    @State private var boardFailed: APIError?
    @State private var shelf: ShelfHealth?
    @State private var waiting: [String: Int] = [:]
    @State private var failed: APIError?
    @AppStorage("netlet.portalRange") private var range = 30
    @Environment(AppModel.self) private var app
    @Environment(LanguageSettings.self) private var l

    private var mayMoney: Bool {
        guard let actor, actor.kind != "courier" else { return false }
        return actor.can("payouts.view", vendorId: actor.ownVendor)
    }

    var body: some View {
        PortalScreen(title: l.t("admin.overview"), intro: mayMoney ? l.t("dashboard.asOf", ["date": PortalDay.today(l.current)]) : l.t("admin.overviewIntro"), refresh: { await load() }) {
            if let actor {
                if actor.adminLocked == true {
                    /* This install is not one the owner authorised: nothing of
                       the portal is drawn, only where it stands. */
                    DeviceGateView {
                        await app.session.refreshSeller()
                        await load()
                    }
                } else if let needed = actor.twoStepNeeded {
                    TwoStepHeldNote(side: needed)
                } else if actor.inPortal {
                    content(actor)
                } else {
                    EmptyStateView(systemImage: "storefront", title: l.t("admin.noAccess"), note: l.t("admin.noAccessNote"))
                        .card(padding: 0)
                }
            } else if let failed {
                ErrorStateView(error: failed) { await load() }
            } else {
                ProgressView().tint(Brand.navy).frame(maxWidth: .infinity, minHeight: 160)
            }
        }
        .task { await load() }
        .onChange(of: range) { Task { await loadBoard() } }
    }

    @ViewBuilder
    private func content(_ actor: SellerIdentity) -> some View {
        let tiles = waitingTiles(actor)
        let needs = DashboardNeedsYou(
            rows: tiles.map { DashboardNeedsYou.Row(label: $0.label, value: $0.value, href: $0.href, urgent: $0.urgent) },
            allClear: l.t(actor.kind == "courier" ? "dispatch.noneCourier" : "admin.allClear")
        )
        // What has to be done first leads the page until it is: a store with
        // nothing on sale has no figures to read.
        if let launch, launch.isLeft { LaunchCard(list: launch) }
        if mayMoney {
            PortalSegmented(label: l.t("dashboard.range"), value: $range, options: [
                (7, l.t("dashboard.range7")), (30, l.t("dashboard.range30")), (90, l.t("dashboard.range90")),
            ])
            if let board {
                if board.truncated { PortalNotice(text: l.t("dashboard.truncated"), tone: .warning) }
                DashboardFigures(board: board)
                DashboardTrend(board: board).id(board.range)
                needs
                DashboardShelf(stock: board.stock)
                DashboardDepartments(board: board)
                DashboardActivity(board: board)
                DashboardTop(board: board)
            } else if let boardFailed {
                ErrorStateView(error: boardFailed) { await loadBoard() }
            } else {
                DashboardSkeleton()
            }
        } else {
            needs
            if let shelf, actor.kind != "courier" { DashboardShelf(stock: shelf) }
        }
        if let health { HealthPanel(health: health) }
        // The store's own warnings (3.3.18), drawn only when it has any.
        if actor.kind == "vendor", let warnings, !warnings.rows.isEmpty { StoreWarningsCard(manage: false, initial: warnings) }
        if let counts, actor.kind != "courier" {
            PortalSectionHeading(title: l.t("admin.atAGlance"))
            LazyVGrid(columns: [GridItem(.flexible(), spacing: 10), GridItem(.flexible(), spacing: 10)], spacing: 10) {
                /* A member of NetLet's team whose role opens no part of the
                   catalogue (HR) is not shown the shelf's counts. */
                if actor.can("product.view", vendorId: actor.ownVendor) {
                    PortalTile(value: counts.published, label: l.t("admin.countPublished"), href: "/admin/products")
                    PortalTile(value: counts.draft, label: l.t("admin.countDraft"), href: "/admin/products")
                    PortalTile(value: counts.archived, label: l.t("admin.countArchived"), href: "/admin/products")
                }
                if actor.can("stores.view") {
                    PortalTile(value: counts.vendorsApproved, label: l.t("admin.countVendorsApproved"), href: "/admin/vendors")
                }
            }
        }
        /* The menu says what waits behind each page, from the list above —
           the web's `useWaiting` feeding both, so the two cannot disagree. */
        PortalMenu(actor: actor, queues: tiles.map { PortalMenuBadges.Queue(href: $0.href, value: $0.value, menu: $0.menu) })
    }

    private struct Tile {
        let label: String
        let value: Int
        let href: String
        var urgent = true
        /// False for a standing level (a shelf sold out): listed here, never a badge in the menu.
        var menu = true
    }

    private func waitingTiles(_ actor: SellerIdentity) -> [Tile] {
        var tiles: [Tile] = []
        func add(_ label: String, _ value: Int?, _ href: String, urgent: Bool = true, menu: Bool = true) {
            if let value, value > 0 { tiles.append(Tile(label: label, value: value, href: href, urgent: urgent, menu: menu)) }
        }
        if actor.kind == "courier" {
            add("dispatch.waiting", waiting["parcels"], "/admin/dispatch")
            add("admin.claimsOpenTile", waiting["claims"], "/admin/claims")
            return tiles
        }
        add("devices.waitingTile", waiting["devices"], "/admin/devices")
        // The desk's own stages (`sellerDesk.ts`): what is to pack, and what has
        // arrived with its cash not yet recorded, which holds up the payout.
        add("admin.deskToDoTile", waiting["deskToDo"], "/admin/orders?view=toDo")
        add("admin.deskToCollectTile", waiting["deskToCollect"], "/admin/orders?view=toCollect")
        add("admin.applications", waiting["applications"], "/admin/applications")
        if let counts {
            if actor.can("product.review") {
                add("admin.countPendingReview", counts.pendingReview, "/admin/review")
                add("catalogue.waitingTile", waiting["catalogues"], "/admin/review")
            }
            if actor.can("stores.view") {
                add("admin.countVendorsPending", counts.vendorsPending, "/admin/vendors")
                add("admin.zeroCommissionTile", counts.zeroCommission.count, counts.zeroCommission.count == 1 ? "/admin/vendors/\(counts.zeroCommission[0].id)" : "/admin/vendors")
            }
            add("admin.countOutOfStock", counts.outOfStock, "/admin/stock", menu: false)
            add("admin.countLowStock", counts.lowStock, "/admin/stock", menu: false)
        }
        add("admin.offersWaiting", waiting["offers"], "/admin/offers")
        add("admin.sellerChanges", waiting["sellerChanges"], "/admin/audit")
        add("dispatch.waiting", waiting["parcels"], "/admin/dispatch")
        add("admin.claimsOpenTile", waiting["claims"], "/admin/claims")
        add("admin.returnsWaiting", waiting["returns"], "/admin/returns")
        add("warranty.waitingTile", waiting["warranty"], "/admin/warranty")
        add("admin.affiliatesWaiting", waiting["affiliates"], "/admin/affiliates")
        add("commission.waitingTile", waiting["proposals"], "/admin/commission")
        add("admin.bannersWaiting", waiting["banners"], "/admin/ads")
        add("admin.sponsorsWaiting", waiting["sponsorsForNetLet"], "/admin/sponsored")
        add("admin.sponsorsToPay", waiting["sponsorsToPay"], "/admin/sponsored")
        add("admin.bundlesAskedTile", waiting["bundlesAsked"], "/admin/bundles")
        add("support.waitingTile", waiting["support"], "/admin/support")
        add("fraud.ordersTile", waiting["fraudOrders"], "/admin/orders")
        add("fraud.watchTile", waiting["fraudWatch"], "/admin/fraud")
        add("review.waitingTile", waiting["reviewsWaiting"], "/admin/fraud?view=waiting")
        add("fulfilment.toReceiveTile", waiting["toReceive"], "/admin/fulfilment", urgent: false)
        add("fulfilment.toPickTile", waiting["toPick"], "/admin/fulfilment")
        return tiles
    }

    /// Each count asked only of somebody it is for, all at once. **Each read is
    /// a task of its own, never an `async let`**: this function held twenty of
    /// them with a generic helper and a `Result` among them, and finishing them
    /// aborted the app in Swift's concurrency runtime (`swift_task_dealloc`
    /// under `asyncLet_finish_after_task_completion`) — the front page closed
    /// the app for a store and for NetLet, found by `PortalUITests` and the
    /// crash report CI now prints.
    private func load() async {
        let api = app.services.api
        do {
            let who = try await api.call(API.portalIdentity, .init())
            actor = who
            failed = nil
            guard who.inPortal, !who.heldBack else { return }
            let own = who.ownVendor
            /* The bell's unread count, read beside the page's own counts. */
            let signals = app.signals
            Task { await signals.refresh() }
            /// A read started now and awaited below; nil when it is not this person's, or failed.
            func start<T: Sendable>(_ allowed: Bool, _ ask: @escaping @Sendable () async throws -> T) -> Task<T?, Never> {
                Task {
                    guard allowed else { return nil }
                    return try? await ask()
                }
            }
            func count(_ capability: String, _ ask: @escaping @Sendable () async throws -> Int) -> Task<Int?, Never> {
                start(who.can(capability, vendorId: own), ask)
            }
            let parcels = count("delivery.view") { try await api.call(API.parcelsWaiting) }
            let claims = count("delivery.view") { try await api.call(API.claimsOpen) }
            if who.kind == "courier" {
                let parcelCount = await parcels.value
                let claimCount = await claims.value
                waiting = ["parcels": parcelCount ?? 0, "claims": claimCount ?? 0]
                return
            }
            let money = who.can("payouts.view", vendorId: own)
            let period = range
            /* The dashboard's own failure is kept, so it is said with Try again
               rather than drawn as a page with no figures. */
            var dashboard: Task<PortalDashboard, Error>?
            if money {
                dashboard = Task { try await api.call(API.dashboard, .init(range: period)) }
            }
            let overview = start(true) { try await api.call(API.portalCounts, .init()) }
            let first = start(true) { try await api.call(API.launchList) }
            let score = start(true) { try await api.call(API.storeHealth, .init()) }
            let standing = start(who.kind == "vendor") { try await api.call(API.storeWarnings, .init(vendorId: nil)) }
            let shelfHealth = start(!money && who.can("product.view", vendorId: own)) { try await api.call(API.shelfHealth) }
            let offers = count("offer.answer") { try await api.call(API.offersWaiting, .init(vendorId: own)) }
            let changes = count("audit.view") { try await api.call(API.sellerChanges, .init(limit: 1)).unseen }
            let applications = count("stores.manage") { try await api.call(API.applicationsWaiting) }
            let returns = count("returns.handle") { try await api.call(API.returnsWaiting) }
            let warranty = count("returns.handle") { try await api.call(API.warrantyWaiting) }
            let affiliates = count("affiliate.manage") { try await api.call(API.affiliatesWaiting) }
            let proposals = count("vendor.setCommission") { try await api.call(API.proposalsWaiting) }
            let banners = count("ads.review") { try await api.call(API.bannersWaiting) }
            /* Sponsorship requests: NetLet's to answer, or the store's to pay for. */
            let sponsors = start(who.can("ads.book", vendorId: own)) { try await api.call(API.sponsorWaiting) }
            /* Sets other stores made with this store's products, waiting on its answer (3.3.11). */
            let askedBundles = start(who.kind == "vendor" && who.can("product.edit", vendorId: own)) { try await api.call(API.bundlesWaiting) }
            /* Catalogues a store put under a product, waiting on NetLet before they show. */
            let catalogues = count("product.review") { try await api.call(API.waitingCatalogueCount) }
            let support = count("support.answer") { try await api.call(API.supportWaiting) }
            let centres = start(who.can("fulfilment.operate")) { try await api.call(API.centreWaiting) }
            let fraud = start(who.can("fraud.view")) { try await api.call(API.fraudUnseen) }
            /* Product reviews the automatic check left for a person — an administrator's desk. */
            let heldReviews = count("fraud.view") { try await api.call(API.waitingReviewCount) }
            /* Devices asking for an administrator's rights, waiting on the owner alone. */
            let devices = count("platform.devices") { try await api.call(API.devicesWaiting) }
            let desk = start(who.can("orders.view", vendorId: own)) { try await api.call(API.deskCounts) }
            // First, so the list is there before the figures under it are and
            // nothing read is pushed down the screen.
            launch = await first.value ?? launch
            counts = await overview.value
            health = await score.value ?? nil
            warnings = await standing.value ?? warnings
            if let dashboard {
                do {
                    board = try await dashboard.value
                    boardFailed = nil
                } catch {
                    let failure = APIError.from(error)
                    if failure != .cancelled, board == nil { boardFailed = failure }
                }
            }
            shelf = await shelfHealth.value
            let floor = await centres.value
            let alerts = await fraud.value
            let found: [String: Int?] = [
                "parcels": await parcels.value, "claims": await claims.value, "offers": await offers.value,
                "sellerChanges": await changes.value, "applications": await applications.value, "returns": await returns.value,
                "warranty": await warranty.value, "affiliates": await affiliates.value, "proposals": await proposals.value,
                "banners": await banners.value, "support": await support.value, "catalogues": await catalogues.value,
                "toReceive": floor?.toReceive, "toPick": floor?.toPick,
                "fraudOrders": alerts?.orders, "fraudWatch": alerts?.watch,
                "reviewsWaiting": await heldReviews.value,
                "devices": await devices.value,
                "deskToDo": await desk.value?["toDo"], "deskToCollect": await desk.value?["toCollect"],
                "sponsorsForNetLet": await sponsors.value?.forNetLet, "sponsorsToPay": await sponsors.value?.toPay,
                "bundlesAsked": await askedBundles.value?.count,
            ]
            waiting = found.compactMapValues { $0 }
        } catch {
            let failure = APIError.from(error)
            if failure != .cancelled { failed = failure }
        }
    }

    /// The dashboard alone, for a new period; the last one stays drawn, faint, while it is read.
    private func loadBoard() async {
        do {
            board = try await app.services.api.call(API.dashboard, .init(range: range))
            boardFailed = nil
        } catch {
            let failure = APIError.from(error)
            if failure != .cancelled, board == nil { boardFailed = failure }
        }
    }
}

/// The portal's menu, grouped by task, keeping only what this person may use
/// and what the app draws (`PortalRules.menu(for:)`). **Each page says what
/// waits behind it** — the count its own desk would show, from the front
/// page's own list (`PortalMenuBadges`) — and **a group folds** on a press of
/// its name, the choice kept on the phone, a folded group still saying the
/// sum of what waits inside it: the web's side column (`frame.tsx`).
struct PortalMenu: View {
    let actor: SellerIdentity
    var queues: [PortalMenuBadges.Queue] = []
    @AppStorage(PortalMenu.foldedKey) private var stored = ""
    @Environment(AppModel.self) private var app
    @Environment(LanguageSettings.self) private var l
    @Environment(\.accessibilityReduceMotion) private var reduceMotion

    /// Where the phone keeps the folded groups, by their label keys.
    static let foldedKey = "netlet.portalMenuFolded"

    var body: some View {
        let groups = PortalRules.shared.menu(for: actor).map { group in
            PortalRules.Group(label: group.label, links: group.links.filter { $0.href != PortalMenuBadges.front })
        }
        .filter { !$0.links.isEmpty }
        let badges = PortalMenuBadges.badges(queues, pages: groups.flatMap(\.links).map(\.href))
        let folded = PortalMenuBadges.parseFolded(stored)
        ForEach(Array(groups.enumerated()), id: \.offset) { _, group in
            let shut = group.label.map { folded.contains($0) } ?? false
            let inside = group.links.reduce(0) { $0 + (badges[$1.href] ?? 0) }
            VStack(alignment: .leading, spacing: 0) {
                if let label = group.label {
                    heading(label, shut: shut, inside: inside, folded: folded)
                }
                if !shut {
                    VStack(spacing: 0) {
                        ForEach(group.links, id: \.href) { link in
                            row(link, waiting: badges[link.href] ?? 0)
                            if link.href != group.links.last?.href { Divider().padding(.leading, 58) }
                        }
                    }
                    .portalSurface(cornerRadius: 16)
                    .clipShape(RoundedRectangle(cornerRadius: 16, style: .continuous))
                    .transition(.opacity)
                }
            }
        }
    }

    /// A group's name: a press folds the group away or brings it back.
    private func heading(_ label: String, shut: Bool, inside: Int, folded: Set<String>) -> some View {
        Button {
            var next = folded
            if shut { next.remove(label) } else { next.insert(label) }
            if reduceMotion {
                stored = PortalMenuBadges.serialiseFolded(next)
            } else {
                withAnimation(.easeOut(duration: 0.2)) { stored = PortalMenuBadges.serialiseFolded(next) }
            }
        } label: {
            HStack(spacing: 8) {
                Text(l.t(label)).font(.inter(12, .semibold)).foregroundStyle(Brand.muted)
                Spacer(minLength: 8)
                // Folded, the group still says what waits inside it.
                if shut, inside > 0 { PortalWaitingBadge(count: inside) }
                Image(systemName: "chevron.down")
                    .font(.system(size: 11, weight: .semibold))
                    .foregroundStyle(Brand.muted)
                    .rotationEffect(.degrees(shut ? -90 : 0))
                    .flipsForRightToLeftLayoutDirection(true)
                    .accessibilityHidden(true)
            }
            .frame(minHeight: 36)
            .contentShape(Rectangle())
        }
        .buttonStyle(.tap).pressFeels(shut ? .sidebarOpened : .sidebarClosed)
        .accessibilityLabel(Text(verbatim: shut && inside > 0 ? l.list([l.t(label), l.t("shell.waitingCount", ["count": String(inside)])]) : l.t(label)))
        .accessibilityValue(Text(verbatim: l.t(shut ? "ios.portal.menuFolded" : "ios.portal.menuOpen")))
        .accessibilityAddTraits(.isHeader)
        .accessibilityIdentifier("portal-menu-group-\(label)")
    }

    private func row(_ link: PortalRules.Link, waiting: Int) -> some View {
        Button {
            app.open(.portal(link.href))
        } label: {
            HStack(spacing: 12) {
                PortalIconPlate(href: link.href)
                Text(l.t(link.label)).font(.inter(15, .semibold)).foregroundStyle(Brand.ink)
                Spacer(minLength: 8)
                if waiting > 0 { PortalWaitingBadge(count: waiting) }
                Image(systemName: "chevron.forward").font(.footnote).foregroundStyle(Brand.chevron).flipsForRightToLeftLayoutDirection(true)
            }
            .padding(.horizontal, 14)
            .frame(minHeight: 54)
            .contentShape(Rectangle())
        }
        .buttonStyle(PressFillStyle(cornerRadius: 0))
        .accessibilityLabel(Text(verbatim: waiting > 0 ? l.list([l.t(link.label), l.t("shell.waitingCount", ["count": String(waiting)])]) : l.t(link.label)))
        .accessibilityIdentifier("portal-menu-\(link.href)")
    }
}

/// How much waits behind a menu page: navy on the brand's orange, the web's
/// badge, still — a menu of them hopping would be a page that never rests.
struct PortalWaitingBadge: View {
    let count: Int

    var body: some View {
        let text = PortalMenuBadges.text(count)
        Text(verbatim: text)
            .font(.inter(11, .heavy))
            .monospacedDigit()
            .foregroundStyle(Brand.deepNavy)
            .lineLimit(1)
            .padding(.horizontal, text.count > 1 ? 6 : 0)
            .frame(minWidth: 20, minHeight: 20)
            .background(Capsule().fill(Brand.orange))
            .environment(\.layoutDirection, .leftToRight)
            .accessibilityHidden(true)
    }
}

/// A store's health (`HealthPanel`): the score, its band, and each part with
/// the counts it came from — every figure one the seller can check.
private struct HealthPanel: View {
    let health: StoreHealth
    @Environment(LanguageSettings.self) private var l

    private var tone: Color {
        health.band == "good" ? Brand.success : health.band == "fair" ? Color(light: 0x6B4F1D, dark: 0xE7D0A7) : Brand.danger
    }

    var body: some View {
        VStack(alignment: .leading, spacing: 12) {
            PortalSectionHeading(title: l.t("admin.health"), note: l.t("admin.healthNote"))
            VStack(alignment: .leading, spacing: 12) {
                HStack(alignment: .firstTextBaseline, spacing: 10) {
                    Text("\(health.score)").font(.inter(34, .heavy)).foregroundStyle(tone).environment(\.layoutDirection, .leftToRight)
                    Text(l.t(bandKey)).font(.inter(15, .bold)).foregroundStyle(tone)
                }
                ForEach(health.components, id: \.key) { part in
                    VStack(alignment: .leading, spacing: 4) {
                        HStack {
                            Text(l.t(componentKey(part.key))).font(.inter(13, .semibold)).foregroundStyle(Brand.ink)
                            Spacer()
                            Text("\(part.score)").font(.inter(13, .bold)).foregroundStyle(Brand.navy)
                        }
                        ProgressView(value: Double(part.score), total: 100).tint(Brand.navy)
                        Text(detail(part)).font(.inter(12)).foregroundStyle(Brand.muted)
                    }
                }
            }
            .card()
        }
    }

    private var bandKey: String {
        switch health.band {
        case "good": return "admin.healthGood"
        case "fair": return "admin.healthFair"
        default: return "admin.healthPoor"
        }
    }

    private func componentKey(_ key: String) -> String {
        switch key {
        case "catalog": return "admin.healthCatalog"
        case "stock": return "admin.healthStock"
        case "compliance": return "admin.healthCompliance"
        default: return "admin.healthRating"
        }
    }

    private func detail(_ part: StoreHealth.Part) -> String {
        let shown = part.detail.compactMap { key, value -> (String, Double)? in value.map { (key, $0) } }
        guard !shown.isEmpty else { return "—" }
        let labels: [(String, String)] = [
            ("published", "health.published"), ("pendingReview", "health.pendingReview"), ("outOfStock", "health.outOfStock"),
            ("variants", "health.variants"), ("warnings", "health.warnings"), ("suspendAt", "health.suspendAt"),
            ("rating", "health.rating"), ("outOf", "health.outOf"),
        ]
        return labels.compactMap { key, label -> String? in
            guard let value = shown.first(where: { $0.0 == key })?.1 else { return nil }
            return "\(l.t(label)) \(value.rounded() == value ? String(Int(value)) : String(format: "%.1f", value))"
        }
        .joined(separator: " · ")
    }
}

/// Two-step sign-in is required of this account and not set up yet — the
/// web's `TwoStepGate`. The portal's rights wait for it, and it is set up on
/// the portal's own address on the website (a QR code to scan, and backup
/// codes to keep); the app asks for the code from then on.
private struct TwoStepHeldNote: View {
    let side: String
    @Environment(LanguageSettings.self) private var l

    var body: some View {
        VStack(alignment: .leading, spacing: 12) {
            Image(systemName: "lock.shield")
                .font(.system(size: 22, weight: .medium))
                .foregroundStyle(Brand.navy)
                .frame(width: 48, height: 48)
                .background(RoundedRectangle(cornerRadius: 16, style: .continuous).fill(Color(light: 0xEEF2F8, dark: 0x1A283D)))
                .accessibilityHidden(true)
            Text(l.t("twoStep.gateTitle"))
                .font(.inter(20, .heavy))
                .foregroundStyle(Brand.navy)
                .fixedSize(horizontal: false, vertical: true)
                .accessibilityAddTraits(.isHeader)
            Text(l.t(side == "admin" ? "twoStep.gateBodyAdmin" : "twoStep.gateBodyStore"))
                .font(.inter(15))
                .foregroundStyle(Brand.body)
                .fixedSize(horizontal: false, vertical: true)
            Text(l.t("ios.twoStep.setUpOnWebsite", ["address": "\u{2068}\(side == "admin" ? "admin" : "vendor").netlet.net\u{2069}"]))
                .font(.inter(15, .semibold))
                .foregroundStyle(Brand.ink)
                .fixedSize(horizontal: false, vertical: true)
        }
        .frame(maxWidth: .infinity, alignment: .leading)
        .padding(18)
        .card(padding: 0)
        .accessibilityIdentifier("portal-two-step-held")
    }
}
