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

    @Test fun theAislesAreCountedInTheDepartmentsOrder() {
        val shelf = shelf()
        val order = grocery.subcategories.map { it.slug }
        val counted = GroceryAisles.counted(shelf, order)
        assertEquals(order.filter { it in shelf.aisles.values }, counted.map { it.slug })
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

    @Test fun theModelReadsTheShelfAndKeepsAnAisleThatStillHoldsSomething() {
        val model = GroceriesModel(client)
        runBlocking { model.load(Language.EN) }
        assertNotNull(model.state.value)
        model.aisle = "dairy"
        runBlocking { model.load(Language.EN, force = true) }
        assertEquals("an aisle that still holds something stays chosen", "dairy", model.aisle)
        model.aisle = "frozen"
        runBlocking { model.load(Language.EN, force = true) }
        assertNull("an aisle that holds nothing is no longer one to stand in", model.aisle)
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
