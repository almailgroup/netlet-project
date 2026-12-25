package com.netlet.marketplace.model

import com.netlet.marketplace.core.Language
import kotlinx.serialization.Serializable

/**
 * One picture in the home page's big tile, as NetLet's administrator
 * uploaded it — the web's `HomeBanner` (`Shared/commerce/homeBanner.ts`;
 * named apart from the paid banners' [HomeBanner] here), on the owner's word
 * ("remove the All departments text from the banner … instead let the admin
 * upload images or an image, customized banner"). No defaults, so a missing
 * link or name is always sent as null, which the server asks for by name.
 */
@Serializable
data class FrontBanner(
    /** One of NetLet's own uploads: `/media/<id>.webp`. */
    val picture: String,
    /** A page on the shop it opens; null opens the Categories page. */
    val link: String?,
    val nameEn: String?,
    val nameAr: String?,
) {
    /** What it is called in a language: its own name there, else the other one's (`bannerName`). */
    fun name(language: Language): String? = if (language == Language.AR) nameAr ?: nameEn else nameEn ?: nameAr

    /** Where it opens (`bannerHref`). */
    fun href(rules: FrontBannerRules): String = link ?: rules.defaultLink
}

/**
 * The banner's limits, exported from the shared rule (`portal.json`'s
 * `homeBanner`), and the rule's checks in Kotlin, tested on its own cases.
 */
data class FrontBannerRules(
    val max: Int = 6,
    val aspect: Double = 1.6,
    val maxWidth: Int = 1600,
    val minWidth: Int = 960,
    val linkMax: Int = 180,
    val nameMax: Int = 120,
    val defaultLink: String = "/categories",
    /** The shop's own address, as somebody copies it from the browser. */
    val host: String = "netlet.net",
) {
    /**
     * A link as typed or pasted: empty is none, and a page's whole address on
     * NetLet is read as its page; anything else is left for [linkProblem] to
     * judge (`cleanBannerLink`).
     */
    fun cleanLink(typed: String): String? {
        val value = typed.trim()
        if (value.isEmpty()) return null
        val address = value.replaceFirst(Regex("^https?://", RegexOption.IGNORE_CASE), "").replaceFirst(Regex("^www\\.", RegexOption.IGNORE_CASE), "")
        if (!address.startsWith(host, ignoreCase = true)) return value
        val page = address.drop(host.length)
        return when {
            page.isEmpty() -> "/"
            page.startsWith("/") -> page
            page.startsWith("?") || page.startsWith("#") -> "/$page"
            else -> value
        }
    }

    /** A name as typed: spaces folded, empty is none (`cleanBannerName`). */
    fun cleanName(typed: String): String? = typed.trim().split(Regex("\\s+")).filter { it.isNotEmpty() }.joinToString(" ").ifEmpty { null }

    /** A page on the shop and nothing else (`bannerLinkProblem`). */
    fun linkProblem(link: String?): String? {
        if (link == null) return null
        if (link.length > linkMax) return "homeBanner.badLink"
        if (!link.startsWith("/") || link.startsWith("//")) return "homeBanner.badLink"
        if (link.any { it.isWhitespace() || it == '\\' }) return "homeBanner.badLink"
        return null
    }

    /** A name no longer than the server takes, counted as JavaScript counts it. */
    fun nameProblem(name: String?): String? = if ((name?.length ?: 0) > nameMax) "homeBanner.nameTooLong" else null
}
