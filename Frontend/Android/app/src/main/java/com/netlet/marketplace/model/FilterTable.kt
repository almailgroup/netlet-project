package com.netlet.marketplace.model

import com.netlet.marketplace.core.Language
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * What every subcategory's page can be filtered by, from `filters.json` — the
 * website's `filterTable` (`Shared/commerce/filterFields.ts`): each filter with
 * the answers it always offers, the words both languages show for them and how
 * they are laid out. A band's edges, a size's unit and a colour's swatch are
 * worked out once there and read here; the app only words a seller's own answer
 * (`label`), by the same rule as the website and the iPhone.
 */
@Serializable
data class FilterTable(
    val fields: List<Field> = emptyList(),
    /** Each page's filters, as places in `fields`, by department and subcategory slug. */
    val pages: Map<String, Map<String, List<Int>>> = emptyMap(),
    val unitsAr: Map<String, String> = emptyMap(),
    val larger: Map<String, Larger> = emptyMap(),
) {
    /** One answer a filter always offers. `value` is what a product's facts carry and is never shown. */
    @Serializable
    data class Answer(
        val value: String,
        val label: String,
        val labelAr: String,
        /** A colour's dot: a hex, `clear` or `multi`. */
        val swatch: String? = null,
    )

    /** Colour dots, a grid of short sizes, or a list. */
    @Serializable
    enum class Look {
        @SerialName("swatches") SWATCHES,
        @SerialName("tiles") TILES,
        @SerialName("list") LIST,
    }

    @Serializable
    data class Field(
        val key: String,
        val label: String,
        val labelAr: String,
        val unit: String? = null,
        /** Other names a seller gives the same thing as a variant's option. */
        val aliases: List<String>? = null,
        val options: List<String>? = null,
        val optionsAr: List<String>? = null,
        val look: Look = Look.LIST,
        val answers: List<Answer> = emptyList(),
    ) {
        fun shown(language: Language): String = if (language == Language.AR) labelAr else label

        /** A filter with one answer, "Yes": a tick, so its chip is its own name — "Noise cancelling", never "Noise cancelling: Yes" (`isTick`). */
        val isTick: Boolean get() = answers.size == 1 && answers[0].value == "Yes"

        fun swatch(value: String): String? = answers.firstOrNull { it.value == value }?.swatch

        /** Every name a variant's option may give this filter, folded. */
        val names: Set<String> get() = (listOf(key, label, labelAr) + aliases.orEmpty()).map(::fold).toSet()
    }

    /** The larger unit a number is said in once it reaches it: 1024 GB is 1 TB. */
    @Serializable
    data class Larger(val unit: String, val per: Double)

    /** The filters a subcategory's page offers, in its order — `filterFieldsFor`. */
    fun page(department: String?, sub: String?): List<Field> {
        if (department == null || sub == null) return emptyList()
        return pages[department]?.get(sub).orEmpty().mapNotNull { fields.getOrNull(it) }
    }

    /**
     * A filter's answer as a page says it — `answerLabel`: the table's own
     * words, one of the row's options, or the seller's own with the row's unit
     * after a number.
     */
    fun label(field: Field, value: String, language: Language): String {
        val arabic = language == Language.AR
        field.answers.firstOrNull { it.value == value }?.let { return if (arabic) it.labelAr else it.label }
        val option = field.options?.indexOf(value) ?: -1
        if (option >= 0) return if (arabic) field.optionsAr?.getOrNull(option) ?: value else value
        val unit = field.unit ?: return value
        val number = value.toDoubleOrNull()?.takeIf { it.isFinite() } ?: return value
        return amount(number, unit, language)
    }

    /** One number with its unit: "128 GB", "1 TB", "1 تيرابايت" — `amountLabel`. */
    fun amount(value: Double, unit: String, language: Language): String {
        val big = larger[unit]?.takeIf { value >= it.per }
        val word = big?.unit ?: unit
        return said(if (big == null) value else value / big.per) + " " + (if (language == Language.AR) unitsAr[word] ?: word else word)
    }

    companion object {
        /** A name compared as a seller might have spelled it: case and spaces aside. */
        fun fold(name: String): String = name.lowercase().split(Regex("\\s+")).filter { it.isNotEmpty() }.joinToString(" ")

        /** Thousands grouped, and a decimal kept only when there is one. */
        fun said(value: Double): String {
            val hundredths = Math.round(value * 100)
            val whole = (hundredths / 100).toString().reversed().chunked(3).joinToString(",").reversed()
            val rest = (hundredths % 100).toString().padStart(2, '0').trimEnd('0')
            return if (rest.isEmpty()) whole else "$whole.$rest"
        }
    }
}
