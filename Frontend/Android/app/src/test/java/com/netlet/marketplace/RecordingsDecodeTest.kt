package com.netlet.marketplace

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.netlet.marketplace.net.AccountApi
import com.netlet.marketplace.net.Api
import com.netlet.marketplace.net.HttpResponse
import com.netlet.marketplace.net.Procedure
import com.netlet.marketplace.net.TrpcClient
import com.netlet.marketplace.net.DemoTransport
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Every recording off a real NetLet server that the Android app reads,
 * decoded by the app's own models — the contract test the iPhone app's
 * `FixtureDecodingTests` is: a model written from memory rather than from
 * what the server sends fails here, not on a phone.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class RecordingsDecodeTest {
    private val client = TrpcClient("https://netlet.net", DemoTransport(ApplicationProvider.getApplicationContext<Context>().assets))

    private fun <O> decode(procedure: Procedure<*, O>, file: String = "demo.${procedure.path}.json"): O {
        val body = ApplicationProvider.getApplicationContext<Context>().assets.open(file).bufferedReader().use { it.readText() }
        return client.decode(HttpResponse(200, body), procedure.output)
    }

    @Test fun theShopsRecordingsDecode() {
        val products = decode(Api.productList)
        assertTrue("products", products.isNotEmpty())
        decode(Api.productList, "demo.commerce.products.list.soldout.json")
        decode(Api.productList, "demo.commerce.products.list.refurbished.json")
        assertTrue("product", decode(Api.product) != null)
        assertTrue("counts", decode(Api.departmentCounts).isNotEmpty())
        decode(Api.subcategoryCounts)
        assertTrue("stores", decode(Api.stores).isNotEmpty())
        val search = decode(Api.search)
        assertTrue("search", search.products.isNotEmpty() && search.stores.orEmpty().isNotEmpty())
        assertTrue("cart", decode(Api.cart)?.items?.isNotEmpty() == true)
        decode(Api.createCart)
        decode(Api.addToCart)
        decode(Api.updateCart)
        decode(Api.cart, "demo.commerce.cart.get.taxed.json")
    }

    @Test fun theAccountsRecordingsDecode() {
        assertTrue("guest", decode(AccountApi.me) == null)
        assertTrue("shopper", decode(AccountApi.me, "demo.auth.me.shopper.json")?.email != null)
        decode(AccountApi.me, "demo.auth.me.phone.json")
        decode(AccountApi.signupOptions)
        decode(AccountApi.signIn)
        decode(AccountApi.register)
        decode(AccountApi.verifyEmail)
        decode(AccountApi.codeStart)
        decode(AccountApi.codeSignIn)
        decode(AccountApi.updateProfile)
        assertTrue("addresses", decode(AccountApi.addresses).isNotEmpty())
        assertTrue("orders", decode(AccountApi.orders).rows.isNotEmpty())
        for (variant in listOf("", ".pending", ".ontheway", ".payable", ".claimed", ".taxed")) {
            assertTrue("order$variant", decode(AccountApi.order, "demo.orders.get$variant.json")?.lines?.isNotEmpty() == true)
        }
        decode(AccountApi.placeOrder)
    }
}
