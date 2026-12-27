package com.netlet.marketplace.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Where the opening's logo is, moment by moment: the iPhone's `LaunchMotionTests`, on the same numbers. */
class LaunchMotionTest {
    private val cover = 120f

    /** What the window's scale is at each frame of a screen that draws `rate` a second. */
    private fun frames(rate: Int): List<Float> =
        (0..(LaunchMotion.ZOOM_LASTS * rate).toInt()).map { LaunchMotion.zoom(LaunchMotion.OPENS + it.toFloat() / rate, cover) }

    @Test fun theLogoSpringsUpLandsAndDrawsBack() {
        assertEquals(0.7f, LaunchMotion.zoom(0f, cover), 0.001f)
        assertEquals(1f, LaunchMotion.zoom(LaunchMotion.LANDING, cover), 0.05f)
        assertEquals(1f, LaunchMotion.zoom(LaunchMotion.BREATH - 0.001f, cover), 0.02f)
        assertEquals(LaunchMotion.DRAWN_BACK, LaunchMotion.zoom(LaunchMotion.OPENS, cover), 0.001f)
        assertEquals(cover, LaunchMotion.zoom(LaunchMotion.ENDS, cover), 0.1f)
        assertEquals(cover, LaunchMotion.zoom(9f, cover), 0.1f)
    }

    /**
     * The owner asked for more frames in the zoom: the window has to be seen
     * growing in most of them, never standing still and then crossing the
     * screen at once. The old ease moved visibly in 44 of its 74 frames.
     */
    @Test fun theZoomIsSeenGrowingInMostOfItsFrames() {
        val zoom = frames(120)
        zoom.zipWithNext { a, b -> assertTrue("it only grows", b > a) }
        assertTrue("frames it is seen in: ${zoom.count { it > 1.2f && it < 40f }}", zoom.count { it > 1.2f && it < 40f } >= 54)
        val most = zoom.zipWithNext { a, b -> b / a - 1 }.max()
        assertTrue("the biggest step is $most", most < 0.09f)
    }

    @Test fun theLogosPictureGivesWayToTheWindow() {
        assertEquals(0f, LaunchMotion.face(0f), 0.001f)
        assertEquals(1f, LaunchMotion.face(0.3f), 0.001f)
        assertEquals(1f, LaunchMotion.face(LaunchMotion.OPENS), 0.001f)
        assertEquals(0f, LaunchMotion.face(LaunchMotion.OPENS + 0.15f), 0.001f)
    }
}
