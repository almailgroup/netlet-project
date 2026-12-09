package com.netlet.marketplace.app

import android.content.SharedPreferences
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json

/**
 * The presents a guest took on this phone — the web's `giftClaims`, the
 * iPhone's `HeldClaims`: a signed-out claim names nobody, so the phone
 * remembers it, says "You are getting this" from it, and sends it with the
 * order that buys it. Kept for the shop's claim hold (`CLAIM_HOLD_DAYS`), the
 * last [MOST] alone.
 */
class HeldGifts(
    private val prefs: SharedPreferences,
    private val holdDays: () -> Int = { 14 },
    private val now: () -> Long = System::currentTimeMillis,
) {
    @Serializable
    data class Claim(val token: String, val productId: String, val at: Long)

    fun all(): List<Claim> {
        val hold = holdDays() * 86_400_000L
        val stored = prefs.getString(KEY, null)?.let { runCatching { json.decodeFromString(ListSerializer(Claim.serializer()), it) }.getOrNull() }.orEmpty()
        return stored.filter { now() - it.at in 0 until hold }
    }

    fun remember(token: String, productId: String) {
        val kept = all().filterNot { it.token == token && it.productId == productId } + Claim(token, productId, now())
        prefs.edit().putString(KEY, json.encodeToString(ListSerializer(Claim.serializer()), kept.takeLast(MOST))).apply()
    }

    fun holds(token: String, productId: String): Boolean = all().any { it.token == token && it.productId == productId }

    companion object {
        const val KEY = "netlet.giftClaims"
        const val MOST = 50
        private val json = Json { ignoreUnknownKeys = true }
    }
}
