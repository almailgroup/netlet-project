package com.netlet.marketplace.model

import com.netlet.marketplace.core.Money
import kotlinx.serialization.Serializable

/** The tax an order froze, as `orders.get` answers it: the amount and the rate it was charged at. */
@Serializable
data class OrderTax(val amount: Money, val rate: String)

/**
 * Where an order is, read off its lines — `orderProgress` in
 * `Shared/commerce/orderProgress.ts`, the iPhone's `ReceiptRules.progress`:
 * a cancelled line holds nothing back, a returned one still arrived, and the
 * furthest-behind line still coming decides.
 */
object OrderProgressRule {
    data class Line(val fulfilment: String, val deliveredAt: String? = null, val preordered: Boolean = false)

    fun of(status: String, lines: List<Line>): OrderProgress {
        val coming = lines.filter { it.fulfilment != "cancelled" }
        if (status == "cancelled" || coming.isEmpty()) return OrderProgress(kind = "cancelled")
        val kept = coming.filter { it.fulfilment != "returned" }
        if (kept.isEmpty()) return OrderProgress(kind = "returned")
        val delivered = kept.filter { it.fulfilment == "delivered" }
        if (delivered.size == kept.size) {
            // The day the last of it arrived, which is the day the order did.
            return OrderProgress(kind = "delivered", at = delivered.mapNotNull { it.deliveredAt }.maxOrNull())
        }
        if (delivered.isNotEmpty()) return OrderProgress(kind = "partlyDelivered", delivered = delivered.size, of = kept.size)
        if (kept.any { it.fulfilment == "shipped" }) return OrderProgress(kind = "onTheWay")
        if (kept.any { it.fulfilment == "preparing" }) return OrderProgress(kind = "preparing")
        return OrderProgress(kind = "received", preordered = kept.all { it.preordered })
    }
}

/**
 * The receipt's rules — `Shared/commerce/orderReceipt.ts` in Kotlin, the
 * iPhone's `ReceiptRules`, tested on the same cases: the till's sum in its
 * own order, how it stands with the money, how it was paid, a gift card's
 * code masked and the file's name.
 */
object ReceiptRules {
    /** The order's figures as it froze them. */
    data class Figures(
        val status: String,
        val paymentMethod: String?,
        val itemsTotal: Money,
        val deliveryTotal: Money,
        val grandTotal: Money,
        val discountCode: String? = null,
        val discountValue: Money = Money(0),
        val pointsSpent: Int = 0,
        val pointsValue: Money = Money(0),
        val giftCardCode: String? = null,
        val giftCardValue: Money = Money(0),
    )

    enum class RowKind { SUBTOTAL, DELIVERY, TAX, DISCOUNT, POINTS, GIFT_CARD, TOTAL }

    /** One line of the sum: a reduction is drawn with a minus, free delivery as the word, the total larger. */
    data class Row(
        val kind: RowKind,
        val amount: Money,
        val minus: Boolean = false,
        val free: Boolean = false,
        val strong: Boolean = false,
        val params: Map<String, String> = emptyMap(),
    )

    sealed interface Payment {
        data object Paid : Payment
        data object PaidOnline : Payment
        data object Refunded : Payment
        data object Cancelled : Payment
        data object NothingDue : Payment
        data class OnDelivery(val amount: Money, val reduced: Boolean) : Payment
    }

    enum class Method { COD, KNET, CARD, APPLE_PAY }

    private val ONLINE = setOf("knet", "card", "apple_pay")

    /**
     * The sum, in the till's own order (`settle`): the goods, delivery and tax,
     * then the order's code, the points and the gift card, then the total. A
     * reduction that took nothing is not printed; delivery is, as free.
     */
    fun rows(order: Figures, tax: OrderTax?): List<Row> = buildList {
        add(Row(RowKind.SUBTOTAL, order.itemsTotal))
        add(if (order.deliveryTotal.fils == 0L) Row(RowKind.DELIVERY, order.deliveryTotal, free = true) else Row(RowKind.DELIVERY, order.deliveryTotal))
        if (tax != null && tax.amount.fils > 0) add(Row(RowKind.TAX, tax.amount, params = mapOf("rate" to tax.rate)))
        if (order.discountValue.fils > 0) add(Row(RowKind.DISCOUNT, order.discountValue, minus = true, params = mapOf("code" to (order.discountCode ?: ""))))
        if (order.pointsValue.fils > 0) add(Row(RowKind.POINTS, order.pointsValue, minus = true, params = mapOf("points" to order.pointsSpent.toString())))
        if (order.giftCardValue.fils > 0) add(Row(RowKind.GIFT_CARD, order.giftCardValue, minus = true, params = mapOf("code" to (order.giftCardCode?.let(::maskedCardCode) ?: ""))))
        add(Row(RowKind.TOTAL, order.grandTotal, strong = true))
    }

    /**
     * How it stands with the money: paid, paid online instead, refunded,
     * cancelled, or what is still to pay at the door — less than the total
     * once something in it was cancelled.
     */
    fun payment(status: String, paymentMethod: String?, grandTotal: Money, owedNow: Money): Payment = when {
        status == "paid" -> Payment.Paid
        status == "refunded" -> Payment.Refunded
        status == "cancelled" -> Payment.Cancelled
        paymentMethod in ONLINE -> Payment.PaidOnline
        owedNow.fils <= 0 -> Payment.NothingDue
        else -> Payment.OnDelivery(owedNow, reduced = owedNow.fils < grandTotal.fils)
    }

    /** How it was paid: cash on delivery unless an online way was chosen. */
    fun method(paymentMethod: String?): Method = when (paymentMethod) {
        "knet" -> Method.KNET
        "card" -> Method.CARD
        "apple_pay" -> Method.APPLE_PAY
        else -> Method.COD
    }

    /**
     * A gift card's code is a bearer value — whoever reads it can spend what is
     * left on the card — and a receipt is a file that gets forwarded. Only its
     * last four characters are printed.
     */
    fun maskedCardCode(code: String): String {
        val clean = code.trim()
        return if (clean.length <= 4) clean else "•••• ${clean.takeLast(4)}"
    }

    /** The file's name: the shop and the order, so a folder of them sorts. */
    fun fileName(reference: String): String = "NetLet-receipt-${reference.replace(Regex("[^A-Za-z0-9-]"), "")}.pdf"
}
