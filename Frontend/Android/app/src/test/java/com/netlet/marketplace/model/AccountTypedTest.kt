package com.netlet.marketplace.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * An account as the portal meets one: an email, or the Kuwaiti mobile of an
 * account made with a phone alone — `Shared/auth/phone.test.ts` and the web's
 * `account.test.ts`, case for case.
 */
class AccountTypedTest {
    @Test fun aKuwaitiMobileIsReadHoweverItIsTyped() {
        assertEquals("+96550808606", AccountTyped.kuwaitMobile("50808606"))
        assertEquals("+96550808606", AccountTyped.kuwaitMobile("+965 5080 8606"))
        assertEquals("+96550808606", AccountTyped.kuwaitMobile("0096550808606"))
        assertEquals("+96550808606", AccountTyped.kuwaitMobile("٥٠٨٠٨٦٠٦"))
        assertEquals("+96599887766", AccountTyped.kuwaitMobile("9988-7766"))
        assertEquals("+96541234567", AccountTyped.kuwaitMobile("41234567"))
        assertEquals("+96561234567", AccountTyped.kuwaitMobile("6 123 4567"))
    }

    @Test fun aLandlineAShortNumberAndAnythingAbroadAreRefused() {
        assertNull(AccountTyped.kuwaitMobile("22345678"))
        assertNull(AccountTyped.kuwaitMobile("1234567"))
        assertNull(AccountTyped.kuwaitMobile("+966501234567"))
        assertNull(AccountTyped.kuwaitMobile("+447700900123"))
        assertNull(AccountTyped.kuwaitMobile(""))
    }

    @Test fun anEmailOrAMobileIsTakenAndTheRestIsRefused() {
        assertNull(AccountTyped.problem("noura@shop.test"))
        assertNull(AccountTyped.problem("9988 7766"))
        assertNull(AccountTyped.problem("+965 ٩٩٨٨ ٧٧٦٦"))
        assertEquals("admin.accountRequired", AccountTyped.problem(""))
        assertEquals("admin.accountInvalid", AccountTyped.problem("2222 3333"))
        assertEquals("admin.accountInvalid", AccountTyped.problem("noura@"))
        assertEquals("admin.accountInvalid", AccountTyped.problem("Noura"))
    }

    @Test fun anAccountIsNamedByItsNameElseItsEmailElseItsNumber() {
        val bare = PortalPerson(id = 9, role = "user", createdAt = "2026-01-01T00:00:00Z")
        assertEquals("Bader", bare.copy(name = "Bader", phone = "+96599887766").shownName)
        assertEquals("noura@shop.test", bare.copy(email = "noura@shop.test", phone = "+96599887766").contact)
        assertEquals("+965 9988 7766", bare.copy(name = "", phone = "+96599887766").shownName.filter { it.code !in 0x2066..0x2069 })
        assertNull(bare.contact)
        assertEquals("#9", bare.shownName)
    }
}
