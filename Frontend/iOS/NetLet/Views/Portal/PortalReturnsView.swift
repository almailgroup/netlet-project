import SwiftUI

/// Returns and exchanges on the seller's desk — the web's `/admin/returns`.
/// Most decide themselves; what is left is collecting, receiving and paying
/// back, and each card offers only the acts the server says come next.
/// Receiving is the refund or the exchange, so it asks first.
struct PortalReturnsView: View {
    @State private var openOnly: Bool
    /// Searched on the server: an older request is found by the order's number,
    /// the item, the shopper's name or the store, not scrolled for.
    @State private var query: String
    @State private var rows: [ReturnCase]?
    @State private var failed: APIError?
    @Environment(AppModel.self) private var app
    @Environment(LanguageSettings.self) private var l

    /// `?q=` — the order a press in the portal's search pointed at, found among
    /// every request, a finished one included, since that is what it found.
    init(initialQuery: String? = nil) {
        _query = State(initialValue: initialQuery ?? "")
        _openOnly = State(initialValue: initialQuery == nil)
    }

    private var deskPage: Int { PortalRules.shared.returnDeskPage ?? 100 }
    private var admin: Bool { app.session.seller?.kind == "admin" }

    var body: some View {
        PortalScreen(title: l.t("admin.returns"), intro: l.t("admin.returnsNote"), refresh: { await load() }) {
            PortalSegmented(label: l.t("admin.returns"), value: $openOnly, options: [(true, l.t("admin.returnsTabOpen")), (false, l.t("admin.returnsTabAll"))])
            PortalSearchField(label: l.t("admin.returnsSearch"), text: $query,
                              hint: l.t(admin ? "admin.returnsSearchHintNetLet" : "admin.returnsSearchHint"))
            if let rows {
                if rows.isEmpty {
                    PortalEmpty(text: l.t(query.trimmingCharacters(in: .whitespaces).isEmpty ? "admin.returnsNone" : "admin.returnsNoMatch"))
                } else {
                    // The desk reads at most this many at once; it says so, and the search finds the rest.
                    if rows.count >= deskPage {
                        Text(l.t("admin.returnsCapped", ["count": "\(deskPage)"])).font(.inter(13)).foregroundStyle(Brand.body)
                    }
                    ForEach(rows) { row in ReturnCaseCard(row: row) { Task { await load() } } }
                }
            } else if let failed {
                ErrorStateView(error: failed) { await load() }
            } else {
                ProgressView().tint(Brand.navy).frame(maxWidth: .infinity, minHeight: 120)
            }
        }
        .task(id: query) {
            // The first load is at once; a search waits for typing to pause.
            if rows != nil {
                try? await Task.sleep(nanoseconds: 300_000_000)
                guard !Task.isCancelled else { return }
            }
            await load()
        }
        .onChange(of: openOnly) { Task { await load() } }
    }

    private func load() async {
        do {
            let trimmed = query.trimmingCharacters(in: .whitespaces)
            rows = try await app.services.api.call(API.deskReturns, .init(open: openOnly, query: trimmed.isEmpty ? nil : trimmed))
            failed = nil
        } catch {
            let failure = APIError.from(error)
            if failure != .cancelled, rows == nil { failed = failure }
        }
    }
}

private struct ReturnCaseCard: View {
    let row: ReturnCase
    let changed: () -> Void
    @State private var declining = false
    @State private var reason = ""
    /// Decline pressed over an empty reason: said under it, where it greyed out.
    @State private var reasonUnsaid = false
    @State private var receiving = false
    @State private var restock = true
    @State private var busy = false
    @State private var readOn = false
    @State private var reading = false
    @Environment(AppModel.self) private var app
    @Environment(LanguageSettings.self) private var l

    /// A seller's answer goes to NetLet to confirm (3.5.2); an administrator's is final.
    private var seller: Bool { app.session.seller?.kind != "admin" }

    var body: some View {
        PortalCard {
            HStack(alignment: .top, spacing: 8) {
                VStack(alignment: .leading, spacing: 3) {
                    (Text(row.productTitle) + Text(row.quantity > 1 ? " ×\(row.quantity)" : "").foregroundColor(Brand.muted))
                        .font(.inter(15, .bold)).foregroundStyle(Brand.navy).fixedSize(horizontal: false, vertical: true)
                    Text([latin(row.reference), app.session.seller?.kind == "admin" ? row.vendorName : nil, OrderWording.date(row.createdAt, language: l.current)].compactMap { $0 }.joined(separator: " · "))
                        .font(.inter(12)).foregroundStyle(Brand.muted)
                }
                Spacer(minLength: 6)
                StatusPill(label: l.t(ReturnWords.status(row.status)), tone: .portal(ReturnWords.tone(row.status)))
            }
            FlowLayout(spacing: 8) {
                StatusPill(label: l.t(row.kind == "exchange" ? "returns.kindExchange" : "returns.kindRefund"), tone: .shipped)
                Text(l.t(ReturnWords.reason(row.reason))).font(.inter(13)).foregroundStyle(Brand.body)
                if row.decidedBy == "auto" { Text("· " + l.t("returns.decidedAutomatically")).font(.inter(13)).foregroundStyle(Brand.muted) }
            }
            if let note = row.note, !note.isEmpty {
                Text(note).font(.inter(14)).foregroundStyle(Brand.ink).fixedSize(horizontal: false, vertical: true)
            }
            // What a model read in the note (3.5.2): a suggestion, labelled as one.
            if let summary = row.aiSummary {
                VStack(alignment: .leading, spacing: 4) {
                    FlowLayout(spacing: 6) {
                        Label(l.t("admin.returnsAiRead"), systemImage: "sparkles").font(.inter(13, .semibold)).foregroundStyle(Brand.navy)
                        if let suggestion = row.aiSuggestion { StatusPill(label: l.t(ReturnWords.suggestion(suggestion)), tone: .shipped) }
                    }
                    Text(summary).font(.inter(13)).foregroundStyle(Brand.body).fixedSize(horizontal: false, vertical: true)
                    Text(l.t("admin.returnsAiNote")).font(.inter(12)).foregroundStyle(Brand.muted).fixedSize(horizontal: false, vertical: true)
                }
                .padding(10)
                .frame(maxWidth: .infinity, alignment: .leading)
                .overlay(RoundedRectangle(cornerRadius: 10, style: .continuous).strokeBorder(Brand.line, lineWidth: 1))
            } else if row.reason == "other", row.status == "requested" || row.status == "review", readOn {
                Button { Task { await read() } } label: {
                    Label(l.t(reading ? "admin.returnsReading" : "admin.returnsReadNote"), systemImage: "sparkles")
                }
                .buttonStyle(PortalSmallButtonStyle()).pressFeels(.think)
                .disabled(reading)
            }
            // The seller's answer, while NetLet confirms it or after.
            if row.vendorResponse != nil || row.proposal != nil {
                VStack(alignment: .leading, spacing: 3) {
                    if let proposal = row.proposal {
                        Text(l.t(proposal == "approve" ? "admin.returnsSellerProposesApprove" : "admin.returnsSellerProposesDecline")).font(.inter(13, .semibold)).foregroundStyle(Brand.navy)
                    }
                    if let words = row.vendorResponse {
                        // In first-strong isolates, so a Latin answer on the Arabic page keeps its quotes.
                        Text(l.t("admin.returnsSellerSaid", ["words": "\u{2068}\(words)\u{2069}"])).font(.inter(13)).foregroundStyle(Brand.body).fixedSize(horizontal: false, vertical: true)
                    }
                    if row.status == "review" && seller {
                        Text(l.t("admin.returnsWaitingNetlet")).font(.inter(12)).foregroundStyle(Brand.muted)
                    }
                }
            }
            if let declined = row.declineReason, !declined.isEmpty, row.status != "review" {
                Text(Phrasebook.shared.has(declined) ? l.t(declined) : declined).font(.inter(13)).foregroundStyle(Brand.danger).fixedSize(horizontal: false, vertical: true)
            }
            if row.status == "approved" {
                (Text(l.t("admin.returnsCollectFrom") + " ").fontWeight(.semibold) + Text(row.collectFrom))
                    .font(.inter(13)).foregroundStyle(Brand.navy).fixedSize(horizontal: false, vertical: true)
            }
            if row.status == "refunded" {
                Text(refundLine)
                    .font(.inter(13, .semibold)).foregroundStyle(row.refundPaidAt != nil ? Brand.success : Brand.accentInk)
            }
            if row.status == "exchanged", let replacement = row.replacementReference {
                Text("\(l.t("returns.replacementSent")) \(latin(replacement))").font(.inter(13)).foregroundStyle(Brand.body)
            }
            if !row.actions.isEmpty { actions }
        }
        .task {
            if row.reason == "other", row.aiSummary == nil {
                readOn = (try? await app.services.api.call(API.returnReadAvailable)) ?? false
            }
        }
        .alert(l.t(row.kind == "exchange" ? "admin.returnsConfirmExchange" : "admin.returnsConfirmRefund", ["amount": receiveAmount.formatted(l.current)]), isPresented: $receiving) {
            Button(l.t(row.kind == "exchange" ? "admin.returnsReceiveExchange" : "admin.returnsReceiveRefund")) { Task { await receive() } }
            Button(l.t("common.cancel"), role: .cancel) {}
        } message: {
            Text("\(splitNote)\(l.t("admin.returnsConfirmBody")) \(l.t(restock ? "admin.returnsWillRestock" : "admin.returnsWillNotRestock"))")
        }
    }

    /// The money refunded, and what went back to the gift card and points.
    private var refundLine: String {
        let said = RefundSaid.parts(amount: row.refundAmount, storedBack: row.storedBack)
        var parts: [String] = []
        if let cash = said.cash {
            parts.append(l.t(row.refundPaidAt != nil ? "returns.refundPaid" : "admin.returnsRefundOwed", ["amount": cash.formatted(l.current)]))
        }
        if let stored = said.stored { parts.append(l.t("returns.storedBack", ["amount": stored.formatted(l.current)])) }
        return parts.joined(separator: " ")
    }

    /// What receiving it gives back, as the server works it out.
    private var willRefund: ReturnBack? { row.kind == "refund" ? row.willRefund : nil }

    private var receiveAmount: Money { willRefund?.total ?? row.lineTotal }

    /// Why it is less than the price, and what of it is not money, with a space after when there is any.
    private var splitNote: String {
        guard let willRefund else { return "" }
        let notes = RefundSaid.deskNote(price: row.lineTotal, back: willRefund)
        return notes.map { note in l.t(note.key, note.values.mapValues { $0.formatted(l.current) }) + " " }.joined()
    }

    private var actions: some View {
        VStack(alignment: .leading, spacing: 10) {
            Divider()
            // Restocking is a question for whoever holds the item, asked beside
            // the button rather than inside the confirmation.
            if row.actions.contains("receive") {
                Toggle(l.t("admin.returnsRestock"), isOn: $restock).font(.inter(14)).tint(Brand.navy)
            }
            FlowLayout(spacing: 8) {
                if row.actions.contains("decline") || row.actions.contains("dispute") {
                    Button(l.t(declineLabel)) {
                        if !declining, row.status == "review" { reason = row.declineReason ?? "" }
                        declining.toggle()
                    }
                    .buttonStyle(PortalSmallButtonStyle(kind: .danger))
                }
                if row.actions.contains("approve") {
                    Button(l.t(seller ? "admin.returnsProposeApprove" : "admin.returnsApprove")) { Task { await act(done: decidedKey) { try await $0.call(API.decideReturn, .init(requestId: row.id, approve: true)) } } }
                        .buttonStyle(PortalSmallButtonStyle(kind: .primary))
                }
                if row.actions.contains("collect") {
                    Button(l.t("admin.returnsCollected")) { Task { await act { try await $0.call(API.collectReturn, .init(requestId: row.id)) } } }
                        .buttonStyle(PortalSmallButtonStyle(kind: .primary))
                }
                if row.actions.contains("receive") {
                    Button(l.t(row.kind == "exchange" ? "admin.returnsReceiveExchange" : "admin.returnsReceiveRefund")) { receiving = true }
                        .buttonStyle(PortalSmallButtonStyle(kind: .primary))
                }
                if row.actions.contains("markRefundPaid") {
                    Button(l.t("admin.returnsMarkPaid")) { Task { await act { try await $0.call(API.refundPaid, .init(requestId: row.id)) } } }
                        .buttonStyle(PortalSmallButtonStyle(kind: .primary))
                }
            }
            .disabled(busy)
            if declining {
                LabeledField(label: l.t(row.actions.contains("dispute") ? "admin.returnsDisputeWhy" : "admin.returnsDeclineWhy"), text: Binding(get: { reason }, set: { reason = String($0.prefix(400)) }),
                             problem: reasonUnsaid && reason.trimmingCharacters(in: .whitespaces).isEmpty ? l.t("admin.returnsNeedReason") : nil)
                HStack {
                    Spacer()
                    Button(l.t(declineLabel)) {
                        guard !reason.trimmingCharacters(in: .whitespaces).isEmpty else { reasonUnsaid = true; return }
                        Task { await act(done: decidedKey) { try await $0.call(API.decideReturn, .init(requestId: row.id, approve: false, reason: reason)) } }
                    }
                    .buttonStyle(PortalSmallButtonStyle(kind: .danger))
                    .disabled(busy)
                }
            }
        }
    }

    private var decidedKey: String { seller ? "admin.returnsSentToNetlet" : "admin.returnsSaved" }

    private var declineLabel: String {
        row.actions.contains("dispute") ? "admin.returnsDispute" : seller ? "admin.returnsProposeDecline" : "admin.returnsDecline"
    }

    private func read() async {
        reading = true
        defer { reading = false }
        var answer: API.ReadingAnswer?
        guard await app.attempt(feel: .replyEnded, fallback: "admin.saveFailed", { answer = try await app.services.api.call(API.readReturn, .init(requestId: row.id)) }) else { return }
        if answer == nil { app.toast(l.t("admin.returnsReadFailed")) } else { changed() }
    }

    private func act(done: String = "admin.returnsSaved", _ work: @escaping (APICalling) async throws -> Acknowledged) async {
        busy = true
        defer { busy = false }
        let api = app.services.api
        if await app.attempt(done: done, fallback: "admin.saveFailed", { _ = try await work(api) }) {
            declining = false
            changed()
        }
    }

    private func receive() async {
        busy = true
        defer { busy = false }
        var answer: ReturnReceived?
        guard await app.attempt(fallback: "admin.saveFailed", {
            answer = try await app.services.api.call(API.receiveReturn, .init(requestId: row.id, restock: restock))
        }), let answer else { return }
        app.toast(answer.outcome == "exchanged"
            ? l.t("admin.returnsExchanged", ["reference": answer.replacementReference ?? ""])
            : l.t("admin.returnsRefunded", ["amount": ((answer.refundAmount ?? .zero) + (answer.storedBack ?? .zero)).formatted(l.current)]))
        changed()
    }
}

enum ReturnWords {
    static func reason(_ reason: String) -> String {
        switch reason {
        case "damaged": return "returns.reasonDamaged"
        case "defective": return "returns.reasonDefective"
        case "wrongItem": return "returns.reasonWrongItem"
        case "notAsDescribed": return "returns.reasonNotAsDescribed"
        case "tooSmall": return "returns.reasonTooSmall"
        case "tooLarge": return "returns.reasonTooLarge"
        case "changedMind": return "returns.reasonChangedMind"
        default: return "returns.reasonOther"
        }
    }

    static func suggestion(_ suggestion: String) -> String {
        switch suggestion {
        case "decline": return "returns.suggestDecline"
        case "exchange": return "returns.suggestExchange"
        default: return "returns.suggestApprove"
        }
    }

    static func status(_ status: String) -> String {
        switch status {
        case "review": return "returns.statusReview"
        case "approved": return "returns.statusApproved"
        case "declined": return "returns.statusDeclined"
        case "collected": return "returns.statusCollected"
        case "refunded": return "returns.statusRefunded"
        case "exchanged": return "returns.statusExchanged"
        case "cancelled": return "returns.statusCancelled"
        default: return "returns.statusRequested"
        }
    }

    static func tone(_ status: String) -> String {
        switch status {
        case "requested", "review": return "warning"
        case "approved", "collected": return "navy"
        case "refunded", "exchanged": return "good"
        case "declined": return "danger"
        default: return "neutral"
        }
    }
}
