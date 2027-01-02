package com.netlet.marketplace.model

import com.netlet.marketplace.core.Money
import kotlinx.serialization.Serializable

/**
 * A product as the shop shows it — `Product` in `Shared/commerce/types.ts`,
 * the only commerce contract the clients know. Only the fields the app reads
 * are declared; anything else the server sends is ignored.
 */
@Serializable
data class Product(
    val id: String,
    val handle: String,
    val title: String,
    val description: String = "",
    val productType: String? = null,
    val specsFrom: String? = null,
    val vendor: String? = null,
    val vendorSlug: String? = null,
    val payments: List<String>? = null,
    val vendorBadges: List<String> = emptyList(),
    val tags: List<String> = emptyList(),
    val attributes: List<ProductAttribute> = emptyList(),
    val reviewSummary: ReviewScore? = null,
    val subcategory: String? = null,
    val images: List<ProductImage> = emptyList(),
    val media: List<ProductMedia>? = null,
    val priceRange: PriceRange,
    val options: List<ProductOption> = emptyList(),
    val variants: List<ProductVariant> = emptyList(),
    val deliverySpeed: String? = null,
    val deliveryProvider: String? = null,
    /** Subscribe & Save, when the store offers standing orders; its saving is already zero while the store's permit is not valid. */
    val subscription: SubscriptionOffer? = null,
    /** The seller's size chart, sent only once it is one the size guide can read. */
    val sizeChart: SizeChart? = null,
    /** Installation, extended warranty plans and any other extra the seller prices, named in the reader's language. */
    val addons: List<ProductAddon> = emptyList(),
    /**
     * What this product answers for its subcategory's filters, by the filter's
     * key, read off its rows, options and titles by the server (`factsOf`).
     * Carried only by a subcategory's own shelf.
     */
    val facts: Map<String, List<String>> = emptyMap(),
    /** When its listing last changed, as the server writes it (ISO 8601 in UTC, so the later moment is the later text): what "Newest first" goes by. */
    val updatedAt: String? = null,
) {
    @Serializable
    data class ReviewScore(val average: Double, val count: Int)

    @Serializable
    data class SubscriptionOffer(val savingPercent: Double = 0.0)

    /** The first variant that can be bought, or the first at all: what a card adds. */
    val leadVariant: ProductVariant? get() = variants.firstOrNull { it.availableForSale } ?: variants.firstOrNull()

    val isAvailable: Boolean get() = variants.any { it.availableForSale }

    /** A product with more than one variant asks which before anything is added. */
    val needsChoice: Boolean get() = variants.size > 1

    /** The photographs with any video between them (`galleryOf`), or the photographs alone. */
    val gallery: List<ProductMedia>
        get() = media?.takeIf { it.isNotEmpty() } ?: images.map { ProductMedia("image", it.url, it.altText, null) }

    val isRefurbished: Boolean get() = attributes.any { it.namespace == "spec" && it.key == "condition" && it.value == "refurbished" }

    /** The Brand specification row (`brandOf`), never a review's; null when the seller named none. */
    val brand: String?
        get() = attributes.firstOrNull { it.key == "brand" && it.namespace != "reviews" }?.value?.trim()?.takeIf { it.isNotEmpty() }

    /**
     * The specification rows a shopper reads: every row but the review
     * score's and the condition, none left blank. A page draws them through
     * `SpecRules.rows`, which names them in its language and gives their unit.
     */
    val specifications: List<ProductAttribute>
        get() = attributes.filter { it.namespace != "reviews" && !SpecRules.isConditionRow(it) && it.value.isNotBlank() }
}

/**
 * An extra a shopper may add to this purchase (3.1.2): installation, an
 * extended warranty plan of a length, or another the seller named — its name
 * already in the reader's language, a plan's length in it, priced per unit.
 */
@Serializable
data class ProductAddon(val id: String, val kind: String, val label: String, val price: Money, val warrantyMonths: Int? = null) {
    val isWarranty: Boolean get() = kind == "warranty"
}

@Serializable
data class ProductImage(val url: String, val altText: String? = null)

@Serializable
data class ProductMedia(val kind: String = "image", val url: String, val altText: String? = null, val posterUrl: String? = null) {
    val isVideo: Boolean get() = kind == "video"
}

@Serializable
data class PriceRange(val min: Money, val max: Money)

@Serializable
data class ProductOption(val name: String, val values: List<String> = emptyList())

@Serializable
data class SelectedOption(val name: String, val value: String)

@Serializable
data class ProductAttribute(val namespace: String, val key: String, val label: String, val value: String)

@Serializable
data class Measure(val unit: String, val stepAmount: Double)

@Serializable
data class ProductVariant(
    val id: String,
    val title: String,
    val sku: String? = null,
    val price: Money,
    val compareAtPrice: Money? = null,
    val memberPrice: Money? = null,
    val availableForSale: Boolean = false,
    val preorder: Preorder? = null,
    val maxQuantity: Int = 0,
    val measure: Measure? = null,
    val selectedOptions: List<SelectedOption> = emptyList(),
) {
    @Serializable
    data class Preorder(val releaseAt: String? = null)

    /** A saving the shop may advertise: the server has already dropped a lapsed permit's was-price. */
    val saving: Money? get() = compareAtPrice?.takeIf { it > price }?.let { it - price }

    val savingPercent: Int?
        get() {
            val was = compareAtPrice ?: return null
            if (was <= price || was.fils <= 0) return null
            return Math.round((was.fils - price.fils).toDouble() / was.fils * 100).toInt()
        }

    fun value(option: String): String? = selectedOptions.firstOrNull { it.name == option }?.value
}

@Serializable
data class SearchResult(
    val products: List<Product> = emptyList(),
    val total: Int = 0,
    val correctedTo: String? = null,
    val stores: List<StoreCard>? = null,
    /** In a department that had nothing: how many the whole shop has for the same words. */
    val elsewhere: Int = 0,
    /** The departments what matched sits in, the fullest first — the same words inside one of them. */
    val departments: List<SearchDepartment>? = null,
)

/** The same words inside one department: how many of what a search found it holds. */
@Serializable
data class SearchDepartment(val slug: String, val count: Int)

/**
 * A store as a card draws it — `StoreCard` in `Backend/src/services/catalog.ts`,
 * the iPhone app's: products on sale, a rating only from five visible
 * reviews, the badges it earned, and how many of a search's matches it sells.
 */
@Serializable
data class StoreCard(
    val slug: String,
    val name: String,
    /** Its name in the other language, where it wrote one. */
    val otherName: String? = null,
    val logoUrl: String? = null,
    val products: Int = 0,
    val rating: Rating? = null,
    val badges: List<String> = emptyList(),
    val matching: Int? = null,
) {
    @Serializable
    data class Rating(val average: Double, val count: Int)
}

/** A brand sold on the shelf and how many of its products are on sale (`commerce.brands`). */
@Serializable
data class BrandCount(val name: String, val count: Int)

/** The refurbished section in numbers (`commerce.refurbishedSummary`): how many, and how many in each department. */
@Serializable
data class RefurbishedSummary(val total: Int = 0, val departments: Map<String, Int> = emptyMap())
