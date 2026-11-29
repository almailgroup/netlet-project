import SwiftUI

/// The account's preferences — the web's `AccountPreferences`, two compact
/// cards of rows on the owner's word ("remove the delivery area from the
/// page, and enhance the UI of the options that are there; make them
/// compact"): which notices the shopper hears in the five groups the web
/// draws (`NoticeCategoriesList`), then the app's own settings — light or
/// dark (`AppearanceCard`), haptic feedback (`HapticsCard`), orders on the
/// Lock Screen (`LiveTrackingCard`), what it keeps on the phone with Clear
/// cache (`StorageCard`) and Rate our app (`RateAppCard`). The delivery area
/// left: where an order goes is the cart's and the header's address book.
/// The language and the currency are the Profile tab's Quick settings.
struct PreferencesView: View {
    @Environment(AppModel.self) private var app
    @Environment(LanguageSettings.self) private var l

    var body: some View {
        ModelHost(make: { PreferencesModel(api: app.services.api) }) { model in
            ShopPage(header: false, refresh: { await model.load() }, viewSource: "account") {
                AccountSection(title: l.t("account.sectionPreferences"), hint: l.t("account.hint.preferences")) {
                    VStack(alignment: .leading, spacing: 22) {
                        PreferenceGroup(title: l.t("notify.title"), note: l.t("notify.intro")) {
                            NoticeCategoriesList(model: model)
                        }
                        PreferenceGroup(title: l.t("ios.prefs.app")) {
                            AppearanceCard()
                            PreferenceDivider()
                            HapticsCard()
                            PreferenceDivider()
                            LiveTrackingCard()
                            PreferenceDivider()
                            StorageCard()
                            PreferenceDivider()
                            RateAppCard()
                        }
                    }
                }
            }
            .task { await model.load() }
        }
    }
}

/// A group of Preferences' rows: its heading, a line under it when it has
/// one, and one card holding the rows.
struct PreferenceGroup<Rows: View>: View {
    let title: String
    var note: String? = nil
    @ViewBuilder var rows: () -> Rows

    var body: some View {
        VStack(alignment: .leading, spacing: 0) {
            Text(title)
                .font(.inter(15, .bold))
                .foregroundStyle(Brand.navy)
                .accessibilityAddTraits(.isHeader)
                .padding(.horizontal, 4)
            if let note {
                Text(note)
                    .font(.inter(12.5))
                    .foregroundStyle(Brand.muted)
                    .fixedSize(horizontal: false, vertical: true)
                    .padding(.horizontal, 4)
                    .padding(.top, 2)
            }
            VStack(spacing: 0) { rows() }
                .frame(maxWidth: .infinity, alignment: .leading)
                .background(RoundedRectangle(cornerRadius: 16, style: .continuous).fill(Brand.surface))
                .overlay(RoundedRectangle(cornerRadius: 16, style: .continuous).strokeBorder(Brand.cardLine, lineWidth: 1))
                .padding(.top, 8)
        }
    }
}

/// A row's picture, its name and a line under it — the label of a switch, or
/// the start of a row with something else at its end.
struct PreferenceLabel: View {
    let symbol: String
    let title: String
    var subtitle: String? = nil

    var body: some View {
        HStack(alignment: .center, spacing: 12) {
            Image(systemName: symbol)
                .font(.system(size: 14, weight: .semibold))
                .foregroundStyle(Brand.navy)
                .frame(width: 30, height: 30)
                .background(RoundedRectangle(cornerRadius: 9, style: .continuous).fill(Brand.tint))
                .accessibilityHidden(true)
            VStack(alignment: .leading, spacing: 1) {
                Text(title)
                    .font(.inter(15, .semibold))
                    .foregroundStyle(Brand.navy)
                    .fixedSize(horizontal: false, vertical: true)
                if let subtitle {
                    Text(subtitle)
                        .font(.inter(12.5))
                        .foregroundStyle(Brand.muted)
                        .fixedSize(horizontal: false, vertical: true)
                }
            }
            .frame(maxWidth: .infinity, alignment: .leading)
        }
    }
}

/// The hairline between two rows, from the words' edge, as Settings draws it.
struct PreferenceDivider: View {
    var body: some View {
        Rectangle()
            .fill(Brand.cardLine)
            .frame(height: 1)
            .padding(.leading, 56)
            .accessibilityHidden(true)
    }
}

/// A row's room inside its card.
extension View {
    func preferenceRow() -> some View {
        padding(.horizontal, 14).padding(.vertical, 10)
    }
}

@Observable
@MainActor
final class PreferencesModel {
    private(set) var stored: [String: Bool] = [:]
    private(set) var switching = false
    /// The shopper's own switches have been read. Until then, and when the
    /// read failed, the groups are not drawn as switches at all: drawn early
    /// they showed the defaults, so a group the shopper had turned off read
    /// as on — the web's `QueryGate` round the same list.
    private(set) var noticesRead = false
    private(set) var noticesError: APIError?
    private let api: APICalling

    init(api: APICalling) {
        self.api = api
    }

    func load() async {
        do {
            let preferences = try await api.call(API.noticePreferences)
            stored = Dictionary(preferences.map { ($0.kind, $0.enabled) }, uniquingKeysWith: { _, last in last })
            noticesRead = true
            noticesError = nil
        } catch {
            // What was read stays; only switches never read say it failed.
            let failure = APIError.from(error)
            if failure != .cancelled, !noticesRead { noticesError = failure }
        }
    }

    /// A kind the shopper never set reads its default (`defaultNotificationPreferences`).
    func enabled(_ kind: Rules.Account.NoticeKind) -> Bool {
        stored[kind.kind] ?? kind.enabledByDefault
    }

    /// The same, by the switch's name, as a notification group names it.
    func enabled(_ kind: String) -> Bool {
        stored[kind] ?? ReferenceData.shared.rules.accountRules.notificationKinds.first { $0.kind == kind }?.enabledByDefault ?? true
    }

    func set(_ kind: String, enabled: Bool) async throws {
        switching = true
        defer { switching = false }
        let before = stored[kind]
        stored[kind] = enabled
        do {
            _ = try await api.call(API.setNoticePreference, .init(kind: kind, enabled: enabled))
        } catch {
            stored[kind] = before
            throw error
        }
    }
}
