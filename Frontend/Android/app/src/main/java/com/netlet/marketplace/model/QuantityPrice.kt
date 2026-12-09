package com.netlet.marketplace.model

import com.netlet.marketplace.core.Money

/**
 * What the product page's price says for the quantity chosen —
 * `Shared/commerce/quantityPrice.ts` in Kotlin, the iPhone's `QuantityPrice`,
 * on the same cases: the price of one plus the extras ticked for it (per
 * unit, as the bag charges them), times how many, in fils; the was-price the
 * same sum on the was-price; and the unit line always drawn, naming the step
 * for something sold by weight or volume rather than "each".
 */
data class QuantityPrice(
    val total: Money,
    val wasTotal: Money?,
    val unit: Money,
    val quantity: Int,
    val withExtras: Boolean,
    /** One step of something sold by weight or volume ("500 g"), or null for a counted product. */
    val step: Step?,
) {
    data class Step(val value: Double, val unit: String)

    /** The unit line's sentence, by quantity, extras and how the thing is sold. */
    val unitLineKey: String
        get() {
            val many = quantity > 1
            return when {
                step != null -> if (many) "product.pricePerStepTimes" else "product.pricePerStep"
                withExtras -> if (many) "product.priceEachTimesExtras" else "product.priceEachExtras"
                else -> if (many) "product.priceEachTimes" else "product.priceEach"
            }
        }

    companion object {
        private val DIMENSION = mapOf("g" to "mass", "kg" to "mass", "ml" to "volume", "l" to "volume")
        private val BASE_PER_UNIT = mapOf("g" to 1L, "kg" to 1000L, "ml" to 1L, "l" to 1000L)

        fun of(price: Money, compareAt: Money? = null, quantity: Int, extras: List<Money> = emptyList(), measure: Measure? = null): QuantityPrice {
            val many = quantity.coerceAtLeast(1)
            val extrasEach = extras.fold(0L) { sum, extra -> sum + extra.fils }
            val unit = Money(price.fils + extrasEach, price.currencyCode)
            val was = compareAt?.takeIf { it.fils > price.fils }?.let { Money(it.fils + extrasEach, it.currencyCode) }
            return QuantityPrice(
                total = Money(unit.fils * many, unit.currencyCode),
                wasTotal = was?.let { Money(it.fils * many, it.currencyCode) },
                unit = unit,
                quantity = many,
                withExtras = extras.isNotEmpty(),
                step = measure?.let { stepOf(it) },
            )
        }

        /**
         * One step of a measured product, in the canonical unit from one of it
         * up (1.5 kg) and in the small unit below (500 g) — `measureOf`'s rule.
         * Null for a counted product or a step that is not a whole number of
         * grams or millilitres.
         */
        fun stepOf(measure: Measure): Step? {
            val dimension = DIMENSION[measure.unit] ?: return null
            if (!measure.stepAmount.isFinite() || measure.stepAmount <= 0) return null
            val raw = measure.stepAmount * BASE_PER_UNIT.getValue(measure.unit)
            val base = Math.round(raw)
            if (kotlin.math.abs(raw - base) > 1e-9 || base <= 0) return null
            val canonical = if (dimension == "mass") "kg" else "l"
            return if (base >= 1000) Step(Math.round(base / 1000.0 * 1000) / 1000.0, canonical)
            else Step(base.toDouble(), if (dimension == "mass") "g" else "ml")
        }
    }
}
