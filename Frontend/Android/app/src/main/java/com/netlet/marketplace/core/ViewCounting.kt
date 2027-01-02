package com.netlet.marketplace.core

import android.content.SharedPreferences
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.time.Instant
import java.time.ZoneId

/**
 * Counting a product page's opening for its store (`Shared/commerce/productViews.ts`,
 * migration 0084) — the web's `lib/productViews.ts` and the iPhone's
 * `ViewCounting`. The channel is the app, the source is the page the product
 * was opened from, and the phone keeps the day's list of products it has
 * counted, so the server is told only "a view, and the first today" and never
 * who or which phone.
 */
object ViewCounting {
    const val KEY = "netlet.viewsCounted"

    /** More than anybody opens in a day; past it the oldest are forgotten. */
    const val MOST_KEPT = 400

    private val KUWAIT: ZoneId = ZoneId.of("Asia/Kuwait")
    private val json = Json { ignoreUnknownKeys = true }

    @Serializable
    data class Counted(val day: String, val ids: List<String>)

    /** Whether `id` is new on `day`, and the list with it added — the web's `countToday`. */
    fun countToday(held: Counted?, id: String, day: String): Pair<Boolean, Counted> {
        val list = if (held?.day == day) held.ids else emptyList()
        if (id in list) return false to Counted(day, list)
        return true to Counted(day, (list + id).takeLast(MOST_KEPT))
    }

    /** The Kuwaiti day a moment falls on, `yyyy-MM-dd`. */
    fun kuwaitDay(millis: Long): String = Instant.ofEpochMilli(millis).atZone(KUWAIT).toLocalDate().toString()

    /** The day's list read, `id` marked in it, and whether it was new. */
    fun markCounted(prefs: SharedPreferences, id: String, now: Long = System.currentTimeMillis()): Boolean {
        val held = prefs.getString(KEY, null)?.let { runCatching { json.decodeFromString(Counted.serializer(), it) }.getOrNull() }
        val (first, next) = countToday(held, id, kuwaitDay(now))
        if (first) prefs.edit().putString(KEY, json.encodeToString(Counted.serializer(), next)).apply()
        return first
    }

    /**
     * Where a product page was opened from, read off the route of the page
     * under it — the web's `sourceOfPath` and the iPhone's `ShopPage` kinds:
     * home, search, browse (a department, Categories, Deals), store, product (a
     * related shelf), account (Saved, the cart, orders, the history) or other.
     */
    fun sourceOf(route: String?): String {
        val path = route?.substringBefore('?')?.substringBefore('/') ?: return "other"
        return when (path) {
            "home" -> "home"
            "search" -> "search"
            "categories", "deals", "department", "brands", "brand", "compare", "refurbished", "occasion", "stores" -> "browse"
            "store" -> "store"
            "product" -> "product"
            "profile", "cart", "saved", "orders", "order", "wishlist", "history", "frequent",
            "price-requests", "subscriptions", "auto-purchase", "notices", "returns", "wallet",
            "affiliate", "checkout", "saved-wishlists" -> "account"
            else -> "other"
        }
    }
}
