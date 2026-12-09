package com.netlet.marketplace.net

import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

/** The presents a guest claimed on this phone go with the order that buys them, and nothing goes when there are none. */
class PlaceOrderGiftsTest {
    private val json = Json { explicitNulls = false; encodeDefaults = false }

    @Test fun sendsTheHeldClaims() {
        val order = AccountApi.PlaceOrder(cartId = "c1", paymentMethod = "cod", giftClaims = listOf(AccountApi.HeldGift("tokenAAAA", "216")))
        val sent = json.encodeToString(AccountApi.PlaceOrder.serializer(), order)
        assertEquals(true, sent.contains(""""giftClaims":[{"token":"tokenAAAA","productId":"216"}]"""))
    }

    @Test fun sendsNoneWithoutAny() {
        val sent = json.encodeToString(AccountApi.PlaceOrder.serializer(), AccountApi.PlaceOrder(cartId = "c1", paymentMethod = "cod"))
        assertFalse(sent.contains("giftClaims"))
    }
}
