package com.netlet.marketplace.model

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.netlet.marketplace.core.Reference
import com.netlet.marketplace.net.Api
import com.netlet.marketplace.net.DemoTransport
import com.netlet.marketplace.net.TrpcClient
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * The browse pages' sort and filter — `browse.ts`'s `facetsFor`,
 * `filterGroups`, `filterFieldsFor`, `specValue` and `chipRows` — on the
 * iPhone's `testTheFilterChipsFollowTheWebRule` and
 * `testASubcategoryHasItsOwnFiltersAndTheThreeBelow` cases.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class BrowseTest {
    private val assets = ApplicationProvider.getApplicationContext<Context>().assets
    private val reference = Reference.read(assets)
    private val client = TrpcClient("https://netlet.net", DemoTransport(assets))

    private fun products(): List<Product> = runBlocking { client.call(Api.productList, Api.ProductList(first = 24, locale = "en")) }

    @Test fun theFilterChipsFollowTheWebRule() {
        val products = products()
        val groups = FilterGroups.of(Facets(products), BrowseFilters())
        assertFalse(groups.isEmpty())
        assertTrue(groups.all { it.active == 0 })
        assertEquals("a priced shelf can be narrowed by price", 0, groups.first { it.key == FilterGroupKey.Price }.active)
        val order = listOf(FilterGroupKey.Offers, FilterGroupKey.Brand, FilterGroupKey.Price, FilterGroupKey.Rating, FilterGroupKey.Seller, FilterGroupKey.Speed)
        val fixed = groups.map { it.key }.filter { it in order }
        assertEquals("offers, brand and price lead, as the owner's reference has them", order.filter { it in fixed }, fixed)

        var filters = BrowseFilters(onOffer = true, express = true, sellers = setOf("Nobody here"), options = mapOf("Size" to setOf("M")), minPrice = 2.0)
        val ticked = FilterGroups.of(Facets(listOf(products[0])), filters)
        assertEquals(2, ticked.first { it.key == FilterGroupKey.Offers }.active)
        assertEquals("a ticked group stays, though one product cannot be narrowed", 1, ticked.first { it.key == FilterGroupKey.Seller }.active)
        assertEquals(1, ticked.first { it.key == FilterGroupKey.Option("Size") }.active)
        assertEquals(1, ticked.first { it.key == FilterGroupKey.Price }.active)

        filters = FilterGroups.clear(FilterGroupKey.Offers, filters)
        assertFalse(filters.onOffer || filters.express)
        assertEquals("Clear takes off its own group alone", setOf("Nobody here"), filters.sellers)
        filters = FilterGroups.clear(FilterGroupKey.Option("Size"), filters)
        assertNull(filters.options["Size"])
        assertEquals(2, filters.activeCount)
    }

    @Test fun aSubcategoryHasItsOwnFiltersAndTheThreeBelow() {
        val phones = FilterGroups.pageFields(reference.editor, "electronics", "phones")
        assertEquals(listOf("storage", "ram", "screen", "os", "network", "colour"), phones.map { it.key })
        assertTrue("the department's storage takes the subcategory's other names", phones.first().aliases.orEmpty().contains("Capacity"))

        val storage = phones.first { it.key == "storage" }
        val network = phones.first { it.key == "network" }
        assertEquals("128", SpecValues.value(storage, "128GB"))
        assertEquals("256", SpecValues.value(storage, "256 gb"))
        assertEquals("256", SpecValues.value(storage, "٢٥٦"))
        assertEquals("5G", SpecValues.value(network, "5g"))
        assertNull(SpecValues.value(storage, "   "))
        assertTrue(SpecValues.names(storage).contains("capacity"))
        val ordered = SpecValues.ordered(storage, listOf(FacetValue("256", 2), FacetValue("128", 1)))
        assertEquals("numbers rise", listOf("128", "256"), ordered.map { it.value })

        // Even with nothing on the shelf, every filter is there.
        val empty = Facets(emptyList(), phones)
        assertEquals(listOf("storage", "ram", "screen", "os", "network", "colour"), empty.specs.map { it.field.key })
        val (top, main) = FilterGroups.rows(FilterGroups.of(empty, BrowseFilters()), BrowseFilters(), FilterGroups.Page.SUBCATEGORY)
        assertEquals(listOf("spec:storage", "spec:ram", "spec:screen", "spec:os", "spec:network", "spec:colour"), top.map { it.key.id })
        assertEquals("Store, Brand and Price, always", FilterGroups.MAIN, main.map { it.key })

        val shelf = FilterGroups.of(Facets(products()), BrowseFilters())
        assertEquals("a department's row is its subcategories", emptyList<FilterGroups.Group>(), FilterGroups.rows(shelf, BrowseFilters(), FilterGroups.Page.DEPARTMENT).first)
        assertFalse(FilterGroups.rows(shelf, BrowseFilters(), FilterGroups.Page.OTHER).first.any { it.key in FilterGroups.MAIN })

        var filters = BrowseFilters(specs = mapOf("storage" to setOf("128", "256")), sellers = setOf("Acme"))
        assertEquals(3, filters.activeCount)
        assertEquals(1, FilterGroups.rows(FilterGroups.of(empty, filters), filters, FilterGroups.Page.SUBCATEGORY).second.first().active)
        filters = FilterGroups.clear(FilterGroupKey.Spec("storage"), filters)
        assertNull(filters.specs["storage"])
    }

    @Test fun aFilterAdmitsOnlyWhatItNames() {
        val products = products()
        val seller = products.first { !it.vendor.isNullOrEmpty() }.vendor!!
        val bySeller = products.filter { BrowseFilters(sellers = setOf(seller)).admits(it) }
        assertTrue(bySeller.isNotEmpty())
        assertTrue(bySeller.all { it.vendor == seller })
        val cheapest = products.minOf { it.priceRange.min.fils } / 1000.0
        assertTrue("a price floor above every price admits nothing", products.none { BrowseFilters(minPrice = cheapest + 100_000).admits(it) })
        assertTrue("a price ceiling at the cheapest admits it", products.any { BrowseFilters(maxPrice = cheapest).admits(it) })
        assertTrue(products.filter { BrowseFilters(inStock = true).admits(it) }.all { it.isAvailable })
        assertTrue(products.filter { BrowseFilters(onOffer = true).admits(it) }.all { it.isOnOffer })
    }

    @Test fun aPriceIsReadAsTyped() {
        assertEquals(12.5, FilterGroups.typedPrice("12.5")!!, 0.0)
        assertEquals(12.5, FilterGroups.typedPrice("١٢٫٥")!!, 0.0)
        assertEquals(7.0, FilterGroups.typedPrice(" ۷ ")!!, 0.0)
        assertNull(FilterGroups.typedPrice("cheap"))
        assertNull(FilterGroups.typedPrice("-3"))
        assertNull(FilterGroups.typedPrice(""))
    }
}
