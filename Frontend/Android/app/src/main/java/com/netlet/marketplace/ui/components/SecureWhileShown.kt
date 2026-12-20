package com.netlet.marketplace.ui.components

import android.view.WindowManager
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.window.DialogWindowProvider
import com.netlet.marketplace.core.hostActivity

/**
 * Keeps the screen out of screenshots, screen recordings and the recent apps'
 * picture while this is drawn: a card number being typed, a driver's password
 * being handed over. It marks the activity's window and, inside a sheet or a
 * dialog, that window too, and takes the mark off again when it leaves.
 */
@Composable
fun SecureWhileShown() {
    val view = LocalView.current
    DisposableEffect(view) {
        val windows = listOfNotNull(view.context.hostActivity()?.window, (view.parent as? DialogWindowProvider)?.window).distinct()
        windows.forEach { it.addFlags(WindowManager.LayoutParams.FLAG_SECURE) }
        onDispose { windows.forEach { it.clearFlags(WindowManager.LayoutParams.FLAG_SECURE) } }
    }
}
