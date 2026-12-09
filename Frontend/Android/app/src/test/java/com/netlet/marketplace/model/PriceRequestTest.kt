package com.netlet.marketplace.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant

/** Asking for a price: what a typed price reads as, and how long an agreed one lasts (`priceOffers.ts`' `daysLeft`). */
class PriceRequestTest {
    @Test fun aTypedPriceReadsAsTheServersAmount() {
        assertEquals("7.500", PriceRequest.typedAmount("7.5"))
        assertEquals("12.000", PriceRequest.typedAmount(" 12 "))
        // An Arabic keyboard's digits and point are the same price.
        assertEquals("7.250", PriceRequest.typedAmount("٧٫٢٥"))
        assertNull(PriceRequest.typedAmount(""))
        assertNull(PriceRequest.typedAmount("0"))
        assertNull(PriceRequest.typedAmount("7.2501"))
        assertNull(PriceRequest.typedAmount("seven"))
    }

    @Test fun anAgreedPriceIsNeverSaidToHaveNoDaysLeftWhileItLasts() {
        val now = Instant.parse("2026-10-20T12:00:00Z")
        assertEquals(3, PriceRequest.daysLeft("2026-10-23T11:00:00Z", now))
        assertEquals(1, PriceRequest.daysLeft("2026-10-20T12:30:00Z", now))
        assertNull(PriceRequest.daysLeft("2026-10-20T11:59:00Z", now))
        assertNull(PriceRequest.daysLeft(null, now))
    }

    @Test fun aSettledRequestLetsANewOneBeAsked() {
        for (state in listOf("declined", "expired", "withdrawn", "used")) assertTrue(state, PriceRequest(1, state).settled)
        assertFalse(PriceRequest(1, "pending").settled)
        assertFalse(PriceRequest(1, "offered").settled)
        assertEquals("offers.statusDeclined", PriceRequest.stateKey("declined"))
    }
}
