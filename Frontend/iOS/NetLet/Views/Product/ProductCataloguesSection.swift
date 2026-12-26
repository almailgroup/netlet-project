import QuickLook
import SwiftUI

/// A product's catalogues, under the product on its page — the web's
/// `ProductCatalogues`, on the owner's word ("add Product catalogue for
/// products. That shows below the product"): the first shown open, its pages
/// to swipe through (`CatalogueReader`, on the owner's word: "should show
/// automatically … opened and shown to the user"), a row of the others to
/// choose from when there are several, then its title in the page's
/// language, or its file's name, its size, View and Download. Nothing at all
/// for a product with none.
///
/// View opens the file in Quick Look; Download hands it to the share sheet,
/// where Save to Files is. Either way the file is fetched first — whole, or
/// part by part when it is too large for one answer (`downloadCatalogue`).
struct ProductCataloguesSection: View {
    let productId: String
    // A VStack, not a Group: a `.task` on a Group with nothing in it never runs.
    @State private var cards: [CatalogueCard] = []
    @State private var chosenId: Int?
    @Environment(AppModel.self) private var app
    @Environment(LanguageSettings.self) private var l

    var body: some View {
        VStack(alignment: .leading, spacing: 0) {
            if let chosen = cards.first(where: { $0.id == chosenId }) ?? cards.first {
                VStack(alignment: .leading, spacing: 12) {
                    Text(l.t("catalogue.heading")).shelfTitle()
                    if cards.count > 1 { choices(chosen) }
                    CatalogueReader(card: chosen)
                    CatalogueCardView(card: chosen)
                }
                .padding(.top, 40)
            }
        }
        .task(id: productId) {
            cards = (try? await app.services.api.call(API.cataloguesForProduct, .init(productId: productId))) ?? []
        }
    }

    /// The product's other catalogues as chips: a press shows that one open.
    private func choices(_ chosen: CatalogueCard) -> some View {
        StartingRow(first: cards.first.map { "catalogue-\($0.id)" }, ids: cards.map { "catalogue-\($0.id)" }) {
            GlassGroup {
                HStack(spacing: 8) {
                    ForEach(cards) { card in
                        let on = card.id == chosen.id
                        Button { chosenId = card.id } label: {
                            Label(card.name(l.current), systemImage: "doc.text")
                                .lineLimit(1)
                                .font(.inter(14, .semibold))
                                .foregroundStyle(on ? Color.white : Brand.navy)
                                .padding(.horizontal, 16)
                                .frame(minHeight: 40)
                                .glassChip(chosen: on)
                        }
                        .buttonStyle(.tap)
                        .accessibilityAddTraits(on ? .isSelected : [])
                        .id("catalogue-\(card.id)")
                    }
                }
                .padding(.vertical, 2)
            }
        }
        .glassRow()
        .accessibilityElement(children: .contain)
        .accessibilityLabel(l.t("catalogue.choose"))
    }
}

/// A catalogue open on the product's page: its pages, one at a time, to swipe
/// through or step with the arrows under them, the page's number between, and
/// a press on a page opening the whole file in Quick Look, where it zooms. The
/// file is the one View and Download fetch (`downloadCatalogue`), read by
/// PDFKit (`CatalogueDocument`); only the page showing and its neighbours are
/// drawn, so a long brochure never holds every page in memory. Paper is white
/// in dark mode too, as the invoice is.
struct CatalogueReader: View {
    let card: CatalogueCard
    @State private var document: CatalogueDocument?
    @State private var file: URL?
    @State private var failed = false
    @State private var page = 0
    /// A page's height over its width: A4's until the first page says otherwise.
    @State private var ratio: CGFloat = 1.414
    @State private var attempt = 0
    @State private var preview: URL?
    @Environment(AppModel.self) private var app
    @Environment(LanguageSettings.self) private var l
    @Environment(\.accessibilityReduceMotion) private var still

    var body: some View {
        VStack(spacing: 10) {
            stage
                .aspectRatio(1 / ratio, contentMode: .fit)
                .frame(maxWidth: 520)
                .frame(maxWidth: .infinity)
            if let document, document.count > 1 {
                pager(document.count)
            }
        }
        .padding(12)
        .background(RoundedRectangle(cornerRadius: 20, style: .continuous).fill(Brand.well))
        .quickLookPreview($preview)
        .task(id: "\(card.id)-\(attempt)") { await open() }
    }

    @ViewBuilder private var stage: some View {
        if let document {
            TabView(selection: $page) {
                ForEach(0..<document.count, id: \.self) { index in
                    CataloguePagePicture(document: document, index: index, near: abs(index - page) <= 1)
                        .contentShape(Rectangle())
                        .onTapGesture { preview = file }
                        .accessibilityElement()
                        .accessibilityLabel(l.t("catalogue.pagePicture", ["name": card.name(l.current), "page": "\(index + 1)", "total": "\(document.count)"]))
                        .accessibilityAddTraits([.isImage, .isButton])
                        .accessibilityIdentifier("catalogue-page-\(index + 1)")
                        .tag(index)
                }
            }
            .tabViewStyle(.page(indexDisplayMode: .never))
            .turnsFelt(page)
        } else if failed {
            VStack(spacing: 12) {
                Image(systemName: "doc.badge.ellipsis")
                    .font(.system(size: 30, weight: .semibold))
                    .foregroundStyle(Brand.muted)
                    .accessibilityHidden(true)
                Text(l.t("catalogue.showFailed"))
                    .font(.inter(14, .semibold))
                    .foregroundStyle(Brand.deepNavy)
                    .multilineTextAlignment(.center)
                    .fixedSize(horizontal: false, vertical: true)
                Button(l.t("admin.retry")) { attempt += 1 }
                    .buttonStyle(SecondaryButtonStyle())
                    .environment(\.colorScheme, .light)
            }
            .padding(20)
            .frame(maxWidth: .infinity, maxHeight: .infinity)
            .background(RoundedRectangle(cornerRadius: 10, style: .continuous).fill(Color.white))
        } else {
            VStack(spacing: 10) {
                ProgressView().tint(Brand.deepNavy)
                Text(l.t("catalogue.opening"))
                    .font(.inter(13, .semibold))
                    .foregroundStyle(Brand.deepNavy.opacity(0.7))
            }
            .frame(maxWidth: .infinity, maxHeight: .infinity)
            .background(RoundedRectangle(cornerRadius: 10, style: .continuous).fill(Color.white))
            .accessibilityElement(children: .combine)
        }
    }

    private func pager(_ total: Int) -> some View {
        HStack(spacing: 14) {
            arrow("chevron.backward", l.t("catalogue.previousPage"), enabled: page > 0) { step(-1, total) }
            Text(l.t("catalogue.pageOf", ["page": "\(page + 1)", "total": "\(total)"]))
                .font(.inter(14, .semibold))
                .monospacedDigit()
                .foregroundStyle(Brand.navy)
                .frame(minWidth: 110)
                .accessibilityIdentifier("catalogue-page-number")
            arrow("chevron.forward", l.t("catalogue.nextPage"), enabled: page < total - 1) { step(1, total) }
        }
        .frame(maxWidth: .infinity)
    }

    private func arrow(_ symbol: String, _ name: String, enabled: Bool, _ action: @escaping () -> Void) -> some View {
        Button(action: action) {
            Image(systemName: symbol)
                .font(.system(size: 16, weight: .semibold))
                .foregroundStyle(Brand.navy.opacity(enabled ? 1 : 0.35))
                .frame(width: 44, height: 44)
                .liquidGlass(.clear, in: Circle(), enabled: enabled)
        }
        .buttonStyle(.tap).pressFeels(nil)
        .disabled(!enabled)
        .accessibilityLabel(name)
    }

    private func step(_ by: Int, _ total: Int) {
        let to = min(max(0, page + by), total - 1)
        if still { page = to } else { withAnimation(.snappy(duration: 0.3)) { page = to } }
    }

    /// The file fetched and opened; another catalogue chosen starts again,
    /// keeping the last page's shape while it opens, so nothing under it moves.
    private func open() async {
        document = nil
        failed = false
        page = 0
        do {
            let url = try await app.services.seller.downloadCatalogue(id: card.id, sizeBytes: card.sizeBytes, fileName: card.fileName)
            let opened = await Task.detached(priority: .userInitiated) { CatalogueDocument(url: url) }.value
            guard !Task.isCancelled else { return }
            guard let opened else {
                failed = true
                return
            }
            file = url
            ratio = opened.ratio(0)
            document = opened
        } catch {
            if !Task.isCancelled { failed = true }
        }
    }
}

/// One page of a catalogue, drawn at the width it is shown at while it is the
/// page showing or next to it, and let go otherwise.
private struct CataloguePagePicture: View {
    let document: CatalogueDocument
    let index: Int
    let near: Bool
    @State private var picture: UIImage?
    @Environment(\.displayScale) private var scale

    var body: some View {
        GeometryReader { box in
            ZStack {
                if let picture {
                    Image(uiImage: picture)
                        .resizable()
                        .scaledToFit()
                        .background(Color.white)
                        .clipShape(RoundedRectangle(cornerRadius: 8, style: .continuous))
                        .overlay(RoundedRectangle(cornerRadius: 8, style: .continuous).stroke(Brand.cardLine, lineWidth: 1))
                } else {
                    RoundedRectangle(cornerRadius: 8, style: .continuous)
                        .fill(Color.white)
                        .overlay(ProgressView().tint(Brand.deepNavy))
                }
            }
            .frame(width: box.size.width, height: box.size.height)
            .task(id: "\(Int(box.size.width))-\(near)") {
                guard near else {
                    picture = nil
                    return
                }
                guard box.size.width > 1 else { return }
                picture = await document.picture(index, width: box.size.width * min(scale, 2))
            }
        }
    }
}

/// One catalogue: what it is, how big, and the two ways to have it.
struct CatalogueCardView: View {
    let card: CatalogueCard
    @Environment(LanguageSettings.self) private var l

    var body: some View {
        VStack(alignment: .leading, spacing: 12) {
            CatalogueIdentity(card: card)
            CatalogueActions(card: card)
        }
        .card(padding: 14)
    }
}

/// The file's icon, its name and "PDF, 2.4 MB".
struct CatalogueIdentity: View {
    let card: CatalogueCard
    var detail: String?
    @Environment(LanguageSettings.self) private var l

    var body: some View {
        HStack(alignment: .top, spacing: 12) {
            Image(systemName: "doc.text")
                .font(.system(size: 20, weight: .semibold))
                .foregroundStyle(Brand.navy)
                .frame(width: 46, height: 46)
                .background(RoundedRectangle(cornerRadius: 12, style: .continuous).fill(Brand.tint))
                .accessibilityHidden(true)
            VStack(alignment: .leading, spacing: 3) {
                Text(card.name(l.current))
                    .font(.inter(15, .bold))
                    .foregroundStyle(Brand.navy)
                    .lineLimit(2)
                    .fixedSize(horizontal: false, vertical: true)
                // The size isolated: on the Arabic page the Latin "PDF" would
                // pull its number into its own run and the line read backwards.
                Text(detail ?? l.t("catalogue.fileKind", ["size": OrderWording.isolated(DocumentWords.size(card.sizeBytes, l))]))
                    .font(.inter(12))
                    .foregroundStyle(Brand.muted)
                    .fixedSize(horizontal: false, vertical: true)
            }
            Spacer(minLength: 0)
        }
    }
}

/// View (Quick Look) and Download (the share sheet), each fetching the file first.
struct CatalogueActions: View {
    let card: CatalogueCard
    @State private var fetching: Kind?
    @State private var preview: URL?
    @State private var sharing: SharedFile?
    @Environment(AppModel.self) private var app
    @Environment(LanguageSettings.self) private var l

    enum Kind { case view, download }

    var body: some View {
        HStack(spacing: 8) {
            Button {
                Task { await fetch(.view) }
            } label: {
                label(.view, icon: "eye", text: l.t("catalogue.view"))
            }
            .buttonStyle(CatalogueButtonStyle(navy: true))
            .accessibilityLabel(l.t("catalogue.viewName", ["name": card.name(l.current)]))
            Button {
                Task { await fetch(.download) }
            } label: {
                label(.download, icon: "arrow.down.circle", text: l.t("catalogue.download"))
            }
            .buttonStyle(CatalogueButtonStyle(navy: false))
            .accessibilityLabel(l.t("catalogue.downloadName", ["name": card.name(l.current)]))
        }
        .disabled(fetching != nil)
        .quickLookPreview($preview)
        .sheet(item: $sharing) { file in
            ActivitySheet(items: [file.url]).languageDirection()
        }
    }

    private func label(_ kind: Kind, icon: String, text: String) -> some View {
        HStack(spacing: 6) {
            if fetching == kind {
                ProgressView().tint(kind == .view ? .white : Brand.navy)
            } else {
                Image(systemName: icon)
            }
            Text(text).lineLimit(1)
        }
    }

    private func fetch(_ kind: Kind) async {
        fetching = kind
        defer { fetching = nil }
        var file: URL?
        guard await app.attempt(feel: .lift, fallback: "catalogue.openFailed", {
            file = try await app.services.seller.downloadCatalogue(id: card.id, sizeBytes: card.sizeBytes, fileName: card.fileName)
        }), let file else { return }
        if kind == .view { preview = file } else { sharing = SharedFile(url: file) }
    }
}

/// A catalogue's two buttons: navy glass for View, clear glass for Download,
/// a thumb's height, the words never broken.
struct CatalogueButtonStyle: PrimitiveButtonStyle {
    let navy: Bool

    func makeBody(configuration: Configuration) -> some View {
        FeltButton(configuration: configuration, haptic: .tap, look: CatalogueButtonLook(navy: navy))
    }
}

struct CatalogueButtonLook: ButtonStyle {
    let navy: Bool
    @Environment(\.isEnabled) private var isEnabled

    func makeBody(configuration: Configuration) -> some View {
        configuration.label
            .font(.inter(14, .semibold))
            .foregroundStyle(navy ? Color.white : Brand.navy.opacity(isEnabled ? 1 : 0.45))
            .frame(maxWidth: .infinity, minHeight: 44)
            .padding(.horizontal, 12)
            .liquidGlass(navy ? .navy : .clear, enabled: isEnabled, pressed: configuration.isPressed)
    }
}
