package com.netlet.marketplace.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

/** The web's `tabBarScroll.test.ts`, case for case, and the follower that reads a page's scroll. */
class TabBarScrollTest {
    private val viewport = 800f
    private val height = 5000f

    /** Rests at the first position, then scrolls through the rest a frame at a time. */
    private fun scroll(ys: List<Float>, from: TabBarScroll = TabBarScroll(y = ys.first())): TabBarScroll =
        ys.drop(1).fold(from) { state, y -> state.next(y, viewport, height) }

    private val top = TabBarScroll.TOP_ZONE
    private val tuck = TabBarScroll.TUCK_AFTER
    private val show = TabBarScroll.SHOW_AFTER

    @Test fun staysWhileTheScrollDownIsStillShort() {
        val start = top + 100
        assertFalse(scroll(listOf(start, start + 20, start + 40, start + tuck - 1)).away)
    }

    @Test fun slidesAwayOnceTheScrollDownHasGoneFarEnough() {
        val start = top + 100
        assertTrue(scroll(listOf(start, start + 30, start + tuck)).away)
    }

    @Test fun countsOnlyTheDistanceSinceTheDirectionLastTurned() {
        val start = top + 200
        assertFalse(scroll(listOf(start, start + 50, start + 45, start + 95)).away)
    }

    @Test fun comesBackOnAScrollUpAndNotOnABounce() {
        val start = top + 400
        val away = scroll(listOf(start, start + 200))
        assertTrue(away.away)
        assertTrue(away.next(start + 200 - (show - 1), viewport, height).away)
        assertFalse(away.next(start + 200 - show, viewport, height).away)
    }

    @Test fun startsCountingAtTheEdgeOfTheTopZone() {
        val steps = (0 until 20).map { it * 8f }
        assertFalse(scroll(steps).away)
        assertTrue(scroll(steps + (top + tuck)).away)
    }

    @Test fun isAlwaysThereNearTheTop() {
        val away = scroll(listOf(top + 300, top + 600))
        assertTrue(away.away)
        assertFalse(away.next(top, viewport, height).away)
    }

    @Test fun isThereAtTheFoot() {
        val away = scroll(listOf(1000f, 1400f))
        assertTrue(away.away)
        assertFalse(away.next(height - viewport, viewport, height).away)
    }

    @Test fun takesAJumpLongerThanAScreenForAJump() {
        val state = scroll(listOf(top + 10, 3000f))
        assertFalse(state.away)
        assertFalse(state.next(3000 + tuck - 1, viewport, height).away)
    }

    @Test fun changesNothingWhenNothingMoved() {
        val away = scroll(listOf(500f, 700f))
        assertSame(away, away.next(700f, viewport, height))
    }

    /** A follower at a density of 3, as a phone's: pixels in, dp counted. */
    private fun follower(flips: MutableList<Boolean>) = TabBarFollower({ 3f }) { flips += it }.also { it.viewportPx = 2400f }

    /** Nested scrolling hands over what the page took: a scroll down the page is a negative pixel count. */
    private fun TabBarFollower.down(dp: Float, left: Float = 0f) = follow(consumedY = -dp * 3, availableY = -left * 3)
    private fun TabBarFollower.up(dp: Float, left: Float = 0f) = follow(consumedY = dp * 3, availableY = left * 3)

    @Test fun theFollowerSendsTheBarAwayOnceAndBringsItBack() {
        val flips = mutableListOf<Boolean>()
        val follower = follower(flips)
        repeat(20) { follower.down(10f) }
        assertEquals(listOf(true), flips)
        follower.up(show)
        assertEquals(listOf(true, false), flips)
    }

    @Test fun aScrollDownNothingTookIsTheFootAndShowsTheBar() {
        val flips = mutableListOf<Boolean>()
        val follower = follower(flips)
        repeat(20) { follower.down(10f) }
        follower.down(0f, left = 40f)
        assertEquals(listOf(true, false), flips)
    }

    @Test fun aScrollUpNothingTookIsTheTopAndCountsFromNought() {
        val flips = mutableListOf<Boolean>()
        val follower = follower(flips)
        // A page Back restored half-way down: it counts from where it is, and the top puts the count back.
        repeat(20) { follower.down(10f) }
        follower.up(0f, left = 30f)
        assertEquals(listOf(true, false), flips)
        // From the top the first 96 are the top zone, then 64 send it away again.
        repeat(15) { follower.down(10f) }
        assertEquals(listOf(true, false), flips)
        follower.down(10f)
        assertEquals(listOf(true, false, true), flips)
    }

    @Test fun aSidewaysScrollCountsForNothing() {
        val flips = mutableListOf<Boolean>()
        val follower = follower(flips)
        repeat(30) { follower.follow(consumedY = 0f, availableY = 0f) }
        assertTrue(flips.isEmpty())
    }

    @Test fun aNewPageStartsWithTheBarShown() {
        val flips = mutableListOf<Boolean>()
        val follower = follower(flips)
        repeat(20) { follower.down(10f) }
        follower.reset()
        assertEquals(listOf(true, false), flips)
        follower.reset()
        assertEquals(listOf(true, false), flips)
    }
}
