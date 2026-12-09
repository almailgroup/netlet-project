package com.netlet.marketplace.ui.product

import org.junit.Assert.assertEquals
import org.junit.Test

/** The photo count reads "1 / 3" in either language: it runs left to right inside its own isolate. */
class PhotoCounterTest {
    @Test fun theCountIsIsolatedLeftToRight() {
        assertEquals("⁦1 / 3⁩", photoCounter(0, 3))
    }
}
