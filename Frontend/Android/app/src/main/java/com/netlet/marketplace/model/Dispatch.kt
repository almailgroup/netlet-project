package com.netlet.marketplace.model

import kotlinx.serialization.Serializable

/**
 * The dispatch board (`dispatch.board`) — the web's `/admin/dispatch` and the
 * iPhone's `PortalDispatchView`: every parcel, one seller's goods to one door
 * on one order, by where it is. NetLet gives a parcel to a company; a
 * company's people collect it and hand it over at the door.
 */
@Serializable
data class BoardParcel(
    val key: String,
    val orderId: Int,
    val reference: String,
    val vendorName: String? = null,
    val destination: Address? = null,
    val orderAddress: Address = Address(),
    val lines: List<Line> = emptyList(),
    /** preparing, shipped or delivered. */
    val state: String,
    val vehicle: String? = null,
    val courierId: Int? = null,
    val courierName: String? = null,
    val items: Int = 0,
    val paymentMethod: String? = null,
    val paymentCollectedAt: String? = null,
    val orderTotal: String = "0.000",
    val collectFrom: CollectFrom? = null,
    val member: Boolean? = null,
    /** A fast parcel (3.2.5): its own trip, and first in line. */
    val fast: Boolean? = null,
    /** The store carries this parcel itself (3.3.13): not NetLet's to give out. */
    val selfDelivered: Boolean? = null,
    /** Paid online instead (0086): nothing to collect. */
    val paidOnline: PaidOnline? = null,
) {
    @Serializable data class Line(val lineId: Int, val productTitle: String, val quantity: Int)

    @Serializable
    data class Address(
        val label: String? = null,
        val contactName: String? = null,
        val contactPhone: String? = null,
        val addressLine: String? = null,
        val pin: Pin? = null,
    ) {
        /** Where it goes, who takes it and how to reach them, in one line. */
        val line: String get() = listOfNotNull(addressLine, contactName, contactPhone).filter { it.isNotEmpty() }.joinToString(" · ")
    }

    @Serializable data class CollectFrom(val name: String, val addressLine: String)
    @Serializable data class PaidOnline(val method: String, val test: Boolean = false)

    val id: String get() = "$orderId-$key"

    /** `courierMoves`: collected from preparing, handed over once collected. */
    val courierMoves: List<String>
        get() = when (state) {
            "preparing" -> listOf("shipped")
            "shipped" -> listOf("delivered")
            else -> emptyList()
        }
}

@Serializable
data class DispatchBoard(val parcels: List<BoardParcel> = emptyList(), val truncated: Boolean = false)

/** How each company is rated by the shoppers it delivered to (3.4.4), and the recent comments. */
@Serializable
data class DeliveryScores(val scores: List<Score> = emptyList(), val recent: List<Recent> = emptyList()) {
    @Serializable data class Parts(val speed: Double? = null, val condition: Double? = null, val conduct: Double? = null) {
        val any: Boolean get() = speed != null || condition != null || conduct != null
    }

    @Serializable data class Score(val courierId: Int? = null, val courierName: String? = null, val count: Int, val average: Double, val parts: Parts? = null)

    @Serializable data class Recent(val rating: Int, val comment: String? = null, val createdAt: String, val vendorName: String? = null)
}

/** What the check at the door answered (`dispatch.handover`). */
@Serializable
data class HandoverAnswer(
    val orderId: Int,
    val reference: String,
    val contactName: String? = null,
    val payment: Payment,
    val parcels: List<ParcelRef> = emptyList(),
    /** Handed over by this call; false for cash until the driver says it is in hand. */
    val done: Boolean = false,
) {
    /** online, cash or settled. */
    @Serializable data class Payment(val kind: String, val method: String? = null, val test: Boolean? = null, val collect: String? = null)

    @Serializable data class ParcelRef(val key: String, val vendorName: String? = null, val items: Int = 0)
}

/** The words a delivery's facts are said in, and the rule for a typed code (`normaliseHandoverCode`). */
object DispatchWords {
    const val CODE_LENGTH = 8
    private const val ALPHABET = "ABCDEFGHJKMNPQRTUVWXYZ2346789"

    /** The board reads at most this many orders with work of a tab's kind (`ORDER_CEILING`), and says so. */
    const val ORDER_CEILING = 300

    val TABS = listOf("waiting" to "dispatch.waiting", "transit" to "dispatch.transit", "done" to "dispatch.done")

    /** `normaliseHandoverCode`: eight of the code's own characters, spaces and dashes ignored, Arabic-Indic digits read as digits. */
    fun normalise(typed: String): String? {
        val folded = buildString {
            typed.forEach { char ->
                when (char) {
                    in '٠'..'٩' -> append('0' + (char - '٠'))
                    in '۰'..'۹' -> append('0' + (char - '۰'))
                    else -> append(char)
                }
            }
        }.uppercase().filter { it !in " \t\n-–—." }
        return folded.takeIf { it.length == CODE_LENGTH && it.all { char -> char in ALPHABET } }
    }

    /** `parseHandoverToken`: h1, an order id a Postgres integer holds, a signature. */
    fun isToken(text: String): Boolean {
        val match = Regex("^h1\\.(\\d{1,10})\\.[A-Za-z0-9_-]{16,64}$").matchEntire(text.trim()) ?: return false
        val id = match.groupValues[1].toLongOrNull() ?: return false
        return id in 1..2_147_483_647
    }

    /**
     * `tokenFromScan`: what a QR held — the delivery portal's scan address with
     * the token in its fragment (`#h=`), or the bare token — read as a token, or
     * nothing for any other QR.
     */
    fun tokenFromScan(scanned: String): String? {
        val text = scanned.trim()
        val fragment = Regex("#h=([^&\\s]+)").find(text)
        val candidate = fragment?.let { runCatching { java.net.URLDecoder.decode(it.groupValues[1].replace("+", "%2B"), "UTF-8") }.getOrNull() ?: it.groupValues[1] } ?: text
        return candidate.takeIf(::isToken)
    }

    fun vehicleKey(vehicle: String): String = when (vehicle) {
        "bike" -> "vehicle.bike"
        "car" -> "vehicle.car"
        "van" -> "vehicle.van"
        else -> "vehicle.truck"
    }

    /** How an order was paid online, in the checkout's own words. */
    fun onlineMethodKey(method: String?): String = when (method) {
        "knet" -> "checkout.payKnet"
        "apple_pay" -> "checkout.payApple"
        else -> "checkout.payCard"
    }
}
