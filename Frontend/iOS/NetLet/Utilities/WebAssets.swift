import SwiftUI
import UIKit

/// The web's own pictures, carried in the app: the logo, each department's
/// art, each subcategory's own picture, NetLet's street and the home page's
/// slides.
///
/// `pnpm ios:resources` copies them byte for byte from `Frontend/Web` into
/// `Resources/Web/` and writes `assets.json` saying which file is which and
/// the slides' order — the street first, then `assets/hero/` by name, the
/// web's `heroSlides` — so a picture changed on the web is changed here by
/// running the script, and `exportShared.test.ts` fails until it has been.
/// The files are WebP and PNG, which the system decodes itself.
enum WebAssets {
    struct Manifest: Decodable {
        let logo: String
        let footerLogo: String
        /// The two again with the orange made green, for NetLet Groceries.
        let groceriesLogo: String
        let groceriesLogoWhite: String
        let heroSlides: [String]
        let departments: [String: String]
        /// Each subcategory's own picture, by `department/slug`.
        let subcategories: [String: String]

        static let empty = Manifest(logo: "", footerLogo: "", groceriesLogo: "", groceriesLogoWhite: "", heroSlides: [], departments: [:], subcategories: [:])
    }

    static let manifest: Manifest = (try? JSONDecoder().decode(Manifest.self, from: Bundle.main.resource("assets", "json"))) ?? .empty

    private static let cache = NSCache<NSString, UIImage>()

    /// A bundled picture by its file name, decoded once and kept.
    static func image(_ name: String) -> UIImage? {
        guard !name.isEmpty else { return nil }
        if let cached = cache.object(forKey: name as NSString) { return cached }
        let ext = (name as NSString).pathExtension
        let base = (name as NSString).deletingPathExtension
        guard let path = Bundle.main.path(forResource: base, ofType: ext), let image = UIImage(contentsOfFile: path) else { return nil }
        cache.setObject(image, forKey: name as NSString)
        return image
    }

    /// The names whose pixels are already decoded (`prepare`).
    private static let decoded = NSCache<NSString, NSNumber>()

    /// Decodes a bundled picture off the main thread and keeps it, so drawing
    /// it for the first time costs nothing. `image` only opens the file: its
    /// pixels are decoded when it is first drawn, on the main thread — and
    /// for the home page's pictures, each some 1,600 points wide and coming in
    /// one after another every three seconds, that was a pause in the middle
    /// of whatever the page was doing, a scroll included, five times in the
    /// first quarter of a minute.
    static func prepare(_ name: String) async {
        let key = name as NSString
        guard decoded.object(forKey: key) == nil, let opened = image(name) else { return }
        if let ready = await opened.byPreparingForDisplay() {
            cache.setObject(ready, forKey: key)
        }
        decoded.setObject(1, forKey: key)
    }

    static var logo: UIImage? { image(manifest.logo) }
    static var footerLogo: UIImage? { image(manifest.footerLogo) }
    /// The logo for a header drawn in `scheme`: the navy letters on a light
    /// page, the footer's white ones on a dark page, where navy on the dark
    /// ground all but vanished. The orange roof is the same in both files.
    /// In NetLet Groceries the roof is green, on the owner's word ("it should
    /// change its logo's orange color to green").
    static func headerLogo(_ scheme: ColorScheme, groceries: Bool = false) -> UIImage? {
        if groceries { return image(scheme == .dark ? manifest.groceriesLogoWhite : manifest.groceriesLogo) }
        return scheme == .dark ? footerLogo : logo
    }
    /// NetLet's own street — the first of the home page's slides, and the
    /// band at the top of signing in, as on the web.
    static var street: UIImage? { manifest.heroSlides.first.flatMap(image) }

    /// A department's art by its slug, "all" for every department.
    static func department(_ slug: String) -> UIImage? {
        manifest.departments[slug].flatMap(image)
    }

    /// A subcategory's own picture — the file that comes with the shop, which
    /// the owner sent for every one (`subcategoryArtPath` on the web): square,
    /// on white, its objects centred at one margin. A picture kept from the
    /// portal stands in its place.
    static func subcategory(_ department: String, _ slug: String) -> UIImage? {
        manifest.subcategories["\(department)/\(slug)"].flatMap(image)
    }

    /// A department's art as its file's own bytes (WebP) — the style a
    /// subcategory's picture is drawn to match (`PortalSubcategoryPicturesView`).
    static func departmentFile(_ slug: String) -> Data? {
        guard let name = manifest.departments[slug] else { return nil }
        let ext = (name as NSString).pathExtension
        let base = (name as NSString).deletingPathExtension
        guard let path = Bundle.main.path(forResource: base, ofType: ext) else { return nil }
        return FileManager.default.contents(atPath: path)
    }

    /// A `#rrggbb` the shared files carry — a department's tint, a filter's dot — as a colour, or nil.
    static func colour(_ hex: String?) -> Color? {
        guard let hex, hex.count == 7, hex.hasPrefix("#"), let value = UInt32(hex.dropFirst(), radix: 16) else { return nil }
        return Color(red: Double((value >> 16) & 0xff) / 255, green: Double((value >> 8) & 0xff) / 255, blue: Double(value & 0xff) / 255)
    }
}

/// A bundled picture, or nothing at all when the file is missing — a gap is
/// quieter than a broken image.
struct BundledImage: View {
    let image: UIImage?
    var contentMode: ContentMode = .fit

    var body: some View {
        if let image {
            Image(uiImage: image)
                .resizable()
                .aspectRatio(contentMode: contentMode)
        } else {
            Color.clear
        }
    }
}

/// A department's picture wherever a department is drawn large — the home
/// page's row, the Categories tiles, the search's departments and the
/// portal's picture desk: its own art (`WebAssets.department`), or, for a
/// department added before its pictures arrived (`Department.art`), its
/// symbol in navy on its own tint, a rounded square in the middle of the same
/// frame — the web's `DepartmentArt`. "all" always has its art.
struct DepartmentArt: View {
    let slug: String

    var body: some View {
        if let image = WebAssets.department(slug) {
            Image(uiImage: image)
                .resizable()
                .aspectRatio(contentMode: .fit)
        } else if let department = ReferenceData.shared.department(slug: slug) {
            GeometryReader { box in
                let side = min(box.size.width, box.size.height) * 0.82
                RoundedRectangle(cornerRadius: side * 0.26, style: .continuous)
                    .fill(WebAssets.colour(department.tint) ?? Brand.tileField)
                    .frame(width: side, height: side)
                    .overlay {
                        Image(systemName: department.symbol)
                            .font(.system(size: side * 0.4, weight: .regular))
                            .foregroundStyle(Brand.navy)
                    }
                    .frame(width: box.size.width, height: box.size.height)
            }
            .accessibilityHidden(true)
        } else {
            Color.clear
        }
    }
}
