package com.netlet.marketplace.ui

import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * The Deals tab's burst, the iPhone's `DealsBurstTests` case for case: the bag
 * leaves from the tab at the icon's own size, comes to rest in the middle
 * whole and upright, and is home in the tab again before it goes; the pieces
 * fly up and out before they fall, and are gone by the end.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class DealsBurstTest {
    private val w = 390.0
    private val h = 844.0
    private val small = DealsBurstScene.TAB_SIDE / DealsBurstScene.BAG_SIDE
    private val tab = DealsBurstScene.origin(w, h, 34.0)
    private val rest = DealsBurstScene.rest(w, h)

    private fun bag(time: Double) = DealsBurstScene.bagState(time, tab, rest)

    @Test fun theBagLeavesFromTheMiddleOfTheTabBarAtTheIconsSize() {
        val start = bag(0.0)
        assertEquals(195.0, start.centre.x, 0.5)
        assertEquals(844.0 - 34 - 42, start.centre.y, 0.5)
        assertEquals(small, start.scale, 0.01)
        assertEquals(1.0, start.opacity, 0.001)
    }

    @Test fun itLandsWholeAndUprightInTheMiddle() {
        val landed = bag(DealsBurstScene.LANDING)
        assertEquals(rest.x, landed.centre.x, 0.5)
        assertEquals(rest.y, landed.centre.y, 0.5)
        assertEquals(1.0, landed.scale, 0.01)
        assertEquals(0.0, landed.turn, 0.01)
        assertEquals(1.0, landed.stretchW, 0.01)
        val crouched = bag(DealsBurstScene.LANDING + 0.08)
        assertTrue(crouched.stretchW > 1.1)
        assertTrue(crouched.stretchH < 0.9)
        assertTrue(bag(DealsBurstScene.POP + 0.12).stretchH > 1.1)
        val settled = bag(DealsBurstScene.LANDING + 0.5)
        assertEquals(1.0, settled.stretchW, 0.01)
        assertEquals(1.0, settled.stretchH, 0.01)
        assertEquals(0.0, settled.turn, 0.02)
    }

    @Test fun itTurnsOverOnceOnTheWayUp() {
        assertEquals(-2 * Math.PI, bag(0.0).turn, 0.001)
        assertTrue(bag(DealsBurstScene.LANDING * 0.3).turn < -0.5)
    }

    @Test fun itOvershootsOnTheWayAndNeverLeavesTheScreen() {
        var highest = Double.MAX_VALUE
        for (step in 0..(DealsBurstScene.LENGTH * 100).toInt()) {
            val state = bag(step / 100.0)
            highest = minOf(highest, state.centre.y)
            assertTrue("above the screen at $step", state.centre.y > 0)
            assertTrue("below the screen at $step", state.centre.y < h)
            assertTrue("off the left at $step", state.centre.x > 0)
            assertTrue("off the right at $step", state.centre.x < w)
            assertTrue("too small to see at $step", state.scale > 0.2)
            assertTrue("larger than itself at $step", state.scale < 1.2)
            assertTrue(state.opacity in 0.0..1.0)
        }
        assertTrue("the leap goes a little past where it rests", highest < rest.y)
    }

    @Test fun itComesHomeToTheTabAndIsGoneByTheEnd() {
        assertEquals(1.0, bag(DealsBurstScene.LEAVING).opacity, 0.001)
        assertEquals(rest.y, bag(DealsBurstScene.LEAVING).centre.y, 1.0)
        val home = bag(DealsBurstScene.HOME)
        assertEquals(tab.x, home.centre.x, 0.5)
        assertEquals(tab.y, home.centre.y, 0.5)
        assertEquals(small, home.scale, 0.01)
        assertEquals(1.0, home.opacity, 0.001)
        assertEquals(1.0, cos(home.turn), 0.001)
        val midway = bag((DealsBurstScene.LEAVING + DealsBurstScene.HOME) / 2)
        assertTrue(midway.centre.y > rest.y - 60)
        assertTrue(midway.centre.y < tab.y)
        assertTrue(midway.scale < 0.9)
        assertEquals(0.0, bag(DealsBurstScene.LENGTH).opacity, 0.001)
        assertTrue(DealsBurstScene.LANDING < DealsBurstScene.POP)
        assertTrue(DealsBurstScene.POP < DealsBurstScene.SECOND)
        assertTrue(DealsBurstScene.SECOND < DealsBurstScene.LEAVING)
        assertTrue(DealsBurstScene.LEAVING < DealsBurstScene.HOME)
        assertTrue(DealsBurstScene.HOME < DealsBurstScene.LENGTH)
    }

    @Test fun everyPieceFliesUpAndOutThenFalls() {
        val pieces = DealsBurstScene.pieces
        assertTrue(pieces.size >= 40)
        assertEquals(setOf(0, 1, 2, 3), pieces.map { it.kind }.toSet())
        assertEquals(setOf(0, 1), pieces.map { it.wave }.toSet())
        for (piece in pieces) {
            assertTrue("thrown downward", sin(piece.angle) < 0)
            val early = DealsBurstScene.flight(piece, 0.15)
            val late = DealsBurstScene.flight(piece, 1.0)
            assertTrue("not rising at first", early.y < 0)
            assertTrue("not falling by the end", late.y > early.y)
            assertTrue("thrown too far to see", abs(late.x) < 420)
            if (piece.wave == 1) assertTrue(piece.delay >= DealsBurstScene.SECOND - DealsBurstScene.POP)
            assertTrue(DealsBurstScene.POP + piece.delay + DealsBurstScene.PIECE_LIFE <= DealsBurstScene.LENGTH)
        }
        assertTrue(pieces.any { cos(it.angle) > 0.5 })
        assertTrue(pieces.any { cos(it.angle) < -0.5 })
    }

    @Test fun theSparklesTwinkleWhileTheBagIsThere() {
        assertTrue(DealsBurstScene.sparkles.size >= 6)
        for (sparkle in DealsBurstScene.sparkles) {
            assertTrue(sparkle.begin >= 0)
            assertTrue(DealsBurstScene.POP + sparkle.begin + 0.46 < DealsBurstScene.LEAVING + 0.25)
            assertTrue(sqrt(sparkle.x * sparkle.x + sparkle.y * sparkle.y) > 0.6)
            assertTrue(abs(sparkle.x) * DealsBurstScene.BAG_SIDE < 160)
        }
    }

    @Test fun theCurvesStartAndEndWhereTheySay() {
        assertEquals(0.0, DealsBurstScene.overshoot(0.0), 0.0001)
        assertEquals(1.0, DealsBurstScene.overshoot(1.0), 0.0001)
        assertTrue(DealsBurstScene.overshoot(0.8) > 1)
        assertEquals(1.0, DealsBurstScene.easeOut(2.0), 0.0001)
        assertEquals(0.0, DealsBurstScene.easeIn(-1.0), 0.0001)
        assertEquals(0.0, DealsBurstScene.smooth(0.0), 0.0001)
        assertEquals(0.5, DealsBurstScene.smooth(0.5), 0.0001)
        assertEquals(1.0, DealsBurstScene.smooth(3.0), 0.0001)
        assertEquals(0.0, DealsBurstScene.bump(0.0), 0.0001)
        assertEquals(1.0, DealsBurstScene.bump(0.5), 0.0001)
        assertEquals(0.0, DealsBurstScene.bump(1.0), 0.0001)
        assertEquals(0.0, DealsBurstScene.bump(-2.0), 0.0001)
    }

    /** The iPhone's pieces, from the same seed: the first three are the same throws. */
    @Test fun thePiecesAreTheIPhonesOwn() {
        val first = DealsBurstScene.pieces.first()
        assertEquals(2, first.kind)
        assertEquals(0, first.wave)
        assertEquals(46, DealsBurstScene.pieces.size)
    }

    @Test fun itPlaysOnTheFirstPressAndEveryTwentiethAfter() {
        assertEquals(listOf(1, 21, 41), (1..60).filter { DealsBurstRule.plays(it) })
        assertFalse(DealsBurstRule.plays(0))
        assertFalse(DealsBurstRule.plays(2))
        assertFalse(DealsBurstRule.plays(20))
        assertEquals(20, DealsBurstRule.EVERY)
        assertFalse(DealsBurstRule.opensAfresh(60_000))
        assertFalse(DealsBurstRule.opensAfresh(29 * 60_000L))
        assertTrue(DealsBurstRule.opensAfresh(30 * 60_000L))
    }

    /**
     * The app's own count: a burst on the first press, none on the next
     * nineteen, one on the twenty-first; again on the first press after a
     * long time away, but not after a short one.
     */
    @Test fun theAppCountsItsDealsPresses() {
        val context = androidx.test.core.app.ApplicationProvider.getApplicationContext<android.content.Context>()
        val app = com.netlet.marketplace.NetLetApplication.makeModel(context, demo = true)
        assertEquals(0, app.dealsBurst)
        app.pressedDeals()
        assertEquals(1, app.dealsBurst)
        repeat(19) { app.pressedDeals() }
        assertEquals(1, app.dealsBurst)
        app.pressedDeals()
        assertEquals(2, app.dealsBurst)
        // A minute in another app changes nothing.
        app.appLeft(now = 0)
        app.appReturned(now = 60_000)
        app.pressedDeals()
        assertEquals(2, app.dealsBurst)
        // An hour away is the app opened again.
        app.appLeft(now = 100_000)
        app.appReturned(now = 100_000 + 3_600_000)
        app.pressedDeals()
        assertEquals(3, app.dealsBurst)
        app.pressedDeals()
        assertEquals(3, app.dealsBurst)
    }

    /** The sound is in the app, read from the iPhone's folder, and runs as long as the burst it was made for. */
    @Test fun theSoundIsInTheAppAndAsLongAsTheBurst() {
        val context = androidx.test.core.app.ApplicationProvider.getApplicationContext<android.content.Context>()
        val bytes = context.assets.open("deals-burst.wav").use { it.readBytes() }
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
        assertTrue("$seconds s", seconds >= DealsBurstScene.LENGTH && seconds < DealsBurstScene.LENGTH + 1)
    }
}
