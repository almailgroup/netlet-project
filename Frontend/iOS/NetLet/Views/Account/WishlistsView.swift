import SwiftUI

/// The shopper's wishlists — the web's `WishlistManager`: the number family
/// find their lists by, the lists in two groups — public, then private, each
/// saying who can see it, since the heart asks which (`WishSheet`) — each with
/// its share link, and a new one made by name.
///
/// **It is the second tab of Saved items and wishlists, on the owner's word**
/// ("make it Saved items and wishlists, so both will be in one"): the
/// Profile tab's Wishlists row went, and `Route.wishlists` opens `SavedView`
/// on this tab. A guest has no lists, so their tab offers the sign-in and the
/// finder for somebody else's list, which needs no account.
struct WishlistsTab: View {
    /// Which tile is open, "public" or "private", or none.
    @State private var openKind: String?
    @Environment(AppModel.self) private var app
    @Environment(LanguageSettings.self) private var l
    @Environment(\.accessibilityReduceMotion) private var still

    var body: some View {
        if app.session.isSignedIn {
            ModelHost(make: { WishlistsModel(api: app.services.api, language: l.current) }) { model in
                owned(model)
                    .task { await model.load() }
                    // An item added or taken off here fills or empties hearts elsewhere.
                    .onDisappear { Task { await app.saved.refreshWished() } }
            }
        } else {
            VStack(alignment: .leading, spacing: 14) {
                finder
                EmptyStateView(systemImage: "gift", title: l.t("wish.guestTitle"), note: l.t("wish.guestNote"), actionTitle: l.t("header.signIn")) {
                    app.open(.wishlists)
                }
                .card(padding: 0)
            }
        }
    }

    private func owned(_ model: WishlistsModel) -> some View {
        VStack(alignment: .leading, spacing: 14) {
            // Somebody else's list, found by their number or the name on it —
            // here, on the owner's word, where the account's own lists are,
            // and at the top ("put the buy someone a gift field at the top"),
            // never under the private lists, where it read as part of them.
            if app.features.isOn("wishlists") { finder }
            Text(l.t(app.features.isOn("wishlists") ? "wish.intro" : "wish.switchedOff"))
                .font(.inter(14))
                .foregroundStyle(Brand.body)
                .fixedSize(horizontal: false, vertical: true)
            LoadStateView(state: model.lists.state, retry: { await model.load() }) { lists in
                VStack(alignment: .leading, spacing: 12) {
                    // Two tiles, Public and Private, on the owner's word —
                    // each opens its own lists and what can be done with
                    // them. One is open at a time, and none to start with.
                    HStack(alignment: .top, spacing: 12) {
                        ForEach(WishlistKind.all, id: \.self) { kind in
                            WishlistKindTile(kind: kind, count: lists.filter { $0.visibility == kind }.count, open: openKind == kind) {
                                withAnimation(still ? nil : .spring(response: 0.38, dampingFraction: 0.86)) {
                                    openKind = openKind == kind ? nil : kind
                                }
                            }
                        }
                    }
                    if let openKind {
                        VisibilityGroup(visibility: openKind, lists: lists.filter { $0.visibility == openKind }, model: model,
                                        creates: app.features.isOn("wishlists"))
                            .id(openKind)
                            .transition(still ? .opacity : .opacity.combined(with: .move(edge: .top)))
                    }
                }
            }
        }
    }

    private var finder: some View {
        VStack(alignment: .leading, spacing: 6) {
            Text(l.t("gift.heading"))
                .font(.inter(16, .heavy))
                .foregroundStyle(Brand.navy)
                .accessibilityAddTraits(.isHeader)
            Text(l.t("gift.intro"))
                .font(.inter(13))
                .foregroundStyle(Brand.muted)
                .fixedSize(horizontal: false, vertical: true)
            GiftFinder(inset: true).padding(.top, 6)
        }
        .card()
    }
}

@Observable
@MainActor
final class WishlistsModel {
    let lists: Loader<[WishlistSummary]>
    private(set) var phone: String?
    /// The number has been read: until then nothing asks for one, and no
    /// public list says a number is needed over one the account holds.
    private(set) var phoneRead = false
    /// It could not be read: said with Try again in the card.
    private(set) var phoneUnread = false
    /// Each published list's share token, read as the list is drawn.
    private(set) var tokens: [Int: String] = [:]
    /// The products on the lists' cards, by id — every list's newest few,
    /// read together once the lists are in.
    private(set) var photos: [String: Product] = [:]
    /// The photos were asked about: a product with no answer is gone, drawn
    /// as a quiet square rather than one that waits for good.
    private(set) var photosAnswered = false
    let api: APICalling
    private let language: Language

    init(api: APICalling, language: Language = .en) {
        self.api = api
        self.language = language
        lists = Loader { try await api.call(API.wishlists) }
    }

    func load() async {
        await lists.load()
        await readPhotos()
        await readPhone()
        for list in lists.value ?? [] where list.isPublic && tokens[list.id] == nil {
            if let token = try? await api.call(API.wishlistShareToken, .init(listId: list.id)) { tokens[list.id] = token }
        }
    }

    /// The cards' photos. A failure leaves quiet squares: the card is still a
    /// list to open, and its name and count say what it holds.
    func readPhotos() async {
        let wanted = Array(Set((lists.value ?? []).flatMap(\.previews))).filter { photos[$0] == nil }
        guard !wanted.isEmpty else { photosAnswered = true; return }
        do {
            for product in try await api.call(API.productsByIds, .init(ids: wanted, locale: language.rawValue)) { photos[product.id] = product }
        } catch {
            if APIError.from(error) == .cancelled { return }
        }
        photosAnswered = true
    }

    /// The number a family finds the lists by; a failure is said, never drawn as none.
    func readPhone() async {
        do {
            phone = try await api.call(API.wishlistPhone)
            phoneRead = true
            phoneUnread = false
        } catch {
            if APIError.from(error) != .cancelled, !phoneRead { phoneUnread = true }
        }
    }

    func setPhone(_ value: String?) async throws {
        phone = try await api.call(API.setWishlistPhone, .init(phone: value))
        phoneRead = true
        phoneUnread = false
    }

    func create(_ title: String, visibility: String = "private") async throws {
        _ = try await api.call(API.createWishlist, .init(title: title, visibility: visibility))
        await load()
    }

    func setVisibility(_ list: WishlistSummary, public published: Bool) async throws {
        _ = try await api.call(API.updateWishlist, .init(listId: list.id, visibility: published ? "public" : "private"))
        // Unpublishing mints a new token, so a link already pasted somewhere stops working.
        tokens[list.id] = nil
        await load()
    }

    func remove(_ list: WishlistSummary) async throws {
        _ = try await api.call(API.removeWishlist, .init(listId: list.id))
        await load()
    }
}

/// The two kinds of list, public first: the heart asks in this order.
enum WishlistKind {
    static let all = ["public", "private"]
}

/// One of the two tiles: the kind's picture, its name and how many lists it
/// holds, with a chevron that turns as it opens.
private struct WishlistKindTile: View {
    let kind: String
    let count: Int
    let open: Bool
    let action: () -> Void
    @Environment(LanguageSettings.self) private var l

    var body: some View {
        let isPublic = kind == "public"
        let name = l.t(isPublic ? "wish.publicGroup" : "wish.privateGroup")
        let counted = count == 0 ? l.t("wish.listsNone") : l.t("wish.listsCount", ["count": "\(count)"])
        Button(action: action) {
            VStack(alignment: .leading, spacing: 12) {
                HStack(alignment: .top) {
                    Image(systemName: isPublic ? "gift" : "lock")
                        .font(.system(size: 22, weight: .medium))
                        .foregroundStyle(isPublic ? Brand.success : Brand.navy)
                        .frame(width: 48, height: 48)
                        .background(RoundedRectangle(cornerRadius: 14, style: .continuous).fill(isPublic ? Brand.successFill : Brand.tint))
                    Spacer(minLength: 4)
                    Image(systemName: "chevron.down")
                        .font(.system(size: 14, weight: .bold))
                        .foregroundStyle(Brand.muted)
                        .rotationEffect(.degrees(open ? 180 : 0))
                        .padding(.top, 4)
                }
                VStack(alignment: .leading, spacing: 4) {
                    Text(name)
                        .font(.inter(15, .heavy))
                        .foregroundStyle(Brand.navy)
                        .fixedSize(horizontal: false, vertical: true)
                    Text(counted)
                        .font(.inter(13))
                        .foregroundStyle(Brand.muted)
                }
            }
            .frame(maxWidth: .infinity, alignment: .leading)
            .padding(16)
            .background(RoundedRectangle(cornerRadius: 20, style: .continuous).fill(open ? Brand.tint : Brand.surface))
            .overlay(RoundedRectangle(cornerRadius: 20, style: .continuous).strokeBorder(open ? Brand.navy : Brand.cardLine, lineWidth: open ? 1.5 : 1))
            .contentShape(RoundedRectangle(cornerRadius: 20, style: .continuous))
        }
        .buttonStyle(SpringPressStyle(cornerRadius: 20, feel: open ? .sidebarClosed : .sidebarOpened))
        .frame(maxWidth: .infinity)
        .accessibilityElement(children: .ignore)
        .accessibilityLabel(Text(verbatim: "\(name), \(counted)"))
        .accessibilityValue(l.t(open ? "ios.a11y.expanded" : "ios.a11y.collapsed"))
        .accessibilityAddTraits(.isButton)
        .accessibilityIdentifier("wish-tile-\(kind)")
    }
}

/// One kind of list once its tile is open: who can see it, the number family
/// find the public ones by, the lists or a line saying how to start one, and
/// a new list of that kind.
private struct VisibilityGroup: View {
    let visibility: String
    let lists: [WishlistSummary]
    let model: WishlistsModel
    var creates = true
    @Environment(LanguageSettings.self) private var l

    var body: some View {
        let isPublic = visibility == "public"
        VStack(alignment: .leading, spacing: 10) {
            Text(l.t(isPublic ? "wish.publicGroupNote" : "wish.privateGroupNote"))
                .font(.inter(13))
                .foregroundStyle(Brand.muted)
                .fixedSize(horizontal: false, vertical: true)
            if isPublic { PhoneCard(model: model) }
            if lists.isEmpty {
                Text(l.t(isPublic ? "wish.noPublic" : "wish.noPrivate"))
                    .font(.inter(13))
                    .foregroundStyle(Brand.muted)
                    .fixedSize(horizontal: false, vertical: true)
                    .frame(maxWidth: .infinity, alignment: .leading)
                    .padding(16)
                    .background(RoundedRectangle(cornerRadius: 20, style: .continuous).strokeBorder(Brand.cardLine, style: StrokeStyle(lineWidth: 1, dash: [5, 4])))
            } else {
                ForEach(lists) { list in ListRow(list: list, model: model) }
            }
            if creates { NewListForm(model: model, visibility: visibility) }
        }
        .padding(.top, 2)
    }
}

/// The number a family finds the published lists by: once held, it is drawn
/// with a pencil that changes it and a bin that takes it off after asking —
/// two pictures, on the owner's word, where "Remove number" was words.
private struct PhoneCard: View {
    let model: WishlistsModel
    @State private var typed = ""
    @State private var saving = false
    /// Save pressed over an empty box or a number that is not one: said under
    /// it, where Save greyed out with nothing beside it.
    @State private var tried = false
    /// The pencil was pressed: the form is open on the number held.
    @State private var editing = false
    @Environment(AppModel.self) private var app
    @Environment(LanguageSettings.self) private var l

    /// The web's rule: nothing typed, or not a Kuwaiti mobile number.
    private var problem: String? {
        if typed.trimmingCharacters(in: .whitespaces).isEmpty { return "auth.phoneRequired" }
        return PhoneNumber.normalise(typed) == nil ? "wishlist.phoneInvalid" : nil
    }

    var body: some View {
        VStack(alignment: .leading, spacing: 10) {
            Text(l.t("wish.phoneHeading")).font(.inter(16, .heavy)).foregroundStyle(Brand.navy).accessibilityAddTraits(.isHeader)
            Text(l.t("wish.phoneNote")).font(.inter(13)).foregroundStyle(Brand.muted).fixedSize(horizontal: false, vertical: true)
            if !model.phoneRead {
                if model.phoneUnread {
                    Text(l.t("account.sectionFailed"))
                        .font(.inter(13))
                        .foregroundStyle(Brand.body)
                        .fixedSize(horizontal: false, vertical: true)
                    Button {
                        Task { await model.readPhone() }
                    } label: {
                        Text(l.t("home.refreshCatalog"))
                            .font(.inter(13, .bold))
                            .foregroundStyle(Brand.navy)
                            .underline()
                            .frame(minHeight: 44)
                    }
                    .buttonStyle(.tap)
                    .accessibilityIdentifier("wish-phone-retry")
                } else {
                    ProgressView().tint(Brand.navy).frame(minHeight: 44)
                }
            } else if let current = model.phone, !editing {
                held(current)
            } else {
                LabeledField(
                    label: l.t("wish.phoneLabel"),
                    text: $typed,
                    placeholder: l.t("wish.phonePlaceholder"),
                    problem: tried ? problem.map { l.t($0) } : nil,
                    keyboard: .phonePad,
                    content: .telephoneNumber,
                    leftToRight: true,
                    fieldId: "wish-phone-field"
                )
                HStack(spacing: 10) {
                    Button(l.t("wish.phoneSave")) {
                        tried = true
                        guard problem == nil else { Haptics.refused(); return }
                        save(typed.trimmingCharacters(in: .whitespaces))
                    }
                    .buttonStyle(PrimaryButtonStyle())
                    .disabled(saving)
                    if editing {
                        Button(l.t("common.cancel")) {
                            editing = false
                            tried = false
                        }
                        .buttonStyle(SecondaryButtonStyle())
                        .accessibilityIdentifier("wish-phone-cancel")
                    }
                }
            }
        }
        .frame(maxWidth: .infinity, alignment: .leading)
        .card()
    }

    /// The number held, on a panel of its own, with its two presses.
    private func held(_ current: String) -> some View {
        HStack(spacing: 10) {
            Image(systemName: "phone.fill")
                .font(.system(size: 16, weight: .semibold))
                .foregroundStyle(Brand.success)
                .frame(width: 40, height: 40)
                .background(Circle().fill(Brand.successFill))
                .accessibilityHidden(true)
            Text("\u{2066}\(PhoneNumber.display(current))\u{2069}")
                .font(.inter(16, .bold))
                .foregroundStyle(Brand.ink)
                .frame(maxWidth: .infinity, alignment: .leading)
            round(symbol: "pencil", label: l.t("wish.phoneEdit"), danger: false, id: "wish-phone-edit") {
                typed = PhoneNumber.display(current)
                tried = false
                editing = true
            }
            round(symbol: "trash", label: l.t("wish.phoneClear"), danger: true, id: "wish-phone-remove") {
                Task {
                    guard await RemovalQuestion.ask(l, title: l.t("wish.phoneRemoveAsk"), message: l.t("wish.phoneRemoveBody"), confirm: l.t("wish.phoneClear")) else { return }
                    save(nil)
                }
            }
            .disabled(saving)
        }
        .padding(.vertical, 6)
        .padding(.leading, 8)
        .padding(.trailing, 4)
        .background(RoundedRectangle(cornerRadius: 16, style: .continuous).fill(Brand.well))
    }

    private func round(symbol: String, label: String, danger: Bool, id: String, action: @escaping () -> Void) -> some View {
        Button(action: action) {
            Image(systemName: symbol)
                .font(.system(size: 16, weight: .semibold))
                .foregroundStyle(danger ? Brand.danger : Brand.navy)
                .frame(width: 40, height: 40)
                .background(Circle().fill(danger ? Brand.danger.opacity(0.1) : Brand.surface))
                .overlay(Circle().strokeBorder(danger ? Brand.danger.opacity(0.25) : Brand.line, lineWidth: 1))
                .frame(width: 44, height: 44)
                .contentShape(Rectangle())
        }
        .buttonStyle(.tap)
        .accessibilityLabel(label)
        .accessibilityIdentifier(id)
    }

    private func save(_ value: String?) {
        Task {
            saving = true
            defer { saving = false }
            if await app.attempt(done: value == nil ? "wish.phoneCleared" : "wish.phoneSaved", feel: value == nil ? nil : .on, { try await model.setPhone(value) }) {
                typed = ""
                tried = false
                editing = false
            }
        }
    }
}

/// A list's photos, on the owner's word: the newest four things on it, the
/// fourth counting the rest when there are more, each fitted whole on white.
/// For the eye and the finger alone — the list's name is what VoiceOver
/// meets, and its count says how many.
private struct ListPhotos: View {
    let list: WishlistSummary
    let model: WishlistsModel
    let open: () -> Void
    @Environment(LanguageSettings.self) private var l

    private static let slots = 4

    var body: some View {
        let ids = Array(list.previews.prefix(Self.slots))
        if list.itemCount == 0 || ids.isEmpty {
            HStack(spacing: 12) {
                Image(systemName: "heart")
                    .font(.system(size: 16, weight: .semibold))
                    .foregroundStyle(list.isPublic ? Brand.success : Brand.navy)
                    .frame(width: 40, height: 40)
                    .background(Circle().fill(list.isPublic ? Brand.successFill : Brand.tint))
                    .accessibilityHidden(true)
                Text(l.t("wish.cardEmpty"))
                    .font(.inter(13))
                    .foregroundStyle(Brand.muted)
                    .fixedSize(horizontal: false, vertical: true)
                    .frame(maxWidth: .infinity, alignment: .leading)
            }
            .padding(12)
            .background(RoundedRectangle(cornerRadius: 16, style: .continuous).strokeBorder(Brand.line, style: StrokeStyle(lineWidth: 1, dash: [5, 4])))
        } else {
            let more = list.itemCount - Self.slots
            Button(action: open) {
                HStack(spacing: 8) {
                    ForEach(0..<Self.slots, id: \.self) { index in
                        square(index < ids.count ? ids[index] : nil, more: index == Self.slots - 1 && more > 0 ? more + 1 : nil)
                    }
                }
                // Four squares the width of a phone's card; an iPad's card
                // would make each a third of the screen.
                .frame(maxWidth: 448)
            }
            .buttonStyle(.tap)
            .frame(maxWidth: .infinity, alignment: .leading)
            .accessibilityHidden(true)
            .accessibilityIdentifier("wish-photos-\(list.id)")
        }
    }

    private func square(_ id: String?, more: Int?) -> some View {
        let product = id.flatMap { model.photos[$0] }
        return Color.clear
            .aspectRatio(1, contentMode: .fit)
            .overlay {
                if let product {
                    RemoteImage(reference: product.images.first?.url, label: product.title)
                        .background(Brand.photoFrame)
                } else if id != nil {
                    ZStack {
                        Brand.photo
                        if model.photosAnswered {
                            Image(systemName: "bag").font(.system(size: 16)).foregroundStyle(Brand.muted)
                        }
                    }
                }
            }
            .overlay {
                if let more {
                    ZStack {
                        Brand.deepNavy.opacity(0.7)
                        Text("\u{2066}+\(more)\u{2069}").font(.inter(17, .heavy)).foregroundStyle(.white)
                    }
                }
            }
            .clipShape(RoundedRectangle(cornerRadius: 12, style: .continuous))
            .overlay {
                RoundedRectangle(cornerRadius: 12, style: .continuous)
                    .strokeBorder(Brand.cardLine, style: id == nil ? StrokeStyle(lineWidth: 1, dash: [4, 3]) : StrokeStyle(lineWidth: 1))
            }
            .frame(maxWidth: .infinity)
    }
}

private struct ListRow: View {
    let list: WishlistSummary
    let model: WishlistsModel
    @State private var confirming: Confirm?
    @Environment(AppModel.self) private var app
    @Environment(LanguageSettings.self) private var l

    enum Confirm: Identifiable {
        case unpublish, delete
        var id: Self { self }
    }

    /// The colour of one of the card's presses.
    enum Tone { case navy, green, slate, red }

    var body: some View {
        let link = model.tokens[list.id].map { app.services.configuration.url(path: "/gifts/\($0)") }
        VStack(alignment: .leading, spacing: 12) {
            HStack(alignment: .top) {
                VStack(alignment: .leading, spacing: 2) {
                    Button { app.push(.wishlist(id: list.id)) } label: {
                        Text(list.title).font(.inter(17, .bold)).foregroundStyle(Brand.navy).multilineTextAlignment(.leading)
                    }
                    .buttonStyle(.tap)
                    Text(list.itemCount == 1 ? l.t("wish.itemCountOne") : l.t("wish.itemCount", ["count": "\(list.itemCount)"]))
                        .font(.inter(13))
                        .foregroundStyle(Brand.muted)
                }
                Spacer()
                Label(l.t(list.isPublic ? "wish.public" : "wish.private"), systemImage: list.isPublic ? "gift" : "lock")
                    .font(.inter(12, .bold))
                    .foregroundStyle(list.isPublic ? Brand.success : Brand.muted)
                    .padding(.horizontal, 10)
                    .padding(.vertical, 4)
                    .background(Capsule().fill(list.isPublic ? Brand.successFill : Brand.tint))
            }
            ListPhotos(list: list, model: model) { app.push(.wishlist(id: list.id)) }
            // Who can see the list is said once, over the tile's lists, on the
            // owner's word ("just a summary is enough"); a card says it no more.
            if list.isPublic && model.phoneRead && model.phone == nil {
                Text(l.t("wish.phoneNeeded")).font(.inter(12)).foregroundStyle(Brand.accentInk)
            }
            Divider().overlay(Brand.cardLine)
            HStack(alignment: .top, spacing: 4) {
                action(l.t("wish.open"), symbol: "list.bullet", tone: .navy, id: "wish-open-\(list.id)") { app.push(.wishlist(id: list.id)) }
                if list.isPublic {
                    if let link {
                        ShareLink(item: link, subject: Text(list.title)) {
                            face(l.t("wish.shareLink"), symbol: "square.and.arrow.up", tone: .green)
                        }
                        .simultaneousGesture(TapGesture().onEnded { Haptics.play(.lift) })
                        .frame(maxWidth: .infinity)
                        .accessibilityIdentifier("wish-share-\(list.id)")
                    }
                    action(l.t("wish.unpublish"), symbol: "lock.fill", tone: .slate, id: "wish-unpublish-\(list.id)") { confirming = .unpublish }
                } else {
                    action(l.t("wish.publish"), symbol: "gift", tone: .green, id: "wish-publish-\(list.id)") {
                        Task { await app.attempt { try await model.setVisibility(list, public: true) } }
                    }
                }
                action(l.t("wish.deleteList"), symbol: "trash", tone: .red, id: "wish-delete-\(list.id)") { confirming = .delete }
            }
        }
        .frame(maxWidth: .infinity, alignment: .leading)
        .card()
        .confirmationDialog(title, isPresented: Binding(get: { confirming != nil }, set: { if !$0 { confirming = nil } }), titleVisibility: .visible) {
            switch confirming {
            case .unpublish:
                Button(l.t("wish.unpublishConfirm")) {
                    Task { await app.attempt { try await model.setVisibility(list, public: false) } }
                }
            case .delete:
                Button(l.t("wish.deleteConfirm"), role: .destructive) {
                    Task { await app.attempt(feel: .delete) { try await model.remove(list) } }
                }
            case nil:
                EmptyView()
            }
            Button(l.t("common.cancel"), role: .cancel) {}
        } message: {
            Text(l.t(confirming == .delete ? "wish.deleteBody" : "wish.unpublishBody"))
        }
    }

    private var title: String {
        confirming == .delete ? l.t("wish.deleteWarning", ["name": list.title]) : l.t("wish.unpublishWarning")
    }

    private func action(_ title: String, symbol: String, tone: Tone, id: String, run: @escaping () -> Void) -> some View {
        Button(action: run) { face(title, symbol: symbol, tone: tone) }
            .buttonStyle(.tap)
            .frame(maxWidth: .infinity)
            .accessibilityIdentifier(id)
    }

    private func paint(_ tone: Tone) -> (fill: Color, ink: Color) {
        switch tone {
        case .navy: return (Brand.navyFill, .white)
        case .green: return (Brand.successFill, Brand.success)
        case .slate: return (Brand.tint, Brand.navy)
        case .red: return (Brand.danger.opacity(0.1), Brand.danger)
        }
    }

    /// A round picture over its word, on the owner's word ("make the icons better").
    private func face(_ title: String, symbol: String, tone: Tone) -> some View {
        let colours = paint(tone)
        let fill = colours.fill
        let ink = colours.ink
        return VStack(spacing: 6) {
            Image(systemName: symbol)
                .font(.system(size: 17, weight: .semibold))
                .foregroundStyle(ink)
                .frame(width: 44, height: 44)
                .background(Circle().fill(fill))
                .accessibilityHidden(true)
            Text(title)
                .font(.inter(12, .bold))
                .foregroundStyle(tone == .red ? Brand.danger : Brand.navy)
                .multilineTextAlignment(.center)
                .fixedSize(horizontal: false, vertical: true)
        }
        .frame(maxWidth: .infinity)
        .padding(.vertical, 4)
        .contentShape(Rectangle())
    }
}

private struct NewListForm: View {
    let model: WishlistsModel
    /// Made under its tile, it is that kind at once.
    let visibility: String
    @State private var title = ""
    @State private var creating = false
    /// An empty name is said under its box with the press, the web's rule:
    /// Create was greyed out with nothing beside it.
    @State private var titleMissing = false
    @Environment(AppModel.self) private var app
    @Environment(LanguageSettings.self) private var l

    var body: some View {
        VStack(alignment: .leading, spacing: 10) {
            LabeledField(label: l.t("wish.newListName"), text: $title, placeholder: l.t("wish.newListPlaceholder"),
                         problem: titleMissing ? l.t("wish.newListNameNeeded") : nil)
                .onChange(of: title) { titleMissing = false }
            Button {
                guard !title.trimmingCharacters(in: .whitespaces).isEmpty else { titleMissing = true; Haptics.refused(); return }
                Task {
                    creating = true
                    defer { creating = false }
                    let name = title.trimmingCharacters(in: .whitespacesAndNewlines)
                    if await app.attempt({ try await model.create(name, visibility: visibility) }) { title = "" }
                }
            } label: {
                Label(l.t("wish.create"), systemImage: "plus")
            }
            .buttonStyle(PrimaryButtonStyle())
            .disabled(creating)
        }
        .card()
    }
}

/// One list opened by its owner: what it is shown as, what is on it with a
/// note each, and the saved products to add from — the web's `ListDetail`.
/// Who claimed what is never shown here: that would spoil the surprise.
struct WishlistDetailView: View {
    let listId: Int
    @Environment(AppModel.self) private var app
    @Environment(LanguageSettings.self) private var l

    var body: some View {
        ModelHost(make: { WishlistDetailModel(listId: listId, api: app.services.api, account: app.services.account, language: l.current) }) { model in
            ShopPage(header: false, refresh: { await model.load() }, viewSource: "account") {
                // Who can see this list, under its name: a private list read
                // "Lists to share with family and friends", the section's line.
                AccountSection(title: model.detail.value?.list.title ?? l.t("account.sectionWishlists"), hint: model.detail.value.map { l.t($0.list.visibility == "public" ? "wish.publicNote" : "wish.privateNote") } ?? l.t("account.hint.wishlists")) {
                    LoadStateView(state: model.detail.state, retry: { await model.load() }) { detail in
                        WishlistDetailBody(detail: detail, model: model)
                    }
                }
            }
            .task { await model.load() }
            // An item added or taken off here fills or empties hearts elsewhere.
            .onDisappear { Task { await app.saved.refreshWished() } }
        }
    }
}

@Observable
@MainActor
final class WishlistDetailModel {
    let listId: Int
    let detail: Loader<WishlistDetail>
    private(set) var products: [String: Product] = [:]
    private(set) var savedIds: [String] = []
    /// Set once the products have been read, so "no longer available" is said only after.
    private(set) var settled = false
    /// The list was read and its products were not: never "no longer
    /// available" under every item.
    private(set) var productsUnread = false
    /// Saved could not be read: never "nothing saved yet".
    private(set) var savedUnread = false
    let api: APICalling
    private let account: AccountServicing
    private let language: Language

    init(listId: Int, api: APICalling, account: AccountServicing, language: Language) {
        self.listId = listId
        self.api = api
        self.account = account
        self.language = language
        detail = Loader { try await api.call(API.wishlist, .init(listId: listId)) }
    }

    func load() async {
        await detail.load()
        await readProducts()
    }

    /// Saved and the products on the list and in Saved — each said, with Try
    /// again, when it could not be read.
    func readProducts() async {
        do {
            savedIds = try await account.savedProducts()
            savedUnread = false
        } catch {
            if APIError.from(error) == .cancelled { return }
            savedUnread = true
        }
        let wanted = Array(Set((detail.value?.items.map(\.productId) ?? []) + savedIds)).filter { products[$0] == nil }
        guard !wanted.isEmpty else {
            settled = true
            productsUnread = false
            return
        }
        do {
            let found = try await api.call(API.productsByIds, .init(ids: wanted, locale: language.rawValue))
            for product in found { products[product.id] = product }
            settled = true
            productsUnread = false
        } catch {
            if APIError.from(error) == .cancelled { return }
            productsUnread = true
        }
    }

    func add(_ product: Product) async throws {
        _ = try await api.call(API.addToWishlist, .init(listId: listId, productId: product.id))
        await detail.load()
    }

    func remove(_ item: WishlistDetail.Item) async throws {
        _ = try await api.call(API.removeFromWishlist, .init(listId: listId, itemId: item.id))
        await detail.load()
    }

    /// One item to the shopper's other kind of list (made under `title` if
    /// there is none) or to Saved items; answers where it went.
    func move(_ item: WishlistDetail.Item, to target: String, title: String) async throws -> WishMoveAnswer {
        let answer = try await api.call(API.moveWishItem, .init(listId: listId, itemId: item.id, to: target, title: title))
        await detail.load()
        if target == "saved" { savedIds = (try? await account.savedProducts()) ?? savedIds }
        return answer
    }

    func saveNote(_ item: WishlistDetail.Item, note: String) async throws {
        _ = try await api.call(API.addToWishlist, API.ListItem.noteSaved(listId: listId, productId: item.productId, note: note))
        await detail.load()
    }

    func saveOwnerName(_ name: String) async throws {
        _ = try await api.call(API.updateWishlist, .init(listId: listId, ownerName: name.trimmingCharacters(in: .whitespacesAndNewlines)))
        await detail.load()
    }
}

private struct WishlistDetailBody: View {
    let detail: WishlistDetail
    let model: WishlistDetailModel
    @State private var shownAs = ""
    /// The item the bin asks about — it took an item off at once, on the
    /// owner's report, so it asks first.
    @State private var removing: WishlistDetail.Item?
    @Environment(AppModel.self) private var app
    @Environment(LanguageSettings.self) private var l

    var body: some View {
        let on = app.features.isOn("wishlists")
        let onList = Set(detail.items.map(\.productId))
        VStack(alignment: .leading, spacing: 14) {
            // What visitors see it under, and a note to whoever buys each
            // thing, are a public list's alone, on the owner's word: nobody
            // visits a private list.
            if isPublic {
                VStack(alignment: .leading, spacing: 8) {
                    LabeledField(label: l.t("wish.shownAs"), text: $shownAs, placeholder: l.t("wish.shownAsPlaceholder"), hint: l.t("wish.shownAsNote"))
                    Button(l.t("account.saveChanges")) {
                        Task { await app.attempt(done: "wish.savedToast") { try await model.saveOwnerName(shownAs) } }
                    }
                    .buttonStyle(SecondaryButtonStyle())
                }
                .card()
                .onAppear { shownAs = detail.list.ownerName ?? "" }
                .accessibilityIdentifier("wish-shown-as")
            }

            VStack(alignment: .leading, spacing: 10) {
                if model.productsUnread && !detail.items.isEmpty {
                    retry(id: "wish-items-retry")
                }
                if detail.items.isEmpty {
                    Text(l.t("wish.listEmpty")).font(.inter(14)).foregroundStyle(Brand.muted)
                } else {
                    ForEach(detail.items) { item in itemRow(item, editable: on) }
                }
            }
            .frame(maxWidth: .infinity, alignment: .leading)
            .card()

            if on {
                VStack(alignment: .leading, spacing: 10) {
                    Text(l.t("wish.addFromSaved")).font(.inter(16, .heavy)).foregroundStyle(Brand.navy).accessibilityAddTraits(.isHeader)
                    Text(l.t("wish.addFromSavedNote")).font(.inter(13)).foregroundStyle(Brand.muted).fixedSize(horizontal: false, vertical: true)
                    let saved = model.savedIds.compactMap { model.products[$0] }
                    if model.savedUnread || (model.productsUnread && saved.isEmpty && !model.savedIds.isEmpty) {
                        retry(id: "wish-saved-retry")
                    } else if saved.isEmpty {
                        Text(l.t("wish.nothingSaved")).font(.inter(13)).foregroundStyle(Brand.muted)
                    } else {
                        ForEach(saved) { product in savedRow(product, already: onList.contains(product.id)) }
                    }
                }
                .frame(maxWidth: .infinity, alignment: .leading)
                .card()
            }
        }
        // An item removed or moved fades out and the list closes up, the
        // card of saved products under it with it.
        .animatesRows(detail.items.map(\.id))
        .alert(l.t("wish.removeAsk"), isPresented: Binding(get: { removing != nil }, set: { if !$0 { removing = nil } }), presenting: removing) { item in
            Button(l.t("wish.removeConfirm"), role: .destructive) {
                Task { await app.attempt(done: "wish.removed", feel: .delete) { try await model.remove(item) } }
            }
            Button(l.t("common.cancel"), role: .cancel) {}
        } message: { item in
            Text(l.t("wish.removeAskBody", ["name": displayName(item), "list": detail.list.title]))
        }
    }

    /// What could not be read, and Try again.
    private func retry(id: String) -> some View {
        VStack(alignment: .leading, spacing: 4) {
            Text(l.t("account.sectionFailed"))
                .font(.inter(13))
                .foregroundStyle(Brand.body)
                .fixedSize(horizontal: false, vertical: true)
            Button {
                Task { await model.readProducts() }
            } label: {
                Text(l.t("home.refreshCatalog"))
                    .font(.inter(13, .bold))
                    .foregroundStyle(Brand.navy)
                    .underline()
                    .frame(minHeight: 44)
            }
            .buttonStyle(.tap)
            .accessibilityIdentifier(id)
        }
    }

    private func displayName(_ item: WishlistDetail.Item) -> String {
        model.products[item.productId]?.title ?? item.productId
    }

    /// A public list is one visitors open: only it has a name for them and notes for a buyer.
    private var isPublic: Bool { detail.list.visibility == "public" }

    /// The kind of list this is not — where "Move to …" sends one item.
    private var otherKind: String { isPublic ? "private" : "public" }

    /// One item to the other kind of list or to Saved items, on the owner's
    /// word: the whole list could change kind, and no single item could.
    private func move(_ item: WishlistDetail.Item, to target: String) {
        let title = l.t(target == "public" ? "wish.defaultPublic" : "wish.defaultPrivate")
        Task {
            var answer: WishMoveAnswer?
            await app.attempt(feel: .land) { answer = try await model.move(item, to: target, title: title) }
            guard let answer else { return }
            app.toast(answer.to == "saved" ? l.t("wish.movedToSaved") : l.t("wish.movedTo", ["list": answer.title ?? ""]))
            await app.saved.refreshWished()
            if answer.to == "saved" { await app.saved.refreshSaved() }
        }
    }

    private func moveButton(_ label: String, symbol: String, name: String, action: @escaping () -> Void) -> some View {
        Button(action: action) {
            Label(label, systemImage: symbol)
                .font(.inter(13, .bold))
                .foregroundStyle(Brand.navy)
                .padding(.horizontal, 12)
                .frame(minHeight: 40)
                .liquidGlass(.clear)
        }
        .buttonStyle(.action)
        .accessibilityLabel(Text(verbatim: "\(label): \(name)"))
    }

    private func itemRow(_ item: WishlistDetail.Item, editable: Bool) -> some View {
        let product = model.products[item.productId]
        let name = product?.title ?? (model.settled ? l.t("product.unavailable") : "")
        return VStack(alignment: .leading, spacing: 8) {
            HStack(alignment: .top, spacing: 12) {
                RemoteImage(reference: product?.images.first?.url, label: name)
                    .frame(width: 52, height: 52)
                    .background(Brand.photo)
                    .clipShape(RoundedRectangle(cornerRadius: 12, style: .continuous))
                VStack(alignment: .leading, spacing: 3) {
                    if let product {
                        Button { app.push(.product(handle: product.handle)) } label: {
                            Text(product.title).font(.inter(14, .bold)).foregroundStyle(Brand.navy).multilineTextAlignment(.leading)
                        }
                        .buttonStyle(.tap)
                        Text(product.priceRange.min.formatted(l.current)).font(.inter(13)).foregroundStyle(Brand.ink)
                    } else {
                        Text(name).font(.inter(14, .bold)).foregroundStyle(Brand.muted)
                    }
                    /* Who a gift that has arrived is from, as its giver chose
                       (migration 0092) — never before it arrives. */
                    if let from = item.giftFrom {
                        Label(from.name.map { l.t("wish.giftFrom", ["name": $0]) } ?? l.t("wish.giftFromSomeone"), systemImage: "gift")
                            .font(.inter(12, .bold))
                            .foregroundStyle(Brand.success)
                            .padding(.horizontal, 10)
                            .padding(.vertical, 5)
                            .background(RoundedRectangle(cornerRadius: 10, style: .continuous).fill(Brand.successFill))
                            .fixedSize(horizontal: false, vertical: true)
                            .padding(.top, 3)
                    }
                }
                .frame(maxWidth: .infinity, alignment: .leading)
                IconButton(symbol: "trash", label: l.t("wish.removeItem", ["name": name.isEmpty ? item.productId : name]), role: .destructive) {
                    removing = item
                }
            }
            if editable {
                if isPublic { NoteField(item: item, model: model) }
                FlowLayout(spacing: 8) {
                    let other = otherKind
                    moveButton(l.t(other == "public" ? "wish.moveToPublic" : "wish.moveToPrivate"), symbol: other == "public" ? "gift" : "lock", name: name) {
                        move(item, to: other)
                    }
                    moveButton(l.t("wish.moveToSaved"), symbol: "heart", name: name) {
                        move(item, to: "saved")
                    }
                }
            } else if isPublic, let note = item.note, !note.isEmpty {
                Text(note).font(.inter(13)).foregroundStyle(Brand.body)
            }
            if item.id != detail.items.last?.id { Divider() }
        }
    }

    private func savedRow(_ product: Product, already: Bool) -> some View {
        HStack(spacing: 12) {
            RemoteImage(reference: product.images.first?.url, label: product.title)
                .frame(width: 44, height: 44)
                .background(Brand.photo)
                .clipShape(RoundedRectangle(cornerRadius: 10, style: .continuous))
            Text(product.title).font(.inter(14)).foregroundStyle(Brand.ink).frame(maxWidth: .infinity, alignment: .leading)
            Button {
                Task {
                    await app.attempt(feel: .attach) { try await model.add(product) }
                }
            } label: {
                Label(l.t(already ? "wish.onList" : "wish.add"), systemImage: already ? "checkmark" : "plus")
                    .font(.inter(13, .bold))
                    .foregroundStyle(already ? Brand.success : Brand.navy)
                    .padding(.horizontal, 12)
                    .frame(minHeight: 40)
                    .background(Capsule().fill(already ? Brand.successFill : Brand.tint))
            }
            .buttonStyle(.action)
            .disabled(already)
            .accessibilityLabel(already ? l.t("wish.onList") : "\(l.t("wish.add")): \(product.title)")
        }
    }
}

/// A note on one item for whoever buys it ("Size M please"), saved when the
/// shopper is done typing.
private struct NoteField: View {
    let item: WishlistDetail.Item
    let model: WishlistDetailModel
    @State private var note = ""
    @FocusState private var focused: Bool
    @Environment(AppModel.self) private var app
    @Environment(LanguageSettings.self) private var l

    var body: some View {
        VStack(alignment: .leading, spacing: 4) {
            Text(l.t("wish.noteLabel")).font(.inter(12, .semibold)).foregroundStyle(Brand.muted)
            TextField(l.t("wish.notePlaceholder"), text: $note)
                .accessibilityIdentifier("wish-note-field")
                .font(.inter(14))
                .focused($focused)
                .submitLabel(.done)
                .padding(.horizontal, 12)
                .frame(minHeight: 44)
                .background(RoundedRectangle(cornerRadius: 10, style: .continuous).fill(Brand.surface))
                .overlay(RoundedRectangle(cornerRadius: 10, style: .continuous).strokeBorder(Brand.line, lineWidth: 1))
                .onSubmit(commit)
                .onChange(of: focused) { _, now in if !now { commit() } }
        }
        .onAppear { note = item.note ?? "" }
    }

    private func commit() {
        guard note.trimmingCharacters(in: .whitespacesAndNewlines) != (item.note ?? "") else { return }
        Task { await app.attempt(done: "wish.savedToast") { try await model.saveNote(item, note: note) } }
    }
}
