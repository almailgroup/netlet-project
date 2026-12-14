package com.netlet.marketplace.model

import com.netlet.marketplace.core.Money
import kotlinx.serialization.Serializable

/**
 * One seller's goods to one door — what one driver carried
 * (`parcelsForShopper`), with what can be done about it after the door: the
 * iPhone's `Parcel`, field for field.
 */
@Serializable
data class CaredParcel(
    val key: String,
    val vendorName: String? = null,
    val destinationLabel: String? = null,
    val state: String = "",
    val arrivedAt: String? = null,
    val lines: List<Line> = emptyList(),
    val rating: Rating? = null,
    val ratingState: RatingState = RatingState(),
    val claim: Claim? = null,
    /** Why a damage claim cannot be filed now, or null when it can. */
    val claimRefusal: String? = null,
) {
    @Serializable data class Line(val lineId: Int, val productTitle: String, val lineTotal: Money)

    /** The overall and, since 3.4.4, the three parts it is the average of. */
    @Serializable data class Rating(
        val rating: Int,
        val comment: String? = null,
        val speed: Int? = null,
        val condition: Int? = null,
        val conduct: Int? = null,
    )

    /** Whether it can be rated now: open from arrival for a window. */
    @Serializable data class RatingState(val allowed: Boolean = false, val closesAt: String? = null, val reason: String? = null)

    @Serializable data class Claim(
        val id: Int,
        val status: String,
        val claimedAmount: Money,
        val awardedAmount: Money? = null,
        val decisionNote: String? = null,
    )

    /** The most a claim on these lines may ask for: what they were sold for (`claimCeiling`), never a typed figure. */
    fun ceiling(lineIds: Set<Int>): Money = Money(lines.filter { it.lineId in lineIds }.sumOf { it.lineTotal.fils })
}

/** The rules a delivery's rating and a damage report are held to — `deliveryRatings.ts` and `damageClaims.ts`. */
object ParcelCare {
    /** What a delivery is rated on (`RATING_PARTS`), in their order. */
    val PARTS = listOf("speed", "condition", "conduct")

    fun partLabel(part: String) = when (part) {
        "speed" -> "delivery.partSpeed"
        "condition" -> "delivery.partCondition"
        else -> "delivery.partConduct"
    }

    /** The overall stars: the parts' average to a whole star, half up (`overallOf`). */
    fun overall(speed: Int, condition: Int, conduct: Int): Int = kotlin.math.floor((speed + condition + conduct) / 3.0 + 0.5).toInt()

    /** The parcels the order page cares for: arrived, or with a claim on them. */
    fun shown(parcels: List<CaredParcel>): List<CaredParcel> = parcels.filter { it.arrivedAt != null || it.claim != null }

    /** A refusal that is not said under the parcel: an open report and a paid one are already drawn as the claim's state. */
    fun saysRefusal(parcel: CaredParcel): Boolean {
        val refusal = parcel.claimRefusal ?: return false
        return refusal != "claims.alreadyOpen" && refusal != "claims.alreadyPaid" && parcel.arrivedAt != null
    }

    /**
     * Which of a report's boxes the server would refuse, each with its key, in
     * the order they are drawn: the items, the amount (`amountRefusal`, blank
     * claiming what the items were sold for), what happened, and the photo's
     * link (`evidenceRefusal`, https only).
     */
    fun claimProblems(chosen: Set<Int>, amount: String, ceiling: Money, description: String, evidence: String): Map<String, String> {
        val problems = linkedMapOf<String, String>()
        if (chosen.isEmpty()) problems["lines"] = "claims.noLines"
        else ClaimWords.award(amount, ceiling).second?.let { problems["amount"] = it }
        if (description.isBlank()) problems["description"] = "claims.needsDescription"
        if (evidenceProblem(evidence) != null) problems["evidence"] = "claims.badEvidence"
        return problems
    }

    /** `evidenceRefusal`: nothing, or a link that is https. */
    fun evidenceProblem(typed: String): String? {
        val link = typed.trim()
        if (link.isEmpty()) return null
        val ok = runCatching { java.net.URI(link) }.getOrNull()?.let { it.scheme?.lowercase() == "https" && !it.host.isNullOrBlank() } ?: false
        return if (ok) null else "claims.badEvidence"
    }
}
