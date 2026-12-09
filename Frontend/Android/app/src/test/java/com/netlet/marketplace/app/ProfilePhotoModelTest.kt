package com.netlet.marketplace.app

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.netlet.marketplace.net.HttpBytes
import com.netlet.marketplace.net.HttpRequest
import com.netlet.marketplace.net.HttpResponse
import com.netlet.marketplace.net.Transport
import com.netlet.marketplace.net.TrpcClient
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * The account's profile photo, over answers recorded off a real server
 * (`.scratch/android-profile-photo-record.mjs`): read and drawn from its
 * owner's own route, saved and shown at once, removed, and forgotten at
 * sign-out — kept in memory only (the iPhone's `ProfilePhotoModel`).
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class ProfilePhotoModelTest {
    private val assets = ApplicationProvider.getApplicationContext<Context>().assets
    private fun text(name: String) = assets.open(name).bufferedReader().use { it.readText() }
    private val jpeg = assets.open("demo.profile.photo.jpg").use { it.readBytes() }

    /** The recordings, and the photo's bytes from its own route; what was asked is kept. */
    private inner class Recorded(var hasPhoto: Boolean) : Transport {
        val fetched = mutableListOf<String>()
        val uploaded = mutableListOf<String>()
        var offline = false
        override suspend fun send(request: HttpRequest): HttpResponse = when {
            offline -> throw java.io.IOException("offline")
            "/customer.photo.get" in request.url -> HttpResponse(200, if (hasPhoto) text("demo.customer.photo.get.photo.json") else text("demo.customer.photo.get.shopper.json"))
            "/customer.photo.remove" in request.url -> HttpResponse(200, text("demo.customer.photo.remove.json")).also { hasPhoto = false }
            else -> HttpResponse(404, "{}")
        }
        override suspend fun upload(url: String, contentType: String, bytes: ByteArray, headers: Map<String, String>): HttpResponse {
            uploaded += "$contentType ${bytes.size} ${url.substringAfter("netlet.net")}"
            hasPhoto = true
            return HttpResponse(201, text("demo.media.profile.json"))
        }
        override suspend fun download(url: String, headers: Map<String, String>): HttpBytes {
            fetched += url.substringAfter("netlet.net")
            return if ("/api/profile/photo/" in url) HttpBytes(200, jpeg, "image/jpeg") else HttpBytes(404, ByteArray(0), null)
        }
    }

    @Test fun anAccountWithAPhotoDrawsItFromItsOwnersRoute() = runBlocking {
        val transport = Recorded(hasPhoto = true)
        val photo = ProfilePhotoModel(TrpcClient("https://netlet.net", transport))
        photo.load()
        assertTrue(photo.ready)
        assertTrue(photo.hasPhoto)
        assertEquals(listOf("/api/profile/photo/2?v=1796852720485"), transport.fetched)
        val image = photo.image
        assertNotNull(image)
        image!!
        assertEquals(512, image.width)
        // Read again with nothing changed, the picture is not fetched twice.
        photo.load()
        assertEquals(1, transport.fetched.size)
    }

    @Test fun anAccountWithNoPhotoIsOfferedOneAndShowsTheDefault() = runBlocking {
        val photo = ProfilePhotoModel(TrpcClient("https://netlet.net", Recorded(hasPhoto = false)))
        photo.load()
        assertTrue(photo.ready)
        assertFalse(photo.hasPhoto)
        assertNull(photo.image)
    }

    @Test fun aSavedPhotoIsShownAtOnceAndARemovedOneGoes() = runBlocking {
        val transport = Recorded(hasPhoto = false)
        val photo = ProfilePhotoModel(TrpcClient("https://netlet.net", transport))
        photo.load()
        val picture = ProfilePhotoModel.decode(jpeg)!!
        photo.save(jpeg, picture)
        assertEquals("it goes up as its own bytes", listOf("image/jpeg ${jpeg.size} /api/media/profile"), transport.uploaded)
        assertTrue(photo.hasPhoto)
        assertEquals("shown without being asked for back", picture, photo.image)
        assertTrue("nothing fetched", transport.fetched.isEmpty())
        photo.remove()
        assertFalse(photo.hasPhoto)
        assertNull(photo.image)
    }

    @Test fun signingOutForgetsIt() = runBlocking {
        val photo = ProfilePhotoModel(TrpcClient("https://netlet.net", Recorded(hasPhoto = true)))
        photo.load()
        assertNotNull(photo.image)
        photo.signedOut()
        assertFalse(photo.ready)
        assertFalse(photo.hasPhoto)
        assertNull(photo.image)
    }

    @Test fun aReadThatFailsLeavesWhatIsShown() = runBlocking {
        val transport = Recorded(hasPhoto = true)
        val photo = ProfilePhotoModel(TrpcClient("https://netlet.net", transport))
        photo.load()
        val shown = photo.image
        transport.offline = true
        photo.load()
        assertTrue(photo.ready)
        assertTrue(photo.hasPhoto)
        assertEquals(shown, photo.image)
    }
}
