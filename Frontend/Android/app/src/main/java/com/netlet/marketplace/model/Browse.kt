package com.netlet.marketplace.model

import com.netlet.marketplace.app.Shelves
import java.text.Collator
import java.util.Locale

/**
 * Sort and filter on a shelf page — the iPhone's `BrowseFilters`, `Facets`,
 * `FilterGroups` and `SpecValues`, rule for rule, over the products the page
 * already holds: the filters are derived from those products rather than
 * declared, a group that cannot narrow anything is not drawn, and a chip
 * never vanishes from under a shopper who has just used it.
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
    /** A subcategory page's own filters, by the row's key: a row's value and a variant option of the same name are one filter. */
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

    fun admits(product: Product, fields: List<SpecField> = emptyList()): Boolean {
        if (brands.isNotEmpty() && product.brand !in brands) return false
        if (sellers.isNotEmpty() && product.vendor !in sellers) return false
        for ((name, wanted) in options) {
            if (wanted.isEmpty()) continue
            val values = product.options.firstOrNull { it.name == name }?.values.orEmpty()
            if (values.none { it in wanted }) return false
        }
        for ((key, wanted) in specs) {
            if (wanted.isEmpty()) continue
            // A key the page does not know is read as a bare row, never as everything.
            val field = fields.firstOrNull { it.key == key } ?: SpecField(key, key, key)
            if (SpecValues.of(product, field).none { it in wanted }) return false
        }
        if (speeds.isNotEmpty() && product.deliverySpeed !in speeds) return false
        val price = product.priceRange.min.fils / 1000.0
        if (minPrice != null && price < minPrice) return false
        if (maxPrice != null && price > maxPrice) return false
        if (minRating != null && product.stars < minRating) return false
        if (inStock && !product.isAvailable) return false
        if (onOffer && !product.isOnOffer) return false
        if (express && !product.isExpress) return false
        return true
    }
}

/**
 * A product's answer for a specification row — `specValue` and
 * `specValuesOf` in `browse.ts`: digits read as digits, one of the field's own
 * answers in any case or in Arabic as that answer, a number written with the
 * field's unit as the number alone; and a variant option named for the field
 * (its label in either language, its key, or one of its other names) read as
 * the row.
 */
object SpecValues {
    private fun foldDigits(text: String): String = buildString {
        for (char in text) {
            append(
                when (char) {
                    in '٠'..'٩' -> '0' + (char - '٠')
                    in '۰'..'۹' -> '0' + (char - '۰')
                    else -> char
                },
            )
        }
    }

    fun value(field: SpecField, raw: String): String? {
        var value = foldDigits(raw).split(Regex("\\s+")).filter { it.isNotEmpty() }.joinToString(" ")
        if (value.isEmpty()) return null
        val options = field.options.orEmpty()
        if (options.isNotEmpty()) {
            options.firstOrNull { it.lowercase() == value.lowercase() }?.let { return it }
            val arabic = field.optionsAr?.indexOf(value) ?: -1
            if (arabic in options.indices) return options[arabic]
        }
        val unit = field.unit?.lowercase()
        if (unit != null && value.lowercase().endsWith(unit)) {
            val number = value.dropLast(unit.length).trim()
            if (number.lastOrNull()?.isDigit() == true) value = number
        }
        return value
    }

    fun fold(name: String): String = name.trim().lowercase().split(Regex("\\s+")).filter { it.isNotEmpty() }.joinToString(" ")

    fun names(field: SpecField): Set<String> = (listOf(field.key, field.label, field.labelAr) + field.aliases.orEmpty()).map(::fold).toSet()

    fun of(product: Product, field: SpecField): List<String> {
        val values = mutableListOf<String>()
        fun add(raw: String) {
            val read = value(field, raw) ?: return
            if (read !in values) values += read
        }
        for (row in product.attributes) if (row.namespace == SpecRules.SPEC && row.key == field.key) add(row.value)
        val named = names(field)
        for (option in product.options) if (fold(option.name) in named) option.values.forEach(::add)
        return values
    }

    /** A field's values as a shopper reads them: its own answers' order, the numbers rising, or the most common first. */
    fun ordered(field: SpecField, values: List<FacetValue>): List<FacetValue> {
        val options = field.options.orEmpty()
        val numeric = values.isNotEmpty() && values.all { value -> value.value.toDoubleOrNull() != null && value.value.all { it.isDigit() || it == '.' } }
        return values.sortedWith { left, right ->
            val a = options.indexOf(left.value).takeIf { it >= 0 }
            val b = options.indexOf(right.value).takeIf { it >= 0 }
            when {
                a != null || b != null -> (a ?: options.size).compareTo(b ?: options.size)
                numeric -> left.value.toDouble().compareTo(right.value.toDouble())
                left.count != right.count -> right.count.compareTo(left.count)
                else -> left.value.compareTo(right.value, ignoreCase = true)
            }
        }
    }
}

/** One value a filter can take and how many products carry it. */
data class FacetValue(val value: String, val count: Int)

/** The filters worth drawing, derived from the products on the page (`facetsFor`). */
class Facets(products: List<Product>, fields: List<SpecField> = emptyList()) {
    data class Option(val name: String, val values: List<FacetValue>)

    /** One specification row a subcategory filters by, with what its products say. */
    data class Spec(val field: SpecField, val values: List<FacetValue>)

    val total: Int = products.size
    val brands: List<FacetValue> = tally(products.mapNotNull { it.brand })
    val sellers: List<FacetValue> = tally(products.mapNotNull { it.vendor?.takeIf(String::isNotEmpty) })

    /** The shipping bands on the page, fastest first. */
    val speeds: List<FacetValue> = tally(products.mapNotNull { it.deliverySpeed }).sortedBy { SPEED_ORDER.indexOf(it.value).let { at -> if (at < 0) Int.MAX_VALUE else at } }

    val options: List<Option>

    /** A subcategory's own filters, every one in its order whether or not anything on the page says it yet. */
    val specs: List<Spec> = fields.map { field -> Spec(field, SpecValues.ordered(field, tally(products.flatMap { SpecValues.of(it, field) }))) }

    /** The page's cheapest and dearest, whole dinars, for the price range's hint. */
    val priceBounds: Pair<Int, Int>?

    val ratings: List<FacetValue>
    val inStock: Int = products.count { it.isAvailable }
    val onOffer: Int = products.count { it.isOnOffer }
    val express: Int = products.count { it.isExpress }

    init {
        val prices = products.map { it.priceRange.min.fils / 1000.0 }
        priceBounds = if (prices.isEmpty()) null else Math.floor(prices.min()).toInt() to Math.ceil(prices.max()).toInt()
        // An option one of the page's fields reads is that field's filter, not a second chip.
        val fieldNames = fields.flatMap { SpecValues.names(it) }.toSet()
        val names = mutableListOf<String>()
        for (product in products) {
            for (option in product.options) if (option.name !in names && SpecValues.fold(option.name) !in fieldNames) names += option.name
        }
        options = names.map { name -> Option(name, tally(products.flatMap { product -> product.options.firstOrNull { it.name == name }?.values.orEmpty().toSet() })) }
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

        private fun tally(values: List<String>): List<FacetValue> =
            values.groupingBy { it }.eachCount().map { (value, count) -> FacetValue(value, count) }
                .sortedWith(compareByDescending<FacetValue> { it.count }.thenComparator { a, b -> collator.compare(a.value, b.value) })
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
        // A subcategory's own filters, every one, so its page shows them all.
        val keys = facets.specs.map { it.field.key }.toMutableList()
        for ((key, values) in filters.specs.toSortedMap()) if (values.isNotEmpty() && key !in keys) keys += key
        for (key in keys) groups += Group(FilterGroupKey.Spec(key), filters.specs[key]?.size ?: 0)
        val names = facets.options.filter { facets.narrows(it.values) || !filters.options[it.name].isNullOrEmpty() }.map { it.name }.toMutableList()
        for ((name, values) in filters.options.toSortedMap()) if (values.isNotEmpty() && name !in names) names += name
        for (name in names) groups += Group(FilterGroupKey.Option(name), filters.options[name]?.size ?: 0)
        return groups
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

    /** A subcategory's own filters (`filterFields`): its rows, each the department's own field where one has its key. */
    fun pageFields(rules: EditorRules, department: String?, sub: String?): List<SpecField> {
        if (department == null || sub == null) return emptyList()
        val rows = rules.subcategorySchema[department]?.get(sub) ?: return emptyList()
        return rows.map { row -> fieldFor(rules, department, row.key) ?: row }
    }

    /**
     * A department's field by its key — `fieldFor`: its own row, taking a
     * subcategory's other names (a phone's "Capacity" for its storage) where
     * it has none, so a filter finds the option however a seller named it.
     */
    fun fieldFor(rules: EditorRules, department: String, key: String): SpecField? {
        val own = rules.attributeSchema[department]?.firstOrNull { it.key == key }
        val subs = rules.subcategorySchema[department].orEmpty()
        val sub = subs.keys.sorted().firstNotNullOfOrNull { slug -> subs[slug]?.firstOrNull { it.key == key } }
        if (own != null && own.aliases == null && sub?.aliases != null) return own.copy(aliases = sub.aliases)
        return own ?: sub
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
