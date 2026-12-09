package com.netlet.marketplace.net

import com.netlet.marketplace.model.FeatureSwitch
import com.netlet.marketplace.model.PlatformSetting
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.JsonElement

/** The switchboard: every switch, turning one on or off, and the numbers set without a deploy. */
object FeatureApi {
    @Serializable data class SetSwitch(val key: String, val enabled: Boolean)
    @Serializable data class SetSetting(val key: String, val value: String)

    val list = Procedure.query("features.list", ListSerializer(FeatureSwitch.serializer()))
    val set = Procedure.mutation("features.set", SetSwitch.serializer(), JsonElement.serializer())
    val settings = Procedure.query("features.settings", ListSerializer(PlatformSetting.serializer()))
    val setSetting = Procedure.mutation("features.setSetting", SetSetting.serializer(), JsonElement.serializer())
}
