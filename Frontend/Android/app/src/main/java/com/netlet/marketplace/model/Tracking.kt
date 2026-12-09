package com.netlet.marketplace.model

import kotlinx.serialization.Serializable
import java.time.Duration
import java.time.Instant

/**
 * A parcel on the road (`orders.tracking`): which company, and where its
 * driver is while they choose to share it — never who. One entry per driver
 * and door, so a driver carrying two of an order's parcels to two addresses is
 * two journeys with two estimates.
 */
@Serializable
data class TrackedParcel(
    val courierName: String = "",
    val sellers: List<String> = emptyList(),
    val doorLabel: String? = null,
    /** Where the driver is, only while they share it and only for the company carrying the parcel. */
    val driver: Pin? = null,
    val recordedAt: String? = null,
    val door: Pin? = null,
    val eta: Eta? = null,
) {
    /** A five-minute band, or "arriving" when close; `source` says whether the minutes are driving time with traffic or distance. */
    @Serializable
    data class Eta(val kind: String, val low: Int? = null, val high: Int? = null, val source: String? = null)
}

/** What the panel says of a parcel on the road — the iPhone's `TrackingPanel` words, pure. */
object TrackingWords {
    /** The company carrying it, or "the driver" where none is named. */
    fun heading(parcel: TrackedParcel, t: (String, Map<String, Any>) -> String): String =
        t("tracking.onTheWay", mapOf("courier" to parcel.courierName.ifBlank { t("tracking.theDriver", emptyMap()) }))

    /** How far away: a band, arriving now, or — with no pin at the door — why there is no estimate. */
    fun eta(parcel: TrackedParcel, t: (String, Map<String, Any>) -> String): String {
        val eta = parcel.eta ?: return t("tracking.noPin", emptyMap())
        if (eta.kind == "arriving") return t("tracking.arriving", emptyMap())
        return t("tracking.band", mapOf("low" to (eta.low ?: 0), "high" to (eta.high ?: 0)))
    }

    /** When the position was sent, and where a band's minutes came from. */
    fun updated(parcel: TrackedParcel, now: Instant, t: (String, Map<String, Any>) -> String): String {
        val at = parcel.recordedAt?.let { runCatching { Instant.parse(it) }.getOrNull() }
        val minutes = at?.let { maxOf(0L, Math.round(Duration.between(it, now).toMillis() / 60_000.0)) }
        val line = if (minutes != null && minutes < 1) t("tracking.updatedNow", emptyMap()) else t("tracking.updated", mapOf("minutes" to (minutes ?: 0L)))
        val eta = parcel.eta
        if (eta == null || eta.kind != "band") return line
        return line + " · " + t(if (eta.source == "traffic") "tracking.estimateTraffic" else "tracking.estimate", emptyMap())
    }
}
