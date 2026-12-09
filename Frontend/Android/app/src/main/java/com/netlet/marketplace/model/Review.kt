package com.netlet.marketplace.model

import kotlinx.serialization.Serializable

/**
 * What the shop's checks found in a listing waiting for review
 * (`inventory.products.flags`, `Backend/src/services/productReview.ts`):
 * each finding serious or minor, with a detail where there is one.
 */
@Serializable
data class ReviewFlag(val finding: String, val severity: String = "minor", val detail: String? = null) {
    val serious: Boolean get() = severity == "serious"

    /** The finding's words (the iPhone's `ReviewFlag.label`); a model's concern is anything else. */
    val label: String get() = when (finding) {
        "noImages" -> "admin.flagNoImages"
        "zeroPrice" -> "admin.flagZeroPrice"
        "noCategory" -> "admin.flagNoCategory"
        "thinDescription" -> "admin.flagThinDescription"
        "contactInText" -> "admin.flagContactInText"
        "shoutingTitle" -> "admin.flagShoutingTitle"
        "bannedClaim" -> "admin.flagBannedClaim"
        else -> "admin.flagModelConcern"
    }
}

@Serializable
data class ReviewedProduct(val productId: Int, val flags: List<ReviewFlag> = emptyList(), val attention: Boolean = false)

/** A model's opinion on one listing, asked for one at a time since it costs money. */
@Serializable
data class ModelFlagAnswer(val flag: ReviewFlag? = null, val available: Boolean = false)

@Serializable
data class ModelAvailability(val available: Boolean = false)
