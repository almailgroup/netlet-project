package com.netlet.marketplace.model

import kotlinx.serialization.Serializable

/** A published guide as the shop lists it (`guides.published`), the iPhone's `GuideCard`. */
@Serializable
data class ShopGuideCard(
    val slug: String,
    /** "shopper" or "seller". */
    val audience: String = "shopper",
    val title: String = "",
    val titleAr: String = "",
    val summary: String = "",
    val summaryAr: String = "",
    val imageUrl: String? = null,
    val stepCount: Int = 0,
)

/** One published guide (`guides.bySlug`), its steps in order. */
@Serializable
data class ShopGuide(
    val slug: String,
    val audience: String = "shopper",
    val title: String = "",
    val titleAr: String = "",
    val summary: String = "",
    val summaryAr: String = "",
    val steps: List<GuideStep> = emptyList(),
)

/**
 * Which of a guide's two words to show (`pickGuideText`): the page's language,
 * else the other one when the page's is blank, so a guide written in one
 * language still says something on the other page.
 */
object GuideText {
    fun pick(arabic: Boolean, en: String, ar: String): String =
        if (arabic) ar.ifBlank { en } else en.ifBlank { ar }

    /** Shopping first, then selling, each only while it has a guide (the iPhone's `GuidesView`). */
    fun groups(cards: List<ShopGuideCard>): List<Pair<String, List<ShopGuideCard>>> =
        listOf("shopper" to "guides.shoppingTitle", "seller" to "guides.sellingTitle")
            .map { (audience, title) -> title to cards.filter { it.audience == audience } }
            .filter { it.second.isNotEmpty() }

    /** A step's words cut into the paragraphs its writer typed. */
    fun paragraphs(body: String): List<String> = body.split('\n').map { it.trim() }.filter { it.isNotEmpty() }
}
