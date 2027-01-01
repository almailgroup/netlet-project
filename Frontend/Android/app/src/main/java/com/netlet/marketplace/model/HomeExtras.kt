package com.netlet.marketplace.model

import com.netlet.marketplace.core.Department
import kotlinx.serialization.Serializable

/** A store's 3:1 picture and headline, approved by NetLet (`ads.banners`). */
@Serializable
data class HomeBanner(
    val id: Int,
    val imageUrl: String,
    val headline: String,
    val productHandle: String,
    val storeName: String,
)

/** What the shop recommends, and why (`recommendations.forMe`). */
@Serializable
data class Recommendations(
    val items: List<Item> = emptyList(),
    /** Whether this is about the shopper at all; otherwise nothing is drawn. */
    val personalised: Boolean = false,
    val terms: List<String> = emptyList(),
    val refinedByModel: Boolean = false,
) {
    @Serializable
    data class Item(val product: Product, val reasons: List<Reason> = emptyList())

    @Serializable
    data class Reason(val key: String, val value: String? = null)
}

/**
 * What "Picked for you" says it learnt from, in the page's language — the
 * web's `shownTerm` (`Shared/commerce/tasteWords.ts`) and the iPhone's
 * `TasteWords`. The taste profile keeps a department and a tag as a
 * lower-case key; a term that is a department, or a word that puts a product
 * on exactly one occasion, is said by that department's or occasion's own
 * name, and anything else is a seller's own word and stays as typed.
 */
object TasteWords {
    /** The dictionary key to say a term by, or null to keep it as typed. */
    fun key(term: String, departments: List<Department>, occasions: List<CalendarOccasion>): String? {
        val lowered = term.trim().lowercase()
        departments.firstOrNull { it.name.lowercase() == lowered }?.let { return it.label }
        val folded = OccasionRules.fold(term)
        val matches = occasions.filter { folded in it.keys }
        return matches.singleOrNull()?.label
    }

    /**
     * What a card says it was picked for, named the same way (`shownReason` in
     * tasteWords.ts). A store's name is never looked up: it is a name.
     */
    fun reasonKey(reason: Recommendations.Reason, departments: List<Department>, occasions: List<CalendarOccasion>): String? =
        if (reason.key == "taste.becauseVendor") null else reason.value?.let { key(it, departments, occasions) }
}
