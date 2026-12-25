import Foundation

/// One picture in the home page's big tile, as NetLet's administrator
/// uploaded it — the web's `HomeBanner` (`Shared/commerce/homeBanner.ts`; named apart from the paid banners' `HomeBanner` here),
/// on the owner's word ("remove the All departments text from the banner …
/// instead let the admin upload images or an image, customized banner").
struct FrontBanner: Codable, Hashable, Sendable {
    /// One of NetLet's own uploads: `/media/<id>.webp`.
    var picture: String
    /// A page on the shop it opens; nil opens the Categories page.
    var link: String?
    var nameEn: String?
    var nameAr: String?

    private enum CodingKeys: String, CodingKey { case picture, link, nameEn, nameAr }

    init(picture: String, link: String? = nil, nameEn: String? = nil, nameAr: String? = nil) {
        self.picture = picture
        self.link = link
        self.nameEn = nameEn
        self.nameAr = nameAr
    }

    /// A missing link or name is sent as null, which the server's schema asks for by name.
    func encode(to encoder: Encoder) throws {
        var container = encoder.container(keyedBy: CodingKeys.self)
        try container.encode(picture, forKey: .picture)
        try container.encode(link, forKey: .link)
        try container.encode(nameEn, forKey: .nameEn)
        try container.encode(nameAr, forKey: .nameAr)
    }

    /// What it is called in a language: its own name there, else the other one's (`bannerName`).
    func name(_ language: Language) -> String? {
        language == .ar ? nameAr ?? nameEn : nameEn ?? nameAr
    }

    /// Where it opens (`bannerHref`).
    var href: String { link ?? FrontBannerRules.shared.defaultLink }
}

/// The banner's limits, exported from the shared rule (`portal.json`'s
/// `homeBanner`), and the rule's checks in Swift, tested on its own cases.
struct FrontBannerRules: Decodable, Sendable {
    let max: Int
    let aspect: Double
    let maxWidth: Int
    let minWidth: Int
    let linkMax: Int
    let nameMax: Int
    let defaultLink: String
    /// The shop's own address, and how long the box lets a pasted one be.
    let host: String
    let linkTypedMax: Int

    private struct Portal: Decodable { let homeBanner: FrontBannerRules }

    static let shared: FrontBannerRules = {
        let data = Bundle.main.resource("portal", "json")
        return (try? JSONDecoder().decode(Portal.self, from: data))?.homeBanner ?? .fallback
    }()

    static let fallback = FrontBannerRules(max: 6, aspect: 1.6, maxWidth: 1600, minWidth: 960, linkMax: 180, nameMax: 120, defaultLink: "/categories",
                                           host: "netlet.net", linkTypedMax: 220)

    /// A link as typed or pasted: empty is none, and a page's whole address on
    /// NetLet is read as its page; anything else is left for `linkProblem` to
    /// judge (`cleanBannerLink`).
    func cleanLink(_ typed: String) -> String? {
        let value = typed.trimmingCharacters(in: .whitespacesAndNewlines)
        if value.isEmpty { return nil }
        var address = value
        for start in ["https://", "http://"] where address.lowercased().hasPrefix(start) {
            address = String(address.dropFirst(start.count))
            break
        }
        if address.lowercased().hasPrefix("www.") { address = String(address.dropFirst(4)) }
        guard address.lowercased().hasPrefix(host) else { return value }
        let page = String(address.dropFirst(host.count))
        if page.isEmpty { return "/" }
        if page.hasPrefix("/") { return page }
        return page.hasPrefix("?") || page.hasPrefix("#") ? "/" + page : value
    }

    /// A name as typed: spaces folded, empty is none (`cleanBannerName`).
    func cleanName(_ typed: String) -> String? {
        let value = typed.split(whereSeparator: \.isWhitespace).joined(separator: " ")
        return value.isEmpty ? nil : value
    }

    /// A page on the shop and nothing else (`bannerLinkProblem`).
    func linkProblem(_ link: String?) -> String? {
        guard let link else { return nil }
        if link.utf16.count > linkMax { return "homeBanner.badLink" }
        if !link.hasPrefix("/") || link.hasPrefix("//") { return "homeBanner.badLink" }
        if link.contains(where: { $0.isWhitespace || $0 == "\\" }) { return "homeBanner.badLink" }
        return nil
    }

    /// A name no longer than the server takes, counted as JavaScript counts it.
    func nameProblem(_ name: String?) -> String? {
        (name?.utf16.count ?? 0) > nameMax ? "homeBanner.nameTooLong" : nil
    }
}
