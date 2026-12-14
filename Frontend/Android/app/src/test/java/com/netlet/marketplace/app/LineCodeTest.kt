package com.netlet.marketplace.app

import android.content.Context
import com.netlet.marketplace.NetLetApplication
import androidx.test.core.app.ApplicationProvider
import com.netlet.marketplace.core.Money
import com.netlet.marketplace.model.Cart
import com.netlet.marketplace.net.DemoTransport
import com.netlet.marketplace.net.HttpRequest
import com.netlet.marketplace.net.HttpResponse
import com.netlet.marketplace.net.Transport
import com.netlet.marketplace.net.TrpcClient
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.jsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * A product's own discount code on a cart line (0074), over answers recorded
 * off a real server: the code taken off and put back, a code nobody has
 * leaving the line as it was, and a code that stopped applying holding the
 * order — the iPhone's `CartModel.setLineCode` and `LineCodeRow`.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class LineCodeTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val demo = DemoTransport(context.assets)
    private val json = kotlinx.serialization.json.Json { ignoreUnknownKeys = true; coerceInputValues = true }

    /** The demo's answers, keeping what was sent. */
    private class Kept(private val inner: Transport) : Transport {
        val sent = mutableListOf<HttpRequest>()
        override suspend fun send(request: HttpRequest): HttpResponse { sent += request; return inner.send(request) }
    }

    private fun cart(transport: Transport): CartModel {
        val prefs = context.getSharedPreferences("line-code-test", Context.MODE_PRIVATE)
        prefs.edit().clear().putString(CartModel.KEY, "demo-bag").apply()
        return CartModel(TrpcClient("https://netlet.net", transport), prefs, CoroutineScope(Dispatchers.Unconfined))
    }

    @Test fun aCodeComesOffItsLineAndGoesBackOn() = runBlocking {
        val kept = Kept(demo)
        val model = cart(kept)
        model.restore()
        val line = model.cart!!.items.first { it.code != null }
        assertEquals("RICE10", line.code!!.code)
        assertEquals(line.lineTotal - line.code!!.amount, line.finalTotal)

        assertNull("taking it off took", model.setLineCode(line.lineId, null))
        assertTrue(kept.sent.last().url.contains("commerce.cart.clearLineCode"))
        val bare = model.cart!!
        assertTrue("no line carries a code", bare.items.none { it.code != null })
        assertEquals(bare.items[0].lineTotal, bare.items[0].finalTotal)

        assertNull("the code went on", model.setLineCode(bare.items[0].lineId, "cushion10"))
        val sent = json.parseToJsonElement(kept.sent.last().body!!).jsonObject["json"]!!.jsonObject
        assertEquals("cushion10", sent["code"].toString().trim('"'))
        assertEquals(bare.id, sent["cartId"].toString().trim('"'))
        val coded = model.cart!!.items[0]
        assertEquals("CUSHION10", coded.code!!.code)
        assertEquals(Money.parse("0.950"), coded.code!!.amount)
        assertEquals(Money.parse("10.050"), model.cart!!.total)
    }

    @Test fun aCodeNobodyHasIsSaidAndLeavesTheLineAsItWas() = runBlocking {
        val model = cart(demo)
        model.restore()
        model.setLineCode(model.cart!!.items.first { it.code != null }.lineId, null)
        val before = model.cart
        assertEquals("voucher.unknown", model.setLineCode(before!!.items[0].lineId, "WHATEVER"))
        assertEquals("a refused code changes nothing", before, model.cart)
    }

    @Test fun aCodeThatStoppedApplyingHoldsTheOrder() {
        val body = context.assets.open("demo.commerce.cart.get.codeproblem.json").bufferedReader().readText()
        val bag = json.decodeFromJsonElement(Cart.serializer(), json.parseToJsonElement(body).jsonObject["result"]!!.jsonObject["data"]!!.jsonObject["json"]!!)
        assertTrue(bag.codeProblem)
        val problem = bag.items[0].codeProblem!!
        assertEquals("CUSHION10", problem.code)
        assertTrue("the reason is a sentence the shop has", NetLetApplication.makeModel(context, demo = true).isWord(problem.reason))
        assertNull("a code that no longer applies takes nothing off", bag.items[0].code)
        assertFalse(bag.copy(items = bag.items.map { it.copy(codeProblem = null) }).codeProblem)
    }
}
