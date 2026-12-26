import StoreKit
import SwiftUI

// MARK: - Notification settings

/// What NetLet tells a shopper, in the five groups the web's Preferences draws
/// (`Shared/commerce/noticeCategories.ts`, exported in `rules.json`): each one
/// of the account's four switches, or none when it is always on — one compact
/// row each, the group above saying that what keeps orders and the account
/// safe always reaches the shopper. On the owner's word: "notification
/// management similar to Amazon … essential security and transactional
/// notifications should remain available".
struct NoticeCategoriesList: View {
    let model: PreferencesModel
    @Environment(AppModel.self) private var app
    @Environment(LanguageSettings.self) private var l

    private var categories: [Rules.Account.NoticeCategory] { ReferenceData.shared.rules.accountRules.noticeCategories }

    var body: some View {
        if !model.noticesRead, model.noticesError != nil {
            VStack(alignment: .leading, spacing: 10) {
                Text(l.t("account.sectionFailed")).font(.inter(14, .semibold)).foregroundStyle(Brand.ink)
                Button(l.t("home.refreshCatalog")) { Task { await model.load() } }
                    .buttonStyle(PrimaryButtonStyle())
                    .frame(maxWidth: 220)
                    .accessibilityIdentifier("notices-retry")
            }
            .frame(maxWidth: .infinity, alignment: .leading)
            .preferenceRow()
        } else if !model.noticesRead {
            ProgressView().frame(maxWidth: .infinity, minHeight: 96)
        } else {
            switches
        }
    }

    /// Each group's picture, so a row is found by its shape before its words.
    static func symbol(_ id: String) -> String {
        switch id {
        case "orders": return "shippingbox"
        case "deals": return "percent"
        case "personal": return "sparkles"
        case "recommendations": return "storefront"
        default: return "checkmark.shield"
        }
    }

    private var switches: some View {
        VStack(spacing: 0) {
            ForEach(Array(categories.enumerated()), id: \.element.id) { index, category in
                if index > 0 { PreferenceDivider() }
                if let preference = category.preference {
                    Toggle(isOn: Binding(
                        get: { model.enabled(preference) },
                        set: { on in Task { await app.attempt(feel: nil) { try await model.set(preference, enabled: on) } } }
                    )) {
                        PreferenceLabel(symbol: Self.symbol(category.id), title: l.t(category.title), subtitle: l.t(category.body))
                    }
                    .disabled(model.switching)
                    .preferenceRow()
                    .accessibilityIdentifier("notice-\(category.id)")
                } else {
                    // The pill under the words, so a narrow phone gives the line the whole width.
                    VStack(alignment: .leading, spacing: 6) {
                        PreferenceLabel(symbol: Self.symbol(category.id), title: l.t(category.title), subtitle: l.t(category.body))
                        Text(l.t("notify.alwaysOn"))
                            .font(.inter(12, .bold))
                            .foregroundStyle(Brand.success)
                            .padding(.horizontal, 10)
                            .padding(.vertical, 4)
                            .background(Capsule().fill(Brand.successFill))
                            .fixedSize()
                            .padding(.leading, 42)
                    }
                    .preferenceRow()
                    .accessibilityElement(children: .combine)
                }
            }
        }
    }
}

// MARK: - Storage

/// What NetLet keeps on this phone, and Clear cache (on the owner's word: "app
/// storage usage display, and clear cache where the operating system
/// permits"): the pictures (`ImagePipeline`'s disk copy), the remembered
/// shelves (`ShelfMemory`) and the system's own URL cache. Clearing them keeps
/// the session, the bag, the language and the browsing history, which are the
/// shopper's and have their own controls.
///
/// Not a main-actor class, so a view can hold it as a `@State` default (Swift 5
/// mode evaluates that off the main actor); what changes it is.
@Observable
final class StorageModel {
    private(set) var bytes: Int?
    private(set) var clearing = false

    @MainActor
    func measure() async {
        let pictures = await ImagePipeline.shared.diskUsage()
        bytes = pictures + ShelfMemory.shared.usage() + URLCache.shared.currentDiskUsage
    }

    @MainActor
    func clear() async {
        clearing = true
        await ImagePipeline.shared.clear()
        ShelfMemory.shared.forget()
        URLCache.shared.removeAllCachedResponses()
        await measure()
        clearing = false
    }

    /// Bytes as a reader says them, the system's own way: "820 KB", "3.4 MB".
    static func size(_ bytes: Int) -> String {
        let formatter = ByteCountFormatter()
        formatter.countStyle = .file
        formatter.allowedUnits = [.useKB, .useMB, .useGB]
        return formatter.string(fromByteCount: Int64(bytes))
    }
}

struct StorageCard: View {
    @State private var model = StorageModel()
    @Environment(AppModel.self) private var app
    @Environment(LanguageSettings.self) private var l

    var body: some View {
        HStack(alignment: .center, spacing: 10) {
            PreferenceLabel(symbol: "internaldrive", title: l.t("storage.title"), subtitle: model.bytes.map { l.t("storage.used", ["size": StorageModel.size($0)]) })
            Button {
                Task {
                    await model.clear()
                    Haptics.play(.delete)
                    app.toast(l.t("storage.cleared"))
                }
            } label: {
                HStack(spacing: 6) {
                    if model.clearing { ProgressView().controlSize(.mini).tint(Brand.navy) }
                    Text(l.t(model.clearing ? "storage.clearing" : "storage.clear"))
                        .font(.inter(13, .semibold))
                        .foregroundStyle(Brand.navy)
                        .lineLimit(1)
                }
                .padding(.horizontal, 12)
                .frame(minHeight: 34)
                .background(Capsule().fill(Brand.surface))
                .overlay(Capsule().strokeBorder(Brand.line, lineWidth: 1))
                .contentShape(Capsule())
            }
            .buttonStyle(.tap)
            .disabled(model.clearing)
            .fixedSize()
            .accessibilityIdentifier("storage-clear")
        }
        .preferenceRow()
        .task { await model.measure() }
    }
}

// MARK: - Rate our app

/// "Rate Our App" through the official store (on the owner's word), by the
/// system's own rating window — which iOS shows at most a few times a year
/// and only for an app from the App Store. A TestFlight build says so instead
/// of offering a press that would show nothing.
struct RateAppCard: View {
    @Environment(\.requestReview) private var requestReview
    @Environment(AppModel.self) private var app
    @Environment(LanguageSettings.self) private var l
    @State private var onStore: Bool?

    var body: some View {
        VStack(spacing: 0) {
            if onStore == true {
                Button {
                    requestReview()
                } label: {
                    HStack(spacing: 10) {
                        PreferenceLabel(symbol: "star", title: l.t("ios.rate.title"), subtitle: l.t("ios.rate.note"))
                        Image(systemName: "chevron.forward")
                            .font(.system(size: 13, weight: .semibold))
                            .foregroundStyle(Brand.muted)
                            .accessibilityHidden(true)
                    }
                    .preferenceRow()
                    .contentShape(Rectangle())
                }
                .buttonStyle(.tap)
            } else {
                PreferenceLabel(symbol: "star", title: l.t("ios.rate.title"), subtitle: l.t("ios.rate.testflight"))
                    .preferenceRow()
                    .accessibilityElement(children: .combine)
            }
        }
        .onAppear { onStore = Self.fromAppStore() }
    }

    /// Whether this copy came from the App Store, not TestFlight or Xcode —
    /// read without asking StoreKit. `AppTransaction.shared` was the first
    /// answer, and on a phone holding no transaction for the app (an Xcode
    /// build, the simulator) it puts up the system's "Sign in to Apple
    /// Account" prompt the moment Preferences opens: the CI's pictures had it
    /// over every screen taken after that one. A release build reaches a
    /// phone only through TestFlight or the App Store, and TestFlight's
    /// carries a sandbox receipt.
    static func fromAppStore() -> Bool {
        #if DEBUG || targetEnvironment(simulator)
        return false
        #else
        return Bundle.main.appStoreReceiptURL?.lastPathComponent != "sandboxReceipt"
        #endif
    }
}

// MARK: - Browsing history

/// The products this phone opened, newest first (`RecentlyViewed`), read back
/// by id so each shows today's photo and price — on the owner's word, "keep
/// management in the account, less prominent … view, remove individual, clear
/// all". The home page keeps Previously viewed; this is where one comes off,
/// or all of them do, Clear all asking first.
struct BrowsingHistoryView: View {
    @Environment(AppModel.self) private var app
    @Environment(LanguageSettings.self) private var l
    @State private var products: [Product] = []
    @State private var loaded = false
    /// The device holds a history the shop could not read back just now.
    @State private var failed = false
    @State private var asking = false
    /// The products chosen for Delete (n) — the web's circles, on the owner's word.
    @State private var chosen: Set<String> = []

    private var picked: [Product] { products.filter { chosen.contains($0.id) } }
    private var allState: CartChoice.State { picked.isEmpty ? .none : picked.count == products.count ? .all : .some }

    var body: some View {
        ShopPage(header: false, viewSource: "account") {
            AccountSection(
                title: l.t("history.title"),
                hint: l.t("history.intro", ["days": "\(Int(RecentlyViewed.days))"])
            ) {
                if !loaded {
                    ProgressView().tint(Brand.navy).frame(maxWidth: .infinity)
                } else if failed {
                    // Never "nothing here yet" for a history the device holds.
                    EmptyStateView(
                        systemImage: "clock.arrow.circlepath",
                        title: l.t("history.loadFailed"),
                        note: l.t("common.loadFailedNote"),
                        actionTitle: l.t("home.refreshCatalog")
                    ) { Task { await load() } }
                    .accessibilityIdentifier("history-failed")
                } else if products.isEmpty {
                    Text(l.t("history.empty"))
                        .font(.inter(15))
                        .foregroundStyle(Brand.muted)
                        .frame(maxWidth: .infinity)
                        .padding(.vertical, 40)
                        .panel()
                } else {
                    VStack(alignment: .leading, spacing: 12) {
                        // All, and Delete (n) for what is chosen.
                        FlowLayout(spacing: 8) {
                            ChoiceAll(state: allState) { all in
                                chosen = all ? Set(products.map(\.id)) : []
                            }
                            if !picked.isEmpty {
                                ChoicePill(title: l.t("history.deleteChosen", ["count": "\(picked.count)"]), systemImage: "trash") {
                                    asking = true
                                }
                            }
                        }
                        VStack(spacing: 0) {
                            ForEach(Array(products.enumerated()), id: \.element.id) { index, product in
                                if index > 0 { DashedRule() }
                                row(product)
                            }
                        }
                        .padding(.horizontal, 16)
                        .panel()
                    }
                    .animatesRows(products.map(\.id))
                }
            }
        }
        .task(id: l.current) { await load() }
        // Every one chosen is clearing the history, and says so.
        .alert(l.t(allState == .all ? "history.clearAsk" : "history.deleteAsk"), isPresented: $asking) {
            Button(allState == .all ? l.t("history.clearAll") : l.t("history.deleteChosen", ["count": "\(picked.count)"]), role: .destructive) {
                Haptics.play(.delete)
                if allState == .all {
                    app.viewed.clear()
                    products = []
                    app.toast(l.t("history.cleared"))
                } else {
                    let gone = picked.map(\.id)
                    app.viewed.forget(gone)
                    products.removeAll { gone.contains($0.id) }
                    app.toast(l.t("history.removed"))
                }
                chosen = []
            }
            Button(l.t("common.cancel"), role: .cancel) {}
        } message: {
            Text(l.t(allState == .all ? "history.clearBody" : "history.deleteBody"))
        }
    }

    private func row(_ product: Product) -> some View {
        HStack(spacing: 12) {
            ChoiceCircle(state: chosen.contains(product.id) ? .all : .none, label: l.t("select.item", ["name": product.title])) { next in
                if next { chosen.insert(product.id) } else { chosen.remove(product.id) }
            }
            .padding(.leading, -12)
            .padding(.trailing, -12)
            Button {
                app.push(.product(handle: product.handle))
            } label: {
                HStack(spacing: 12) {
                    RoundedRectangle(cornerRadius: 12, style: .continuous)
                        .fill(Brand.surface)
                        .frame(width: 56, height: 56)
                        .overlay { RemoteImage(reference: product.images.first?.url, label: product.title) }
                        .clipShape(RoundedRectangle(cornerRadius: 12, style: .continuous))
                        .overlay(RoundedRectangle(cornerRadius: 12, style: .continuous).strokeBorder(Brand.cardLine, lineWidth: 1))
                    VStack(alignment: .leading, spacing: 2) {
                        Text(product.title)
                            .font(.inter(14, .bold))
                            .foregroundStyle(Brand.navy)
                            .lineLimit(2)
                            .multilineTextAlignment(.leading)
                        Text(l.price(product.priceRange.min))
                            .font(.inter(13))
                            .foregroundStyle(Brand.muted)
                    }
                    Spacer(minLength: 0)
                }
            }
            .buttonStyle(.tap)
            Button {
                // Asks first, on the owner's word.
                Task {
                    guard await RemovalQuestion.history(product.title, l) else { return }
                    app.viewed.forget(product.id)
                    products.removeAll { $0.id == product.id }
                    chosen.remove(product.id)
                    UIAccessibility.post(notification: .announcement, argument: l.t("history.removed"))
                }
            } label: {
                Image(systemName: "xmark")
                    .font(.system(size: 15, weight: .semibold))
                    .foregroundStyle(Brand.muted)
                    .frame(width: 44, height: 44)
            }
            .buttonStyle(.tap)
            .accessibilityLabel(l.t("history.remove", ["name": product.title]))
        }
        .padding(.vertical, 10)
    }

    private func load() async {
        let api = app.services.api
        let language = l.current.rawValue
        switch await Self.readBack(app.viewed.ids, fetch: { ids in
            try await api.call(API.productsByIds, .init(ids: ids, locale: language))
        }) {
        case .success(let found):
            products = found
            failed = false
            loaded = true
        case .failure(.cancelled):
            break
        case .failure:
            failed = products.isEmpty
            loaded = true
        }
    }

    /// The device's history read back by id, newest first. A failure is the
    /// read's, never an empty history: the device still holds the ids.
    static func readBack(_ wanted: [String], fetch: ([String]) async throws -> [Product]) async -> Result<[Product], APIError> {
        guard !wanted.isEmpty else { return .success([]) }
        do {
            let found = try await fetch(wanted)
            let byId = Dictionary(found.map { ($0.id, $0) }, uniquingKeysWith: { first, _ in first })
            return .success(wanted.compactMap { byId[$0] })
        } catch {
            return .failure(APIError.from(error))
        }
    }
}

// MARK: - The seller portal's door

/// The seller portal in plain sight on the Profile tab (on the owner's word:
/// "a clearly visible entry … easy switching between the shopping and seller
/// experiences; users who are not sellers go to Become a Seller"): somebody
/// who runs a store is named it and taken to the portal, which has its own
/// way back; anybody else is offered Sell with us. The server decides which.
struct SellerEntryCard: View {
    @Environment(AppModel.self) private var app
    @Environment(LanguageSettings.self) private var l
    @State private var storeName: String?

    private var seller: Bool { app.session.seller?.inPortal == true }

    var body: some View {
        Button {
            app.open(seller ? .portal("/admin") : .sell)
        } label: {
            HStack(spacing: 14) {
                Image(systemName: "storefront")
                    .font(.system(size: 20, weight: .medium))
                    .foregroundStyle(Brand.navy)
                    .frame(width: 48, height: 48)
                    .background(Circle().fill(Brand.tint))
                    .accessibilityHidden(true)
                VStack(alignment: .leading, spacing: 2) {
                    Text(l.t(seller ? "seller.cardTitle" : "seller.becomeTitle"))
                        .font(.inter(16, .bold))
                        .foregroundStyle(Brand.navy)
                    Text(seller
                         ? l.t("seller.cardBody", ["store": storeName.map { "\u{2068}\($0)\u{2069}" } ?? l.t("account.sellerPlatform")])
                         : l.t("seller.becomeBody"))
                        .font(.inter(13))
                        .foregroundStyle(Brand.muted)
                        .multilineTextAlignment(.leading)
                        .fixedSize(horizontal: false, vertical: true)
                }
                Spacer(minLength: 8)
                Text(l.t(seller ? "seller.open" : "seller.become"))
                    .font(.inter(13, .bold))
                    .foregroundStyle(.white)
                    .padding(.horizontal, 12)
                    .padding(.vertical, 8)
                    .background(Capsule().fill(Brand.navyFill))
            }
            .padding(16)
            .frame(maxWidth: .infinity, alignment: .leading)
            .panel()
        }
        .buttonStyle(.tap)
        .task(id: app.session.seller?.vendorId) {
            guard app.session.seller?.isStoreMember == true else { return }
            storeName = ((try? await app.services.api.call(API.myStore)) ?? nil)?.name
        }
    }
}

/// "Show orders on the Lock Screen": an order on its way followed on the
/// Lock Screen and in the Dynamic Island (`LiveTracking`), on until turned
/// off — turning it off puts away what is up — and a line when the phone's
/// own Settings have Live Activities off for NetLet, so the switch is never
/// a promise nothing keeps.
struct LiveTrackingCard: View {
    @Environment(AppModel.self) private var app
    @Environment(LanguageSettings.self) private var l
    @AppStorage(LiveTracking.switchKey) private var on = true

    var body: some View {
        VStack(alignment: .leading, spacing: 6) {
            Toggle(isOn: $on) {
                PreferenceLabel(symbol: "truck.box", title: l.t("ios.live.cardTitle"), subtitle: l.t("ios.live.switch"))
            }
            .accessibilityIdentifier("live-tracking-switch")
            if !app.liveTracking.systemAllows {
                Text(l.t("ios.live.systemOff"))
                    .font(.inter(12))
                    .foregroundStyle(Brand.muted)
                    .fixedSize(horizontal: false, vertical: true)
                    .padding(.leading, 42)
            }
        }
        .preferenceRow()
        .onChange(of: on) { _, now in
            Task { await app.liveTracking.setSwitchedOn(now, signedIn: app.session.isSignedIn) }
        }
    }
}

/// How strongly the whole app is felt, on the owner's word: Off, Soft or
/// Strong, three choices in one track as Appearance's are. Every pattern asks
/// it as it is played (`Haptics.play`), and a choice is felt at the strength it
/// chose, which is how somebody tells Soft from Strong.
struct HapticsCard: View {
    @Environment(LanguageSettings.self) private var l
    /// Empty until somebody chooses, so a phone that had the old switch off
    /// opens on Off.
    @AppStorage(HapticStrength.key) private var stored = ""

    private var chosen: HapticStrength { HapticStrength(rawValue: stored) ?? HapticStrength.read() }

    var body: some View {
        VStack(alignment: .leading, spacing: 10) {
            PreferenceLabel(symbol: "iphone.radiowaves.left.and.right", title: l.t("haptics.title"), subtitle: l.t("ios.haptics.note"))
            HStack(spacing: 4) {
                ForEach(HapticStrength.allCases) { option in
                    let on = chosen == option
                    Button {
                        stored = option.rawValue
                        // Off leaves the engine asleep, so choosing another wakes it.
                        Haptics.wake()
                        Haptics.succeeded()
                    } label: {
                        Text(l.t(option.titleKey))
                            .font(.inter(13, .semibold))
                            .lineLimit(1)
                            .minimumScaleFactor(0.85)
                            .foregroundStyle(on ? Color.white : Brand.navy)
                            .frame(maxWidth: .infinity, minHeight: 36)
                            .padding(.horizontal, 4)
                            .background(Capsule().fill(on ? Brand.navyFill : Color.clear))
                            .contentShape(Capsule())
                    }
                    .buttonStyle(.tap).pressFeels(nil)
                    .accessibilityAddTraits(on ? .isSelected : [])
                    .accessibilityIdentifier("haptics-\(option.rawValue)")
                }
            }
            .padding(3)
            .background(Capsule().fill(Brand.well))
            .padding(.leading, 42)
        }
        .preferenceRow()
    }
}
