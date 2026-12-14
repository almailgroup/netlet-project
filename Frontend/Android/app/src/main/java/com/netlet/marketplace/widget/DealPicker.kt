package com.netlet.marketplace.widget

import kotlinx.serialization.Serializable
import kotlin.math.roundToInt

/**
 * Which products are today's deals for the home screen widget — the iPhone's
 * `DealPicker` (`NetLetShared/WidgetRules.swift`), apart from the widget so a
 * test can hold it.
 */
object DealPicker {
    /** A product as `commerce.products.list` sends it, read leniently: a field missing or malformed leaves that product out, never the list. */
    @Serializable
    data class Listed(
        val handle: String? = null,
        val title: String? = null,
        val images: List<Picture>? = null,
        val variants: List<Variant>? = null,
    ) {
        @Serializable data class Picture(val url: String? = null)
        @Serializable data class Variant(val price: Amount? = null, val compareAtPrice: Amount? = null, val availableForSale: Boolean? = null)
        @Serializable data class Amount(val amount: String? = null)
    }

    data class Deal(val handle: String, val title: String, val priceFils: Long, val wasFils: Long, val percent: Int, val photo: String?)

    /**
     * The products on offer, deepest saving first and the catalogue's order
     * between equals: each product's best saving among the options that can be
     * bought, rounded as the card's badge rounds it. A was-price is only ever
     * what the server sent, and it sends none a store's discount permit does
     * not cover.
     */
    fun deals(products: List<Listed>): List<Deal> {
        val found = products.mapIndexedNotNull { position, product ->
            val handle = product.handle?.takeIf { it.isNotEmpty() } ?: return@mapIndexedNotNull null
            val title = product.title?.takeIf { it.isNotEmpty() } ?: return@mapIndexedNotNull null
            val best = (product.variants ?: emptyList())
                .filter { it.availableForSale != false }
                .mapNotNull { variant ->
                    val price = fils(variant.price?.amount) ?: return@mapNotNull null
                    val was = fils(variant.compareAtPrice?.amount) ?: return@mapNotNull null
                    if (was <= price || was <= 0) return@mapNotNull null
                    val percent = ((was - price).toDouble() / was * 100).roundToInt()
                    if (percent > 0) Triple(price, was, percent) else null
                }
                .maxByOrNull { it.third } ?: return@mapIndexedNotNull null
            position to Deal(handle, title, best.first, best.second, best.third, product.images?.firstOrNull()?.url)
        }
        return found.sortedWith(compareByDescending<Pair<Int, Deal>> { it.second.percent }.thenBy { it.first }).map { it.second }
    }

    /** "4.750" in whole fils — `Money.parseFils`'s rule — or null. */
    fun fils(text: String?): Long? {
        val trimmed = text?.trim()?.takeIf { it.isNotEmpty() && !it.startsWith("-") } ?: return null
        val parts = trimmed.split(".")
        if (parts.size > 2) return null
        val whole = parts[0]
        fun digits(s: String) = s.isNotEmpty() && s.all { it in '0'..'9' }
        if (!digits(whole) || whole.length > 12) return null
        var fraction = 0L
        if (parts.size == 2) {
            val decimals = parts[1]
            if (!digits(decimals) || decimals.length > 3) return null
            fraction = decimals.padEnd(3, '0').toLong()
        }
        return whole.toLong() * 1000 + fraction
    }

    /** How many deals a widget of this size shows: one, three or four. */
    fun count(size: Size): Int = when (size) {
        Size.SMALL -> 1
        Size.MEDIUM -> 3
        Size.LARGE -> 4
    }

    enum class Size { SMALL, MEDIUM, LARGE }
}
