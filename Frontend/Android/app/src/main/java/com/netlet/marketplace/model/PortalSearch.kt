package com.netlet.marketplace.model

import kotlinx.serialization.Serializable

/**
 * The portal's search (`Shared/inventory/portalSearch.ts`): one thing found.
 * Its words are as written; its status is the kind's own value, which
 * `PortalSearchWords` says in the page's language. `path` is the portal page
 * it opens (`/admin/…`), which `PortalPage.parse` routes.
 */
@Serializable
data class PortalHit(
    val kind: String,
    val id: Int,
    val path: String,
    val title: String,
    val titleAr: String? = null,
    val detail: String? = null,
    val photoUrl: String? = null,
    val status: String? = null,
    /** Money in dinars, as the server holds it. */
    val amount: String? = null,
    /** What it was for, drawn struck: an order whose every item was cancelled or sent back. */
    val struck: Boolean = false,
    val date: String? = null,
)

/** One kind's hits: the first `PORTAL_SEARCH_PER_KIND` of `total`, and the desk with the words in its search. */
@Serializable
data class PortalSearchSection(val kind: String, val total: Int, val hits: List<PortalHit>, val seeAll: String)

@Serializable
data class PortalSearchAnswer(val query: String, val sections: List<PortalSearchSection>)

/** `portalSearchTerm` and `asksServer`, from `portal.json`'s `search`. */
object PortalSearchRules {
    /** What was typed, as the search reads it: trimmed, inner spaces made one, cut to the desks' length. */
    fun term(typed: String, max: Int): String {
        val plain = typed.replace(Regex("\\s+"), " ").trim()
        val points = plain.codePoints().toArray()
        return String(points, 0, minOf(points.size, max)).trim()
    }

    /** Whether there is enough typed to ask the server. */
    fun asksServer(typed: String, min: Int, max: Int): Boolean = term(typed, max).codePoints().count() >= min
}
