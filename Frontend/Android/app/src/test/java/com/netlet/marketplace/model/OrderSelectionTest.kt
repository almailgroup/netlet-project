package com.netlet.marketplace.model

import com.netlet.marketplace.core.Money
import com.netlet.marketplace.model.OrderSelection.Action
import com.netlet.marketplace.model.OrderSelection.Line
import com.netlet.marketplace.model.OrderSelection.Offer
import com.netlet.marketplace.model.OrderSelection.State
import com.netlet.marketplace.model.OrderSelection.Whole
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** The bar of an order's chosen items, on the iPhone's `OrderSelectionTests` cases. */
class OrderSelectionTest {
    private val waiting = Line(id = 1, quantity = 3, changeable = true)
    private val single = Line(id = 2, changeable = true)
    private val arrived = Line(id = 3, fulfilment = "delivered", returnable = true, warranty = true, rateable = true)
    private val gone = Line(id = 4, fulfilment = "cancelled", rebuyable = false)
    private val open = Whole(modifiable = true, address = true, cancellable = true)

    private fun names(offers: List<Offer>) = offers.map { it.action.name }
    private fun actions(chosen: List<Line>, cancelled: Boolean = false) = names(OrderSelection.offers(chosen, cancelled))
    private fun wholeActions(chosen: List<Line>, whole: Whole = Whole(), every: Boolean = true, cancelled: Boolean = false) =
        names(OrderSelection.offers(chosen, cancelled, whole, every))

    @Test fun nothingIsOfferedUntilSomethingIsChosen() {
        assertEquals(emptyList<Offer>(), OrderSelection.offers(emptyList(), false))
    }

    @Test fun oneItemIsOfferedExactlyItsOwnActsInTheBarsOrder() {
        assertEquals(listOf("QUANTITY", "BUY_AGAIN", "HELP", "CANCEL_ITEMS"), actions(listOf(waiting)))
        assertEquals(listOf("BUY_AGAIN", "HELP", "CANCEL_ITEMS"), actions(listOf(single)))
        assertEquals(listOf("RETURN", "WARRANTY", "RATE", "BUY_AGAIN", "HELP"), actions(listOf(arrived)))
        assertEquals(listOf("HELP"), actions(listOf(gone)))
    }

    @Test fun severalAreOfferedARefundAcrossThemNeverOneItemsReturnForm() {
        assertEquals(listOf("REFUND", "WARRANTY", "QUANTITY", "RATE", "BUY_AGAIN", "HELP", "CANCEL_ITEMS"), actions(listOf(arrived, waiting)))
    }

    @Test fun eachActSaysWhichOfTheChosenItIsAbout() {
        val about = OrderSelection.offers(listOf(waiting, single, arrived, gone), false).associate { it.action.name to it.lineIds }
        assertEquals(
            mapOf(
                "REFUND" to listOf(3), "WARRANTY" to listOf(3), "QUANTITY" to listOf(1), "RATE" to listOf(3),
                "BUY_AGAIN" to listOf(1, 2, 3), "HELP" to listOf(1, 2, 3, 4), "CANCEL_ITEMS" to listOf(1, 2),
            ),
            about,
        )
    }

    @Test fun oneItemIsOfferedItsPageFirstOnlyWhileTheShopShowsIt() {
        val shown = Line(id = 6, fulfilment = "delivered", rateable = true, viewable = true)
        assertEquals(listOf("VIEW", "RATE", "BUY_AGAIN", "HELP"), actions(listOf(shown)))
        assertEquals(listOf("BUY_AGAIN", "HELP"), actions(listOf(Line(id = 7, viewable = false))))
        assertFalse(actions(listOf(shown, Line(id = 8, viewable = true))).contains("VIEW"))
        assertEquals(Offer(Action.VIEW, listOf(6)), OrderSelection.offers(listOf(shown), false).first())
    }

    @Test fun anOrderCancelledWholeIsOfferedOnlyWhatIsLeftToDo() {
        assertEquals(listOf("HELP"), actions(listOf(gone), cancelled = true))
        assertEquals(listOf("BUY_AGAIN", "HELP"), actions(listOf(Line(id = 5)), cancelled = true))
    }

    @Test fun everyItemChosenAddsTheOrdersOwnActsAndCancelsTheOrderItself() {
        assertEquals(listOf("MODIFY", "BUY_AGAIN", "ADDRESS", "HELP", "CANCEL_ORDER"), wholeActions(listOf(waiting, single), open))
    }

    @Test fun trackPaymentAndReceiptAreNeverOffered() {
        // The bar has no such acts at all: where each item is, is its band, and the payment and the receipt are the whole order's.
        assertEquals(12, Action.values().size)
        for (action in Action.values()) assertFalse(action.name, action.name in setOf("TRACK", "PAYMENT", "RECEIPT"))
    }

    @Test fun oneChosenItemOfSeveralIsOfferedTheOrdersActsTooAndOnlyCancelItems() {
        assertEquals(listOf("MODIFY", "BUY_AGAIN", "ADDRESS", "HELP", "CANCEL_ITEMS"), wholeActions(listOf(single), open, every = false))
        assertEquals(listOf("QUANTITY", "MODIFY", "BUY_AGAIN", "ADDRESS", "HELP", "CANCEL_ITEMS"), wholeActions(listOf(waiting), open, every = false))
        val one = wholeActions(listOf(single), open, every = false).toSet()
        for (action in wholeActions(listOf(waiting, single), open)) assertTrue(action, action in one || action == "CANCEL_ORDER")
    }

    @Test fun theOrdersActsAreAboutEverythingChosenTheItemsAboutTheItem() {
        val about = OrderSelection.offers(listOf(waiting), false, open, everyChosen = false).associate { it.action.name to it.lineIds }
        assertEquals(listOf(1), about["CANCEL_ITEMS"])
        assertNull(about["CANCEL_ORDER"])
        assertEquals(listOf(1), about["MODIFY"])
    }

    @Test fun cancelOrderOnlyWithEveryItemChosenNeverBesideCancelItems() {
        assertFalse(wholeActions(listOf(waiting, single), open, every = false).contains("CANCEL_ORDER"))
        assertTrue(wholeActions(listOf(waiting, single), open, every = false).contains("CANCEL_ITEMS"))
        assertTrue(wholeActions(listOf(waiting, single), open).contains("CANCEL_ORDER"))
        assertFalse(wholeActions(listOf(waiting, single), open).contains("CANCEL_ITEMS"))
    }

    @Test fun onlyWhatTheOrderAllowsIsOffered() {
        assertEquals(listOf("RETURN", "WARRANTY", "RATE", "BUY_AGAIN", "HELP"), wholeActions(listOf(arrived)))
        assertEquals(listOf("RETURN", "WARRANTY", "RATE", "BUY_AGAIN", "HELP"), wholeActions(listOf(arrived), every = false))
        assertEquals(listOf("HELP"), wholeActions(listOf(gone), cancelled = true))
    }

    @Test fun theOrdersChangeFormIsOfferedWhileAnyItemOfTheOrderMayChange() {
        assertTrue(wholeActions(listOf(arrived), Whole(modifiable = true), every = false).contains("MODIFY"))
        assertFalse(wholeActions(listOf(arrived), Whole(modifiable = false), every = false).contains("MODIFY"))
    }

    @Test fun everyItemChosenCancelsTheItemsThatMayWhenTheOrderCannotBeCancelledWhole() {
        assertEquals(
            listOf("REFUND", "WARRANTY", "MODIFY", "RATE", "BUY_AGAIN", "ADDRESS", "HELP", "CANCEL_ITEMS"),
            wholeActions(listOf(waiting, arrived), Whole(modifiable = true, address = true)),
        )
        val offers = OrderSelection.offers(listOf(waiting, arrived), false, Whole(modifiable = true), everyChosen = true)
        assertEquals(listOf(1), offers.first { it.action == Action.CANCEL_ITEMS }.lineIds)
        assertEquals(listOf(1, 3), offers.first { it.action == Action.MODIFY }.lineIds)
        assertNull(offers.firstOrNull { it.action == Action.ADDRESS })
    }

    @Test fun onlyTheItemsActsWithoutTheOrdersFacts() {
        assertEquals(listOf("QUANTITY", "BUY_AGAIN", "HELP", "CANCEL_ITEMS"), actions(listOf(waiting, single)))
    }

    @Test fun theAllCircleReadsAllSomeOrNone() {
        assertEquals(State.NONE, OrderSelection.state(listOf(1, 2, 3), emptySet()))
        assertEquals(State.SOME, OrderSelection.state(listOf(1, 2, 3), setOf(2)))
        assertEquals(State.ALL, OrderSelection.state(listOf(1, 2, 3), setOf(3, 1, 2)))
        assertEquals(State.SOME, OrderSelection.state(listOf(1, 2), setOf(1, 9)))
    }

    @Test fun rateOpensTheFirstNotYetReviewedElseTheFirst() {
        val lines = listOf(1 to true, 2 to false, 3 to false)
        assertEquals(2, OrderSelection.firstToRate(lines, listOf(1, 2, 3)))
        assertEquals(3, OrderSelection.firstToRate(lines, listOf(3, 1)))
        assertEquals(1, OrderSelection.firstToRate(lines, listOf(1)))
        assertNull(OrderSelection.firstToRate(lines, emptyList()))
    }

    @Test fun severalItemsCancelSaysSo() {
        assertEquals("orders.pickCancelItems", OrderSelection.key(Offer(Action.CANCEL_ITEMS, listOf(1, 2))))
        assertEquals("orders.pickCancelItem", OrderSelection.key(Offer(Action.CANCEL_ITEMS, listOf(1))))
    }

    /** The recorded pending order: both items may change, so every act the order allows is on the bar. */
    @Test fun aPendingOrdersFactsGiveItsOffers() {
        val detail = OrderDetail(
            order = OrderRecord(id = 1, reference = "NL-T", status = "pending_payment", itemsTotal = Money(0), deliveryTotal = Money(0), grandTotal = Money(0), placedAt = "2026-11-03T10:00:00Z"),
            lines = listOf(
                OrderLine(id = 27, productTitle = "Lamp", unitPrice = Money(0), quantity = 3, lineTotal = Money(0), productHandle = "lamp", variantId = 1, changeable = true),
                OrderLine(id = 28, productTitle = "Kettle", unitPrice = Money(0), quantity = 1, lineTotal = Money(0), fulfilment = "preparing", productHandle = "kettle", variantId = 2, changeable = true),
            ),
            cancel = CancelState(true),
            change = OrderChangeState(true),
            changeAddress = OrderChangeState(true),
        )
        val open = listOf("requested", "review", "approved", "collected")
        assertEquals(
            listOf("VIEW", "QUANTITY", "MODIFY", "BUY_AGAIN", "ADDRESS", "HELP", "CANCEL_ITEMS"),
            names(OrderSelection.offers(detail, setOf(27), returnsOn = true, openStatuses = open)),
        )
        assertEquals(
            listOf("MODIFY", "BUY_AGAIN", "ADDRESS", "HELP", "CANCEL_ORDER"),
            names(OrderSelection.offers(detail, setOf(27, 28), returnsOn = true, openStatuses = open)),
        )
    }

    /** An item already asked about, refunded or swapped is not offered a return again. */
    @Test fun anItemAskedAboutIsNotOfferedAReturnAgain() {
        val line = OrderLine(id = 9, productTitle = "Mug", unitPrice = Money(0), quantity = 1, lineTotal = Money(0), fulfilment = "delivered", returnState = ReturnState(true))
        fun detail(status: String?) = OrderDetail(
            order = OrderRecord(id = 1, reference = "NL-T", status = "paid", itemsTotal = Money(0), deliveryTotal = Money(0), grandTotal = Money(0), placedAt = "2026-11-03T10:00:00Z"),
            lines = listOf(line),
            returns = status?.let { listOf(OrderReturnRef(9, it)) } ?: emptyList(),
        )
        val open = listOf("requested", "review", "approved", "collected")
        assertTrue(detail(null).mayAskReturn(line, open))
        assertTrue(detail("declined").mayAskReturn(line, open))
        for (status in listOf("requested", "approved", "refunded", "exchanged")) assertFalse(status, detail(status).mayAskReturn(line, open))
    }
}
