package com.netlet.marketplace.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant

/** The owner's Devices page's small rules, the iPhone's `AdminDeviceRow` on its own cases. */
class DeviceWordsTest {
    private fun device(status: String, lastSeenAt: String? = null, decidedAt: String? = null, lastSignInAt: String? = null, current: Boolean = false) =
        AdminDevice(id = 1, userId = 1, status = status, createdAt = "2026-11-01T06:30:00.000Z", decidedAt = decidedAt, lastSignInAt = lastSignInAt, lastSeenAt = lastSeenAt, current = current)

    @Test fun aDeviceIsActiveOnlyWhileAuthorisedAndSeenInTheLastFiveMinutes() {
        val now = Instant.parse("2026-11-09T09:40:00Z")
        assertTrue(device("approved", lastSeenAt = "2026-11-09T09:36:00.000Z").active(now))
        assertFalse(device("approved", lastSeenAt = "2026-11-09T09:34:59.000Z").active(now))
        assertFalse(device("revoked", lastSeenAt = "2026-11-09T09:39:00.000Z").active(now))
        assertFalse(device("approved").active(now))
    }

    @Test fun aBlockedDeviceSaysWhenItLastTriedOnlyIfItTriedSinceItWasBlocked() {
        val blocked = device("revoked", decidedAt = "2026-11-06T13:20:00.000Z", lastSignInAt = "2026-11-08T07:41:09.000Z")
        assertTrue(blocked.blocked)
        assertEquals("2026-11-08T07:41:09.000Z", blocked.triedAt)
        assertNull(device("denied", decidedAt = "2026-11-06T13:20:00.000Z", lastSignInAt = "2026-11-05T07:41:09.000Z").triedAt)
        assertNull(device("approved", decidedAt = "2026-11-06T13:20:00.000Z", lastSignInAt = "2026-11-08T07:41:09.000Z").triedAt)
    }

    @Test fun aPhoneIsKnownByTheNameItGave() {
        assertTrue(DeviceWords.isPhone("NetLet app on iPhone"))
        assertTrue(DeviceWords.isPhone("NetLet app on Android"))
        assertFalse(DeviceWords.isPhone("Chrome on Windows"))
        assertFalse(DeviceWords.isPhone(null))
    }

    @Test fun aNameIsTrimmedAndHeldToItsLength() {
        assertEquals("Office PC", DeviceWords.name("  Office PC "))
        assertNull(DeviceWords.name("   "))
        assertEquals(DeviceWords.NAME_MAX, DeviceWords.name("x".repeat(120))!!.length)
    }

    @Test fun removingTheOthersIsOfferedOnlyWithThisDeviceAndAnotherAuthorised() {
        val mine = device("approved", current = true)
        val other = device("approved").copy(id = 2)
        assertTrue(DeviceDesk(ready = true, devices = listOf(mine, other)).othersToRemove)
        assertFalse(DeviceDesk(ready = true, devices = listOf(mine)).othersToRemove)
        assertFalse(DeviceDesk(ready = true, devices = listOf(other, device("pending").copy(id = 3))).othersToRemove)
    }
}
