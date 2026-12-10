package com.netlet.marketplace.core

import android.content.SharedPreferences
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

/**
 * Opening NetLet with a fingerprint or a face, the iPhone's app lock
 * (`AppLock.swift`): a switch on the fingerprint card of "Your profile", and
 * while it is on NetLet opens on its own locked screen and asks before
 * anything of the account shows. **The phone's PIN, pattern or password always
 * works too**, so a finger or a face the phone does not recognise never locks
 * anybody out of their own shop. It is the phone's alone — NetLet keeps no
 * record of it and the server is never asked — and apart from signing in with
 * a fingerprint or a face. Signing out turns it off.
 */
enum class AppLockDelay(val key: String, val seconds: Long, val titleKey: String) {
    EVERY_TIME("everyTime", 0, "ios.appLock.everyTime"),
    ONE_MINUTE("oneMinute", 60, "ios.appLock.oneMinute"),
    FIFTEEN_MINUTES("fifteenMinutes", 15 * 60, "ios.appLock.fifteenMinutes"),
    ONE_HOUR("oneHour", 60 * 60, "ios.appLock.oneHour");

    companion object {
        fun from(key: String?): AppLockDelay = entries.firstOrNull { it.key == key } ?: EVERY_TIME
    }
}

/** The rule, pure. */
object AppLockRule {
    /**
     * Coming back after `awayMillis` in the background locks NetLet again. A
     * clock moved backwards reads as long enough: a change of the time is never
     * a way in.
     */
    fun locksOnReturn(awayMillis: Long, delay: AppLockDelay): Boolean = awayMillis < 0 || awayMillis >= delay.seconds * 1000
}

/** What asking came to. */
enum class AppLockAnswer {
    /** The finger, the face or the PIN: NetLet opens. */
    PASSED,
    /** Closed: still locked, and the lock screen's button asks again. */
    CANCELLED,
    /** The phone can no longer ask at all (its screen lock was taken away): the lock is turned off rather than shutting anybody out. */
    UNAVAILABLE,
}

/** Who asks: the phone's own prompt, a stand-in under the tests. */
interface AppLockAsker {
    fun canAsk(): Boolean
    suspend fun ask(reason: String): AppLockAnswer
}

/** The lock's state: on or off, how soon it asks again, and whether NetLet is locked now. */
class AppLockModel(private val prefs: SharedPreferences) {
    var enabled by mutableStateOf(prefs.getBoolean(ENABLED_KEY, false))
        private set
    var delay by mutableStateOf(AppLockDelay.from(prefs.getString(DELAY_KEY, null)))
        private set
    /** A cold launch is opening the app. */
    var locked by mutableStateOf(enabled)
        private set
    /** A prompt is on screen. */
    var asking by mutableStateOf(false)
        private set
    /** Moves on with every return to the front, so the lock screen asks by itself once more. */
    var arrivals by mutableIntStateOf(0)
        private set
    /** It asked by itself once since it locked; after a cancel only the button asks, or a closed prompt would open again at once. */
    private var askedBySelf = false
    private var leftAt: Long? = null

    /** Turned on only once the phone has answered yes, so the switch proves on the spot that it will open NetLet again. */
    suspend fun turnOn(asker: AppLockAsker, reason: String): Boolean {
        if (asking || !asker.canAsk()) return false
        asking = true
        val answer = try { asker.ask(reason) } finally { asking = false }
        if (answer != AppLockAnswer.PASSED) return false
        enabled = true
        prefs.edit().putBoolean(ENABLED_KEY, true).apply()
        return true
    }

    /** Off: NetLet opens as it always did, now. */
    fun turnOff() {
        enabled = false
        prefs.edit().remove(ENABLED_KEY).apply()
        open()
    }

    fun choose(next: AppLockDelay) {
        delay = next
        prefs.edit().putString(DELAY_KEY, next.key).apply()
    }

    /** NetLet went to the background: the clock starts for the next return. */
    fun left(now: Long = System.currentTimeMillis()) {
        // The phone's own PIN screen can be a window of its own that sends NetLet to the background while it asks: that is not leaving.
        if (!enabled || asking) return
        if (leftAt == null) leftAt = now
        askedBySelf = false
    }

    /** NetLet came back: locked if it was away long enough. */
    fun returned(now: Long = System.currentTimeMillis()) {
        val since = leftAt
        leftAt = null
        if (!enabled) return
        if (!locked && since != null && AppLockRule.locksOnReturn(now - since, delay)) locked = true
        arrivals++
    }

    /** The lock screen arriving in front: it asks by itself, once. */
    suspend fun arrived(asker: AppLockAsker, reason: String) {
        if (!locked || asking || askedBySelf) return
        askedBySelf = true
        unlock(asker, reason)
    }

    /** The lock screen's button, and the ask on arriving. */
    suspend fun unlock(asker: AppLockAsker, reason: String) {
        if (!locked || asking) return
        if (!asker.canAsk()) {
            turnOff()
            return
        }
        asking = true
        val answer = try { asker.ask(reason) } finally { asking = false }
        when (answer) {
            AppLockAnswer.PASSED -> open()
            AppLockAnswer.UNAVAILABLE -> turnOff()
            AppLockAnswer.CANCELLED -> Unit
        }
    }

    private fun open() {
        locked = false
        leftAt = null
    }

    companion object {
        /** The iPhone's keys. */
        const val ENABLED_KEY = "netlet.appLock"
        const val DELAY_KEY = "netlet.appLockDelay"
    }
}
