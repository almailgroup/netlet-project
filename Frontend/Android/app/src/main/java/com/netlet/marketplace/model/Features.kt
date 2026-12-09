package com.netlet.marketplace.model

import kotlinx.serialization.Serializable

/** One switch on the shop's switchboard (`features.list`), and why one that reads on may still show nothing (`readinessOf`). */
@Serializable
data class FeatureSwitch(
    val key: String,
    val enabled: Boolean,
    val updatedAt: String? = null,
    val updatedByEmail: String? = null,
    val why: Why? = null,
) {
    /** "blocked" or "note", and the message key that says it. */
    @Serializable data class Why(val kind: String, val reason: String)
}

/**
 * A number an administrator sets without a deploy (`features.settings`): the
 * tax rate, the return window and the referral rates, each with its range.
 */
@Serializable
data class PlatformSetting(
    val key: String,
    val value: String,
    val defaultValue: String,
    val min: Double,
    val max: Double,
    /** "percent" or "days"; absent from a server older than the return window. */
    val unit: String? = null,
    val updatedAt: String? = null,
    val updatedByEmail: String? = null,
) {
    val isDays: Boolean get() = unit == "days"
    val minText: String get() = number(min)
    val maxText: String get() = number(max)

    /** `normaliseSetting`: a percentage with two decimals at most, or a whole number of days, inside the range — or null. */
    fun normalise(text: String): String? {
        val trimmed = text.trim()
        val shape = if (isDays) Regex("^\\d{1,3}$") else Regex("^\\d{1,3}(\\.\\d{1,2})?$")
        if (!shape.matches(trimmed)) return null
        val number = trimmed.toDoubleOrNull() ?: return null
        if (number < min || number > max) return null
        return if (isDays) number.toLong().toString() else String.format(java.util.Locale.ROOT, "%.2f", number)
    }

    private fun number(value: Double) = if (value == Math.rint(value)) value.toLong().toString() else value.toString()
}

/**
 * Each switch's group, name and what turning it off does — the web page's own
 * tables (`GROUP_OF`, `NAMES`, `WHEN_OFF`): a switch the shop adds and this
 * table does not know is still drawn, under Content, by its key's words.
 */
object FeatureWords {
    val GROUPS = listOf(
        "search" to "features.groupSearch",
        "shopping" to "features.groupShopping",
        "tax" to "features.groupTax",
        "afterSale" to "features.groupAfterSale",
        "selling" to "features.groupSelling",
        "content" to "features.groupContent",
    )

    private val GROUP_OF = mapOf(
        "ai" to "search", "assistant" to "search", "recommendations" to "search", "boughtTogether" to "search",
        "voiceSearch" to "search", "photoSearch" to "search",
        "priceOffers" to "shopping", "wishlists" to "shopping", "giftCards" to "shopping", "subscriptions" to "shopping",
        "autoPurchase" to "shopping", "membership" to "shopping", "tryOn" to "shopping", "cashOnDelivery" to "shopping",
        "testPayments" to "shopping",
        "tax" to "tax", "taxAllProducts" to "tax",
        "returns" to "afterSale", "deliveryRatings" to "afterSale", "damageClaims" to "afterSale",
        "ads" to "selling", "affiliates" to "selling", "fulfilment" to "selling",
        "appBanner" to "content", "articles" to "content",
    )

    fun group(key: String): String = GROUP_OF[key] ?: "content"
    fun name(key: String): String = "features.$key"
    fun whenOff(key: String): String = "features.${key}Off"

    /** The settings cards under the switches: a title, a line, and the settings each holds. */
    val CARDS = listOf(
        Triple("tax.settingsTitle", "tax.settingsIntro", listOf("tax.ratePercent")),
        Triple("returns.settingsTitle", "returns.settingsIntro", listOf("returns.windowDays")),
        Triple("settings.title", "settings.intro", listOf("referral.productPercent", "referral.invitePercent")),
    )

    fun settingLabel(key: String): String = when (key) {
        "returns.windowDays" -> "returns.windowDaysLabel"
        "tax.ratePercent" -> "tax.rateLabel"
        "referral.invitePercent" -> "settings.invitePercent"
        else -> "settings.productPercent"
    }

    fun settingHint(key: String): String = when (key) {
        "returns.windowDays" -> "returns.windowDaysHint"
        "tax.ratePercent" -> "tax.rateHint"
        "referral.invitePercent" -> "settings.invitePercentHint"
        else -> "settings.productPercentHint"
    }
}
