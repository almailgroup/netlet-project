package com.netlet.marketplace.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant

/**
 * Auto purchase: the little of `Shared/commerce/autoPurchase.ts` the app asks
 * before it sends — Kuwait's hours, the first one offered, what a schedule may
 * not be, a plan's name — on `autoPurchase.test.ts`'s own cases, the iPhone's
 * `AutoPurchaseTests` written again.
 */
class AutoScheduleTest {
    private fun iso(text: String) = Instant.parse(text)

    @Test fun aKuwaitiHourIsThreeHoursBehindInUtc() {
        assertEquals(iso("2026-12-10T06:00:00Z"), AutoSchedule.slotAt("2026-12-10", 9))
        assertEquals(iso("2026-12-09T21:00:00Z"), AutoSchedule.slotAt("2026-12-10", 0))
        assertEquals(iso("2026-12-10T20:00:00Z"), AutoSchedule.slotAt("2026-12-10", 23))
        for (hour in 0..23) {
            assertEquals("2026-03-01" to hour, AutoSchedule.slotOf(AutoSchedule.slotAt("2026-03-01", hour)!!))
        }
        assertEquals("2026-12-10" to 1, AutoSchedule.slotOf(iso("2026-12-09T22:30:00Z")))
        assertNull("not a day", AutoSchedule.slotAt("2026-02-31", 9))
        assertNull("not an hour", AutoSchedule.slotAt("2026-12-10", 24))
    }

    @Test fun aScheduleTakesTheNextHourAndRefusesTheOneBegun() {
        val now = iso("2026-12-10T06:05:00Z") // 09:05 in Kuwait
        assertNull(AutoSchedule.problem("once", "2026-12-10", 10, now))
        assertEquals("auto.tooSoon", AutoSchedule.problem("once", "2026-12-10", 9, now))
        assertEquals("auto.tooSoon", AutoSchedule.problem("daily", "2026-12-09", 20, now))
        assertEquals("auto.badRepeat", AutoSchedule.problem("yearly", "2026-12-11", 9, now))
        assertEquals("auto.badHour", AutoSchedule.problem("once", "2026-12-11", 24, now))
        assertEquals("auto.badDate", AutoSchedule.problem("once", "2026-02-31", 9, now))
        assertEquals("auto.badDate", AutoSchedule.problem("once", "11/12/2026", 9, now))
        assertNull(AutoSchedule.problem("once", "2027-03-09", 9, now))
        assertEquals("auto.tooFar", AutoSchedule.problem("once", "2027-03-11", 9, now))
    }

    @Test fun theFirstHourOfferedIsTheNextOneOrNineTomorrow() {
        assertEquals("2026-12-10" to 10, AutoSchedule.suggested(iso("2026-12-10T06:05:00Z")))
        assertEquals("2026-12-11" to 9, AutoSchedule.suggested(iso("2026-12-10T19:30:00Z"))) // 22:30
    }

    @Test fun aNameIsTrimmedAndALongOneRefused() {
        assertEquals("Weekly water", AutoSchedule.cleanName("  Weekly   water "))
        assertNull(AutoSchedule.cleanName("   "))
        assertNull(AutoSchedule.nameProblem("x".repeat(80)))
        assertEquals("auto.nameTooLong", AutoSchedule.nameProblem("x".repeat(81)))
        // Counted as a person sees it: eighty Arabic letters are eighty.
        assertNull(AutoSchedule.nameProblem("ح".repeat(80)))
    }

    @Test fun resumeIsOfferedOnlyWhereThePlanCanStartAgain() {
        val paused = AutoPlan(1, cadence = "weekly", status = "paused", pausedReason = "byShopper", nextRunAt = "2026-12-16T06:00:00.000Z")
        assertTrue(paused.mayResume)
        assertTrue(!paused.copy(pausedReason = "noAddress").mayResume)
        assertTrue(!paused.copy(cadence = "once", nextRunAt = null).mayResume)
        assertTrue(!paused.copy(status = "active").mayResume)
    }
}
