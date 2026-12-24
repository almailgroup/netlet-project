package com.netlet.marketplace.model

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.netlet.marketplace.core.Reference
import com.netlet.marketplace.net.Api
import com.netlet.marketplace.net.DemoTransport
import com.netlet.marketplace.net.HttpResponse
import com.netlet.marketplace.net.TrpcClient
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * A store's shelf narrowed on the phone (the iPhone's `StoreView`): by its
 * departments, by the shop's one search rule past a dozen products, and
 * ordered — over a store's page recorded off a real server.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class StoreShelfTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val search = Reference.read(context.assets).search
    private val page: StorePage = run {
        val body = context.assets.open("demo.commerce.store.json").bufferedReader().use { it.readText() }
        TrpcClient("https://netlet.net", DemoTransport(context.assets)).decode(HttpResponse(200, body), Api.store.output)!!
    }
    private val products = page.products

    @Test fun theDepartmentsAreCountedInTheOrderTheyFirstAppear() {
        val departments = StoreShelf.departments(products)
        assertEquals(products.mapNotNull { it.productType?.takeIf { type -> type.isNotEmpty() } }.distinct(), departments.map { it.name })
        assertEquals(products.count { it.productType == "Style" }, departments.first { it.name == "Style" }.count)
        assertTrue("a product with no department is in none", departments.sumOf { it.count } < products.size)
    }

    @Test fun aDepartmentNarrowsTheShelfAndNoneIsEverything() {
        val style = StoreShelf.narrowed(products, "Style", "", ProductSort.RELEVANCE, search)
        assertTrue(style.isNotEmpty() && style.all { it.productType == "Style" })
        assertEquals(products, StoreShelf.narrowed(products, "", "", ProductSort.RELEVANCE, search))
    }

    @Test fun wordsAreSearchedByTheShopsOwnRule() {
        val found = StoreShelf.narrowed(products, "", "trainers", ProductSort.RELEVANCE, search)
        assertEquals("Running trainers", found.first().title)
        assertTrue("every word somewhere", StoreShelf.narrowed(products, "", "trainers sofa", ProductSort.RELEVANCE, search).isEmpty())
        // The department narrows what the words search.
        assertTrue(StoreShelf.narrowed(products, "Beauty", "trainers", ProductSort.RELEVANCE, search).isEmpty())
    }

    @Test fun aChosenSortWinsOverTheRanking() {
        val low = StoreShelf.narrowed(products, "", "", ProductSort.PRICE_LOW, search).map { it.priceRange.min.fils }
        assertEquals(low.sorted(), low)
        val high = StoreShelf.narrowed(products, "", "", ProductSort.PRICE_HIGH, search).map { it.priceRange.min.fils }
        assertEquals(high.sortedDescending(), high)
        // The server's shelf runs newest first, and this one's rows carry no dates: it is in that order already.
        assertEquals(products.map { it.id }, StoreShelf.narrowed(products.map { it.copy(updatedAt = null) }, "", "", ProductSort.NEWEST, search).map { it.id })
        val ranked = StoreShelf.narrowed(products, "", "set", ProductSort.PRICE_LOW, search)
        assertEquals(ranked.map { it.priceRange.min.fils }.sorted(), ranked.map { it.priceRange.min.fils })
    }

    @Test fun deliveryWithNoFeeRecordedIsFree() {
        val delivery = page.store.delivery
        assertEquals(1500L, delivery.fee?.fils)
        assertEquals(20000L, delivery.threshold?.fils)
        assertNull(StorePage.Delivery(flat = "0.000").fee)
        assertNull(StorePage.Delivery().fee)
        assertNull(StorePage.Delivery(freeOver = "0").threshold)
    }

    @Test fun theWaysToPaySayWhatWorksTodayAndWhatIsComing() {
        assertEquals(listOf("cod") to listOf("knet", "card"), StorePay.line(listOf("cod", "knet", "card"), live = false))
        assertEquals(listOf("cod", "knet") to emptyList<String>(), StorePay.line(listOf("cod", "knet"), live = true))
        assertEquals(emptyList<String>() to listOf("apple_pay"), StorePay.line(listOf("apple_pay"), live = false))
    }
}
