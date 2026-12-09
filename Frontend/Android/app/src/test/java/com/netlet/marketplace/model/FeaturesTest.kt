package com.netlet.marketplace.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * The switchboard's rules: a setting held to its shape and range as the
 * server's `normaliseSetting` holds it, and each switch in the web's group.
 */
class FeaturesTest {
    private val percent = PlatformSetting("referral.productPercent", "20.00", "20.00", 0.0, 50.0, unit = "percent")
    private val days = PlatformSetting("returns.windowDays", "14", "14", 1.0, 90.0, unit = "days")

    @Test fun aPercentageHasTwoDecimalsAtMostInsideItsRange() {
        assertEquals("12.50", percent.normalise("12.5"))
        assertEquals("0.00", percent.normalise("0"))
        assertEquals("50.00", percent.normalise(" 50 "))
        assertNull(percent.normalise("12.555"))
        assertNull(percent.normalise("60"))
        assertNull(percent.normalise("-1"))
        assertNull(percent.normalise("ten"))
        assertEquals("0", percent.minText)
        assertEquals("50", percent.maxText)
    }

    @Test fun aWindowIsAWholeNumberOfDays() {
        assertEquals("21", days.normalise("21"))
        assertNull(days.normalise("14.5"))
        assertNull(days.normalise("0"))
        assertNull(days.normalise("200"))
    }

    @Test fun eachSwitchIsInTheWebsGroup() {
        assertEquals("shopping", FeatureWords.group("autoPurchase"))
        assertEquals("tax", FeatureWords.group("taxAllProducts"))
        assertEquals("search", FeatureWords.group("ai"))
        assertEquals("a switch nobody grouped is still listed", "content", FeatureWords.group("somethingNew"))
        assertEquals("features.ai", FeatureWords.name("ai"))
        assertEquals("features.aiOff", FeatureWords.whenOff("ai"))
    }
}
