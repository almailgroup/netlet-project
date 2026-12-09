package com.netlet.marketplace.net

import com.netlet.marketplace.model.GrantedMembership
import com.netlet.marketplace.model.MembershipPage
import com.netlet.marketplace.model.MembershipReport
import com.netlet.marketplace.model.MembershipTerms
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject

/** NetLet's membership desk: who holds it, granting and ending months, the free-delivery floor and the price in points. */
object MembershipDeskApi {
    @Serializable data class Query(val current: Boolean, val query: String? = null, val page: Int? = null)
    /** An account's email, or its Kuwaiti mobile. */
    @Serializable data class Grant(val account: String, val months: Int, val note: String? = null)
    @Serializable data class PointsPrice(val pointsPerMonth: String)
    @Serializable data class PriceSet(val pointsPerMonth: Int)
    @Serializable data class RowId(val id: Int)

    val list = Procedure.query("membership.list", Query.serializer(), MembershipPage.serializer())
    val terms = Procedure.query("membership.terms", MembershipTerms.serializer())
    val report = Procedure.query("membership.report", MembershipReport.serializer())
    val setTerms = Procedure.mutation("membership.setTerms", JsonElement.serializer(), JsonElement.serializer())
    val setPointsPrice = Procedure.mutation("membership.setPointsPrice", PointsPrice.serializer(), PriceSet.serializer())
    val grant = Procedure.mutation("membership.grant", Grant.serializer(), GrantedMembership.serializer())
    val end = Procedure.mutation("membership.end", RowId.serializer(), JsonElement.serializer())

    /** The floor as Save sends it: an emptied box is a null, which takes the floor away. */
    fun termsInput(freeDeliveryOver: String?): JsonElement = buildJsonObject {
        put("freeDeliveryOver", freeDeliveryOver?.let(::JsonPrimitive) ?: JsonNull)
    }
}

/** A shopper's own membership: what it is, and months bought with points (`membership.mine`, `membership.buy`). */
object ShopperMembershipApi {
    @Serializable data class Buy(val months: Int, val expectPoints: Int)

    val mine = Procedure.query("membership.mine", com.netlet.marketplace.model.MyMembership.serializer())
    val buy = Procedure.mutation("membership.buy", Buy.serializer(), com.netlet.marketplace.model.BoughtMembership.serializer())
}
