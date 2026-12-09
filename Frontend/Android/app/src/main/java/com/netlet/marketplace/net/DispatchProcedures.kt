package com.netlet.marketplace.net

import com.netlet.marketplace.model.DeliveryScores
import com.netlet.marketplace.model.DispatchBoard
import com.netlet.marketplace.model.HandoverAnswer
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject

/** The dispatch board (`dispatch.*`), the iPhone's `API.dispatchBoard` and its neighbours. */
object DispatchApi {
    @Serializable data class BoardState(val state: String)
    @Serializable data class Move(val orderId: Int, val key: String, val to: String)
    /** A typed code against an order on the way; `cashReceived` hands a cash order over once the money is in hand. */
    @Serializable data class Handover(val orderId: Int? = null, val code: String? = null, val token: String? = null, val cashReceived: Boolean? = null)

    val board = Procedure.query("dispatch.board", BoardState.serializer(), DispatchBoard.serializer())
    val scores = Procedure.query("dispatch.scores", DeliveryScores.serializer())
    val move = Procedure.mutation("dispatch.move", Move.serializer(), JsonElement.serializer())
    val assign = Procedure.mutation("dispatch.assign", JsonElement.serializer(), JsonElement.serializer())
    val handover = Procedure.mutation("dispatch.handover", Handover.serializer(), HandoverAnswer.serializer())

    /** A driver's live location (3.4.3): theirs alone, shared while they choose to. */
    @Serializable data class Position(val lat: Double, val lng: Double, val accuracy: Double? = null)
    @Serializable data class Sharing(val sharing: Boolean, val recordedAt: String? = null)
    @Serializable data class Kept(val kept: Boolean)
    @Serializable data class Stopped(val success: Boolean = true)

    val mySharing = Procedure.query("dispatch.mySharing", Sharing.serializer())
    val sharePosition = Procedure.mutation("dispatch.sharePosition", Position.serializer(), Kept.serializer())
    val stopSharing = Procedure.mutation("dispatch.stopSharing", Stopped.serializer())

    /** Giving a parcel to a company says which, or null to take it back: the server needs the key. */
    fun assignment(orderId: Int, key: String, courierId: Int?): JsonElement = buildJsonObject {
        put("orderId", JsonPrimitive(orderId))
        put("key", JsonPrimitive(key))
        put("courierId", courierId?.let(::JsonPrimitive) ?: JsonNull)
    }
}
