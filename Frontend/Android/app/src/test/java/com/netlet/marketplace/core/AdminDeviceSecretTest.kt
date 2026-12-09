package com.netlet.marketplace.core

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.netlet.marketplace.model.SellerIdentity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** The install's secret for the admin side: made once, kept, sent only once an administrator signed in here. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class AdminDeviceSecretTest {
    private fun secret(): AdminDeviceSecret {
        val prefs = ApplicationProvider.getApplicationContext<Context>().getSharedPreferences("netlet.adminDeviceTest", Context.MODE_PRIVATE)
        prefs.edit().clear().commit()
        return AdminDeviceSecret(prefs)
    }

    @Test fun theSecretIsThirtyTwoRandomBytesInBase64url() {
        val made = AdminDeviceSecret.make()
        assertEquals(43, made.length)
        assertTrue(made.all { it.isLetterOrDigit() || it == '-' || it == '_' })
        assertNotEquals(made, AdminDeviceSecret.make())
    }

    @Test fun itIsMadeOnceAndKept() {
        val secret = secret()
        val first = secret.value()
        assertEquals(first, secret.value())
        val prefs = ApplicationProvider.getApplicationContext<Context>().getSharedPreferences("netlet.adminDeviceTest", Context.MODE_PRIVATE)
        assertEquals("a second reader finds the same one", first, AdminDeviceSecret(prefs).value())
    }

    @Test fun nothingIsSentUntilAnAdministratorSignsInHere() {
        val secret = secret()
        assertFalse(secret.enabled)
        assertNull(secret.header())
        secret.enable()
        assertTrue(secret.enabled)
        assertEquals(secret.value(), secret.header())
    }

    @Test fun onlyAnAdministratorsAccountCarriesIt() {
        fun who(kind: String, locked: Boolean? = null, grants: List<String>? = null) =
            SellerIdentity(kind = kind, userId = 1, adminLocked = locked, grants = grants)
        assertTrue(AdminDeviceSecret.carries(who("admin")))
        assertTrue("held back on this install", AdminDeviceSecret.carries(who("customer", locked = true)))
        assertTrue("an employee holding a grant", AdminDeviceSecret.carries(who("customer", grants = listOf("vendor.setCommission"))))
        assertFalse(AdminDeviceSecret.carries(who("customer")))
        assertFalse(AdminDeviceSecret.carries(who("customer", grants = emptyList())))
        assertFalse(AdminDeviceSecret.carries(who("vendor")))
        assertFalse(AdminDeviceSecret.carries(who("courier")))
    }
}
