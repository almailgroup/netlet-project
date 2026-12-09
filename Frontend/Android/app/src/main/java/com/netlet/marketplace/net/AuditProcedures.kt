package com.netlet.marketplace.net

import com.netlet.marketplace.model.AuditPage
import com.netlet.marketplace.model.SellerChanges
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonElement

/** The audit trail: a page of it narrowed by area, store and words; what the sellers changed; and marking that read. */
object AuditApi {
    @Serializable data class Query(val area: String? = null, val vendorId: Int? = null, val query: String? = null, val page: Int? = null)
    @Serializable data class Limit(val limit: Int)

    val page = Procedure.query("inventory.auditPage", Query.serializer(), AuditPage.serializer())
    val sellerChanges = Procedure.query("inventory.sellerChanges", Limit.serializer(), SellerChanges.serializer())
    val markSeen = Procedure.mutation("inventory.markAuditSeen", JsonElement.serializer())
}
