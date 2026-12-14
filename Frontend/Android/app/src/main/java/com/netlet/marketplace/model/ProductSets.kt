package com.netlet.marketplace.model

import com.netlet.marketplace.core.Language
import com.netlet.marketplace.core.Money
import kotlinx.serialization.Serializable

/**
 * A set this variant is part of, cheaper together (`commerce.bundlesForVariant`,
 * the iPhone's `ProductBundle`): its members, its price, what they come to
 * apart and what it saves. A set goes into the bag whole or not at all.
 */
@Serializable
data class ProductBundle(
    val id: Int,
    val name: String,
    val nameAr: String? = null,
    val crossVendor: Boolean = false,
    val bundlePrice: Money,
    val separately: Money,
    val saving: Money,
    val members: List<Member> = emptyList(),
) {
    @Serializable
    data class Member(
        val variantId: Int,
        val productTitle: String,
        val productTitleAr: String? = null,
        val quantity: Int = 1,
        val vendorName: String? = null,
        val vendorNameAr: String? = null,
    ) {
        fun title(language: Language): String = inLanguage(productTitle, productTitleAr, language)
        fun store(language: Language): String? = vendorName?.let { inLanguage(it, vendorNameAr, language) }
    }

    fun name(language: Language): String = inLanguage(name, nameAr, language)
}

/** Something shoppers bought with this product, and how often (`together.forProduct`). */
@Serializable
data class Complement(val product: Product, val confidence: Double = 0.0, val crossVendor: Boolean = false)

/** A name in the page's language where it has one: a set's, an item's, a store's. */
fun inLanguage(english: String, arabic: String?, language: Language): String =
    if (language == Language.AR && !arabic.isNullOrBlank()) arabic else english
