package com.netlet.marketplace.model

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.netlet.marketplace.app.CartModel
import com.netlet.marketplace.core.Language
import com.netlet.marketplace.core.Money
import com.netlet.marketplace.net.Api
import com.netlet.marketplace.net.DemoTransport
import com.netlet.marketplace.net.HttpRequest
import com.netlet.marketplace.net.HttpResponse
import com.netlet.marketplace.net.Transport
import com.netlet.marketplace.net.TrpcClient
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * A product's sets and what shoppers bought with it, over answers recorded
 * off a real server (the iPhone's `ProductBundle` and `Complement`): the set
 * decodes with its price, what it comes to apart and its saving in both
 * languages, and adding it puts every member in the bag carrying the set.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class ProductSetsTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()

    /** The demo's answers for the recorded set, keeping what was sent. */
    private class Kept(private val inner: Transport) : Transport {
        val sent = mutableListOf<HttpRequest>()
        override suspend fun send(request: HttpRequest): HttpResponse { sent += request; return inner.send(request) }
    }

    @Test fun theRecordedSetSaysWhatItSaves() = runBlocking {
        val client = TrpcClient("https://netlet.net", DemoTransport(context.assets, variant = "set"))
        val set = client.call(Api.bundles, Api.VariantText("8")).single()
        assertEquals(Money.parse("33.000"), set.bundlePrice)
        assertEquals(Money.parse("37.500"), set.separately)
        assertEquals("the saving is what they come to apart less the set", set.separately - set.bundlePrice, set.saving)
        assertEquals(listOf("Cushion set", "Oud perfume"), set.members.map { it.title(Language.EN) })
        assertEquals("طقم وسائد", set.members[0].title(Language.AR))
        assertEquals("طقم المنزل والعطر", set.name(Language.AR))
        assertFalse(set.crossVendor)
    }

    @Test fun boughtTogetherSaysAnotherSeller() = runBlocking {
        val client = TrpcClient("https://netlet.net", DemoTransport(context.assets))
        val items = client.call(Api.boughtTogether, Api.TogetherInput("216", 4, "en"))
        assertTrue(items.isNotEmpty())
        assertTrue(items.all { it.crossVendor })
        assertTrue(items.all { it.confidence in 0.0..1.0 })
    }

    @Test fun aSetGoesInTheBagWholeEachLineCarryingIt() = runBlocking {
        val kept = Kept(DemoTransport(context.assets, variant = "set"))
        val client = TrpcClient("https://netlet.net", kept)
        val prefs = context.getSharedPreferences("product-sets-test", Context.MODE_PRIVATE).also { it.edit().clear().apply() }
        val cart = CartModel(client, prefs, CoroutineScope(Dispatchers.Unconfined))
        val set = client.call(Api.bundles, Api.VariantText("8")).single()
        val lines = set.members.map { Api.CartLine(it.variantId.toString(), it.quantity, bundleId = set.id) }
        assertTrue(cart.addSet(lines).isSuccess)
        val body = kept.sent.last().body!!
        assertTrue("a bag with no id is made with the set", kept.sent.last().url.contains("commerce.cart.create"))
        assertEquals("every member carries the set", set.members.size, Regex(""""bundleId":${set.id}""").findAll(body).count())
        val bag = cart.cart!!
        assertTrue(bag.items.all { it.bundleName == "Home and scent set" })
        assertEquals(set.bundlePrice, bag.items.fold(Money.ZERO) { sum, it -> sum + it.lineTotal })
    }
}
