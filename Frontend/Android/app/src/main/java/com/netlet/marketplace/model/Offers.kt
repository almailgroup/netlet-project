package com.netlet.marketplace.model

import com.netlet.marketplace.core.Money
import kotlinx.serialization.Serializable
import java.time.Instant

/**
 * A price the shopper asked a seller for, or one a store sent to their cart
 * (`offers.list`, `offers.mine`): what was asked, what the seller answered and
 * how long an agreed price stays good. The iPhone's `PriceRequest`.
 */
@Serializable
data class PriceRequest(
    val id: Int,
    /** pending, offered, declined, expired, withdrawn or used. */
    val state: String,
    val productHandle: String? = null,
    val productTitle: String = "",
    val variantTitle: String? = null,
    val vendorName: String = "",
    val listPrice: Money = Money.ZERO,
    val askedPrice: Money = Money.ZERO,
    val offeredPrice: Money? = null,
    val quantity: Int = 1,
    val shopperNote: String? = null,
    val vendorNote: String? = null,
    val expiresAt: String? = null,
    val createdAt: String? = null,
    /** "store" when the store sent this price to the cart unasked (0094). */
    val startedBy: String? = null,
) {
    /** Settled one way or another: a new request may be asked. */
    val settled: Boolean get() = state in SETTLED

    /** The option's name, never a lone "Default". */
    val variantLabel: String? get() = variantTitle?.takeIf { it.isNotBlank() && !it.equals("Default", ignoreCase = true) && !it.equals("Default Title", ignoreCase = true) }

    companion object {
        val SETTLED = setOf("declined", "expired", "withdrawn", "used")

        /** The message key for a state, the web's `STATUS_KEY`. */
        fun stateKey(state: String): String = when (state) {
            "declined" -> "offers.statusDeclined"
            "expired" -> "offers.statusExpired"
            "withdrawn" -> "offers.statusWithdrawn"
            "used" -> "offers.statusUsed"
            "offered" -> "offers.statusOffered"
            else -> "offers.statusPending"
        }

        /**
         * A price as typed, as the server's `amount` takes it — Arabic-Indic
         * digits read as digits and "٫" as the point, at most three decimals —
         * or null when it is not a price above nothing.
         */
        fun typedAmount(text: String): String? {
            val folded = text.trim().map { c ->
                when (c) {
                    in '٠'..'٩' -> '0' + (c - '٠')
                    in '۰'..'۹' -> '0' + (c - '۰')
                    '٫' -> '.'
                    else -> c
                }
            }.joinToString("")
            val fils = Money.parseFils(folded) ?: return null
            return if (fils > 0) Money(fils).amount else null
        }

        /**
         * Whole days an agreed price has left, rounded up and never under one
         * while it lasts — "0 days left" is not something to say of a price
         * still spendable — or null once it has gone (`daysLeft`).
         */
        fun daysLeft(expiresAt: String?, now: Instant = Instant.now()): Int? {
            val expires = expiresAt?.let { runCatching { Instant.parse(it) }.getOrNull() } ?: return null
            val ms = expires.toEpochMilli() - now.toEpochMilli()
            if (ms <= 0) return null
            return maxOf(1, Math.ceil(ms / 86_400_000.0).toInt())
        }
    }
}
