package com.netlet.marketplace.model

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.netlet.marketplace.core.Language
import com.netlet.marketplace.core.Money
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
 * `facetCounts`, `priceBandsOf`, `filterGroups`, `panelGroups` and `chipRows`,
 * and `filterFields.ts`'s table — on the iPhone's own cases and the demo's ten
 * recorded phones.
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

    private val table = reference.filters

    /** The demo's ten phones, a subcategory's own shelf: what each is, read by the server, travels with it. */
    private fun phones(): List<Product> = runBlocking { client.call(Api.productList, Api.ProductList(first = 100, subcategory = "phones", locale = "en")) }

    @Test fun aSubcategoryHasItsOwnFiltersAndTheThreeBelow() {
        val fields = table.page("electronics", "phones")
        val keys = fields.map { it.key }
        assertEquals(listOf("storage", "ram", "screen", "network", "colour"), keys.take(5))
        assertTrue("a phone is chosen by more than its storage", keys.size >= 12)
        assertTrue("outside a subcategory there are none", table.page(null, "phones").isEmpty())

        val phones = phones()
        assertEquals(10, phones.size)
        val facets = Facets(phones, fields)
        val narrowing = listOf("storage", "ram", "screen", "network", "colour", "os", "processor")
        assertEquals(narrowing, facets.specs.filter { it.narrows }.map { it.field.key })
        assertEquals("the quiet ones keep the table's order after them", narrowing + keys.filter { it !in narrowing }, facets.specs.map { it.field.key })
        assertTrue("a phone's Storage and Colour options are those filters, not chips of their own", facets.options.isEmpty())
        val storage = facets.specs.first { it.field.key == "storage" }
        assertEquals(
            "every size is offered, with how many here are each",
            listOf("64:0", "128:4", "256:6", "512:4", "1024:1"), storage.values.map { "${it.value}:${it.count}" },
        )

        // Even with nothing on the shelf, every filter is there.
        assertEquals(keys, Facets(emptyList(), fields).specs.map { it.field.key })
        val groups = FilterGroups.of(facets, BrowseFilters())
        val (top, main) = FilterGroups.rows(groups, BrowseFilters(), FilterGroups.Page.SUBCATEGORY)
        assertEquals(facets.specs.map { "spec:${it.field.key}" }, top.map { it.key.id })
        assertEquals("Store, Brand and Price, always", FilterGroups.MAIN, main.map { it.key })

        val shelf = FilterGroups.of(Facets(products()), BrowseFilters())
        assertEquals("a department's row is its subcategories", emptyList<FilterGroups.Group>(), FilterGroups.rows(shelf, BrowseFilters(), FilterGroups.Page.DEPARTMENT).first)
        assertFalse(FilterGroups.rows(shelf, BrowseFilters(), FilterGroups.Page.OTHER).first.any { it.key in FilterGroups.MAIN })

        // One ticked stays among the first, so its chip is not carried off by the tick.
        var filters = BrowseFilters(specs = mapOf("sim" to setOf("eSIM")), sellers = setOf("Acme Home"))
        val ticked = FilterGroups.of(facets, filters)
        assertEquals(1, ticked.first { it.key == FilterGroupKey.Spec("sim") }.active)
        assertTrue(ticked.map { it.key.id }.filter { it.startsWith("spec:") }.indexOf("spec:sim") in 0..7)
        assertEquals(1, FilterGroups.rows(ticked, filters, FilterGroups.Page.SUBCATEGORY).second.first().active)
        assertEquals(2, filters.activeCount)
        filters = FilterGroups.clear(FilterGroupKey.Spec("sim"), filters)
        assertNull(filters.specs["sim"])
    }

    /**
     * The number beside an answer is what ticking it would leave with the other
     * filters as they are, its own group aside — `facetCounts`, on the recorded
     * phones and the shared rule's own answers for them.
     */
    @Test fun anAnswerSaysHowManyItWouldLeave() {
        val phones = phones()
        val filters = BrowseFilters(sellers = setOf("Acme Home"), specs = mapOf("storage" to setOf("256")))
        val counts = FacetCounts(phones, filters)
        val storage = counts.of(FilterGroupKey.Spec("storage"), emptyList())
        assertEquals(listOf(0, 1, 3, 3, 1), listOf("64", "128", "256", "512", "1024").map { storage[it] ?: 0 })
        assertEquals(mapOf("iOS" to 1, "Android" to 2), counts.of(FilterGroupKey.Spec("os"), emptyList()))
        assertEquals("its own group does not narrow it", mapOf("Acme Home" to 3, "Gadget Hub" to 2, "NetLet" to 1), counts.of(FilterGroupKey.Seller, emptyList()))
        assertEquals(3, phones.count { filters.admits(it) })

        // A filter nothing answers narrows to nothing, never to everything.
        assertTrue(phones.none { filters.copy(specs = mapOf("nosuchrow" to setOf("1"))).admits(it) })

        // The offers are asked together, and a band counts what its two boxes would show.
        val offers = FacetCounts(phones, BrowseFilters(inStock = true)).of(FilterGroupKey.Offers, emptyList())
        assertEquals(phones.count { it.isAvailable }, offers["stock"] ?: 0)
        assertEquals(phones.count { it.isAvailable && it.isOnOffer }, offers["offer"] ?: 0)
        val bands = PriceBand.of(phones)
        val priced = FacetCounts(phones, BrowseFilters()).of(FilterGroupKey.Price, bands)
        for (band in bands) assertEquals(band.id, phones.count { BrowseFilters(minPrice = band.min, maxPrice = band.max).admits(it) }, priced[band.id] ?: 0)
    }

    /** `priceBandsOf`, on its own cases: cut at round numbers where the shelf's prices are, and none for a handful or a shelf at one price. */
    @Test fun thePriceBandsAreCutWhereThePricesAre() {
        val any = phones().first()
        fun bands(vararg prices: Double) = PriceBand.of(prices.map { price ->
            val money = Money(Math.round(price * 1000))
            any.copy(priceRange = any.priceRange.copy(min = money, max = money))
        }).map { it.id }
        assertEquals(listOf("-200", "200-300", "300-500", "500-"), bands(140.0, 180.0, 210.0, 240.0, 280.0, 320.0, 390.0, 450.0, 620.0, 780.0))
        assertEquals(listOf("-2", "2-5", "5-"), bands(1.5, 2.0, 2.5, 3.9, 4.5, 6.0, 9.9))
        assertEquals(emptyList<String>(), bands(5.0, 10.0, 20.0))
        assertEquals(emptyList<String>(), bands(9.0, 9.0, 9.0, 9.0, 9.0, 9.0))
        assertEquals(listOf("-75", "75-100", "100-200", "200-300", "300-"), PriceBand.of(phones()).map { it.id })
    }

    /**
     * The Filter sheet's list — `panelGroups`: the brand and the price, then
     * what this page answers, then the store and the rest, and last the filters
     * nothing here answers. Nothing is left out or said twice.
     */
    @Test fun theFilterSheetListsWhatNarrowsFirst() {
        val facets = Facets(phones(), table.page("electronics", "phones"))
        val groups = FilterGroups.of(facets, BrowseFilters())
        val panel = FilterGroups.panel(groups, facets).map { it.key.id }
        assertEquals(
            listOf(
                "brand", "price", "spec:storage", "spec:ram", "spec:screen", "spec:network", "spec:colour", "spec:os", "spec:processor",
                "seller", "speed", "spec:batterycapacity", "spec:maincamera", "spec:refreshrate", "spec:sim", "spec:waterresistant",
            ),
            panel,
        )
        assertEquals(groups.map { it.key.id }.sorted(), panel.sorted())
        // A ticked filter is never among the quiet ones.
        val ticked = BrowseFilters(specs = mapOf("waterresistant" to setOf("Yes")))
        val order = FilterGroups.panel(FilterGroups.of(facets, ticked), facets).map { it.key.id }
        assertTrue(order.indexOf("spec:waterresistant") in 0 until order.indexOf("seller"))
    }

    /**
     * An answer in words — `answerLabel`: the table's own in both languages, a
     * size said in its larger unit, a seller's own number with the row's unit,
     * and a filter that is one tick.
     */
    @Test fun aFiltersAnswersAreSaidInWords() {
        val fields = table.page("electronics", "phones")
        val storage = fields.first { it.key == "storage" }
        assertEquals("256 GB", table.label(storage, "256", Language.EN))
        assertEquals("256 جيجابايت", table.label(storage, "256", Language.AR))
        assertEquals("1 TB", table.label(storage, "1024", Language.EN))
        assertEquals("1 تيرابايت", table.label(storage, "1024", Language.AR))
        assertEquals("a seller's own size takes the row's unit", "48 GB", table.label(storage, "48", Language.EN))
        assertEquals(FilterTable.Look.TILES, storage.look)
        assertTrue("an option called Capacity is the storage", "capacity" in storage.names)
        val colour = fields.first { it.key == "colour" }
        assertEquals(FilterTable.Look.SWATCHES, colour.look)
        assertTrue(colour.answers.size > 12)
        val dot = Regex("clear|multi|#[0-9a-fA-F]{6}")
        for (answer in colour.answers) assertTrue("${answer.value} has no dot", dot.matches(answer.swatch.orEmpty()))
        assertTrue(fields.first { it.key == "waterresistant" }.isTick)
        assertFalse(storage.isTick)
        assertEquals("5,000", FilterTable.said(5000.0))
        assertEquals("6.5", FilterTable.said(6.5))

        // Every subcategory's page has filters, each answer said in both languages.
        for ((department, pages) in table.pages) for ((sub, places) in pages) {
            assertTrue("$department/$sub", places.isNotEmpty())
            for (field in table.page(department, sub)) {
                assertTrue("$department/$sub ${field.key}", field.label.isNotEmpty() && field.labelAr.isNotEmpty())
                assertTrue("$department/$sub ${field.key}", field.answers.all { it.label.isNotEmpty() && it.labelAr.isNotEmpty() })
            }
        }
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
