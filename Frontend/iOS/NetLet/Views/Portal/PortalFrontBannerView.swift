import PhotosUI
import SwiftUI
import UIKit

extension API {
    /// The whole list, in the order it plays; an empty one gives the tile back to NetLet's own pictures.
    struct FrontBannerSet: Encodable, Sendable {
        let banners: [FrontBanner]
    }

    static let setFrontBanners = Procedure<FrontBannerSet, [FrontBanner]>(mutation: "homeBanner.set")
}

/// Home banner — the web's `/admin/home-banner` (`Shared/commerce/homeBanner.ts`),
/// on the owner's word ("remove the All departments text from the banner …
/// instead let the admin upload images or an image, customized banner"): the
/// pictures in the big tile at the top of the home page, up to
/// `FrontBannerRules.max`, in the order they play. Each is chosen from the
/// phone's photos and cut to 16:10 on the phone before it is sent, shown as
/// the tile will show it, with where it opens and what it is called in each
/// language, moved up and down, and removed after a question. Nothing reaches
/// the home page until Save, which sends the whole list; the problems are said
/// under their boxes once Save is pressed, as the server would refuse them.
/// With none, the tile shows NetLet's own pictures.
struct PortalFrontBannerView: View {
    /// One picture as the form holds it: the boxes as typed.
    private struct Row: Identifiable, Equatable {
        let id = UUID()
        var picture: String
        var link: String
        var nameEn: String
        var nameAr: String

        init(_ banner: FrontBanner) {
            picture = banner.picture
            link = banner.link ?? ""
            nameEn = banner.nameEn ?? ""
            nameAr = banner.nameAr ?? ""
        }
    }

    @State private var rows: [Row]?
    @State private var failed: APIError?
    @State private var tried = false
    @State private var changed = false
    @State private var uploading = false
    @State private var saving = false
    @State private var picked: [PhotosPickerItem] = []
    @Environment(AppModel.self) private var app
    @Environment(LanguageSettings.self) private var l

    private let rules = FrontBannerRules.shared

    var body: some View {
        PortalScreen(title: l.t("homeBanner.title"), intro: l.t("homeBanner.intro"), refresh: { await load() }) {
            if let rows {
                PortalNotice(text: l.t("homeBanner.shapeNote"))
                PortalCard {
                    HStack(alignment: .center, spacing: 10) {
                        Text(l.t("homeBanner.count", ["count": "\(rows.count)", "max": "\(rules.max)"]))
                            .font(.inter(16, .bold))
                            .foregroundStyle(Brand.navy)
                            .accessibilityAddTraits(.isHeader)
                        Spacer(minLength: 8)
                        PhotosPicker(selection: $picked, maxSelectionCount: max(1, rules.max - rows.count), matching: .images) {
                            if uploading {
                                Label(l.t("homeBanner.uploading"), systemImage: "hourglass")
                            } else {
                                Label(l.t("homeBanner.add"), systemImage: "photo.badge.plus")
                            }
                        }
                        .buttonStyle(PortalSmallButtonStyle())
                        .disabled(uploading || rows.count >= rules.max)
                        .accessibilityIdentifier("home-banner-add")
                    }
                    if rows.isEmpty {
                        Text(l.t("homeBanner.empty"))
                            .font(.inter(14))
                            .foregroundStyle(Brand.muted)
                            .fixedSize(horizontal: false, vertical: true)
                    } else {
                        ForEach(Array(rows.enumerated()), id: \.element.id) { at, row in
                            if at > 0 { Divider() }
                            entry(at: at, row: row, count: rows.count)
                        }
                    }
                    if tried, rows.count > rules.max {
                        Text(l.t("homeBanner.tooMany")).font(.inter(13, .semibold)).foregroundStyle(Brand.danger)
                    }
                }
                VStack(alignment: .trailing, spacing: 8) {
                    if changed {
                        Text(l.t("homeBanner.unsaved")).font(.inter(13)).foregroundStyle(Brand.muted)
                    }
                    Button {
                        Task { await save() }
                    } label: {
                        if saving { ProgressView().tint(.white) } else { Text(l.t("homeBanner.save")) }
                    }
                    .buttonStyle(PortalSmallButtonStyle(kind: .primary))
                    .disabled(saving || uploading)
                    .accessibilityIdentifier("home-banner-save")
                }
                .frame(maxWidth: .infinity, alignment: .trailing)
            } else if let failed {
                ErrorStateView(error: failed) { await load() }
            } else {
                ProgressView().tint(Brand.navy).frame(maxWidth: .infinity, minHeight: 120)
            }
        }
        .task { await load() }
        .onChange(of: picked) {
            guard !picked.isEmpty else { return }
            let chosen = picked
            picked = []
            Task { await add(chosen) }
        }
    }

    private func entry(at: Int, row: Row, count: Int) -> some View {
        let item = l.t("homeBanner.item", ["n": "\(at + 1)"])
        return VStack(alignment: .leading, spacing: 10) {
            Text(item).font(.inter(13, .semibold)).foregroundStyle(Brand.navy)
            // As the tile shows it: 16:10, filled.
            Color.clear
                .aspectRatio(rules.aspect, contentMode: .fit)
                .overlay { RemoteImage(reference: row.picture) }
                .background(Brand.deepNavy)
                .clipShape(RoundedRectangle(cornerRadius: 12, style: .continuous))
                .contentShape(RoundedRectangle(cornerRadius: 12, style: .continuous))
                .accessibilityHidden(true)
            FlowLayout(spacing: 8) {
                Button {
                    move(at, by: -1)
                } label: {
                    Label(l.t("homeBanner.moveUp"), systemImage: "arrow.up")
                }
                .buttonStyle(PortalSmallButtonStyle())
                .disabled(at == 0)
                .accessibilityLabel("\(l.t("homeBanner.moveUp")): \(item)")
                Button {
                    move(at, by: 1)
                } label: {
                    Label(l.t("homeBanner.moveDown"), systemImage: "arrow.down")
                }
                .buttonStyle(PortalSmallButtonStyle())
                .disabled(at == count - 1)
                .accessibilityLabel("\(l.t("homeBanner.moveDown")): \(item)")
                Button {
                    Task { await remove(row) }
                } label: {
                    Label(l.t("homeBanner.remove"), systemImage: "trash")
                }
                .buttonStyle(PortalSmallButtonStyle(kind: .danger))
                .accessibilityLabel("\(l.t("homeBanner.remove")): \(item)")
            }
            LabeledField(label: l.t("homeBanner.link"), text: binding(row.id, \.link), placeholder: rules.defaultLink,
                         hint: l.t("homeBanner.linkHint"), problem: tried ? linkProblem(row).map { l.t($0) } : nil,
                         keyboard: .URL, leftToRight: true, limit: rules.linkMax)
            LabeledField(label: l.t("homeBanner.nameEn"), text: binding(row.id, \.nameEn), hint: l.t("homeBanner.nameHint"),
                         problem: tried ? rules.nameProblem(rules.cleanName(row.nameEn)).map { l.t($0) } : nil,
                         leftToRight: true, limit: rules.nameMax)
            LabeledField(label: l.t("homeBanner.nameAr"), text: binding(row.id, \.nameAr), hint: l.t("homeBanner.nameHint"),
                         problem: tried ? rules.nameProblem(rules.cleanName(row.nameAr)).map { l.t($0) } : nil,
                         limit: rules.nameMax)
                .environment(\.layoutDirection, .rightToLeft)
        }
        .padding(.vertical, 4)
    }

    private func linkProblem(_ row: Row) -> String? {
        rules.linkProblem(rules.cleanLink(row.link))
    }

    private func binding(_ id: UUID, _ field: WritableKeyPath<Row, String>) -> Binding<String> {
        Binding(
            get: { rows?.first(where: { $0.id == id })?[keyPath: field] ?? "" },
            set: { value in
                guard let at = rows?.firstIndex(where: { $0.id == id }) else { return }
                rows?[at][keyPath: field] = value
                changed = true
            }
        )
    }

    private func load() async {
        do {
            rows = try await app.services.api.call(API.frontBanners).map(Row.init)
            failed = nil
            changed = false
            tried = false
        } catch {
            failed = APIError.from(error)
        }
    }

    private func move(_ at: Int, by: Int) {
        guard var list = rows, list.indices.contains(at), list.indices.contains(at + by) else { return }
        list.swapAt(at, at + by)
        rows = list
        changed = true
    }

    private func remove(_ row: Row) async {
        // Asks first, on the owner's word.
        guard await RemovalQuestion.ask(l, title: l.t("homeBanner.removeTitle"), message: l.t("homeBanner.removeBody"), confirm: l.t("homeBanner.remove")) else { return }
        rows?.removeAll { $0.id == row.id }
        changed = true
    }

    /// Each picture cut to the tile's shape on the phone — the largest 16:10
    /// box it holds, centred, as the web's `prepareHomeBanner` — and uploaded.
    private func add(_ items: [PhotosPickerItem]) async {
        uploading = true
        defer { uploading = false }
        for item in items {
            guard (rows?.count ?? 0) < rules.max else { break }
            guard let data = try? await item.loadTransferable(type: Data.self), let image = UIImage(data: data) else {
                app.toast(l.t("media.notAnImage"))
                continue
            }
            guard let jpeg = cut(image) else {
                app.toast(l.t("homeBanner.tooSmall"))
                continue
            }
            do {
                let uploaded = try await app.services.seller.upload(jpeg: jpeg)
                rows?.append(Row(FrontBanner(picture: uploaded.url)))
                changed = true
            } catch {
                let key = APIError.from(error).messageKey(knownKey: Phrasebook.shared.has)
                app.toast(l.t(key == "error.serverProblem" ? "media.failed" : key))
            }
        }
    }

    /// The 16:10 box, at most `maxWidth` wide; nil when narrower than `minWidth`.
    private func cut(_ image: UIImage) -> Data? {
        let aspect = rules.aspect
        let pixels = CGSize(width: image.size.width * image.scale, height: image.size.height * image.scale)
        guard pixels.width > 0, pixels.height > 0 else { return nil }
        let wide = pixels.width / pixels.height >= aspect
        let crop = CGSize(width: wide ? pixels.height * aspect : pixels.width, height: wide ? pixels.height : pixels.width / aspect)
        let width = min(crop.width, CGFloat(rules.maxWidth)).rounded()
        guard width >= CGFloat(rules.minWidth) else { return nil }
        let target = CGSize(width: width, height: (width / aspect).rounded())
        let format = UIGraphicsImageRendererFormat()
        format.scale = 1
        format.opaque = true
        let drawn = UIGraphicsImageRenderer(size: target, format: format).image { _ in
            let scale = target.width / crop.width
            let origin = CGPoint(x: -(pixels.width - crop.width) / 2 * scale, y: -(pixels.height - crop.height) / 2 * scale)
            image.draw(in: CGRect(origin: origin, size: CGSize(width: pixels.width * scale, height: pixels.height * scale)))
        }
        return drawn.jpegData(compressionQuality: 0.86)
    }

    private func save() async {
        guard let rows else { return }
        tried = true
        let bad = rows.count > rules.max || rows.contains { row in
            linkProblem(row) != nil
                || rules.nameProblem(rules.cleanName(row.nameEn)) != nil
                || rules.nameProblem(rules.cleanName(row.nameAr)) != nil
        }
        guard !bad, !saving else { return }
        saving = true
        defer { saving = false }
        let banners = rows.map { row in
            FrontBanner(picture: row.picture, link: rules.cleanLink(row.link), nameEn: rules.cleanName(row.nameEn), nameAr: rules.cleanName(row.nameAr))
        }
        var saved: [FrontBanner]?
        guard await app.attempt(fallback: "admin.saveFailed", { saved = try await app.services.api.call(API.setFrontBanners, .init(banners: banners)) }) else { return }
        self.rows = saved?.map(Row.init) ?? self.rows
        tried = false
        changed = false
        app.toast(l.t("homeBanner.saved"))
        // The home page draws the new list the next time it reads its shelves.
        await app.shelf.load(language: l.current, force: true)
    }
}
