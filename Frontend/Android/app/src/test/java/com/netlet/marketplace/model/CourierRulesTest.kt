package com.netlet.marketplace.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** A delivery company's form, `Shared/inventory/courierProfile.test.ts`'s own cases. */
class CourierRulesTest {
    private fun draft(change: CourierDraft.() -> CourierDraft = { this }) = CourierDraft(name = "Fast Wheels").change()

    @Test fun asksForNothingButAName() {
        assertEquals(emptyMap<CourierRules.Field, String>(), CourierRules.problems(draft()))
        assertEquals(mapOf(CourierRules.Field.NAME to "nameNeeded"), CourierRules.problems(draft { copy(name = "  ") }))
    }

    @Test fun holdsAPhoneToAKuwaitiNumberArabicIndicDigitsIncluded() {
        assertEquals("phoneShape", CourierRules.problems(draft { copy(contactPhone = "123") })[CourierRules.Field.CONTACT_PHONE])
        assertNull(CourierRules.problems(draft { copy(contactPhone = "+965 5080 8606") })[CourierRules.Field.CONTACT_PHONE])
        assertNull(CourierRules.problems(draft { copy(contactPhone = "٥٠٨٠٨٦٠٦") })[CourierRules.Field.CONTACT_PHONE])
    }

    @Test fun refusesAnIbanWhoseCheckDigitsDoNotAddUp() {
        assertEquals("ibanInvalid", CourierRules.problems(draft { copy(payoutIban = "KW00NBOK0000000000001234567890") })[CourierRules.Field.PAYOUT_IBAN])
        assertNull(CourierRules.problems(draft { copy(payoutIban = "KW81CBKU0000000000001234560101") })[CourierRules.Field.PAYOUT_IBAN])
    }

    @Test fun wantsBothHoursOrNeitherTheEndAfterTheStart() {
        assertEquals("hoursBoth", CourierRules.problems(draft { copy(worksFrom = "09:00") })[CourierRules.Field.WORKS_FROM])
        assertEquals("hoursOrder", CourierRules.problems(draft { copy(worksFrom = "21:00", worksUntil = "09:00") })[CourierRules.Field.WORKS_UNTIL])
        assertEquals(emptyMap<CourierRules.Field, String>(), CourierRules.problems(draft { copy(worksFrom = "09:00", worksUntil = "21:00") }))
    }

    @Test fun readsACashLimitOnlyWhileCashIsTaken() {
        assertEquals("cashLimitShape", CourierRules.problems(draft { copy(cashLimit = "abc") })[CourierRules.Field.CASH_LIMIT])
        assertEquals("cashLimitShape", CourierRules.problems(draft { copy(cashLimit = "0") })[CourierRules.Field.CASH_LIMIT])
        assertNull(CourierRules.problems(draft { copy(cashLimit = "abc", collectsCash = false) })[CourierRules.Field.CASH_LIMIT])
        assertEquals("250.5", CourierRules.readCashLimit("٢٥٠٫٥"))
    }

    @Test fun knowsARealDayFromAMadeUpOne() {
        assertTrue(CourierRules.isCalendarDay("2027-02-28"))
        assertFalse(CourierRules.isCalendarDay("2027-02-30"))
        assertEquals("dayInvalid", CourierRules.problems(draft { copy(licenceExpiresOn = "2027-13-01") })[CourierRules.Field.LICENCE_EXPIRES_ON])
    }

    @Test fun beforeTheMigrationOnlyTheCompanysOwnFourFieldsAreJudged() {
        assertTrue(CourierRules.basicsFine(draft { copy(payoutIban = "KW00NBOK0000000000001234567890") }))
        assertFalse(CourierRules.basicsFine(draft { copy(contactEmail = "not an email") }))
    }

    @Test fun comesBackIntoTheFormAsItWasSaved() {
        val company = CourierDetails(
            id = 1, name = "Fast Wheels", status = "active", areas = listOf("jahra"), vehicles = listOf("van", "bike"),
            worksFrom = "09:00:00", worksUntil = "21:00:00", cashLimit = "250.500", governorate = "nowhere",
        )
        val back = CourierRules.draftOf(company)
        assertEquals(listOf("jahra"), back.areas)
        assertEquals(listOf("bike", "van"), back.vehicles)
        assertEquals("09:00", back.worksFrom)
        assertEquals("250.5", back.cashLimit)
        assertEquals("a governorate NetLet does not know is none", "", back.governorate)
        assertEquals(emptyMap<CourierRules.Field, String>(), CourierRules.problems(back))
        assertEquals("1200", CourierRules.plainAmount("1200.000"))
    }

    @Test fun aLicencesLastDayIsSaidAsPassedEndingWithinAMonthOrStanding() {
        assertEquals("none", CourierRules.licenceState(null, "2026-12-09"))
        assertEquals("expired", CourierRules.licenceState("2026-12-08", "2026-12-09"))
        assertEquals("soon", CourierRules.licenceState("2026-12-30", "2026-12-09"))
        assertEquals("valid", CourierRules.licenceState("2027-06-01", "2026-12-09"))
    }

    @Test fun aChoiceKeepsTheRulesOwnOrder() {
        assertEquals(listOf("sun", "tue"), CourierRules.toggled(listOf("tue"), "sun", CourierRules.weekDays))
        assertEquals(listOf("tue"), CourierRules.toggled(listOf("sun", "tue"), "sun", CourierRules.weekDays))
    }

    @Test fun aSuggestedPasswordIsThreeGroupsOfFourThatPassTheFloor() {
        val random = java.util.Random(7)
        repeat(20) {
            val password = CourierRules.makePassword({ it.length >= 8 }, random)
            assertTrue(password, Regex("^[A-Za-z2-9]{4}-[A-Z][A-Za-z2-9]{3}-[A-Za-z2-9]{4}$").matches(password))
            assertFalse("no character people mix up: $password", password.any { it in "01ilIoOsS" })
        }
    }
}
