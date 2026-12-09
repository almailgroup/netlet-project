package com.netlet.marketplace.net

import com.netlet.marketplace.model.OccasionDesk
import com.netlet.marketplace.model.OccasionDetail
import com.netlet.marketplace.model.OccasionDraft
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject

/** NetLet's occasions desk (`occasions.*`), the iPhone's `API.occasionDesk` and its neighbours. */
object OccasionApi {
    @Serializable data class Id(val id: Int)
    @Serializable data class Status(val id: Int, val status: String)
    @Serializable data class Hide(val slug: String)
    @Serializable data class Deleted(val ok: Boolean = true)

    val desk = Procedure.query("occasions.list", OccasionDesk.serializer())
    val get = Procedure.query("occasions.get", Id.serializer(), OccasionDetail.serializer())
    val save = Procedure.mutation("occasions.save", JsonElement.serializer(), OccasionDetail.serializer())
    val setStatus = Procedure.mutation("occasions.setStatus", Status.serializer(), OccasionDetail.serializer())
    /** Switch one of the calendar's own occasions off. */
    val hide = Procedure.mutation("occasions.hide", Hide.serializer(), OccasionDetail.serializer())
    val delete = Procedure.mutation("occasions.delete", Id.serializer(), Deleted.serializer())

    private fun orNull(value: String?): JsonElement = value?.let(::JsonPrimitive) ?: JsonNull

    /** What Save sends: a new one's id and a missing picture or day said as null, which the server's `.nullable()` expects. */
    fun saving(id: Int?, draft: OccasionDraft): JsonElement = buildJsonObject {
        put("id", id?.let(::JsonPrimitive) ?: JsonNull)
        put("occasion", buildJsonObject {
            put("slug", JsonPrimitive(draft.slug))
            put("title", JsonPrimitive(draft.title))
            put("titleAr", JsonPrimitive(draft.titleAr))
            put("imageUrl", orNull(draft.imageUrl))
            put("startsOn", orNull(draft.startsOn))
            put("endsOn", orNull(draft.endsOn))
            put("includeTagged", JsonPrimitive(draft.includeTagged))
            put("productIds", JsonArray(draft.productIds.map(::JsonPrimitive)))
        })
    }
}
