package com.netlet.marketplace.model

/**
 * What the bar of an order's chosen items offers — the iPhone's
 * `OrderSelection` and the web's `selectionOffers`, rule for rule: every act
 * the chosen items allow and none they do not, read off the facts the server
 * already sent on `orders.get`. Nothing here decides; each press is the item's
 * own procedure, which asks again under a lock.
 */
object OrderSelection {
    /** One chosen item, as the bar reads it. */
    data class Line(
        val id: Int,
        val fulfilment: String = "pending",
        val quantity: Int = 1,
        val returnable: Boolean = false,
        val warranty: Boolean = false,
        val changeable: Boolean = false,
        val rateable: Boolean = false,
        val rebuyable: Boolean = true,
        val viewable: Boolean = false,
    )

    /** The bar's acts, in its order. */
    enum class Action { VIEW, RETURN, REFUND, WARRANTY, QUANTITY, MODIFY, RATE, BUY_AGAIN, ADDRESS, HELP, CANCEL_ITEMS, CANCEL_ORDER }

    /** What the whole order allows: its change form, its address, and cancelling it whole. */
    data class Whole(val modifiable: Boolean = false, val address: Boolean = false, val cancellable: Boolean = false)

    /** An act and the chosen items it is about. */
    data class Offer(val action: Action, val lineIds: List<Int>)

    /** How much of the order is chosen, for the All circle. */
    enum class State { NONE, SOME, ALL }

    fun offers(chosen: List<Line>, cancelled: Boolean, whole: Whole? = null, everyChosen: Boolean = false): List<Offer> {
        if (chosen.isEmpty()) return emptyList()
        val all = whole != null && everyChosen
        val every = chosen.map { it.id }
        val offers = mutableListOf<Offer>()
        fun add(action: Action, test: (Line) -> Boolean) {
            val ids = chosen.filter(test).map { it.id }
            if (ids.isNotEmpty()) offers += Offer(action, ids)
        }
        fun addWhole(action: Action, allowed: Boolean) {
            if (allowed) offers += Offer(action, every)
        }
        // One item's page, when one is chosen and the shop still shows it.
        if (chosen.size == 1) add(Action.VIEW) { it.viewable }
        add(if (chosen.size == 1) Action.RETURN else Action.REFUND) { it.returnable }
        add(Action.WARRANTY) { it.warranty }
        if (!all) add(Action.QUANTITY) { it.changeable && it.quantity > 1 }
        whole?.let { addWhole(Action.MODIFY, it.modifiable) }
        add(Action.RATE) { it.rateable }
        add(Action.BUY_AGAIN) { it.rebuyable }
        whole?.let { addWhole(Action.ADDRESS, it.address) }
        add(Action.HELP) { true }
        // Cancelling the order only with every item chosen, where it stands in
        // for cancelling them all; with some chosen, only those items.
        val cancelWhole = all && whole?.cancellable == true
        if (!cancelWhole) add(Action.CANCEL_ITEMS) { it.changeable }
        if (cancelWhole) addWhole(Action.CANCEL_ORDER, true)
        return offers
    }

    fun state(all: List<Int>, chosen: Set<Int>): State {
        val picked = all.count { it in chosen }
        return when (picked) {
            0 -> State.NONE
            all.size -> State.ALL
            else -> State.SOME
        }
    }

    /** Rate opens the first chosen item not yet reviewed, else the first. */
    fun firstToRate(lines: List<Pair<Int, Boolean>>, among: List<Int>): Int? {
        val chosen = lines.filter { it.first in among }
        return (chosen.firstOrNull { !it.second } ?: chosen.firstOrNull())?.first
    }

    /** The bar's offers for an opened order and the items chosen on it. */
    fun offers(detail: OrderDetail, chosen: Set<Int>, returnsOn: Boolean, openStatuses: List<String>): List<Offer> {
        val whole = Whole(
            modifiable = detail.mayModify,
            address = detail.changeAddress.changeable,
            cancellable = detail.cancel?.cancellable == true,
        )
        return offers(
            lines(detail, chosen, returnsOn, openStatuses),
            cancelled = detail.steps?.cancelled ?: false,
            whole = whole,
            everyChosen = state(detail.lines.map { it.id }, chosen) == State.ALL,
        )
    }

    fun lines(detail: OrderDetail, chosen: Set<Int>, returnsOn: Boolean, openStatuses: List<String>): List<Line> =
        detail.lines.filter { it.id in chosen }.map { line ->
            Line(
                id = line.id,
                fulfilment = line.fulfilment,
                quantity = line.quantity,
                returnable = returnsOn && detail.mayAskReturn(line, openStatuses),
                warranty = returnsOn && line.warrantyEligibility?.allowed == true,
                changeable = detail.change.changeable && line.changeable == true,
                rateable = line.review != null || line.reviewEligibility?.allowed == true,
                rebuyable = line.variantId != null,
                viewable = line.productHandle != null,
            )
        }

    /** The words on an act's button; several items' cancel says so. */
    fun key(offer: Offer): String =
        if (offer.action == Action.CANCEL_ITEMS && offer.lineIds.size > 1) "orders.pickCancelItems" else key(offer.action)

    fun key(action: Action): String = when (action) {
        Action.VIEW -> "orders.pickView"
        Action.RETURN -> "orders.pickReturn"
        Action.REFUND -> "orders.pickRefund"
        Action.WARRANTY -> "orders.pickWarranty"
        Action.QUANTITY -> "orders.pickQuantity"
        Action.MODIFY -> "orders.pickModify"
        Action.RATE -> "orders.pickRate"
        Action.BUY_AGAIN -> "orders.pickBuyAgain"
        Action.ADDRESS -> "orders.pickAddress"
        Action.HELP -> "orders.pickHelp"
        Action.CANCEL_ITEMS -> "orders.pickCancelItem"
        Action.CANCEL_ORDER -> "orders.pickCancelOrder"
    }
}
