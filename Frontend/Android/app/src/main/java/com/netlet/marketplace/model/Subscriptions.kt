package com.netlet.marketplace.model

import com.netlet.marketplace.core.Money
import kotlinx.serialization.Serializable

/**
 * A standing order (`subscriptions.mine`): what comes, how often, where, when
 * next or why it is paused, and the price it will never go above without
 * asking. The iPhone's `StandingOrder`.
 */
@Serializable
data class StandingOrder(
    val id: Int,
    val productTitle: String = "",
    val variantTitle: String? = null,
    val productHandle: String? = null,
    val image: String? = null,
    val quantity: Int = 1,
    val intervalWeeks: Int = 1,
    val addressLabel: String? = null,
    /** active, paused or cancelled. */
    val status: String = "active",
    val pausedReason: String? = null,
    val nextRunOn: String? = null,
    val lastRunOn: String? = null,
    val lastOutcome: String? = null,
    val priceCeiling: Money = Money.ZERO,
    val priceNow: Money? = null,
) {
    val variantLabel: String? get() = variantTitle?.takeIf { it.isNotBlank() && !it.equals("Default", ignoreCase = true) && !it.equals("Default Title", ignoreCase = true) }

    val cancelled: Boolean get() = status == "cancelled"

    /** Paused because its price went past what was agreed, and still past it: the one thing to do is accept the new price. */
    val priceRose: Boolean get() = pausedReason == "priceRose" && (priceNow?.let { it > priceCeiling } ?: false)

    /** The changes this order offers, in the order they are drawn; Stop is always last and asks first. */
    val actions: List<String>
        get() = when {
            cancelled -> emptyList()
            else -> buildList {
                if (priceRose) add("acceptPrice")
                if (status == "active") { add("skip"); add("pause") }
                else if (!priceRose && priceNow != null) add("resume")
                add("cancel")
            }
        }

    /** The message key for where it stands. */
    val statusKey: String
        get() = when {
            cancelled -> "subscriptions.stopped"
            status == "paused" -> when (pausedReason) {
                "priceRose" -> "subscriptions.pausedPrice"
                "noAddress" -> "subscriptions.pausedAddress"
                "unavailable" -> "subscriptions.pausedUnavailable"
                "refused" -> "subscriptions.pausedRefused"
                else -> "subscriptions.pausedByYou"
            }
            else -> "subscriptions.next"
        }

    companion object {
        /**
         * The list price less the subscriber's saving, rounded down to the
         * fil — `subscriberPrice`, percent to two places as hundredths so 7.5%
         * stays exact.
         */
        fun subscriberPrice(list: Money, percent: Double): Money {
            if (percent <= 0) return list
            val hundredths = Math.round(percent * 100)
            return Money(list.fils * (10_000 - hundredths) / 10_000, list.currencyCode)
        }

        /** "10", "7.5": a percentage as people write it. */
        fun percentText(percent: Double): String =
            if (percent == Math.rint(percent)) percent.toLong().toString() else "%.1f".format(java.util.Locale.ROOT, percent)
    }
}

@Serializable
data class StartedSubscription(val nextRunOn: String)
