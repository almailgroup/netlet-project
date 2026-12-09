package com.netlet.marketplace.ui.account

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** The Wallet's figures read the same way round on either page. */
class WalletWordsTest {
    @Test fun aSignedFigureIsIsolatedLeftToRight() {
        val earned = signedPoints(899)
        assertTrue("starts with a left-to-right isolate", earned.startsWith("⁦"))
        assertTrue("ends the isolate", earned.endsWith("⁩"))
        assertEquals("+899", earned.trim('⁦', '⁩'))
        assertEquals("−7,200", signedPoints(-7200).trim('⁦', '⁩'))
    }

    @Test fun aReasonNobodyNamedIsSaidAsAnAdjustment() {
        assertEquals("rewards.reasonMembership", reasonKey("membership_bought"))
        assertEquals("rewards.reasonAdminAdjustment", reasonKey("something_new"))
    }
}
