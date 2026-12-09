package com.netlet.marketplace.net

import com.netlet.marketplace.model.CourierDetailsList
import com.netlet.marketplace.model.CourierDraft
import com.netlet.marketplace.model.CourierMember
import com.netlet.marketplace.model.DriverMade
import com.netlet.marketplace.model.ResetSent
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject

/** The delivery companies NetLet works with (`dispatch.couriers.*`), the iPhone's `API.courierDetails` and its neighbours. */
object CourierApi {
    @Serializable data class CourierId(val courierId: Int)
    @Serializable data class Status(val courierId: Int, val status: String)
    @Serializable data class Account(val courierId: Int, val account: String)
    @Serializable data class Member(val courierId: Int, val userId: Int)
    @Serializable data class NewDriver(val courierId: Int, val name: String, val email: String, val password: String)
    @Serializable data class Reset(val courierId: Int, val userId: Int, val locale: String)

    val details = Procedure.query("dispatch.couriers.details", CourierDetailsList.serializer())
    val create = Procedure.mutation("dispatch.couriers.create", JsonElement.serializer(), JsonElement.serializer())
    val update = Procedure.mutation("dispatch.couriers.update", JsonElement.serializer(), JsonElement.serializer())
    val setStatus = Procedure.mutation("dispatch.couriers.setStatus", Status.serializer(), JsonElement.serializer())
    val members = Procedure.query("dispatch.couriers.members", CourierId.serializer(), ListSerializer(CourierMember.serializer()))
    val addMember = Procedure.mutation("dispatch.couriers.addMember", Account.serializer(), JsonElement.serializer())
    val removeMember = Procedure.mutation("dispatch.couriers.removeMember", Member.serializer(), JsonElement.serializer())
    val addNewDriver = Procedure.mutation("dispatch.couriers.addNewDriver", NewDriver.serializer(), DriverMade.serializer())
    val sendDriverReset = Procedure.mutation("dispatch.couriers.sendDriverReset", Reset.serializer(), ResetSent.serializer())

    /**
     * The form as the router takes it, a company's id beside its fields for a
     * change. Before 0097 only the four fields the table had are sent, so a
     * company is never refused for a detail the database cannot hold yet; the
     * server reads every blank as nothing.
     */
    fun form(draft: CourierDraft, ready: Boolean, courierId: Int? = null): JsonElement = buildJsonObject {
        courierId?.let { put("courierId", JsonPrimitive(it)) }
        put("name", JsonPrimitive(draft.name.trim()))
        put("nameAr", JsonPrimitive(draft.nameAr))
        put("contactPhone", JsonPrimitive(draft.contactPhone))
        put("contactEmail", JsonPrimitive(draft.contactEmail))
        if (!ready) return@buildJsonObject
        put("contactName", JsonPrimitive(draft.contactName))
        put("addressLine", JsonPrimitive(draft.addressLine))
        if (draft.governorate.isNotEmpty()) put("governorate", JsonPrimitive(draft.governorate))
        put("commercialRegistration", JsonPrimitive(draft.commercialRegistration))
        put("tradeLicence", JsonPrimitive(draft.tradeLicence))
        put("licenceExpiresOn", JsonPrimitive(draft.licenceExpiresOn))
        put("areas", JsonArray(draft.areas.map(::JsonPrimitive)))
        put("vehicles", JsonArray(draft.vehicles.map(::JsonPrimitive)))
        put("workDays", JsonArray(draft.workDays.map(::JsonPrimitive)))
        put("worksFrom", JsonPrimitive(draft.worksFrom))
        put("worksUntil", JsonPrimitive(draft.worksUntil))
        put("collectsCash", JsonPrimitive(draft.collectsCash))
        if (draft.collectsCash) put("cashLimit", JsonPrimitive(draft.cashLimit))
        put("payoutIban", JsonPrimitive(draft.payoutIban))
        put("payoutAccountName", JsonPrimitive(draft.payoutAccountName))
        put("notes", JsonPrimitive(draft.notes))
    }
}
