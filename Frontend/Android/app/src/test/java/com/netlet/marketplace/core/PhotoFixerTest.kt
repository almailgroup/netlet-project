package com.netlet.marketplace.core

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import com.netlet.marketplace.net.ApiError
import com.netlet.marketplace.net.HttpBytes
import com.netlet.marketplace.net.HttpRequest
import com.netlet.marketplace.net.HttpResponse
import com.netlet.marketplace.net.Transport
import com.netlet.marketplace.net.TrpcClient
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.ByteArrayOutputStream
import kotlin.math.abs

/**
 * The photo fixes ([PhotoFixer]) on the shared rule's own cases — the
 * iPhone's `PhotoFixerTests`, which are `Shared/commerce/media.test.ts` — so
 * a photo added from an Android phone is trimmed, squared and levelled by
 * the rule the website applies; then one whole picture through [PhotoFixer.prepare],
 * fixed and as taken, and the route that answers with a file's bytes.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35])
class PhotoFixerTest {
    /** A width × height frame of one colour with a coloured block inside, as ARGB pixels. */
    private fun frame(width: Int, height: Int, background: Int, block: IntArray? = null, colour: Int = 0): IntArray =
        IntArray(width * height) { i ->
            val x = i % width
            val y = i / width
            if (block != null && x >= block[0] && x < block[0] + block[2] && y >= block[1] && y < block[1] + block[3]) colour else background
        }

    @Test fun findsAUniformBackgroundAndTheProductInsideIt() {
        val data = frame(200, 100, Color.rgb(245, 245, 245), intArrayOf(120, 30, 40, 50), Color.rgb(40, 60, 90))
        val background = PhotoFixer.uniformBackground(data, 200, 100)
        assertEquals(PhotoFixer.Rgb(245, 245, 245), background)
        val box = PhotoFixer.contentBox(data, 200, 100, background!!)
        assertEquals(PhotoFixer.Box(119, 29, 42, 52), box)
        assertEquals(60, PhotoFixer.squareAround(box!!))
    }

    @Test fun claimsNoBorderWhereTheCornersDisagree() {
        val data = frame(100, 100, Color.rgb(245, 245, 245), intArrayOf(0, 0, 30, 30), Color.rgb(20, 20, 20))
        assertNull(PhotoFixer.uniformBackground(data, 100, 100))
    }

    @Test fun findsNothingInABlankFrame() {
        val data = frame(50, 50, Color.rgb(255, 255, 255))
        assertNull(PhotoFixer.contentBox(data, 50, 50, PhotoFixer.Rgb(255, 255, 255)))
    }

    @Test fun stretchesAFlatPhotoGentlyAndLeavesAFullRangeOneAlone() {
        val flat = IntArray(256).also { for (value in 60..190) it[value] = 10 }
        // Capped: the black point no higher than 40, the white no lower than 215.
        assertEquals(40 to 215, PhotoFixer.levels(flat, 131 * 10))
        val slightly = IntArray(256).also { for (value in 30..230) it[value] = 10 }
        // Inside the caps the points are the measured ones, after the half-percent clip.
        assertEquals(31 to 229, PhotoFixer.levels(slightly, 201 * 10))
        assertNull(PhotoFixer.levels(IntArray(256) { 10 }, 2560))
        val table = PhotoFixer.levelsTable(60, 190)
        assertArrayEquals(intArrayOf(0, 255, 0, 255), intArrayOf(table[60], table[190], table[0], table[255]))
    }

    @Test fun theEdgeColourIsTheAverageRoundThePicture() {
        val data = frame(10, 10, Color.rgb(200, 100, 50), intArrayOf(3, 3, 4, 4), Color.rgb(0, 0, 0))
        assertEquals(PhotoFixer.Rgb(200, 100, 50), PhotoFixer.edgeColour(data, 10, 10))
    }

    /** A product photographed off-centre on a pale sheet: a 1600 × 800 picture with a dark block to one side. */
    private fun photo(): ByteArray {
        val bitmap = Bitmap.createBitmap(1600, 800, Bitmap.Config.ARGB_8888)
        Canvas(bitmap).apply {
            drawColor(Color.rgb(245, 245, 245))
            drawRect(960f, 200f, 1280f, 600f, Paint().apply { color = Color.rgb(40, 60, 90) })
        }
        return ByteArrayOutputStream().also { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }.toByteArray()
    }

    private fun decode(jpeg: ByteArray): Bitmap = BitmapFactory.decodeByteArray(jpeg, 0, jpeg.size)

    @Test fun aPhotoIsTrimmedAndSquaredOnItsOwnBackground() {
        val fixed = PhotoFixer.prepare(photo(), fix = true)
        assertTrue("${fixed.fixes}", PhotoFix.TRIMMED in fixed.fixes)
        assertTrue("${fixed.fixes}", PhotoFix.SQUARED in fixed.fixes)
        assertTrue(fixed.changed)
        assertEquals(fixed.width, fixed.height)
        // The block is 400 tall: its square, with the margin, is about 469.
        assertTrue("side ${fixed.width}", abs(fixed.width - 469) <= 8)
        val picture = decode(fixed.jpeg)
        assertEquals(fixed.width, picture.width)
        assertTrue(fixed.jpeg.size <= 1_500_000)
        // The product is in the middle of it now: dark at the centre, pale at the corner.
        assertTrue(Color.red(picture.getPixel(fixed.width / 2, fixed.height / 2)) < 110)
        assertTrue(Color.red(picture.getPixel(4, 4)) > 200)
    }

    @Test fun asTakenItIsOnlyMadeTheShopsSize() {
        val taken = PhotoFixer.prepare(photo(), fix = false)
        assertEquals(listOf(PhotoFix.RESIZED), taken.fixes)
        assertFalse(taken.changed)
        assertEquals(1200, taken.width)
        assertEquals(600, taken.height)
        val picture = decode(taken.jpeg)
        assertEquals(1200 to 600, picture.width to picture.height)
    }

    @Test fun squaredForACardItIsPaddedAndNeverCut() {
        // NetLet AI's copy keeping the photo's shape: widened to a square on the colour round its edge.
        val bitmap = Bitmap.createBitmap(1000, 500, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.rgb(90, 140, 60)) }
        val wide = ByteArrayOutputStream().also { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }.toByteArray()
        val square = PhotoFixer.prepare(wide, fix = false, square = true)
        assertEquals(1000, square.width)
        assertEquals(1000, square.height)
        assertTrue("${square.fixes}", PhotoFix.SQUARED in square.fixes)
        val picture = decode(square.jpeg)
        // The pad is the photo's own green, not white.
        assertTrue(Color.green(picture.getPixel(500, 20)) > Color.red(picture.getPixel(500, 20)))
    }

    @Test fun aPhotoTooSmallToLookSharpIsRefused() {
        val bitmap = Bitmap.createBitmap(200, 150, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.GRAY) }
        val small = ByteArrayOutputStream().also { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }.toByteArray()
        try {
            PhotoFixer.prepare(small, fix = false)
            fail("a 200 × 150 photo was taken")
        } catch (refused: PhotoPrep.Problem.TooSmall) {
            assertEquals("media.tooSmall", refused.message)
        }
    }

    @Test fun somethingThatIsNotAPictureIsRefused() {
        try {
            PhotoFixer.prepare("not a picture".toByteArray(), fix = true)
            fail("text was taken as a photo")
        } catch (refused: PhotoPrep.Problem.Unreadable) {
            assertEquals("media.notAnImage", refused.message)
        }
    }

    /** A route that answers with a file's bytes: the bytes on a 2xx, the route's own key otherwise. */
    @Test fun aRouteThatAnswersWithAFileIsReadAsBytesOrItsRefusal() = runBlocking {
        var posted: Triple<String, String, String>? = null
        val transport = object : Transport {
            override suspend fun send(request: HttpRequest) = HttpResponse(404, "{}")
            override suspend fun exchange(url: String, contentType: String, bytes: ByteArray, headers: Map<String, String>): HttpBytes {
                posted = Triple(url, contentType, bytes.decodeToString())
                return if (url.endsWith("/remote")) HttpBytes(200, byteArrayOf(1, 2, 3), "image/jpeg")
                else HttpBytes(503, """{"error":"drawing.googleQuota"}""".toByteArray(), "application/json")
            }
        }
        val client = TrpcClient("https://netlet.example", transport)
        val got = client.exchangeFile("/api/media/remote", "application/json", """{"url":"https://maker.example/a.jpg"}""".toByteArray(), "manufacturer.unreachable")
        assertArrayEquals(byteArrayOf(1, 2, 3), got)
        assertEquals(Triple("https://netlet.example/api/media/remote", "application/json", """{"url":"https://maker.example/a.jpg"}"""), posted)
        try {
            client.exchangeFile("/api/media/ai-clean", "image/jpeg", byteArrayOf(9), "drawing.failed")
            fail("a refusal was read as a picture")
        } catch (refused: ApiError.Server) {
            assertEquals("drawing.googleQuota", refused.key)
            assertEquals(503, refused.status)
        }
    }
}
