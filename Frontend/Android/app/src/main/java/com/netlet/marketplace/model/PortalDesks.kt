package com.netlet.marketplace.model

import com.netlet.marketplace.core.Money
import kotlinx.serialization.Serializable

/**
 * A return or exchange on the seller's desk (`returns.list`), with the acts the
 * server says it may take next (`returnActions` in
 * `Shared/commerce/returnRequests.ts`) — the page offers only those, so it can
 * never draw a button the API refuses. The iPhone's `ReturnCase`.
 */
@Serializable
data class ReturnCase(
    val id: Int,
    val reference: String,
    val productTitle: String,
    val quantity: Int = 1,
    val lineTotal: Money,
    val vendorName: String? = null,
    val kind: String,
    val reason: String,
    val note: String? = null,
    val status: String,
    val decidedBy: String? = null,
    val declineReason: String? = null,
    val refundAmount: Money? = null,
    val refundPaidAt: String? = null,
    val replacementReference: String? = null,
    val destination: Destination? = null,
    val contactName: String? = null,
    val contactPhone: String? = null,
    val addressLine: String? = null,
    val createdAt: String,
    val actions: List<String> = emptyList(),
    /** What a model read in an "other" note, and its suggestion (3.5.2) — a reading, never a decision. */
    val aiSummary: String? = null,
    val aiSuggestion: String? = null,
    /** The seller's answer while NetLet confirms it, or after. */
    val vendorResponse: String? = null,
) {
    @Serializable data class Destination(val addressLine: String? = null)

    /** In `review`, the decline reason is the seller's proposal (`sellerProposal`). */
    val proposal: String? get() = if (status == "review") (if (declineReason == null) "approve" else "decline") else null

    /** Where to collect it from: a line sent elsewhere is collected from there. */
    val collectFrom: String
        get() = listOfNotNull(contactName, contactPhone, destination?.addressLine ?: addressLine).filter { it.isNotBlank() }.joinToString(" · ")
}

/** What receiving a return came to (`returns.receive`): a refund, or an exchange sent out as a new order. */
@Serializable
data class ReturnReceived(val outcome: String, val replacementReference: String? = null, val refundAmount: Money? = null)

/** A model's reading of an "other" note, asked again from the desk (`returns.read`). */
@Serializable
data class ReturnReading(val summary: String, val suggestion: String)

/** The returns desk's words, by the server's own codes — the iPhone's `ReturnWords`. */
object ReturnWords {
    fun reason(reason: String) = when (reason) {
        "damaged" -> "returns.reasonDamaged"
        "defective" -> "returns.reasonDefective"
        "wrongItem" -> "returns.reasonWrongItem"
        "notAsDescribed" -> "returns.reasonNotAsDescribed"
        "tooSmall" -> "returns.reasonTooSmall"
        "tooLarge" -> "returns.reasonTooLarge"
        "changedMind" -> "returns.reasonChangedMind"
        else -> "returns.reasonOther"
    }

    fun suggestion(suggestion: String) = when (suggestion) {
        "decline" -> "returns.suggestDecline"
        "exchange" -> "returns.suggestExchange"
        else -> "returns.suggestApprove"
    }

    fun status(status: String) = when (status) {
        "review" -> "returns.statusReview"
        "approved" -> "returns.statusApproved"
        "declined" -> "returns.statusDeclined"
        "collected" -> "returns.statusCollected"
        "refunded" -> "returns.statusRefunded"
        "exchanged" -> "returns.statusExchanged"
        "cancelled" -> "returns.statusCancelled"
        else -> "returns.statusRequested"
    }

    fun tone(status: String) = when (status) {
        "requested", "review" -> "warning"
        "approved", "collected" -> "navy"
        "refunded", "exchanged" -> "good"
        "declined" -> "danger"
        else -> "neutral"
    }
}
