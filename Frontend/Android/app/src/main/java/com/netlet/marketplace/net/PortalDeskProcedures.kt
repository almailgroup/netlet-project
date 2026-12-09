package com.netlet.marketplace.net

import com.netlet.marketplace.model.ReturnCase
import com.netlet.marketplace.model.ReturnReading
import com.netlet.marketplace.model.ReturnReceived
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.builtins.nullable
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.json.JsonElement

/**
 * The portal's desks beyond orders and the catalogue — each the procedure
 * the web's page calls, and the iPhone's `PortalDeskProcedures`. Every
 * answer is scoped by the server to who is asking.
 */
object DeskApi {
    // Returns

    /** Open or every request, and the search: the order's number, the item, the shopper's name or the store. */
    @Serializable data class ReturnFilter(val open: Boolean, val query: String? = null)
    @Serializable data class ReturnId(val requestId: Int)
    @Serializable data class ReturnDecision(val requestId: Int, val approve: Boolean, val reason: String? = null)
    @Serializable data class ReturnReceipt(val requestId: Int, val restock: Boolean)

    val returns = Procedure.query("returns.list", ReturnFilter.serializer(), ListSerializer(ReturnCase.serializer()))
    /** How many wait on this person: the front page's tile. */
    val returnsWaiting = Procedure.query("returns.waiting", Int.serializer())
    val decideReturn = Procedure.mutation("returns.decide", ReturnDecision.serializer(), JsonElement.serializer())
    /** Whether "Read the note with NetLet AI" can be offered (3.5.2). */
    val returnReadAvailable = Procedure.query("returns.readAvailable", Boolean.serializer())
    /** A model's reading of an "other" note; null when none came. */
    val readReturn = Procedure.mutation("returns.read", ReturnId.serializer(), ReturnReading.serializer().nullable)
    val collectReturn = Procedure.mutation("returns.collect", ReturnId.serializer(), JsonElement.serializer())
    val receiveReturn = Procedure.mutation("returns.receive", ReturnReceipt.serializer(), ReturnReceived.serializer())
    val refundPaid = Procedure.mutation("returns.refundPaid", ReturnId.serializer(), JsonElement.serializer())
}
