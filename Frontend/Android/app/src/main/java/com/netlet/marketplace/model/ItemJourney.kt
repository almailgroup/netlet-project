package com.netlet.marketplace.model

/**
 * Where one item of an order is, as the band under it draws it — the
 * shared `journeyStage`, `journeyStep` and `tracksItem` (`orderReceipt.ts`,
 * `orderTracking.ts`), the iPhone's `ReceiptRules` on their own cases.
 */
object ItemJourney {
    enum class Stage { PROCESSING, ON_THE_WAY, DELIVERED, CANCELLED, RETURNED }

    /** The item's own progress, read off its line alone: pending is received, shipped is on its way. */
    fun progress(line: OrderLine): OrderProgress = when (line.fulfilment) {
        "pending" -> OrderProgress(kind = "received", preordered = line.preordered)
        "shipped" -> OrderProgress(kind = "onTheWay")
        "delivered" -> OrderProgress(kind = "delivered", at = line.deliveredAt)
        else -> OrderProgress(kind = line.fulfilment)
    }

    fun stage(kind: String): Stage = when (kind) {
        "onTheWay", "partlyDelivered" -> Stage.ON_THE_WAY
        "delivered" -> Stage.DELIVERED
        "cancelled" -> Stage.CANCELLED
        "returned" -> Stage.RETURNED
        else -> Stage.PROCESSING
    }

    /** Which of the tracker's four steps the item is at (0 to 3), or null for one that left the road. */
    fun step(kind: String): Int? = when (kind) {
        "received" -> 0
        "preparing" -> 1
        "onTheWay", "partlyDelivered" -> 2
        "delivered" -> 3
        else -> null
    }

    /** Whether a parcel holds the item: not on an order cancelled whole, and some parcel names the line. */
    fun tracks(steps: OrderSteps?, lineId: Int): Boolean =
        steps != null && !steps.cancelled && steps.parcels.any { lineId in it.lineIds }

    /** The parcel that holds the item. */
    fun parcelOf(steps: OrderSteps?, lineId: Int): OrderSteps.Parcel? = steps?.parcels?.firstOrNull { lineId in it.lineIds }
}
