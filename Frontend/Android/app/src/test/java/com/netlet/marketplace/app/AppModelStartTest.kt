package com.netlet.marketplace.app

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.netlet.marketplace.core.Language
import com.netlet.marketplace.core.Phrasebook
import com.netlet.marketplace.core.Reference
import com.netlet.marketplace.net.DemoTransport
import com.netlet.marketplace.net.HttpRequest
import com.netlet.marketplace.net.HttpResponse
import com.netlet.marketplace.net.Transport
import com.netlet.marketplace.net.TrpcClient
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * What the app model reads as it starts can be answered before its
 * constructor has finished: its scope is the main thread's, run at once, and
 * the recordings answer without waiting. A state written by such an answer
 * must be declared before the block that asks — Kotlin sets a class's
 * properties in the order they are written, so one declared below was still
 * null when the answer came, the write threw, and the declaration then set it
 * back to false: the camera was never offered (and the exception failed the
 * next screen test).
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class AppModelStartTest {
    @Test fun anAnswerThatComesAtOnceIsKept() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val assets = context.assets
        val book = Phrasebook.read(
            assets.open("dictionary.json").bufferedReader().use { it.readText() },
            assets.open("plurals.json").bufferedReader().use { it.readText() },
        )
        val prefs = context.getSharedPreferences("netlet.appStart", Context.MODE_PRIVATE)
        prefs.edit().clear().apply()
        // Whether a photo can be read is answered on the spot, with no wait on another thread.
        val demo = DemoTransport(assets)
        val atOnce = object : Transport {
            override suspend fun send(request: HttpRequest): HttpResponse =
                if (request.url.contains("/search.photoAvailable")) HttpResponse(200, """{"result":{"data":{"json":{"available":true}}}}""")
                else demo.send(request)
        }
        val model = AppModel(TrpcClient("https://netlet.net", atOnce), Reference.read(assets), book, prefs, Language.EN, demo = true)
        assertTrue("search.photoAvailable answered true as the model started", model.photoReadable)
    }
}
