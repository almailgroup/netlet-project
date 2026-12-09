package com.netlet.marketplace.model

import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.Instant

/** The live tracking card's words, as the iPhone's `TrackingPanel` says them, on keys rather than one language. */
class TrackingWordsTest {
    private val t: (String, Map<String, Any>) -> String = { key, params ->
        if (params.isEmpty()) key else key + params.entries.sortedBy { it.key }.joinToString(",", "(", ")") { "${it.key}=${it.value}" }
    }
    private val now = Instant.parse("2026-12-09T12:00:00Z")
    private fun parcel(courier: String = "Swift Delivery", eta: TrackedParcel.Eta? = TrackedParcel.Eta("band", 15, 20, "distance"), at: String? = "2026-12-09T11:57:10Z") =
        TrackedParcel(courierName = courier, sellers = listOf("Acme"), driver = Pin(29.36, 48.03), recordedAt = at, door = Pin(29.33, 48.07), eta = eta)

    @Test fun theCompanyCarryingItOrTheDriver() {
        assertEquals("tracking.onTheWay(courier=Swift Delivery)", TrackingWords.heading(parcel(), t))
        assertEquals("tracking.onTheWay(courier=tracking.theDriver)", TrackingWords.heading(parcel(courier = " "), t))
    }

    @Test fun howFarAway() {
        assertEquals("tracking.band(high=20,low=15)", TrackingWords.eta(parcel(), t))
        assertEquals("tracking.arriving", TrackingWords.eta(parcel(eta = TrackedParcel.Eta("arriving")), t))
        // No pin at the door, no estimate: said, with what would give one.
        assertEquals("tracking.noPin", TrackingWords.eta(parcel(eta = null), t))
    }

    @Test fun whenItWasSentAndWhereTheMinutesCameFrom() {
        assertEquals("tracking.updated(minutes=3) · tracking.estimate", TrackingWords.updated(parcel(), now, t))
        assertEquals("tracking.updatedNow · tracking.estimateTraffic",
            TrackingWords.updated(parcel(eta = TrackedParcel.Eta("band", 5, 10, "traffic"), at = "2026-12-09T11:59:50Z"), now, t))
        // "Arriving" has no band, so nothing is said of where its minutes came from.
        assertEquals("tracking.updatedNow", TrackingWords.updated(parcel(eta = TrackedParcel.Eta("arriving"), at = "2026-12-09T12:00:00Z"), now, t))
    }
}
