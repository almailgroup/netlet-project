package com.netlet.marketplace.net

import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.MapSerializer
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject

/** A picture a model drew, as its bytes in base64. */
@Serializable data class DrawnPicture(val mimeType: String = "image/png", val data: String)

/** The subcategories' pictures (`subcategoryPictures.*`), the iPhone's `API.subcategoryPictures` and its neighbours. */
object SubcategoryPictureApi {
    private val pictures = MapSerializer(String.serializer(), String.serializer())

    /** Every picture kept, by `department/subcategory`. */
    val list = Procedure.query("subcategoryPictures.list", pictures)
    /** Whether a model can be asked to draw one now. */
    val drawable = Procedure.query("subcategoryPictures.drawable", Boolean.serializer())
    val draw = Procedure.mutation("subcategoryPictures.draw", JsonElement.serializer(), DrawnPicture.serializer())
    val set = Procedure.mutation("subcategoryPictures.set", JsonElement.serializer(), pictures)

    /** One to draw, sent the department's own art as the style to match; with none, null, which the server asks for by name. */
    fun drawing(department: String, slug: String, reference: Pair<String, String>?): JsonElement = buildJsonObject {
        put("department", JsonPrimitive(department))
        put("slug", JsonPrimitive(slug))
        put("reference", reference?.let { (mimeType, data) -> buildJsonObject { put("mimeType", JsonPrimitive(mimeType)); put("data", JsonPrimitive(data)) } } ?: JsonNull)
    }

    /** A picture kept for a subcategory, or null to take it off. */
    fun setting(department: String, slug: String, path: String?): JsonElement = buildJsonObject {
        put("department", JsonPrimitive(department))
        put("slug", JsonPrimitive(slug))
        put("path", path?.let(::JsonPrimitive) ?: JsonNull)
    }
}
