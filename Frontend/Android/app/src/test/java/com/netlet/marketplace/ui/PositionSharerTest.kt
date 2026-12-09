package com.netlet.marketplace.ui

import android.Manifest
import android.app.Application
import android.content.Context
import android.location.Location
import android.location.LocationManager
import android.os.Looper
import androidx.test.core.app.ApplicationProvider
import com.netlet.marketplace.ui.portal.PositionSharer
import com.netlet.marketplace.ui.portal.ShareRule
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/**
 * A driver's position is handed over only while they share it, at most one
 * in fifteen seconds, and never once they stop — the iPhone's `PositionSharer`.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class PositionSharerTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val manager = context.getSystemService(Context.LOCATION_SERVICE) as LocationManager
    private var clock = 1_000_000L
    private val sent = mutableListOf<Location>()

    @Before fun setUp() {
        shadowOf(context as Application).grantPermissions(Manifest.permission.ACCESS_FINE_LOCATION)
        shadowOf(manager).setProviderEnabled(LocationManager.FUSED_PROVIDER, false)
        shadowOf(manager).setProviderEnabled(LocationManager.NETWORK_PROVIDER, false)
        shadowOf(manager).setProviderEnabled(LocationManager.GPS_PROVIDER, true)
    }

    private fun sharer(answer: Boolean = true) =
        PositionSharer(context, CoroutineScope(Dispatchers.Unconfined), send = { sent += it; answer }, now = { clock })

    /** Moves the test's clock and the phone's together: the location manager spaces updates by each fix's own elapsed time, as a phone stamps it. */
    private fun pass(ms: Long) {
        clock += ms
        shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(ms))
    }

    private fun arrive(lat: Double) {
        shadowOf(manager).simulateLocation(Location(LocationManager.GPS_PROVIDER).apply { latitude = lat; longitude = 48.0; accuracy = 10f; time = clock; elapsedRealtimeNanos = android.os.SystemClock.elapsedRealtimeNanos() })
        shadowOf(Looper.getMainLooper()).idle()
    }

    @Test fun theRuleIsOneInFifteenSeconds() {
        assertTrue(ShareRule.due(null, 0))
        assertFalse(ShareRule.due(1_000, 15_999))
        assertTrue(ShareRule.due(1_000, 16_000))
    }

    @Test fun sharesAtMostOnceInFifteenSeconds() {
        val sharer = sharer()
        sharer.begin()
        assertEquals("tracking.locating", sharer.status)
        arrive(29.30)
        assertEquals(1, sent.size)
        assertEquals("tracking.sharing", sharer.status)
        pass(5_000)
        arrive(29.31)
        assertEquals(1, sent.size)
        pass(10_000)
        arrive(29.32)
        assertEquals(listOf(29.30, 29.32), sent.map { it.latitude })
        sharer.stop()
    }

    @Test fun nothingIsSentOnceStopped() {
        val sharer = sharer()
        sharer.begin()
        sharer.stop()
        arrive(29.30)
        assertTrue(sent.isEmpty())
        assertNull(sharer.status)
        assertFalse(sharer.on)
    }

    @Test fun aRefusedPositionStopsTheSharing() {
        val sharer = sharer(answer = false)
        sharer.begin()
        arrive(29.30)
        assertFalse(sharer.on)
        pass(20_000)
        arrive(29.31)
        assertEquals(1, sent.size)
    }

    @Test fun noWayToFindThePhoneIsSaid() {
        shadowOf(manager).setProviderEnabled(LocationManager.GPS_PROVIDER, false)
        val sharer = sharer()
        sharer.begin()
        assertEquals("tracking.unavailable", sharer.status)
        assertTrue(sharer.problem)
        assertFalse(sharer.on)
    }
}
