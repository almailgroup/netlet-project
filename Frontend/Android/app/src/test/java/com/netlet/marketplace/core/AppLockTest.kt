package com.netlet.marketplace.core

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** The phone's prompt, stood in: it answers from a list, one per ask, then passes. */
class StandInLock(vararg answers: AppLockAnswer, var can: Boolean = true) : AppLockAsker {
    private val queue = ArrayDeque(answers.toList())
    var asked = 0
    override fun canAsk() = can
    override suspend fun ask(reason: String): AppLockAnswer {
        asked++
        return queue.removeFirstOrNull() ?: AppLockAnswer.PASSED
    }
}

/** The iPhone's `AppLockTests`, case for case. */
@RunWith(RobolectricTestRunner::class)
class AppLockTest {
    private lateinit var prefs: android.content.SharedPreferences

    @Before fun setUp() {
        prefs = ApplicationProvider.getApplicationContext<Context>().getSharedPreferences("lock-test", Context.MODE_PRIVATE)
        prefs.edit().clear().commit()
    }

    @Test fun theRuleCountsTheTimeAwayAndAClockMovedBackLocks() {
        assertTrue(AppLockRule.locksOnReturn(0, AppLockDelay.EVERY_TIME))
        assertFalse(AppLockRule.locksOnReturn(59_000, AppLockDelay.ONE_MINUTE))
        assertTrue(AppLockRule.locksOnReturn(60_000, AppLockDelay.ONE_MINUTE))
        assertFalse(AppLockRule.locksOnReturn(14 * 60_000, AppLockDelay.FIFTEEN_MINUTES))
        assertTrue(AppLockRule.locksOnReturn(60 * 60_000, AppLockDelay.ONE_HOUR))
        assertTrue(AppLockRule.locksOnReturn(-1, AppLockDelay.ONE_HOUR))
    }

    @Test fun itTurnsOnOnlyOnceThePhoneSaysYes() = runBlocking {
        val lock = AppLockModel(prefs)
        assertFalse(lock.turnOn(StandInLock(AppLockAnswer.CANCELLED), "r"))
        assertFalse(lock.enabled)
        assertFalse(lock.turnOn(StandInLock(can = false), "r"))
        assertTrue(lock.turnOn(StandInLock(), "r"))
        assertTrue(lock.enabled)
        // A cold launch with it on opens locked.
        assertTrue(AppLockModel(prefs).locked)
    }

    @Test fun itLocksOnReturnByTheDelayChosen() = runBlocking {
        val lock = AppLockModel(prefs)
        lock.turnOn(StandInLock(), "r")
        lock.choose(AppLockDelay.ONE_MINUTE)
        lock.left(now = 1_000)
        lock.returned(now = 30_000)
        assertFalse(lock.locked)
        lock.left(now = 40_000)
        lock.returned(now = 100_000)
        assertTrue(lock.locked)
        assertEquals(AppLockDelay.ONE_MINUTE, AppLockModel(prefs).delay)
    }

    @Test fun itAsksBySelfOnceAndAfterAClosedPromptOnlyTheButtonAsks() = runBlocking {
        val lock = AppLockModel(prefs)
        lock.turnOn(StandInLock(), "r")
        lock.left(now = 0)
        lock.returned(now = 1)
        val phone = StandInLock(AppLockAnswer.CANCELLED)
        lock.arrived(phone, "r")
        lock.arrived(phone, "r")
        assertEquals(1, phone.asked)
        assertTrue(lock.locked)
        lock.unlock(phone, "r")
        assertFalse(lock.locked)
    }

    @Test fun aPhoneThatCanNoLongerAskTurnsTheLockOff() = runBlocking {
        val lock = AppLockModel(prefs)
        lock.turnOn(StandInLock(), "r")
        lock.left(now = 0)
        lock.returned(now = 1)
        lock.unlock(StandInLock(can = false), "r")
        assertFalse(lock.locked)
        assertFalse(lock.enabled)
        assertFalse(AppLockModel(prefs).enabled)
    }

    @Test fun turningItOffOpensNetLetAtOnce() = runBlocking {
        val lock = AppLockModel(prefs)
        lock.turnOn(StandInLock(), "r")
        lock.left(now = 0)
        lock.returned(now = 1)
        assertTrue(lock.locked)
        lock.turnOff()
        assertFalse(lock.locked)
    }

    /**
     * The phone's PIN screen on Android 9 and 10 is an activity of its own, so
     * NetLet stops while it asks, and its answer can land before NetLet is
     * back in front: a closed prompt must not then ask again by itself.
     */
    @Test fun theAskItselfGoingToTheBackgroundDoesNotAskAgain() = runBlocking {
        val lock = AppLockModel(prefs)
        lock.turnOn(StandInLock(), "r")
        lock.left(now = 0)
        lock.returned(now = 1)
        val asker = object : AppLockAsker {
            var asked = 0
            override fun canAsk() = true
            override suspend fun ask(reason: String): AppLockAnswer {
                asked++
                // The PIN screen sends NetLet to the background while it is up.
                lock.left(now = 10)
                return AppLockAnswer.CANCELLED
            }
        }
        lock.arrived(asker, "r")
        // Back in front after the answer: the arrival does not ask again.
        lock.returned(now = 20)
        lock.arrived(asker, "r")
        assertEquals(1, asker.asked)
        assertTrue(lock.locked)
        // Leaving and coming back for real asks by itself again.
        lock.left(now = 30)
        lock.returned(now = 40)
        lock.arrived(asker, "r")
        assertEquals(2, asker.asked)
    }
}
