package com.netlet.marketplace.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** Buying membership with points, `Shared/commerce/membership.test.ts`'s own cases. */
class ShopperMembershipTest {
    @Test fun whatMonthsCostAndWhyTheyCannotBeBought() {
        assertEquals(15_000, MembershipRules.cost(5000, 3))
        assertEquals(0, MembershipRules.cost(-5, 3))
        assertEquals("membership.notForSale", MembershipRules.buyProblem(0, 1, 1_000_000_000))
        assertEquals("membership.badMonths", MembershipRules.buyProblem(5000, 0, 1_000_000_000))
        assertEquals("membership.notEnoughPoints", MembershipRules.buyProblem(5000, 2, 9_999))
        assertNull(MembershipRules.buyProblem(5000, 2, 10_000))
        assertEquals(listOf(1, 3, 6, 12), MembershipRules.monthChoices)
    }
}
