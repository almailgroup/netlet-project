package com.netlet.marketplace.model

import com.netlet.marketplace.core.PhotoPrep
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Test

/** Paid placements' rules, on `Shared/commerce/adBookings.test.ts`'s own cases and the web calendar's press rule. */
class PlacementsTest {
    @Test fun theHomeShelfIsNotBookedHere() {
        val bookable = AdWords.bookable(AdsRules())
        assertEquals(listOf("department", "home_banner"), bookable)
        assertFalse("home" in bookable)
    }

    @Test fun aBannerApprovedAfterItsStartRunsFromToday() {
        assertEquals("2026-10-04", AdWords.approvalStart("2026-10-04", "2026-10-02"))
        assertEquals("2026-10-06", AdWords.approvalStart("2026-10-04", "2026-10-06"))
    }

    @Test fun theHeadlineIsReadWithTheContactFilter() {
        assertEquals("ads.bannerNeedsHeadline", AdWords.headlineProblem("", true, 80))
        assertEquals("ads.bannerNeedsHeadline", AdWords.headlineProblem("   ", true, 80))
        assertNull(AdWords.headlineProblem("", false, 80))
        assertEquals("ads.bannerTooLong", AdWords.headlineProblem("x".repeat(81), true, 80))
        assertEquals("ads.bannerContact", AdWords.headlineProblem("Ring 99887766", true, 80))
        assertNull(AdWords.headlineProblem("  Lamps   for evenings ", true, 80))
    }

    @Test fun daysAreCountedOnTheCalendarNotTheClock() {
        assertEquals("2026-11-01", AdWords.addDays("2026-10-31", 1))
        assertEquals("2027-01-01", AdWords.addDays("2026-12-31", 1))
        assertEquals(1, AdWords.daysInclusive("2026-10-04", "2026-10-04"))
        assertEquals(7, AdWords.daysInclusive("2026-10-29", "2026-11-04"))
    }

    @Test fun aMonthStartsOnItsWeekdaySundayFirst() {
        // 1 November 2026 is a Sunday; 1 October 2026 a Thursday.
        assertEquals(0, AdWords.leadingBlanks("2026-11-01"))
        assertEquals(4, AdWords.leadingBlanks("2026-10-01"))
        assertEquals(0, AdWords.leadingBlanks(null))
    }

    @Test fun theCalendarGroupsItsDaysByMonth() {
        val days = listOf("2026-10-30", "2026-10-31", "2026-11-01").map { PlacementCalendar.Day(it, 0, 4) }
        val months = AdWords.months(days)
        assertEquals(listOf("2026-10", "2026-11"), months.map { it.first })
        assertEquals(2, months.first().second.size)
    }

    @Test fun theFirstPressStartsARunAndTheSecondEndsIt() {
        val free = (1..20).associate { "2026-11-%02d".format(it) to 2 } + ("2026-11-10" to 0)
        val first = AdWords.press("2026-11-03", null, free, "2026-11-30", 30)
        assertEquals(CalendarPick("2026-11-03", 1, "2026-11-03"), first)
        // A second press on or after the first day ends the run there.
        assertEquals(CalendarPick("2026-11-03", 5, null), AdWords.press("2026-11-07", "2026-11-03", free, "2026-11-30", 30))
        // A run across a full day is not offered: the press starts again.
        assertEquals(CalendarPick("2026-11-12", 1, "2026-11-12"), AdWords.press("2026-11-12", "2026-11-03", free, "2026-11-30", 30))
        // A press before the first day starts again from it.
        assertEquals(CalendarPick("2026-11-01", 1, "2026-11-01"), AdWords.press("2026-11-01", "2026-11-03", free, "2026-11-30", 30))
        // Longer than a run may be: the press starts again.
        assertEquals(CalendarPick("2026-11-08", 1, "2026-11-08"), AdWords.press("2026-11-08", "2026-11-03", free, "2026-11-30", 3))
    }

    @Test fun aFullDayOrOnePastTheLastStartPicksNothing() {
        val free = mapOf("2026-11-10" to 0, "2026-11-20" to 3)
        assertNull(AdWords.press("2026-11-10", null, free, "2026-11-30", 30))
        assertNull(AdWords.press("2026-11-20", null, free, "2026-11-15", 30))
        assertNull(AdWords.press("2026-11-25", null, free, "2026-11-30", 30))
    }

    @Test fun anUploadIsNamedByItsOwnId() {
        assertEquals("a1b2c3", AdWords.mediaId("/media/a1b2c3.webp"))
        assertEquals("a1b2c3", AdWords.mediaId("https://netlet.net/media/a1b2c3.jpg"))
    }

    @Test fun theBannerIsTheLargestThreeToOneBoxThePictureHolds() {
        assertEquals(3000 to 1000, PhotoPrep.bannerCrop(4000, 1000, 3.0))
        assertEquals(1200 to 400, PhotoPrep.bannerCrop(1200, 900, 3.0))
        assertEquals(1500 to 500, PhotoPrep.bannerCrop(1500, 500, 3.0))
    }

    @Test fun theBannerIsDrawnNoWiderThanTheShopKeeps() {
        assertEquals(2400 to 800, PhotoPrep.bannerSize(3000, 3.0, 2400))
        assertEquals(1200 to 400, PhotoPrep.bannerSize(1200, 3.0, 2400))
    }

    @Test fun aRunCancelledWhileItRanEndsTheDayItWasCancelled() {
        fun booking(cancelledOn: String?) = AdBooking(
            id = 1, productTitle = "Lamp", slot = "department", startsOn = "2026-10-01", endsOn = "2026-10-10",
            cancelledOn = cancelledOn, dailyRate = "2.000", total = "20.000", state = "cancelled",
        )
        assertEquals("2026-10-05", booking("2026-10-05").shownEnd)
        assertEquals("2026-10-10", booking(null).shownEnd)
        assertEquals("2026-10-10", booking("2026-09-28").shownEnd)
    }
}
