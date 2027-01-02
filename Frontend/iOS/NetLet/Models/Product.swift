import Foundation

/// A product as the shop shows it — `Product` in `Shared/commerce/types.ts`,
/// the only commerce contract the clients know. Only the fields the app reads
/// are declared; anything else the server sends is ignored, so a field added
/// there never breaks a decode here.
struct Product: Decodable, Identifiable, Hashable, Sendable {
    let id: String
    let handle: String
    let title: String
    let description: String
    /// Its department's catalogue name; none for a product in a department
    /// the shop does not show (Grocery), which is on sale under none.
    let productType: String?
    /// The department whose specification rows its own follow, shown or not
    /// (`Product.specsFrom`), so a grocery product's rows keep their labels;
    /// absent from an older server and the recordings, `productType` answering.
    let specsFrom: String?
    let vendor: String?
    let vendorSlug: String?
    /// Every way the store lets its shoppers pay (`storePayments.ts`); absent
    /// from an older server and the recordings, which draws no line.
    let payments: [String]?
    let vendorBadges: [String]
    let tags: [String]
    let attributes: [ProductAttribute]
    /// The product's own visible reviews, measured on the read — their
    /// average and how many; absent with none, and from an older server.
    let reviewSummary: ReviewScore?
    /// Which of its department's subcategories it is in, by slug — filed by
    /// the server (`subcategoryFor`); absent outside a department.
    let subcategory: String?
    /// What it answers for its subcategory's filters, by the filter's key,
    /// each a value of `filters.json`'s answers or the seller's own — worked
    /// out by the server from its rows, its options and its name, and carried
    /// only by a subcategory's own shelf (`Product.facts`).
    var facts: [String: [String]]? = nil
    /// When its listing last changed, as the server writes it (ISO 8601 in
    /// UTC, so the later moment is the later text): what "Newest first" goes
    /// by. Absent from an older server and the recordings.
    var updatedAt: String? = nil
    let images: [ProductImage]
    /// The photographs with any video between them; absent from an older server.
    let media: [ProductMedia]?
    let priceRange: PriceRange
    let options: [ProductOption]
    let variants: [ProductVariant]
    let deliverySpeed: String?
    let deliveryProvider: String?
    /// Optional extras, a size chart and Subscribe & Save, where the seller offers them.
    let addons: [ProductAddon]?
    let sizeChart: SizeChart?
    let subscription: SubscriptionOffer?

    struct ReviewScore: Decodable, Hashable, Sendable {
        let average: Double
        let count: Int
    }

    struct SubscriptionOffer: Decodable, Hashable, Sendable {
        /// Already zero when the store's discount permit is not valid.
        let savingPercent: Double
    }

    /// The first variant that can be bought, or the first at all: what a card
    /// adds and what the price on a card describes.
    var leadVariant: ProductVariant? {
        variants.first(where: \.availableForSale) ?? variants.first
    }

    var isAvailable: Bool { variants.contains(where: \.availableForSale) }

    /// What the product page and its photo viewers index into (`galleryOf`):
    /// the photographs with any video in the shopper's sequence between them,
    /// or the photographs alone when the server sent no `media`. Cards and
    /// shelves keep reading `images`, so none of them draws a video.
    var gallery: [ProductMedia] {
        if let media, !media.isEmpty { return media }
        return images.map { ProductMedia(kind: "image", url: $0.url, altText: $0.altText, posterUrl: nil) }
    }

    /// A product with more than one variant asks which before anything is added
    /// — a size has to be chosen before a number means anything.
    var needsChoice: Bool { variants.count > 1 }

    /// Whether it is refurbished — sold before and sold again — which is a
    /// shop of its own (`Shared/commerce/condition.ts`): a specification row
    /// `condition` reading exactly "refurbished", and nothing for new.
    var isRefurbished: Bool { attributes.contains { $0.isConditionRow && $0.value == "refurbished" } }

    /// The specification rows a shopper reads, as the web draws them: every
    /// row but the review score's (`reviews`) and the condition, which the
    /// page says in its own words, with any row left blank dropped.
    var specifications: [ProductAttribute] {
        attributes.filter { $0.namespace != "reviews" && !$0.isConditionRow && !$0.value.trimmingCharacters(in: .whitespaces).isEmpty }
    }

    /// One specification as a page reads it: the schema's key where the
    /// department or one of its subcategories knows the row, else the seller's
    /// own name for it — which is what lines up the same fact on two products.
    struct SpecificationRow: Equatable, Sendable {
        let key: String
        let label: String
        let value: String
    }

    /// The specification rows as a page reads them — `specificationRows` on
    /// the web: a row the department's schema or a subcategory's knows takes
    /// its label in the page's language, a chosen answer in it too ("النوع:
    /// الهواتف") and the field's own unit ("Memory: 12 GB", where the seller
    /// typed 12); anything else is shown as the seller wrote it.
    func specificationRows(_ language: Language) -> [SpecificationRow] {
        // `specsFrom` first: a grocery product names no department (the shop
        // does not show Grocery) and its rows still follow Grocery's schema.
        let department = specsFrom ?? ReferenceData.shared.department(named: productType ?? "")?.slug
        return specifications.map { row in
            guard let field = ListingRules.shared.field(department, key: row.key) else {
                let own = SearchRank.fold(row.label).trimmingCharacters(in: .whitespaces)
                return SpecificationRow(key: "own:" + own, label: row.label, value: row.value.trimmingCharacters(in: .whitespaces))
            }
            let value = ListingRules.Field.withUnit(field.shownOption(row.value, language), field.unit)
            return SpecificationRow(key: field.key, label: field.shown(language), value: value)
        }
    }
}

struct ProductImage: Codable, Hashable, Sendable {
    let url: String
    let altText: String?
}

/// One item of a product's gallery (`ProductMedia`): a photograph, or a video.
/// A video's poster is optional; without one the player shows its own frame.
struct ProductMedia: Decodable, Hashable, Sendable {
    /// image or video.
    let kind: String
    let url: String
    let altText: String?
    let posterUrl: String?

    var isVideo: Bool { kind == "video" }
}

struct PriceRange: Decodable, Hashable, Sendable {
    let min: Money
    let max: Money
}

struct ProductOption: Decodable, Hashable, Sendable {
    let name: String
    let values: [String]
}

struct SelectedOption: Decodable, Hashable, Sendable {
    let name: String
    let value: String
}

/// A specification row as stored (`Attribute`): a namespace so it cannot
/// collide with the review score, a stable key, an English label for any
/// reader that knows nothing of the schema, and the value.
struct ProductAttribute: Codable, Hashable, Sendable {
    let namespace: String
    let key: String
    let label: String
    let value: String

    /// The row that says a product is refurbished (`isConditionRow`): it is
    /// written by its own control, never as a specification.
    var isConditionRow: Bool { namespace == "spec" && key == "condition" }

    /// What a refurbished product carries, the web's `REFURBISHED_ROW`.
    static let refurbished = ProductAttribute(namespace: "spec", key: "condition", label: "Condition", value: "refurbished")
}

struct Measure: Decodable, Hashable, Sendable {
    let unit: String
    let stepAmount: Double
}

struct ProductVariant: Decodable, Identifiable, Hashable, Sendable {
    struct Preorder: Decodable, Hashable, Sendable {
        let releaseAt: String?
    }

    let id: String
    let title: String
    let sku: String?
    let price: Money
    let compareAtPrice: Money?
    let memberPrice: Money?
    let availableForSale: Bool
    let preorder: Preorder?
    let maxQuantity: Int
    /// How it is sold: in ones, or by a step of grams or millilitres.
    let measure: Measure?
    let selectedOptions: [SelectedOption]

    /// A saving the shop may advertise. The server has already dropped a
    /// was-price whose store's discount permit lapsed, so its presence is the
    /// whole rule.
    var saving: Money? {
        guard let was = compareAtPrice, was > price else { return nil }
        return was - price
    }

    var savingPercent: Int? {
        guard let was = compareAtPrice, was > price, was.fils > 0 else { return nil }
        return Int((Double(was.fils - price.fils) / Double(was.fils) * 100).rounded())
    }

    func value(of option: String) -> String? {
        selectedOptions.first(where: { $0.name == option })?.value
    }
}

/// What `search.products` answers: the products, how many there were, and the
/// spelling it searched for instead when nothing matched what was typed.
/// The refurbished section in numbers (`commerce.refurbishedSummary`): how
/// many are on sale, and how many in each department by its slug.
struct RefurbishedSummary: Decodable, Hashable, Sendable {
    let total: Int
    let departments: [String: Int]

    static let none = RefurbishedSummary(total: 0, departments: [:])
}

struct SearchResult: Decodable, Sendable {
    let products: [Product]
    let total: Int
    let correctedTo: String?
    /// The stores that sell what matched, the one selling the most first —
    /// drawn over the results, on the owner's word. Absent from an answer
    /// recorded before there were any.
    var stores: [StoreCard]? = nil
    /// The departments what matched sits in, the fullest first — offered as
    /// the same words inside one of them. Absent from an older answer.
    var departments: [SearchDepartment]? = nil
}

/// The same words inside one department: how many of what a search found it holds.
struct SearchDepartment: Decodable, Hashable, Sendable {
    let slug: String
    let count: Int
}

/// A store on the home page's row and the stores index: `StoreCard` in
/// `Backend/src/services/catalog.ts`. Everything on it is measured — products
/// on sale, a rating only from five visible reviews, the badges it earned.
struct StoreCard: Decodable, Identifiable, Hashable, Sendable {
    struct Rating: Decodable, Hashable, Sendable {
        let average: Double
        let count: Int
    }

    let slug: String
    let name: String
    /// Its name in the other language, where it wrote one, so a page's own
    /// search finds it by either.
    var otherName: String? = nil
    let logoUrl: String?
    let products: Int
    let rating: Rating?
    let badges: [String]
    /// How many of what a search found, or a department holds, it sells
    /// (`commerce.storesSelling`, a search's `stores`); nil on the stores list.
    var matching: Int? = nil

    var id: String { slug }
}

/// A brand the shop sells and how many of its products are live.
struct BrandCount: Decodable, Identifiable, Hashable, Sendable {
    let name: String
    let count: Int

    var id: String { name }
}

/// How to reach a person at NetLet and who the shop is (`support.channels`):
/// each channel a setting on the server, absent when it is not set.
struct ShopContact: Decodable, Hashable, Sendable {
    struct Visit: Decodable, Hashable, Sendable {
        let address: String
        let addressAr: String?
    }

    struct Social: Decodable, Hashable, Sendable {
        let platform: String
        let url: String
    }

    struct Company: Decodable, Hashable, Sendable {
        let name: String
        let nameAr: String?
        let licence: String?
        let address: String?
    }

    let whatsapp: String?
    let phone: String?
    let email: String?
    let visit: Visit?
    let social: [Social]
    let company: Company?

    /// The shop's own defaults (`NETLET_CONTACT`), until the server answers.
    static var fallback: ShopContact {
        let contact = ReferenceData.shared.rules.contact
        return ShopContact(
            whatsapp: nil,
            phone: contact.map { $0.phone.filter(\.isNumber) },
            email: contact?.email,
            visit: contact.map { Visit(address: $0.address, addressAr: $0.addressAr) },
            social: [],
            company: nil
        )
    }

    /// A number as the footer says it: "+965 5080 8606" for a Kuwaiti one.
    static func display(_ digits: String) -> String {
        guard digits.count == 11, digits.hasPrefix("965") else { return "+" + digits }
        let local = digits.dropFirst(3)
        return "+965 \(local.prefix(4)) \(local.suffix(4))"
    }
}

/// One store's public page (`commerce.store`): who it is, its live shelf and
/// its newest reviews. What the server selects is the privacy rule — no email,
/// phone, street address, licence or IBAN ever reaches it.
struct StorePage: Decodable, Sendable {
    struct Profile: Decodable, Sendable {
        struct Delivery: Decodable, Sendable {
            let flat: String?
            let freeOver: String?
            let speed: String?
            let cashOnDelivery: Bool
        }

        let slug: String
        let name: String
        let description: String?
        let logoUrl: String?
        let governorate: String?
        let since: String
        let products: Int
        let rating: StoreCard.Rating?
        let badges: [String]
        let delivery: Delivery
        /// Every way the store takes (0093); absent from an older server.
        let payments: [String]?
    }

    struct Review: Decodable, Identifiable, Sendable {
        let id: Int
        let rating: Int
        let title: String?
        let body: String?
        let author: String
        let createdAt: String
        let productTitle: String
    }

    let store: Profile
    let products: [Product]
    let reviews: [Review]
}
