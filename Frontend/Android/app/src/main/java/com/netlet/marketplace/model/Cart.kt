package com.netlet.marketplace.model

import com.netlet.marketplace.core.Language
import com.netlet.marketplace.core.Money
import kotlinx.serialization.Serializable

/**
 * The bag, as the server prices it (`Cart` in `Shared/commerce/types.ts`). A
 * bag stores no prices: every figure here is what the server computed when
 * it was read, which is why the app never adds up a total itself.
 */
@Serializable
data class Cart(
    val id: String,
    val items: List<CartItem> = emptyList(),
    val itemCount: Int = 0,
    val subtotal: Money = Money.ZERO,
    val delivery: CartDelivery = CartDelivery(),
    val total: Money = Money.ZERO,
    val codeDiscount: Money? = null,
    val tax: CartTax? = null,
) {
    val isEmpty: Boolean get() = items.isEmpty()

    /** The plain line for a variant — no extras, no set — which a card adds to and counts. */
    fun plainLine(variantId: String): CartItem? = items.firstOrNull { it.variantId == variantId && it.addons.isNullOrEmpty() && it.bundleName == null }
}

@Serializable
data class CartTax(val amount: Money, val ratePercent: String)

@Serializable
data class CartDelivery(
    val total: Money = Money.ZERO,
    val perVendor: List<CartDeliveryLine> = emptyList(),
    val memberWaived: Money? = null,
)

@Serializable
data class CartDeliveryLine(
    val vendorId: Int? = null,
    val vendorName: String? = null,
    val fee: Money = Money.ZERO,
    val goods: Money? = null,
    val toFree: Money? = null,
    val choice: String? = null,
)

@Serializable
data class CartAddon(val id: String? = null, val label: String = "", val labelAr: String? = null, val price: Money? = null)

@Serializable
data class CartStore(val id: Int? = null, val name: String, val nameAr: String? = null, val slug: String) {
    fun name(language: Language): String = if (language == Language.AR && !nameAr.isNullOrBlank()) nameAr else name
}

@Serializable
data class CartItem(
    val lineId: String,
    val variantId: String,
    val productHandle: String,
    val productTitle: String,
    val productTitleAr: String? = null,
    val variantTitle: String = "",
    val image: ProductImage? = null,
    val unitPrice: Money,
    val quantity: Int,
    val lineTotal: Money,
    val bundleName: String? = null,
    val addons: List<CartAddon>? = null,
    val vendor: CartStore? = null,
    val productId: String? = null,
    val maxQuantity: Int? = null,
    val agreedFrom: Money? = null,
) {
    fun title(language: Language): String = if (language == Language.AR && !productTitleAr.isNullOrBlank()) productTitleAr else productTitle

    /** A lone "Default" names nothing a shopper chose. */
    val variantLabel: String? get() = variantTitle.takeUnless { it.isBlank() || it == "Default" }
}
