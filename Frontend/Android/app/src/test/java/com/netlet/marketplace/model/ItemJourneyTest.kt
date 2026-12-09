package com.netlet.marketplace.model

import com.netlet.marketplace.core.Money
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Where one item is, on the shared `journeyStage`, `journeyStep` and `tracksItem` cases. */
class ItemJourneyTest {
    private fun line(fulfilment: String, id: Int = 1, preordered: Boolean = false) = OrderLine(
        id = id, productTitle = "Lamp", unitPrice = Money.parse("5")!!, quantity = 1, lineTotal = Money.parse("5")!!,
        fulfilment = fulfilment, preordered = preordered, deliveredAt = if (fulfilment == "delivered") "2026-11-02T10:00:00.000Z" else null,
    )

    @Test fun eachProgressHasItsStage() {
        assertEquals(ItemJourney.Stage.PROCESSING, ItemJourney.stage("received"))
        assertEquals(ItemJourney.Stage.PROCESSING, ItemJourney.stage("preparing"))
        assertEquals(ItemJourney.Stage.ON_THE_WAY, ItemJourney.stage("onTheWay"))
        assertEquals(ItemJourney.Stage.ON_THE_WAY, ItemJourney.stage("partlyDelivered"))
        assertEquals(ItemJourney.Stage.DELIVERED, ItemJourney.stage("delivered"))
        assertEquals(ItemJourney.Stage.CANCELLED, ItemJourney.stage("cancelled"))
        assertEquals(ItemJourney.Stage.RETURNED, ItemJourney.stage("returned"))
    }

    @Test fun theStepsAreTheTrackersFourAndNoneOffTheRoad() {
        assertEquals(0, ItemJourney.step("received"))
        assertEquals(1, ItemJourney.step("preparing"))
        assertEquals(2, ItemJourney.step("onTheWay"))
        assertEquals(2, ItemJourney.step("partlyDelivered"))
        assertEquals(3, ItemJourney.step("delivered"))
        assertNull(ItemJourney.step("cancelled"))
        assertNull(ItemJourney.step("returned"))
    }

    @Test fun anItemsProgressIsReadOffItsLine() {
        assertEquals("received", ItemJourney.progress(line("pending")).kind)
        assertTrue(ItemJourney.progress(line("pending", preordered = true)).preordered)
        assertEquals("preparing", ItemJourney.progress(line("preparing")).kind)
        assertEquals("onTheWay", ItemJourney.progress(line("shipped")).kind)
        val arrived = ItemJourney.progress(line("delivered"))
        assertEquals("delivered", arrived.kind)
        assertEquals("2026-11-02T10:00:00.000Z", arrived.at)
        assertEquals("cancelled", ItemJourney.progress(line("cancelled")).kind)
    }

    @Test fun anItemIsTrackedOnlyWhileAParcelHoldsIt() {
        val parcel = OrderSteps.Parcel(key = "a", lineIds = listOf(1, 2), step = "onTheWay")
        val steps = OrderSteps(parcels = listOf(parcel))
        assertTrue(ItemJourney.tracks(steps, 1))
        assertFalse(ItemJourney.tracks(steps, 3))
        assertFalse(ItemJourney.tracks(steps.copy(cancelled = true), 1))
        assertFalse(ItemJourney.tracks(null, 1))
        assertEquals(parcel, ItemJourney.parcelOf(steps, 2))
    }
}
