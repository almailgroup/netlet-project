package com.netlet.marketplace.model

import com.netlet.marketplace.core.Language
import com.netlet.marketplace.core.Money
import kotlinx.serialization.Serializable

/** Who is signed in (`auth.me`): the iPhone app's `User`. */
@Serializable
data class User(
    val id: Int,
    val email: String? = null,
    val phone: String? = null,
    val name: String? = null,
    val role: String = "user",
) {
    val firstName: String? get() = name?.trim()?.split(' ')?.firstOrNull()?.takeIf { it.isNotEmpty() }
}

/** Creating an account sends a code first and makes nothing (`auth.register`). */
@Serializable
data class RegistrationResult(val status: String, val email: String)

@Serializable
data class CodeStarted(val sent: Boolean = true, val email: String)

@Serializable
data class SignupOptions(val captchaSiteKey: String? = null)

@Serializable
data class ProfileAnswer(val locale: String? = null, val deliveryZoneId: String? = null, val cartId: String? = null)

/** A Kuwaiti address in its parts, in the order a driver reads them. */
@Serializable
data class AddressParts(
    val area: String? = null,
    val block: String? = null,
    val street: String? = null,
    val avenue: String? = null,
    val building: String? = null,
    val floor: String? = null,
    val apartment: String? = null,
    val paciNumber: String? = null,
)

@Serializable
data class Pin(val lat: Double, val lng: Double)

@Serializable
data class SavedAddress(
    val id: Int,
    val label: String,
    val contactName: String? = null,
    val contactPhone: String? = null,
    val governorate: String? = null,
    val addressLine: String? = null,
    val addressNotes: String? = null,
    val parts: AddressParts? = null,
    val pin: Pin? = null,
)

@Serializable
data class PlacedOrder(val reference: String, val total: Money)

@Serializable
data class OrderProgress(
    val kind: String,
    val preordered: Boolean = false,
    val delivered: Int? = null,
    val of: Int? = null,
    /** When everything arrived, for `delivered`. */
    val at: String? = null,
)

@Serializable
data class OrderSummary(
    val id: Int,
    val reference: String,
    val status: String,
    val grandTotal: Money,
    val paymentMethod: String? = null,
    val placedAt: String,
    val summary: Summary,
) {
    @Serializable
    data class Summary(val lineCount: Int = 0, val first: First? = null, val photos: List<String> = emptyList(), val progress: OrderProgress)

    @Serializable
    data class First(val title: String, val variant: String? = null)
}

@Serializable
data class OrderPage(val rows: List<OrderSummary> = emptyList(), val total: Int = 0, val page: Int = 1, val pageSize: Int = 20)

@Serializable
data class OrderRecord(
    val id: Int,
    val reference: String,
    val status: String,
    val itemsTotal: Money,
    val deliveryTotal: Money,
    val grandTotal: Money,
    val discountValue: Money? = null,
    val paymentMethod: String? = null,
    val contactName: String? = null,
    val contactPhone: String? = null,
    val addressLine: String? = null,
    val placedAt: String,
)

@Serializable
data class OrderLine(
    val id: Int,
    val vendorName: String? = null,
    val productTitle: String,
    val variantTitle: String? = null,
    val unitPrice: Money,
    val quantity: Int,
    val lineTotal: Money,
    val fulfilment: String = "pending",
    val photo: String? = null,
    val productHandle: String? = null,
) {
    val variantLabel: String? get() = variantTitle?.takeUnless { it.isBlank() || it == "Default" }
}

@Serializable
data class OrderDetail(val order: OrderRecord, val lines: List<OrderLine> = emptyList())

/** A governorate and its areas, Kuwait's list (`kuwait.json`). */
@Serializable
data class Governorate(val id: String, val label: String, val labelAr: String) {
    fun label(language: Language) = if (language == Language.AR) labelAr else label
}

@Serializable
data class AreaName(val en: String, val ar: String) {
    fun name(language: Language) = if (language == Language.AR) ar else en
}

@Serializable
data class Kuwait(
    val governorates: List<Governorate>,
    val areas: Map<String, List<AreaName>>,
    val requiredParts: List<String> = listOf("area", "block", "street", "building"),
    val partMax: Map<String, Int> = emptyMap(),
)
