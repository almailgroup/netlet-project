package com.netlet.marketplace.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** What the cart says of a bag somebody forgot, the iPhone's `CartView` rule. */
class CartRecoveryTest {
    @Test
    fun oneThingIsSaidAsSomething() {
        val words = CartRecovery(remind = true, itemCount = 1, hours = 30).words()
        assertEquals(("cart.recoveryTitleOne" to 1) to ("cart.recoveryNote" to 30), words)
    }

    @Test
    fun severalThingsAreCounted() {
        val words = CartRecovery(remind = true, itemCount = 2, hours = 30).words()
        assertEquals(("cart.recoveryTitle" to 2) to ("cart.recoveryNote" to 30), words)
    }

    @Test
    fun twoDaysAndMoreAreSaidInDays() {
        assertEquals("cart.recoveryNote" to 47, CartRecovery(remind = true, itemCount = 3, hours = 47).words()?.second)
        assertEquals("cart.recoveryNoteDays" to 2, CartRecovery(remind = true, itemCount = 3, hours = 48).words()?.second)
        assertEquals("cart.recoveryNoteDays" to 3, CartRecovery(remind = true, itemCount = 3, hours = 80).words()?.second)
    }

    @Test
    fun nothingIsSaidUnlessTheServerAsks() {
        assertNull(CartRecovery(remind = false, itemCount = 2, hours = 30).words())
        assertNull(CartRecovery(remind = true, itemCount = 0, hours = 30).words())
        assertNull(CartRecovery(remind = true, itemCount = null, hours = 30).words())
        assertNull(CartRecovery(remind = true, itemCount = 2, hours = null).words())
    }
}
