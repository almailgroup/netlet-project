package com.netlet.marketplace.ui.components

import android.content.Context
import android.graphics.BitmapFactory
import android.graphics.Color
import android.graphics.Region
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import kotlin.math.abs

/**
 * The new logo's roof, drawn for the opening: it is the logo file's own roof,
 * the apex is inside it and the notch above is not, and the zoom's last frame
 * is all window. Measured by the pixels a path fills (`Region`), never by its
 * control points, which the union splits differently on each side.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35])
class LogoMarkTest {
    private fun region(path: android.graphics.Path, w: Int, h: Int) = Region().apply { setPath(path, Region(-w, -h, 2 * w, 2 * h)) }

    @Test fun theApexIsInsideAndTheNotchAboveIsNot() {
        val roof = region(LogoMark.roof(), 968, 431)
        assertTrue(roof.contains(LogoMark.APEX_X.toInt(), LogoMark.APEX_Y.toInt()))
        assertFalse(roof.contains(LogoMark.APEX_X.toInt(), (LogoMark.APEX_Y - LogoMark.APEX_REACH - 6).toInt()))
        // Under the inside corner, where the letters start: not roof.
        assertFalse(roof.contains(LogoMark.APEX_X.toInt(), (LogoMark.APEX_Y + LogoMark.APEX_REACH + 6).toInt()))
        // The dots sit on the bars, near each foot, as on the logo.
        assertTrue(roof.contains(LogoMark.DOT_X.toInt(), LogoMark.DOT_Y.toInt()))
        assertTrue(roof.contains((2 * LogoMark.AXIS - LogoMark.DOT_X).toInt(), LogoMark.DOT_Y.toInt()))
    }

    /**
     * The drawn roof and dots are the logo file's own orange and dots: of the
     * pixels either covers, at least 94 in a hundred are covered by both (it
     * measures 96; what disagrees is the outline's soft edge, under a pixel
     * wide). A bar turned the wrong way, or the roof off by a few pixels,
     * scores about half. So the opening's window opens where the orange was.
     */
    @Test fun theDrawnRoofIsTheFilesRoof() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val logo = context.assets.open("brand-logo.png").use { BitmapFactory.decodeStream(it) }
        assertEquals(LogoMark.WIDTH.toInt(), logo.width)
        assertEquals(LogoMark.HEIGHT.toInt(), logo.height)
        val roof = region(LogoMark.roof(), logo.width, logo.height)
        var both = 0
        var either = 0
        for (y in 0 until logo.height) for (x in 0 until logo.width) {
            val pixel = logo.getPixel(x, y)
            val solid = Color.alpha(pixel) > 128
            val orange = solid && Color.red(pixel) - Color.blue(pixel) > 100 && Color.red(pixel) > 150
            val inRoof = roof.contains(x, y)
            // The file's roof is its orange and the navy dots it holds.
            val dot = solid && !orange && inRoof && Color.blue(pixel) > Color.red(pixel)
            val file = orange || dot
            if (file && inRoof) both++
            if (file || inRoof) either++
        }
        val overlap = both.toFloat() / either
        assertTrue("overlap $overlap", overlap >= 0.94f)
    }

    /** On a phone, a large phone, a tablet and a small phone, each at its density: every corner and edge of the screen is inside the roof at the zoom's end. */
    @Test fun theLastFrameIsAllWindow() {
        for ((wDp, hDp, density) in listOf(Triple(390, 844, 3f), Triple(430, 932, 2.625f), Triple(1024, 1366, 2f), Triple(360, 640, 1.5f))) {
            val w = wDp * density
            val h = hDp * density
            val width = 230 * density
            val zoom = LogoMark.zoomToCover(w, h, width, 24 * density)
            val roof = region(LogoMark.placedRoof(w, h, width, zoom), w.toInt(), h.toInt())
            for (x in listOf(0f, w / 2, w - 1)) for (y in listOf(0f, h / 2, h - 1)) {
                assertTrue("($x, $y) on ${wDp}x$hDp is window at zoom $zoom", roof.contains(x.toInt(), y.toInt()))
            }
        }
    }

    /** At rest the picture is the width asked for, in the screen's middle; zoomed, the apex stays where it was. */
    @Test fun atRestThePictureIsTheWidthAskedForInTheMiddle() {
        val at = LogoMark.placedPicture(1080f, 2340f, 690f, 1f)
        assertEquals(690f, at.width(), 0.5f)
        assertEquals(690f * LogoMark.HEIGHT / LogoMark.WIDTH, at.height(), 0.5f)
        assertEquals(540f, at.centerX(), 0.5f)
        assertEquals(1170f, at.centerY(), 0.5f)
        val rest = LogoMark.placement(1080f, 2340f, 690f, 1f)
        val zoomed = LogoMark.placement(1080f, 2340f, 690f, 40f)
        val apexAtRest = floatArrayOf(LogoMark.APEX_X, LogoMark.APEX_Y).also { rest.mapPoints(it) }
        val apexZoomed = floatArrayOf(LogoMark.APEX_X, LogoMark.APEX_Y).also { zoomed.mapPoints(it) }
        assertTrue(abs(apexAtRest[0] - apexZoomed[0]) < 0.5f && abs(apexAtRest[1] - apexZoomed[1]) < 0.5f)
    }
}
