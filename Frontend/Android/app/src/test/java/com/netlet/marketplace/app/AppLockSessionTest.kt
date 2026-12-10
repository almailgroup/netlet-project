package com.netlet.marketplace.app

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.netlet.marketplace.core.AppLockModel
import com.netlet.marketplace.core.Language
import com.netlet.marketplace.core.Phrasebook
import com.netlet.marketplace.core.Reference
import com.netlet.marketplace.core.StandInLock
import com.netlet.marketplace.net.AccountApi
import com.netlet.marketplace.net.DemoTransport
import com.netlet.marketplace.net.TrpcClient
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Signing out turns the app lock off, so the next person to sign in is not held behind somebody else's (the iPhone's rule). */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class AppLockSessionTest {
    @Test fun signingOutTurnsTheLockOff() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val assets = context.assets
        val book = Phrasebook.read(
            assets.open("dictionary.json").bufferedReader().use { it.readText() },
            assets.open("plurals.json").bufferedReader().use { it.readText() },
        )
        val prefs = context.getSharedPreferences("netlet.lockSession", Context.MODE_PRIVATE)
        prefs.edit().clear().commit()
        val app = AppModel(TrpcClient("https://netlet.net", DemoTransport(assets, "shopper")), Reference.read(assets), book, prefs, Language.EN, demo = false)
        app.session.signedIn(app.client.call(AccountApi.me) ?: error("no recorded shopper"))
        assertTrue(app.lock.turnOn(StandInLock(), "r"))
        app.session.signOut()
        assertFalse(app.lock.enabled)
        assertFalse(app.lock.locked)
        assertFalse(AppLockModel(prefs).enabled)
    }
}
