package com.netlet.marketplace.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** My orders' rules, on the iPhone's `OrderFilterRulesTests` cases. */
class OrderFilterRulesTest {
    @Test fun aDayIsOneTheCalendarHas() {
        assertTrue(OrderFilterRules.isCalendarDay("2026-02-28"))
        assertTrue(OrderFilterRules.isCalendarDay("2024-02-29"))
        assertFalse(OrderFilterRules.isCalendarDay("2026-02-30"))
        assertFalse(OrderFilterRules.isCalendarDay("2026-2-3"))
        assertFalse(OrderFilterRules.isCalendarDay(null))
    }

    @Test fun aYearIsItsFirstAndLastDay() {
        assertEquals("2025-01-01" to "2025-12-31", OrderFilterRules.yearRange(2025))
        assertEquals(2025, OrderFilterRules.yearOfRange("2025-01-01", "2025-12-31"))
        assertNull(OrderFilterRules.yearOfRange("2025-01-02", "2025-12-31"))
        assertNull(OrderFilterRules.yearOfRange("2025-01-01", "2026-12-31"))
    }

    @Test fun theStatusAndTheDateAreCountedOnceEach() {
        assertEquals(0, OrderFilterRules.narrowingCount(OrderFilters()))
        assertEquals(1, OrderFilterRules.narrowingCount(OrderFilters(period = "30", from = "2026-01-01")))
        assertEquals(1, OrderFilterRules.narrowingCount(OrderFilters(view = "delivered")))
        assertEquals(2, OrderFilterRules.narrowingCount(OrderFilters(view = "delivered", from = "2026-01-01", to = "2026-12-31")))
        // The returns are a filter too, though the orders under them are every order.
        assertEquals(1, OrderFilterRules.narrowingCount(OrderFilters(), tab = "returns"))
        // A search is not a filter: it has its own box.
        assertEquals(0, OrderFilterRules.narrowingCount(OrderFilters(q = "lamp")))
    }

    @Test fun whatIsSentLeavesOutWhatNarrowsNothing() {
        val plain = OrderFilterRules.input(OrderFilters(), 1, 20)
        assertNull(plain.view); assertNull(plain.q); assertNull(plain.period); assertNull(plain.from); assertNull(plain.to)
        val narrowed = OrderFilterRules.input(OrderFilters(view = "delivered", q = "lamp", period = "30"), 2, 20)
        assertEquals("delivered", narrowed.view)
        assertEquals("lamp", narrowed.q)
        assertEquals("30", narrowed.period)
        assertEquals(2, narrowed.page)
        // Two days of the shopper's own stand in for the last days.
        val days = OrderFilterRules.input(OrderFilters(period = "30", from = "2026-01-01"), 1, 20)
        assertNull(days.period)
        assertEquals("2026-01-01", days.from)
    }

    @Test fun theListsAreNotStatuses() {
        assertTrue(OrderFilterRules.isList("returns"))
        assertFalse(OrderFilterRules.isList("delivered"))
        assertEquals("orders.viewReturns", OrderFilterRules.statusKey("returns"))
        assertEquals("orders.progressReceived", OrderFilterRules.statusKey("received"))
        assertNull(OrderFilterRules.periodKey("180"))
    }
}
