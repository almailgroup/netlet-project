package com.netlet.marketplace.model

import kotlinx.serialization.Serializable

/** One of NetLet's centres (`fulfilment.centres`): where stock is held, and what packing costs a unit there. */
@Serializable
data class FulfilmentCentre(
    val id: Int,
    val name: String,
    val governorate: String,
    val addressLine: String,
    val active: Boolean,
    /** Null is no packing fee: NetLet has not set one. */
    val packFeePerUnit: String? = null,
)

/** A store's option that could be sent to a centre (`fulfilment.sendable`). */
@Serializable
data class SendableVariant(
    val variantId: Int,
    val productTitle: String,
    val variantTitle: String,
    val sku: String? = null,
    val stock: Int = 0,
    /** The centre that already holds it, or null for the store's own shelf. */
    val centreId: Int? = null,
    val preorderStock: Int = 0,
) {
    val label: String get() = Fulfilment.label(productTitle, variantTitle)
}

/** Stock NetLet holds (`fulfilment.held`). */
@Serializable
data class HeldVariant(
    val variantId: Int,
    val productTitle: String,
    val variantTitle: String,
    val sku: String? = null,
    val stock: Int = 0,
    val vendorName: String? = null,
    val centreName: String,
) {
    val label: String get() = Fulfilment.label(productTitle, variantTitle)
}

/** A shipment a store announced to a centre (`fulfilment.shipments`), counted in by NetLet. */
@Serializable
data class InboundShipment(
    val id: Int,
    val reference: String,
    val vendorName: String? = null,
    val centreName: String,
    /** announced, received or cancelled. */
    val status: String,
    val note: String? = null,
    val createdAt: String,
    val lines: List<Line> = emptyList(),
) {
    @Serializable
    data class Line(
        val id: Int,
        val productTitle: String,
        val variantTitle: String,
        val sku: String? = null,
        val expected: Int,
        val received: Int? = null,
        val short: Int = 0,
        val over: Int = 0,
    ) {
        val label: String get() = Fulfilment.label(productTitle, variantTitle)
    }
}

/** What packing a sold line cost (`fulfilment.charges`), taken from the store's next payout. */
@Serializable
data class PackingCharge(
    val id: Int,
    val reference: String,
    val orderReference: String,
    val vendorName: String? = null,
    val centreName: String,
    val createdAt: String,
    val units: Int,
    val ratePerUnit: String,
    val amount: String,
    val deducted: Boolean = false,
)

/** What NetLet has to pick and pack (`fulfilment.pickList`): orders whose lines its centres hold. */
@Serializable
data class PickList(val orders: List<Order> = emptyList(), val truncated: Boolean = false) {
    @Serializable
    data class Order(
        val orderId: Int,
        val reference: String,
        val placedAt: String,
        val centreId: Int,
        val centreName: String,
        val lines: List<Line> = emptyList(),
    )

    @Serializable
    data class Line(
        val lineId: Int,
        val vendorName: String? = null,
        val productTitle: String,
        val variantTitle: String? = null,
        val sku: String? = null,
        val quantity: Int,
    )
}

/** A page of a fulfilment list: its rows and how many there are. */
@Serializable
data class FulfilmentPage<T>(val rows: List<T> = emptyList(), val total: Int = 0, val page: Int = 1, val pageSize: Int = 25)

@Serializable data class Announced(val reference: String)
@Serializable data class Received(val received: Int = 0)
@Serializable data class Packed(val packed: Int = 0)

/**
 * Fulfilled by NetLet's rules — `Shared/commerce/netletFulfilment.ts`, the
 * iPhone's `WarehouseRules`: a shipment names each option once, in whole
 * units within the limits; a count may be nothing, never less; a packing
 * rate is up to six digits with up to three decimals.
 */
object Fulfilment {
    val STATUSES = listOf("announced", "received", "cancelled")

    /** "USB charger — Black"; a lone "Default" option is the product alone. */
    fun label(product: String, variant: String?): String =
        if (variant.isNullOrBlank() || variant == "Default") product else "$product — $variant"

    fun statusKey(status: String) = when (status) {
        "received" -> "fulfilment.statusReceived"
        "cancelled" -> "fulfilment.statusCancelled"
        else -> "fulfilment.statusAnnounced"
    }

    fun statusTone(status: String) = when (status) {
        "received" -> "good"
        "cancelled" -> "neutral"
        else -> "warning"
    }

    /** `inboundProblem`, as a message key, or null. */
    fun inboundProblem(lines: List<Pair<Int, Int>>, maxLines: Int, maxUnits: Int): String? = when {
        lines.isEmpty() -> "fulfilment.noLines"
        lines.size > maxLines -> "fulfilment.tooManyLines"
        lines.any { it.second < 1 || it.second > maxUnits } -> "fulfilment.badQuantity"
        lines.map { it.first }.toSet().size != lines.size -> "fulfilment.duplicateLine"
        else -> null
    }

    /** `validCount`: nothing arrived is a real count. */
    fun validCount(received: Int?, maxUnits: Int): Boolean = received != null && received in 0..maxUnits

    private val RATE = Regex("^\\d{1,6}(\\.\\d{1,3})?$")

    /** `validPackRate`; blank is no fee. */
    fun rateProblem(rate: String): String? {
        val typed = UploadPlan.figure(rate).trim()
        return if (typed.isEmpty() || RATE.matches(typed)) null else "fulfilment.badRate"
    }

    /** What stops an option going on a shipment to [centre], as a message key, or null. */
    fun blocked(variant: SendableVariant, centre: Int?): String? = when {
        variant.preorderStock > 0 -> "fulfilment.blockedPreorder"
        variant.centreId != null && variant.centreId != centre -> "fulfilment.blockedOtherCentre"
        else -> null
    }
}
