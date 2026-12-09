package com.netlet.marketplace.model

import org.junit.Assert.assertEquals
import org.junit.Test

/** `Shared/commerce/frequentItems.test.ts`'s cases, the whole numbers of them. */
class FrequentRulesTest {
    @Test fun theUsualAmountIsOneToTheLineCeiling() {
        assertEquals(1, FrequentRules.quantity(0, 99))
        assertEquals(3, FrequentRules.quantity(3, 99))
        assertEquals(99, FrequentRules.quantity(500, 99))
    }

    @Test fun onePressAddsTheUsualAmountLessTheBagNeverPastWhatThereIs() {
        assertEquals(3, FrequentRules.addable(3, 10, 0, 99))
        assertEquals(2, FrequentRules.addable(3, 10, 8, 99))
        assertEquals(2, FrequentRules.addable(3, 2, 0, 99))
        assertEquals(0, FrequentRules.addable(3, 4, 4, 99))
        assertEquals("never past the line ceiling", 1, FrequentRules.addable(5, 500, 98, 99))
    }
}
