package com.netlet.marketplace.net

import com.netlet.marketplace.model.CashRecorded
import com.netlet.marketplace.model.DeskMoveResult
import com.netlet.marketplace.model.DeskOrderDetail
import com.netlet.marketplace.model.DeskOrdersPage
import com.netlet.marketplace.model.OwnStore
import com.netlet.marketplace.model.PortalCounts
import com.netlet.marketplace.model.SellerIdentity
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.MapSerializer
import kotlinx.serialization.builtins.nullable
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.json.JsonElement

/**
 * The seller and admin portal's procedures — each the one the web's portal
 * page calls. The server scopes every answer to who is asking, so no store is
 * named here; a hidden button is a courtesy, the server's refusal the rule.
 */
object PortalApi {
    /** A page of the orders desk: a stage of it (`sellerDesk.ts`), the search, and the Kuwaiti days it was placed between. */
    @Serializable
    data class DeskPage(
        val page: Int? = null,
        val view: String? = null,
        val q: String? = null,
        val from: String? = null,
        val to: String? = null,
    )

    @Serializable data class OrderId(val orderId: Int)
    @Serializable data class LineMove(val lineId: Int, val fulfilment: String)
    @Serializable data class OrdersMove(val orderIds: List<Int>, val to: String)

    /** Who is asking, as the portal sees them; a shopper reads as `customer`. */
    val me = Procedure.query("inventory.me", SellerIdentity.serializer())
    /** A store's own name, for the account's seller card. */
    val myStore = Procedure.query("inventory.myStore", OwnStore.serializer().nullable)
    val overview = Procedure.query("inventory.overview", PortalCounts.serializer())
    /** How many orders are in each stage of the reader's desk: the overview's tiles. */
    val deskCounts = Procedure.query("orders.deskCounts", MapSerializer(String.serializer(), Int.serializer()))
    val deskOrders = Procedure.query("orders.forSeller", DeskPage.serializer(), DeskOrdersPage.serializer())
    val deskOrder = Procedure.query("orders.forSellerDetail", OrderId.serializer(), DeskOrderDetail.serializer().nullable)
    val moveLine = Procedure.mutation("orders.setFulfilment", LineMove.serializer(), JsonElement.serializer())
    val moveOrders = Procedure.mutation("orders.moveMany", OrdersMove.serializer(), DeskMoveResult.serializer())
    val recordCash = Procedure.mutation("orders.markCollected", OrderId.serializer(), CashRecorded.serializer())
}
