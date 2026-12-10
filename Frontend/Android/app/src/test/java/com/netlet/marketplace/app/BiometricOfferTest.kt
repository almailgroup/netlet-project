package com.netlet.marketplace.app

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.netlet.marketplace.core.BiometricAsker
import com.netlet.marketplace.core.BiometricModel
import com.netlet.marketplace.core.BiometricState
import com.netlet.marketplace.core.Language
import com.netlet.marketplace.core.Phrasebook
import com.netlet.marketplace.core.Reference
import com.netlet.marketplace.core.SoftBiometricKeys
import com.netlet.marketplace.net.AccountApi
import com.netlet.marketplace.net.DemoTransport
import com.netlet.marketplace.net.TrpcClient
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * "Sign in faster with your fingerprint or face?" is asked once an account
 * signs in some other way — only where the phone has one set up, this address
 * has no key on it yet, it was not turned down, and NetLet can keep a key.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class BiometricOfferTest {
    private val keys = SoftBiometricKeys()

    private fun model(): AppModel {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val assets = context.assets
        val book = Phrasebook.read(
            assets.open("dictionary.json").bufferedReader().use { it.readText() },
            assets.open("plurals.json").bufferedReader().use { it.readText() },
        )
        val prefs = context.getSharedPreferences("netlet.biometricOffer", Context.MODE_PRIVATE)
        prefs.edit().clear().commit()
        return AppModel(TrpcClient("https://netlet.net", DemoTransport(assets, "shopper")), Reference.read(assets), book, prefs, Language.EN, demo = false, biometricKeys = keys)
    }

    private suspend fun signIn(app: AppModel) {
        app.session.signedIn(app.client.call(AccountApi.me) ?: error("no recorded shopper"))
    }

    @Test fun signingInSomeOtherWayOffersIt() = runBlocking {
        val app = model()
        signIn(app)
        assertEquals("noura@shop.test", app.biometricOffer)
    }

    @Test fun notNowIsNotAskedAgain() = runBlocking {
        val app = model()
        app.biometrics.decline("Noura@shop.test")
        signIn(app)
        assertNull(app.biometricOffer)
    }

    @Test fun nothingEnrolledIsNotAsked() = runBlocking {
        keys.current = BiometricState.NOT_ENROLLED
        val app = model()
        signIn(app)
        assertNull(app.biometricOffer)
    }

    @Test fun turningItOnKeepsTheKeyAndTheWayAndIsNotAskedAgain() = runBlocking {
        val app = model()
        assertTrue(app.turnOnBiometric("noura@shop.test", BiometricAsker { _, _, signature -> signature }))
        assertTrue(app.biometrics.isOn("noura@shop.test"))
        assertEquals("biometric", app.signInMethod())
        signIn(app)
        assertNull(app.biometricOffer)
    }

    @Test fun theServersRefusalsAreSaidAsAndroidsOwn() {
        assertEquals("android.biometric.off", AppModel.biometricSayKey("auth.faceIdOff"))
        assertEquals("android.biometric.tooMany", AppModel.biometricSayKey("auth.faceIdTooMany"))
        assertEquals("auth.faceIdFailed", AppModel.biometricSayKey("auth.faceIdFailed"))
        // The words name a phone, never an iPhone.
        val context = ApplicationProvider.getApplicationContext<Context>()
        val book = Phrasebook.read(
            context.assets.open("dictionary.json").bufferedReader().use { it.readText() },
            context.assets.open("plurals.json").bufferedReader().use { it.readText() },
        )
        for (key in listOf("android.biometric.off", "android.biometric.tooMany", "android.biometric.badKey", "android.biometric.serverOff", "auth.faceIdFailed")) {
            for (language in Language.entries) assertTrue(key, !book.text(key, language).contains("iPhone") && !book.text(key, language).contains("آيفون"))
        }
        assertEquals(BiometricModel.METHOD_KEY, "netlet.signInMethod")
    }
}
