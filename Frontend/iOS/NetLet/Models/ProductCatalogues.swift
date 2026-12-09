import Foundation
import PDFKit
import UIKit

/// A product's catalogue as its page lists it (`catalogues.forProduct`,
/// `Backend/src/services/productCatalogues.ts`): a PDF the store or NetLet put
/// under the product — a brochure, a spec sheet, a manual — never the file
/// itself, which comes down through its own address.
struct CatalogueCard: Decodable, Identifiable, Hashable, Sendable {
    let id: Int
    let title: String?
    let titleAr: String?
    let fileName: String
    let sizeBytes: Int
    let createdAt: Date

    /// The name a shopper reads — the title in the page's language, else the
    /// other's, else the file's own name without its ending — `catalogueName`.
    func name(_ language: Language) -> String {
        let own = language == .ar ? titleAr : title
        let other = language == .ar ? title : titleAr
        if let own, !own.isEmpty { return own }
        if let other, !other.isEmpty { return other }
        let bare = fileName.replacingOccurrences(of: ".pdf", with: "", options: [.caseInsensitive, .anchored, .backwards])
        return bare.isEmpty ? fileName : bare
    }
}

/// One in the product's editor: where it stands too.
struct CatalogueRow: Decodable, Identifiable, Hashable, Sendable {
    let id: Int
    let title: String?
    let titleAr: String?
    let fileName: String
    let sizeBytes: Int
    let createdAt: Date
    /// `live` (on the product page), `pending` (waiting for NetLet) or `declined`.
    let status: String
    /// NetLet's reason, for one turned down.
    let reviewNote: String?
    /// Added by NetLet rather than the store.
    let byNetlet: Bool

    var card: CatalogueCard { CatalogueCard(id: id, title: title, titleAr: titleAr, fileName: fileName, sizeBytes: sizeBytes, createdAt: createdAt) }
}

struct CatalogueEditor: Decodable, Sendable {
    /// False until the table exists on the server: the section says it is not open yet.
    let ready: Bool
    let items: [CatalogueRow]
    /// Whether an upload goes on the product page at once, said before the press.
    let goesLive: Bool
    /// How many more this product can take.
    let room: Int
}

/// One waiting for NetLet to look at it, with the product and the store it is for.
struct WaitingCatalogue: Decodable, Identifiable, Hashable, Sendable {
    let id: Int
    let title: String?
    let titleAr: String?
    let fileName: String
    let sizeBytes: Int
    let createdAt: Date
    let productId: Int
    let productTitle: String
    let productHandle: String
    let vendorId: Int
    let store: String

    var card: CatalogueCard { CatalogueCard(id: id, title: title, titleAr: titleAr, fileName: fileName, sizeBytes: sizeBytes, createdAt: createdAt) }
}

/// How far an upload has got: still `uploading`, or settled `live` or `pending`.
struct CatalogueProgress: Decodable, Sendable {
    let id: Int
    let received: Int
    let sizeBytes: Int
    let status: String
}

/// What goes up with a catalogue: the file and its titles, both optional.
struct CatalogueUpload: Sendable {
    let fileName: String
    var title: String?
    var titleAr: String?
    let data: Data
}

/// The sizes and widths (`Shared/inventory/productCatalogues.ts`), written to
/// `content.json` by `pnpm ios:resources`.
struct CatalogueRules: Decodable, Sendable {
    /// The largest file a product may carry (5 MB).
    let maxBytes: Int
    /// The part a file is sent and read in, under what a server takes in one request.
    let partBytes: Int
    /// The largest file its own address hands over whole.
    let directBytes: Int
    let perProduct: Int
    let titleMax: Int
    let noteMax: Int

    static var shared: CatalogueRules {
        SiteContent.shared?.selling.catalogues
            ?? CatalogueRules(maxBytes: 5 * 1024 * 1024, partBytes: 3_000_000, directBytes: 4_000_000, perProduct: 5, titleMax: 120, noteMax: 500)
    }

    /// How many parts a file of this size is sent or read in.
    func parts(_ size: Int) -> Int { max(1, (size + partBytes - 1) / partBytes) }
}

/// The PDF itself, on the device.
enum CataloguePDF {
    /// Whether these are a PDF's first bytes (`%PDF-`).
    static func isPDF(_ data: Data) -> Bool {
        data.starts(with: [0x25, 0x50, 0x44, 0x46, 0x2D])
    }

    /// A file over the limit, made smaller the way the website does it
    /// (`lib/shrinkPdf.ts`) — **until it fits, on the owner's word** ("if
    /// it's more than 5 MB, the system should compress it to be 5 MB"). First
    /// its pictures are stored again as JPEGs at a screen's size, its text and
    /// drawings left as they are (PDFKit's own write options); if that is not
    /// enough, every page is drawn as a picture on a page of the same size, at
    /// a size worked out from what the pages came to (`pageEdge`), so its words
    /// can no longer be selected — which the form says. Off the main thread,
    /// since a heavy brochure takes a moment; nil for a file PDFKit cannot
    /// open, an encrypted one among them. `progress` hears each page drawn.
    static func shrink(_ data: Data, limit: Int, progress: (@Sendable (Int, Int) -> Void)? = nil) async -> Shrunk? {
        await Task.detached(priority: .userInitiated) {
            guard let document = PDFDocument(data: data), !document.isLocked else { return nil }
            let options: [AnyHashable: Any] = [
                PDFDocumentWriteOption.saveImagesAsJPEGOption: true,
                PDFDocumentWriteOption.optimizeImagesForScreenOption: true,
            ]
            let pictures = document.dataRepresentation(options: options)
            if let pictures, pictures.count <= limit { return Shrunk(data: pictures, pages: false) }
            if let pages = asPagePictures(document, limit: limit, progress: progress),
               pages.count < (pictures?.count ?? data.count) {
                return Shrunk(data: pages, pages: true)
            }
            return pictures.map { Shrunk(data: $0, pages: false) }
        }.value
    }

    /// What `shrink` made, and whether its pages are pictures now.
    struct Shrunk: Sendable {
        let data: Data
        let pages: Bool
    }

    /// The web's `MIN_PAGE_EDGE` and `MAX_PAGE_EDGE`: under the first a
    /// catalogue's words stop being readable; past the second a page gains
    /// bytes and nothing anybody can see.
    static let minPageEdge: CGFloat = 760
    static let maxPageEdge: CGFloat = 2200

    /// The long side to draw every page at so that `pages` of them come to
    /// about `budget` bytes, given what a pass at `edge` came to — the web's
    /// `pageEdgeFor`, on its cases.
    static func pageEdge(budget: Double, pages: Int, last: (edge: CGFloat, bytes: Int)? = nil) -> CGFloat {
        let raw: Double
        if let last {
            raw = Double(last.edge) * (budget / Double(max(1, last.bytes))).squareRoot()
        } else {
            raw = (budget / Double(max(1, pages)) / (0.2 / 2.0.squareRoot())).squareRoot()
        }
        return CGFloat(min(Double(maxPageEdge), max(Double(minPageEdge), raw)).rounded())
    }

    /// A page's JPEG quality at a long side — the web's `pageQualityFor`.
    static func pageQuality(_ edge: CGFloat) -> CGFloat {
        edge >= 1600 ? 0.72 : edge >= 1200 ? 0.66 : edge >= 950 ? 0.6 : 0.55
    }

    private static func asPagePictures(_ document: PDFDocument, limit: Int, progress: (@Sendable (Int, Int) -> Void)?) -> Data? {
        let total = document.pageCount
        guard total > 0 else { return nil }
        let budget = Double(limit) * 0.93
        var edge = pageEdge(budget: budget, pages: total)
        var tried = Set<CGFloat>()
        var best: Data?
        for _ in 0..<4 where !tried.contains(edge) {
            tried.insert(edge)
            let quality = pageQuality(edge)
            var drawn: [(bounds: CGRect, jpeg: Data)] = []
            for index in 0..<total {
                progress?(index, total)
                guard let page = document.page(at: index) else { return best }
                var bounds = page.bounds(for: .mediaBox)
                if page.rotation % 180 != 0 { bounds = CGRect(x: 0, y: 0, width: bounds.height, height: bounds.width) }
                let scale = edge / max(bounds.width, bounds.height)
                let pixels = CGSize(width: max(1, (bounds.width * scale).rounded()), height: max(1, (bounds.height * scale).rounded()))
                let format = UIGraphicsImageRendererFormat()
                format.scale = 1
                format.opaque = true
                let picture = UIGraphicsImageRenderer(size: pixels, format: format).image { context in
                    UIColor.white.setFill()
                    context.fill(CGRect(origin: .zero, size: pixels))
                    // PDFKit draws in Quartz's coordinates, the page's own rotation applied.
                    let cg = context.cgContext
                    cg.translateBy(x: 0, y: pixels.height)
                    cg.scaleBy(x: scale, y: -scale)
                    page.draw(with: .mediaBox, to: cg)
                }
                guard let jpeg = picture.jpegData(compressionQuality: quality) else { return best }
                drawn.append((CGRect(origin: .zero, size: bounds.size), jpeg))
            }
            progress?(total, total)
            let renderer = UIGraphicsPDFRenderer(bounds: drawn.first?.bounds ?? .zero)
            let data = renderer.pdfData { context in
                for page in drawn {
                    context.beginPage(withBounds: page.bounds, pageInfo: [:])
                    // A JPEG-backed image, which Quartz keeps as the JPEG it is.
                    if let provider = CGDataProvider(data: page.jpeg as CFData),
                       let image = CGImage(jpegDataProviderSource: provider, decode: nil, shouldInterpolate: true, intent: .defaultIntent) {
                        UIImage(cgImage: image).draw(in: page.bounds)
                    }
                }
            }
            if best == nil || data.count < best!.count { best = data }
            if data.count <= limit && (Double(data.count) >= budget * 0.6 || edge >= maxPageEdge) { return data }
            if data.count > limit && edge <= minPageEdge { break }
            let next = pageEdge(budget: budget, pages: total, last: (edge, data.count))
            if data.count <= limit && next <= edge { return data }
            edge = next
        }
        return best
    }
}

extension API {
    struct CatalogueProductRef: Encodable, Sendable {
        /// The storefront's product id, a string; one that is not a row's simply has none.
        let productId: String
    }

    struct CatalogueEditorRef: Encodable, Sendable {
        let productId: Int
    }

    struct CatalogueRef: Encodable, Sendable {
        let id: Int
    }

    struct CatalogueRemoved: Decodable, Sendable {
        let productId: Int
    }

    struct CatalogueDecision: Encodable, Sendable {
        let id: Int
        let approve: Bool
        var note: String?
    }

    struct CatalogueDecided: Decodable, Sendable {
        let status: String
    }

    static let cataloguesForProduct = Procedure<CatalogueProductRef, [CatalogueCard]>(query: "catalogues.forProduct")
    static let catalogueEditor = Procedure<CatalogueEditorRef, CatalogueEditor>(query: "catalogues.editor")
    static let removeCatalogue = Procedure<CatalogueRef, CatalogueRemoved>(mutation: "catalogues.remove")
    static let waitingCatalogues = Procedure<NoInput, [WaitingCatalogue]>(query: "catalogues.waiting")
    static let waitingCatalogueCount = Procedure<NoInput, Int>(query: "catalogues.waitingCount")
    static let decideCatalogue = Procedure<CatalogueDecision, CatalogueDecided>(mutation: "catalogues.decide")
}

/// A catalogue's PDF opened once so its pages can be drawn on the product's
/// page (`CatalogueReader`), each off the main thread: PDFKit draws a page in
/// a few tens of milliseconds, which on the main thread is a scroll that
/// stutters. One page is drawn at a time, under a lock, since a
/// `PDFDocument` is not made to be read from two threads at once.
final class CatalogueDocument: @unchecked Sendable {
    private let pdf: PDFDocument
    private let lock = NSLock()
    let count: Int

    init?(url: URL) {
        guard let pdf = PDFDocument(url: url), !pdf.isLocked, pdf.pageCount > 0 else { return nil }
        self.pdf = pdf
        count = pdf.pageCount
    }

    /// A page's height over its width, its rotation counted; A4's for a page it cannot read.
    func ratio(_ index: Int) -> CGFloat {
        lock.lock()
        defer { lock.unlock() }
        guard let page = pdf.page(at: index) else { return 1.414 }
        let size = Self.size(of: page)
        return size.width > 0 ? size.height / size.width : 1.414
    }

    /// The page drawn `width` pixels wide, or nil when it cannot be.
    func picture(_ index: Int, width: CGFloat) async -> UIImage? {
        await Task.detached(priority: .userInitiated) { [self] () -> UIImage? in
            lock.lock()
            defer { lock.unlock() }
            guard let page = pdf.page(at: index) else { return nil }
            let size = Self.size(of: page)
            guard size.width > 0, width > 0 else { return nil }
            return page.thumbnail(of: CGSize(width: width, height: width * size.height / size.width), for: .cropBox)
        }.value
    }

    private static func size(of page: PDFPage) -> CGSize {
        let bounds = page.bounds(for: .cropBox)
        return page.rotation % 180 == 0 ? bounds.size : CGSize(width: bounds.height, height: bounds.width)
    }
}
