package com.netlet.marketplace.model

import com.netlet.marketplace.core.Money
import com.netlet.marketplace.core.SearchRank
import kotlinx.serialization.Serializable

/**
 * One store's public page (`commerce.store`, the iPhone's `StorePage`): who
 * it is, its live shelf and its newest reviews. The server never sends its
 * email, phone, address, licences, IBAN or commission.
 */
@Serializable
data class StorePage(
    val store: Profile,
    val products: List<Product> = emptyList(),
    val reviews: List<Review> = emptyList(),
) {
    @Serializable
    data class Profile(
        val slug: String,
        val name: String,
        val description: String? = null,
        val logoUrl: String? = null,
        val governorate: String? = null,
        val since: String,
        val products: Int = 0,
        val rating: StoreCard.Rating? = null,
        val badges: List<String> = emptyList(),
        val delivery: Delivery,
        /** Every way the store takes (0093); absent from an older server. */
        val payments: List<String>? = null,
    )

    @Serializable
    data class Delivery(
        val flat: String? = null,
        val freeOver: String? = null,
        val speed: String? = null,
        val cashOnDelivery: Boolean = false,
    ) {
        /** What checkout charges: no fee recorded is free delivery, never a number the store did not type. */
        val fee: Money? get() = flat?.let { Money.parse(it) }?.takeIf { it.fils > 0 }
        val threshold: Money? get() = freeOver?.let { Money.parse(it) }?.takeIf { it.fils > 0 }
    }

    @Serializable
    data class Review(
        val id: Int,
        val rating: Int,
        val title: String? = null,
        val body: String? = null,
        val author: String,
        val createdAt: String,
        val productTitle: String,
    )
}

/** How a shelf is ordered (the iPhone's `ProductSort`): a stable sort, so what the order does not separate keeps the server's order. */
enum class ProductSort(val labelKey: String) {
    RELEVANCE("browse.sort.relevance"),
    PRICE_LOW("browse.sort.priceLow"),
    PRICE_HIGH("browse.sort.priceHigh"),
    DISCOUNT("browse.sort.discount"),
    RATING("browse.sort.rating"),
    NEWEST("browse.sort.newest");

    fun apply(products: List<Product>): List<Product> {
        fun price(product: Product) = product.priceRange.min.fils
        fun rating(product: Product) = product.reviewSummary?.takeIf { it.count > 0 }?.average ?: 0.0
        val indexed = products.withIndex()
        return when (this) {
            RELEVANCE -> products
            // By the day each last changed, which is the order the server
            // answers in already, so a list with no dates keeps the order it
            // came in. It was turned round here, and "Newest first" opened on
            // the oldest.
            NEWEST -> if (products.any { it.updatedAt == null }) products
                else indexed.sortedWith(compareByDescending<IndexedValue<Product>> { it.value.updatedAt }.thenBy { it.index }).map { it.value }
            PRICE_LOW -> indexed.sortedWith(compareBy<IndexedValue<Product>> { price(it.value) }.thenBy { it.index }).map { it.value }
            PRICE_HIGH -> indexed.sortedWith(compareByDescending<IndexedValue<Product>> { price(it.value) }.thenBy { it.index }).map { it.value }
            DISCOUNT -> com.netlet.marketplace.app.Shelves.byDiscount(products)
            RATING -> indexed.sortedWith(
                compareByDescending<IndexedValue<Product>> { rating(it.value) }.thenBy { price(it.value) }.thenBy { it.index },
            ).map { it.value }
        }
    }
}

/** A store's own shelf, narrowed on the phone: by its departments, by words past a dozen products, and ordered. */
object StoreShelf {
    /** A store's shelf is searched from a dozen products up (`SEARCH_FROM`). */
    const val SEARCH_FROM = 12

    data class DepartmentCount(val name: String, val count: Int)

    /** The departments the shelf holds, in the order they first appear, each with how many. */
    fun departments(products: List<Product>): List<DepartmentCount> {
        val counts = LinkedHashMap<String, Int>()
        for (product in products) {
            val type = product.productType?.takeIf { it.isNotEmpty() } ?: continue
            counts[type] = (counts[type] ?: 0) + 1
        }
        return counts.map { (name, count) -> DepartmentCount(name, count) }
    }

    /** The shelf in one department (none chosen is everything), searched by the shop's one rule; a chosen sort still wins over the ranking. */
    fun narrowed(products: List<Product>, department: String, term: String, sort: ProductSort, search: SearchRank): List<Product> {
        val inDepartment = products.filter { department.isEmpty() || it.productType.orEmpty() == department }
        val words = term.trim()
        if (words.isEmpty()) return sort.apply(inDepartment)
        val ranked = search.rank(inDepartment, words)
        return if (sort == ProductSort.RELEVANCE) ranked else sort.apply(ranked)
    }
}
