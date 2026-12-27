package com.netlet.marketplace.ui

import android.graphics.Color
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * The Deals tab's ribbon, on the iPhone's own cases (`DealsUnwrapTests`): the
 * film is in the app whole, with a clear background, empty where it begins and
 * gone by the end; its frames are ready ahead and never late; the page dims and
 * comes back; and its sound is in the app.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class DealsUnwrapTest {
    private val context get() = androidx.test.core.app.ApplicationProvider.getApplicationContext<android.content.Context>()
    private fun clip() = DealsClip.open(context)!!

    @Test fun theFilmIsInTheAppWholeAndAsLongAsItSays() {
        val clip = clip()
        assertEquals(60, clip.rate)
        assertEquals(780 to 1692, clip.width to clip.height)
        assertEquals(DealsFilm.LENGTH, (clip.frames.size - 1).toDouble() / clip.rate, 0.001)
        assertNull(clip.frames.first().ribbon)
        assertNull(clip.frames.last().ribbon)
        for (frame in clip.frames.drop(1).dropLast(1)) {
            val box = frame.ribbon!!
            assertTrue(box.x + box.width <= clip.width && box.y + box.height <= clip.height)
        }
    }

    @Test fun aFrameIsAPictureWithAClearBackground() {
        val clip = clip()
        val frame = clip.frames[clip.index(0.9)]
        val ribbon = clip.picture(frame.ribbon!!)!!
        assertEquals(frame.ribbon!!.width to frame.ribbon!!.height, ribbon.width to ribbon.height)
        assertNotNull(clip.picture(frame.shadow!!))
        val alphas = (0 until ribbon.height step 12).flatMap { y -> (0 until ribbon.width step 12).map { x -> Color.alpha(ribbon.getPixel(x, y)) } }
        assertTrue("no clear background", alphas.any { it < 8 })
        assertTrue("the ribbon is solid nowhere", alphas.any { it > 247 })
    }

    @Test fun aFileThatIsNotAFilmIsNone() {
        assertNull(DealsClip.read(ByteArray(0)))
        assertNull(DealsClip.read("NLC1".toByteArray()))
        assertNull(DealsClip.read(ByteArray(4000) { 7 }))
    }

    @Test fun itFillsTheScreenWhateverItsShape() {
        val clip = clip()
        for ((width, height) in listOf(390f to 844f, 360f to 640f, 1024f to 1366f, 844f to 390f)) {
            val (scale, left, top) = clip.placed(width, height)
            assertTrue(left <= 0.01f && top <= 0.01f)
            assertTrue(left + clip.width * scale >= width - 0.01f && top + clip.height * scale >= height - 0.01f)
            assertEquals(width / 2, left + clip.width * scale / 2, 0.01f)
        }
    }

    @Test fun theReelKeepsAheadAndDropsWhatIsLate() {
        val reel = DealsReel(clip())
        assertNull("nothing is decoded before it is asked for", reel.take(20))
        var frame: DealsReel.Frame? = null
        val until = System.currentTimeMillis() + 20_000
        while (frame == null && System.currentTimeMillis() < until) { Thread.sleep(20); frame = reel.take(20) }
        assertEquals(20, frame?.index)
        assertNull("the frame on screen is not handed over again", reel.take(20))
        // The clock runs on past the frames decoded: none of them is handed over in the wrong place.
        reel.take(24)?.let { assertTrue(it.index in 21..24) }
        reel.stop()
        assertNull(reel.take(30))
    }

    @Test fun thePageDimsAndComesBackAndItsRowsRise() {
        assertTrue(DealsFilm.dim(0.0) < 0.002)
        assertEquals(0.17, DealsFilm.dim(0.9), 0.0001)
        assertEquals(0.0, DealsFilm.dim(DealsFilm.LENGTH), 0.0001)
        assertEquals(1.42, DealsFilm.riseDelay(0, 0.0)!!, 0.0001)
        assertEquals(1.295, DealsFilm.riseDelay(5, 0.4)!!, 0.0001)
        assertNull(DealsFilm.riseDelay(0, 1.5))
        assertNull(DealsFilm.riseDelay(0, 60.0))
        assertNull(DealsFilm.riseDelay(0, -1.0))
    }

    @Test fun itPlaysOnTheFirstPressAndEveryTwentiethAfter() {
        assertEquals(listOf(1, 21, 41), (1..60).filter { DealsUnwrapRule.plays(it) })
        assertFalse(DealsUnwrapRule.plays(0))
        assertFalse(DealsUnwrapRule.plays(2))
        assertFalse(DealsUnwrapRule.plays(20))
        assertEquals(20, DealsUnwrapRule.EVERY)
        assertFalse(DealsUnwrapRule.opensAfresh(60_000))
        assertFalse(DealsUnwrapRule.opensAfresh(29 * 60_000L))
        assertTrue(DealsUnwrapRule.opensAfresh(30 * 60_000L))
    }

    /**
     * The app's own count: the ribbon on the first press, none on the next
     * nineteen, one on the twenty-first; again on the first press after a
     * long time away, but not after a short one.
     */
    @Test fun theAppCountsItsDealsPresses() {
        val context = androidx.test.core.app.ApplicationProvider.getApplicationContext<android.content.Context>()
        val app = com.netlet.marketplace.NetLetApplication.makeModel(context, demo = true)
        assertEquals(0, app.dealsUnwrap)
        app.pressedDeals()
        assertEquals(1, app.dealsUnwrap)
        repeat(19) { app.pressedDeals() }
        assertEquals(1, app.dealsUnwrap)
        app.pressedDeals()
        assertEquals(2, app.dealsUnwrap)
        // A minute in another app changes nothing.
        app.appLeft(now = 0)
        app.appReturned(now = 60_000)
        app.pressedDeals()
        assertEquals(2, app.dealsUnwrap)
        // An hour away is the app opened again.
        app.appLeft(now = 100_000)
        app.appReturned(now = 100_000 + 3_600_000)
        app.pressedDeals()
        assertEquals(3, app.dealsUnwrap)
        app.pressedDeals()
        assertEquals(3, app.dealsUnwrap)
    }

    /** The sound is in the app, read from the iPhone's folder, and its chord comes with the bow and rings on past the ribbon. */
    @Test fun theSoundIsInTheApp() {
        val context = androidx.test.core.app.ApplicationProvider.getApplicationContext<android.content.Context>()
        val bytes = context.assets.open("deals-unwrap.wav").use { it.readBytes() }
        val wav = java.nio.ByteBuffer.wrap(bytes).order(java.nio.ByteOrder.LITTLE_ENDIAN)
        assertEquals("RIFF", String(bytes, 0, 4))
        var at = 12
        var byteRate = 0
        var data = 0
        while (at + 8 <= bytes.size) {
            val id = String(bytes, at, 4)
            val length = wav.getInt(at + 4)
            if (id == "fmt ") byteRate = wav.getInt(at + 8 + 8)
            if (id == "data") { data = length; break }
            at += 8 + length + (length and 1)
        }
        val seconds = data.toDouble() / byteRate
        assertTrue("$seconds s", seconds >= DealsFilm.LENGTH && seconds < DealsFilm.LENGTH + 2)
        // Loudness between two moments, 16-bit samples: all but silent until the bow opens.
        fun loud(from: Double, to: Double): Double {
            val first = at + 8 + (from * byteRate).toInt() / 4 * 4
            val last = at + 8 + (to * byteRate).toInt() / 4 * 4
            var sum = 0.0
            for (i in first until last step 2) sum += wav.getShort(i).toDouble().let { it * it }
            return kotlin.math.sqrt(sum / ((last - first) / 2))
        }
        val before = loud(0.0, DealsFilm.OPENS - 0.05)
        val chord = loud(DealsFilm.OPENS, DealsFilm.OPENS + 0.4)
        assertTrue("before the bow $before, the chord $chord", chord > before * 5)
    }
}
