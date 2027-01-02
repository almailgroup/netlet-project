package com.netlet.marketplace.model

import com.netlet.marketplace.core.Language
import com.netlet.marketplace.core.Reference
import kotlinx.serialization.Serializable

/**
 * Comparing products side by side — `Shared/commerce/compare.ts` rule for
 * rule, on its own test's cases (`CompareRulesTest`), as the iPhone's
 * `CompareRules` is.
 *
 * At most four, of one department: a phone beside a sofa has no row in
 * common. What is compared is what the sellers recorded, lined up by the
 * schema's key, so "Ram Size: 12" and "12GB" are one row in one unit; a
 * product whose seller said nothing says nothing rather than leaving the row
 * out.
 */
object CompareRules {
    /** The most compared at once (`MAX_COMPARE`). */
    const val MOST = 4
    /** Longer than any product id. */
    private const val LONGEST_ID = 191
    private val ID = Regex("^[A-Za-z0-9_.-]{1,$LONGEST_ID}$")

    /** One product being compared, with its department; "" for one in none. */
    @Serializable
    data class Entry(val id: String, val kind: String)

    data class Added(val list: List<Entry>, val full: Boolean)

    fun entry(product: Product) = Entry(product.id, product.productType.orEmpty())

    /** What a stored list still says, each product once, one department alone (`cleanCompared`). */
    fun clean(stored: List<Entry>): List<Entry> {
        val kind = stored.firstOrNull { it.id.isNotEmpty() && it.id.length <= LONGEST_ID }?.kind ?: return emptyList()
        return stored.filter { it.id.isNotEmpty() && it.id.length <= LONGEST_ID && it.kind == kind }.distinctBy { it.id }.take(MOST)
    }

    /** The list with a product in it, and whether there was no room (`withCompared`). Another department starts a new comparison. */
    fun with(list: List<Entry>, next: Entry): Added = when {
        list.any { it.id == next.id } -> Added(list, false)
        list.isNotEmpty() && list[0].kind != next.kind -> Added(listOf(next), false)
        list.size >= MOST -> Added(list, true)
        else -> Added(list + next, false)
    }

    /** The ids a comparison's link names (`?ids=12,40`), each once (`comparedFromLink`). */
    fun fromLink(value: String?): List<String> =
        value.orEmpty().split(',').map { it.trim() }.filter { ID.matches(it) }.distinct().take(MOST)

    /** A comparison's address on the site (`comparePath`). */
    fun path(ids: List<String>): String = if (ids.isEmpty()) "/compare" else "/compare?ids=" + ids.joinToString(",")

    /** What can be added: the same department, not in it already, each once, the first product's subcategory leading (`compareSuggestions`). */
    fun suggestions(compared: List<Product>, candidates: List<Product>, limit: Int = 8): List<Product> {
        val first = compared.firstOrNull()
        val held = compared.map { it.id }.toSet()
        val fits = candidates.filter { it.id !in held && (first == null || it.productType.orEmpty() == first.productType.orEmpty()) }.distinctBy { it.id }
        val sub = first?.subcategory?.takeIf { it.isNotEmpty() } ?: return fits.take(limit)
        return (fits.filter { it.subcategory == sub } + fits.filter { it.subcategory != sub }).take(limit)
    }

    /** One row: a value per product, in their order, null where its seller recorded none. */
    data class Row(val key: String, val label: String, val values: List<String?>, val differs: Boolean)

    /** "12 GB" and "12GB" are one answer, whoever typed them. */
    private fun same(reference: Reference, value: String) = reference.search.fold(value).filterNot { it.isWhitespace() }

    /** Whether the products answer a row differently, a missing answer being one of them (`rowDiffers`). */
    fun differs(reference: Reference, values: List<String?>): Boolean = values.map { it?.let { said -> same(reference, said) } }.toSet().size > 1

    /** The options first, then every specification row in the order the products name them (`compareRows`). */
    fun rows(reference: Reference, products: List<Product>, language: Language): List<Row> {
        val labels = LinkedHashMap<String, String>()
        val values = HashMap<String, Array<String?>>()
        fun say(key: String, label: String, index: Int, value: String) {
            val text = value.trim()
            if (text.isEmpty()) return
            labels.putIfAbsent(key, label)
            val row = values.getOrPut(key) { arrayOfNulls(products.size) }
            val held = row[index]
            row[index] = when {
                held == null -> text
                same(reference, text) in same(reference, held) -> held
                else -> "$held, $text"
            }
        }
        products.forEachIndexed { index, product ->
            for (option in product.options) if (option.values.isNotEmpty()) {
                say("option:" + reference.search.fold(option.name).trim(), option.name, index, option.values.joinToString(", "))
            }
        }
        products.forEachIndexed { index, product ->
            for (row in SpecRules.rows(reference, product, language)) say(row.key, row.label, index, row.value)
        }
        return labels.map { (key, label) ->
            val said = values.getValue(key).toList()
            Row(key, label, said, differs(reference, said))
        }
    }

    /** Which products cost least, by position; empty when they all cost the same, or there is one (`cheapest`). */
    fun cheapest(products: List<Product>): List<Int> {
        val least = products.minOfOrNull { it.priceRange.min.fils } ?: return emptyList()
        val at = products.indices.filter { products[it].priceRange.min.fils == least }
        return if (at.size == products.size) emptyList() else at
    }
}
