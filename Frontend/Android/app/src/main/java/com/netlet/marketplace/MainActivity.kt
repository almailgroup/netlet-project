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
        enableEdgeToEdge()
        val app = (application as NetLetApplication).model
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

    /** A link opened while the app is already running. */
    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        intent.data?.toString()?.let { (application as NetLetApplication).model.pendingLink = it }
    }
}
