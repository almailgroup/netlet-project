package com.netlet.marketplace.ui.checkout

import kotlin.math.hypot
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * The order placed's moment: the disc springs past its size and settles, the
 * ring and the pieces leave after it and are gone by the end, the tick is
 * drawn whole, and each line of words rises after the one before.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class OrderPlacedSceneTest {
    @Test fun theDiscSpringsPastItsSizeAndSettles() {
        assertEquals(0.0, OrderPlacedScene.spring(0.0), 0.0001)
        val peak = (1..60).maxOf { OrderPlacedScene.spring(it / 100.0) }
        assertTrue("springs past its size: $peak", peak > 1.05)
        assertEquals(1.0, OrderPlacedScene.spring(OrderPlacedScene.END), 0.01)
    }

    @Test fun theBurstLeavesAfterTheDiscAndIsGoneByTheEnd() {
        assertEquals(0.0, OrderPlacedScene.burst(OrderPlacedScene.BURST_AT), 0.0001)
        assertTrue(OrderPlacedScene.burst(OrderPlacedScene.BURST_AT + 0.3) > 0.5)
        assertEquals(1.0, OrderPlacedScene.burst(OrderPlacedScene.END), 0.0001)
        assertEquals(14, OrderPlacedScene.bits.size)
        for (bit in OrderPlacedScene.bits) {
            assertEquals(0f, OrderPlacedScene.bitAt(bit, 0.0).x, 0.0001f)
            val far = OrderPlacedScene.bitAt(bit, 1.0)
            assertTrue("a piece flies its reach: ${bit.angle}", hypot(far.x.toDouble(), far.y.toDouble()) > bit.reach - 30)
        }
    }

    @Test fun theTickIsDrawnWholeAfterTheDiscArrives() {
        assertEquals(0.0, OrderPlacedScene.tick(OrderPlacedScene.TICK_AT), 0.0001)
        assertTrue(OrderPlacedScene.TICK_AT > 0)
        assertEquals(1.0, OrderPlacedScene.tick(OrderPlacedScene.TICK_AT + OrderPlacedScene.TICK_FOR), 0.0001)
    }

    @Test fun eachLineRisesAfterTheOneBefore() {
        for (line in 0..3) {
            assertEquals(0.0, OrderPlacedScene.rise(OrderPlacedScene.RISE_AT[line], line), 0.0001)
            assertEquals(1.0, OrderPlacedScene.rise(OrderPlacedScene.END, line), 0.0001)
            if (line > 0) assertTrue(OrderPlacedScene.RISE_AT[line] > OrderPlacedScene.RISE_AT[line - 1])
        }
        assertEquals(1.2, OrderPlacedScene.END, 0.0001)
    }

    @Test fun theSoundIsInTheApp() {
        val context = androidx.test.core.app.ApplicationProvider.getApplicationContext<android.content.Context>()
        val bytes = context.assets.open("order-placed.wav").use { it.readBytes() }
        assertEquals("RIFF", String(bytes, 0, 4))
        assertEquals("WAVE", String(bytes, 8, 4))
    }
}
