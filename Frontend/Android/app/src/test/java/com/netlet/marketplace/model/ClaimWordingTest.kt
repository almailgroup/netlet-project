package com.netlet.marketplace.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** What a shopper's warranty claim may say, `Shared/commerce/warranty.test.ts`'s own cases. */
class ClaimWordingTest {
    @Test fun aClaimSaysEnoughWithNoContactDetails() {
        assertEquals("warranty.tooShort", ClaimWording.problemIssue("broken"))
        assertEquals("warranty.tooLong", ClaimWording.problemIssue("x".repeat(1001)))
        assertEquals("warranty.contactDetails", ClaimWording.problemIssue("Stopped charging — email me at noura@example.com"))
        assertNull(ClaimWording.problemIssue("The screen flickers after ten minutes of use."))
    }

    @Test fun spacesAreFoldedBeforeTheWordsAreCounted() {
        assertEquals("warranty.tooShort", ClaimWording.problemIssue("  a      b   c  "))
        assertNull(ClaimWording.problemIssue("It   stopped\n\n working."))
    }

    @Test fun theStoresRemedyIsSaidAsTheShopperReadsIt() {
        assertEquals("warranty.remedyReplace", ClaimWording.remedy("replace"))
        assertEquals("warranty.remedyRefund", ClaimWording.remedy("refund"))
        assertEquals("warranty.remedyRepair", ClaimWording.remedy("repair"))
    }
}
