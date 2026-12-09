package com.netlet.marketplace.model

import java.time.LocalDate

/**
 * What My orders asks the server for (`orders.list`'s view, search, period
 * and days — `Shared/commerce/orderFilters.ts`): the server filters over every
 * order, so what the list shows is what the filters say. The iPhone's
 * `OrderFilters`, less the store, the payment, the total and the order of the
 * list, which the filter page no longer offers.
 */
data class OrderFilters(
    val view: String = "all",
    val q: String = "",
    val period: String = "all",
    /** Two Kuwaiti days of the shopper's own (`yyyy-MM-dd`), either open; a year is its first and last day. */
    val from: String? = null,
    val to: String? = null,
)

/** My orders' rules, the iPhone's `OrderFilterRules` on its own cases. */
object OrderFilterRules {
    private val dayShape = Regex("""^\d{4}-\d{2}-\d{2}$""")

    /** One of the shop's days, as a date box sends it: "2026-02-30" is not one. */
    fun isCalendarDay(value: String?): Boolean {
        if (value == null || !dayShape.matches(value)) return false
        return runCatching { LocalDate.parse(value).toString() == value }.getOrDefault(false)
    }

    /** A year's first and last day, which is how a year is chosen. */
    fun yearRange(year: Int): Pair<String, String> = "%04d-01-01".format(year) to "%04d-12-31".format(year)

    /** The year two days are exactly, or null: how the chip knows to say "2025". */
    fun yearOfRange(from: String?, to: String?): Int? {
        if (!isCalendarDay(from) || !isCalendarDay(to)) return null
        val year = from!!.take(4).toIntOrNull() ?: return null
        val (first, last) = yearRange(year)
        return if (from == first && to == last) year else null
    }

    /** How many filters narrow the list: the status or list, and the date once. */
    fun narrowingCount(filters: OrderFilters, tab: String = filters.view): Int {
        val dated = filters.period != "all" || isCalendarDay(filters.from) || isCalendarDay(filters.to)
        return (if (tab != "all") 1 else 0) + (if (dated) 1 else 0)
    }

    /** The filters and the status or list as the server takes them: the lists show every order's returns, not orders. */
    fun input(filters: OrderFilters, page: Int, pageSize: Int): com.netlet.marketplace.net.AccountApi.OrderList =
        com.netlet.marketplace.net.AccountApi.OrderList(
            page = page,
            pageSize = pageSize,
            view = filters.view.takeIf { it != "all" },
            q = filters.q.ifEmpty { null },
            period = filters.period.takeIf { it != "all" && filters.from == null && filters.to == null },
            from = filters.from,
            to = filters.to,
        )

    /** A status's or a list's words: the order row's own phrase for the first two steps, the old tabs' for the rest. */
    fun statusKey(tab: String): String = when (tab) {
        "received" -> "orders.progressReceived"
        "preparing" -> "orders.progressPreparing"
        "processing" -> "orders.viewProcessing"
        "onTheWay" -> "orders.viewOnTheWay"
        "delivered" -> "orders.viewDelivered"
        "cancelled" -> "orders.viewCancelled"
        "returns" -> "orders.viewReturns"
        "reviews" -> "orders.viewReviews"
        else -> "orders.viewAll"
    }

    /** The last days' words, or null for a period the page does not offer. */
    fun periodKey(period: String): String? = when (period) {
        "30" -> "orders.period30"
        "90" -> "orders.period90"
        else -> null
    }

    /** The lists the filter page offers besides the statuses: every order's returns. */
    fun isList(tab: String): Boolean = tab == "returns" || tab == "reviews"
}
