package com.netlet.marketplace.model

import com.netlet.marketplace.core.Language
import com.netlet.marketplace.core.Phrasebook
import kotlinx.serialization.Serializable

/**
 * Warranty and installation (3.1.2) as a seller fills them in —
 * `Shared/commerce/addons.ts` in Kotlin, tested on its own cases
 * (`AddonRulesTest`), and the iPhone's `AddonRules`. On the owner's word: an
 * installation fee of its own, extended warranty plans each with a length and
 * a price, and any other extra, every one named in English and Arabic or named
 * for the seller. The lengths and the ceilings are `portal.json`'s, so the
 * editor cannot offer a length the server refuses.
 */
class AddonRules(
    private val book: Phrasebook,
    val warrantyMonths: List<Int> = listOf(6, 12, 24, 36, 48, 60),
    val maxAddons: Int = 10,
    val nameMax: Int = 160,
) {
    /** One extra as a seller fills it in: the names may be blank, the length is a warranty's alone. */
    data class Draft(
        val kind: String,
        val label: String = "",
        val labelAr: String = "",
        val price: String = "",
        val warrantyMonths: Int? = null,
    )

    enum class Problem(val key: String) {
        PRICE("admin.addonPriceProblem"),
        NAME("admin.addonNameProblem"),
        WARRANTY_LENGTH("admin.warrantyLengthProblem"),
        WARRANTY_TWICE("admin.warrantyTwiceProblem"),
        NAME_LONG("admin.addonNameLongProblem"),
    }

    /** What a save sends for one row (`setAddons`' `addonInput`): the id it came from, so the row is updated where it stands. */
    @Serializable
    data class Input(
        val id: Int? = null,
        val kind: String,
        val label: String,
        val labelAr: String? = null,
        val price: String,
        val warrantyMonths: Int? = null,
    )

    fun isLength(months: Int?): Boolean = months != null && months in warrantyMonths

    /** "2 years", "6 months", counted in the language asked for. */
    fun lengthWords(months: Int, language: Language): String =
        if (months % 12 == 0) book.text("addon.lengthYears", language, mapOf("count" to "${months / 12}"))
        else book.text("addon.lengthMonths", language, mapOf("count" to "$months"))

    /** What an extra is called with no name of its own — `defaultAddonName`. Null for one that needs the seller's words. */
    fun defaultName(kind: String, months: Int?, language: Language): String? = when {
        kind == "installation" -> book.text("addon.installationName", language)
        kind == "warranty" && months != null && isLength(months) ->
            if (months % 12 == 0) book.text("addon.warrantyYearsName", language, mapOf("count" to "${months / 12}"))
            else book.text("addon.warrantyMonthsName", language, mapOf("count" to "$months"))
        else -> null
    }

    /** Whether the stored names are the ones the server wrote for a blank name — `hasDefaultName`. */
    fun hasDefaultName(kind: String, label: String, labelAr: String?, months: Int?): Boolean {
        val en = defaultName(kind, months, Language.EN) ?: return false
        if (label.trim() != en) return false
        val ar = labelAr?.trim().orEmpty()
        return ar.isEmpty() || ar == defaultName(kind, months, Language.AR)
    }

    /** A stored extra as the editor shows it: a default name blank again, so a new length renames the plan — `draftOf`. */
    fun draft(kind: String, label: String, labelAr: String?, price: String, months: Int?): Draft {
        val shown = if (kind in GROUPS) kind else "other"
        val length = if (shown == "warranty" && isLength(months)) months else null
        return if (hasDefaultName(shown, label, labelAr, length)) Draft(shown, price = price, warrantyMonths = length)
        else Draft(shown, label, labelAr.orEmpty(), price, length)
    }

    /** A row the seller added and left blank is an abandoned edit, not an extra. */
    fun isBlank(draft: Draft): Boolean =
        draft.price.isBlank() && draft.label.isBlank() && draft.labelAr.isBlank() &&
            (draft.kind != "warranty" || draft.warrantyMonths == null)

    /** What is wrong with each extra, row by row — `addonProblems`, which the server asks too. */
    fun problems(drafts: List<Draft>): List<List<Problem>> {
        val lengths = mutableSetOf<Int>()
        return drafts.map { draft ->
            val found = mutableListOf<Problem>()
            if (!isPrice(draft.price.trim())) found += Problem.PRICE
            val named = draft.label.isNotBlank() || draft.labelAr.isNotBlank()
            if (draft.label.trim().length > nameMax || draft.labelAr.trim().length > nameMax) found += Problem.NAME_LONG
            if (draft.kind == "other" && !named) found += Problem.NAME
            if (draft.kind == "warranty") {
                val months = draft.warrantyMonths
                if (months != null && isLength(months)) {
                    if (!lengths.add(months)) found += Problem.WARRANTY_TWICE
                } else if (!named) {
                    found += Problem.WARRANTY_LENGTH
                }
            }
            found
        }
    }

    /** The row a save sends: trimmed, the length a warranty's alone. The server names a blank one (`storedAddon`). */
    fun input(stored: Int?, draft: Draft): Input = Input(
        id = stored,
        kind = draft.kind,
        label = draft.label.trim(),
        labelAr = draft.labelAr.trim(),
        price = draft.price.trim(),
        warrantyMonths = if (draft.kind == "warranty") draft.warrantyMonths else null,
    )

    companion object {
        /** The three groups, in the order the editor draws them. */
        val GROUPS = listOf("installation", "warranty", "other")

        /** Up to nine digits, up to three after the point, and above nothing. */
        fun isPrice(text: String): Boolean = PRICE.matches(text) && text.any { it != '0' && it != '.' }

        private val PRICE = Regex("""^\d{1,9}(\.\d{1,3})?$""")
    }
}
