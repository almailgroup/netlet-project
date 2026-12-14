package com.netlet.marketplace.model

import com.netlet.marketplace.core.Department
import com.netlet.marketplace.core.Money
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Locale

/** The iPhone's `searchExamples`: only what is true of the shop, one sort of thing after another, at most ten. */
class SearchExamplesTest {
    private val departments = listOf(
        Department(slug = "electronics", name = "Electronics", nameAr = "الإلكترونيات", label = "category.electronics"),
        Department(slug = "style", name = "Style", nameAr = "الأزياء", label = "category.style"),
        Department(slug = "beauty", name = "Beauty", nameAr = "الجمال", label = "category.beauty"),
    )
    private val labels = mapOf(
        "en" to mapOf("category.electronics" to "Electronics", "category.style" to "Style", "category.beauty" to "Beauty"),
        "ar" to mapOf("category.electronics" to "الإلكترونيات", "category.style" to "الأزياء", "category.beauty" to "الجمال"),
    )

    private fun product(id: String, type: String?) = Product(
        id = id, handle = "p$id", title = "Product $id", productType = type,
        priceRange = PriceRange(Money(1_000), Money(1_000)),
    )

    private fun examples(products: List<Product>, counts: Map<String, Int>?, brands: List<String>, arabic: Boolean) =
        SearchExamples.of(
            products, counts, brands.map { BrandCount(it, 3) }, departments,
            { name -> departments.firstOrNull { it.name.equals(name, ignoreCase = true) } },
            arabic, Locale.forLanguageTag(if (arabic) "ar" else "en"),
        ) { labels[if (arabic) "ar" else "en"]!!.getValue(it.label) }

    @Test fun takesADepartmentABrandAndAKindInTurn() {
        val products = listOf(product("1", "Electronics"), product("2", "Headphones"), product("3", "Lamps"))
        val shown = examples(products, mapOf("electronics" to 4, "style" to 2, "beauty" to 0), listOf("Philips", "Samsung"), arabic = false)
        assertEquals(listOf("electronics", "Philips", "headphones", "style", "Samsung", "lamps"), shown)
    }

    @Test fun aDepartmentWithNothingOnSaleIsNotOffered() {
        val shown = examples(emptyList(), mapOf("electronics" to 0, "style" to 1), emptyList(), arabic = false)
        assertEquals(listOf("style"), shown)
    }

    @Test fun beforeTheCountsTheShelfSaysWhichDepartmentsHaveSomething() {
        val shown = examples(listOf(product("1", "Beauty")), null, emptyList(), arabic = false)
        assertEquals(listOf("beauty"), shown)
    }

    @Test fun onTheArabicPageADepartmentIsItsArabicNameAndOnlyArabicKindsAreOffered() {
        val products = listOf(product("1", "Headphones"), product("2", "سماعات"))
        val shown = examples(products, mapOf("electronics" to 1), listOf("Philips"), arabic = true)
        assertEquals(listOf("الإلكترونيات", "Philips", "سماعات"), shown)
    }

    @Test fun nothingIsSaidTwiceAndAtMostTen() {
        val products = (1..20).map { product("$it", "Kind $it") } + product("99", "Philips")
        val shown = examples(products, mapOf("electronics" to 1), listOf("Philips"), arabic = false)
        assertEquals(1, shown.count { it.equals("philips", ignoreCase = true) })
        assertEquals(SearchExamples.MOST, shown.size)
        assertTrue(shown.first() == "electronics")
    }

    @Test fun anEmptyShopOffersNothing() {
        assertEquals(emptyList<String>(), examples(emptyList(), emptyMap(), emptyList(), arabic = false))
    }
}
