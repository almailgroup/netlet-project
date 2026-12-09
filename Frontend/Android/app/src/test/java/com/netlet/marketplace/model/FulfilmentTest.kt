package com.netlet.marketplace.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Fulfilled by NetLet's rules, on `Shared/commerce/netletFulfilment.test.ts`'s own cases. */
class FulfilmentTest {
    private val lines = 50
    private val units = 10_000

    @Test fun anAnnouncementListsSomethingAWholeNumberOfEachEachOnce() {
        assertEquals("fulfilment.noLines", Fulfilment.inboundProblem(emptyList(), lines, units))
        assertEquals("fulfilment.badQuantity", Fulfilment.inboundProblem(listOf(1 to 0), lines, units))
        assertEquals("fulfilment.badQuantity", Fulfilment.inboundProblem(listOf(1 to units + 1), lines, units))
        assertEquals("fulfilment.duplicateLine", Fulfilment.inboundProblem(listOf(1 to 2, 1 to 3), lines, units))
        assertEquals("fulfilment.tooManyLines", Fulfilment.inboundProblem((0..lines).map { it to 1 }, lines, units))
        assertNull(Fulfilment.inboundProblem(listOf(1 to 12), lines, units))
    }

    @Test fun nothingArrivedIsARealCount() {
        assertTrue(Fulfilment.validCount(0, units))
        assertFalse(Fulfilment.validCount(-1, units))
        assertFalse(Fulfilment.validCount(null, units))
        assertFalse(Fulfilment.validCount(units + 1, units))
    }

    @Test fun aPackingRateIsUpToSixDigitsAndThreeDecimalsOrNothing() {
        assertNull(Fulfilment.rateProblem(""))
        assertNull(Fulfilment.rateProblem("0.250"))
        assertNull(Fulfilment.rateProblem("٠٫٢٥٠"))
        assertEquals("fulfilment.badRate", Fulfilment.rateProblem("0.2505"))
        assertEquals("fulfilment.badRate", Fulfilment.rateProblem("1234567"))
        assertEquals("fulfilment.badRate", Fulfilment.rateProblem("-1"))
    }

    @Test fun aPreOrderOrAnotherCentresOptionCannotGoOnAShipment() {
        val mine = SendableVariant(1, "Lamp", "Brass", stock = 4)
        assertNull(Fulfilment.blocked(mine, 3))
        assertEquals("fulfilment.blockedPreorder", Fulfilment.blocked(mine.copy(preorderStock = 5), 3))
        assertEquals("fulfilment.blockedOtherCentre", Fulfilment.blocked(mine.copy(centreId = 7), 3))
        assertNull(Fulfilment.blocked(mine.copy(centreId = 3), 3))
    }

    @Test fun aLoneDefaultOptionIsTheProductAlone() {
        assertEquals("USB-C charger 65W", Fulfilment.label("USB-C charger 65W", "Default"))
        assertEquals("Lamp — Brass", Fulfilment.label("Lamp", "Brass"))
    }
}
