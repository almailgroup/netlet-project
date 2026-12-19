package com.netlet.marketplace

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.netlet.marketplace.app.SavedModel
import com.netlet.marketplace.net.HttpRequest
import com.netlet.marketplace.net.HttpResponse
import com.netlet.marketplace.net.Transport
import com.netlet.marketplace.net.TrpcClient
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * The hearts' rule (`CustomerContext`'s): a guest's are kept on the phone; at
 * sign-in they join the account's and leave the phone, and a refused heart
 * goes back to how it was.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class SavedModelTest {
    /** A server holding an account's hearts, refusing a change while `refuse` is set. */
    private class FakeShop(var held: MutableSet<String>, var refuse: Boolean = false) : Transport {
        val sets = mutableListOf<String>()
        override suspend fun send(request: HttpRequest): HttpResponse = when {
            request.url.contains("customer.saved.list") -> HttpResponse(200, answer())
            request.url.contains("customer.saved.set") -> {
                if (refuse) HttpResponse(500, """{"error":{"json":{"message":"error.serverProblem","code":-32603,"data":{"code":"INTERNAL_SERVER_ERROR","httpStatus":500}}}}""")
                else {
                    val body = request.body.orEmpty()
                    val id = Regex("\"productId\":\"([^\"]+)\"").find(body)!!.groupValues[1]
                    sets += id
                    if (body.contains("\"saved\":true")) held += id else held -= id
                    HttpResponse(200, answer())
                }
            }
            else -> HttpResponse(404, "{}")
        }
        private fun answer() = """{"result":{"data":{"json":[${held.joinToString(",") { "\"$it\"" }}]}}}"""
    }

    private fun prefs() = ApplicationProvider.getApplicationContext<Context>().getSharedPreferences("saved-test", Context.MODE_PRIVATE).also { it.edit().clear().apply() }

    @Test fun aGuestsHeartsJoinTheAccountAndLeaveThePhone() = runBlocking {
        val prefs = prefs()
        val shop = FakeShop(mutableSetOf("10"))
        val saved = SavedModel(TrpcClient("https://netlet.net", shop), prefs)
        saved.toggle("216")
        assertEquals(setOf("216"), prefs.getStringSet(SavedModel.KEY, null))
        saved.adoptAccount()
        assertEquals(setOf("10", "216"), saved.ids)
        assertEquals(listOf("216"), shop.sets)
        assertFalse("the phone keeps nothing once the account holds it", prefs.contains(SavedModel.KEY))
        saved.signedOut()
        assertTrue("the next person on the phone starts with none", saved.ids.isEmpty())
    }

    @Test fun aRefusedHeartGoesBackToHowItWas() = runBlocking {
        val shop = FakeShop(mutableSetOf("10"))
        val saved = SavedModel(TrpcClient("https://netlet.net", shop), prefs())
        saved.adoptAccount()
        shop.refuse = true
        assertFalse(saved.toggle("216"))
        assertEquals(setOf("10"), saved.ids)
        assertFalse(saved.toggle("10"))
        assertEquals(setOf("10"), saved.ids)
    }

    /**
     * The wishlists' hearts are kept when reading them again fails: an
     * activity drawn afresh (a turn of the phone, dark mode) reads the account
     * again, and offline that emptied them, so a product on a list read as
     * neither saved nor wished.
     */
    @Test fun theWishedHeartsAreKeptWhenReadingThemAgainFails() = runBlocking {
        var wishedDown = false
        val shop = object : Transport {
            override suspend fun send(request: HttpRequest): HttpResponse = when {
                request.url.contains("customer.saved.list") -> HttpResponse(200, """{"result":{"data":{"json":["10"]}}}""")
                request.url.contains("wishlists.wishedIds") ->
                    if (wishedDown) HttpResponse(503, "{}") else HttpResponse(200, """{"result":{"data":{"json":["216"]}}}""")
                else -> HttpResponse(404, "{}")
            }
        }
        val saved = SavedModel(TrpcClient("https://netlet.net", shop, retryPauseMs = 0), prefs())
        saved.adoptAccount()
        assertEquals(setOf("216"), saved.wished)
        wishedDown = true
        saved.adoptAccount()
        assertEquals("a read that failed is not an empty list", setOf("216"), saved.wished)
        assertFalse("the Saved list itself was read", saved.unread)
        assertTrue("and the tile says the lists could not load", saved.wishedUnread)
        assertTrue(saved.isHearted("216"))
        wishedDown = false
        saved.rereadWished()
        assertFalse(saved.wishedUnread)
        saved.signedOut()
        assertFalse(saved.wishedUnread)
        assertTrue(saved.wished.isEmpty())
    }

    @Test fun anAccountListThatCouldNotBeReadIsSaidAsThat() = runBlocking {
        val broken = object : Transport { override suspend fun send(request: HttpRequest) = HttpResponse(503, "{}") }
        val saved = SavedModel(TrpcClient("https://netlet.net", broken, retryPauseMs = 0), prefs())
        saved.adoptAccount()
        assertTrue(saved.unread)
    }
}
