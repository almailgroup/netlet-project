package com.netlet.marketplace.model

import com.netlet.marketplace.core.Money
import kotlinx.serialization.Serializable

/**
 * What a code would do to this bag (`orders.quoteVoucher`): a discount off the
 * goods, or a gift card paying toward what is left, or why not.
 */
@Serializable
data class VoucherQuote(
    val ok: Boolean,
    val kind: String? = null,
    val amount: Money? = null,
    val remaining: Money? = null,
    val reason: String? = null,
)

/**
 * The order writer's own sum (`settle`), the iPhone's `Till` and the web's
 * `useSavingsBill`: the goods (less each product's own code), delivery and
 * tax, then the order's code, then the points, then the gift card against
 * what is left — each capped at what is still owed, never below nothing.
 */
object Till {
    data class Bill(val discount: Money, val points: Money, val giftCard: Money, val payable: Money) {
        /** Anything taken off at all, so a summary knows to draw the rows. */
        val reduced: Boolean get() = !discount.isZero || !points.isZero || !giftCard.isZero
    }

    /** What these points are worth spent inside NetLet. */
    fun spendValue(points: Int, filsPerPoint: Int): Money = Money(maxOf(0, points).toLong() * filsPerPoint)

    /** The most of an order a balance may pay for: points are a discount, not a deposit, so never more than the total. */
    fun pointsSpendable(points: Int, total: Money, filsPerPoint: Int): Int =
        minOf(maxOf(0, points).toLong(), maxOf(0L, total.fils) / maxOf(1, filsPerPoint)).toInt()

    /** The lesser of what is left on the card and what is still owed. */
    fun giftCardPayment(remaining: Money, owed: Money): Money = if (remaining.fils < owed.fils) remaining else owed

    fun settle(goods: Money, delivery: Money, tax: Money = Money.ZERO, discount: Money = Money.ZERO, points: Money = Money.ZERO, giftCard: Money = Money.ZERO): Bill {
        // Tax (0087) is on the goods, before the code, the points and the card.
        val total = goods + delivery + tax
        val off = capped(discount, total)
        val afterDiscount = total - off
        val pointsOff = capped(points, afterDiscount)
        val afterPoints = afterDiscount - pointsOff
        val card = capped(giftCard, afterPoints)
        return Bill(off, pointsOff, card, afterPoints - card)
    }

    /**
     * The whole bill from a bag, a discount code's quote, a gift card's and
     * the points chosen. A quote of the other kind, or a refused one, takes
     * nothing off.
     */
    fun bill(cart: Cart, discount: VoucherQuote?, gift: VoucherQuote?, balance: Int, usePoints: Boolean, filsPerPoint: Int): Bill {
        val discountOff = if (discount?.ok == true && discount.kind == "discount") discount.amount ?: Money.ZERO else Money.ZERO
        val afterDiscount = cart.total - discountOff
        val pointsOff = if (usePoints) spendValue(pointsSpendable(balance, afterDiscount, filsPerPoint), filsPerPoint) else Money.ZERO
        val card = gift?.takeIf { it.ok && it.kind == "gift" }
        val giftOff = card?.let { giftCardPayment(it.remaining ?: it.amount ?: Money.ZERO, afterDiscount - pointsOff) } ?: Money.ZERO
        // The goods are what the shopper pays for them: less each product's own code (0074).
        return settle(cart.subtotal - (cart.codeDiscount ?: Money.ZERO), cart.delivery.total, cart.tax?.amount ?: Money.ZERO, discountOff, pointsOff, giftOff)
    }

    private fun capped(amount: Money, ceiling: Money): Money = if (amount.fils > ceiling.fils) ceiling else Money(maxOf(0L, amount.fils))

    /** A code as the shop reads it: upper case, spaces and dashes dropped — the server's `normaliseCode`. */
    fun normalise(code: String): String = code.trim().uppercase().filter { !it.isWhitespace() && it != '-' }
}
