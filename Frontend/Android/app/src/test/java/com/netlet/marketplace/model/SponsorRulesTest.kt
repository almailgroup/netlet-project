package com.netlet.marketplace.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Sponsored products' rules, on `Shared/commerce/sponsorRequests.test.ts`'s own cases. */
class SponsorRulesTest {
    private val limits = SponsorLimits()

    @Test fun aDayRateIsAboveNothingInDinarsAndFils() {
        assertNull(SponsorRules.rateProblem("10.000", limits))
        assertNull(SponsorRules.rateProblem("7.5", limits))
        assertEquals("sponsor.rateBad", SponsorRules.rateProblem("0", limits))
        assertEquals("sponsor.rateBad", SponsorRules.rateProblem("-3", limits))
        assertEquals("sponsor.rateBad", SponsorRules.rateProblem("1.2345", limits))
        assertEquals("sponsor.rateBad", SponsorRules.rateProblem("ten", limits))
        assertEquals("sponsor.rateTooHigh", SponsorRules.rateProblem("1000", limits))
    }

    @Test fun theLastDayToPayIsRealNotPastAndNotAfterTheFirstDay() {
        assertNull(SponsorRules.payByProblem("2026-12-05", "2026-12-10", "2026-12-01"))
        assertEquals("sponsor.payByPast", SponsorRules.payByProblem("2026-11-30", "2026-12-10", "2026-12-01"))
        assertEquals("sponsor.payByLate", SponsorRules.payByProblem("2026-12-11", "2026-12-10", "2026-12-01"))
        assertEquals("sponsor.payByBad", SponsorRules.payByProblem("2026-02-31", "2026-12-10", "2026-12-01"))
        // Once the first day has passed, today is the latest.
        assertNull(SponsorRules.payByProblem("2026-12-13", "2026-12-10", "2026-12-13"))
    }

    @Test fun threeDaysToPayNeverAfterTheFirstDay() {
        assertEquals("2026-12-04", SponsorRules.defaultPayBy("2026-12-10", "2026-12-01", limits))
        assertEquals("2026-12-03", SponsorRules.defaultPayBy("2026-12-03", "2026-12-01", limits))
        assertEquals("2026-12-01", SponsorRules.defaultPayBy("2026-12-01", "2026-12-01", limits))
        assertEquals("2026-12-01", SponsorRules.defaultPayBy("2026-11-28", "2026-12-01", limits))
    }

    @Test fun theRunAsAskedOrTheDaysLeftOnceItHasStarted() {
        val asked = SponsorRules.approvedRun("2026-12-10", "2026-12-16", "2026-12-01", "10.000", limits)!!
        assertEquals("2026-12-10", asked.startsOn)
        assertEquals(7, asked.days)
        assertEquals("70.000", asked.total.amount)
        val late = SponsorRules.approvedRun("2026-12-10", "2026-12-16", "2026-12-13", "8.500", limits)!!
        assertEquals("2026-12-13", late.startsOn)
        assertEquals(4, late.days)
        assertEquals("34.000", late.total.amount)
        assertNull(SponsorRules.approvedRun("2026-12-10", "2026-12-16", "2026-12-01", "0", limits))
    }

    @Test fun aBankReferenceIsThreeCharactersAtLeast() {
        assertEquals("sponsor.referenceNeeded", SponsorRules.referenceProblem("  ", limits))
        assertNull(SponsorRules.referenceProblem("FT2611", limits))
        assertEquals("sponsor.referenceTooLong", SponsorRules.referenceProblem("x".repeat(81), limits))
    }

    @Test fun aDayIsARealDay() {
        assertTrue(SponsorRules.isDay("2026-12-31"))
        assertFalse(SponsorRules.isDay("2026-02-31"))
        assertFalse(SponsorRules.isDay("26-12-31"))
    }

    @Test fun eachSideReadsItsOwnWordsAndViews() {
        assertEquals("sponsor.stateReviewNetLet", SponsorRules.stateKey("review", store = false))
        assertEquals("sponsor.stateReview", SponsorRules.stateKey("review", store = true))
        assertEquals("sponsor.stateLapsed", SponsorRules.stateKey("lapsed", store = false))
        assertEquals("all", SponsorRules.views(store = true).first())
        assertEquals("todo", SponsorRules.views(store = false).first())
        assertEquals("sponsor.viewToPay", SponsorRules.viewKey("todo", store = true))
        assertEquals("sponsor.viewTodo", SponsorRules.viewKey("todo", store = false))
    }
}
