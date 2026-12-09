package com.netlet.marketplace.ui.account

import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * Saved items says how many hearts are no longer in the catalogue. It counts
 * only what a read was asked about and did not answer: while the account's
 * hearts arrive (signing in, a heart added), the products are still being
 * read, and the page said every one of them was gone.
 */
class SavedReadTest {
    private val hearts = setOf("216", "10", "223", "8", "Desk lamp")

    @Test fun heartsStillBeingReadAreNotGone() {
        assertEquals(0, goneCount(asked = emptySet(), answered = emptySet(), now = hearts))
    }

    @Test fun aHeartTheServerDidNotAnswerIsGone() {
        assertEquals(1, goneCount(asked = hearts, answered = setOf("216", "10", "223", "8"), now = hearts))
        // Unsaved since, it is not counted.
        assertEquals(0, goneCount(asked = hearts, answered = setOf("216", "10", "223", "8"), now = hearts - "Desk lamp"))
    }
}
