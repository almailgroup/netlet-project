package com.netlet.marketplace.model

import com.netlet.marketplace.app.Shelves
import java.text.Collator
import java.util.Locale

/**
 * Sort and filter on a shelf page — the iPhone's `BrowseFilters`, `Facets`,
 * `FacetCounts`, `PriceBand` and `FilterGroups`, rule for rule, over the
 * products the page already holds: the filters are derived from those products
 * rather than declared, a group that cannot narrow anything is not drawn, and
 * a chip never vanishes from under a shopper who has just used it. A
 * subcategory's own filters come from `FilterTable` and match the facts the
 * server read off each product (`Product.facts`).
 */

/** A product's live saving the shop may advertise, on the read. */
val Product.isOnOffer: Boolean get() = Shelves.isOnOffer(this)

/** Flagged for NetLet Express by a tag the seller typed (`isExpressEligible`). */
val Product.isExpress: Boolean
    get() = tags.any { tag ->
        var word = tag.trim().lowercase()
        if (word.startsWith("netlet ")) word = word.removePrefix("netlet ").trim()
        word == "express"
    }

/** The stars a card draws: the shop's own reviews, none before the first. */
val Product.stars: Double get() = reviewSummary?.takeIf { it.count > 0 }?.average ?: 0.0

/** The filters a shopper ticks — the web's `BrowseFilters`. A subcategory is the page itself, so it is never one. */
data class BrowseFilters(
    val brands: Set<String> = emptySet(),
    val sellers: Set<String> = emptySet(),
    /** The seller's shipping bands ticked. */
    val speeds: Set<String> = emptySet(),
    val options: Map<String, Set<String>> = emptyMap(),
    /** A subcategory page's own filters, by the filter's key, each value one of `FilterTable`'s answers, matched against `Product.facts`. */
    val specs: Map<String, Set<String>> = emptyMap(),
    /** A price range in dinars, either end open. */
    val minPrice: Double? = null,
    val maxPrice: Double? = null,
    val minRating: Int? = null,
    val inStock: Boolean = false,
    val onOffer: Boolean = false,
    val express: Boolean = false,
) {
    /** How many are on, for "Filters (3)" and the dot on Filter. */
    val activeCount: Int
        get() = brands.size + sellers.size + speeds.size + options.values.sumOf { it.size } + specs.values.sumOf { it.size } +
            (if (minPrice == null && maxPrice == null) 0 else 1) + (if (minRating == null) 0 else 1) +
            (if (inStock) 1 else 0) + (if (onOffer) 1 else 0) + (if (express) 1 else 0)

    fun admits(product: Product): Boolean {
        if (brands.isNotEmpty() && product.brand !in brands) return false
        if (sellers.isNotEmpty() && product.vendor !in sellers) return false
        for ((name, wanted) in options) {
            if (wanted.isEmpty()) continue
            val values = product.options.firstOrNull { it.name == name }?.values.orEmpty()
            if (values.none { it in wanted }) return false
        }
        for ((key, wanted) in specs) {
            if (wanted.isEmpty()) continue
            // A key nothing answers narrows to nothing, never to everything.
            if (product.facts[key].orEmpty().none { it in wanted }) return false
        }
        if (speeds.isNotEmpty() && product.deliverySpeed !in speeds) return false
        val price = product.lowestPrice
        if (minPrice != null && price < minPrice) return false
        if (maxPrice != null && price > maxPrice) return false
        if (minRating != null && product.stars < minRating) return false
        if (inStock && !product.isAvailable) return false
        if (onOffer && !product.isOnOffer) return false
        if (express && !product.isExpress) return false
        return true
    }
}

/** One value a filter can take and how many products carry it. */
data class FacetValue(val value: String, val count: Int)

/** The price a card says, in dinars. */
val Product.lowestPrice: Double get() = priceRange.min.fils / 1000.0

/** The filters worth drawing, derived from the products on the page (`facetsFor`). */
class Facets(products: List<Product>, fields: List<FilterTable.Field> = emptyList()) {
    data class Option(val name: String, val values: List<FacetValue>)

    /** One of a subcategory's own filters, with its answers and how many products have each; `narrows` when ticking something in it would change the page. */
    data class Spec(val field: FilterTable.Field, val values: List<FacetValue>, val narrows: Boolean)

    val total: Int = products.size
    val brands: List<FacetValue> = tally(products.mapNotNull { it.brand })
    val sellers: List<FacetValue> = tally(products.mapNotNull { it.vendor?.takeIf(String::isNotEmpty) })

    /** The shipping bands on the page, fastest first. */
    val speeds: List<FacetValue> = tally(products.mapNotNull { it.deliverySpeed }).sortedBy { SPEED_ORDER.indexOf(it.value).let { at -> if (at < 0) Int.MAX_VALUE else at } }

    val options: List<Option>

    /**
     * A subcategory's own filters, every one whether or not anything on the
     * page says it yet, the ones that can narrow it first and the table's own
     * order otherwise. Empty outside a subcategory.
     */
    val specs: List<Spec> = fields.map { field ->
        val found = tally(products.flatMap { it.facts[field.key].orEmpty() })
        Spec(field, answers(field, found), narrows(found))
    }.let { read -> read.filter { it.narrows } + read.filterNot { it.narrows } }

    /** The page's cheapest and dearest, whole dinars, for the price range's hint. */
    val priceBounds: Pair<Int, Int>?
    val priceBands: List<PriceBand> = PriceBand.of(products)

    val ratings: List<FacetValue>
    val inStock: Int = products.count { it.isAvailable }
    val onOffer: Int = products.count { it.isOnOffer }
    val express: Int = products.count { it.isExpress }

    init {
        val prices = products.map { it.lowestPrice }
        // One price is nothing to choose between, so the price is no filter there.
        priceBounds = if (prices.toSet().size < 2) null else Math.floor(prices.min()).toInt() to Math.ceil(prices.max()).toInt()
        // An option one of the page's fields reads is that field's filter, not a second chip.
        val fieldNames = fields.flatMap { it.names }.toSet()
        val names = mutableListOf<String>()
        for (product in products) {
            for (option in product.options) {
                if (option.name.isNotEmpty() && option.name !in names && FilterTable.fold(option.name) !in fieldNames) names += option.name
            }
        }
        options = names.map { name -> Option(name, tally(products.flatMap { FacetCounts.values(it, FilterGroupKey.Option(name)) })) }
            .filter { it.values.size > 1 }
            .sortedWith { a, b -> collator.compare(a.name, b.name) }
        ratings = listOf(4, 3, 2, 1)
            .map { threshold -> FacetValue(threshold.toString(), products.count { it.stars >= threshold }) }
            .filter { it.count in 1 until total }
    }

    /** `facetNarrows`: two values, or one that not every product carries. */
    fun narrows(values: List<FacetValue>) = values.size > 1 || (values.size == 1 && values[0].count < total)

    /** A tick that would change something: some carry it and some do not. */
    fun narrows(count: Int) = count in 1 until total

    companion object {
        /** `DELIVERY_SPEEDS`, fastest first. */
        val SPEED_ORDER = listOf("same_day", "next_day", "two_to_four", "up_to_week", "made_to_order")

        private val collator: Collator = Collator.getInstance(Locale.ROOT)

        /** How many products have each value, the most common first. */
        private fun tally(values: List<String>): List<FacetValue> =
            values.groupingBy { it }.eachCount().map { (value, count) -> FacetValue(value, count) }
                .sortedWith(compareByDescending<FacetValue> { it.count }.thenComparator { a, b -> collator.compare(a.value, b.value) })

        private val number = Regex("[0-9]+(\\.[0-9]+)?")

        /**
         * A filter's answers as its page lists them — `specAnswers`: the ones it
         * always offers first, in their own order and with nothing where no
         * product has them, so "512 GB" is there to look for on a day nobody
         * sells one; then whatever else sellers wrote, numbers rising and words
         * by how common they are.
         */
        fun answers(field: FilterTable.Field, found: List<FacetValue>): List<FacetValue> {
            val standard = field.answers.map { answer -> FacetValue(answer.value, found.firstOrNull { it.value == answer.value }?.count ?: 0) }
            val known = field.answers.map { it.value }.toSet()
            val own = found.filter { it.value !in known }
            if (own.isEmpty() || !own.all { number.matches(it.value) }) return standard + own
            return standard + own.sortedBy { it.value.toDouble() }
        }
    }
}

/** A stretch of prices, both ends in it; null for an open end. */
data class PriceBand(val min: Double?, val max: Double?) {
    /** How a count is asked for it (`priceBandValue`). */
    val id: String get() = "${min?.let(SpecRules::rangeText).orEmpty()}-${max?.let(SpecRules::rangeText).orEmpty()}"

    fun holds(price: Double): Boolean = (min == null || price >= min) && (max == null || price <= max)

    companion object {
        private val LADDER = listOf(1, 2, 3, 5, 10, 15, 20, 30, 50, 75, 100, 150, 200, 300, 500, 750, 1000, 1500, 2000, 3000, 5000).map { it.toDouble() }

        /** Fewer products than this are a list, not something to cut into bands. */
        private const val FLOOR = 5

        /**
         * The price bands a page offers, from its own prices — `priceBandsOf`:
         * round numbers near a fifth, two, three and four fifths of the way up
         * the shelf, so each band holds something and none holds nearly
         * everything. None for a handful of products or a shelf at one price.
         */
        fun of(products: List<Product>): List<PriceBand> {
            val prices = products.map { it.lowestPrice }.sorted()
            if (prices.size < FLOOR) return emptyList()
            val cuts = mutableListOf<Double>()
            for (share in listOf(0.2, 0.4, 0.6, 0.8)) {
                val price = prices[minOf(prices.size - 1, (share * prices.size).toInt())]
                // The first of two equally near, as the web's reduce keeps it.
                val nearest = LADDER.minBy { kotlin.math.abs(it - price) }
                if (nearest > prices.first() && nearest < prices.last() && nearest !in cuts) cuts += nearest
            }
            if (cuts.isEmpty()) return emptyList()
            val bands = listOf(PriceBand(null, cuts.first())) + cuts.zipWithNext { low, high -> PriceBand(low, high) } + PriceBand(cuts.last(), null)
            return bands.filter { band -> prices.any(band::holds) }
        }
    }
}

/**
 * How many products an answer would leave, given everything ticked in the
 * *other* groups — `facetCounts`, rule for rule: with Samsung ticked, "256 GB
 * (4)" is four Samsungs, and the brands' own counts are still every brand's.
 * The offers are asked together, "On offer" with "In stock" ticked being what
 * is both. `products` is what `Facets` was given.
 */
class FacetCounts(private val products: List<Product>, private val filters: BrowseFilters) {
    /**
     * One group's counts, by its answers' values — asked once for a group that
     * is drawn. The offers are `stock`, `offer` and `express`, and a price band
     * is its `id`.
     */
    fun of(key: FilterGroupKey, bands: List<PriceBand> = emptyList()): Map<String, Int> {
        if (key == FilterGroupKey.Offers) {
            fun left(asked: BrowseFilters) = products.count(asked::admits)
            return mapOf("stock" to left(filters.copy(inStock = true)), "offer" to left(filters.copy(onOffer = true)), "express" to left(filters.copy(express = true)))
        }
        val shelf = products.filter(FilterGroups.clear(key, filters)::admits)
        if (key == FilterGroupKey.Price) return bands.associate { band -> band.id to shelf.count { band.holds(it.lowestPrice) } }
        return shelf.flatMap { values(it, key) }.groupingBy { it }.eachCount()
    }

    companion object {
        /** What a product answers for one group. */
        fun values(product: Product, key: FilterGroupKey): List<String> = when (key) {
            FilterGroupKey.Brand -> listOfNotNull(product.brand)
            FilterGroupKey.Seller -> listOfNotNull(product.vendor)
            FilterGroupKey.Speed -> listOfNotNull(product.deliverySpeed)
            FilterGroupKey.Rating -> listOf(1, 2, 3, 4).filter { product.stars >= it }.map { it.toString() }
            FilterGroupKey.Offers, FilterGroupKey.Price -> emptyList()
            is FilterGroupKey.Spec -> product.facts[key.key].orEmpty()
            is FilterGroupKey.Option -> product.options.firstOrNull { it.name == key.name }?.values.orEmpty().distinct()
        }
    }
}

/** A group of filters: what one chip names and its sheet draws — the web's `FilterGroupKey`, less the department. */
sealed class FilterGroupKey(val id: String) {
    data object Offers : FilterGroupKey("offers")
    data object Brand : FilterGroupKey("brand")
    data object Price : FilterGroupKey("price")
    data object Rating : FilterGroupKey("rating")
    data object Seller : FilterGroupKey("seller")
    data object Speed : FilterGroupKey("speed")

    /** One of a subcategory's own rows, by its key. */
    data class Spec(val key: String) : FilterGroupKey("spec:$key")
    data class Option(val name: String) : FilterGroupKey("option:$name")

    /** What its chip says — short where the group's own name is long. */
    fun chipLabelKey(): String? = when (this) {
        Offers -> "browse.chipOffers"
        Brand -> "browse.chipBrand"
        Price -> "browse.price"
        Rating -> "browse.chipRating"
        Seller -> "browse.seller"
        Speed -> "browse.deliverySpeed"
        is Spec, is Option -> null
    }

    /** Its full name, over its sheet and its part of every filter's sheet. */
    fun titleKey(): String? = when (this) {
        Offers -> "browse.offers"
        Rating -> "browse.rating"
        Brand -> "browse.brand"
        else -> chipLabelKey()
    }
}

/** The groups that can narrow a page, in the chip row's order, each with how many of its values are ticked — `filterGroups`. */
object FilterGroups {
    data class Group(val key: FilterGroupKey, val active: Int)

    fun of(facets: Facets, filters: BrowseFilters): List<Group> {
        val groups = mutableListOf<Group>()
        val offers = (if (filters.inStock) 1 else 0) + (if (filters.onOffer) 1 else 0) + (if (filters.express) 1 else 0)
        if (offers > 0 || facets.narrows(facets.inStock) || facets.narrows(facets.onOffer) || facets.narrows(facets.express)) {
            groups += Group(FilterGroupKey.Offers, offers)
        }
        if (filters.brands.isNotEmpty() || facets.narrows(facets.brands)) groups += Group(FilterGroupKey.Brand, filters.brands.size)
        val priced = filters.minPrice != null || filters.maxPrice != null
        if (priced || facets.priceBounds != null) groups += Group(FilterGroupKey.Price, if (priced) 1 else 0)
        if (filters.minRating != null || facets.ratings.isNotEmpty()) groups += Group(FilterGroupKey.Rating, if (filters.minRating == null) 0 else 1)
        if (filters.sellers.isNotEmpty() || facets.narrows(facets.sellers)) groups += Group(FilterGroupKey.Seller, filters.sellers.size)
        if (filters.speeds.isNotEmpty() || facets.narrows(facets.speeds)) groups += Group(FilterGroupKey.Speed, filters.speeds.size)
        // A subcategory's own filters, every one, so its page shows them all;
        // the ones that can narrow it, and any already ticked, first.
        val (first, later) = facets.specs.partition { it.narrows || !filters.specs[it.field.key].isNullOrEmpty() }
        val keys = (first + later).map { it.field.key }.toMutableList()
        for ((key, values) in filters.specs.toSortedMap()) if (values.isNotEmpty() && key !in keys) keys += key
        for (key in keys) groups += Group(FilterGroupKey.Spec(key), filters.specs[key]?.size ?: 0)
        val names = facets.options.map { it.name }.toMutableList()
        for ((name, values) in filters.options.toSortedMap()) if (values.isNotEmpty() && name !in names) names += name
        for (name in names) groups += Group(FilterGroupKey.Option(name), filters.options[name]?.size ?: 0)
        return groups
    }

    /**
     * Every group in the order the Filter sheet lists them — `panelGroups`: the
     * brand and the price most narrowing starts with, the subcategory's own
     * filters that can change this page, then the store, the offers, the stars,
     * the delivery and the sellers' own options, and last the filters nothing
     * here answers yet, which are there to be found and not to be scrolled past.
     */
    fun panel(groups: List<Group>, facets: Facets): List<Group> {
        val silent = facets.specs.filterNot { it.narrows }.map { it.field.key }.toSet()
        fun isQuiet(group: Group) = group.active == 0 && (group.key as? FilterGroupKey.Spec)?.key in silent
        fun named(key: FilterGroupKey) = groups.filter { it.key == key }
        return named(FilterGroupKey.Brand) + named(FilterGroupKey.Price) +
            groups.filter { it.key is FilterGroupKey.Spec && !isQuiet(it) } +
            named(FilterGroupKey.Seller) + named(FilterGroupKey.Offers) + named(FilterGroupKey.Rating) + named(FilterGroupKey.Speed) +
            groups.filter { it.key is FilterGroupKey.Option } + groups.filter(::isQuiet)
    }

    /** One group's values taken off — its sheet's Clear. */
    fun clear(key: FilterGroupKey, filters: BrowseFilters): BrowseFilters = when (key) {
        FilterGroupKey.Offers -> filters.copy(inStock = false, onOffer = false, express = false)
        FilterGroupKey.Brand -> filters.copy(brands = emptySet())
        FilterGroupKey.Price -> filters.copy(minPrice = null, maxPrice = null)
        FilterGroupKey.Rating -> filters.copy(minRating = null)
        FilterGroupKey.Seller -> filters.copy(sellers = emptySet())
        FilterGroupKey.Speed -> filters.copy(speeds = emptySet())
        is FilterGroupKey.Spec -> filters.copy(specs = filters.specs - key.key)
        is FilterGroupKey.Option -> filters.copy(options = filters.options - key.name)
    }

    /** Store, Brand and Price, always, in that order — `MAIN_FILTER_GROUPS`. */
    val MAIN = listOf(FilterGroupKey.Seller, FilterGroupKey.Brand, FilterGroupKey.Price)

    enum class Page { SUBCATEGORY, DEPARTMENT, OTHER }

    private fun ticked(key: FilterGroupKey, filters: BrowseFilters): Int = when (key) {
        FilterGroupKey.Seller -> filters.sellers.size
        FilterGroupKey.Brand -> filters.brands.size
        FilterGroupKey.Price -> if (filters.minPrice == null && filters.maxPrice == null) 0 else 1
        else -> 0
    }

    /**
     * The two rows of chips under a page's title — `chipRows`: `main` is
     * always Store, Brand and Price, whether or not they can narrow yet;
     * `top` is a subcategory's own filters and the sellers' options on its
     * page, nothing on a department's (its subcategories are that row), and
     * the other groups elsewhere.
     */
    fun rows(groups: List<Group>, filters: BrowseFilters, page: Page): Pair<List<Group>, List<Group>> {
        val main = MAIN.map { key -> groups.firstOrNull { it.key == key } ?: Group(key, ticked(key, filters)) }
        val rest = groups.filter { it.key !in MAIN }
        return when (page) {
            Page.DEPARTMENT -> emptyList<Group>() to main
            Page.SUBCATEGORY -> rest.filter { it.key is FilterGroupKey.Spec || it.key is FilterGroupKey.Option } to main
            Page.OTHER -> rest to main
        }
    }

    /** A price box's words read as dinars, Arabic digits and the Arabic decimal mark included; nothing else is a price. */
    fun typedPrice(text: String): Double? {
        val folded = buildString {
            for (char in text.trim()) append(
                when (char) {
                    in '٠'..'٩' -> '0' + (char - '٠')
                    in '۰'..'۹' -> '0' + (char - '۰')
                    '٫' -> '.'
                    else -> char
                },
            )
        }
        val value = folded.toDoubleOrNull() ?: return null
        return value.takeIf { it.isFinite() && it >= 0 }
    }
}
