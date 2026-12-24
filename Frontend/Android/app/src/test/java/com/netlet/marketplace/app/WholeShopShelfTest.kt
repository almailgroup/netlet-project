package com.netlet.marketplace.app

import com.netlet.marketplace.core.Language
import com.netlet.marketplace.core.Money
import com.netlet.marketplace.model.BrowseFilters
import com.netlet.marketplace.model.CalendarOccasion
import com.netlet.marketplace.model.LiveOccasions
import com.netlet.marketplace.model.OccasionWindow
import com.netlet.marketplace.model.PriceRange
import com.netlet.marketplace.model.Product
import com.netlet.marketplace.model.ProductAttribute
import com.netlet.marketplace.model.ProductSort
import com.netlet.marketplace.model.ProductVariant
import com.netlet.marketplace.model.ShelfAsk
import com.netlet.marketplace.model.ShelfCount
import com.netlet.marketplace.net.ApiError
import com.netlet.marketplace.net.HttpRequest
import com.netlet.marketplace.net.HttpResponse
import com.netlet.marketplace.net.Transport
import com.netlet.marketplace.net.TrpcClient
import java.net.URLDecoder
import java.time.Instant
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * What a page is about is looked for over everything on sale, never among
 * the shop's newest hundred (`Backend/src/services/wholeShelf.test.ts` is the
 * server's half, the iPhone's `WholeShopShelfTests` the same cases): a
 * saving, a brand or a season's product older than that was on no page at
 * all, and "Newest first" was the oldest first.
 */
class WholeShopShelfTest {
    private fun product(id: String, brand: String? = null, was: Long? = null, updatedAt: String? = null, vararg tags: String) = Product(
        id = id, handle = "p$id", title = "Product $id", tags = tags.toList(), updatedAt = updatedAt,
        attributes = listOfNotNull(brand?.let { ProductAttribute("spec", "brand", "Brand", it) }),
        priceRange = PriceRange(Money(100_000), Money(100_000)),
        variants = listOf(ProductVariant(id = "v$id", title = "Default", price = Money(100_000), compareAtPrice = was?.let { Money(it) }, availableForSale = true)),
    )

    private fun hundred() = (1..ShelfAsk.PAGE).map { product("n$it") }

    /** A shop that answers each shelf it is asked for, and keeps what it was asked. */
    private class Shop(private val answers: MutableMap<String, List<Product>> = mutableMapOf()) : Transport {
        val asked = mutableListOf<String>()
        var failing: String? = null

        operator fun set(ask: String, products: List<Product>) { answers[ask] = products }

        override suspend fun send(request: HttpRequest): HttpResponse {
            val input = URLDecoder.decode(request.url.substringAfter("?input="), "UTF-8").substringAfter("{\"json\":").removeSuffix("}")
            // What the shelf is about, without how many and in which language.
            val about = Json.parseToJsonElement(input).let { it as kotlinx.serialization.json.JsonObject }
                .filterKeys { it != "first" && it != "locale" }.map { (key, value) -> "$key=$value" }.joinToString(" ")
            asked += about
            if (about == failing) throw java.io.IOException("offline")
            val list = Json { encodeDefaults = true; explicitNulls = false }.encodeToString(answers[about].orEmpty())
            return HttpResponse(200, """{"result":{"data":{"json":$list}}}""")
        }
    }

    private fun shelf(shop: Shop, ask: ShelfAsk) = BrowseShelf(TrpcClient("https://netlet.net", shop), ask, Language.EN)

    @Test fun newestFirstGoesByTheDayAListingChanged() {
        val older = product("1", updatedAt = "2026-11-02T08:00:00.000Z")
        val newer = product("2", updatedAt = "2026-12-01T08:00:00.000Z")
        val same = product("3", updatedAt = "2026-12-01T08:00:00.000Z")
        assertEquals(listOf("2", "3", "1"), ProductSort.NEWEST.apply(listOf(older, newer, same)).map { it.id })
        // The server answers newest first, so a list with no dates is in that order already.
        val undated = listOf(product("a"), product("b"), product("c"))
        assertEquals(listOf("a", "b", "c"), ProductSort.NEWEST.apply(undated).map { it.id })
    }

    @Test fun newArrivalsOpenOnTheNewest() {
        val catalogue = listOf(product("new"), product("middle"), product("old"))
        assertEquals(listOf("new", "middle", "old"), Shelves.home(catalogue, emptyList(), emptyList()).newest.map { it.id })
    }

    /** A saving says nothing about when its listing last changed. */
    @Test fun theDealsAreChosenFromTheWholeShop() {
        val catalogue = (1..24).map { product("n$it") }
        val savings = (1..4).map { product("s$it", was = 120_000) }
        assertEquals(emptyList<Product>(), Shelves.home(catalogue, emptyList(), emptyList()).deals)
        val shelves = Shelves.home(catalogue, emptyList(), emptyList(), savings = savings)
        assertEquals(listOf("s1", "s2", "s3", "s4"), shelves.deals.map { it.id })
        assertEquals("New arrivals is still the newest alone", catalogue.map { it.id }, shelves.newest.map { it.id })
        // A saving that is among the newest too is one product.
        assertEquals(listOf("s1", "s2", "s3", "s4"), Shelves.home(savings + catalogue, emptyList(), emptyList(), savings = savings).deals.map { it.id })
    }

    /** What a store tagged for a season may be older than the newest two dozen. */
    @Test fun aSeasonIsChosenFromEverythingTagged() {
        val catalogue = (1..24).map { product("n$it") }
        val tagged = (1..4).map { product("w$it", tags = arrayOf("Winter")) }
        val always = CalendarOccasion("winter", "occasion.winter", listOf("winter"), OccasionWindow("gregorian", listOf(1, 1), listOf(12, 31)))
        val now = Instant.parse("2026-12-01T09:00:00Z")
        val live = LiveOccasions(ready = true)
        assertEquals(emptyList<Any>(), Shelves.home(catalogue, emptyList(), emptyList(), now, listOf(always), live).occasions)
        val shelves = Shelves.home(catalogue, emptyList(), emptyList(), now, listOf(always), live.copy(tagged = tagged))
        assertEquals(listOf("w1", "w2", "w3", "w4"), shelves.occasions.single().products.map { it.id })
    }

    @Test fun aShelfIsAskedForWithOnlyWhatItIsAbout() = runBlocking {
        val shop = Shop()
        shelf(shop, ShelfAsk(department = "electronics")).load()
        shelf(shop, ShelfAsk.DEALS).load()
        shelf(shop, ShelfAsk(brands = listOf("Dolce, Co"), occasion = "winter")).load()
        shelf(shop, ShelfAsk(department = "style", refurbished = true)).load()
        shelf(shop, ShelfAsk(department = "electronics", sub = "phones")).load()
        assertEquals(
            listOf(
                """collectionHandle="electronics"""",
                "onOffer=true",
                """brands=["Dolce, Co"] occasions=["winter"]""",
                """collectionHandle="style" condition="refurbished"""",
                """collectionHandle="electronics" subcategory="phones"""",
            ),
            shop.asked,
        )
    }

    /**
     * A brand ticked over a full page is asked of the whole shop, once; what
     * comes back joins the page, each product once, and goes with the tick.
     */
    @Test fun aBrandOlderThanTheNewestHundredIsFound() = runBlocking {
        val page = listOf(product("n1", brand = "Nura")) + hundred().drop(1)
        val shop = Shop()
        shop[""] = page
        shop["""brands=["Nura"]"""] = listOf(page[0], product("old", brand = "Nura"))
        val shelf = shelf(shop, ShelfAsk())
        val nura = BrowseFilters(brands = setOf("Nura"))
        shelf.load()
        assertEquals(page.map { it.id }, shelf.held(nura).map { it.id })
        shelf.loadNarrowed(nura)
        assertEquals(page.map { it.id } + "old", shelf.held(nura).map { it.id })
        assertFalse(shelf.looking)
        shelf.loadNarrowed(nura)
        assertEquals("asked once for one question", listOf("", """brands=["Nura"]"""), shop.asked)
        assertEquals(ShelfAsk.PAGE, shelf.held(BrowseFilters()).size)
        assertNull(ShelfAsk().narrowedBy(BrowseFilters()))
    }

    /** "On offer" ticked over a department asks for that department's savings. */
    @Test fun onOfferOverADepartmentAsksForItsSavings() = runBlocking {
        val shop = Shop()
        shop["""collectionHandle="electronics""""] = hundred()
        shop["""collectionHandle="electronics" onOffer=true"""] = listOf(product("saving", was = 150_000))
        val shelf = shelf(shop, ShelfAsk(department = "electronics"))
        val onOffer = BrowseFilters(onOffer = true)
        shelf.load()
        shelf.loadNarrowed(onOffer)
        assertEquals("saving", shelf.held(onOffer).last().id)
        assertNull("the Deals page is already about them", ShelfAsk.DEALS.narrowedBy(onOffer))
    }

    /** A page that came back short of its hundred holds everything there is. */
    @Test fun aShortPageAsksNothingMore() = runBlocking {
        val shop = Shop()
        shop[""] = listOf(product("1", brand = "Nura"))
        val shelf = shelf(shop, ShelfAsk())
        shelf.load()
        shelf.loadNarrowed(BrowseFilters(brands = setOf("Nura")))
        assertEquals(listOf(""), shop.asked)
        assertFalse(shelf.looking)
    }

    /** A question that got no answer is not "no products match". */
    @Test fun aBrandThatCouldNotBeLookedForSaysSo() = runBlocking {
        val shop = Shop()
        shop[""] = hundred()
        shop.failing = """brands=["Nura"]"""
        val shelf = shelf(shop, ShelfAsk())
        val nura = BrowseFilters(brands = setOf("Nura"))
        shelf.load()
        shelf.loadNarrowed(nura)
        assertTrue(shelf.narrowFailure is ApiError.Offline)
        assertFalse(shelf.looking)
        shop.failing = null
        shop["""brands=["Nura"]"""] = listOf(product("old", brand = "Nura"))
        shelf.loadNarrowed(nura)
        assertNull(shelf.narrowFailure)
        assertEquals("old", shelf.held(nura).last().id)
    }

    /** Back asks for nothing that was read a moment ago, and a refresh that fails leaves what is drawn. */
    @Test fun aPageJustReadIsNotReadAgainAndAFailedRefreshKeepsIt() = runBlocking {
        val shop = Shop()
        shop[""] = listOf(product("1"))
        val shelf = shelf(shop, ShelfAsk())
        shelf.load()
        shelf.load()
        assertEquals(1, shop.asked.size)
        shop.failing = ""
        shelf.load(again = true)
        assertEquals(listOf("1"), shelf.page.value?.map { it.id })
        val fresh = shelf(shop, ShelfAsk())
        fresh.load()
        assertTrue("with nothing to show, it says so", fresh.page is LoadState.Failed)
    }

    /** "100 products" over a department of 143 is not what it holds. */
    @Test fun aFullPageSaysItIsTheNewest() {
        val totals = mapOf("electronics" to 143, "style" to 100)
        assertEquals(ShelfCount.NewestOf(100, 143), ShelfCount.line(100, whole = true, department = "electronics", totals = totals))
        assertEquals(ShelfCount.Plain(100), ShelfCount.line(100, whole = true, department = "style", totals = totals))
        assertEquals("nothing is said until the count is known", ShelfCount.Plain(100), ShelfCount.line(100, whole = true, department = "electronics", totals = null))
        assertEquals("everything has no total of its own", ShelfCount.Newest(100), ShelfCount.line(100, whole = true, department = null, totals = totals))
        assertEquals(ShelfCount.Plain(12), ShelfCount.line(12, whole = true, department = "electronics", totals = totals))
        assertEquals(ShelfCount.Plain(100), ShelfCount.line(100, whole = false, department = "electronics", totals = totals))
    }
}
