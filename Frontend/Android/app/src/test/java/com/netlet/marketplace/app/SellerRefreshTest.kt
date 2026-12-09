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
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.yield
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Who is asking is read again whenever the signed-in account changes, and the
 * read it replaces is cancelled. A cancelled read must write nothing: caught
 * by `runCatching`, its cancellation read as a failure and wrote "nobody" over
 * the answer the newer read had already given — NetLet's sections on the
 * payouts page never drew (Android run 48329245032).
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class SellerRefreshTest {
    /** The recordings, but the first read of who is asking waits until it is cancelled. */
    private class FirstReadWaits(private val demo: Transport) : Transport {
        val firstAsked = CompletableDeferred<Unit>()
        private var asks = 0
        override suspend fun send(request: HttpRequest): HttpResponse {
            if (request.url.contains("/inventory.me") || request.url.contains("/affiliates.code")) {
                if (request.url.contains("/inventory.me") && asks++ == 0) {
                    firstAsked.complete(Unit)
                    CompletableDeferred<Unit>().await()
                }
            }
            return demo.send(request)
        }
    }

    private fun model(transport: Transport): AppModel {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val assets = context.assets
        val book = Phrasebook.read(
            assets.open("dictionary.json").bufferedReader().use { it.readText() },
            assets.open("plurals.json").bufferedReader().use { it.readText() },
        )
        val prefs = context.getSharedPreferences("netlet.sellerRefresh", Context.MODE_PRIVATE)
        prefs.edit().clear().apply()
        return AppModel(TrpcClient("https://netlet.net", transport), Reference.read(assets), book, prefs, Language.EN, demo = false)
    }

    @Test fun aCancelledReadOfWhoIsAskingWritesNothing() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val transport = FirstReadWaits(DemoTransport(context.assets, "admin"))
        val app = model(transport)
        app.session.restore()
        val stale = launch(start = CoroutineStart.UNDISPATCHED) { app.refreshSeller() }
        transport.firstAsked.await()
        app.refreshSeller()
        assertEquals("the newer read answered", "admin", app.seller?.kind)
        stale.cancel()
        stale.join()
        yield()
        assertEquals("the cancelled read left the answer alone", "admin", app.seller?.kind)
    }
}
