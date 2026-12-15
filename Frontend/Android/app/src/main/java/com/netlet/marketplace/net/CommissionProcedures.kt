package com.netlet.marketplace.net

import com.netlet.marketplace.model.CommissionProposal
import com.netlet.marketplace.model.CommissionProposalPage
import com.netlet.marketplace.model.CommissionStorePage
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.json.JsonElement

/** The commission desk (`commission.*`): stores' proposals and every store's rate. */
object CommissionDeskApi {
    @Serializable data class ProposalQuery(val status: String? = null, val page: Int? = null, val vendorId: Int? = null)
    val proposals = Procedure.query("commission.list", ProposalQuery.serializer(), CommissionProposalPage.serializer())
    /** Accept, or decline with a reason the store reads. */
    @Serializable data class Decide(val proposalId: Int, val accept: Boolean, val note: String? = null)
    val decide = Procedure.mutation("commission.decide", Decide.serializer(), CommissionProposal.serializer())
    val waiting = Procedure.query("commission.waiting", Int.serializer())
    @Serializable data class StoreQuery(val query: String? = null, val page: Int? = null)
    val stores = Procedure.query("commission.stores", StoreQuery.serializer(), CommissionStorePage.serializer())

    /** A store's rate: the fixed amount is always said, null when there is none, so the input is built by hand. */
    fun storeRate(vendorId: Int, percent: String, fixed: String?): JsonElement = kotlinx.serialization.json.buildJsonObject {
        put("vendorId", kotlinx.serialization.json.JsonPrimitive(vendorId))
        put("percent", kotlinx.serialization.json.JsonPrimitive(percent))
        put("fixed", fixed?.let { kotlinx.serialization.json.JsonPrimitive(it) } ?: kotlinx.serialization.json.JsonNull)
    }
    val setStoreRate = Procedure.mutation("inventory.vendors.setCommission", JsonElement.serializer(), JsonElement.serializer())
}
