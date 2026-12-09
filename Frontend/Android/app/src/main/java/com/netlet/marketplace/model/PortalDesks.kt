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

/** A shopper's request for a special price, as the seller answers it (`offers.inbox`). */
@Serializable
data class PriceAsk(
    val id: Int,
    val state: String,
    val productTitle: String,
    val variantTitle: String? = null,
    val vendorName: String? = null,
    val listPrice: Money,
    val askedPrice: Money,
    val offeredPrice: Money? = null,
    val quantity: Int = 1,
    val shopperNote: String? = null,
    val vendorNote: String? = null,
    val createdAt: String,
    /** "store" for a price the store sent to a cart (migration 0094), which the inbox lists as sent rather than asked. */
    val startedBy: String? = null,
) {
    val sentByStore: Boolean get() = startedBy == "store"

    /** The pill's words and tone: an open request waits on the store. */
    val stateKey: String
        get() = if (state == "offered" && sentByStore) "admin.offersSentToCart" else when (state) {
            "pending" -> "admin.offersOpenOnly"
            "offered" -> "admin.offersAnswered"
            "declined" -> "offers.statusDeclined"
            "expired" -> "offers.statusExpired"
            "withdrawn" -> "offers.statusWithdrawn"
            else -> "offers.statusUsed"
        }

    val tone: String get() = when (state) { "pending" -> "warning"; "offered" -> "good"; "used" -> "navy"; else -> "neutral" }
}

@Serializable data class PriceAskCounts(val open: Int, val all: Int)

@Serializable
data class PriceAskPage(val rows: List<PriceAsk>, val total: Int, val page: Int, val pageSize: Int, val counts: PriceAskCounts? = null)

/**
 * One of the store's products in a signed-in shopper's cart
 * (`offers.cartInterest`), naming nobody, with what the store may do about it:
 * `send` a price, `answer` the shopper's own request in Price requests, or say
 * the price they already `held`.
 */
@Serializable
data class CartInterest(
    val lineId: Int,
    val productTitle: String,
    val productTitleAr: String? = null,
    val variantTitle: String = "Default",
    val image: String? = null,
    val quantity: Int = 1,
    val listPrice: Money,
    val addedAt: String,
    val offer: HeldPrice? = null,
    val action: String,
) {
    @Serializable data class HeldPrice(val state: String, val price: Money? = null, val expiresAt: String? = null, val startedBy: String = "shopper")

    fun title(arabic: Boolean) = if (arabic && !productTitleAr.isNullOrBlank()) productTitleAr else productTitle

    /** A lone "Default" names nothing a shopper chose. */
    val variantLabel: String? get() = variantTitle.takeUnless { it.isBlank() || it == "Default" }
}

/** A page of them, and whether migration 0094 is pasted. */
@Serializable
data class CartInterestPage(val rows: List<CartInterest>, val total: Int, val page: Int, val pageSize: Int, val ready: Boolean = true)

@Serializable data class SentCartPrice(val offerId: Int, val expiresAt: String)

/** A store's price for a cart: below the listed price and above nothing, in whole fils (`acceptableStorePrice`). */
object CartInterestRules {
    fun acceptable(typed: String, listed: Money): Boolean {
        val amount = PriceRequest.typedAmount(typed) ?: return false
        val fils = Money.parseFils(amount) ?: return false
        return fils in 1 until listed.fils
    }
}
