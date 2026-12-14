package com.netlet.marketplace.ui.account

import android.content.Context
import androidx.compose.ui.hapticfeedback.HapticFeedback
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.test.core.app.ApplicationProvider
import java.io.File
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * The phone's own settings: haptic feedback switched off plays no tap and
 * stays off for the next launch, and Clear cache empties the cache folder
 * and nothing else.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class DeviceSettingsTest {
    private class Counting : HapticFeedback {
        var played = 0
        override fun performHapticFeedback(hapticFeedbackType: HapticFeedbackType) { played += 1 }
    }

    @Test fun aTapAsksTheSwitchAsItIsPlayed() {
        val inner = Counting()
        var on = true
        val haptics = SwitchedHaptics(inner) { on }
        haptics.performHapticFeedback(HapticFeedbackType.LongPress)
        assertEquals(1, inner.played)
        on = false
        haptics.performHapticFeedback(HapticFeedbackType.LongPress)
        assertEquals("off plays nothing", 1, inner.played)
    }

    @Test fun theSwitchIsKeptOnThePhone() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        context.getSharedPreferences("netlet.demo", Context.MODE_PRIVATE).edit().clear().commit()
        val app = com.netlet.marketplace.NetLetApplication.makeModel(context, demo = true)
        assertTrue("on unless the shopper turned it off", app.hapticsOn)
        app.setHaptics(false)
        val next = com.netlet.marketplace.NetLetApplication.makeModel(context, demo = true)
        assertFalse(next.hapticsOn)
        next.setHaptics(true)
        assertTrue(com.netlet.marketplace.NetLetApplication.makeModel(context, demo = true).hapticsOn)
    }

    @Test fun clearCacheEmptiesTheCacheAndNothingElse() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val tile = File(context.cacheDir, "osmdroid/tiles/1.png").apply { parentFile!!.mkdirs(); writeBytes(ByteArray(4_096)) }
        val shared = File(context.cacheDir, "shared/receipt.pdf").apply { parentFile!!.mkdirs(); writeBytes(ByteArray(2_048)) }
        val kept = File(context.filesDir, "keep.txt").apply { writeText("the shopper's") }
        val prefs = context.getSharedPreferences("netlet.demo", Context.MODE_PRIVATE)
        prefs.edit().putString("netlet.keep", "yes").commit()
        val storage = DeviceStorage(context)
        assertTrue(storage.used() >= 6_144)
        storage.clear()
        assertFalse(tile.exists())
        assertFalse(shared.exists())
        assertEquals(0L, storage.used())
        assertTrue("files outside the cache stay", kept.exists())
        assertEquals("yes", prefs.getString("netlet.keep", null))
    }
}
