package com.netlet.marketplace.model

import com.netlet.marketplace.core.Language
import com.netlet.marketplace.net.Api

/**
 * What a shelf is about — the web's `browseShelfInputs`, the iPhone's
 * `ShelfAsk`: a department, one of its subcategories, the refurbished
 * section, the shop's savings, some brands or an occasion. The server looks
 * for it over everything on sale; narrowed on the phone from the shop's
 * newest hundred, a saving, a brand or a season's product older than that was
 * on no page at all.
 */
data class ShelfAsk(
    /** The department's slug; null for the whole shop. */
    val department: String? = null,
    val sub: String? = null,
    val refurbished: Boolean = false,
    val onOffer: Boolean = false,
    val brands: List<String> = emptyList(),
    /** An occasion's address: what the stores tagged for it. */
    val occasion: String? = null,
) {
    /** As the server is asked, saying nothing about what is not narrowed. */
    fun input(first: Int, language: Language) = Api.ProductList(
        first = first,
        collectionHandle = department,
        locale = language.code,
        // The refurbished section is a shop of its own: its own shelf, never the new one narrowed.
        condition = if (refurbished) "refurbished" else null,
        subcategory = sub,
        onOffer = if (onOffer) true else null,
        brands = brands.ifEmpty { null },
        occasions = occasion?.let { listOf(it) },
    )

    /**
     * The second question, for a brand or "On offer" ticked over a page that
     * is not about them: what the whole of its shelf holds of them. Null when
     * nothing asks it.
     */
    fun narrowedBy(filters: BrowseFilters): ShelfAsk? {
        val ticked = filters.brands.sorted().take(MOST_BRANDS)
        val asked = copy(brands = ticked.ifEmpty { brands }, onOffer = onOffer || filters.onOffer)
        return asked.takeIf { it != this }
    }

    companion object {
        /** The most a shelf asks for: the server's own ceiling. */
        const val PAGE = 100

        /** As many brands as the server takes at once. */
        const val MOST_BRANDS = 20

        /** The shop's savings, the deepest first. */
        val DEALS = ShelfAsk(onOffer = true)
    }
}

/**
 * What a page's count says (the web's, the iPhone's `ShelfCount`): a full
 * department "The newest 100 of 143", everything "The newest 100" having no
 * total of its own, anything narrowed or not full how many it shows. It read
 * "100 products" over a department of 143.
 */
sealed class ShelfCount {
    data class Plain(val shown: Int) : ShelfCount()
    data class NewestOf(val shown: Int, val total: Int) : ShelfCount()
    data class Newest(val shown: Int) : ShelfCount()

    companion object {
        /** [whole] while nothing narrows the page; [department] its slug, null for everything. */
        fun line(shown: Int, whole: Boolean, department: String?, totals: Map<String, Int>?): ShelfCount {
            if (!whole || shown < ShelfAsk.PAGE) return Plain(shown)
            if (department == null) return Newest(shown)
            val total = totals?.get(department) ?: return Plain(shown)
            return if (total > shown) NewestOf(shown, total) else Plain(shown)
        }
    }
}
