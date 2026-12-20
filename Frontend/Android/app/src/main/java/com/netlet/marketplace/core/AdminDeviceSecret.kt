package com.netlet.marketplace.core

import android.content.SharedPreferences
import com.netlet.marketplace.model.SellerIdentity
import java.security.SecureRandom
import java.util.Base64

/**
 * The secret that names this install of the app to NetLet's admin side
 * (`Shared/auth/adminDevice.ts`), on the owner's word: "only authorised
 * devices get access to the admin panel" — the iPhone's `AdminDeviceSecret`.
 *
 * Thirty-two random bytes in base64url, made once and kept in the app's own
 * private storage (the app allows no backup, so it never leaves this phone),
 * and sent in `X-NetLet-Device` — but only once an account on this install
 * has turned out to be an administrator's, or an employee's holding a grant
 * ([enabled]), so a shopper's requests never carry it. The server keeps only
 * its SHA-256. An administrator's rights hold in the app only once the owner
 * has authorised this install.
 */
class AdminDeviceSecret(private val prefs: SharedPreferences, private val random: SecureRandom = SecureRandom()) {
    /** Whether requests carry the secret: on from the first time an account here is an administrator's, and kept on. */
    val enabled: Boolean get() = prefs.getBoolean(ENABLED_KEY, false)

    fun enable() {
        prefs.edit().putBoolean(ENABLED_KEY, true).apply()
    }

    /** The secret, made the first time it is asked for. */
    @Synchronized
    fun value(): String {
        prefs.getString(SECRET_KEY, null)?.takeIf { it.isNotEmpty() }?.let { return it }
        val made = make(random)
        prefs.edit().putString(SECRET_KEY, made).commit()
        return made
    }

    /** What a request to NetLet carries: the secret once [enabled], else nothing. */
    fun header(): String? = if (enabled) value() else null

    companion object {
        const val HEADER = "X-NetLet-Device"
        const val PREFS = "netlet.adminDevice"
        private const val ENABLED_KEY = "enabled"
        private const val SECRET_KEY = "secret"

        fun make(random: SecureRandom = SecureRandom()): String {
            val bytes = ByteArray(32)
            random.nextBytes(bytes)
            return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes)
        }

        /**
         * Whether this account's requests should carry the install's secret:
         * an administrator's, one held back on an install the owner has not
         * authorised, or an employee's holding a grant (`SessionModel`'s
         * `carryDeviceSecret` on the iPhone).
         */
        fun carries(actor: SellerIdentity): Boolean =
            actor.kind == "admin" || actor.adminLocked == true || actor.twoStepNeeded == "admin" || !actor.grants.isNullOrEmpty()
    }
}
