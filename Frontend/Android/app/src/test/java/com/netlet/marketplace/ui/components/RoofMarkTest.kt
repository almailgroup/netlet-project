package com.netlet.marketplace.ui.components

import android.graphics.Region
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** The roof's geometry, the iPhone's: the apex is inside it, the notch above is not, and the zoom's last frame is all window. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35])
class RoofMarkTest {
    private fun region(path: android.graphics.Path, w: Int, h: Int) = Region().apply { setPath(path, Region(-w, -h, 2 * w, 2 * h)) }

    @Test fun theApexIsInsideAndTheNotchAboveIsNot() {
        val roof = region(RoofMark.path(), 1024, 1024)
        assertTrue(roof.contains(RoofMark.APEX_X.toInt(), RoofMark.APEX_Y.toInt()))
        // The notch where the two caps meet, just above the apex.
        assertFalse(roof.contains(RoofMark.APEX_X.toInt(), (RoofMark.APEX_Y - RoofMark.APEX_REACH - 6).toInt()))
        // The hole near the left foot, where the icon shows through.
        assertFalse(roof.contains(220, 636))
        // Each bar a little way along from its foot.
        assertTrue(roof.contains(300, 560))
        assertTrue(roof.contains(724, 560))
    }

    /** Measured on a 390 × 844 phone, a 430 × 932 one and a 1024 × 1366 tablet, each at a phone's density: every corner and edge of the screen is inside the roof at the zoom's end. */
    @Test fun theLastFrameIsAllWindow() {
        for ((wDp, hDp, density) in listOf(Triple(390, 844, 3f), Triple(430, 932, 2.625f), Triple(1024, 1366, 2f), Triple(360, 640, 1.5f))) {
            val w = wDp * density
            val h = hDp * density
            val width = 150 * density
            val zoom = RoofMark.zoomToCover(w, h, width, 60 * density)
            val roof = region(RoofMark.placed(w, h, width, zoom), w.toInt(), h.toInt())
            for (x in listOf(0f, w / 2, w - 1)) for (y in listOf(0f, h / 2, h - 1)) {
                assertTrue("($x, $y) on ${wDp}x$hDp is window at zoom $zoom", roof.contains(x.toInt(), y.toInt()))
            }
        }
    }

    /**
     * At rest the roof sits in the screen's middle, about the width asked for:
     * the box is the icon's, and the bars' rounded ends fall a little inside
     * it (98%), as on the iPhone. Measured by the pixels it fills, not the
     * curves' control points, which the union splits differently on each side.
     */
    @Test fun atRestItIsTheWidthAskedForInTheMiddle() {
        val bounds = region(RoofMark.placed(1080f, 2340f, 450f, 1f), 1080, 2340).bounds
        assertTrue("width ${bounds.width()}", bounds.width() in (450 * 0.97f).toInt()..451)
        assertTrue("centre x ${bounds.exactCenterX()}", kotlin.math.abs(bounds.exactCenterX() - 540f) <= 1f)
        assertTrue("centre y ${bounds.exactCenterY()}", kotlin.math.abs(bounds.exactCenterY() - 1170f) <= 2f)
    }
}
