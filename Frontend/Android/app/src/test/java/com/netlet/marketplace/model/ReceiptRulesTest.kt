package com.netlet.marketplace.model

import com.netlet.marketplace.core.Money
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * The receipt's rules on `Shared/commerce/orderReceipt.test.ts`'s own cases,
 * and where an order is on `orderProgress.test.ts`'s — the iPhone's
 * `OrderReceiptTests` hold the same.
 */
class ReceiptRulesTest {
    private fun m(amount: String) = Money.parse(amount)!!

    private val plain = ReceiptRules.Figures(
        status = "pending_payment",
        paymentMethod = "cod",
        itemsTotal = m("39.900"),
        deliveryTotal = m("1.500"),
        grandTotal = m("41.400"),
    )

    @Test fun aPlainOrderIsTheGoodsDeliveryAndTheTotal() {
        assertEquals(
            listOf(
                ReceiptRules.Row(ReceiptRules.RowKind.SUBTOTAL, m("39.900")),
                ReceiptRules.Row(ReceiptRules.RowKind.DELIVERY, m("1.500")),
                ReceiptRules.Row(ReceiptRules.RowKind.TOTAL, m("41.400"), strong = true),
            ),
            ReceiptRules.rows(plain, null),
        )
    }

    @Test fun freeDeliveryIsSaidRatherThanLeftOut() {
        assertEquals(
            ReceiptRules.Row(ReceiptRules.RowKind.DELIVERY, m("0.000"), free = true),
            ReceiptRules.rows(plain.copy(deliveryTotal = m("0.000"), grandTotal = m("39.900")), null)[1],
        )
    }

    @Test fun theTillsOrderIsTaxThenTheCodeThePointsAndTheCard() {
        val rows = ReceiptRules.rows(
            plain.copy(
                discountCode = "SAVE5",
                discountValue = m("2.000"),
                pointsSpent = 1500,
                pointsValue = m("1.500"),
                giftCardCode = "GIFT-ABCD-9F2K",
                giftCardValue = m("5.000"),
                grandTotal = m("34.895"),
            ),
            OrderTax(m("1.995"), "5"),
        )
        assertEquals(
            listOf(ReceiptRules.RowKind.SUBTOTAL, ReceiptRules.RowKind.DELIVERY, ReceiptRules.RowKind.TAX, ReceiptRules.RowKind.DISCOUNT, ReceiptRules.RowKind.POINTS, ReceiptRules.RowKind.GIFT_CARD, ReceiptRules.RowKind.TOTAL),
            rows.map { it.kind },
        )
        assertEquals(mapOf("rate" to "5"), rows[2].params)
        assertEquals(true, rows[3].minus); assertEquals(mapOf("code" to "SAVE5"), rows[3].params)
        assertEquals(true, rows[4].minus); assertEquals(mapOf("points" to "1500"), rows[4].params)
        // The card's code is a bearer value: only its last four characters.
        assertEquals(true, rows[5].minus); assertEquals(mapOf("code" to "•••• 9F2K"), rows[5].params)
    }

    @Test fun aReductionThatTookNothingIsNotPrintedNorATaxOfNothing() {
        assertEquals(
            listOf(ReceiptRules.RowKind.SUBTOTAL, ReceiptRules.RowKind.DELIVERY, ReceiptRules.RowKind.TOTAL),
            ReceiptRules.rows(plain, OrderTax(m("0.000"), "5")).map { it.kind },
        )
    }

    @Test fun theOrdersOwnStateIsReadFirst() {
        assertEquals(ReceiptRules.Payment.Paid, ReceiptRules.payment("paid", "cod", m("41.400"), m("0.000")))
        assertEquals(ReceiptRules.Payment.Refunded, ReceiptRules.payment("refunded", "cod", m("41.400"), m("41.400")))
        assertEquals(ReceiptRules.Payment.Cancelled, ReceiptRules.payment("cancelled", "cod", m("41.400"), m("41.400")))
    }

    @Test fun aCashOrderIsPaidAtTheDoorLessWhatWasCancelled() {
        assertEquals(ReceiptRules.Payment.OnDelivery(m("41.400"), reduced = false), ReceiptRules.payment("pending_payment", "cod", m("41.400"), m("41.400")))
        assertEquals(ReceiptRules.Payment.OnDelivery(m("30.000"), reduced = true), ReceiptRules.payment("pending_payment", "cod", m("41.400"), m("30.000")))
        assertEquals(ReceiptRules.Payment.NothingDue, ReceiptRules.payment("pending_payment", "cod", m("41.400"), m("0.000")))
    }

    @Test fun anOrderPaidOnlineInsteadOwesTheDriverNothing() {
        assertEquals(ReceiptRules.Payment.PaidOnline, ReceiptRules.payment("pending_payment", "knet", m("41.400"), m("41.400")))
    }

    @Test fun itNamesHowItWasPaid() {
        assertEquals(ReceiptRules.Method.COD, ReceiptRules.method("cod"))
        assertEquals(ReceiptRules.Method.COD, ReceiptRules.method(null))
        assertEquals(ReceiptRules.Method.KNET, ReceiptRules.method("knet"))
        assertEquals(ReceiptRules.Method.CARD, ReceiptRules.method("card"))
        assertEquals(ReceiptRules.Method.APPLE_PAY, ReceiptRules.method("apple_pay"))
    }

    @Test fun aCardCodeIsMaskedAndTheFileIsNamedByTheOrder() {
        assertEquals("AB", ReceiptRules.maskedCardCode("AB"))
        assertEquals("•••• 1234", ReceiptRules.maskedCardCode("GIFT-1234"))
        assertEquals("NetLet-receipt-NL-20261012-3NJA9.pdf", ReceiptRules.fileName("NL-20261012-3NJA9"))
        assertEquals("NetLet-receipt-NLx.pdf", ReceiptRules.fileName("NL/../x"))
    }

    private fun line(fulfilment: String, deliveredAt: String? = null, preordered: Boolean = false) = OrderProgressRule.Line(fulfilment, deliveredAt, preordered)

    @Test fun anOrderIsWhereItsFurthestBehindLineStillComingIs() {
        val placed = "pending_payment"
        assertEquals(OrderProgress("received"), OrderProgressRule.of(placed, listOf(line("pending"), line("pending"))))
        assertEquals(OrderProgress("received", preordered = true), OrderProgressRule.of(placed, listOf(line("pending", preordered = true))))
        assertEquals(OrderProgress("received"), OrderProgressRule.of(placed, listOf(line("pending", preordered = true), line("pending"))))
        assertEquals(OrderProgress("preparing"), OrderProgressRule.of(placed, listOf(line("preparing"), line("pending"))))
        assertEquals(OrderProgress("onTheWay"), OrderProgressRule.of(placed, listOf(line("shipped"), line("preparing"))))
        assertEquals(OrderProgress("partlyDelivered", delivered = 1, of = 2), OrderProgressRule.of(placed, listOf(line("delivered"), line("shipped"))))
    }

    @Test fun itIsDeliveredOnTheDayTheLastOfItArrived() {
        assertEquals(
            OrderProgress("delivered", at = "2026-10-06T12:00:00.000Z"),
            OrderProgressRule.of("paid", listOf(line("delivered", "2026-10-04T09:00:00.000Z"), line("delivered", "2026-10-06T12:00:00.000Z"))),
        )
        assertNull(OrderProgressRule.of("paid", listOf(line("delivered"), line("cancelled"))).at)
    }

    @Test fun aCancelledLineHoldsNothingBackAndAReturnedOneStillArrived() {
        assertEquals(OrderProgress("onTheWay"), OrderProgressRule.of("pending_payment", listOf(line("cancelled"), line("shipped"))))
        assertEquals(OrderProgress("cancelled"), OrderProgressRule.of("pending_payment", listOf(line("cancelled"), line("cancelled"))))
        assertEquals(OrderProgress("cancelled"), OrderProgressRule.of("cancelled", listOf(line("pending"))))
        assertEquals(OrderProgress("cancelled"), OrderProgressRule.of("pending_payment", emptyList()))
        assertEquals(OrderProgress("returned"), OrderProgressRule.of("refunded", listOf(line("returned"), line("cancelled"))))
        assertEquals(OrderProgress("delivered"), OrderProgressRule.of("paid", listOf(line("returned"), line("delivered"))))
    }
}
