import SwiftUI

/// What the web's side column gives every portal page, on a phone: each menu
/// link's icon, the search, and the menu itself drawn as the column is —
/// grouped by task, an icon plate per page. The web's `MENU_ICONS` names a
/// drawing per page; these are the system's nearest, one per address.
enum PortalIcons {
    static let byPage: [String: String] = [
        "/admin": "speedometer",
        "/admin/products": "square.grid.2x2",
        "/admin/stock": "shippingbox",
        "/admin/views": "eye",
        "/admin/import": "square.and.arrow.down.on.square",
        "/admin/bundles": "square.stack.3d.up",
        "/admin/review": "checklist",
        "/admin/subcategory-pictures": "photo.on.rectangle.angled",
        "/admin/home-banner": "photo.stack",
        "/admin/orders": "list.bullet.rectangle.portrait",
        "/admin/dispatch": "box.truck",
        "/admin/fulfilment": "archivebox",
        "/admin/returns": "arrow.uturn.backward",
        "/admin/warranty": "checkmark.shield",
        "/admin/claims": "exclamationmark.shield",
        "/admin/couriers": "building.2",
        "/admin/offers": "tag",
        "/admin/support": "lifepreserver",
        "/admin/guides": "book",
        "/admin/membership": "checkmark.seal",
        "/admin/finance": "banknote",
        "/admin/payouts": "building.columns",
        "/admin/invoices": "doc.text",
        "/admin/promotions": "ticket",
        "/admin/ads": "megaphone",
        "/admin/sponsored": "star.square",
        "/admin/affiliates": "link",
        "/admin/commission": "percent",
        "/admin/team": "person.2",
        "/admin/store-documents": "folder",
        "/admin/payment-methods": "creditcard",
        "/admin/occasions": "calendar",
        "/admin/vendors": "storefront",
        "/admin/applications": "list.clipboard",
        "/admin/people": "person.crop.circle.badge.checkmark",
        "/admin/devices": "iphone",
        "/admin/staff": "person.badge.key",
        "/admin/audit": "scroll",
        "/admin/fraud": "eye",
        "/admin/subscriptions": "repeat",
        "/admin/features": "switch.2",
    ]

    static func symbol(_ href: String) -> String { byPage[href] ?? "circle" }
}

/// A page's icon on its plate, the web column's link mark.
struct PortalIconPlate: View {
    let href: String
    var size: CGFloat = 32

    var body: some View {
        Image(systemName: PortalIcons.symbol(href))
            .font(.system(size: size * 0.47, weight: .semibold))
            .foregroundStyle(Brand.navy)
            .frame(width: size, height: size)
            .background(RoundedRectangle(cornerRadius: size * 0.3, style: .continuous).fill(PortalLook.ground))
            .flipsForRightToLeftLayoutDirection(href == "/admin/returns")
            .accessibilityHidden(true)
    }
}

/// The portal's search (`PortalSearch` on the web): the pages narrowed at
/// once as they are typed — folded the way the shop's search folds Arabic —
/// and, once typing pauses, every desk this person opens searched on the
/// server (`portal.search`): products, orders, stores, people, returns and
/// codes, the first few of each under its name with how many there are, and
/// "See all" opening the desk with the same words in its search. A press
/// opens the thing itself, by the address the server built, which
/// `PortalPage` reads as the website's router does.
struct PortalSearchSheet: View {
    let actor: SellerIdentity
    @State private var query = ""
    @State private var answer: PortalSearchAnswer?
    /// The words the answer is for, as they were sent.
    @State private var answeredFor = ""
    @State private var searching = false
    @State private var failed = false
    @Environment(AppModel.self) private var app
    @Environment(LanguageSettings.self) private var l
    @Environment(\.dismiss) private var dismiss

    private var term: String { PortalSearchRules.term(query) }

    private var pages: [PortalRules.Link] {
        let links = PortalRules.shared.menu(for: actor).flatMap(\.links)
        let words = SearchRank.fold(term).split(separator: " ").map(String.init)
        guard !words.isEmpty else { return links }
        return Array(links.filter { link in
            let name = SearchRank.fold(l.t(link.label))
            return words.allSatisfy { name.contains($0) }
        }.prefix(5))
    }

    /// "Search pages, products, orders…" — only what this person's search finds.
    private var placeholder: String {
        let things = (["page"] + PortalRules.shared.searchableKinds(actor)).map { l.t("portalSearch.thing.\($0)") }
        return l.t("portalSearch.placeholder", ["things": l.list(things)])
    }

    /// The answer for what is typed now, never an older one.
    private var sections: [PortalSearchSection] {
        guard let answer, PortalSearchRules.asksServer(term), answeredFor == term else { return [] }
        return answer.sections
    }

    private var nothing: Bool {
        guard let answer, PortalSearchRules.asksServer(term), answeredFor == term, !searching else { return false }
        return answer.sections.isEmpty && pages.isEmpty
    }

    var body: some View {
        NavigationStack {
            List {
                if term.isEmpty {
                    Text(l.t("portalSearch.hint")).font(.inter(13)).foregroundStyle(Brand.muted).fixedSize(horizontal: false, vertical: true)
                }
                if !pages.isEmpty {
                    Section(l.t("portalSearch.section.page")) {
                        ForEach(pages, id: \.href) { link in
                            Button { open(link.href) } label: {
                                HStack(spacing: 12) {
                                    PortalIconPlate(href: link.href, size: 34)
                                    Text(l.t(link.label)).font(.inter(15, .semibold)).foregroundStyle(Brand.ink)
                                    Spacer(minLength: 0)
                                }
                                .contentShape(Rectangle())
                            }
                            .buttonStyle(.tap)
                        }
                    }
                }
                ForEach(sections) { section in
                    Section {
                        ForEach(section.hits, id: \.key) { hit in
                            Button { open(hit.path) } label: { PortalSearchRow(hit: hit, term: term) }
                                .buttonStyle(.tap)
                                .accessibilityIdentifier("portal-search-hit")
                        }
                        if section.total > section.hits.count {
                            Button { open(section.seeAll) } label: {
                                Label(l.t("portalSearch.seeAll", ["count": "\(section.total)", "things": l.t("portalSearch.thing.\(section.kind)")]), systemImage: "arrow.up.forward")
                                    .font(.inter(14, .semibold))
                                    .foregroundStyle(Brand.navy)
                            }
                            .buttonStyle(.tap)
                        }
                    } header: {
                        HStack(spacing: 6) {
                            Text(l.t("portalSearch.section.\(section.kind)"))
                            Text(latin("\(section.total)"))
                                .font(.inter(11, .semibold))
                                .padding(.horizontal, 6).padding(.vertical, 1)
                                .background(Capsule().fill(PortalLook.ground))
                        }
                    }
                }
                if searching && sections.isEmpty && PortalSearchRules.asksServer(term) {
                    HStack(spacing: 10) {
                        ProgressView()
                        Text(l.t("admin.loading")).font(.inter(14)).foregroundStyle(Brand.muted)
                    }
                }
                if !term.isEmpty && !PortalSearchRules.asksServer(term) && pages.isEmpty {
                    Text(l.t("portalSearch.tooShort")).font(.inter(14)).foregroundStyle(Brand.muted)
                }
                if nothing {
                    VStack(alignment: .leading, spacing: 4) {
                        Text(l.t("portalSearch.none", ["term": "\u{2068}\(term)\u{2069}"])).font(.inter(15, .semibold)).foregroundStyle(Brand.ink)
                        Text(l.t("portalSearch.noneHint")).font(.inter(13)).foregroundStyle(Brand.muted).fixedSize(horizontal: false, vertical: true)
                    }
                }
                if failed && !searching && PortalSearchRules.asksServer(term) {
                    VStack(alignment: .leading, spacing: 8) {
                        Text(l.t("portalSearch.failed")).font(.inter(14)).foregroundStyle(Brand.danger)
                        Button(l.t("admin.retry")) { Task { await search(now: true) } }
                            .buttonStyle(PortalSmallButtonStyle(kind: .secondary))
                    }
                }
            }
            .searchable(text: $query, placement: .navigationBarDrawer(displayMode: .always), prompt: placeholder)
            .autocorrectionDisabled()
            .textInputAutocapitalization(.never)
            .task(id: term) { await search(now: false) }
            .navigationTitle(l.t("portalSearch.label"))
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) { BarButton(l.t("common.close")) { dismiss() } }
            }
        }
        .presentationDetents([.large])
    }

    private func open(_ path: String) {
        dismiss()
        app.open(.portal(path))
    }

    /// Asked once typing has paused, and the wait cancelled by the next letter
    /// (`.task(id:)`), so an answer for "lam" never lands over "lamp".
    private func search(now: Bool) async {
        let words = term
        guard PortalSearchRules.asksServer(words) else {
            searching = false
            failed = false
            return
        }
        searching = true
        if !now {
            try? await Task.sleep(for: .milliseconds(300))
            guard !Task.isCancelled else { return }
        }
        do {
            let found = try await app.services.api.call(API.portalSearch, .init(q: words))
            guard !Task.isCancelled, words == term else { return }
            answer = found
            answeredFor = words
            failed = false
        } catch {
            guard !Task.isCancelled else { return }
            failed = true
        }
        searching = false
    }
}

/// One thing the portal's search found: its picture, its name with the words
/// found in bold, a line under it, and its status and money at the end.
struct PortalSearchRow: View {
    let hit: PortalHit
    let term: String
    @Environment(LanguageSettings.self) private var l

    private var title: String { (l.current == .ar ? hit.titleAr : nil) ?? hit.title }

    private var underLine: String {
        [hit.detail, hit.date.map { OrderWording.date($0, language: l.current) }].compactMap { $0 }.filter { !$0.isEmpty }.joined(separator: " · ")
    }

    var body: some View {
        HStack(spacing: 12) {
            picture
            VStack(alignment: .leading, spacing: 2) {
                Text(title).font(.inter(15, .semibold)).foregroundStyle(Brand.ink).lineLimit(1)
                if !underLine.isEmpty {
                    Text(underLine).font(.inter(12)).foregroundStyle(Brand.muted).lineLimit(1)
                }
            }
            Spacer(minLength: 8)
            VStack(alignment: .trailing, spacing: 4) {
                if let status = PortalSearchWords.status(hit) {
                    StatusPill(label: l.t(status.key), tone: status.tone)
                }
                if let amount = hit.amount, let fils = Money.parseFils(amount) {
                    Text(Money(fils: fils).formatted(l.current))
                        .font(.inter(12, .semibold))
                        .foregroundStyle(hit.struck == true ? Brand.muted : Brand.navy)
                        .strikethrough(hit.struck == true)
                }
            }
        }
        .contentShape(Rectangle())
        .accessibilityElement(children: .combine)
    }

    @ViewBuilder private var picture: some View {
        switch hit.kind {
        case "store":
            StoreAvatar(name: hit.title, logoUrl: hit.photoUrl, size: 40)
        case "product":
            ZStack {
                Brand.photoFrame
                if let photo = hit.photoUrl, !photo.isEmpty {
                    RemoteImage(reference: photo, contentMode: .fit)
                } else {
                    Image(systemName: "shippingbox").font(.system(size: 15)).foregroundStyle(Brand.muted)
                }
            }
            .frame(width: 40, height: 40)
            .clipShape(RoundedRectangle(cornerRadius: 10, style: .continuous))
            .overlay(RoundedRectangle(cornerRadius: 10, style: .continuous).stroke(Brand.line, lineWidth: 1))
            .accessibilityHidden(true)
        default:
            Image(systemName: PortalSearchWords.symbol(hit.kind))
                .font(.system(size: 16, weight: .semibold))
                .foregroundStyle(Brand.navy)
                .frame(width: 40, height: 40)
                .background(RoundedRectangle(cornerRadius: 10, style: .continuous).fill(PortalLook.ground))
                .flipsForRightToLeftLayoutDirection(hit.kind == "return")
                .accessibilityHidden(true)
        }
    }
}

/// Each kind's own words for its status and how loud each is — the web's
/// `STATUS` in `PortalSearch.tsx` — and the mark beside a kind with no picture.
enum PortalSearchWords {
    static func status(_ hit: PortalHit) -> (key: String, tone: OrderTone)? {
        guard let status = hit.status else { return nil }
        switch (hit.kind, status) {
        case ("product", "published"): return ("status.published", .done)
        case ("product", "pending_review"): return ("status.pending_review", .preparing)
        case ("product", "draft"): return ("status.draft", .waiting)
        case ("product", "archived"): return ("status.archived", .over)
        case ("order", "toDo"): return ("admin.deskToDo", .preparing)
        case ("order", "onTheWay"): return ("admin.deskOnTheWay", .shipped)
        case ("order", "toCollect"): return ("admin.deskToCollect", .preparing)
        case ("order", "done"): return ("admin.deskDone", .done)
        case ("order", "cancelled"): return ("admin.deskCancelled", .stopped)
        case ("store", "approved"): return ("vendorStatus.approved", .done)
        case ("store", "pending"): return ("vendorStatus.pending", .preparing)
        case ("store", "suspended"): return ("vendorStatus.suspended", .stopped)
        case ("person", "admin"): return ("portalSearch.person.admin", .shipped)
        case ("person", "store"): return ("portalSearch.person.store", .waiting)
        case ("person", "shopper"): return ("portalSearch.person.shopper", .waiting)
        case ("return", "requested"): return ("returns.statusRequested", .preparing)
        case ("return", "review"): return ("returns.statusReview", .preparing)
        case ("return", "approved"): return ("returns.statusApproved", .shipped)
        case ("return", "declined"): return ("returns.statusDeclined", .stopped)
        case ("return", "collected"): return ("returns.statusCollected", .shipped)
        case ("return", "refunded"): return ("returns.statusRefunded", .done)
        case ("return", "exchanged"): return ("returns.statusExchanged", .done)
        case ("return", "cancelled"): return ("returns.statusCancelled", .over)
        case ("code", "code"): return ("portalSearch.code.code", .waiting)
        case ("code", "card"): return ("portalSearch.code.card", .shipped)
        default: return nil
        }
    }

    static func symbol(_ kind: String) -> String {
        switch kind {
        case "order": return "list.bullet.rectangle.portrait"
        case "person": return "person.crop.circle"
        case "return": return "arrow.uturn.backward"
        case "code": return "ticket"
        default: return "magnifyingglass"
        }
    }
}
