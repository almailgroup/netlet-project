import SwiftUI

/// Products waiting for NetLet's approval — the web's `/admin/review`. Each
/// listing carries what the rules found wrong with it, and a model's opinion
/// when one is asked for, one product at a time, since it costs money.
/// Sending one back needs a note, because the seller reads it.
struct PortalReviewView: View {
    @State private var page = 1
    @State private var round = 0
    @State private var list: SellerProductPage?
    @State private var flags: [Int: [ReviewFlag]] = [:]
    @State private var modelAvailable = false
    @State private var failed: APIError?
    /// The listing's name or SKU, and for NetLet one store — the web's `?q=`
    /// and `?vendor=`: one store's import buried every other store's.
    @State private var query = ""
    @State private var store: Int?
    @State private var stores: [StoreRow] = []
    @Environment(AppModel.self) private var app
    @Environment(LanguageSettings.self) private var l

    private var actor: SellerIdentity? { app.session.seller }
    private var trimmedQuery: String { query.trimmingCharacters(in: .whitespacesAndNewlines) }
    private var narrowed: Bool { !trimmedQuery.isEmpty || store != nil }

    var body: some View {
        PortalScreen(title: l.t("admin.review"), intro: l.t("admin.reviewIntro"), refresh: { round += 1; await load() }) {
            PortalSearchField(label: l.t("admin.searchProducts"), text: $query, hint: l.t("admin.searchProductsHint"))
            if actor?.kind == "admin" && stores.count > 1 {
                Menu {
                    Button(l.t("admin.statusAllStores")) { store = nil }
                    ForEach(stores, id: \.id) { row in Button(row.name) { store = row.id } }
                } label: {
                    MenuField(text: store.flatMap { id in stores.first { $0.id == id }?.name }, placeholder: l.t("admin.statusAllStores"))
                }
                .accessibilityLabel(l.t("admin.filterStore"))
            }
            if let list {
                if list.total > 0 {
                    StatusPill(label: l.t("admin.reviewWaiting", ["count": "\(list.total)"]), tone: .preparing)
                }
                if list.rows.isEmpty {
                    PortalEmpty(text: l.t(narrowed ? "admin.reviewNoMatch" : "admin.nothingToReview"))
                } else {
                    ForEach(list.rows) { row in
                        ReviewCard(row: row, flags: flags[row.id] ?? [], modelAvailable: modelAvailable) { await load() }
                    }
                    PortalPager(page: list.page, pageSize: list.pageSize, total: list.total) { next in
                        page = next
                        Task { await load() }
                    }
                }
            } else if let failed {
                ErrorStateView(error: failed) { await load() }
            } else {
                ProgressView().tint(Brand.navy).frame(maxWidth: .infinity, minHeight: 120)
            }
            /* Catalogues stores put under their products, waiting on NetLet; made afresh on a pull. */
            CataloguesWaitingSection().id(round)
        }
        .task {
            if actor?.kind == "admin" { stores = (try? await app.services.api.call(API.vendorRows, .init(pageSize: 200)))?.rows ?? [] }
        }
        .task(id: query) {
            // The first load is at once; a search waits for typing to pause,
            // and starts again at the first page.
            if list != nil {
                try? await Task.sleep(nanoseconds: 300_000_000)
                guard !Task.isCancelled else { return }
                page = 1
            }
            await load()
        }
        .onChange(of: store) {
            page = 1
            Task { await load() }
        }
    }

    private func load() async {
        let api = app.services.api
        do {
            let words = trimmedQuery
            let answer = try await api.call(API.sellerProducts, .init(vendorId: store, page: page, query: words.isEmpty ? nil : words, status: "pending_review"))
            list = answer
            failed = nil
            let ids = answer.rows.map(\.id)
            if !ids.isEmpty, let found = try? await api.call(API.reviewFlags, .init(ids: ids)) {
                flags = Dictionary(found.map { ($0.productId, $0.flags) }, uniquingKeysWith: { first, _ in first })
            }
            modelAvailable = (try? await api.call(API.modelReviewAvailable))?.available ?? false
        } catch {
            let failure = APIError.from(error)
            if failure != .cancelled, list == nil { failed = failure }
        }
    }
}

private struct ReviewCard: View {
    let row: SellerProduct
    let flags: [ReviewFlag]
    let modelAvailable: Bool
    let decided: () async -> Void
    @State private var note = ""
    @State private var busy = false
    /// Reject pressed over an empty note: said under it, where Reject greyed out.
    @State private var unsaid = false
    @State private var extra: ReviewFlag?
    @State private var asked = false
    @State private var asking = false
    @Environment(AppModel.self) private var app
    @Environment(LanguageSettings.self) private var l

    var body: some View {
        PortalCard {
            HStack(alignment: .top, spacing: 12) {
                RemoteImage(reference: row.cover, contentMode: .fill)
                    .frame(width: 64, height: 64)
                    .background(Brand.photo)
                    .clipShape(RoundedRectangle(cornerRadius: 10, style: .continuous))
                VStack(alignment: .leading, spacing: 4) {
                    Button {
                        app.open(.portal("/admin/products/\(row.id)"))
                    } label: {
                        Text(row.displayTitle(l.current)).font(.inter(15, .bold)).foregroundStyle(Brand.navy).multilineTextAlignment(.leading)
                    }
                    .buttonStyle(.tap)
                    Text(summary).font(.inter(12)).foregroundStyle(Brand.muted).fixedSize(horizontal: false, vertical: true)
                }
                Spacer(minLength: 0)
            }
            findings
            Divider()
            LabeledField(label: l.t("admin.reviewNote"), text: Binding(get: { note }, set: { note = String($0.prefix(2000)) }),
                         hint: l.t("admin.reviewNoteHint"), problem: unsaid && trimmedNote.isEmpty ? l.t("admin.reviewNeedNote") : nil, axis: .vertical)
            HStack(spacing: 8) {
                Button {
                    if trimmedNote.isEmpty { unsaid = true; return }
                    Task { await decide(approve: false) }
                } label: { Label(l.t("admin.reject"), systemImage: "arrow.uturn.backward") }
                    .buttonStyle(PortalSmallButtonStyle())
                    .disabled(busy)
                Spacer()
                Button {
                    Task { await decide(approve: true) }
                } label: {
                    HStack(spacing: 6) {
                        if busy { ProgressView().tint(.white) } else { Image(systemName: "checkmark") }
                        Text(l.t("admin.approve"))
                    }
                }
                .buttonStyle(PortalSmallButtonStyle(kind: .primary))
                .disabled(busy)
            }
        }
    }

    private var trimmedNote: String { note.trimmingCharacters(in: .whitespacesAndNewlines) }

    /// The store, how many variants, the lowest price and when it was last changed.
    private var summary: String {
        var parts: [String] = []
        if let vendor = row.vendorName { parts.append(vendor) }
        parts.append(row.variants.count == 1 ? l.t("admin.variantOne") : l.t("admin.variantCount", ["count": "\(row.variants.count)"]))
        if let cheapest = row.cheapest { parts.append(cheapest.formatted(l.current)) }
        if let updated = row.updatedAt { parts.append(OrderWording.date(updated, language: l.current)) }
        return parts.joined(separator: " · ")
    }

    private var findings: some View {
        let all = flags + (extra.map { [$0] } ?? [])
        return VStack(alignment: .leading, spacing: 6) {
            if all.isEmpty {
                Label(l.t("admin.flagsNone"), systemImage: "checkmark").font(.inter(13, .semibold)).foregroundStyle(Brand.success)
            } else {
                ForEach(Array(all.enumerated()), id: \.offset) { _, flag in
                    HStack(alignment: .firstTextBaseline, spacing: 6) {
                        Image(systemName: flag.severity == "serious" ? "exclamationmark.triangle.fill" : "info.circle")
                            .foregroundStyle(flag.severity == "serious" ? Brand.danger : Brand.accentInk)
                        (Text(l.t(flag.label)).fontWeight(.semibold) + Text(flag.detail.map { " · \($0)" } ?? ""))
                            .font(.inter(13))
                            .foregroundStyle(flag.severity == "serious" ? Brand.danger : Brand.ink)
                            .fixedSize(horizontal: false, vertical: true)
                    }
                }
                .accessibilityElement(children: .contain)
                .accessibilityLabel(l.t("admin.reviewFindings"))
            }
            if modelAvailable {
                Button {
                    Task { await askModel() }
                } label: {
                    HStack(spacing: 6) {
                        if asking { ProgressView().tint(Brand.navy) } else { Image(systemName: "sparkles") }
                        Text(l.t(asked ? "admin.flagModelAsked" : "admin.flagModelAsk"))
                    }
                }
                .buttonStyle(PortalSmallButtonStyle()).pressFeels(.think)
                .disabled(asking || asked)
            }
        }
    }

    private func askModel() async {
        asking = true
        defer { asking = false }
        var answer: ModelFlagAnswer?
        guard await app.attempt(fallback: "admin.saveFailed", {
            answer = try await app.services.api.call(API.modelFlag, .init(id: row.id))
        }), let answer else { return }
        asked = true
        extra = answer.flag
        if answer.flag == nil { app.toast(l.t("admin.flagModelNothing")) }
    }

    private func decide(approve: Bool) async {
        busy = true
        defer { busy = false }
        let written = trimmedNote
        if await app.attempt(done: "admin.saved", fallback: "admin.saveFailed", {
            _ = try await app.services.api.call(API.reviewProduct, .init(id: row.id, approve: approve, note: written.isEmpty ? nil : written))
        }) {
            await decided()
        }
    }
}
