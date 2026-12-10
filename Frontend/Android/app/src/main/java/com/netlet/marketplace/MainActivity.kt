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
        setContent { NetLetApp(app) }
    }

    /** A link opened while the app is already running. */
    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        intent.data?.toString()?.let { (application as NetLetApplication).model.pendingLink = it }
    }
}
