package com.netlet.marketplace.app

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** A guest's claims on this phone, the web's `giftClaims` and the iPhone's `HeldClaims`. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class HeldGiftsTest {
    private val day = 24L * 60 * 60 * 1000
    private val prefs = ApplicationProvider.getApplicationContext<Context>().getSharedPreferences("held-gifts-test", Context.MODE_PRIVATE)
        .also { it.edit().clear().commit() }

    @Test fun remembersAClaimOnceAndHoldsIt() {
        var now = 10 * day
        val held = HeldGifts(prefs, { 14 }, { now })
        held.remember("tokenAAAA", "10")
        held.remember("tokenAAAA", "10")
        assertEquals(1, held.all().size)
        assertTrue(held.holds("tokenAAAA", "10"))
        assertFalse(held.holds("tokenAAAA", "11"))
        assertFalse(held.holds("tokenBBBB", "10"))
        now += 13 * day
        assertTrue(held.holds("tokenAAAA", "10"))
    }

    @Test fun letsAClaimGoOnceTheHoldHasPassed() {
        var now = 10 * day
        val held = HeldGifts(prefs, { 14 }, { now })
        held.remember("tokenAAAA", "10")
        now += 14 * day
        assertFalse(held.holds("tokenAAAA", "10"))
        assertTrue(held.all().isEmpty())
    }

    @Test fun keepsTheLastFifty() {
        var now = 10 * day
        val held = HeldGifts(prefs, { 14 }, { now })
        for (index in 0 until HeldGifts.MOST + 5) { now += 1; held.remember("tokenAAAA", "$index") }
        assertEquals(HeldGifts.MOST, held.all().size)
        assertFalse(held.holds("tokenAAAA", "0"))
        assertTrue(held.holds("tokenAAAA", "${HeldGifts.MOST + 4}"))
    }

    @Test fun readsNothingFromWhatItCannotRead() {
        prefs.edit().putString(HeldGifts.KEY, "not json").commit()
        assertTrue(HeldGifts(prefs).all().isEmpty())
    }
}
