package com.netlet.marketplace.core

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import androidx.test.core.app.ApplicationProvider
import com.netlet.marketplace.net.ApiError
import com.netlet.marketplace.net.DemoTransport
import com.netlet.marketplace.net.TrpcClient
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.ByteArrayOutputStream

/** A review's photo made ready on the phone, by the shared media rule, and the upload's answer read. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35])
class PhotoPrepTest {
    private fun photo(width: Int, height: Int): ByteArray {
        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.rgb(10, 40, 90)) }
        return ByteArrayOutputStream().also { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }.toByteArray()
    }

    private fun size(jpeg: ByteArray): Pair<Int, Int> {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(jpeg, 0, jpeg.size, bounds)
        return bounds.outWidth to bounds.outHeight
    }

    @Test fun aLargePhotoIsShrunkToTheLongestEdgeAndWrittenAsAJpeg() {
        val jpeg = PhotoPrep.jpeg(photo(2000, 1000))
        assertEquals(1200 to 600, size(jpeg))
        assertTrue("a JPEG starts FF D8", jpeg[0] == 0xFF.toByte() && jpeg[1] == 0xD8.toByte())
        assertTrue(jpeg.size <= MediaRules().maxUploadBytes)
    }

    @Test fun aSubcategorysPictureIsTheLargestCentredSquareAtItsEdge() {
        // A wide picture keeps its middle square, drawn at the subcategory's 384.
        assertEquals(384 to 384, size(PhotoPrep.square(photo(1600, 900), 384)))
        assertEquals(Triple(900, 350, 0), PhotoPrep.squareCrop(1600, 900))
        assertEquals(Triple(600, 0, 100), PhotoPrep.squareCrop(600, 800))
        // A square smaller than the edge is kept as it is, never blown up.
        assertEquals(320 to 320, size(PhotoPrep.square(photo(320, 500), 384)))
        try {
            PhotoPrep.square(photo(800, 200), 384)
            fail("a picture 200 tall was taken")
        } catch (problem: PhotoPrep.Problem) {
            assertEquals("media.tooSmall", problem.message)
        }
    }

    @Test fun aPhotoAlreadySmallEnoughKeepsItsSize() {
        assertEquals(800 to 600, size(PhotoPrep.jpeg(photo(800, 600))))
    }

    @Test fun aPhotoTooSmallToLookSharpIsRefused() {
        try {
            PhotoPrep.jpeg(photo(200, 200))
            fail("a 200 × 200 photo was taken")
        } catch (problem: PhotoPrep.Problem) {
            assertEquals("media.tooSmall", problem.message)
        }
    }

    @Test fun somethingThatIsNotAPhotoIsRefused() {
        try {
            PhotoPrep.jpeg("not a photo".toByteArray())
            fail("text was taken as a photo")
        } catch (problem: PhotoPrep.Problem) {
            assertEquals("media.notAnImage", problem.message)
        }
    }

    @Test fun aPreviewIsDecodedNoLargerThanItNeeds() {
        val wide = PhotoPrep.preview(photo(2000, 1000), 400)!!
        assertEquals(500 to 250, wide.width to wide.height)
        val small = PhotoPrep.preview(photo(300, 200), 720)!!
        assertEquals(300 to 200, small.width to small.height)
        assertEquals(null, PhotoPrep.preview("not a picture".toByteArray(), 720))
    }

    @Test fun theShrunkSizeKeepsTheShape() {
        assertEquals(1200 to 900, PhotoPrep.shrunkSize(4000, 3000, 1200))
        assertEquals(300 to 1200, PhotoPrep.shrunkSize(1000, 4000, 1200))
        assertEquals(640 to 480, PhotoPrep.shrunkSize(640, 480, 1200))
    }

    @Test fun anUploadAnswersTheStoredPhotosAddress() = runBlocking {
        val client = TrpcClient("https://netlet.net", DemoTransport(ApplicationProvider.getApplicationContext<Context>().assets))
        val stored = client.upload("/api/media/review", "image/jpeg", PhotoPrep.jpeg(photo(800, 600)), "review.photoFailed")
        assertTrue(stored.url, stored.url.startsWith("/media/"))
        assertEquals(800, stored.width)
    }

    @Test fun anUploadTheServerRefusesSaysItsReason() = runBlocking {
        val refused = object : com.netlet.marketplace.net.Transport {
            override suspend fun send(request: com.netlet.marketplace.net.HttpRequest) = error("not asked")
            override suspend fun upload(url: String, contentType: String, bytes: ByteArray, headers: Map<String, String>) =
                com.netlet.marketplace.net.HttpResponse(429, """{"error":"media.tooMany"}""")
        }
        try {
            TrpcClient("https://netlet.net", refused).upload("/api/media/review", "image/jpeg", ByteArray(4), "review.photoFailed")
            fail("a refusal was taken as stored")
        } catch (refusal: ApiError) {
            assertEquals("media.tooMany", refusal.sayKey)
        }
    }

    @Test fun anUploadRefusedWithNoWordsSaysTheFallback() = runBlocking {
        val bare = object : com.netlet.marketplace.net.Transport {
            override suspend fun send(request: com.netlet.marketplace.net.HttpRequest) = error("not asked")
            override suspend fun upload(url: String, contentType: String, bytes: ByteArray, headers: Map<String, String>) =
                com.netlet.marketplace.net.HttpResponse(413, "Payload Too Large")
        }
        try {
            TrpcClient("https://netlet.net", bare).upload("/api/media/review", "image/jpeg", ByteArray(4), "review.photoFailed")
            fail("a refusal was taken as stored")
        } catch (refusal: ApiError) {
            assertEquals("review.photoFailed", refusal.sayKey)
        }
    }
}
