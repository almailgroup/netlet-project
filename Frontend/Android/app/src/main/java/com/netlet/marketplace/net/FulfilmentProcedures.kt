package com.netlet.marketplace.net

import com.netlet.marketplace.model.Announced
import com.netlet.marketplace.model.FulfilmentCentre
import com.netlet.marketplace.model.FulfilmentPage
import com.netlet.marketplace.model.HeldVariant
import com.netlet.marketplace.model.InboundShipment
import com.netlet.marketplace.model.PackingCharge
import com.netlet.marketplace.model.Packed
import com.netlet.marketplace.model.PickList
import com.netlet.marketplace.model.Received
import com.netlet.marketplace.model.SendableVariant
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/** Fulfilled by NetLet (`fulfilment.*`), the iPhone's procedures in `PortalWarehouse.swift`. */
object FulfilmentApi {
    @Serializable data class VariantSearch(val query: String = "")
    @Serializable data class InboundLine(val variantId: Int, val quantity: Int)
    @Serializable data class Announce(val centreId: Int, val lines: List<InboundLine>, val note: String? = null)
    @Serializable data class ShipmentFilter(val status: String? = null, val page: Int = 1)
    @Serializable data class Count(val lineId: Int, val received: Int)
    @Serializable data class Receipt(val id: Int, val counts: List<Count>)
    @Serializable data class OrderCentre(val orderId: Int, val centreId: Int)
    @Serializable data class VariantRef(val variantId: Int)
    @Serializable data class NewCentre(val name: String, val governorate: String, val addressLine: String)
    @Serializable data class ActiveFlag(val id: Int, val active: Boolean)
    @Serializable data class Id(val id: Int)

    val open = Procedure.query("fulfilment.open", Boolean.serializer())
    val centres = Procedure.query("fulfilment.centres", ListSerializer(FulfilmentCentre.serializer()))
    val sendable = Procedure.query("fulfilment.sendable", VariantSearch.serializer(), ListSerializer(SendableVariant.serializer()))
    val held = Procedure.query("fulfilment.held", DeskApi.PageOnly.serializer(), FulfilmentPage.serializer(HeldVariant.serializer()))
    val shipments = Procedure.query("fulfilment.shipments", ShipmentFilter.serializer(), FulfilmentPage.serializer(InboundShipment.serializer()))
    val charges = Procedure.query("fulfilment.charges", DeskApi.PageOnly.serializer(), FulfilmentPage.serializer(PackingCharge.serializer()))
    val pickList = Procedure.query("fulfilment.pickList", PickList.serializer())
    val announce = Procedure.mutation("fulfilment.announce", Announce.serializer(), Announced.serializer())
    val cancel = Procedure.mutation("fulfilment.cancel", Id.serializer(), JsonElement.serializer())
    val receive = Procedure.mutation("fulfilment.receive", Receipt.serializer(), Received.serializer())
    val markPacked = Procedure.mutation("fulfilment.markPacked", OrderCentre.serializer(), Packed.serializer())
    val returnToSeller = Procedure.mutation("fulfilment.returnToSeller", VariantRef.serializer(), JsonElement.serializer())
    val createCentre = Procedure.mutation("fulfilment.createCentre", NewCentre.serializer(), JsonElement.serializer())
    val setCentreActive = Procedure.mutation("fulfilment.setCentreActive", ActiveFlag.serializer(), JsonElement.serializer())
    val setPackRate = Procedure.mutation("fulfilment.setPackRate", JsonElement.serializer(), JsonElement.serializer())

    /** A centre's packing rate; blank is no fee, which the server takes only as an explicit null. */
    fun packRate(id: Int, rate: String): JsonElement = buildJsonObject {
        put("id", id)
        put("rate", rate.trim().ifEmpty { null }?.let(::JsonPrimitive) ?: JsonNull)
    }
}
