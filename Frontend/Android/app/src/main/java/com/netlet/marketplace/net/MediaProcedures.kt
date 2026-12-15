package com.netlet.marketplace.net

import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.builtins.serializer

/**
 * A maker's page read for the images it declares for its product
 * (`media.scanPage`, 3.1.10), the page found from the product's name
 * (`media.findPages`), and whether a model can be asked at all
 * (`media.aiAvailable`) — the iPhone's `PhotoIntake` calls.
 */
object MediaApi {
    @Serializable
    data class MakerPageInput(val url: String)

    @Serializable
    data class MakerCandidate(
        val url: String,
        /** "product" for one the page lists as the product's image, "share" for its share image. */
        val source: String,
    )

    @Serializable
    data class MakerScan(val page: String, val title: String? = null, val candidates: List<MakerCandidate> = emptyList())

    @Serializable
    data class MakerSearchInput(val name: String)

    @Serializable
    data class MakerPage(val url: String, val host: String, val title: String = "")

    val scanPage = Procedure.mutation("media.scanPage", MakerPageInput.serializer(), MakerScan.serializer())
    val findPages = Procedure.mutation("media.findPages", MakerSearchInput.serializer(), ListSerializer(MakerPage.serializer()))

    /** Whether a model can be asked, so finding a page and squaring a photo are drawn only where they work. */
    val aiAvailable = Procedure.query("media.aiAvailable", Boolean.serializer())
}
