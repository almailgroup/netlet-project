package com.netlet.marketplace

import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * The application makes its model only when the app's screen first asks for it.
 *
 * Made as the process started, the model opened live connections to netlet.net
 * (the shop's switches, whether NetLet AI can answer, whether a photo can be read).
 * Under the tests every test is a new process to Robolectric, so every test did,
 * and OkHttp keeps a connection open for five minutes with its client, the phone's
 * trusted certificates and the whole model behind it: the suite's memory grew test
 * by test until it ran out. The screen tests make demo models of their own.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class NetLetApplicationTest {
    @Test
    fun startingTheAppMakesNoModelUntilItIsAskedFor() {
        val app = ApplicationProvider.getApplicationContext<NetLetApplication>()
        assertFalse("the application made its model before anything asked", app.modelMade)
        app.model
        assertTrue(app.modelMade)
    }
}
