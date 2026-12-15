package com.netlet.marketplace.model

import com.netlet.marketplace.core.Money
import kotlinx.serialization.Serializable

/**
 * One product as its editor reads it (`inventory.products.get`), the
 * iPhone's `EditableProduct`: everything a section shows, and the variants
 * with their own prices, options and stock.
 */
@Serializable
data class EditableProduct(
    val id: Int,
    val vendorId: Int,
    val categoryId: Int? = null,
    val handle: String,
    val title: String,
    val titleAr: String? = null,
    val description: String? = null,
    val descriptionAr: String? = null,
    val status: String,
    val reviewNote: String? = null,
    val tags: List<String> = emptyList(),
    /** Why a was-price is withheld from shoppers: "missing" or "expired" permit. */
    val offerHidden: String? = null,
    val images: List<Image> = emptyList(),
    val variants: List<Variant> = emptyList(),
    /** Its warranty plans, installation and other extras, each with the id a save sends back. */
    val addons: List<Addon> = emptyList(),
    /** NetLet's rate for this product alone, over its store's (admin-only to change). */
    val commissionPercent: String? = null,
    val commissionFixed: String? = null,
    /** The rate the store offers this product to affiliates at, null when it does not (3.7.1). */
    val affiliatePercent: String? = null,
    /** Whether shoppers may ask for a better price: null follows the store. */
    val acceptsOffers: Boolean? = null,
    /** The seller's shipping band, null for the store's. */
    val deliverySpeed: String? = null,
    /** How big it is for delivery, null for not said. */
    val sizeClass: String? = null,
    /** Its specification rows (and the condition and review score, which other controls own). */
    val attributes: List<com.netlet.marketplace.model.ProductAttribute> = emptyList(),
    val sizeChart: SizeChart? = null,
) {
    /** Whether it is in the refurbished section (`conditionOf`). */
    val isRefurbished: Boolean get() = SpecRules.isRefurbished(attributes)

    @Serializable
    data class Addon(
        val id: Int,
        val kind: String,
        val label: String,
        val labelAr: String? = null,
        val price: String,
        /** A warranty plan's length in months (migration 0083). */
        val warrantyMonths: Int? = null,
    )

    @Serializable
    data class Image(val url: String, val altText: String? = null, val kind: String = "image", val posterUrl: String? = null)

    @Serializable
    data class Variant(
        val id: Int,
        val sku: String? = null,
        val title: String,
        val price: String,
        val compareAtPrice: String? = null,
        val stock: Int = 0,
        val preorderStock: Int? = null,
        /** The day a pre-order ships, as the server sends a date. */
        val preorderReleaseAt: String? = null,
        /** NetLet's centre holds it: the seller no longer counts it. */
        val centreId: Int? = null,
        val memberPrice: String? = null,
        val unit: String? = null,
        val stepAmount: String? = null,
        val options: Map<String, String>? = null,
    ) {
        val step: Double get() = stepAmount?.toDoubleOrNull() ?: 1.0
    }
}

/**
 * The editor's vocabulary, from `portal.json`'s `editor` block — the units a
 * product is sold in, the reasons stock moves, the options' ceilings — the
 * shared `units.ts` and `stockMoves.ts`, so the editor offers exactly what the
 * server takes.
 */
@Serializable
data class EditorRules(
    val sellUnits: List<String> = listOf("each"),
    val basePerUnit: Map<String, Int> = mapOf("each" to 1),
    val dimensionOf: Map<String, String> = mapOf("each" to "count"),
    val canonical: Map<String, String> = mapOf("count" to "each"),
    val stockReasons: List<String> = listOf("received", "sold", "damaged", "correction", "returned"),
    val optionNameMax: Int = 60,
    val optionValueMax: Int = 120,
    /** The shipping bands a seller picks from (`DELIVERY_SPEEDS`). */
    val deliverySpeeds: List<String> = listOf("same_day", "next_day", "two_to_four", "up_to_week", "made_to_order"),
    /** Warranty and installation (`addons.ts`): the lengths a plan may run, how many extras a product carries, a name's longest. */
    val warrantyMonths: List<Int> = listOf(6, 12, 24, 36, 48, 60),
    val maxAddons: Int = 10,
    val addonNameMax: Int = 160,
    /** Each department's specification rows (`ATTRIBUTE_SCHEMA`), and each subcategory's own after them (`subcategoryFields.ts`). */
    val attributeSchema: Map<String, List<SpecField>> = emptyMap(),
    val subcategorySchema: Map<String, Map<String, List<SpecField>>> = emptyMap(),
    /** How big a product is for delivery, and the vehicle each needs (`vehicle.ts`). */
    val sizeClasses: List<String> = listOf("small", "medium", "large", "oversize"),
    val vehicleByClass: Map<String, String> = mapOf("small" to "bike", "medium" to "car", "large" to "van", "oversize" to "truck"),
    /** A size chart's measurements, their bounds in centimetres and its ceilings (`sizeGuide.ts`). */
    val measures: List<String> = listOf("chest", "waist", "hips", "inseam", "footLength", "height"),
    val measureBounds: Map<String, MeasureBounds> = emptyMap(),
    val maxSizes: Int = 20,
    val maxSizeLabel: Int = 20,
)

/** The listing's ceilings (`rules.json`'s `listing`, `productDraft.ts`). */
@Serializable
data class ListingLimits(
    val maxTitle: Int = 255,
    val maxSku: Int = 120,
    val maxStock: Int = 1_000_000,
    val maxDescription: Int = 20_000,
    val maxPhotos: Int = 12,
    /** Where a listing is published only with its warranty stated (`WARRANTY_REQUIRED_DEPARTMENTS`). */
    val warrantyRequiredDepartments: List<String> = listOf("electronics"),
)

/** The new-product form's boxes, as typed (`ProductDraft` in `productDraft.ts`). */
data class ProductDraft(
    val title: String = "",
    val titleAr: String = "",
    val price: String = "",
    val compareAtPrice: String = "",
    val sku: String = "",
    val stock: String = "",
    val description: String = "",
    val warranty: String = "",
)

/** A name and value of a variant's option, as typed. */
data class OptionPair(val name: String, val value: String)

/**
 * The editor's small rules, each the shared function of the same name
 * (`productDraft.ts`, `stockMoves.ts`, `units.ts`, `membership.ts`), so the
 * editor says under a box what the server would refuse after the press.
 * Digits are folded by the caller first, as the server reads Latin alone.
 */
object ListingChecks {
    const val MAX_TAG = 60
    const val MAX_TAGS = 40
    private val MONEY = Regex("^[0-9]{1,9}(\\.[0-9]{1,3})?$")
    private val WEB = Regex("^https?://\\S+$", RegexOption.IGNORE_CASE)
    private val UPLOADED = Regex("^/media/[A-Za-z0-9_-]{16,64}\\.(?:webp|jpg)$")

    /** Arabic-Indic digits and the Arabic decimal mark as an English keyboard types them. */
    fun fold(text: String): String = text.map {
        when (it) {
            in '٠'..'٩' -> '0' + (it - '٠')
            '٫' -> '.'
            else -> it
        }
    }.joinToString("")

    /** The tags box's list: split on commas, trimmed, the blanks dropped. */
    fun tags(text: String): List<String> = text.split(',').map { it.trim() }.filter { it.isNotEmpty() }

    /** What the tags box would be refused for, and the figure its sentence names. */
    fun tagsProblem(text: String): Pair<String, Int>? {
        val list = tags(text)
        if (list.size > MAX_TAGS) return "admin.tooManyTags" to MAX_TAGS
        if (list.any { it.length > MAX_TAG }) return "admin.tagTooLong" to MAX_TAG
        return null
    }

    /** An address a gallery takes: an absolute web address, or one of NetLet's own uploads by its path. */
    fun photoUrlProblem(url: String): String? {
        val value = url.trim()
        if (value.isEmpty()) return null
        return if (WEB.matches(value) || UPLOADED.matches(value)) null else "admin.newPhotoUrl"
    }

    data class GalleryProblems(val url: List<String?>, val poster: List<String?>, val tooMany: Boolean)

    /** What the gallery's Save would be refused for, row by row; a blank row is left out by the save, so neither judged nor counted. */
    fun galleryProblems(rows: List<EditableProduct.Image>, maxPhotos: Int): GalleryProblems {
        val filled = rows.count { it.url.isNotBlank() }
        return GalleryProblems(
            url = rows.map { photoUrlProblem(it.url) },
            poster = rows.map { if (it.kind == "video" && it.url.isNotBlank()) photoUrlProblem(it.posterUrl.orEmpty()) else null },
            tooMany = filled > maxPhotos,
        )
    }

    /**
     * What Create would be refused for, box by box, in the form's order
     * (`draftProblems`): both names, a warranty where the department needs
     * one, a price above nothing, a was-price that is really higher, the SKU,
     * a whole number of items, the description's length.
     */
    fun draftProblems(draft: ProductDraft, departmentSlug: String?, limits: ListingLimits = ListingLimits()): Map<String, String> {
        val problems = linkedMapOf<String, String>()
        val title = draft.title.trim()
        if (title.isEmpty()) problems["title"] = "admin.newTitleRequired" else if (title.length > limits.maxTitle) problems["title"] = "admin.newTooLong"
        // Required: the Arabic page showed the English name for every product whose seller skipped it.
        val titleAr = draft.titleAr.trim()
        if (titleAr.isEmpty()) problems["titleAr"] = "admin.newTitleArRequired" else if (titleAr.length > limits.maxTitle) problems["titleAr"] = "admin.newTooLong"
        val warranty = draft.warranty.trim()
        if (departmentSlug != null && departmentSlug in limits.warrantyRequiredDepartments && warranty.isEmpty()) problems["warranty"] = "admin.newWarrantyRequired"
        else if (warranty.length > 200) problems["warranty"] = "admin.newTooLong"
        val price = draft.price.trim()
        when {
            price.isEmpty() -> problems["price"] = "admin.newPriceRequired"
            !MONEY.matches(price) -> problems["price"] = "admin.newPriceShape"
            // A product at nothing is buyable for nothing the moment it is live, which publishing refuses.
            (Money.parseFils(price) ?: 0) <= 0 -> problems["price"] = "admin.newPricePositive"
        }
        val was = draft.compareAtPrice.trim()
        if (was.isNotEmpty()) {
            if (!MONEY.matches(was)) problems["compareAtPrice"] = "admin.newPriceShape"
            // Equal or lower is not a saving, and the shop would strike through a price that is not higher.
            else if (MONEY.matches(price) && (Money.parseFils(was) ?: 0) <= (Money.parseFils(price) ?: 0)) problems["compareAtPrice"] = "admin.newWasHigher"
        }
        if (draft.sku.trim().length > limits.maxSku) problems["sku"] = "admin.newTooLong"
        val stock = draft.stock.trim()
        if (stock.isNotEmpty() && (!stock.all { it in '0'..'9' } || (stock.toLongOrNull() ?: Long.MAX_VALUE) > limits.maxStock)) problems["stock"] = "admin.newStockShape"
        if (draft.description.length > limits.maxDescription) problems["description"] = "admin.newTooLong"
        return problems
    }

    /** What a variant's Save would be refused for, box by box: title, sku, price, compareAtPrice, preorderStock. */
    fun variantProblems(title: String, sku: String, price: String, compareAt: String, preorder: String, held: Boolean, limits: ListingLimits = ListingLimits()): Map<String, String> {
        val found = mutableMapOf<String, String>()
        if (title.isBlank()) found["title"] = "admin.variantNeedName"
        if (sku.trim().length > limits.maxSku) found["sku"] = "admin.newTooLong"
        val typed = price.trim()
        if (typed.isEmpty()) found["price"] = "admin.newPriceRequired" else if (!MONEY.matches(typed)) found["price"] = "admin.newPriceShape"
        val was = compareAt.trim()
        if (was.isNotEmpty() && !MONEY.matches(was)) found["compareAtPrice"] = "admin.newPriceShape"
        val allowance = preorder.trim()
        val count = allowance.toLongOrNull()
        if (!allowance.all { it.isDigit() } || allowance.isEmpty() || count == null || count > limits.maxStock) {
            found["preorderStock"] = "admin.newStockShape"
        } else if (held && count > 0) {
            found["preorderStock"] = "fulfilment.noPreorder"
        }
        return found
    }

    /** Received and returned add, sold and damaged take away, a correction goes either way, and a change of nothing is not one. */
    fun stockMoveProblem(delta: Int, reason: String): String? = when {
        delta == 0 -> "stock.zeroChange"
        (reason == "received" || reason == "returned") && delta < 0 -> "stock.wrongDirection"
        (reason == "sold" || reason == "damaged") && delta > 0 -> "stock.wrongDirection"
        else -> null
    }

    /** `memberPriceProblem`: a member price is below the shelf and above nothing; none is no problem. */
    fun memberPriceProblem(list: Money?, member: String): String? {
        val typed = member.trim()
        if (typed.isEmpty()) return null
        val price = Money.parse(typed) ?: return "membership.priceInvalid"
        if (list == null) return "membership.priceInvalid"
        if (price.fils <= 0) return "membership.priceZero"
        if (price.fils >= list.fils) return "membership.priceNotBelow"
        return null
    }

    /** The pairs as saved: trimmed, a wholly blank row dropped. A half-filled row is `optionProblem`'s to refuse. */
    fun optionsRecord(pairs: List<OptionPair>): Map<String, String> =
        pairs.map { it.name.trim() to it.value.trim() }.filter { it.first.isNotEmpty() && it.second.isNotEmpty() }.toMap()

    fun optionProblem(pairs: List<OptionPair>, rules: EditorRules = EditorRules()): String? {
        val seen = mutableSetOf<String>()
        for (pair in pairs) {
            val name = pair.name.trim()
            val value = pair.value.trim()
            if (name.isEmpty() && value.isEmpty()) continue
            if (name.isEmpty() || value.isEmpty()) return "admin.optionHalf"
            if (name.length > rules.optionNameMax || value.length > rules.optionValueMax) return "admin.optionTooLong"
            // "Colour" and "colour" would be two rows on the product page.
            if (!seen.add(name.lowercase())) return "admin.optionDuplicate"
        }
        return null
    }

    /** The names whose value differs between at least two variants. */
    fun varyingOptionNames(variants: List<Map<String, String>>): List<String> {
        val order = mutableListOf<String>()
        val values = mutableMapOf<String, MutableSet<String>>()
        for (options in variants) {
            for ((name, value) in options.toSortedMap()) {
                if (name !in values) order += name
                values.getOrPut(name) { mutableSetOf() } += value
            }
        }
        return order.filter { (values[it]?.size ?: 0) > 1 }
    }

    /** Whether the options tell every variant apart — the condition for shoppers choosing by option rather than by name. */
    fun optionsDistinguish(variants: List<Map<String, String>>): Boolean {
        if (variants.size < 2) return false
        val varying = varyingOptionNames(variants)
        if (varying.isEmpty() || !variants.all { options -> varying.all { it in options } }) return false
        return variants.map { options -> varying.joinToString("\u001f") { options[it].orEmpty() } }.toSet().size == variants.size
    }

    /** A step the shop can sell: a counted product in ones, a measured one in a whole number of grams or millilitres. */
    fun isValidMeasure(rules: EditorRules, unit: String, step: Double): Boolean {
        if (unit !in rules.sellUnits || !step.isFinite() || step <= 0) return false
        if (rules.dimensionOf[unit] == "count") return step == 1.0
        val base = step * (rules.basePerUnit[unit] ?: 1)
        return Math.rint(base) == base
    }

    /** The price per kilo or litre, worked in fils and rounded once; null for a counted product, where it is just the price. */
    fun unitPrice(rules: EditorRules, stepPrice: Money, unit: String, step: Double): Pair<Money, String>? {
        if (!isValidMeasure(rules, unit, step)) return null
        val dimension = rules.dimensionOf[unit] ?: return null
        if (dimension == "count") return null
        val canonical = rules.canonical[dimension] ?: return null
        val perCanonical = rules.basePerUnit[canonical] ?: return null
        val base = Math.round(step * (rules.basePerUnit[unit] ?: 1))
        if (base <= 0) return null
        val scaled = stepPrice.fils * perCanonical * 1000 / base
        return Money((scaled + 500) / 1000) to canonical
    }

    /** A unit's dictionary key. */
    fun unitKey(unit: String): String = when (unit) {
        "g" -> "unit.g"
        "kg" -> "unit.kg"
        "ml" -> "unit.ml"
        "l" -> "unit.l"
        else -> "unit.each"
    }

    /** A measured step written as the web writes it: whole without a point, otherwise up to three decimals with trailing zeros dropped. */
    fun stepText(value: Double): String {
        if (value == Math.rint(value)) return value.toLong().toString()
        return String.format(java.util.Locale.ROOT, "%.3f", value).trimEnd('0').trimEnd('.')
    }
}

/**
 * A product's tax as its editor shows it (`inventory.products.tax`, 0087):
 * whether it is taxed by today's rules, at what rate, whether NetLet marked
 * it or it follows the shop's setting, and whether this person may change it.
 */
@Serializable
data class ProductTax(
    val ready: Boolean = false,
    val on: Boolean = false,
    val ratePercent: String = "0",
    val allProducts: Boolean = false,
    /** taxed or exempt; null follows the shop's setting. */
    val choice: String? = null,
    val taxed: Boolean = false,
    val mayChange: Boolean = false,
) {
    companion object {
        val CHOICES = listOf("taxed", "exempt", "follow")
        fun label(choice: String) = when (choice) {
            "taxed" -> "tax.choiceTaxed"
            "exempt" -> "tax.choiceExempt"
            else -> "tax.choiceFollow"
        }
    }
}

/** The rate a store offers a product to affiliates at, after a save. */
@Serializable
data class AffiliatePercent(val percent: String? = null)

/** A product handed to another store: who it went to, and how many of the old store's sets came off. */
@Serializable
data class ProductMoved(val id: Int, val title: String = "", val to: Store, val bundlesWithdrawn: Int = 0) {
    @Serializable data class Store(val id: Int, val name: String)
}

/**
 * What deleting a product would take with it (`inventory.products.deletionCheck`),
 * and what stands in the way: each blocker a message key the dialog says.
 */
@Serializable
data class ProductDeletionCheck(
    val id: Int,
    val title: String = "",
    val variants: Int = 0,
    val images: Int = 0,
    val unitsOnHand: Int = 0,
    val inCarts: Int = 0,
    val savedBy: Int = 0,
    val openOrderLines: Int = 0,
    val bundles: Int = 0,
    val subscriptions: Int = 0,
    val blockers: List<String> = emptyList(),
) {
    /** The rows that go with it, by their dictionary keys, those with nothing left out. */
    val goesWith: List<Pair<String, Int>>
        get() = listOf(
            "admin.deleteCountVariants" to variants, "admin.deleteCountPhotos" to images,
            "admin.deleteCountUnits" to unitsOnHand, "admin.deleteCountCarts" to inCarts,
            "admin.deleteCountSaved" to savedBy, "admin.deleteCountBundles" to bundles,
            "admin.deleteCountSubscriptions" to subscriptions,
        ).filter { it.second > 0 }

    companion object {
        /** The name typed matches the product's, case and outer spaces ignored: the list is a column of near-identical rows. */
        fun nameMatches(typed: String, title: String) = typed.trim().lowercase() == title.trim().lowercase()
    }
}

@Serializable
data class DeletedProduct(val id: Int, val title: String = "")
