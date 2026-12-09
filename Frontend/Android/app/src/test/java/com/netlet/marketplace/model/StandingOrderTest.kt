package com.netlet.marketplace.model

import com.netlet.marketplace.core.Money
import org.junit.Assert.assertEquals
import org.junit.Test

/** Subscribe & Save: `subscriptions.ts`' own price cases, and what each state of a standing order offers. */
class StandingOrderTest {
    @Test fun theSubscribersPriceIsRoundedDownToTheFil() {
        assertEquals("9.000", StandingOrder.subscriberPrice(Money.parse("10.000")!!, 10.0).amount)
        assertEquals("1.899", StandingOrder.subscriberPrice(Money.parse("1.999")!!, 5.0).amount)
        assertEquals("2.775", StandingOrder.subscriberPrice(Money.parse("3.000")!!, 7.5).amount)
        assertEquals("3.000", StandingOrder.subscriberPrice(Money.parse("3.000")!!, 0.0).amount)
        assertEquals("7.5", StandingOrder.percentText(7.5))
        assertEquals("10", StandingOrder.percentText(10.0))
    }

    @Test fun eachStateOffersWhatTheServerTakes() {
        val running = StandingOrder(1, status = "active", priceCeiling = Money(8_550), priceNow = Money(8_550))
        assertEquals(listOf("skip", "pause", "cancel"), running.actions)
        assertEquals("subscriptions.next", running.statusKey)
        val pausedByYou = running.copy(status = "paused", pausedReason = "byShopper")
        assertEquals(listOf("resume", "cancel"), pausedByYou.actions)
        assertEquals("subscriptions.pausedByYou", pausedByYou.statusKey)
        // Paused because its price rose past what was agreed: the new price is accepted as shown, never resumed over.
        val rose = running.copy(status = "paused", pausedReason = "priceRose", priceCeiling = Money(25_200), priceNow = Money(27_900))
        assertEquals(listOf("acceptPrice", "cancel"), rose.actions)
        assertEquals("subscriptions.pausedPrice", rose.statusKey)
        // No price today (the product is not on sale): nothing to resume at.
        assertEquals(listOf("cancel"), running.copy(status = "paused", pausedReason = "unavailable", priceNow = null).actions)
        assertEquals(emptyList<String>(), running.copy(status = "cancelled").actions)
    }
}
