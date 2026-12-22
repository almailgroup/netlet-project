import SwiftUI

/// The portal's bell — the web's `PortalNotices`. A notice to NetLet's people
/// or to a store (a flagged listing, a sponsorship to answer, a device asking,
/// a new order) was read only under the shopper's account page; the portal's
/// bar says how many are unread and this sheet lists the newest, a page at a
/// time. A page is marked read as it is shown and keeps its "New" for this
/// opening; a press puts the sheet away and opens the notice's own page.
struct PortalNoticesSheet: View {
    @Environment(AppModel.self) private var app
    @Environment(LanguageSettings.self) private var l
    @Environment(\.dismiss) private var dismiss

    var body: some View {
        ModelHost(make: { PortalNoticesModel(api: app.services.api) }) { model in
            NavigationStack {
                ScrollView {
                    VStack(alignment: .leading, spacing: 10) {
                        content(model)
                    }
                    .padding(16)
                    .frame(maxWidth: .infinity, alignment: .leading)
                    .accessibilityElement(children: .contain)
                    .accessibilityIdentifier("portal-notices")
                }
                .background(PortalLook.ground.ignoresSafeArea())
                .navigationTitle(l.t("notices.title"))
                .navigationBarTitleDisplayMode(.inline)
                .toolbar {
                    ToolbarItem(placement: .cancellationAction) { BarButton(l.t("common.close")) { dismiss() } }
                }
            }
            .task {
                await model.load()
                // What was unread is read now: the bell's count follows.
                await app.signals.refresh()
            }
        }
        .presentationDetents([.large])
    }

    @ViewBuilder
    private func content(_ model: PortalNoticesModel) -> some View {
        if !model.entries.isEmpty {
            HStack {
                if model.unread > 0 {
                    Text(l.t("notices.unread", ["count": String(model.unread)])).font(.inter(13, .semibold)).foregroundStyle(Brand.body)
                }
                Spacer()
                if model.unread > 0 {
                    Button(l.t("notices.markAll")) {
                        Task {
                            // A refusal is said: a press that changed nothing must not read as done.
                            if let failed = await model.markAll() { app.toast(l.t(failed)) }
                            await app.signals.refresh()
                        }
                    }
                    .font(.inter(13, .bold))
                    .foregroundStyle(Brand.navy)
                    .frame(minHeight: 44)
                    .buttonStyle(.tap)
                }
            }
            ForEach(model.entries) { entry in
                row(entry, isNew: !entry.read || model.fresh.contains(entry.id))
            }
            if model.moreFailed {
                Text(l.t("account.sectionFailed")).font(.inter(13)).foregroundStyle(Brand.body).fixedSize(horizontal: false, vertical: true)
            }
            if model.hasMore {
                Button(l.t(model.moreFailed ? "home.refreshCatalog" : "shell.noticesOlder")) { Task { await model.more() } }
                    .buttonStyle(PortalSmallButtonStyle(kind: .secondary))
                    .disabled(model.loadingMore)
                    .accessibilityIdentifier("portal-notices-older")
            }
        } else if let failed = model.failed {
            ErrorStateView(error: failed) { await model.load() }
        } else if model.loaded {
            EmptyStateView(systemImage: "bell", title: l.t("notices.title"), note: l.t("shell.noticesEmpty")).card(padding: 0)
        } else {
            ProgressView().tint(Brand.navy).frame(maxWidth: .infinity, minHeight: 160)
        }
    }

    @ViewBuilder
    private func row(_ entry: Notice, isNew: Bool) -> some View {
        let face = NoticeFace(entry: entry, isNew: isNew)
        if let link = entry.link, let route = Route.from(link: link) {
            Button {
                // The sheet goes first: the page it opens is under it.
                dismiss()
                app.open(route)
            } label: {
                face.contentShape(Rectangle())
            }
            .buttonStyle(PressFillStyle(cornerRadius: 14))
            .accessibilityIdentifier("portal-notice")
        } else {
            face.accessibilityIdentifier("portal-notice")
        }
    }
}

/// The bell's list: the newest page, older ones added under it on "Show
/// older", each page marked read as it is shown and its "New" kept for this
/// opening (the inbox's rule).
@Observable
@MainActor
final class PortalNoticesModel {
    private(set) var entries: [Notice] = []
    private(set) var total = 0
    private(set) var unread = 0
    /// The first page has been answered, with notices or none.
    private(set) var loaded = false
    /// The first page could not be read, with nothing drawn to keep.
    private(set) var failed: APIError?
    private(set) var loadingMore = false
    /// An older page could not be read: said, with the press that asks again.
    private(set) var moreFailed = false
    /// What was unread when this opening showed it: still tagged New after it is marked read.
    private(set) var fresh: Set<Int> = []
    private var pages = 0
    private let api: APICalling

    init(api: APICalling) {
        self.api = api
    }

    var hasMore: Bool { entries.count < total }

    /// The newest page, in place of whatever was drawn.
    func load() async {
        do {
            let answer = try await api.call(API.notices, .init(page: 1))
            entries = answer.entries
            total = answer.total
            unread = answer.unread
            pages = 1
            loaded = true
            failed = nil
            moreFailed = false
            await markShown(answer.entries)
        } catch {
            let failure = APIError.from(error)
            if failure != .cancelled, entries.isEmpty { failed = failure }
        }
    }

    /// The next older page, under what is drawn; a notice already held is not added twice.
    func more() async {
        guard hasMore, !loadingMore else { return }
        loadingMore = true
        defer { loadingMore = false }
        do {
            let answer = try await api.call(API.notices, .init(page: pages + 1))
            let held = Set(entries.map(\.id))
            let added = answer.entries.filter { !held.contains($0.id) }
            entries.append(contentsOf: added)
            // A page that brought nothing new is the list's end, whatever the count says.
            total = added.isEmpty ? entries.count : answer.total
            pages += 1
            moreFailed = false
            await markShown(added)
        } catch {
            if APIError.from(error) != .cancelled { moreFailed = true }
        }
    }

    /// Marks every notice read; answers the refusal's message key, or nil once it took.
    func markAll() async -> String? {
        do {
            _ = try await api.call(API.markNoticesRead, .init(all: true))
        } catch {
            let failure = APIError.from(error)
            guard failure != .cancelled else { return nil }
            Haptics.refused()
            return failure.messageKey(knownKey: Phrasebook.shared.has)
        }
        Haptics.succeeded()
        fresh = []
        await load()
        return nil
    }

    private func markShown(_ shown: [Notice]) async {
        let unseen = shown.filter { !$0.read && !fresh.contains($0.id) }.map(\.id)
        guard !unseen.isEmpty else { return }
        fresh.formUnion(unseen)
        if (try? await api.call(API.markNoticesRead, .init(ids: unseen))) != nil {
            unread = max(0, unread - unseen.count)
        }
    }
}
