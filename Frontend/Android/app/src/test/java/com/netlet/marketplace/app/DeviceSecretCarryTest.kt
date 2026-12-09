package com.netlet.marketplace.app

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.netlet.marketplace.core.AdminDeviceSecret
import com.netlet.marketplace.core.Language
import com.netlet.marketplace.core.Phrasebook
import com.netlet.marketplace.core.Reference
import com.netlet.marketplace.net.DemoTransport
import com.netlet.marketplace.net.HttpBytes
import com.netlet.marketplace.net.HttpRequest
import com.netlet.marketplace.net.HttpResponse
import com.netlet.marketplace.net.Transport
import com.netlet.marketplace.net.TrpcClient
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * An administrator's rights hold only on an install the owner authorised, so
 * the app sends its device secret — but only once an account on it has turned
 * out to be an administrator's, and then on every request to NetLet: a
 * procedure, an upload and a file. A shopper's requests never carry it.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class DeviceSecretCarryTest {
    /**
     * The recordings, but who is asking answers as the server does: held back
     * without the install's secret, NetLet's administrator with it.
     */
    private class Server(private val demo: Transport, private val admin: Boolean) : Transport {
        val seen = mutableListOf<Pair<String, String?>>()
        override suspend fun send(request: HttpRequest): HttpResponse {
            val device = request.headers[AdminDeviceSecret.HEADER]
            seen += request.url.substringAfter("/api/trpc/").substringBefore('?') to device
            if (admin && request.url.contains("/inventory.me")) {
                val json = if (device == null) """{"kind":"customer","userId":1,"adminLocked":true}""" else """{"kind":"admin","userId":1}"""
                return HttpResponse(200, """{"result":{"data":{"json":$json}}}""")
            }
            return demo.send(request)
        }

        override suspend fun upload(url: String, contentType: String, bytes: ByteArray, headers: Map<String, String>): HttpResponse {
            seen += url to headers[AdminDeviceSecret.HEADER]
            return HttpResponse(201, """{"id":1,"url":"/media/1.jpg"}""")
        }

        override suspend fun download(url: String, headers: Map<String, String>): HttpBytes {
            seen += url to headers[AdminDeviceSecret.HEADER]
            return HttpBytes(200, ByteArray(1), "application/pdf")
        }
    }

    private fun model(server: Server): Pair<AppModel, AdminDeviceSecret> {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val assets = context.assets
        val book = Phrasebook.read(
            assets.open("dictionary.json").bufferedReader().use { it.readText() },
            assets.open("plurals.json").bufferedReader().use { it.readText() },
        )
        val prefs = context.getSharedPreferences("netlet.deviceCarry", Context.MODE_PRIVATE)
        prefs.edit().clear().commit()
        val secretPrefs = context.getSharedPreferences("netlet.deviceCarrySecret", Context.MODE_PRIVATE)
        secretPrefs.edit().clear().commit()
        val secret = AdminDeviceSecret(secretPrefs)
        val client = TrpcClient("https://netlet.net", server, device = { secret.header() })
        return AppModel(client, Reference.read(assets), book, prefs, Language.EN, demo = false, deviceSecret = secret) to secret
    }

    @Test fun anAdministratorsInstallCarriesItsSecretFromNowOn() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val server = Server(DemoTransport(context.assets, "admin"), admin = true)
        val (app, secret) = model(server)
        app.session.restore()
        app.refreshSeller()
        val asks = server.seen.filter { it.first == "inventory.me" }
        assertNull("the first ask carried nothing", asks.first().second)
        assertEquals("asked again with the install's secret", secret.value(), asks.last().second)
        assertTrue(secret.enabled)
        assertEquals("the rights hold with it", "admin", app.seller?.kind)

        // Every request to NetLet from now on carries it: a procedure, an upload, a file.
        server.seen.clear()
        app.client.upload("/api/media", "image/jpeg", ByteArray(4), "media.uploadFailed")
        app.client.fetchFile("/api/vendors/documents/1", "storeDocs.notFound")
        app.refreshSeller()
        assertTrue(server.seen.isNotEmpty())
        assertTrue(server.seen.toString(), server.seen.all { it.second == secret.value() })
    }

    @Test fun aShoppersRequestsNeverCarryIt() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val server = Server(DemoTransport(context.assets, "shopper"), admin = false)
        val (app, secret) = model(server)
        app.session.restore()
        app.refreshSeller()
        app.client.upload("/api/media/review", "image/jpeg", ByteArray(4), "media.uploadFailed")
        assertFalse(secret.enabled)
        assertTrue(server.seen.toString(), server.seen.isNotEmpty() && server.seen.all { it.second == null })
    }
}
