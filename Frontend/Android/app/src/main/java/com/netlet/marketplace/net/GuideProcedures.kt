package com.netlet.marketplace.net

import com.netlet.marketplace.model.AdminGuide
import com.netlet.marketplace.model.AdminGuidePage
import com.netlet.marketplace.model.GuideContent
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.nullable
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject

/** NetLet's guides desk (`guides.*`), the iPhone's `API.guideList` and its neighbours. */
object GuideApi {
    @Serializable data class Page(val page: Int)
    @Serializable data class Id(val id: Int)
    @Serializable data class Status(val id: Int, val status: String)
    @Serializable data class Topic(val topic: String, val audience: String)
    @Serializable data class StepWords(val title: String, val body: String)

    val list = Procedure.query("guides.list", Page.serializer(), AdminGuidePage.serializer())
    val get = Procedure.query("guides.get", Id.serializer(), AdminGuide.serializer())
    val save = Procedure.mutation("guides.save", JsonElement.serializer(), AdminGuide.serializer())
    val setStatus = Procedure.mutation("guides.setStatus", Status.serializer(), AdminGuide.serializer())
    val delete = Procedure.mutation("guides.delete", Id.serializer(), JsonElement.serializer())
    val aiAvailable = Procedure.query("guides.aiAvailable", Boolean.serializer())
    val draft = Procedure.mutation("guides.draft", Topic.serializer(), GuideContent.serializer())
    val picture = Procedure.mutation("guides.picture", StepWords.serializer(), DrawnPicture.serializer())

    /** What Save sends: a new guide's id and a step with no picture said as null, as the router asks. */
    fun saving(id: Int?, guide: GuideContent): JsonElement = buildJsonObject {
        put("id", id?.let(::JsonPrimitive) ?: JsonNull)
        put("guide", buildJsonObject {
            put("audience", JsonPrimitive(guide.audience))
            put("title", JsonPrimitive(guide.title))
            put("titleAr", JsonPrimitive(guide.titleAr))
            put("summary", JsonPrimitive(guide.summary))
            put("summaryAr", JsonPrimitive(guide.summaryAr))
            put("steps", JsonArray(guide.steps.map { step ->
                buildJsonObject {
                    put("title", JsonPrimitive(step.title))
                    put("titleAr", JsonPrimitive(step.titleAr))
                    put("body", JsonPrimitive(step.body))
                    put("bodyAr", JsonPrimitive(step.bodyAr))
                    put("imageUrl", step.imageUrl?.let(::JsonPrimitive) ?: JsonNull)
                }
            }))
        })
    }
}

/** The shop's own guides (`guides.published`, `guides.bySlug`), the iPhone's `API.guides` and `API.guide`. */
object ShopGuidesApi {
    @Serializable data class Slug(val slug: String)

    val published = Procedure.query("guides.published", kotlinx.serialization.builtins.ListSerializer(com.netlet.marketplace.model.ShopGuideCard.serializer()))
    /** Null for an address that names no published guide. */
    val bySlug = Procedure.query("guides.bySlug", Slug.serializer(), com.netlet.marketplace.model.ShopGuide.serializer().nullable)
}
