import SwiftUI

/// The portal's look, the web's (`components/admin/ui.tsx`, `charts.tsx`): a
/// cool ground, white surfaces with one hairline and a lift so faint it reads
/// as the card sitting on the page, the deep navy of the web's side column for
/// the one bold band, and a validated categorical order for charts — given to
/// series in that order and never by rank.
enum PortalLook {
    static let ground = Color(light: 0xF4F6FB, dark: 0x0E121B)
    static let hairline = Color(light: 0xE3E8F0, dark: 0x344156)
    static let deep = Color(red: 10 / 255, green: 31 / 255, blue: 69 / 255)
    static let grid = Color(light: 0xE8ECF2, dark: 0x344156)
    static let shimmer = Color(light: 0xEAEEF5, dark: 0x1C273B)
    /// Indigo, amber, cyan, raspberry, green, violet — every adjacent pair apart for colour-blind eyes.
    /// The dark steps are the same hues lighter, chosen for the dark card
    /// (`Brand.surface`, #171C27) and validated there: on it the light set's
    /// indigo and raspberry were 2.7:1 and 2.8:1, under the 3:1 a line needs.
    /// Every dark step is 3:1 or more on the dark card and the dark ground,
    /// every adjacent pair 9.6 apart under deuteranopia (`seriesDark`).
    static let series: [Color] = zip(seriesLight, seriesDark).map { Color(light: $0, dark: $1) }
    static let seriesLight: [UInt32] = [0x4F46E5, 0xD97706, 0x0891B2, 0xBE185D, 0x16A34A, 0x9333EA]
    static let seriesDark: [UInt32] = [0x7173F0, 0xD97706, 0x0891B2, 0xD42A73, 0x18B04F, 0xA24EF0]
    static let previous = Color(red: 148 / 255, green: 163 / 255, blue: 184 / 255)
    /// Words beside the indigo line: indigo, and white in the dark, where
    /// words are never blue (the series' own swatch carries the colour).
    static let indigoInk = Color(light: 0x3730A3, dark: 0xFFFFFF)
    static let indigoWash = Color(light: 0xEEF0FD, dark: 0x1A1F3D)
    static let up = Color(light: 0x006300, dark: 0xA5E9A5)
    static let down = Color(light: 0xB42318, dark: 0xE9AAA5)

    /// A state's mark (status colours, reserved for state), its ink and its plate — always with an icon and a word.
    struct Tone {
        let mark: Color
        let ink: Color
        let plate: Color
        let symbol: String
    }

    static func tone(_ state: ShelfState) -> Tone {
        switch state {
        case .healthy: return Tone(mark: Color(red: 12 / 255, green: 163 / 255, blue: 12 / 255), ink: Color(light: 0x0A7A0A, dark: 0xA5E9A5), plate: Color(light: 0xE9F7E9, dark: 0x1A3D1A), symbol: "checkmark.circle.fill")
        case .low: return Tone(mark: Color(red: 250 / 255, green: 178 / 255, blue: 25 / 255), ink: Color(light: 0x8A5A00, dark: 0xE9D1A5), plate: Color(light: 0xFFF4DC, dark: 0x3D321A), symbol: "exclamationmark.triangle.fill")
        case .out: return Tone(mark: Color(red: 208 / 255, green: 59 / 255, blue: 59 / 255), ink: Color(light: 0xB42318, dark: 0xE9AAA5), plate: Color(light: 0xFDECEA, dark: 0x3D1E1A), symbol: "xmark.circle.fill")
        case .preorder: return Tone(mark: Color(red: 100 / 255, green: 116 / 255, blue: 139 / 255), ink: Color(light: 0x475569, dark: 0xBCC5D2), plate: Color(light: 0xEEF1F5, dark: 0x202A37), symbol: "clock.fill")
        }
    }

    /// A co-pilot insight's tone (`good`, `warning`, `critical`, `info`).
    static func insight(_ tone: String) -> Tone {
        switch tone {
        case "good": return self.tone(.healthy)
        case "warning": return Tone(mark: Color(red: 250 / 255, green: 178 / 255, blue: 25 / 255), ink: Color(light: 0x8A5A00, dark: 0xE9D1A5), plate: Color(light: 0xFFF4DC, dark: 0x3D321A), symbol: "exclamationmark.circle.fill")
        case "critical": return Tone(mark: Color(red: 208 / 255, green: 59 / 255, blue: 59 / 255), ink: Color(light: 0xB42318, dark: 0xE9AAA5), plate: Color(light: 0xFDECEA, dark: 0x3D1E1A), symbol: "exclamationmark.triangle.fill")
        default: return Tone(mark: series[0], ink: Color(red: 67 / 255, green: 56 / 255, blue: 202 / 255), plate: indigoWash, symbol: "info.circle.fill")
        }
    }
}

extension View {
    /// The portal's surface: white, one hairline, a faint lift on the shape itself.
    func portalSurface(cornerRadius: CGFloat = 16, highlighted: Bool = false) -> some View {
        background(
            RoundedRectangle(cornerRadius: cornerRadius, style: .continuous)
                .fill(Brand.surface)
                .shadow(color: Brand.shadow.opacity(0.05), radius: 1, y: 1)
        )
        .overlay(RoundedRectangle(cornerRadius: cornerRadius, style: .continuous).strokeBorder(highlighted ? Brand.navy.opacity(0.3) : PortalLook.hairline, lineWidth: 1))
    }
}

/// A portal page's frame — the web's `AdminShell` page with its `PageHeader`:
/// the title and one line on what the page holds, on the portal's cool ground, under
/// the system's own navigation bar, since the portal is outside the shop's frame.
///
/// **The bar names the page only once the page's own title has scrolled
/// away**, as Settings and Mail do: both at once read "Orders" over "Orders"
/// on every desk. `navigationTitle` stays, for the back button's menu.
struct PortalScreen<Content: View>: View {
    let title: String
    var intro: String?
    var refresh: (() async -> Void)?
    @ViewBuilder var content: () -> Content
    @Environment(LanguageSettings.self) private var l
    @Environment(AppModel.self) private var app
    @State private var titleGone = false
    @State private var copilotOpen = false
    @State private var jumpOpen = false
    @State private var noticesOpen = false

    var body: some View {
        ScrollView {
            VStack(alignment: .leading, spacing: 16) {
                VStack(alignment: .leading, spacing: 6) {
                    Text(title).pageTitle().fixedSize(horizontal: false, vertical: true)
                        .background {
                            GeometryReader { proxy in
                                Color.clear
                                    .onChange(of: proxy.frame(in: .named(PortalScreenSpace.name)).maxY < 0, initial: true) { _, gone in
                                        if gone != titleGone { titleGone = gone }
                                    }
                            }
                        }
                    if let intro {
                        Text(intro).font(.inter(14)).foregroundStyle(Brand.body).fixedSize(horizontal: false, vertical: true)
                    }
                }
                content()
            }
            .padding(16)
            .padding(.bottom, 32)
            .frame(maxWidth: .infinity, alignment: .leading)
        }
        .coordinateSpace(.named(PortalScreenSpace.name))
        .modifier(PortalRefresh(action: refresh))
        .background(PortalLook.ground.ignoresSafeArea())
        .navigationTitle(title)
        .navigationBarTitleDisplayMode(.inline)
        .toolbar {
            ToolbarItem(placement: .principal) {
                Text(title)
                    .font(.inter(16, .semibold))
                    .foregroundStyle(Brand.ink)
                    .lineLimit(1)
                    .opacity(titleGone ? 1 : 0)
                    .accessibilityHidden(!titleGone)
                    .animation(.easeOut(duration: 0.15), value: titleGone)
            }
            ToolbarItemGroup(placement: .topBarTrailing) {
                if let seller = app.session.seller, seller.inPortal, !seller.heldBack {
                    Button { jumpOpen = true } label: { Image(systemName: "magnifyingglass") }
                        .accessibilityLabel(l.t("portalSearch.label"))
                    if seller.kind != "courier", seller.can("product.view", vendorId: seller.ownVendor) {
                        Button { copilotOpen = true } label: { Image(systemName: "sparkles") }
                            .accessibilityLabel(l.t("shell.copilot"))
                    }
                    /* The bell (`PortalNotices` on the web): how many notices
                       are unread, beside it rather than over it, so nothing a
                       bar clips is lost. */
                    PortalBell(unread: app.signals.unreadNotices) { noticesOpen = true }
                }
            }
        }
        .sheet(isPresented: $jumpOpen) {
            if let seller = app.session.seller { PortalSearchSheet(actor: seller).languageDirection() }
        }
        .sheet(isPresented: $copilotOpen) {
            CopilotSheet().languageDirection()
        }
        .sheet(isPresented: $noticesOpen) {
            PortalNoticesSheet().languageDirection()
        }
        .onAppear {
            if app.copilotOnOpen {
                app.copilotOnOpen = false
                copilotOpen = true
            }
        }
        .environment(\.layoutDirection, l.layoutDirection)
    }
}

/// The portal bar's bell: the mark, and the unread count beside it in the
/// menu's own badge. Its name says the count ("Notifications, 3 unread").
struct PortalBell: View {
    let unread: Int
    let open: () -> Void
    @Environment(LanguageSettings.self) private var l

    var body: some View {
        Button(action: open) {
            HStack(spacing: 3) {
                Image(systemName: "bell")
                if unread > 0 { PortalWaitingBadge(count: unread) }
            }
        }
        .accessibilityLabel(Text(verbatim: unread > 0 ? l.list([l.t("notices.title"), l.t("notices.unread", ["count": String(unread)])]) : l.t("notices.title")))
        .accessibilityIdentifier("portal-bell")
    }
}

private enum PortalScreenSpace {
    static let name = "portal.screen"
}

private struct PortalRefresh: ViewModifier {
    let action: (() async -> Void)?

    func body(content: Content) -> some View {
        if let action { content.refreshable { await action() } } else { content }
    }
}

/// A section's heading inside a portal page (`SectionHeading`).
struct PortalSectionHeading: View {
    let title: String
    var note: String?

    var body: some View {
        VStack(alignment: .leading, spacing: 4) {
            Text(title).font(.inter(17, .bold)).foregroundStyle(Brand.navy).accessibilityAddTraits(.isHeader)
            if let note { Text(note).font(.inter(13)).foregroundStyle(Brand.muted).fixedSize(horizontal: false, vertical: true) }
        }
        .frame(maxWidth: .infinity, alignment: .leading)
    }
}

/// A count with somewhere to go — the overview's `Tile`. A count with
/// nowhere to go is decoration, so it opens its page when the app has it.
struct PortalTile: View {
    let value: Int
    let label: String
    var urgent = false
    var href: String?
    @Environment(AppModel.self) private var app

    var body: some View {
        let face = VStack(alignment: .leading, spacing: 6) {
            Text("\(value)")
                .font(.inter(26, .heavy))
                .foregroundStyle(urgent ? Brand.accentInk : Brand.navy)
                .environment(\.layoutDirection, .leftToRight)
            HStack(spacing: 4) {
                Text(label).font(.inter(13, .semibold)).foregroundStyle(Brand.ink).multilineTextAlignment(.leading)
                if href.map(PortalPage.draws) == true {
                    Image(systemName: "arrow.forward").font(.system(size: 11, weight: .semibold)).foregroundStyle(Brand.muted).flipsForRightToLeftLayoutDirection(true)
                }
            }
        }
        .padding(14)
        .frame(maxWidth: .infinity, minHeight: 92, alignment: .topLeading)
        .portalSurface(cornerRadius: 16)
        .overlay(alignment: .leading) {
            // An urgent count carries the orange edge of the web's "Waiting on you" rows.
            if urgent {
                Capsule().fill(Brand.orange).frame(width: 3).padding(.vertical, 16)
            }
        }
        if let href, PortalPage.draws(href) {
            Button { app.open(.portal(href)) } label: { face }
                .buttonStyle(PressFillStyle(cornerRadius: 16))
        } else {
            face
        }
    }
}

/// One figure in a row of them (`Stat`).
struct PortalStat: View {
    let label: String
    let value: String

    var body: some View {
        VStack(alignment: .leading, spacing: 4) {
            Text(label).font(.inter(12, .semibold)).foregroundStyle(Brand.muted)
            Text(value).font(.inter(18, .heavy)).foregroundStyle(Brand.navy).lineLimit(1).minimumScaleFactor(0.7)
        }
        .padding(12)
        .frame(maxWidth: .infinity, alignment: .leading)
        .portalSurface(cornerRadius: 14)
    }
}

/// "Nothing is waiting", said plainly.
struct PortalAllClear: View {
    let text: String

    var body: some View {
        Label(text, systemImage: "checkmark.circle.fill")
            .font(.inter(14, .semibold))
            .foregroundStyle(Brand.success)
            .padding(14)
            .frame(maxWidth: .infinity, alignment: .leading)
            .background(RoundedRectangle(cornerRadius: 14, style: .continuous).fill(Brand.successFill))
    }
}

/// A row of choices that narrows a list (`Segmented`): buttons, not tabs.
struct PortalSegmented<Value: Hashable>: View {
    let label: String
    @Binding var value: Value
    let options: [(Value, String)]

    /// The choices wrap onto a second line rather than scrolling sideways: in
    /// a card on a phone a scroll cut the last one at the card's edge ("Make a
    /// new accoun" on the NetLet team page), which reads as broken rather than
    /// as more to see.
    var body: some View {
        FlowLayout(spacing: 6) {
            ForEach(Array(options.enumerated()), id: \.offset) { _, option in
                Button {
                    value = option.0
                } label: {
                    Text(option.1)
                        .font(.inter(13, .semibold))
                        .foregroundStyle(value == option.0 ? Color.white : Brand.navy)
                        .padding(.horizontal, 12)
                        .frame(minHeight: 36)
                        .background(Capsule().fill(value == option.0 ? Brand.navyFill : Brand.surface))
                        .overlay(Capsule().strokeBorder(Brand.line, lineWidth: value == option.0 ? 0 : 1))
                }
                .buttonStyle(.tap)
                .accessibilityAddTraits(value == option.0 ? .isSelected : [])
            }
        }
        .frame(maxWidth: .infinity, alignment: .leading)
        .accessibilityElement(children: .contain)
        .accessibilityLabel(label)
    }
}

/// The server's refusal for a portal page the person may not use — "not
/// yours" rather than an empty page that implies there is nothing in it.
struct PortalForbidden: View {
    @Environment(LanguageSettings.self) private var l

    var body: some View {
        EmptyStateView(systemImage: "lock", title: l.t("admin.forbidden"))
            .card(padding: 0)
    }
}

extension OrderTone {
    /// The portal's `Pill` tones in the order pills' palette.
    static func portal(_ tone: String) -> OrderTone {
        switch tone {
        case "warning": return .preparing
        case "navy": return .shipped
        case "good": return .done
        case "danger": return .stopped
        default: return .waiting
        }
    }
}

/// A paged list's count and its two arrows (`Pager`): the count is drawn even
/// on one page, because the count is what keeps a short list honest.
struct PortalPager: View {
    let page: Int
    let pageSize: Int
    let total: Int
    let go: (Int) -> Void
    @Environment(LanguageSettings.self) private var l

    private var pages: Int { max(1, (total + max(pageSize, 1) - 1) / max(pageSize, 1)) }

    var body: some View {
        HStack(spacing: 10) {
            Text(total == 0 ? l.t("admin.showingNone") : l.t("admin.showingRange", [
                "first": "\((page - 1) * pageSize + 1)", "last": "\(min(page * pageSize, total))", "total": "\(total)",
            ]))
            .font(.inter(13))
            .foregroundStyle(Brand.muted)
            Spacer()
            if pages > 1 {
                arrow("chevron.backward", l.t("admin.previousPage"), enabled: page > 1) { go(page - 1) }
                arrow("chevron.forward", l.t("admin.nextPage"), enabled: page < pages) { go(page + 1) }
            }
        }
        .accessibilityElement(children: .contain)
        .accessibilityLabel(l.t("admin.pagination"))
    }

    private func arrow(_ symbol: String, _ label: String, enabled: Bool, _ action: @escaping () -> Void) -> some View {
        Button(action: action) {
            Image(systemName: symbol)
                .font(.system(size: 14, weight: .semibold))
                .foregroundStyle(enabled ? Brand.navy : Brand.chevron)
                .flipsForRightToLeftLayoutDirection(true)
                .frame(width: 44, height: 44)
                .liquidGlass(.clear, in: Circle(), enabled: enabled)
        }
        .buttonStyle(.tap)
        .disabled(!enabled)
        .accessibilityLabel(label)
    }
}

/// A small action beside a line — the portal's `smallButtonClass`: navy, a
/// white rim, or the quiet red of an act that takes something away.
struct PortalSmallButtonStyle: PrimitiveButtonStyle {
    enum Kind { case primary, secondary, danger }
    var kind: Kind = .secondary

    func makeBody(configuration: Configuration) -> some View {
        FeltButton(configuration: configuration, haptic: .tap, look: PortalSmallButtonLook(kind: kind))
    }
}

struct PortalSmallButtonLook: ButtonStyle {
    var kind: PortalSmallButtonStyle.Kind = .secondary
    @Environment(\.isEnabled) private var isEnabled

    func makeBody(configuration: Configuration) -> some View {
        configuration.label
            .font(.inter(13, .semibold))
            .lineLimit(1)
            .foregroundStyle(kind == .primary ? Color.white : kind == .danger ? Brand.danger : Brand.navy)
            .padding(.horizontal, 12)
            .frame(minHeight: 40)
            .background(Capsule().fill(kind == .primary ? (configuration.isPressed ? Brand.navyPressed : Brand.navyFill) : configuration.isPressed ? Brand.tint : Brand.surface))
            .overlay(Capsule().strokeBorder(kind == .primary ? Color.clear : kind == .danger ? Brand.danger.opacity(0.35) : Brand.line, lineWidth: 1))
            .opacity(isEnabled ? 1 : 0.45)
    }
}

/// A card on a portal page: white, a hairline rim, 14 round.
struct PortalCard<Content: View>: View {
    var highlighted = false
    @ViewBuilder let content: () -> Content

    var body: some View {
        VStack(alignment: .leading, spacing: 8, content: content)
            .padding(14)
            .frame(maxWidth: .infinity, alignment: .leading)
            .portalSurface(cornerRadius: 16, highlighted: highlighted)
    }
}

/// "Nothing here" on a portal page — a sentence, never an empty table.
struct PortalEmpty: View {
    let text: String

    var body: some View {
        Text(text)
            .font(.inter(14))
            .foregroundStyle(Brand.muted)
            .multilineTextAlignment(.center)
            .frame(maxWidth: .infinity)
            .padding(.vertical, 28)
            .padding(.horizontal, 16)
            .background(RoundedRectangle(cornerRadius: 14, style: .continuous).strokeBorder(Brand.line, style: StrokeStyle(lineWidth: 1, dash: [4, 3])))
    }
}

/// A Latin value inside a sentence on either page: an email, a reference, an IBAN.
func latin(_ text: String) -> String { "\u{2066}\(text)\u{2069}" }

/// An account's email in a row, or nothing for one made with a phone alone.
func latin(_ text: String?) -> String { text.map { "\u{2066}\($0)\u{2069}" } ?? "" }

/// A merchant's or a shopper's words inside one of our sentences, in a
/// first-strong isolate: it keeps its own direction, whichever script it is in,
/// and cannot run together with what is beside it (the web's `isolate`).
func firstStrong(_ text: String) -> String { "\u{2068}\(text)\u{2069}" }

/// A line that says something about the page's state (`Notice`): good news
/// in green, something to know in orange, a refusal in red, a fact in navy.
struct PortalNotice: View {
    enum Tone { case success, warning, danger, info }
    let text: String
    var tone: Tone = .info

    var body: some View {
        Label {
            Text(text).fixedSize(horizontal: false, vertical: true)
        } icon: {
            Image(systemName: symbol)
        }
        .font(.inter(13, .semibold))
        .foregroundStyle(ink)
        .padding(12)
        .frame(maxWidth: .infinity, alignment: .leading)
        .background(RoundedRectangle(cornerRadius: 12, style: .continuous).fill(fill))
    }

    private var symbol: String {
        switch tone {
        case .success: return "checkmark.circle.fill"
        case .warning: return "exclamationmark.triangle.fill"
        case .danger: return "xmark.octagon.fill"
        case .info: return "info.circle.fill"
        }
    }

    private var ink: Color {
        switch tone {
        case .success: return Brand.success
        case .warning: return Brand.accentInk
        case .danger: return Brand.danger
        case .info: return Brand.navy
        }
    }

    private var fill: Color {
        switch tone {
        case .success: return Brand.successFill
        case .warning: return Color(light: 0xFEF1E9, dark: 0x3D271A)
        case .danger: return Color(light: 0xFBEAE8, dark: 0x3D1E1A)
        case .info: return Brand.tint
        }
    }
}

/// A desk's search box: the magnifier, the box, and what it finds on a line
/// under it — the web's `SearchBox`. The page waits for typing to pause
/// (`.task(id:)`), so a search is asked once, not per letter.
struct PortalSearchField: View {
    let label: String
    @Binding var text: String
    var hint: String? = nil

    var body: some View {
        VStack(alignment: .leading, spacing: 6) {
            HStack(spacing: 8) {
                Image(systemName: "magnifyingglass").foregroundStyle(Brand.muted).accessibilityHidden(true)
                TextField(label, text: $text)
                    .textInputAutocapitalization(.never)
                    .autocorrectionDisabled()
                    .submitLabel(.search)
                    .font(.inter(15))
            }
            .padding(.horizontal, 12)
            .frame(minHeight: 44)
            .background(RoundedRectangle(cornerRadius: 12, style: .continuous).fill(Brand.surface))
            .overlay(RoundedRectangle(cornerRadius: 12, style: .continuous).strokeBorder(Brand.line, lineWidth: 1))
            if let hint {
                Text(hint).font(.inter(12)).foregroundStyle(Brand.muted).fixedSize(horizontal: false, vertical: true)
            }
        }
    }
}
