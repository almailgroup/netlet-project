package com.netlet.marketplace.app

import com.netlet.marketplace.net.HttpRequest
import com.netlet.marketplace.net.HttpResponse
import com.netlet.marketplace.net.Transport
import com.netlet.marketplace.net.TrpcClient
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Notify me is the follow row's `backInStock` and nothing else (`followFlags`):
 * a product followed for its price alone is not a reminder, and turning a
 * reminder on never sends the price-drop flag with it.
 */
class RemindersModelTest {
    private class FakeShop : Transport {
        val sent = mutableListOf<String>()
        override suspend fun send(request: HttpRequest): HttpResponse = when {
            request.url.contains("customer.follows.list") -> HttpResponse(
                200,
                """{"result":{"data":{"json":[{"productId":"216","priceDrop":true,"backInStock":true},{"productId":"10","priceDrop":true,"backInStock":false}]}}}""",
            )
            request.url.contains("customer.follows.reach") -> HttpResponse(200, """{"result":{"data":{"json":{"email":true}}}}""")
            request.url.contains("customer.follows.set") -> {
                sent += request.body.orEmpty()
                HttpResponse(200, """{"result":{"data":{"json":{"ok":true}}}}""")
            }
            else -> HttpResponse(404, "{}")
        }
    }

    @Test fun aReminderIsBackInStockAloneAndSaysHowItArrives() = runBlocking {
        val shop = FakeShop()
        val reminders = RemindersModel(TrpcClient("https://netlet.net", shop))
        reminders.load()
        assertEquals(setOf("216"), reminders.ids)
        assertTrue("emailed as well", reminders.byEmail)
        reminders.set("228", on = true)
        assertTrue(reminders.isOn("228"))
        assertTrue(shop.sent.single().contains("\"backInStock\":true"))
        assertFalse("never the price drop as well", shop.sent.single().contains("priceDrop"))
        reminders.set("216", on = false)
        assertFalse(reminders.isOn("216"))
        reminders.signedOut()
        assertTrue("the next account starts with none", reminders.ids.isEmpty())
        assertFalse(reminders.byEmail)
    }
}
