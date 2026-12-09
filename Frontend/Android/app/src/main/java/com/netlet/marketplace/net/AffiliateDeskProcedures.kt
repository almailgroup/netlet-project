package com.netlet.marketplace.net

import com.netlet.marketplace.model.AffiliatePage
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonElement

/** NetLet's affiliates desk: every member, searched and narrowed by state, suspended or let back in. */
object AffiliateDeskApi {
    @Serializable data class Query(val page: Int? = null, val status: String? = null, val query: String? = null)
    @Serializable data class Update(val affiliateId: Int, val status: String)

    val list = Procedure.query("affiliates.list", Query.serializer(), AffiliatePage.serializer())
    val update = Procedure.mutation("affiliates.update", Update.serializer(), JsonElement.serializer())
}
