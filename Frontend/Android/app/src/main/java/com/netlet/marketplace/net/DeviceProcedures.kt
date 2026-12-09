package com.netlet.marketplace.net

import com.netlet.marketplace.model.DeviceDecided
import com.netlet.marketplace.model.DeviceDesk
import com.netlet.marketplace.model.DevicesRemoved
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
}
