package com.netlet.marketplace.model

import kotlinx.serialization.Serializable

/** Frequently bought (`frequent.list`): whether the list is open yet, and what is on it. */
@Serializable
data class FrequentList(val ready: Boolean, val items: List<FrequentEntry> = emptyList())

/**
 * One item: the product and the option the shopper buys, the amount they
 * usually take, and today's product — null once it has left the shop.
 */
@Serializable
data class FrequentEntry(val id: Int, val productId: String, val variantId: String, val quantity: Int, val product: Product? = null)

/** Something the shopper has bought before and not put on the list, the most often bought first. */
@Serializable
data class FrequentSuggestion(val productId: String, val variantId: String, val timesBought: Int, val lastQuantity: Int, val product: Product) {
    val id: String get() = "$productId:$variantId"
}

@Serializable
data class FrequentSaved(val id: Int, val quantity: Int)

/** Which options of one product are on the list, and whether the list is open yet (migration 0073). */
@Serializable
data class FrequentForProduct(val ready: Boolean, val entries: List<Entry> = emptyList()) {
    @Serializable
    data class Entry(val id: Int, val variantId: String, val quantity: Int)
}

/** A product the shopper follows (`customer.follows.list`). */
@Serializable
data class ProductFollow(val productId: String, val priceDrop: Boolean = false, val backInStock: Boolean = false)

/** Whether a reminder is emailed as well as sent to the inbox (`customer.follows.reach`). */
@Serializable
data class FollowReach(val email: Boolean = false)

/** `Shared/commerce/frequentItems.ts` in Kotlin, rule for rule, tested on its cases. */
object FrequentRules {
    enum class State { READY, SOLD_OUT, GONE }

    /** The usual amount: a whole number from one to the bag's line ceiling. */
    fun quantity(value: Int, lineCeiling: Int): Int = value.coerceIn(1, lineCeiling)

    /** Gone when the product has left the shop or the option no longer exists; sold out when there is none. */
    fun state(product: Product?, variantId: String): State {
        val variant = product?.variants?.firstOrNull { it.id == variantId } ?: return State.GONE
        return if (variant.availableForSale) State.READY else State.SOLD_OUT
    }

    /**
     * How many one press puts in the bag: the usual amount, held to what there
     * is less what the bag already holds of that option. Zero when there is no room.
     */
    fun addable(usual: Int, maxQuantity: Int, inBag: Int, lineCeiling: Int): Int {
        val room = minOf(lineCeiling, maxQuantity) - inBag
        return maxOf(0, minOf(quantity(usual, lineCeiling), room))
    }
}
