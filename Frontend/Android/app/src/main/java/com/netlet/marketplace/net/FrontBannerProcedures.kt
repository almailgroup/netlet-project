package com.netlet.marketplace.net

import com.netlet.marketplace.model.FrontBanner
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject

/** The home page's banner (`homeBanner.*`), the iPhone's `API.frontBanners` and `API.setFrontBanners`. */
object FrontBannerApi {
    private val banners = ListSerializer(FrontBanner.serializer())

    /** The pictures in the big tile, in their order; none shows NetLet's own. */
    val list = Procedure.query("homeBanner.list", banners)
    val set = Procedure.mutation("homeBanner.set", JsonElement.serializer(), banners)

    /** The whole list to keep, each missing link or name sent as null, which the server asks for by name. */
    fun setting(list: List<FrontBanner>): JsonElement = buildJsonObject {
        put("banners", JsonArray(list.map { banner ->
            buildJsonObject {
                put("picture", JsonPrimitive(banner.picture))
                put("link", banner.link?.let(::JsonPrimitive) ?: JsonNull)
                put("nameEn", banner.nameEn?.let(::JsonPrimitive) ?: JsonNull)
                put("nameAr", banner.nameAr?.let(::JsonPrimitive) ?: JsonNull)
            }
        }))
    }
}
