package com.netlet.marketplace.model

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.doubleOrNull

/** One signal fraud watch noticed: its name, whether it is serious, and the figures behind it. */
@Serializable
data class RiskFlag(
    val signal: String,
    val serious: Boolean = false,
    /** A count or an amount written as a decimal (`Figure` in the iPhone app). */
    val detail: Map<String, JsonPrimitive> = emptyMap(),
)

/** An order judged for fraud (`orders.risk`): low, watch or high, and what was noticed. */
@Serializable data class OrderRisk(val orderId: Int, val risk: String, val flags: List<RiskFlag> = emptyList())

/** One of the newest product reviews, judged for fakes (`orders.reviewWatch`). */
@Serializable
data class ReviewWatchRow(
    val id: Int,
    val productId: Int? = null,
    val productTitle: String,
    val rating: Int,
    val title: String? = null,
    val body: String? = null,
    val reviewerEmail: String? = null,
    val createdAt: String,
    val hidden: Boolean = false,
    val hiddenReason: String? = null,
    val risk: String = "low",
    val flags: List<RiskFlag> = emptyList(),
)

/** One referral, judged for an account inviting itself (`orders.referralWatch`). */
@Serializable
data class ReferralWatchRow(
    val id: Int,
    val referrerEmail: String? = null,
    val referredEmail: String? = null,
    val createdAt: String,
    val qualifiedAt: String? = null,
    val risk: String = "low",
    val flags: List<RiskFlag> = emptyList(),
)

/** A product review the automatic check left for a person (`reviews.waiting`). */
@Serializable
data class WaitingReview(
    val id: Int,
    val productTitle: String,
    val productHandle: String? = null,
    val rating: Int,
    val title: String? = null,
    val body: String? = null,
    val photos: List<String> = emptyList(),
    /** `checking`, `suspicious`, `flagged`, `photos` or `edited` (`HOLD_REASONS`). */
    val reason: String,
    val concern: String? = null,
    val reviewerEmail: String? = null,
    val createdAt: String,
)

@Serializable data class WaitingReviews(val items: List<WaitingReview> = emptyList(), val total: Int = 0)

/** The words for fraud watch: a risk level, a signal with its figures, and why a review waits. */
object FraudWords {
    /** The words for a risk level, as the orders desk says them; low says nothing. */
    fun risk(risk: String): String? = when (risk) {
        "high" -> "admin.riskHigh"
        "watch" -> "admin.riskWatch"
        else -> null
    }

    /** The orders desk's word for an order's signal (`DeskWords.signal`). */
    fun orderSignal(signal: String) = when (signal) {
        "newAccountHighValue" -> "admin.riskNewAccount"
        "addressManyAccounts" -> "admin.riskAddress"
        "rapidOrders" -> "admin.riskRapid"
        "refundHistory" -> "admin.riskRefunds"
        "highValueCash" -> "admin.riskCash"
        "firstOrderLargeQuantity" -> "admin.riskQuantity"
        else -> "admin.riskWatch"
    }

    /** A figure as it reads: a whole count without its decimals, an amount as it came. */
    fun written(value: JsonPrimitive): String {
        if (value.isString) return value.content
        val number = value.doubleOrNull ?: return value.content
        return if (number == Math.rint(number)) number.toLong().toString() else number.toString()
    }

    /** Why a review waits for a person. */
    fun holdKey(reason: String) = when (reason) {
        "suspicious" -> "review.holdSuspicious"
        "flagged" -> "review.holdFlagged"
        "photos" -> "review.holdPhotos"
        "edited" -> "review.holdEdited"
        else -> "review.holdChecking"
    }

    /** A hidden review's reason in words: one waiting for its check carries `held:<reason>`. */
    fun hiddenReasonKey(reason: String): String? =
        if (reason.startsWith("held:")) holdKey(reason.removePrefix("held:").trim().substringBefore(' ')) else null
}
