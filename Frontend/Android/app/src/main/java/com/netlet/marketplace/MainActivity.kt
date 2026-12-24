package com.netlet.marketplace

import android.content.Intent
import android.os.Bundle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.fragment.app.FragmentActivity
import com.netlet.marketplace.ui.NetLetApp

/** A `FragmentActivity`, which the phone's fingerprint and face prompt needs (`BiometricPrompt`). */
class MainActivity : FragmentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val app = (application as NetLetApplication).model
        // Light, Dark or the phone's: decided before the first frame, so a dark app never flashes light.
        app.phoneIsDark = com.netlet.marketplace.ui.theme.Appearance.phoneIsDark(this)
        val dark = com.netlet.marketplace.ui.theme.Brand.dark
        val bars = if (dark) androidx.activity.SystemBarStyle.dark(android.graphics.Color.TRANSPARENT)
            else androidx.activity.SystemBarStyle.light(android.graphics.Color.TRANSPARENT, android.graphics.Color.TRANSPARENT)
        enableEdgeToEdge(statusBarStyle = bars, navigationBarStyle = bars)
        window.decorView.setBackgroundColor(if (dark) 0xFF0E121B.toInt() else 0xFFFAFAFA.toInt())
        // A `netlet://` link that opened the app; a launch restored after it was closed does not open it again.
        if (savedInstanceState == null) intent?.data?.toString()?.let { app.pendingLink = it }
        // A new install opens on the tutorial; an update of somebody signed in does not.
        if (savedInstanceState == null) app.tutorialShowing = app.tutorialAtLaunch(com.netlet.marketplace.net.keptSession(this))
        // A cold launch opens on the roof zooming into the shop; a locked one on the lock's navy instead, so no account shows.
        if (savedInstanceState == null) app.splashShowing = !app.lock.locked
        setContent { NetLetApp(app) }
    }

    /** Back in front: the lock counts the time away and locks NetLet again if it was long enough. */
    override fun onStart() {
        super.onStart()
        (application as NetLetApplication).model.let { it.lock.returned(); it.appReturned() }
    }

    /** Gone to the background: the lock's clock starts. A turn of the phone is not leaving. */
    override fun onStop() {
        super.onStop()
        if (!isChangingConfigurations) (application as NetLetApplication).model.let { it.lock.left(); it.appLeft() }
    }

    /**
     * The phone turned, a keyboard attached, dark mode coming on at sunset, a
     * larger text size: the page is drawn again at its new shape and nothing
     * more. Each of these used to start the activity afresh, and everything
     * typed and not yet sent went with it — an address half filled in, an
     * open sheet, the code being entered (the manifest's `configChanges`).
     */
    override fun onConfigurationChanged(newConfig: android.content.res.Configuration) {
        super.onConfigurationChanged(newConfig)
        (application as NetLetApplication).model.phoneIsDark = com.netlet.marketplace.ui.theme.Appearance.phoneIsDark(newConfig)
    }

    /** A link opened while the app is already running. */
    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        intent.data?.toString()?.let { (application as NetLetApplication).model.pendingLink = it }
    }
}
