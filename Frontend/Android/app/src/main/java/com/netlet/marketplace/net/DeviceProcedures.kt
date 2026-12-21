package com.netlet.marketplace.net

import com.netlet.marketplace.model.DeviceAccessAnswer
import com.netlet.marketplace.model.DeviceAccessReply
import com.netlet.marketplace.model.DeviceCodeSent
import com.netlet.marketplace.model.DeviceDecided
import com.netlet.marketplace.model.DeviceDesk
import com.netlet.marketplace.model.DevicesRemoved
import com.netlet.marketplace.model.SignInsCleared
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.json.JsonElement

/** The owner's Devices page (`devices.*`), the iPhone's `API.deviceDesk` and its neighbours. */
object DeviceApi {
    /** `approve`, `block` (it can never ask again) or `remove` (it is forgotten, and may ask again) — `deviceMove`. */
    @Serializable data class Decision(val id: Int, val decision: String)
    @Serializable data class Rename(val id: Int, val name: String)

    val desk = Procedure.query("devices.desk", DeviceDesk.serializer())
    val waiting = Procedure.query("devices.waiting", Int.serializer())
    val decide = Procedure.mutation("devices.decide", Decision.serializer(), DeviceDecided.serializer())
    val rename = Procedure.mutation("devices.rename", Rename.serializer(), JsonElement.serializer())
    val removeOthers = Procedure.mutation("devices.removeOthers", DevicesRemoved.serializer())
    /** The recent sign-ins hidden from the Devices page; the audit trail keeps them. */
    val clearSignIns = Procedure.mutation("devices.clearSignIns", SignInsCleared.serializer())

    /* The gate an administrator meets on an install the owner has not authorised. */
    @Serializable data class Code(val code: String)

    val access = Procedure.query("devices.access", DeviceAccessAnswer.serializer())
    val request = Procedure.mutation("devices.request", DeviceAccessReply.serializer())
    val codeStart = Procedure.mutation("devices.codeStart", DeviceCodeSent.serializer())
    val codeVerify = Procedure.mutation("devices.codeVerify", Code.serializer(), DeviceAccessReply.serializer())
}
