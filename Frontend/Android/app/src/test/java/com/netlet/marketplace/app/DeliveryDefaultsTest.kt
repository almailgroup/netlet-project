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
import kotlinx.coroutines.yield
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * The address in use is the account's default (0088), the iPhone's
 * `DeliveryModel`: on sign-in the account's default is read into the phone; an
 * account with none is given the one this phone was using; choosing another
 * writes it up; and signing out forgets the account's book and defaults.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class DeliveryDefaultsTest {
    private val book = """[{"id":7,"label":"Home","governorate":"hawalli","parts":{"area":"Rumaithiya","block":"5","street":"52","building":"6A"}},""" +
        """{"id":8,"label":"Office","governorate":"capital","parts":{"area":"Sharq","block":"2","street":"Ahmad Al-Jaber","building":"18"}}]"""

    private class FakeShop(private val book: String, var defaultId: Int?, private val ready: Boolean = true) : Transport {
        val sent = mutableListOf<String>()
        override suspend fun send(request: HttpRequest): HttpResponse = when {
            request.url.contains("customer.addresses.list") -> HttpResponse(200, """{"result":{"data":{"json":$book}}}""")
            request.url.contains("customer.defaults.get") ->
                HttpResponse(200, """{"result":{"data":{"json":{"ready":$ready,"addressId":${defaultId ?: "null"},"payment":"cod"}}}}""")
            request.url.contains("customer.defaults.setAddress") -> {
                sent += request.body.orEmpty()
                HttpResponse(200, """{"result":{"data":{"json":{"saved":$ready}}}}""")
            }
            else -> HttpResponse(404, "{}")
        }
    }

    private fun prefs(chosen: Int?) = ApplicationProvider.getApplicationContext<Context>()
        .getSharedPreferences("delivery-defaults-test", Context.MODE_PRIVATE).also { p ->
            p.edit().clear().apply()
            chosen?.let { p.edit().putInt(DeliveryModel.KEY, it).apply() }
        }

    @Test fun theAccountsDefaultIsReadIntoThePhone() = runBlocking {
        val shop = FakeShop(book, defaultId = 8)
        val delivery = DeliveryModel(TrpcClient("https://netlet.net", shop), prefs(chosen = 7), CoroutineScope(Dispatchers.Unconfined))
        delivery.refresh()
        assertEquals(8, delivery.inUse?.id)
        assertEquals("kept on the phone too", 8, ApplicationProvider.getApplicationContext<Context>().getSharedPreferences("delivery-defaults-test", Context.MODE_PRIVATE).getInt(DeliveryModel.KEY, -1))
        assertTrue("nothing written back", shop.sent.isEmpty())
    }

    @Test fun anAccountWithNoDefaultIsGivenThePhonesAddress() = runBlocking {
        val shop = FakeShop(book, defaultId = null)
        val delivery = DeliveryModel(TrpcClient("https://netlet.net", shop), prefs(chosen = 8), CoroutineScope(Dispatchers.Unconfined))
        delivery.refresh()
        assertEquals(8, delivery.inUse?.id)
        assertEquals(listOf("""{"json":{"addressId":8}}"""), shop.sent)
        assertEquals(8, delivery.accountDefaults?.addressId)
        assertEquals("capital", delivery.accountDefaults?.governorate)
    }

    @Test fun choosingAnotherWritesItUpAndSigningOutForgets() = runBlocking {
        val shop = FakeShop(book, defaultId = 7)
        val delivery = DeliveryModel(TrpcClient("https://netlet.net", shop), prefs(chosen = null), CoroutineScope(Dispatchers.Unconfined))
        delivery.refresh()
        assertEquals(7, delivery.inUse?.id)
        delivery.choose(8)
        repeat(5) { yield() }
        assertEquals(8, delivery.inUse?.id)
        assertEquals(listOf("""{"json":{"addressId":8}}"""), shop.sent)
        delivery.choose(8)
        repeat(5) { yield() }
        assertEquals("the default already: nothing sent again", 1, shop.sent.size)
        delivery.signedOut()
        assertNull(delivery.accountDefaults)
        assertNull(delivery.inUse)
    }

    @Test fun beforeTheTableIsPastedTheChoiceIsThePhonesAlone() = runBlocking {
        val shop = FakeShop(book, defaultId = null, ready = false)
        val delivery = DeliveryModel(TrpcClient("https://netlet.net", shop), prefs(chosen = 8), CoroutineScope(Dispatchers.Unconfined))
        delivery.refresh()
        delivery.choose(7)
        repeat(5) { yield() }
        assertEquals(7, delivery.inUse?.id)
        assertTrue("never written while the table is missing", shop.sent.isEmpty())
    }
}
