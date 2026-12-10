package com.netlet.marketplace.app

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.netlet.marketplace.net.HttpRequest
import com.netlet.marketplace.net.HttpResponse
import com.netlet.marketplace.net.Transport
import com.netlet.marketplace.net.TrpcClient
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.net.URLDecoder

/**
 * Buy now buys its own line and not the rest of the bag (the web's
 * `chooseOnly`): the item goes in like any other, everything else is left out
 * of the checkout it opens — kept on the phone with the bag and sent with
 * every read — and opening the cart chooses it all again.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class BuyNowTest {
    /** A bag server that answers each line's `chosen` from the skip list it was sent, as `getCart` does. */
    private class BagShop : Transport {
        val lines = mutableListOf("1" to "100", "2" to "200")
        val calls = mutableListOf<String>()
        override suspend fun send(request: HttpRequest): HttpResponse {
            val text = URLDecoder.decode(request.url, "UTF-8") + (request.body ?: "")
            val procedure = request.url.substringAfter("/api/trpc/").substringBefore("?")
            calls += "$procedure ${skipOf(text)}"
            if (procedure == "commerce.cart.addLines") {
                val variant = Regex("\"variantId\":\"(\\d+)\"").find(text)!!.groupValues[1]
                if (lines.none { it.second == variant }) lines += (lines.size + 1).toString() to variant
            }
            val skip = skipOf(text)
            val items = lines.joinToString(",") { (line, variant) ->
                """{"lineId":"$line","variantId":"$variant","productHandle":"p$variant","productTitle":"P$variant",
                   "unitPrice":{"amount":"1.000","currencyCode":"KWD"},"quantity":1,"lineTotal":{"amount":"1.000","currencyCode":"KWD"},
                   "chosen":${line !in skip}}"""
            }
            val chosen = lines.count { it.first !in skip }
            return HttpResponse(200, """{"result":{"data":{"json":{"id":"bag","items":[$items],"itemCount":${lines.size},"chosenCount":$chosen,
                "subtotal":{"amount":"$chosen.000","currencyCode":"KWD"},"total":{"amount":"$chosen.000","currencyCode":"KWD"}}}}}""")
        }

        private fun skipOf(text: String): List<String> =
            Regex("\"skip\":\\[([^\\]]*)\\]").find(text)?.groupValues?.get(1)?.split(",")?.map { it.trim('"') }?.filter { it.isNotEmpty() } ?: emptyList()
    }

    private fun prefs() = ApplicationProvider.getApplicationContext<Context>().getSharedPreferences("buy-now-test", Context.MODE_PRIVATE)
        .also { it.edit().clear().putString(CartModel.KEY, "bag").apply() }

    @Test fun buyNowChoosesItsOwnLineAndTheCartChoosesEverythingAgain() = runBlocking {
        val shop = BagShop()
        val prefs = prefs()
        val cart = CartModel(TrpcClient("https://netlet.net", shop), prefs, CoroutineScope(Dispatchers.Unconfined))
        cart.restore()
        assertEquals(2, cart.cart!!.forCheckout.items.size)

        // Bought now: added like any other line, then that line alone chosen.
        assertNull(cart.buyNow("300", 1))
        assertEquals(listOf("1", "2"), cart.skip)
        assertEquals(listOf("3"), cart.cart!!.forCheckout.items.map { it.lineId })
        assertTrue("checkout says the rest stays", cart.cart!!.leftOut)
        assertTrue("the read after it carries the skip list", shop.calls.last().endsWith("[1, 2]"))

        // Kept with the bag on the phone: another start finds it.
        val again = CartModel(TrpcClient("https://netlet.net", shop), prefs, CoroutineScope(Dispatchers.Unconfined))
        assertEquals(listOf("1", "2"), again.skip)

        // A line already in the bag is bought as it stands, nothing added.
        val added = shop.calls.count { it.startsWith("commerce.cart.addLines") }
        assertNull(cart.buyNow("100", 1))
        assertEquals(added, shop.calls.count { it.startsWith("commerce.cart.addLines") })
        assertEquals(listOf("2", "3"), cart.skip)

        // Opening the cart: everything chosen again, and read again without a skip list.
        cart.forgetChoice()
        assertTrue(cart.skip.isEmpty())
        assertFalse(cart.cart!!.leftOut)
        assertEquals(3, cart.cart!!.forCheckout.items.size)
        assertEquals("commerce.cart.get []", shop.calls.last())

        // Signing out leaves nothing chosen out for the next person.
        cart.buyNow("200", 1)
        cart.forget()
        assertTrue(cart.skip.isEmpty())
        assertNull(prefs.getString(CartModel.SKIP_KEY, null))
    }

    @Test fun aSignInMidCheckoutKeepsTheAccountsOwnLinesOut() = runBlocking {
        val shop = BagShop()
        val prefs = prefs()
        val cart = CartModel(TrpcClient("https://netlet.net", shop), prefs, CoroutineScope(Dispatchers.Unconfined))
        cart.restore()
        // The guest's bag joined the account's: guest line 1 became 10, the account had 11.
        shop.lines.clear()
        shop.lines += listOf("10" to "100", "11" to "900")
        cart.adopt("bag", com.netlet.marketplace.model.MergedCart("bag", listOf(com.netlet.marketplace.model.CartChoice.MergedLine("1", "10")), listOf("10", "11")), atCheckout = true)
        assertEquals(listOf("11"), cart.skip)
        assertEquals(listOf("10"), cart.cart!!.forCheckout.items.map { it.lineId })
    }
}
