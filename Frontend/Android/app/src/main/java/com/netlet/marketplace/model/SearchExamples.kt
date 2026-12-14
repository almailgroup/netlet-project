package com.netlet.marketplace.model

import com.netlet.marketplace.core.Department
import java.util.Locale

/**
 * What the search field offers in turn while it is empty (`CyclingExample`),
 * the iPhone's `HomeShelf.searchExamples`: every one of them true of this shop
 * today — a department with something on sale, a brand it sells, a kind of
 * product on its shelves — taken in turn so the field never says the same
 * sort of thing twice running. A department is named as the page names it
 * (lower case in English); a type a seller typed is offered on the Arabic page
 * only if it is Arabic (the website's `catalogExample`); a brand is a name,
 * offered on both. At most `MOST`.
 */
object SearchExamples {
    /** At most this many examples. */
    const val MOST = 10
    /** How long each example stays, in milliseconds. */
    const val STAY_MS = 2_600L

    fun of(
        products: List<Product>,
        counts: Map<String, Int>?,
        brands: List<BrandCount>,
        departments: List<Department>,
        departmentNamed: (String) -> Department?,
        arabic: Boolean,
        locale: Locale,
        label: (Department) -> String,
    ): List<String> {
        val onSale = departments.filter { department ->
            if (counts != null) (counts[department.slug] ?: 0) > 0
            else products.any { departmentNamed(it.productType.orEmpty())?.slug == department.slug }
        }.map { label(it) }.map { if (arabic) it else it.lowercase(locale) }
        val brandNames = brands.take(6).map { it.name }
        val types = products.mapNotNull { product ->
            val type = product.productType?.trim().orEmpty()
            when {
                type.isEmpty() || departmentNamed(type) != null -> null
                arabic && type.none { it.code in 0x0600..0x06FF } -> null
                else -> if (arabic) type else type.lowercase(locale)
            }
        }
        val lists = listOf(onSale, brandNames, types)
        val seen = HashSet<String>()
        val turns = mutableListOf<String>()
        for (index in 0 until (lists.maxOfOrNull { it.size } ?: 0)) {
            for (list in lists) {
                if (index >= list.size) continue
                val word = list[index]
                if (seen.add(word.lowercase(locale))) turns += word
            }
        }
        return turns.take(MOST)
    }
}
