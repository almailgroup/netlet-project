package com.netlet.marketplace.model

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.netlet.marketplace.app.GroceriesModel
import com.netlet.marketplace.app.LoadState
import com.netlet.marketplace.core.Language
import com.netlet.marketplace.core.Reference
import com.netlet.marketplace.net.Api
import com.netlet.marketplace.net.DemoTransport
import com.netlet.marketplace.net.TrpcClient
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * NetLet Groceries' shelf (`commerce.groceries`), recorded off a real server —
 * the grocery products alone, each with its aisle — and the rule that picks
 * what a page shows, on the iPhone's `GroceriesTests` own cases.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class GroceriesTest {
    private val assets = ApplicationProvider.getApplicationContext<Context>().assets
    private val reference = Reference.read(assets)
    private val client = TrpcClient("https://netlet.net", DemoTransport(assets))
    private val grocery = reference.department("grocery")!!

    private fun shelf(): GroceryShelf = runBlocking { client.call(Api.groceries, Api.LocaleOnly("en")) }

    @Test fun theRecordedShelfIsGroceriesWithTheirAisles() {
        val shelf = shelf()
        assertFalse(shelf.products.isEmpty())
        assertTrue("every aisle is one of the grocery department's own", grocery.subcategories.map { it.slug }.containsAll(shelf.aisles.values.toSet()))
        assertTrue("a grocery product is on sale under no department", shelf.products.all { it.productType == null })
    }

    @Test fun everyCategoryIsCountedInTheDepartmentsOrder() {
        val shelf = shelf()
        val order = grocery.subcategories.map { it.slug }
        val counted = GroceryAisles.counted(shelf, order)
        assertEquals("every category is shown, one with nothing in it too", order, counted.map { it.slug })
        assertEquals(order.map { 0 }, GroceryAisles.counted(GroceryShelf(), order).map { it.count })
        assertEquals(shelf.aisles.size, counted.sumOf { it.count })
        assertEquals(3, counted.first { it.slug == "dairy" }.count)
    }

    @Test fun anAisleAndTheWordsTypedNarrowThePage() {
        val shelf = shelf()
        val search = reference.search
        assertEquals(shelf.products.size, GroceryAisles.products(shelf, null, "", search).size)
        val dairy = GroceryAisles.products(shelf, "dairy", "", search)
        assertFalse(dairy.isEmpty())
        assertTrue(dairy.all { shelf.aisles[it.id] == "dairy" })
        val milk = GroceryAisles.products(shelf, null, "milk", search)
        assertTrue(milk.any { it.title.contains("milk", ignoreCase = true) })
        assertTrue("no milk among the fruit and vegetables", GroceryAisles.products(shelf, "fresh", "milk", search).isEmpty())
        // A product is found by its store and its tags as well as its name.
        assertEquals(listOf("15"), GroceryAisles.products(shelf, null, "school", search).map { it.id })
    }

    /** The Categories tab in NetLet Groceries searches the grocery categories, by either name and what their products are called. */
    @Test fun theCategoriesAreFoundByTheirNamesAndWords() {
        val subs = grocery.subcategories
        fun found(term: String) = GroceryAisles.matching(subs, term, reference.search).map { it.slug }
        assertEquals(subs.size, found("").size)
        assertEquals(listOf("bakery"), found("bakery"))
        assertEquals(listOf("bakery"), found("المخبوزات"))
        assertEquals(listOf("meat"), found("chicken"))
        assertTrue(found("laptop").isEmpty())
    }

    /** The header's logo in NetLet Groceries: the same logo with its orange made green, on a light page and a dark one. */
    @Test @org.robolectric.annotation.GraphicsMode(org.robolectric.annotation.GraphicsMode.Mode.NATIVE)
    fun theHeadersLogoTurnsItsOrangeGreen() {
        val files = reference.assets
        for ((plain, groceries) in listOf(files.logo to files.groceriesLogo, files.footerLogo to files.groceriesLogoWhite)) {
            val before = shades(plain)
            val after = shades(groceries)
            assertTrue("$plain has an orange roof", before.first > 1_000)
            assertEquals("$groceries has no orange left", 0, after.first)
            assertEquals("its green is where the orange was", before.first.toDouble(), after.second.toDouble(), before.first * 0.1)
        }
    }

    /** How many of a picture's solid pixels are orange, and how many green. */
    private fun shades(file: String): Pair<Int, Int> {
        val bitmap = assets.open(file).use { android.graphics.BitmapFactory.decodeStream(it) }
        val pixels = IntArray(bitmap.width * bitmap.height)
        bitmap.getPixels(pixels, 0, bitmap.width, 0, 0, bitmap.width, bitmap.height)
        var orange = 0
        var green = 0
        for (pixel in pixels) {
            if (pixel ushr 24 != 255) continue
            val (r, g, b) = Triple(pixel shr 16 and 255, pixel shr 8 and 255, pixel and 255)
            if (r > g + 60 && r > b + 60) orange++ else if (g > r + 40 && g > b + 30) green++
        }
        return orange to green
    }

    @Test fun theModelReadsTheShelfAndKeepsTheCategoryChosen() {
        val model = GroceriesModel(client)
        runBlocking { model.load(Language.EN) }
        assertNotNull(model.state.value)
        model.aisle = "dairy"
        runBlocking { model.load(Language.EN, force = true) }
        assertEquals("the category chosen stays chosen", "dairy", model.aisle)
        assertTrue(model.state is LoadState.Loaded)
    }

    @Test fun leavingNetLetGroceriesForgetsTheAisleAndTheWords() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        context.getSharedPreferences("netlet.demo", Context.MODE_PRIVATE).edit().clear().apply()
        val app = com.netlet.marketplace.NetLetApplication.makeModel(context, demo = true)
        assertFalse(app.inGroceries)
        app.switchGroceries(true)
        assertTrue(app.inGroceries)
        app.groceries.aisle = "dairy"
        app.groceries.term = "milk"
        app.switchGroceries(false)
        assertFalse(app.inGroceries)
        assertNull(app.groceries.aisle)
        assertEquals("", app.groceries.term)
    }
}
