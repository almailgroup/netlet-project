package com.netlet.marketplace.ui.components

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** The app's shared motion rules, the iPhone's `MotionTests` where they meet. */
class MotionTest {
    @Test fun aPushSlidesAlongTheReadingLineAndMirrorsInArabic() {
        // Forward in English: the new page comes from the right, the old leaves to the left.
        assertEquals(39, PageMotion.slide(390, forward = true, rtl = false))
        // Back in English: the page under comes from the left, the top one leaves to the right.
        assertEquals(-39, PageMotion.slide(390, forward = false, rtl = false))
        // Arabic reads the other way, so every slide is mirrored.
        assertEquals(-39, PageMotion.slide(390, forward = true, rtl = true))
        assertEquals(39, PageMotion.slide(390, forward = false, rtl = true))
    }

    @Test fun onlyAMoveBetweenTwoTabsFadesThrough() {
        assertTrue(PageMotion.betweenTabs("home", "deals"))
        assertTrue(PageMotion.betweenTabs("cart", "profile"))
        assertFalse(PageMotion.betweenTabs("home", "product/{handle}"))
        assertFalse(PageMotion.betweenTabs("product/{handle}", "cart"))
        assertFalse(PageMotion.betweenTabs(null, "home"))
    }

    @Test fun aPressedTileGivesAFewPointsWhateverItsWidth() {
        // A small tile gives its 4%; a row the screen's width no more than ten points.
        assertEquals(0.96f, PressGive.scale(widthPx = 100f, pointsPx = 10f), 0.0001f)
        val row = 1170f
        val ten = 30f
        assertEquals(ten, row * (1 - PressGive.scale(row, ten)), 0.01f)
        assertTrue(PressGive.scale(0f, ten) >= 1 - PressGive.MOST)
    }

    @Test fun aHeartBeatsOnlyForItsOwnPress() {
        val now = 1_000_000L
        assertFalse("a heart nobody pressed holds still", HeartBeat.beats(null, now))
        assertTrue("its own press beats", HeartBeat.beats(now - 300, now))
        assertTrue("an answer after a sheet still counts", HeartBeat.beats(now - 30_000, now))
        assertFalse("a press long ago does not", HeartBeat.beats(now - 61_000, now))
        assertFalse("a clock moved back does not", HeartBeat.beats(now + 5_000, now))
    }
}
