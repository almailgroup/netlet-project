package com.netlet.marketplace.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant

/**
 * The membership desk's rules: a month's price in points as NetLet types it
 * (`pointsPriceOf`, on `membership.test.ts`'s own cases), the free-delivery
 * floor's amount, and where a grant stands.
 */
class MembershipRulesTest {
    @Test fun aPriceInPointsIsWholePointsUnderTheCeiling() {
        assertEquals(5000, MembershipRules.pointsPrice(" 5000 "))
        assertEquals(0, MembershipRules.pointsPrice("0"))
        assertEquals(5000, MembershipRules.pointsPrice("٥٠٠٠"))
        assertNull(MembershipRules.pointsPrice("5.5"))
        assertNull(MembershipRules.pointsPrice("-1"))
        assertNull(MembershipRules.pointsPrice((MembershipRules.MAX_POINTS_PER_MONTH + 1).toString()))
    }

    @Test fun theFloorIsNothingOrAnAmountOfThreeDecimalsAtMost() {
        assertFalse(MembershipRules.floorProblem(""))
        assertFalse(MembershipRules.floorProblem("15"))
        assertFalse(MembershipRules.floorProblem("١٥٫٥".replace('٫', '.')))
        assertFalse(MembershipRules.floorProblem("12.500"))
        assertTrue(MembershipRules.floorProblem("12.5000"))
        assertTrue(MembershipRules.floorProblem("twelve"))
        assertNull(MembershipRules.floorSent("  "))
        assertEquals("15", MembershipRules.floorSent("١٥"))
    }

    @Test fun aGrantIsEndedActiveQueuedOrOver() {
        val now = Instant.parse("2026-12-09T12:00:00Z")
        val grant = MembershipGrant(id = 1, startsAt = "2026-11-01T00:00:00Z", endsAt = "2027-02-01T00:00:00Z", active = true)
        assertEquals("active", grant.state(now))
        assertTrue(grant.endable(now))
        assertEquals("ended", grant.copy(cancelledAt = "2026-12-01T00:00:00Z").state(now))
        assertFalse(grant.copy(cancelledAt = "2026-12-01T00:00:00Z").endable(now))
        assertEquals("queued", grant.copy(active = false, startsAt = "2027-02-01T00:00:00Z", endsAt = "2027-05-01T00:00:00Z").state(now))
        assertEquals("over", grant.copy(active = false, endsAt = "2026-12-01T00:00:00Z").state(now))
        assertFalse(grant.copy(active = false, endsAt = "2026-12-01T00:00:00Z").endable(now))
    }

    @Test fun anAccountWithAPhoneAloneIsNamedByItsNumber() {
        val grant = MembershipGrant(id = 2, name = "Fahad", phone = "+96599887766", startsAt = "2026-11-01T00:00:00Z", endsAt = "2027-02-01T00:00:00Z")
        assertEquals("+965 9988 7766", grant.who.filter { it.code !in 0x2066..0x2069 })
        assertEquals("noura@shop.test", grant.copy(email = "noura@shop.test").who)
    }
}
