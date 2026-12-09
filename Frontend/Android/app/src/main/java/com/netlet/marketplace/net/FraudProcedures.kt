package com.netlet.marketplace.net

import com.netlet.marketplace.model.OrderRisk
import com.netlet.marketplace.model.ReferralWatchRow
import com.netlet.marketplace.model.ReviewWatchRow
import com.netlet.marketplace.model.WaitingReviews
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.json.JsonElement

/** Fraud watch: the reviews waiting for a person, the newest reviews and referrals judged, and each order's risk. */
object FraudApi {
    @Serializable data class Desk(val desk: String)
    @Serializable data class OrderIds(val ids: List<Int>)
    @Serializable data class Hide(val reviewId: Int, val hidden: Boolean, val reason: String? = null)

    val waiting = Procedure.query("reviews.waiting", WaitingReviews.serializer())
    val waitingCount = Procedure.query("reviews.waitingCount", Int.serializer())
    val reviewWatch = Procedure.query("orders.reviewWatch", ListSerializer(ReviewWatchRow.serializer()))
    val referralWatch = Procedure.query("orders.referralWatch", ListSerializer(ReferralWatchRow.serializer()))
    val orderRisk = Procedure.query("orders.risk", OrderIds.serializer(), ListSerializer(OrderRisk.serializer()))
    val seen = Procedure.mutation("orders.fraudSeen", Desk.serializer(), JsonElement.serializer())
    val setHidden = Procedure.mutation("reviews.setHidden", Hide.serializer(), JsonElement.serializer())
}
